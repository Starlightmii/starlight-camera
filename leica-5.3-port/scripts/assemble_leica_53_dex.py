#!/usr/bin/env python3
"""
Selective Smali DEX Assembler with Automatic 65K Overflow Splitting & DEX Integrity Verification
for Starlight Leica Camera v5.3 AOSP (ColorOS 17 / Android 17).

Features:
  1. Only reassembles `smali*` folders listed in `.starlight_modified_dex.txt`
     (unmodified stock `classes*.dex` files remain byte-for-byte untouched).
  2. Auto-detects the bundled Smali library inside `apktool.jar` via `SmaliBridge`,
     `smali.Main`, or isolated `apktool b` fallback.
  3. Proactive + reactive 65K reference ceiling rebalancing into contiguous `smali_classes{N+1}/`.
  4. Strict post-assembly DEX magic, header size, file_size, and reference-table (<= 65535)
     verification on every emitted `classes*.dex`.

Credits: Starlight.
"""

import argparse
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
from collections import deque
from pathlib import Path

DEX_NAME_RE = re.compile(r"^classes(\d*)\.dex$")
SMALI_DIR_RE = re.compile(r"^smali(?:_classes(\d+))?$")

CORE_PREFIXES = (
    "com/android/camera/",
    "android/",
    "androidx/",
    "miui/",
    "miuix/",
    "com/xiaomi/camera/",
    "com/xiaomi/engine/",
)

SMALI_BRIDGE_JAVA = r"""import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

public class SmaliBridge {
    public static void main(String[] args) {
        if (args.length < 5) {
            System.err.println("Usage: SmaliBridge <smaliClass> <optionsClass> <apiLevel> <outDex> <smaliDir>");
            System.exit(2);
        }
        String smaliClass = args[0];
        String optsClass = args[1];
        int apiLevel = Integer.parseInt(args[2]);
        String outDex = args[3];
        String smaliDir = args[4];
        try {
            Class<?> sc = Class.forName(smaliClass);
            Class<?> oc = Class.forName(optsClass);
            Object opts = oc.getDeclaredConstructor().newInstance();

            try { oc.getField("apiLevel").setInt(opts, apiLevel); } catch (Throwable ignored) {}
            try { oc.getField("outputDexFile").set(opts, outDex); } catch (Throwable ignored) {}
            try {
                oc.getField("jobs").setInt(opts, Math.max(1, Runtime.getRuntime().availableProcessors()));
            } catch (Throwable ignored) {}
            try { oc.getField("verboseErrors").setBoolean(opts, true); } catch (Throwable ignored) {}

            Method target;
            Object arg2;
            try {
                target = sc.getMethod("assemble", oc, List.class);
                arg2 = Collections.singletonList(smaliDir);
            } catch (NoSuchMethodException e) {
                target = sc.getMethod("assemble", oc, String[].class);
                arg2 = new String[]{smaliDir};
            }
            Object res = target.invoke(null, opts, arg2);
            boolean ok = !(res instanceof Boolean) || ((Boolean) res).booleanValue();
            System.exit(ok ? 0 : 1);
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause() != null ? ite.getCause() : ite;
            cause.printStackTrace(System.err);
            System.exit(1);
        } catch (Throwable t) {
            t.printStackTrace(System.err);
            System.exit(1);
        }
    }
}
"""


def smali_dir_to_dex_name(dir_name: str) -> str:
    m = SMALI_DIR_RE.match(dir_name)
    if not m:
        raise ValueError(f"Not a valid smali directory name: {dir_name}")
    idx = m.group(1)
    return "classes.dex" if not idx else f"classes{idx}.dex"


def verify_dex_binary(dex_path: Path):
    """Validate DEX magic, header_size, file_size, and <= 65535 table bounds."""
    data = dex_path.read_bytes()
    if len(data) < 112:
        raise RuntimeError(f"Invalid DEX (too small): {dex_path} ({len(data)} bytes)")
    if data[:4] != b"dex\n" or data[7:8] != b"\x00":
        raise RuntimeError(f"Invalid DEX magic in {dex_path}: {data[:8]!r}")
    file_size = struct.unpack_from("<I", data, 32)[0]
    header_size = struct.unpack_from("<I", data, 36)[0]
    if file_size != len(data) or header_size != 0x70:
        raise RuntimeError(
            f"Corrupt DEX header in {dex_path}: file_size={file_size} actual={len(data)} header_size={header_size}"
        )
    type_ids = struct.unpack_from("<I", data, 64)[0]
    proto_ids = struct.unpack_from("<I", data, 72)[0]
    field_ids = struct.unpack_from("<I", data, 80)[0]
    method_ids = struct.unpack_from("<I", data, 88)[0]
    for label, val in (("type_ids", type_ids), ("proto_ids", proto_ids), ("field_ids", field_ids), ("method_ids", method_ids)):
        if val > 65535:
            raise RuntimeError(f"DEX table overflow in {dex_path}: {label}={val} > 65535")
    return (type_ids, proto_ids, field_ids, method_ids)


def read_dex_table_counts(base_apk: Path, dex_name: str):
    try:
        with zipfile.ZipFile(base_apk, "r") as zf:
            if dex_name not in zf.namelist():
                return None
            hdr = zf.read(dex_name)[:112]
            if len(hdr) >= 96 and hdr[:4] == b"dex\n":
                return (
                    struct.unpack_from("<I", hdr, 64)[0],
                    struct.unpack_from("<I", hdr, 72)[0],
                    struct.unpack_from("<I", hdr, 80)[0],
                    struct.unpack_from("<I", hdr, 88)[0],
                )
    except Exception:
        pass
    return None


def detect_dex_api(base_apk: Path, dex_name: str) -> int:
    try:
        with zipfile.ZipFile(base_apk, "r") as zf:
            target = dex_name if dex_name in zf.namelist() else "classes.dex"
            hdr = zf.read(target)[:8]
            if len(hdr) >= 7 and hdr[:4] == b"dex\n":
                ver = hdr[4:7].decode("ascii", errors="ignore")
                if ver >= "041":
                    return 35
                if ver == "040":
                    return 30
                return 29
    except Exception:
        pass
    return 35


def detect_smali_backend(apktool_jar: Path):
    with zipfile.ZipFile(apktool_jar, "r") as zf:
        names = set(zf.namelist())
    for entry in sorted(names):
        if entry.endswith("/Smali.class"):
            pkg_prefix = entry[: -len("Smali.class")]
            opts_entry = pkg_prefix + "SmaliOptions.class"
            if opts_entry in names:
                return ("api", entry[:-6].replace("/", "."), opts_entry[:-6].replace("/", "."))
    for entry in sorted(names):
        if entry.endswith("/smali/Main.class"):
            return ("cli", entry[:-6].replace("/", "."), None)
    return ("apktool_single", None, None)


def compile_smali_bridge(work_dir: Path) -> Path:
    bridge_src = work_dir / "SmaliBridge.java"
    bridge_src.write_text(SMALI_BRIDGE_JAVA, encoding="utf-8")
    subprocess.run(["javac", "--release", "11", "-d", str(work_dir), str(bridge_src)], check=True)
    return work_dir


def find_max_dex_index(base_apk: Path, decode_dir: Path) -> int:
    max_idx = 1
    with zipfile.ZipFile(base_apk, "r") as zf:
        for name in zf.namelist():
            m = DEX_NAME_RE.match(name)
            if m:
                idx = 1 if m.group(1) == "" else int(m.group(1))
                max_idx = max(max_idx, idx)
    for child in decode_dir.iterdir():
        if child.is_dir():
            m = SMALI_DIR_RE.match(child.name)
            if m:
                idx = 1 if not m.group(1) else int(m.group(1))
                max_idx = max(max_idx, idx)
    return max_idx


def list_smali_files(smali_dir: Path):
    out = []
    for root, _dirs, files in os.walk(smali_dir):
        for fn in files:
            if fn.endswith(".smali"):
                out.append(Path(root) / fn)
    return out


def split_smali_folder(src_dir: Path, dst_dir: Path, fraction: float = 0.28) -> int:
    all_files = list_smali_files(src_dir)
    if len(all_files) < 2:
        return 0

    def priority(p: Path):
        rel = p.relative_to(src_dir).as_posix()
        is_core = any(rel.startswith(pref) for pref in CORE_PREFIXES)
        top = rel.split("/", 1)[0]
        is_short_obf = len(top) <= 2 and not is_core
        return (1 if is_core else 0, 0 if is_short_obf else 1, -ord(rel[0]) if rel else 0, rel)

    ordered = sorted(all_files, key=priority)
    non_core = [p for p in ordered if not any(p.relative_to(src_dir).as_posix().startswith(pref) for pref in CORE_PREFIXES)]

    target_count = max(120, int(len(all_files) * fraction))
    target_count = min(target_count, len(all_files) // 2)
    target_count = max(1, target_count)

    pool = non_core if len(non_core) >= target_count else ordered
    to_move = pool[:target_count]

    dst_dir.mkdir(parents=True, exist_ok=True)
    moved = 0
    for src_file in to_move:
        rel = src_file.relative_to(src_dir)
        dst_file = dst_dir / rel
        dst_file.parent.mkdir(parents=True, exist_ok=True)
        shutil.move(str(src_file), str(dst_file))
        moved += 1
    return moved


def run_single_dex_assemble(backend, apktool_jar: Path, bridge_dir: Path, decode_dir: Path, api_level: int, smali_dir: Path, out_dex: Path):
    mode, cls_a, cls_b = backend
    if mode == "api":
        cp = f"{bridge_dir}{os.pathsep}{apktool_jar}"
        return subprocess.run(
            ["java", "-Xmx4g", "-cp", cp, "SmaliBridge", cls_a, cls_b, str(api_level), str(out_dex), str(smali_dir)],
            capture_output=True,
            text=True,
        )
    if mode == "cli":
        return subprocess.run(
            ["java", "-Xmx4g", "-cp", str(apktool_jar), cls_a, "a", "--api", str(api_level), "-o", str(out_dex), str(smali_dir)],
            capture_output=True,
            text=True,
        )
    with tempfile.TemporaryDirectory(prefix="sl53_apktool_single_") as tmp:
        ws = Path(tmp) / "ws"
        ws.mkdir(parents=True, exist_ok=True)
        for meta_name in ("apktool.yml", "AndroidManifest.xml"):
            src_meta = decode_dir / meta_name
            if src_meta.is_file():
                shutil.copy2(src_meta, ws / meta_name)
        os.symlink(smali_dir.resolve(), ws / "smali")
        tmp_apk = Path(tmp) / "single.apk"
        res = subprocess.run(
            ["java", "-Xmx4g", "-jar", str(apktool_jar), "b", "-f", "-o", str(tmp_apk), str(ws)],
            capture_output=True,
            text=True,
        )
        if res.returncode == 0 and tmp_apk.is_file():
            with zipfile.ZipFile(tmp_apk, "r") as zf:
                if "classes.dex" in zf.namelist():
                    out_dex.write_bytes(zf.read("classes.dex"))
        return res


def main():
    ap = argparse.ArgumentParser(description="Assemble modified Leica v5.3 smali folders with auto 65K DEX splitting")
    ap.add_argument("--base-apk", required=True, help="Extracted MiuiCamera v5.3 base APK")
    ap.add_argument("--decode-dir", required=True, help="Apktool decoded directory")
    ap.add_argument("--apktool-jar", required=True, help="Path to apktool.jar")
    ap.add_argument("--out-dir", required=True, help="Output directory for assembled classes*.dex files")
    args = ap.parse_args()

    base_apk = Path(args.base_apk)
    decode_dir = Path(args.decode_dir)
    apktool_jar = Path(args.apktool_jar)
    out_dir = Path(args.out_dir)
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    backend = detect_smali_backend(apktool_jar)
    print(f"[assemble_leica_53_dex] Selected Smali backend: {backend}")

    manifest_file = decode_dir / ".starlight_modified_dex.txt"
    if manifest_file.is_file():
        mod_dirs = [ln.strip() for ln in manifest_file.read_text(encoding="utf-8").splitlines() if ln.strip()]
    else:
        mod_dirs = sorted(d.name for d in decode_dir.iterdir() if d.is_dir() and SMALI_DIR_RE.match(d.name))

    if not mod_dirs:
        print("ERROR: No modified smali* directories found to assemble!", file=sys.stderr)
        sys.exit(1)

    next_dex_idx = find_max_dex_index(base_apk, decode_dir) + 1
    print(f"[assemble_leica_53_dex] Modified DEX dirs: {mod_dirs} (next overflow: classes{next_dex_idx}.dex)")

    with tempfile.TemporaryDirectory(prefix="sl53_smali_bridge_") as bridge_tmp:
        bridge_dir = Path(bridge_tmp)
        if backend[0] == "api":
            compile_smali_bridge(bridge_dir)

        queue = deque(decode_dir / name for name in mod_dirs)
        split_counts = {}

        # Proactive 65K check
        initial_dirs = list(queue)
        queue.clear()
        for smali_dir in initial_dirs:
            dex_name = smali_dir_to_dex_name(smali_dir.name)
            counts = read_dex_table_counts(base_apk, dex_name)
            if counts is not None and max(counts) >= 64000:
                overflow_name = f"smali_classes{next_dex_idx}"
                next_dex_idx += 1
                overflow_dir = decode_dir / overflow_name
                moved = split_smali_folder(smali_dir, overflow_dir, fraction=0.25)
                if moved > 0:
                    split_counts[smali_dir.name] = 1
                    print(f"[assemble_leica_53_dex] Proactive 65K rebalance for {dex_name}: moved {moved} -> {overflow_name}")
                    queue.append(smali_dir)
                    queue.append(overflow_dir)
                    continue
            queue.append(smali_dir)

        while queue:
            smali_dir = queue.popleft()
            dex_name = smali_dir_to_dex_name(smali_dir.name)
            out_dex = out_dir / dex_name
            api_level = detect_dex_api(base_apk, dex_name)
            file_count = len(list_smali_files(smali_dir))
            print(f"[assemble_leica_53_dex] Assembling {smali_dir.name} ({file_count} files) -> {dex_name} (api {api_level})...")

            res = run_single_dex_assemble(backend, apktool_jar, bridge_dir, decode_dir, api_level, smali_dir, out_dex)
            if res.returncode == 0 and out_dex.is_file():
                tbl = verify_dex_binary(out_dex)
                print(f"[assemble_leica_53_dex] OK: {dex_name} ({out_dex.stat().st_size / (1024 * 1024):.2f} MB, methods={tbl[3]})")
                continue

            err_text = ((res.stdout or "") + "\n" + (res.stderr or "")).strip()
            if out_dex.exists():
                out_dex.unlink()

            if api_level < 35 and backend[0] != "apktool_single" and "Unsigned short value out of range" not in err_text:
                res2 = run_single_dex_assemble(backend, apktool_jar, bridge_dir, decode_dir, 35, smali_dir, out_dex)
                if res2.returncode == 0 and out_dex.is_file():
                    tbl = verify_dex_binary(out_dex)
                    print(f"[assemble_leica_53_dex] OK (api 35): {dex_name} (methods={tbl[3]})")
                    continue
                err_text = ((res2.stdout or "") + "\n" + (res2.stderr or "")).strip()
                if out_dex.exists():
                    out_dex.unlink()

            attempts = split_counts.get(smali_dir.name, 0)
            if attempts >= 6 or file_count < 4:
                print(f"ERROR: Could not assemble {smali_dir.name} after {attempts} splits:\n{err_text}", file=sys.stderr)
                sys.exit(1)

            overflow_name = f"smali_classes{next_dex_idx}"
            next_dex_idx += 1
            overflow_dir = decode_dir / overflow_name
            moved = split_smali_folder(smali_dir, overflow_dir, fraction=0.28)
            if moved <= 0:
                print(f"ERROR: Unable to split {smali_dir.name}:\n{err_text}", file=sys.stderr)
                sys.exit(1)

            split_counts[smali_dir.name] = attempts + 1
            print(f"[assemble_leica_53_dex] Rebalanced 65K overflow ({attempts + 1}/6): moved {moved} -> {overflow_name}")
            queue.appendleft(overflow_dir)
            queue.appendleft(smali_dir)

    built = sorted(p.name for p in out_dir.glob("classes*.dex"))
    print(f"[assemble_leica_53_dex] SUCCESS: Assembled & verified {len(built)} DEX file(s): {built}")


if __name__ == "__main__":
    main()
