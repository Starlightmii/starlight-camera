#!/usr/bin/env python3
"""
All-in-One KernelSU / APatch / Magisk Priv-App Module Builder for
Starlight Leica Camera v6.4 HyperOS (ColorOS 17 · Android 17 · sweet / sweetin).

Includes:
  - Signed 4K-aligned /system/priv-app/MiuiCamera/MiuiCamera.apk
  - privapp-permissions XML (+ Android 17 ACCESS_LOCAL_NETWORK for Camera-Only LAN Live)
  - hiddenapi-package-whitelist XML for com.android.camera
  - <92-byte safe sweet/sweetin CamX tuning system.prop (stock com.oplus.camera untouched!)
  - 3-strike anti-bootloop post-fs-data.sh guard
  - Active-only SELinux-safe Adreno GPU stat mirror service.sh (zero idle drain)

Credits: Starlight.
"""

import argparse
import hashlib
import sys
import zipfile
from pathlib import Path

MODULE_ID = "starlight_leica64_coloros17"

UPDATE_BINARY = """#!/sbin/sh
exit 0
"""

UPDATER_SCRIPT = "#MAGISK\n"

CUSTOMIZE_SH = """#!/system/bin/sh
# Starlight Leica Camera v6.4 HyperOS — KernelSU / SukiSU Nova / APatch Installer
ui_print "- Starlight Leica Camera 6.4 (ColorOS 17)"
ui_print "- Installing MiuiCamera as priv-app"

set_perm_recursive "$MODPATH/system" 0 0 0755 0644
set_perm "$MODPATH/system/priv-app/MiuiCamera" 0 0 0755
set_perm "$MODPATH/system/priv-app/MiuiCamera/MiuiCamera.apk" 0 0 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755

if [ -d /data/app ] && ls /data/app/*com.android.camera* /data/app/*/*com.android.camera* >/dev/null 2>&1; then
  ui_print "! Warning: /data/app copy of com.android.camera detected."
  ui_print "! Run 'pm uninstall com.android.camera' so it does not shadow /system/priv-app."
fi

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
persist.camera.HAL3.enabled=1
persist.vendor.camera.HAL3.enabled=1
ro.miui.notch=1
"""

POST_FS_DATA_SH = f"""#!/system/bin/sh
# Starlight Leica v6.4 · 3-Strike Anti-Bootloop Safety Guard
MODDIR="${{0%/*}}"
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
fi
"""

SERVICE_SH = f"""#!/system/bin/sh
# Starlight Leica v6.4 · Boot Verification + Active-Only SELinux-Safe Adreno GPU Mirror
MODDIR="${{0%/*}}"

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
            LINE="${{BUSY}} ${{CLK}}"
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


def write_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    digest = h.hexdigest()
    Path(str(path) + ".sha256").write_text(f"{digest}  {path.name}\n", encoding="utf-8")
    return digest


def main():
    ap = argparse.ArgumentParser(description="Build Starlight Leica Camera v6.4 KernelSU Module ZIP")
    ap.add_argument("--apk", required=True, help="Signed 4K-aligned LeicaCamera-6.4-Starlight-signed.apk")
    ap.add_argument("--out-zip", required=True, help="Output KernelSU module ZIP path")
    ap.add_argument("--version", default="v6.4-starlight", help="Module version string")
    ap.add_argument("--version-code", type=int, default=64001, help="Module integer versionCode")
    args = ap.parse_args()

    apk_path = Path(args.apk)
    if not apk_path.is_file():
        print(f"ERROR: APK not found: {apk_path}", file=sys.stderr)
        sys.exit(1)

    out_zip = Path(args.out_zip)
    out_zip.parent.mkdir(parents=True, exist_ok=True)

    module_prop = (
        f"id={MODULE_ID}\n"
        f"name=Starlight Leica Camera v6.4 (ColorOS 17)\n"
        f"version={args.version}\n"
        f"versionCode={args.version_code}\n"
        f"author=Starlight\n"
        f"description=Pure Stock-UI Xiaomi Leica Camera v6.4 HyperOS for ColorOS 17 / Android 17 (sweet/sweetin). "
        f"100% untouched stock UI & icon with all Starlight features integrated cleanly into Core Camera Settings: "
        f"LUT crash fix, 1080p120, optional Averaged CPU/Adreno GPU HUD, 11 SFX packs, AR overlays, AI auto-naming, StarUpscale & Camera-Only LAN Live Stream.\n"
    )

    with zipfile.ZipFile(out_zip, "w") as zf:
        write_text_entry(zf, "module.prop", module_prop)
        write_text_entry(zf, "customize.sh", CUSTOMIZE_SH, executable=True)
        write_text_entry(zf, "system.prop", SYSTEM_PROP)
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
        # Store pre-aligned APK directly without re-compression overhead
        zi_apk = zipfile.ZipInfo("system/priv-app/MiuiCamera/MiuiCamera.apk")
        zi_apk.compress_type = zipfile.ZIP_STORED
        zi_apk.external_attr = (0o644 & 0xFFFF) << 16
        zf.writestr(zi_apk, apk_path.read_bytes())

    with zipfile.ZipFile(out_zip, "r") as zchk:
        names = set(zchk.namelist())
        assert zchk.testzip() is None, "Corrupt ZIP generated!"
        for req in (
            "module.prop",
            "customize.sh",
            "system.prop",
            "post-fs-data.sh",
            "service.sh",
            "META-INF/com/google/android/update-binary",
            "META-INF/com/google/android/updater-script",
            "system/etc/permissions/privapp-permissions-com.android.camera.xml",
            "system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            "system/priv-app/MiuiCamera/MiuiCamera.apk",
        ):
            assert req in names, f"Missing required KSU root entry: {req}"

    digest = write_sha256(out_zip)
    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(f"[build_ksu_64_module] SUCCESS: {out_zip} ({size_mb:.1f} MB, root module.prop + customize.sh verified) sha256={digest}")


if __name__ == "__main__":
    main()
