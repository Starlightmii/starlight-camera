#!/usr/bin/env python3
"""
4K-Aligned APK Repackager & Signer for Starlight Leica Camera v5.3 AOSP (ColorOS 17).

Preserves 100% of pure stock Leica v5.3 UI, resources, assets, launcher icon, and binary
AndroidManifest.xml while:
  1. Replacing ONLY modified classes*.dex with assembled patched/overflow DEX files
  2. Injecting compiled Starlight v5.3 DEX at the next contiguous classes{N+1}.dex slot
  3. Bundling ELF-redirected sweet V14 algo engine + AOSP arm64 `.so` libraries directly inside
     `lib/arm64-v8a/*.so` stored UNCOMPRESSED (`ZIP_STORED`, 4K page-aligned via `zipalign -p 4`)
     so ZERO `/vendor` overlay is ever needed on ColorOS 17!
  4. Bundling `assets/device_features/{OP595DL1,ossi,sweetin,sweet}.xml` directly inside the APK
     so `FeatureParser.init(Context)` resolves sweetin features even before any mount!
  5. Auto-bumping AndroidManifest.xml `versionCode` (base + 1) and signing with `apksigner`
     (v1/v2/v3, min-sdk 29) + `.sha256`.

Credits: Starlight.
"""

import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import axml_patch

DEX_NAME_RE = re.compile(r"^classes(\d*)\.dex$")

DEVICE_FEATURE_NAMES = (
    "OP595DL1.xml",
    "ossi.xml",
    "sweetin.xml",
    "sweet.xml",
)


def find_build_tool(name: str) -> str:
    found = shutil.which(name)
    if found:
        return found
    sdk = os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME") or ""
    if sdk:
        bt = Path(sdk) / "build-tools"
        if bt.is_dir():
            for v in sorted(bt.iterdir(), reverse=True):
                cand = v / name
                if cand.is_file() and os.access(cand, os.X_OK):
                    return str(cand)
    raise FileNotFoundError(f"Could not locate Android build tool '{name}' in PATH or ANDROID_SDK_ROOT")


def detect_next_dex_slot(dex_names) -> str:
    max_idx = 1
    for name in dex_names:
        m = DEX_NAME_RE.match(name)
        if m:
            idx = 1 if m.group(1) == "" else int(m.group(1))
            if idx > max_idx:
                max_idx = idx
    return f"classes{max_idx + 1}.dex"


def should_store_uncompressed(filename: str) -> bool:
    return (
        filename == "resources.arsc"
        or filename.endswith(".so")
        or filename.endswith(".dex")
        or filename.endswith(".tflite")
    )


def dex_sort_key(name: str) -> int:
    m = DEX_NAME_RE.match(name)
    if not m:
        return 9999
    return 1 if m.group(1) == "" else int(m.group(1))


def write_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    digest = h.hexdigest()
    Path(str(path) + ".sha256").write_text(f"{digest}  {path.name}\n", encoding="utf-8")
    return digest


def build_apk(
    base_apk: Path,
    patched_dex_dir: Path,
    starlight_dex: Path,
    out_apk: Path,
    keystore: Path,
    ks_alias: str,
    ks_pass: str,
    key_pass: str = "",
    native_libs_dir: Path = None,
    device_features_xml: Path = None,
    version_code: int = 0,
    skip_sign: bool = False,
):
    out_apk.parent.mkdir(parents=True, exist_ok=True)

    patched_dex = {}
    if patched_dex_dir and patched_dex_dir.is_dir():
        for p in sorted(patched_dex_dir.glob("classes*.dex"), key=lambda x: dex_sort_key(x.name)):
            if DEX_NAME_RE.match(p.name):
                patched_dex[p.name] = p.read_bytes()

    with zipfile.ZipFile(base_apk, "r") as z_scan:
        base_dex_names = {info.filename for info in z_scan.infolist() if DEX_NAME_RE.match(info.filename)}

    kept_base_dex = base_dex_names - set(patched_dex.keys())
    all_dex_before_starlight = kept_base_dex | set(patched_dex.keys())
    next_slot = detect_next_dex_slot(all_dex_before_starlight)

    final_dex_names = sorted(all_dex_before_starlight | {next_slot}, key=dex_sort_key)
    expected_dex_names = ["classes.dex"] + [f"classes{i}.dex" for i in range(2, len(final_dex_names) + 1)]
    if final_dex_names != expected_dex_names:
        raise RuntimeError(f"Non-contiguous DEX numbering! Got {final_dex_names}, expected {expected_dex_names}")

    # Collect merged arm64 .so libs to pack uncompressed inside lib/arm64-v8a/
    bundled_libs = {}
    if native_libs_dir and native_libs_dir.is_dir():
        for so in sorted(native_libs_dir.glob("*.so")):
            bundled_libs[f"lib/arm64-v8a/{so.name}"] = so.read_bytes()

    # Collect bundled assets/device_features/*.xml
    bundled_features = {}
    if device_features_xml and device_features_xml.is_file():
        xml_bytes = device_features_xml.read_bytes()
        for fname in DEVICE_FEATURE_NAMES:
            bundled_features[f"assets/device_features/{fname}"] = xml_bytes

    print(
        f"[build_leica_53_apk] Preserved DEX={len(kept_base_dex)}, Patched DEX={len(patched_dex)}, "
        f"Starlight DEX={next_slot}, Bundled arm64 .so={len(bundled_libs)}, "
        f"Bundled asset device_features={len(bundled_features)}"
    )

    with tempfile.TemporaryDirectory(prefix="starlight_l53_") as tmp:
        tmp_dir = Path(tmp)
        unsigned_zip = tmp_dir / "unsigned.apk"
        aligned_zip = tmp_dir / "aligned.apk"

        with zipfile.ZipFile(base_apk, "r") as z_in, zipfile.ZipFile(unsigned_zip, "w") as z_out:
            for info in z_in.infolist():
                fn = info.filename
                if fn.startswith("META-INF/") and (
                    fn.endswith(".SF")
                    or fn.endswith(".RSA")
                    or fn.endswith(".DSA")
                    or fn.endswith(".EC")
                    or fn == "META-INF/MANIFEST.MF"
                ):
                    continue
                if DEX_NAME_RE.match(fn) and fn in patched_dex:
                    continue
                if fn in bundled_libs or fn in bundled_features:
                    continue

                data = z_in.read(fn)
                if fn == "AndroidManifest.xml":
                    buf = bytearray(data)
                    cur_vc = axml_patch.read_version_code(buf)
                    if axml_patch.patch(buf, version_code):
                        data = bytes(buf)
                        print(f"[build_leica_53_apk] Patched AndroidManifest.xml (base versionCode={cur_vc})")

                zi = zipfile.ZipInfo(fn)
                zi.compress_type = (
                    zipfile.ZIP_STORED
                    if (should_store_uncompressed(fn) or info.compress_type == zipfile.ZIP_STORED)
                    else zipfile.ZIP_DEFLATED
                )
                zi.external_attr = info.external_attr
                z_out.writestr(zi, data)

            for dex_name in sorted(patched_dex.keys(), key=dex_sort_key):
                zi = zipfile.ZipInfo(dex_name)
                zi.compress_type = zipfile.ZIP_STORED
                z_out.writestr(zi, patched_dex[dex_name])

            zi_sl = zipfile.ZipInfo(next_slot)
            zi_sl.compress_type = zipfile.ZIP_STORED
            z_out.writestr(zi_sl, starlight_dex.read_bytes())

            # Pack all arm64 .so UNCOMPRESSED (ZIP_STORED) for direct mmap & 4K page alignment
            for arcname, raw_so in sorted(bundled_libs.items()):
                zi_so = zipfile.ZipInfo(arcname)
                zi_so.compress_type = zipfile.ZIP_STORED
                zi_so.external_attr = (0o644 & 0xFFFF) << 16
                z_out.writestr(zi_so, raw_so)

            # Pack bundled device_features XML assets for Tier-3 FeatureParser fallback
            for arcname, xml_bytes in sorted(bundled_features.items()):
                zi_xml = zipfile.ZipInfo(arcname)
                zi_xml.compress_type = zipfile.ZIP_DEFLATED
                zi_xml.external_attr = (0o644 & 0xFFFF) << 16
                z_out.writestr(zi_xml, xml_bytes)

        if skip_sign:
            shutil.copy2(unsigned_zip, out_apk)
        else:
            zipalign = find_build_tool("zipalign")
            apksigner = find_build_tool("apksigner")
            subprocess.run([zipalign, "-f", "-p", "4", str(unsigned_zip), str(aligned_zip)], check=True)
            subprocess.run([zipalign, "-c", "-p", "4", str(aligned_zip)], check=True)

            kp = key_pass or ks_pass
            subprocess.run(
                [
                    apksigner,
                    "sign",
                    "--ks", str(keystore),
                    "--ks-key-alias", ks_alias,
                    "--ks-pass", f"pass:{ks_pass}",
                    "--key-pass", f"pass:{kp}",
                    "--alignment-preserved", "true",
                    "--min-sdk-version", "29",
                    "--out", str(out_apk),
                    str(aligned_zip),
                ],
                check=True,
            )
            idsig = Path(str(out_apk) + ".idsig")
            if idsig.is_file():
                idsig.unlink()
            subprocess.run([apksigner, "verify", "--verbose", str(out_apk)], check=True)
            subprocess.run([zipalign, "-c", "-p", "4", str(out_apk)], check=True)

    digest = write_sha256(out_apk)
    size_mb = out_apk.stat().st_size / (1024 * 1024)
    print(f"[build_leica_53_apk] SUCCESS: {out_apk} ({size_mb:.1f} MB) sha256={digest}")
    return digest


def main():
    ap = argparse.ArgumentParser(description="Repackage & sign Starlight Leica Camera v5.3 AOSP APK")
    ap.add_argument("--base-apk", required=True, help="Extracted MiuiCamera v5.3 base APK")
    ap.add_argument("--patched-dex-dir", required=True, help="Directory of selectively assembled classes*.dex")
    ap.add_argument("--starlight-dex", required=True, help="Compiled Starlight v5.3 classes.dex")
    ap.add_argument("--native-libs-dir", default="", help="Directory of merged & ELF-redirected arm64 .so libs")
    ap.add_argument(
        "--device-features",
        default="leica-5.3-port/files/device_features/sweet_features.xml",
        help="Path to sweet_features.xml to bundle inside assets/device_features/",
    )
    ap.add_argument("--out-apk", required=True, help="Output aligned & signed APK path")
    ap.add_argument("--keystore", required=True, help="Keystore path")
    ap.add_argument("--ks-pass", default="android", help="Keystore password")
    ap.add_argument("--ks-alias", default="androiddebugkey", help="Key alias")
    ap.add_argument("--key-pass", default="", help="Key password")
    ap.add_argument("--version-code", type=int, default=0, help="Target versionCode (0 = auto base+1)")
    args = ap.parse_args()

    build_apk(
        base_apk=Path(args.base_apk),
        patched_dex_dir=Path(args.patched_dex_dir),
        starlight_dex=Path(args.starlight_dex),
        out_apk=Path(args.out_apk),
        keystore=Path(args.keystore),
        ks_alias=args.ks_alias,
        ks_pass=args.ks_pass,
        key_pass=args.key_pass,
        native_libs_dir=Path(args.native_libs_dir) if args.native_libs_dir else None,
        device_features_xml=Path(args.device_features) if args.device_features else None,
        version_code=args.version_code,
    )


if __name__ == "__main__":
    main()
