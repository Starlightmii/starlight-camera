#!/usr/bin/env python3
"""
Selective Smali DEX Assembler with Automatic 65K Reference Overflow Splitting
for Xiaomi Leica Camera v6.4 HyperOS (ColorOS 17 / Android 17).

Why this exists:
  R8 packs Leica v6.4's `classes.dex` (`smali/`) right up to the 65,535 method/type/field
  DEX reference ceiling. Adding even a handful of Starlight hook calls into `smali/` can
  push `classes.dex` to 65,536+, causing `apktool b` / `dexlib2` to crash with:
      Could not smali folder: smali
      Error occurred while writing code_item for method Lv/r$a;->values()[Lv/r$a;]

How this fixes it cleanly & permanently:
  1. Only reassembles `smali*` folders that were ACTUALLY modified by `patch_leica_64.py`
     (unmodified stock `classes*.dex` files are preserved byte-for-byte from the base APK).
  2. Auto-detects the original DEX bytecode version (`039`/`040`/`041`) and invokes `smali`
     bundled inside `apktool.jar` with matching `--api`.
  3. If any modified `smali*` folder fails assembly (e.g. 65K reference overflow),
     automatically offloads ~25% of non-core classes (prioritizing leaf/obfuscated packages
     outside `com/android/camera/`, `android/`, `androidx/`, `miui/`) into a new contiguous
     overflow DEX folder `smali_classes{N+1}/`, then assembles both cleanly.

Credits: Starlight.
"""

import argparse
import os
import re
import shutil
import subprocess
import sys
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
)


def smali_dir_to_dex_name(dir_name: str) -> str:
    m = SMALI_DIR_RE.match(dir_name)
    if not m:
        raise ValueError(f"Not a valid smali directory name: {dir_name}")
    idx = m.group(1)
    return "classes.dex" if not idx else f"classes{idx}.dex"


def detect_dex_api(base_apk: Path, dex_name: str) -> int:
    """Read DEX header version from base APK and return a matching smali --api level (>= 29)."""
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


def detect_smali_main_class(apktool_jar: Path) -> str:
    candidates = (
        ("com/android/tools/smali/smali/Main.class", "com.android.tools.smali.smali.Main"),
        ("org/jf/smali/Main.class", "org.jf.smali.Main"),
    )
    with zipfile.ZipFile(apktool_jar, "r") as zf:
        names = set(zf.namelist())
        for class_entry, fqcn in candidates:
            if class_entry in names:
                return fqcn
    raise RuntimeError(f"Could not find smali Main class inside {apktool_jar}")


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
    """Move a fraction of smali files from src_dir to dst_dir, offloading leaf/obfuscated packages first."""
    all_files = list_smali_files(src_dir)
    if len(all_files) < 2:
        return 0

    def priority(p: Path):
        rel = p.relative_to(src_dir).as_posix()
        is_core = any(rel.startswith(pref) for pref in CORE_PREFIXES)
        # Move non-core files FIRST, starting from reverse-alphabetical packages (z/, y/, x/, w/, v/...)
        # which directly relieves the tail of the DEX method/type ID table.
        top = rel.split("/", 1)[0]
        is_short_obf = len(top) <= 2 and not is_core
        return (1 if is_core else 0, 0 if is_short_obf else 1, -ord(rel[0]) if rel else 0, rel)

    ordered = sorted(all_files, key=priority)
    non_core = [p for p in ordered if not any(p.relative_to(src_dir).as_posix().startswith(pref) for pref in CORE_PREFIXES)]

    target_count = max(120, int(len(all_files) * fraction))
    target_count = min(target_count, len(all_files) // 2)
    if target_count < 1:
        target_count = 1

    # Prefer moving only non-core files when enough exist; otherwise include tail core files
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


def run_smali(apktool_jar: Path, smali_main: str, api_level: int, smali_dir: Path, out_dex: Path):
    cmd = [
        "java",
        "-Xmx4g",
        "-cp",
        str(apktool_jar),
        smali_main,
        "a",
        "--api",
        str(api_level),
        "-o",
        str(out_dex),
        str(smali_dir),
    ]
    return subprocess.run(cmd, capture_output=True, text=True)


def main():
    ap = argparse.ArgumentParser(description="Assemble modified Leica v6.4 smali folders with auto 65K DEX splitting")
    ap.add_argument("--base-apk", required=True, help="Original LeicaCamera_v6.4_HyperOS.apk")
    ap.add_argument("--decode-dir", required=True, help="Apktool decoded directory")
    ap.add_argument("--apktool-jar", required=True, help="Path to apktool.jar containing smali")
    ap.add_argument("--out-dir", required=True, help="Directory to write assembled classes*.dex files")
    args = ap.parse_args()

    base_apk = Path(args.base_apk)
    decode_dir = Path(args.decode_dir)
    apktool_jar = Path(args.apktool_jar)
    out_dir = Path(args.out_dir)
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    smali_main = detect_smali_main_class(apktool_jar)
    print(f"[assemble_leica_64_dex] Using smali main class: {smali_main}")

    manifest_file = decode_dir / ".starlight_modified_dex.txt"
    if manifest_file.is_file():
        mod_dirs = [ln.strip() for ln in manifest_file.read_text(encoding="utf-8").splitlines() if ln.strip()]
    else:
        mod_dirs = sorted(d.name for d in decode_dir.iterdir() if d.is_dir() and SMALI_DIR_RE.match(d.name))

    if not mod_dirs:
        print("ERROR: No modified smali* directories found to assemble!", file=sys.stderr)
        sys.exit(1)

    next_dex_idx = find_max_dex_index(base_apk, decode_dir) + 1
    print(f"[assemble_leica_64_dex] Modified DEX dirs to assemble: {mod_dirs} (next overflow slot: classes{next_dex_idx}.dex)")

    queue = deque(decode_dir / name for name in mod_dirs)
    split_counts = {}

    while queue:
        smali_dir = queue.popleft()
        dex_name = smali_dir_to_dex_name(smali_dir.name)
        out_dex = out_dir / dex_name
        api_level = detect_dex_api(base_apk, dex_name)
        file_count = len(list_smali_files(smali_dir))
        print(f"[assemble_leica_64_dex] Assembling {smali_dir.name} ({file_count} files) -> {dex_name} (api {api_level})...")

        res = run_smali(apktool_jar, smali_main, api_level, smali_dir, out_dex)
        if res.returncode == 0 and out_dex.is_file():
            size_mb = out_dex.stat().st_size / (1024 * 1024)
            print(f"[assemble_leica_64_dex] OK: {dex_name} ({size_mb:.2f} MB)")
            continue

        err_text = ((res.stdout or "") + "\n" + (res.stderr or "")).strip()
        print(f"[assemble_leica_64_dex] Assembly failed for {smali_dir.name}:\n{err_text}", file=sys.stderr)
        if out_dex.exists():
            out_dex.unlink()

        # Retry with --api 35 if lower API rejected a newer DEX opcode
        if api_level < 35 and "Unsigned short value out of range" not in err_text:
            print(f"[assemble_leica_64_dex] Retrying {smali_dir.name} with --api 35...")
            res2 = run_smali(apktool_jar, smali_main, 35, smali_dir, out_dex)
            if res2.returncode == 0 and out_dex.is_file():
                size_mb = out_dex.stat().st_size / (1024 * 1024)
                print(f"[assemble_leica_64_dex] OK (api 35): {dex_name} ({size_mb:.2f} MB)")
                continue
            err_text = ((res2.stdout or "") + "\n" + (res2.stderr or "")).strip()
            if out_dex.exists():
                out_dex.unlink()

        # Automatic 65K overflow rebalancing: split ~28% of classes into next contiguous smali_classes{N}
        attempts = split_counts.get(smali_dir.name, 0)
        if attempts >= 6 or file_count < 4:
            print(f"ERROR: Could not assemble {smali_dir.name} after {attempts} split attempts.", file=sys.stderr)
            sys.exit(1)

        overflow_name = f"smali_classes{next_dex_idx}"
        next_dex_idx += 1
        overflow_dir = decode_dir / overflow_name
        moved = split_smali_folder(smali_dir, overflow_dir, fraction=0.28)
        if moved <= 0:
            print(f"ERROR: Unable to split {smali_dir.name} further.", file=sys.stderr)
            sys.exit(1)

        split_counts[smali_dir.name] = attempts + 1
        print(
            f"[assemble_leica_64_dex] Rebalanced 65K overflow: moved {moved} smali files "
            f"from {smali_dir.name} -> {overflow_name}; retrying both..."
        )
        queue.appendleft(overflow_dir)
        queue.appendleft(smali_dir)

    built = sorted(p.name for p in out_dir.glob("classes*.dex"))
    print(f"[assemble_leica_64_dex] SUCCESS: Assembled {len(built)} DEX file(s): {built}")


if __name__ == "__main__":
    main()
