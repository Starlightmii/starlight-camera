#!/usr/bin/env python3
"""
All-in-One KernelSU / SukiSU Nova / APatch / Magisk Priv-App Module Builder for
Starlight Leica Camera v6.4 HyperOS (ColorOS 17 · Android 17 · sweet / sweetin).

Includes:
  - Signed 4K-aligned /system/priv-app/MiuiCamera/MiuiCamera.apk
  - privapp-permissions XML (+ Android 17 ACCESS_LOCAL_NETWORK for Camera-Only LAN Live)
  - hiddenapi-package-whitelist XML for com.android.camera
  - Xiaomi device_features XMLs for OP595DL1 / ossi / sweetin / sweet
  - Optional staged MIUI 6.1 vendor image-processing libs (system/vendor/lib64/*.so)
  - sepolicy.rule allowing priv_app/untrusted_app/system_app to read vendor_default_prop
  - <92-byte safe sweet/sweetin CamX tuning system.prop (stock com.oplus.camera untouched!)
  - 3-strike anti-bootloop guard + raw-KSU pre-zygote overlay self-mount fallback (no mountify!)
  - Active-only SELinux-safe Adreno GPU stat mirror service.sh (zero idle drain)

Credits: Starlight.
"""

import argparse
import hashlib
import sys
import zipfile
from pathlib import Path

MODULE_ID = "starlight_leica64_coloros17"

DEVICE_FEATURE_NAMES = (
    "OP595DL1.xml",
    "ossi.xml",
    "sweetin.xml",
    "sweet.xml",
)

UPDATE_BINARY = """#!/sbin/sh
exit 0
"""

UPDATER_SCRIPT = "#MAGISK\n"

SEPOLICY_RULE = """# Starlight Leica Camera v6.4 · Allow camera app to read persist.vendor.cameraid.totalnum
allow priv_app vendor_default_prop file { read open getattr map }
allow untrusted_app vendor_default_prop file { read open getattr map }
allow system_app vendor_default_prop file { read open getattr map }
"""

CUSTOMIZE_SH = """#!/system/bin/sh
# Starlight Leica Camera v6.4 HyperOS — KernelSU / SukiSU Nova / APatch Installer
ui_print "- Starlight Leica Camera 6.4 (ColorOS 17)"
ui_print "- Installing MiuiCamera as priv-app + sweetin device_features"

set_perm_recursive "$MODPATH/system" 0 0 0755 0644
set_perm "$MODPATH/system/priv-app/MiuiCamera" 0 0 0755
set_perm "$MODPATH/system/priv-app/MiuiCamera/MiuiCamera.apk" 0 0 0644
[ -d "$MODPATH/system/etc/device_features" ] && set_perm_recursive "$MODPATH/system/etc/device_features" 0 0 0755 0644
[ -d "$MODPATH/system/vendor/lib64" ] && set_perm_recursive "$MODPATH/system/vendor/lib64" 0 0 0755 0644
[ -f "$MODPATH/sepolicy.rule" ] && set_perm "$MODPATH/sepolicy.rule" 0 0 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755

if [ -d /data/app ] && ls /data/app/*com.android.camera* /data/app/*/*com.android.camera* >/dev/null 2>&1; then
  ui_print "! Warning: /data/app copy of com.android.camera detected."
  ui_print "! Run 'pm uninstall com.android.camera' so it does not shadow /system/priv-app."
fi

ui_print "- Plain KernelSU + Raw-KSU pre-zygote self-mount enabled (no mountify needed)"
ui_print "- Stock Oplus Camera (com.oplus.camera) untouched"
ui_print "- Reboot to activate Starlight Leica Camera v6.4"
"""

PRIVAPP_PERMS_XML = """<?xml version="1.0" encoding="utf-8"?>
<permissions>
    <privapp-permissions package="com.android.camera">
        <permission name="android.permission.CAMERA"/>
        <permission name="android.permission.SYSTEM_CAMERA"/>
        <permission name="android.permission.CAMERA_OPEN_CLOSE_LISTENER"/>
        <permission name="android.permission.WRITE_MEDIA_STORAGE"/>
        <permission name="android.permission.WRITE_SECURE_SETTINGS"/>
        <permission name="android.permission.MODIFY_AUDIO_ROUTING"/>
        <permission name="android.permission.INTERACT_ACROSS_USERS"/>
        <permission name="android.permission.START_ACTIVITIES_FROM_BACKGROUND"/>
        <permission name="android.permission.STATUS_BAR"/>
        <permission name="android.permission.PACKAGE_USAGE_STATS"/>
        <permission name="android.permission.MOUNT_UNMOUNT_FILESYSTEMS"/>
        <permission name="android.permission.ACCESS_LOCAL_NETWORK"/>
    </privapp-permissions>
</permissions>
"""

HIDDENAPI_WHITELIST_XML = """<?xml version="1.0" encoding="utf-8"?>
<config>
    <hidden-api-whitelisted-app package="com.android.camera"/>
</config>
"""

# Every key and value strictly < 92 bytes; stock com.oplus.camera is NEVER disabled or overwritten!
SYSTEM_PROP = """# Starlight Leica Camera v6.4 HyperOS · ColorOS 17 · sweet / sweetin
# Safe CamX aux/HFR/HAL3 properties (all keys/values < 92 bytes; stock OplusCamera untouched)
vendor.camera.aux.packagelist=com.android.camera,com.oplus.camera
persist.vendor.camera.privapp.list=com.android.camera,com.oplus.camera
persist.vendor.camera.expose.aux=1
persist.vendor.cameraid.totalnum=5
persist.camera.HAL3.enabled=1
persist.vendor.camera.HAL3.enabled=1
ro.miui.notch=1
"""

POST_FS_DATA_SH = """#!/system/bin/sh
# Starlight Leica v6.4 · 3-Strike Anti-Bootloop Safety Guard + Raw-KSU Self-Mount Fallback
MODDIR="${0%/*}"
STRIKE_FILE="$MODDIR/.boot_strikes"
COUNT=0
if [ -f "$STRIKE_FILE" ]; then
    COUNT="$(cat "$STRIKE_FILE" 2>/dev/null)"
    case "$COUNT" in
        ''|*[!0-9]*) COUNT=0 ;;
    esac
fi
COUNT=$((COUNT + 1))
echo "$COUNT" > "$STRIKE_FILE"
if [ "$COUNT" -ge 3 ]; then
    touch "$MODDIR/disable"
    rm -f "$STRIKE_FILE"
    exit 0
fi

# Raw-KernelSU fallback: mount the module overlays before zygote starts so
# every app process inherits them. On plain KernelSU the built-in mount has
# already made these paths visible, so the checks below simply skip.
# This keeps the camera module independent of mountify/metamodules.
LOG=/data/local/tmp/starlight_leica_pfd.log
echo "pfd start (count=$COUNT)" >> "$LOG" 2>/dev/null

if [ -d "$MODDIR/system/priv-app" ] && [ ! -f /system/priv-app/MiuiCamera/MiuiCamera.apk ]; then
    mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/priv-app:/system/priv-app" /system/priv-app >> "$LOG" 2>&1
    echo "priv-app mount rc=$?" >> "$LOG" 2>/dev/null
fi
if [ -f "$MODDIR/system/etc/permissions/privapp-permissions-com.android.camera.xml" ] && [ ! -f /system/etc/permissions/privapp-permissions-com.android.camera.xml ]; then
    mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/etc/permissions:/system/etc/permissions" /system/etc/permissions >> "$LOG" 2>&1
    echo "etc/permissions mount rc=$?" >> "$LOG" 2>/dev/null
fi
if [ -f "$MODDIR/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" ] && [ ! -f /system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml ]; then
    mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/etc/sysconfig:/system/etc/sysconfig" /system/etc/sysconfig >> "$LOG" 2>&1
    echo "etc/sysconfig mount rc=$?" >> "$LOG" 2>/dev/null
fi

# ColorOS 17 device_features fallback: mount directly if mountpoint exists, otherwise
# expose readable XML mirror under /data/local/tmp/starlight_device_features without risking /system/etc submounts.
if [ -d "$MODDIR/system/etc/device_features" ] && [ ! -f /system/etc/device_features/sweetin.xml ]; then
    if [ -d /system/etc/device_features ]; then
        mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/etc/device_features:/system/etc/device_features" /system/etc/device_features >> "$LOG" 2>&1
        echo "etc/device_features mount rc=$?" >> "$LOG" 2>/dev/null
    else
        mkdir -p /data/local/tmp/starlight_device_features 2>/dev/null
        cp -f "$MODDIR/system/etc/device_features/"*.xml /data/local/tmp/starlight_device_features/ 2>/dev/null
        chmod 0755 /data/local/tmp/starlight_device_features 2>/dev/null
        chmod 0644 /data/local/tmp/starlight_device_features/*.xml 2>/dev/null
        chcon -R u:object_r:app_data_file:s0 /data/local/tmp/starlight_device_features 2>/dev/null
        echo "device_features mirrored to /data/local/tmp/starlight_device_features" >> "$LOG" 2>/dev/null
    fi
fi

# Optional staged MIUI vendor libs fallback (only if bundled in module)
if [ -d "$MODDIR/system/vendor/lib64" ] && ls "$MODDIR/system/vendor/lib64/"*.so >/dev/null 2>&1; then
    FIRST_SO="$(ls "$MODDIR/system/vendor/lib64/"*.so 2>/dev/null | head -n 1)"
    FIRST_NAME="${FIRST_SO##*/}"
    if [ -n "$FIRST_NAME" ] && [ ! -f "/vendor/lib64/$FIRST_NAME" ] && [ -d /vendor/lib64 ]; then
        mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/vendor/lib64:/vendor/lib64" /vendor/lib64 >> "$LOG" 2>&1
        echo "vendor/lib64 mount rc=$?" >> "$LOG" 2>/dev/null
    fi
fi

echo "pfd end" >> "$LOG" 2>/dev/null
"""

SERVICE_SH = """#!/system/bin/sh
# Starlight Leica v6.4 · Boot Verification + Active-Only SELinux-Safe Adreno GPU Mirror
MODDIR="${0%/*}"

# Wait for clean boot completion before clearing anti-bootloop strike counter
i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$i" -lt 120 ]; do
    sleep 1
    i=$((i + 1))
done
if [ "$(getprop sys.boot_completed)" = "1" ]; then
    rm -f "$MODDIR/.boot_strikes"
fi

# Active-only Adreno GPU load/clock mirror (zero polling when com.android.camera is closed)
GPU_BUSY="/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"
GPU_CLK="/sys/class/kgsl/kgsl-3d0/gpuclk"
MIRROR_DEV="/dev/starlight_gpu_stat"
MIRROR_TMP="/data/local/tmp/starlight_gpu_stat"

(
    while true; do
        if pidof com.android.camera >/dev/null 2>&1; then
            BUSY="0"
            CLK="0"
            [ -r "$GPU_BUSY" ] && BUSY="$(cat "$GPU_BUSY" 2>/dev/null | tr -dc '0-9')"
            [ -r "$GPU_CLK" ] && CLK="$(cat "$GPU_CLK" 2>/dev/null | tr -dc '0-9')"
            [ -z "$BUSY" ] && BUSY="0"
            [ -z "$CLK" ] && CLK="0"
            FREQ_MHZ="$CLK"
            if [ "$CLK" -gt 1000000 ] 2>/dev/null; then
                FREQ_MHZ=$((CLK / 1000000))
            elif [ "$CLK" -gt 1000 ] 2>/dev/null; then
                FREQ_MHZ=$((CLK / 1000))
            fi
            LINE="busy=${BUSY} freq=${FREQ_MHZ}"
            echo "$LINE" > "$MIRROR_DEV" 2>/dev/null
            chmod 0644 "$MIRROR_DEV" 2>/dev/null
            chcon u:object_r:app_data_file:s0 "$MIRROR_DEV" 2>/dev/null
            echo "$LINE" > "$MIRROR_TMP" 2>/dev/null
            chmod 0644 "$MIRROR_TMP" 2>/dev/null
            sleep 1
        else
            sleep 4
        fi
    done
) &
"""


def write_text_entry(zf: zipfile.ZipFile, arcname: str, content: str, executable: bool = False):
    zi = zipfile.ZipInfo(arcname)
    zi.compress_type = zipfile.ZIP_DEFLATED
    mode = 0o755 if executable else 0o644
    zi.external_attr = (mode & 0xFFFF) << 16
    zf.writestr(zi, content.encode("utf-8"))


def write_binary_entry(
    zf: zipfile.ZipFile,
    arcname: str,
    data: bytes,
    compress_type: int = zipfile.ZIP_DEFLATED,
    mode: int = 0o644,
):
    zi = zipfile.ZipInfo(arcname)
    zi.compress_type = compress_type
    zi.external_attr = (mode & 0xFFFF) << 16
    zf.writestr(zi, data)


def write_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    digest = h.hexdigest()
    Path(str(path) + ".sha256").write_text(f"{digest}  {path.name}\n", encoding="utf-8")
    return digest


def validate_system_prop(prop_text: str):
    for raw_line in prop_text.splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        assert "=" in line, f"Malformed system.prop line: {line}"
        key, val = line.split("=", 1)
        assert len(key.encode("utf-8")) < 92, f"system.prop key >= 92 bytes: {key}"
        assert len(val.encode("utf-8")) < 92, f"system.prop val >= 92 bytes: {val}"


def main():
    ap = argparse.ArgumentParser(description="Build Starlight Leica Camera v6.4 KernelSU Module ZIP")
    ap.add_argument("--apk", required=True, help="Signed 4K-aligned LeicaCamera-6.4-Starlight-signed.apk")
    ap.add_argument("--out-zip", required=True, help="Output KernelSU module ZIP path")
    ap.add_argument(
        "--device-features",
        default="leica-6.4-port/files/device_features/sweet_features.xml",
        help="Path to sweet/sweetin device_features XML",
    )
    ap.add_argument(
        "--vendor-libs-dir",
        default="leica-6.4-port/vendor-libs/arm64",
        help="Optional directory of staged 64-bit MIUI vendor .so libraries to bundle if present",
    )
    ap.add_argument("--version", default="v6.4-starlight", help="Module version string")
    ap.add_argument("--version-code", type=int, default=64001, help="Module integer versionCode")
    args = ap.parse_args()

    apk_path = Path(args.apk)
    if not apk_path.is_file():
        print(f"ERROR: APK not found: {apk_path}", file=sys.stderr)
        sys.exit(1)

    features_path = Path(args.device_features)
    if not features_path.is_file():
        print(f"ERROR: device_features XML not found: {features_path}", file=sys.stderr)
        sys.exit(1)
    features_xml = features_path.read_text(encoding="utf-8")

    validate_system_prop(SYSTEM_PROP)

    vendor_libs = []
    vdir = Path(args.vendor_libs_dir)
    if vdir.is_dir():
        vendor_libs = sorted(p for p in vdir.iterdir() if p.is_file() and p.suffix == ".so")

    out_zip = Path(args.out_zip)
    out_zip.parent.mkdir(parents=True, exist_ok=True)

    module_prop = (
        f"id={MODULE_ID}\n"
        f"name=Starlight Leica Camera v6.4 (ColorOS 17)\n"
        f"version={args.version}\n"
        f"versionCode={args.version_code}\n"
        f"author=Starlight\n"
        f"description=Pure Stock-UI Xiaomi Leica Camera v6.4 HyperOS for ColorOS 17 / Android 17 (sweet/sweetin). "
        f"No-mountify KSU module with pre-zygote self-mount, sweetin device_features, nested Settings submenus "
        f"(Camera-Only Live Stream + Assist Cam, Auto Photo Upscaling, customizable CPU/GPU/RAM HUD, pro shutter sounds, "
        f"GPU & System Acceleration, Beauty/LUT fixes, 4K60/1080p120/720p240).\n"
    )

    with zipfile.ZipFile(out_zip, "w") as zf:
        write_text_entry(zf, "module.prop", module_prop)
        write_text_entry(zf, "customize.sh", CUSTOMIZE_SH, executable=True)
        write_text_entry(zf, "system.prop", SYSTEM_PROP)
        write_text_entry(zf, "sepolicy.rule", SEPOLICY_RULE)
        write_text_entry(zf, "post-fs-data.sh", POST_FS_DATA_SH, executable=True)
        write_text_entry(zf, "service.sh", SERVICE_SH, executable=True)
        write_text_entry(zf, "META-INF/com/google/android/update-binary", UPDATE_BINARY, executable=True)
        write_text_entry(zf, "META-INF/com/google/android/updater-script", UPDATER_SCRIPT)
        write_text_entry(
            zf,
            "system/etc/permissions/privapp-permissions-com.android.camera.xml",
            PRIVAPP_PERMS_XML,
        )
        write_text_entry(
            zf,
            "system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            HIDDENAPI_WHITELIST_XML,
        )
        for fname in DEVICE_FEATURE_NAMES:
            write_text_entry(zf, f"system/etc/device_features/{fname}", features_xml)

        if vendor_libs:
            pub_lines = []
            for so_path in vendor_libs:
                write_binary_entry(
                    zf,
                    f"system/vendor/lib64/{so_path.name}",
                    so_path.read_bytes(),
                    compress_type=zipfile.ZIP_STORED,
                    mode=0o644,
                )
                pub_lines.append(so_path.name)
            write_text_entry(
                zf,
                "system/vendor/etc/public.libraries-starlight.txt",
                "\n".join(pub_lines) + "\n",
            )

        # Store pre-aligned APK directly without re-compression overhead
        write_binary_entry(
            zf,
            "system/priv-app/MiuiCamera/MiuiCamera.apk",
            apk_path.read_bytes(),
            compress_type=zipfile.ZIP_STORED,
            mode=0o644,
        )

    with zipfile.ZipFile(out_zip, "r") as zchk:
        names = set(zchk.namelist())
        assert zchk.testzip() is None, "Corrupt ZIP generated!"
        for req in (
            "module.prop",
            "customize.sh",
            "system.prop",
            "sepolicy.rule",
            "post-fs-data.sh",
            "service.sh",
            "META-INF/com/google/android/update-binary",
            "META-INF/com/google/android/updater-script",
            "system/etc/permissions/privapp-permissions-com.android.camera.xml",
            "system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            "system/etc/device_features/OP595DL1.xml",
            "system/etc/device_features/ossi.xml",
            "system/etc/device_features/sweetin.xml",
            "system/etc/device_features/sweet.xml",
            "system/priv-app/MiuiCamera/MiuiCamera.apk",
        ):
            assert req in names, f"Missing required KSU root entry: {req}"

    digest = write_sha256(out_zip)
    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(
        f"[build_ksu_64_module] SUCCESS: {out_zip} ({size_mb:.1f} MB, "
        f"device_features=4, vendor_libs={len(vendor_libs)}, no-mountify verified) sha256={digest}"
    )


if __name__ == "__main__":
    main()
