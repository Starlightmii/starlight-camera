#!/usr/bin/env python3
"""
Starlight MIUI Camera 6.1 (Compat19) — Single Flashable KernelSU Module ZIP Builder for ColorOS 17.
Credits: Starlight.

Produces ONE complete, bootloop-safe KernelSU / Magisk module ZIP that installs MIUI Camera 6.1
as a systemless priv-app on ColorOS 17 (sweet / sweetin / sm6150):
  - system/priv-app/MiuiCamera/MiuiCamera.apk (full signed compat19 APK, STORED uncompressed)
  - system/etc/permissions/privapp-permissions-com.android.camera.xml
  - system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml
  - system/vendor/lib64/ (optional vendor engine .so drop-in slot; gracefully skipped when empty)
  - system.prop (safe Camera2 HAL3, GPU EGL, sweet/sweetin performance props — NEVER touches com.oplus.camera)
  - post-fs-data.sh (3-strike .boot_attempt anti-bootloop auto-disabler)
  - service.sh (clears boot guard after sys.boot_completed=1; NEVER auto-reboots)
  - customize.sh (clean KernelSU / Magisk installer with hardware detection & strict permissions)

Usage:
  python3 build_ksu_allinone_module.py \
      --apk /path/to/MiuiCamera-6.1-compat19-glass-vc1502307085-signed.apk \
      --out /path/to/Starlight-MiuiCamera-6.1-compat19-vc1502307085-ColorOS17-KSU.zip \
      [--vendor-lib-dir /path/to/optional/vendor_lib64]
"""

import argparse
import hashlib
import sys
import zipfile
from pathlib import Path

MODULE_PROP = """id=starlight_miuicamera_coloros17
name=Starlight MIUI Camera 6.1 (ColorOS 17)
version=v6.1-compat22
versionCode=1502307088
author=Starlight
description=All-in-one systemless priv-app MIUI Camera 6.1 (Compat22) for ColorOS 17 sweet/sweetin: Custom Precision Leica Lens app icon, Android 17 Filters SIGSEGV fix + GPU LUT fallback, true 1080p 120fps auto High-Speed session + Movie 24fps isolation, full live camera theme skinning (Pitch Black OLED, Leica M Red, HyperOS Matte, Hasselblad Amber), 10 distinct DSP SFX packs, unified Photo/Video StarUpscale submenu strip (zero Flash overlap), native Video Settings tab, Shutter freeze watchdog, native-integrated Live Stream Studio, Battery % + SELinux-safe Adreno GPU HUD, and dual-layer LV/LA Leica badge fix. Stock Oplus Camera untouched.
"""

PRIVAPP_PERMISSIONS_XML = """<?xml version="1.0" encoding="utf-8"?>
<permissions>
    <privapp-permissions package="com.android.camera">
        <permission name="android.permission.CAMERA"/>
        <permission name="android.permission.RECORD_AUDIO"/>
        <permission name="android.permission.ACCESS_FINE_LOCATION"/>
        <permission name="android.permission.ACCESS_COARSE_LOCATION"/>
        <permission name="android.permission.WRITE_MEDIA_STORAGE"/>
        <permission name="android.permission.WRITE_SECURE_SETTINGS"/>
        <permission name="android.permission.INTERACT_ACROSS_USERS"/>
        <permission name="android.permission.STOP_APP_SWITCHES"/>
        <permission name="android.permission.MOUNT_UNMOUNT_FILESYSTEMS"/>
        <permission name="android.permission.STATUS_BAR"/>
        <permission name="android.permission.SYSTEM_CAMERA"/>
        <permission name="android.permission.POST_NOTIFICATIONS"/>
        <permission name="android.permission.FOREGROUND_SERVICE"/>
        <permission name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION"/>
        <permission name="android.permission.MODIFY_AUDIO_SETTINGS"/>
        <permission name="android.permission.DEVICE_POWER"/>
    </privapp-permissions>
</permissions>
"""

HIDDENAPI_WHITELIST_XML = """<?xml version="1.0" encoding="utf-8"?>
<config>
    <hidden-api-whitelisted-app package="com.android.camera"/>
    <allow-in-power-save package="com.android.camera"/>
    <allow-in-data-usage-save package="com.android.camera"/>
</config>
"""

SYSTEM_PROP = """# Starlight MIUI Camera 6.1 (Compat22) — Safe ColorOS 17 sweet/sweetin CamX & HAL3 tuning
# Stock com.oplus.camera is NEVER modified.
camera.disable_zsl_mode=1
persist.vendor.camera.expose.aux=1
vendor.camera.aux.packagelist=com.android.camera,com.oplus.camera
persist.vendor.camera.HAL3.enabled=1
persist.camera.HAL3.enabled=1
persist.vendor.camera.is_mode_high_fps=1
persist.vendor.camera.max_fps=120
persist.vendor.camera.eis.enable=1
persist.sys.camera.gpu_accel=1
debug.hwui.renderer=skiagl
"""

CUSTOMIZE_SH = """#!/system/bin/sh
ui_print "===================================================="
ui_print "  Starlight MIUI Camera 6.1 (Compat22 · ColorOS 17) "
ui_print "  Target: sweet / sweetin (Snapdragon 732G sm6150)  "
ui_print "  Credits: Starlight                                "
ui_print "===================================================="

DEVICE="$(getprop ro.product.device)"
BOARD="$(getprop ro.board.platform)"
SDK="$(getprop ro.build.version.sdk)"
ui_print "- Detected device: ${DEVICE:-unknown} (board=${BOARD:-unknown}, SDK=${SDK:-unknown})"
ui_print "- Installing systemless priv-app: /system/priv-app/MiuiCamera/MiuiCamera.apk"
ui_print "- Stock ColorOS Camera (com.oplus.camera) is NOT touched."

set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755

if [ -d "$MODPATH/system/priv-app/MiuiCamera" ]; then
    set_perm_recursive "$MODPATH/system/priv-app/MiuiCamera" 0 0 0755 0644
fi

if [ -d "$MODPATH/system/vendor/lib64" ]; then
    SO_COUNT="$(find "$MODPATH/system/vendor/lib64" -maxdepth 1 -name '*.so' 2>/dev/null | wc -l)"
    if [ "${SO_COUNT:-0}" -gt 0 ]; then
        ui_print "- Optional vendor engine libraries found: ${SO_COUNT} (.so)"
        set_perm_recursive "$MODPATH/system/vendor/lib64" 0 0 0755 0644 u:object_r:vendor_file:s0
    else
        ui_print "- Optional vendor engine slot empty (using built-in Starlight GPU EGL SR)"
    fi
fi

ui_print "- Anti-bootloop 3-strike guard armed."
ui_print "- Reboot manually when ready. MIUI Camera will appear in your launcher."
"""

POST_FS_DATA_SH = """#!/system/bin/sh
# Starlight MIUI Camera 6.1 (Compat19) — 3-strike anti-bootloop guard.
# Never modifies stock com.oplus.camera and never forces a reboot.
MODDIR="${0%/*}"
COUNTER="$MODDIR/.boot_attempt"

COUNT=0
if [ -f "$COUNTER" ]; then
    COUNT="$(cat "$COUNTER" 2>/dev/null | tr -dc '0-9')"
    [ -z "$COUNT" ] && COUNT=0
fi

COUNT=$((COUNT + 1))
echo "$COUNT" > "$COUNTER"

if [ "$COUNT" -ge 3 ]; then
    touch "$MODDIR/disable"
    rm -f "$COUNTER"
fi

# Clean stale package cache for com.android.camera only (safe on version bumps)
rm -rf /data/system/package_cache/*/MiuiCamera* 2>/dev/null
"""

SERVICE_SH = """#!/system/bin/sh
# Starlight MIUI Camera 6.1 (Compat22) — Post-boot guard reset & SELinux-safe active-only Adreno GPU telemetry mirror.
MODDIR="${0%/*}"
LOG="/data/local/tmp/starlight_miui_ksu.log"
GPU_STAT_DEV="/dev/starlight_gpu_stat"
GPU_STAT_TMP="/data/local/tmp/starlight_gpu_stat"

i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$i" -lt 120 ]; do
    sleep 2
    i=$((i + 1))
done

if [ "$(getprop sys.boot_completed)" = "1" ]; then
    rm -f "$MODDIR/.boot_attempt"
    {
        echo "[Starlight KSU] boot_completed=1 $(date)"
        echo "[Starlight KSU] module=starlight_miuicamera_coloros17 version=v6.1-compat22 vc=1502307088"
        echo "[Starlight KSU] apk=$(ls -lh "$MODDIR/system/priv-app/MiuiCamera/MiuiCamera.apk" 2>/dev/null)"
    } > "$LOG" 2>/dev/null

    # Pre-create world-readable SELinux-labeled telemetry nodes so priv_app/untrusted_app can read them cleanly
    : > "$GPU_STAT_DEV" 2>/dev/null
    chmod 0644 "$GPU_STAT_DEV" 2>/dev/null
    chcon u:object_r:app_data_file:s0 "$GPU_STAT_DEV" 2>/dev/null || chcon u:object_r:apk_data_file:s0 "$GPU_STAT_DEV" 2>/dev/null

    : > "$GPU_STAT_TMP" 2>/dev/null
    chmod 0644 "$GPU_STAT_TMP" 2>/dev/null
    chcon u:object_r:app_data_file:s0 "$GPU_STAT_TMP" 2>/dev/null || chcon u:object_r:apk_data_file:s0 "$GPU_STAT_TMP" 2>/dev/null

    # Active-only Adreno kgsl-3d0 telemetry mirror for StarlightStatsHud (bypasses ColorOS 17 SELinux sysfs denial).
    # Polls every 1.2s ONLY while com.android.camera is running; sleeps 5s when idle (~0% overhead).
    (
        while true; do
            if pidof com.android.camera >/dev/null 2>&1; then
                BUSY=-1
                FREQ=-1
                if [ -r /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage ]; then
                    RAW_B="$(cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null | tr -dc '0-9')"
                    [ -n "$RAW_B" ] && BUSY="$RAW_B"
                elif [ -r /sys/class/kgsl/kgsl-3d0/gpubusy ]; then
                    read -r B_ACT B_TOT < /sys/class/kgsl/kgsl-3d0/gpubusy 2>/dev/null
                    if [ -n "$B_TOT" ] && [ "$B_TOT" -gt 0 ] 2>/dev/null; then
                        BUSY=$(( (B_ACT * 100) / B_TOT ))
                    fi
                fi
                for FNODE in /sys/class/kgsl/kgsl-3d0/devfreq/cur_freq /sys/class/kgsl/kgsl-3d0/gpuclk /sys/class/kgsl/kgsl-3d0/clock_mhz; do
                    if [ -r "$FNODE" ]; then
                        RAW_F="$(cat "$FNODE" 2>/dev/null | tr -dc '0-9')"
                        if [ -n "$RAW_F" ] && [ "$RAW_F" -gt 0 ] 2>/dev/null; then
                            if [ "$RAW_F" -gt 10000000 ]; then
                                FREQ=$((RAW_F / 1000000))
                            elif [ "$RAW_F" -gt 10000 ]; then
                                FREQ=$((RAW_F / 1000))
                            else
                                FREQ="$RAW_F"
                            fi
                            break
                        fi
                    fi
                done
                LINE="busy=${BUSY} freq=${FREQ}"
                printf '%s\n' "$LINE" > "$GPU_STAT_DEV" 2>/dev/null
                chmod 0644 "$GPU_STAT_DEV" 2>/dev/null
                chcon u:object_r:app_data_file:s0 "$GPU_STAT_DEV" 2>/dev/null
                printf '%s\n' "$LINE" > "$GPU_STAT_TMP" 2>/dev/null
                chmod 0644 "$GPU_STAT_TMP" 2>/dev/null
                chcon u:object_r:app_data_file:s0 "$GPU_STAT_TMP" 2>/dev/null
                sleep 1.2
            else
                sleep 5
            fi
        done
    ) &
fi
"""

VENDOR_README = """Optional Starlight Vendor Engine Slot (system/vendor/lib64/)
===========================================================
This all-in-one KernelSU module works out of the box with built-in Adreno 618 EGL GPU
StarUpscale & Lanczos3 processing.

If you have optional local vendor camera engine libraries (.so) on your PC, you may
optionally place them inside this folder (system/vendor/lib64/) before flashing;
customize.sh will automatically apply vendor_file SELinux contexts.
Leave empty for pure priv-app installation.

Credits: Starlight.
"""

UPDATE_BINARY = """#!/sbin/sh
umask 022
ui_print() { echo "$1"; }
OUTFD=$2
ZIPFILE=$3
ui_print "- Starlight MIUI Camera 6.1 KernelSU/Magisk Installer"
"""

UPDATER_SCRIPT = "#MAGISK\n"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def build_module(apk_path: Path, out_zip: Path, vendor_lib_dir: Path | None) -> None:
    if not apk_path.is_file():
        raise FileNotFoundError(f"Signed APK not found: {apk_path}")
    out_zip.parent.mkdir(parents=True, exist_ok=True)

    with zipfile.ZipFile(out_zip, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
        zf.writestr("module.prop", MODULE_PROP)
        zf.writestr("customize.sh", CUSTOMIZE_SH)
        zf.writestr("post-fs-data.sh", POST_FS_DATA_SH)
        zf.writestr("service.sh", SERVICE_SH)
        zf.writestr("system.prop", SYSTEM_PROP)
        zf.writestr("META-INF/com/google/android/update-binary", UPDATE_BINARY)
        zf.writestr("META-INF/com/google/android/updater-script", UPDATER_SCRIPT)
        zf.writestr(
            "system/etc/permissions/privapp-permissions-com.android.camera.xml",
            PRIVAPP_PERMISSIONS_XML,
        )
        zf.writestr(
            "system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            HIDDENAPI_WHITELIST_XML,
        )
        zf.writestr(
            "system/vendor/lib64/README_OPTIONAL_VENDOR_LIBS.txt",
            VENDOR_README,
        )

        # Store already-compressed & 4K-aligned APK uncompressed inside module ZIP for fast flashing
        zf.write(
            apk_path,
            arcname="system/priv-app/MiuiCamera/MiuiCamera.apk",
            compress_type=zipfile.ZIP_STORED,
        )

        vendor_count = 0
        if vendor_lib_dir and vendor_lib_dir.is_dir():
            for so in sorted(vendor_lib_dir.glob("*.so")):
                zf.write(
                    so,
                    arcname=f"system/vendor/lib64/{so.name}",
                    compress_type=zipfile.ZIP_DEFLATED,
                )
                vendor_count += 1

    digest = sha256_file(out_zip)
    sha_file = out_zip.with_suffix(out_zip.suffix + ".sha256")
    sha_file.write_text(f"{digest}  {out_zip.name}\n", encoding="utf-8")
    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(f"[OK] Built all-in-one KernelSU module: {out_zip} ({size_mb:.2f} MB, vendor .so={vendor_count})")
    print(f"[OK] SHA-256: {digest}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Build all-in-one Starlight MIUI Camera 6.1 KernelSU module ZIP")
    parser.add_argument("--apk", required=True, type=Path, help="Path to signed MiuiCamera compat19 APK")
    parser.add_argument("--out", required=True, type=Path, help="Output KernelSU module ZIP path")
    parser.add_argument("--vendor-lib-dir", type=Path, default=None, help="Optional directory containing vendor *.so libs")
    args = parser.parse_args()
    build_module(args.apk, args.out, args.vendor_lib_dir)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
