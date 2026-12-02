#!/usr/bin/env python3
"""
Starlight MIUI Camera 6.1 — End-to-End Compat22 APK Packager, Icon Injector, Aligner & Signer.
Credits: Starlight.

Injects freshly compiled classes8.dex and custom Starlight Precision Leica Lens launcher icons
into an apktool-rebuilt MIUI Camera 6.1 APK, bumps AndroidManifest.xml versionCode
(default 1502307088), strips stale META-INF signatures, enforces ZIP_STORED + 4K alignment for
.so libs & 4-byte alignment for resources.arsc, signs with apksigner
(--alignment-preserved true --min-sdk-version 29), verifies alignment and signatures, and writes
the matching .sha256 file.

Usage:
  python3 build_miui_apk.py \
      --in-apk /tmp/miui_work/rebuilt-raw.apk \
      --classes8 miui-camera-port/files/dex/classes8.dex \
      --icon-dir miui-camera-port/files/icons \
      --out-apk miui-camera-port/artifacts/MiuiCamera-6.1-compat22-pro-vc1502307088-signed.apk \
      --version-code 1502307088 \
      --keystore /path/to/starlight.jks --ks-alias starlight --ks-pass starlight
"""

import argparse
import hashlib
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib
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


def _make_solid_png(width: int, height: int, r: int, g: int, b: int) -> bytes:
    """Generates a valid solid RGB PNG in pure Python (used for dark #0A0A0C icon background)."""
    def _chunk(tag: bytes, payload: bytes) -> bytes:
        crc = zlib.crc32(tag + payload) & 0xFFFFFFFF
        return struct.pack(">I", len(payload)) + tag + payload + struct.pack(">I", crc)

    row = b"\x00" + bytes([r, g, b]) * width
    raw = row * height
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return (
        b"\x89PNG\r\n\x1a\n"
        + _chunk(b"IHDR", ihdr)
        + _chunk(b"IDAT", zlib.compress(raw, 9))
        + _chunk(b"IEND", b"")
    )


class IconInjector:
    """Replaces MIUI Camera launcher icon bitmaps (.png/.webp) with Starlight Precision Leica Lens."""

    DENSITIES = ("xxxhdpi", "xxhdpi", "xhdpi", "hdpi", "mdpi")

    def __init__(self, icon_dir: Path | None):
        self.icon_dir = icon_dir if (icon_dir and icon_dir.is_dir()) else None
        self._webp_cache: dict[str, bytes | None] = {}
        self._bg_png: bytes = _make_solid_png(108, 108, 0x0A, 0x0A, 0x0C)
        self._cwebp = shutil.which("cwebp")
        self._convert = shutil.which("convert")

    def _to_webp(self, key: str, png_bytes: bytes) -> bytes | None:
        if key in self._webp_cache:
            return self._webp_cache[key]
        out_bytes: bytes | None = None
        try:
            if self._cwebp or self._convert:
                with tempfile.TemporaryDirectory() as td:
                    src = Path(td) / "in.png"
                    dst = Path(td) / "out.webp"
                    src.write_bytes(png_bytes)
                    if self._cwebp:
                        subprocess.run([self._cwebp, "-quiet", "-lossless", str(src), "-o", str(dst)], check=True)
                    else:
                        subprocess.run([self._convert, str(src), "-define", "webp:lossless=true", str(dst)], check=True)
                    if dst.is_file() and dst.stat().st_size > 32:
                        out_bytes = dst.read_bytes()
            else:
                from io import BytesIO
                from PIL import Image  # type: ignore

                buf = BytesIO()
                Image.open(BytesIO(png_bytes)).save(buf, format="WEBP", lossless=True)
                out_bytes = buf.getvalue()
        except Exception:
            out_bytes = None
        self._webp_cache[key] = out_bytes
        return out_bytes

    def resolve(self, apk_entry: str) -> bytes | None:
        if not self.icon_dir:
            return None
        low = apk_entry.lower()
        if not (low.startswith("res/mipmap") or low.startswith("res/drawable")):
            return None
        if low.endswith(".9.png"):
            return None
        if not (low.endswith(".png") or low.endswith(".webp")):
            return None

        fname = Path(low).name
        if not ("ic_launcher" in fname or "ic_camera_app" in fname or "ic_miui_camera" in fname):
            return None

        density = "xxhdpi"
        for d in self.DENSITIES:
            if re.search(rf"[-_]{d}(?:[-_/]|$)", low):
                density = d
                break

        if "background" in fname or "_bg." in fname:
            cache_key = "bg_obsidian"
            png_bytes = self._bg_png
        elif "foreground" in fname or "_fg." in fname:
            fg = self.icon_dir / "ic_launcher_fg_432.png"
            if not fg.is_file():
                fg = self.icon_dir / f"ic_launcher_{density}.png"
            if not fg.is_file():
                return None
            cache_key = fg.name
            png_bytes = fg.read_bytes()
        elif "round" in fname:
            rnd = self.icon_dir / f"ic_launcher_round_{density}.png"
            if not rnd.is_file():
                rnd = self.icon_dir / f"ic_launcher_{density}.png"
            if not rnd.is_file():
                return None
            cache_key = rnd.name
            png_bytes = rnd.read_bytes()
        else:
            ic = self.icon_dir / f"ic_launcher_{density}.png"
            if not ic.is_file():
                ic = self.icon_dir / "starlight_leica_512.png"
            if not ic.is_file():
                return None
            cache_key = ic.name
            png_bytes = ic.read_bytes()

        if low.endswith(".webp"):
            return self._to_webp(cache_key, png_bytes)
        return png_bytes


def repackage_apk(
    in_apk: Path,
    classes8: Path,
    out_unsigned: Path,
    version_code: int,
    icon_dir: Path | None = None,
) -> int:
    c8_bytes = classes8.read_bytes()
    injector = IconInjector(icon_dir)
    icons_replaced = 0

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
            else:
                replaced_icon = injector.resolve(name)
                if replaced_icon is not None:
                    data = replaced_icon
                    icons_replaced += 1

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

    return icons_replaced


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
    parser = argparse.ArgumentParser(description="Package, align, and sign Starlight MIUI Camera 6.1 Compat22 APK")
    parser.add_argument("--in-apk", type=Path, required=True, help="apktool-rebuilt unsigned APK")
    parser.add_argument("--classes8", type=Path, required=True, help="Fresh d8-compiled classes8.dex")
    parser.add_argument("--out-apk", type=Path, required=True, help="Final signed output APK path")
    parser.add_argument("--icon-dir", type=Path, default=None, help="Directory with custom Starlight Leica launcher icons")
    parser.add_argument("--version-code", type=int, default=1502307088)
    parser.add_argument("--keystore", type=Path, default=Path("/tmp/miui_work/starlight-compat22.jks"))
    parser.add_argument("--ks-alias", default="starlight")
    parser.add_argument("--ks-pass", default="starlight")
    args = parser.parse_args()

    work = args.in_apk.parent
    unsigned = work / "compat22-repacked.apk"
    aligned = work / "compat22-aligned.apk"

    icon_dir = args.icon_dir
    if icon_dir is None:
        default_icons = SCRIPT_DIR.parent / "files" / "icons"
        if default_icons.is_dir():
            icon_dir = default_icons

    print(f"[1/4] Repackaging with fresh {args.classes8.name}, versionCode={args.version_code}, icons={icon_dir}...")
    icons_replaced = repackage_apk(args.in_apk, args.classes8, unsigned, args.version_code, icon_dir)
    print(f"      Replaced {icons_replaced} launcher icon entries with Precision Leica Lens artwork.")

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
