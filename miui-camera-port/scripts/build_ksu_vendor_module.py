#!/usr/bin/env python3
"""
Starlight Safe Vendor-Only KernelSU Module Builder for MIUI Camera 6.1 (ColorOS 17 sweet/sweetin).
Credits: Starlight.

Why vendor-only?
  Previous post-fs-data overlays that mounted /system/etc + /system/priv-app alongside /vendor/lib64
  caused ColorOS 17 boot freezes. This builder mounts ONLY the 7 staged vendor engine libraries into
  /vendor/lib64 plus a clean public.libraries.txt entry, with an automatic anti-bootloop disable
  trigger on boot failure. It NEVER triggers an automatic reboot.

Usage:
  python3 build_ksu_vendor_module.py --stage /path/to/mialgo_stage/arm64 --out ./starlight-miui61-vendor-ksu.zip
"""

import argparse
import os
import sys
import zipfile
from pathlib import Path

REQUIRED_LIBS = [
    "libmialgoengine.so",
    "libmialgo_ie_capture.so",
    "libbeauty_face_interface.so",
    "libmiai_portraitsupernight.so",
    "librelight_only.so",
    "libsdk_sr.so",
    "lib_sr_models.so",
]

MODULE_PROP = """id=starlight_miuicamera_61_vendor
name=Starlight MIUI Camera 6.1 Vendor Engine (ColorOS 17)
version=v6.1-compat18
versionCode=1502307084
author=Starlight
description=Vendor-only pre-zygote libmialgoengine.so mount for Redmi Note 10 Pro/Max (sweet/sweetin) on ColorOS 17. No /system overlay.
"""

POST_FS_DATA = """#!/system/bin/sh
# Starlight Vendor-Only Engine Loader with Anti-Bootloop Guard
MODDIR="${0%/*}"
GUARD="$MODDIR/.boot_attempt"

# If previous boot did not reach sys.boot_completed, auto-disable to guarantee no bootloop
if [ -f "$GUARD" ]; then
    touch "$MODDIR/disable"
    rm -f "$GUARD"
    exit 0
fi
touch "$GUARD"

# Ensure readable permissions and SELinux context for vendor libs
chmod 0644 "$MODDIR/system/vendor/lib64/"*.so 2>/dev/null
chcon -R u:object_r:vendor_file:s0 "$MODDIR/system/vendor/lib64" 2>/dev/null

# Register vendor public libraries safely for com.android.camera namespace
PUB_DEST="$MODDIR/system/vendor/etc/public.libraries.txt"
mkdir -p "${PUB_DEST%/*}"
if [ -f /vendor/etc/public.libraries.txt ]; then
    cp /vendor/etc/public.libraries.txt "$PUB_DEST"
fi
for lib in libmialgoengine.so libmialgo_ie_capture.so libbeauty_face_interface.so libmiai_portraitsupernight.so librelight_only.so libsdk_sr.so lib_sr_models.so; do
    grep -qx "$lib" "$PUB_DEST" 2>/dev/null || echo "$lib" >> "$PUB_DEST"
done
chmod 0644 "$PUB_DEST"
chcon u:object_r:vendor_configs_file:s0 "$PUB_DEST" 2>/dev/null
"""

SERVICE_SH = """#!/system/bin/sh
# Clear anti-bootloop guard once Android reaches boot_completed
MODDIR="${0%/*}"
while [ "$(getprop sys.boot_completed)" != "1" ]; do
    sleep 2
done
rm -f "$MODDIR/.boot_attempt"
"""


def main() -> int:
    parser = argparse.ArgumentParser(description="Build Starlight vendor-only KernelSU module ZIP")
    parser.add_argument("--stage", type=Path, required=True, help="Directory containing staged arm64 engine .so files")
    parser.add_argument("--out", type=Path, required=True, help="Output KernelSU module .zip path")
    args = parser.parse_args()

    missing = [lib for lib in REQUIRED_LIBS if not (args.stage / lib).is_file()]
    if missing:
        print("ERROR: Missing required vendor libraries in stage dir:", ", ".join(missing), file=sys.stderr)
        return 1

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.out, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("module.prop", MODULE_PROP)
        zf.writestr("post-fs-data.sh", POST_FS_DATA)
        zf.writestr("service.sh", SERVICE_SH)
        for lib in REQUIRED_LIBS:
            zf.write(args.stage / lib, arcname=f"system/vendor/lib64/{lib}", compress_type=zipfile.ZIP_STORED)

    print(f"Built safe vendor-only KernelSU module: {args.out}")
    print("Note: Do NOT reboot automatically. Flash manually in KernelSU when ready.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
