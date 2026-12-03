#!/usr/bin/env python3
"""
4K-Aligned APK Repackager & Signer for Starlight Leica Camera v6.4 HyperOS.

Preserves original resources, assets, native .so libraries, and binary AndroidManifest.xml
from the base Leica v6.4 APK while:
  - Replacing stock classes*.dex with apktool-rebuilt patched DEX files
  - Dynamically appending our compiled Starlight DEX to the next free classes{N+1}.dex slot
  - Optionally injecting Precision Leica Lens adaptive launcher icons
  - Auto-bumping AndroidManifest.xml versionCode (base + 1)
  - 4K-aligning .so libraries & 4-byte-aligning resources.arsc via `zipalign -p 4`
  - Signing with `apksigner` (v1/v2/v3, min-sdk 29) & emitting `.sha256`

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

ICON_DENSITY_MAP = {
    "mipmap-mdpi": "ic_launcher_48.png",
    "mipmap-hdpi": "ic_launcher_72.png",
    "mipmap-xhdpi": "ic_launcher_96.png",
    "mipmap-xxhdpi": "ic_launcher_144.png",
    "mipmap-xxxhdpi": "ic_launcher_192.png",
}


def find_build_tool(name: str) -> str:
    found = shutil.which(name)
    if found:
        return found
    sdk = os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME") or ""
    if sdk:
        bt = Path(sdk) / "build-tools"
        if bt.is_dir():
            versions = sorted(bt.iterdir(), reverse=True)
            for v in versions:
                cand = v / name
                if cand.is_file() and os.access(cand, os.X_OK):
                    return str(cand)
    raise FileNotFoundError(f"Could not locate Android build tool '{name}' in PATH or ANDROID_SDK_ROOT")


def detect_next_dex_slot(dex_names) -> str:
    """Return 'classes{N+1}.dex' where N is the highest existing DEX index."""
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


def maybe_replace_icon(filename: str, icon_dir: Path):
    if icon_dir is None or not icon_dir.is_dir():
        return None
    norm = filename.replace("\\", "/")
    # Match Xiaomi camera launcher icons (ic_launcher_camera / ic_launcher)
    base = os.path.basename(norm)
    if not (base.startswith("ic_launcher") and base.endswith(".png")):
        return None
    if "foreground" in base or "fg" in base:
        fg = icon_dir / "ic_launcher_fg_432.png"
        if fg.is_file():
            return fg.read_bytes()
    for bucket, src_name in ICON_DENSITY_MAP.items():
        if f"/{bucket}/" in f"/{norm}" or norm.startswith(f"res/{bucket}"):
            cand = icon_dir / src_name
            if cand.is_file():
                return cand.read_bytes()
    return None


def write_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    digest = h.hexdigest()
    sha_file = Path(str(path) + ".sha256")
    sha_file.write_text(f"{digest}  {path.name}\n", encoding="utf-8")
    return digest


def main():
    ap = argparse.ArgumentParser(description="Repackage & sign Starlight Leica Camera v6.4 APK")
    ap.add_argument("--base-apk", required=True, help="Original LeicaCamera_v6.4_HyperOS.apk")
    ap.add_argument("--rebuilt-dex-apk", required=True, help="Apktool rebuilt APK containing patched classes*.dex")
    ap.add_argument("--starlight-dex", required=True, help="Compiled Starlight classes.dex from d8")
    ap.add_argument("--out-apk", required=True, help="Final aligned & signed output APK path")
    ap.add_argument("--keystore", required=True, help="Keystore path (.jks / .keystore)")
    ap.add_argument("--ks-pass", default="android", help="Keystore password")
    ap.add_argument("--ks-alias", default="androiddebugkey", help="Key alias")
    ap.add_argument("--key-pass", default="", help="Key password (defaults to --ks-pass)")
    ap.add_argument("--version-code", type=int, default=0, help="Target versionCode (0 = auto base+1)")
    ap.add_argument("--icon-dir", default="", help="Optional Precision Leica Lens icon PNG folder")
    args = ap.parse_args()

    base_apk = Path(args.base_apk)
    rebuilt_apk = Path(args.rebuilt_dex_apk)
    starlight_dex = Path(args.starlight_dex)
    out_apk = Path(args.out_apk)
    out_apk.parent.mkdir(parents=True, exist_ok=True)
    icon_dir = Path(args.icon_dir) if args.icon_dir else None

    zipalign = find_build_tool("zipalign")
    apksigner = find_build_tool("apksigner")

    # Collect patched DEX entries from apktool rebuilt APK
    rebuilt_dex = {}
    with zipfile.ZipFile(rebuilt_apk, "r") as z_reb:
        for info in z_reb.infolist():
            if DEX_NAME_RE.match(info.filename):
                rebuilt_dex[info.filename] = z_reb.read(info.filename)

    if not rebuilt_dex:
        print("ERROR: No classes*.dex found in --rebuilt-dex-apk", file=sys.stderr)
        sys.exit(1)

    next_slot = detect_next_dex_slot(rebuilt_dex.keys())
    print(f"[build_leica_64_apk] Rebuilt DEX count={len(rebuilt_dex)}, injecting Starlight DEX as {next_slot}")

    with tempfile.TemporaryDirectory(prefix="starlight_l64_") as tmp:
        tmp_dir = Path(tmp)
        unsigned_zip = tmp_dir / "unsigned.apk"
        aligned_zip = tmp_dir / "aligned.apk"

        with zipfile.ZipFile(base_apk, "r") as z_in, zipfile.ZipFile(unsigned_zip, "w") as z_out:
            for info in z_in.infolist():
                fn = info.filename
                # Strip old signatures and original classes*.dex; preserve 100% of stock UI, resources & app icon
                if fn.startswith("META-INF/") and (
                    fn.endswith(".SF")
                    or fn.endswith(".RSA")
                    or fn.endswith(".DSA")
                    or fn.endswith(".EC")
                    or fn == "META-INF/MANIFEST.MF"
                ):
                    continue
                if DEX_NAME_RE.match(fn):
                    continue

                data = z_in.read(fn)
                if fn == "AndroidManifest.xml":
                    buf = bytearray(data)
                    cur_vc = axml_patch.read_version_code(buf)
                    if axml_patch.patch(buf, args.version_code):
                        data = bytes(buf)
                        print(f"[build_leica_64_apk] Patched AndroidManifest.xml (base versionCode={cur_vc})")

                zi = zipfile.ZipInfo(fn)
                zi.compress_type = (
                    zipfile.ZIP_STORED
                    if (should_store_uncompressed(fn) or info.compress_type == zipfile.ZIP_STORED)
                    else zipfile.ZIP_DEFLATED
                )
                zi.external_attr = info.external_attr
                z_out.writestr(zi, data)

            # Write patched stock DEX files (stored uncompressed for fast ART dex2oat/mmap on Android 17)
            for dex_name in sorted(rebuilt_dex.keys()):
                zi = zipfile.ZipInfo(dex_name)
                zi.compress_type = zipfile.ZIP_STORED
                z_out.writestr(zi, rebuilt_dex[dex_name])

            # Append Starlight compiled DEX at next free classes{N+1}.dex slot
            zi_sl = zipfile.ZipInfo(next_slot)
            zi_sl.compress_type = zipfile.ZIP_STORED
            z_out.writestr(zi_sl, starlight_dex.read_bytes())

        print("[build_leica_64_apk] Stock Leica v6.4 UI, resources, and launcher icon preserved 100% untouched")

        # 4K page-align .so & 4-byte align resources.arsc / uncompressed entries
        subprocess.run([zipalign, "-f", "-p", "4", str(unsigned_zip), str(aligned_zip)], check=True)
        subprocess.run([zipalign, "-c", "-p", "4", str(aligned_zip)], check=True)

        # Sign APK (v1 + v2 + v3) preserving alignment
        key_pass = args.key_pass or args.ks_pass
        subprocess.run(
            [
                apksigner,
                "sign",
                "--ks",
                args.keystore,
                "--ks-key-alias",
                args.ks_alias,
                "--ks-pass",
                f"pass:{args.ks_pass}",
                "--key-pass",
                f"pass:{key_pass}",
                "--alignment-preserved",
                "true",
                "--min-sdk-version",
                "29",
                "--out",
                str(out_apk),
                str(aligned_zip),
            ],
            check=True,
        )

        # Verify signature & alignment
        subprocess.run([apksigner, "verify", "--verbose", str(out_apk)], check=True)
        subprocess.run([zipalign, "-c", "-p", "4", str(out_apk)], check=True)

    digest = write_sha256(out_apk)
    size_mb = out_apk.stat().st_size / (1024 * 1024)
    print(f"[build_leica_64_apk] SUCCESS: {out_apk} ({size_mb:.1f} MB) sha256={digest}")


if __name__ == "__main__":
    main()
