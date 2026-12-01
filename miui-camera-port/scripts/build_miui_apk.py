#!/usr/bin/env python3
"""
Starlight MIUI Camera 6.1 — End-to-End Compat18 APK Packager, Aligner & Signer.
Credits: Starlight.

Injects freshly compiled classes8.dex into an apktool-rebuilt MIUI Camera 6.1 APK,
bumps AndroidManifest.xml versionCode (default 1502307084), strips stale META-INF signatures,
enforces ZIP_STORED + 4K alignment for .so libs & 4-byte alignment for resources.arsc,
signs with apksigner (--alignment-preserved true --min-sdk-version 29), verifies alignment
and signatures, and writes the matching .sha256 file.

Usage:
  python3 build_miui_apk.py \
      --in-apk /tmp/miui_work/rebuilt-raw.apk \
      --classes8 miui-camera-port/files/dex/classes8.dex \
      --out-apk miui-camera-port/artifacts/MiuiCamera-6.1-compat18-glass-vc1502307084-signed.apk \
      --version-code 1502307084 \
      --keystore /path/to/starlight.jks --ks-alias starlight --ks-pass starlight
"""

import argparse
import hashlib
import os
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(SCRIPT_DIR))
import axml_patch  # noqa: E402


def find_build_tool(name: str) -> str | None:
    sdk = os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME")
    if sdk:
        bt_root = Path(sdk) / "build-tools"
        if bt_root.is_dir():
            for ver in sorted(bt_root.iterdir(), reverse=True):
                cand = ver / name
                if cand.is_file():
                    return str(cand)
    return shutil.which(name)


def repackage_apk(in_apk: Path, classes8: Path, out_unsigned: Path, version_code: int) -> None:
    c8_bytes = classes8.read_bytes()
    with zipfile.ZipFile(in_apk, "r") as zin, zipfile.ZipFile(out_unsigned, "w") as zout:
        has_c8 = False
        for info in zin.infolist():
            name = info.filename
            # Strip old signatures so apksigner creates a clean v2/v3 signature block
            if name.startswith("META-INF/") and (
                name.endswith(".SF")
                or name.endswith(".RSA")
                or name.endswith(".DSA")
                or name.endswith(".EC")
                or name == "META-INF/MANIFEST.MF"
            ):
                continue

            data = zin.read(name)
            if name == "AndroidManifest.xml":
                buf = bytearray(data)
                if not axml_patch.patch(buf, version_code):
                    raise RuntimeError("Failed to patch versionCode in AndroidManifest.xml")
                data = bytes(buf)
            elif name == "classes8.dex":
                data = c8_bytes
                has_c8 = True

            zinfo = zipfile.ZipInfo(name, info.date_time)
            zinfo.external_attr = info.external_attr
            zinfo.create_system = info.create_system
            zinfo.comment = info.comment

            # Android R+ requires resources.arsc and native .so libs to be ZIP_STORED
            if name == "resources.arsc" or (name.startswith("lib/") and name.endswith(".so")):
                zinfo.compress_type = zipfile.ZIP_STORED
            else:
                zinfo.compress_type = info.compress_type
            zout.writestr(zinfo, data)

        if not has_c8:
            zinfo = zipfile.ZipInfo("classes8.dex")
            zinfo.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zinfo, c8_bytes)


def align_apk(unsigned_apk: Path, aligned_apk: Path) -> None:
    zipalign = find_build_tool("zipalign")
    if zipalign:
        subprocess.run([zipalign, "-f", "-p", "4", str(unsigned_apk), str(aligned_apk)], check=True)
        subprocess.run([zipalign, "-c", "-p", "4", str(aligned_apk)], check=True)
    else:
        subprocess.run([sys.executable, str(SCRIPT_DIR / "align_zip.py"), str(unsigned_apk), str(aligned_apk)], check=True)


def ensure_keystore(ks_path: Path, alias: str, password: str) -> None:
    if ks_path.is_file():
        return
    ks_path.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [
            "keytool",
            "-genkeypair",
            "-v",
            "-keystore",
            str(ks_path),
            "-storepass",
            password,
            "-keypass",
            password,
            "-alias",
            alias,
            "-keyalg",
            "RSA",
            "-keysize",
            "2048",
            "-validity",
            "10000",
            "-dname",
            "CN=Starlight, OU=StarlightPorts, O=Starlight, L=Earth, S=ColorOS17, C=IN",
        ],
        check=True,
    )


def sign_and_verify(aligned_apk: Path, out_apk: Path, ks_path: Path, alias: str, password: str) -> str:
    apksigner = find_build_tool("apksigner")
    if not apksigner:
        raise RuntimeError("apksigner not found in ANDROID_SDK_ROOT/build-tools or PATH")

    out_apk.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [
            apksigner,
            "sign",
            "--ks",
            str(ks_path),
            "--ks-key-alias",
            alias,
            "--ks-pass",
            f"pass:{password}",
            "--key-pass",
            f"pass:{password}",
            "--alignment-preserved",
            "true",
            "--min-sdk-version",
            "29",
            "--out",
            str(out_apk),
            str(aligned_apk),
        ],
        check=True,
    )
    subprocess.run([apksigner, "verify", "--verbose", str(out_apk)], check=True)

    h = hashlib.sha256()
    with open(out_apk, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    digest = h.hexdigest()
    sha_file = out_apk.with_suffix(out_apk.suffix + ".sha256")
    sha_file.write_text(f"{digest}  {out_apk.name}\n", encoding="utf-8")
    return digest


def main() -> int:
    parser = argparse.ArgumentParser(description="Package, align, and sign Starlight MIUI Camera 6.1 compat18 APK")
    parser.add_argument("--in-apk", type=Path, required=True, help="apktool-rebuilt unsigned APK")
    parser.add_argument("--classes8", type=Path, required=True, help="Fresh d8-compiled classes8.dex")
    parser.add_argument("--out-apk", type=Path, required=True, help="Final signed output APK path")
    parser.add_argument("--version-code", type=int, default=1502307084)
    parser.add_argument("--keystore", type=Path, default=Path("/tmp/miui_work/starlight-compat18.jks"))
    parser.add_argument("--ks-alias", default="starlight")
    parser.add_argument("--ks-pass", default="starlight")
    args = parser.parse_args()

    work = args.in_apk.parent
    unsigned = work / "compat18-repacked.apk"
    aligned = work / "compat18-aligned.apk"

    print(f"[1/4] Repackaging with fresh {args.classes8.name} and versionCode={args.version_code}...")
    repackage_apk(args.in_apk, args.classes8, unsigned, args.version_code)

    print("[2/4] 4K aligning native .so libraries & 4-byte aligning resources.arsc...")
    align_apk(unsigned, aligned)

    print(f"[3/4] Ensuring keystore {args.keystore}...")
    ensure_keystore(args.keystore, args.ks_alias, args.ks_pass)

    print(f"[4/4] Signing & verifying -> {args.out_apk}...")
    digest = sign_and_verify(aligned, args.out_apk, args.keystore, args.ks_alias, args.ks_pass)
    print(f"SUCCESS: {args.out_apk} ({args.out_apk.stat().st_size:,} bytes)")
    print(f"SHA-256: {digest}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
