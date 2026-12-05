#!/usr/bin/env python3
"""
Recovery-Flashable ZIP Builder (TWRP / OrangeFox / PitchBlack) for
Starlight Leica Camera v5.3 AOSP (ColorOS 17 · Android 16/17 · sweet / sweetin).

Installs MiuiCamera.apk (with bundled sweet V14 algo engine inside lib/arm64-v8a/),
privapp permissions, hiddenapi whitelist, sweet/sweetin device_features XMLs, and safe
non-vendor framework JARs directly into a writable `/system` OR `/product` partition
(with LiteRW ext4-only unlock fallback).
STRICTLY ZERO `/vendor` writes — stock Oplus Camera (`com.oplus.camera`) is NEVER touched!

Credits: Starlight.
"""

import argparse
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_ksu_53_module import (
    DEVICE_FEATURE_NAMES,
    HIDDENAPI_WHITELIST_XML,
    PRIVAPP_PERMS_XML,
    write_binary_entry,
    write_sha256,
    write_text_entry,
)

UPDATER_SCRIPT = "# Starlight Leica Camera v5.3 AOSP Recovery Installer (TWRP / OrangeFox / PitchBlack)\n"


def make_recovery_update_binary(version: str) -> str:
    return f"""#!/sbin/sh
# Starlight Leica Camera {version} — Recovery Installer (TWRP / OrangeFox / PitchBlack)
# Direct /system or /product install · ZERO /vendor writes · Stock OplusCamera untouched

OUTFD="$2"
ZIPFILE="$3"

ui_print() {{
    if [ -n "$OUTFD" ] && [ -e "/proc/self/fd/$OUTFD" ]; then
        printf 'ui_print %s\\nui_print\\n' "$1" > "/proc/self/fd/$OUTFD"
    else
        echo "$1"
    fi
}}

abort_install() {{
    ui_print "! ERROR: $1"
    rm -rf "$TMPDIR" 2>/dev/null
    exit 1
}}

probe_writable_target() {{
    cand="$1"
    [ -d "$cand/priv-app" ] && [ -d "$cand/etc" ] || return 1
    mount -o rw,remount "$cand" 2>/dev/null
    probe="$cand/.starlight_rw_test"
    if echo ok > "$probe" 2>/dev/null && rm -f "$probe" 2>/dev/null; then
        free_kb="$(df -k "$cand" 2>/dev/null | tail -n 1 | awk '{{for(i=NF;i>=1;i--) if($i ~ /^[0-9]+%$/ && i>1) {{print $(i-1); exit}}}}')"
        case "$free_kb" in
            ''|*[!0-9]*) return 0 ;;
        esac
        if [ "$free_kb" -ge 300000 ]; then
            return 0
        fi
        ui_print "- Skipping $cand (writable, but only $((free_kb / 1024)) MB free; need ~300 MB)"
    fi
    return 1
}}

ui_print "=========================================="
ui_print " Starlight Leica Camera {version}"
ui_print " ColorOS 17 / Android 17 (sweet/sweetin)"
ui_print " Recovery Direct System/Product Installer"
ui_print "=========================================="

TMPDIR="/tmp/starlight_leica53_rec"
rm -rf "$TMPDIR"
mkdir -p "$TMPDIR" || abort_install "Failed to create $TMPDIR"

ui_print "- Extracting payload..."
unzip -o "$ZIPFILE" "payload/*" -d "$TMPDIR" >/dev/null 2>&1 || abort_install "Failed to unzip payload"

for mpt in /system_root /system /mnt/system /product /mnt/product; do
    mount "$mpt" 2>/dev/null
    mount -o rw,remount "$mpt" 2>/dev/null
done

try_literw_ext4_unlock() {{
    command -v e2fsck >/dev/null 2>&1 || return 1
    command -v resize2fs >/dev/null 2>&1 || return 1
    unlocked=0
    for mpt in /system_root /system /mnt/system /product /mnt/product; do
        line="$(awk -v m="$mpt" '$2 == m {{print $1 " " $3; exit}}' /proc/mounts 2>/dev/null)"
        [ -n "$line" ] || continue
        dev="${{line%% *}}"
        fstype="${{line#* }}"
        [ "$fstype" = "ext4" ] || continue
        [ -b "$dev" ] || continue
        if command -v blkid >/dev/null 2>&1; then
            binfo="$(blkid "$dev" 2>/dev/null)"
            case "$binfo" in
                *erofs*|*squashfs*) continue ;;
                *ext4*) ;;
                *) continue ;;
            esac
        fi
        ui_print "- Attempting LiteRW ext4-only unshare_blocks unlock on $mpt ($dev)..."
        umount "$mpt" 2>/dev/null || continue
        command -v blockdev >/dev/null 2>&1 && blockdev --setrw "$dev" 2>/dev/null || true
        e2fsck -E unshare_blocks -y -f "$dev" >/dev/null 2>&1 || true
        resize2fs "$dev" >/dev/null 2>&1 || true
        if mount -t ext4 -o rw "$dev" "$mpt" 2>/dev/null; then
            ui_print "- Unlocked ext4 partition $mpt as read-write"
            unlocked=1
        else
            mount -t ext4 -o ro "$dev" "$mpt" 2>/dev/null || true
        fi
    done
    [ "$unlocked" -eq 1 ]
}}

select_writable_target() {{
    TARGET_ROOT=""
    TARGET_KIND=""
    for cand in /system_root/system /mnt/system/system /system/system /system; do
        if probe_writable_target "$cand"; then
            TARGET_ROOT="$cand"
            TARGET_KIND="system"
            return 0
        fi
    done
    for cand in /product /mnt/product /system_root/product /mnt/system/product /system/product; do
        if probe_writable_target "$cand"; then
            TARGET_ROOT="$cand"
            TARGET_KIND="product"
            return 0
        fi
    done
    return 1
}}

select_writable_target || true
if [ -z "$TARGET_ROOT" ]; then
    if try_literw_ext4_unlock; then
        select_writable_target || true
    fi
fi

if [ -z "$TARGET_ROOT" ]; then
    ui_print "! Both /system and /product are READ-ONLY (EROFS) or lack ~300 MB free space."
    ui_print "! For EROFS ColorOS 17 ROMs, flash Starlight-LeicaCamera-5.3-ColorOS17-KSU.zip"
    ui_print "! in KernelSU-Next (zero /vendor overlay + automatic /data/app fallback)."
    abort_install "No writable /system or /product partition available"
fi

ui_print "- Selected writable $TARGET_KIND root: $TARGET_ROOT"

for alt in /system_root/system /system /product /system_root/product; do
    if [ "$alt" != "$TARGET_ROOT" ] && [ -d "$alt/priv-app/MiuiCamera" ]; then
        rm -rf "$alt/priv-app/MiuiCamera" 2>/dev/null
    fi
done

ui_print "- Installing MiuiCamera.apk -> $TARGET_ROOT/priv-app/MiuiCamera/"
mkdir -p "$TARGET_ROOT/priv-app/MiuiCamera" || abort_install "mkdir priv-app/MiuiCamera failed"
rm -rf "$TARGET_ROOT/priv-app/MiuiCamera/oat" 2>/dev/null
cp -f "$TMPDIR/payload/system/priv-app/MiuiCamera/MiuiCamera.apk" "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk" \\
    || abort_install "Copy MiuiCamera.apk failed"
chown 0:0 "$TARGET_ROOT/priv-app/MiuiCamera" "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk" 2>/dev/null
chmod 0755 "$TARGET_ROOT/priv-app/MiuiCamera"
chmod 0644 "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk"
chcon u:object_r:system_file:s0 "$TARGET_ROOT/priv-app/MiuiCamera" "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk" 2>/dev/null

ui_print "- Installing privapp-permissions, hiddenapi whitelist & device_features..."
mkdir -p "$TARGET_ROOT/etc/permissions" "$TARGET_ROOT/etc/sysconfig" "$TARGET_ROOT/etc/device_features"
cp -f "$TMPDIR/payload/system/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" || abort_install "Copy privapp XML failed"
cp -f "$TMPDIR/payload/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" || abort_install "Copy hiddenapi XML failed"
chmod 0644 "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml"
chown 0:0 "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" 2>/dev/null
chcon u:object_r:system_file:s0 "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" 2>/dev/null

for xml in "$TMPDIR/payload/system/etc/device_features/"*.xml; do
    [ -f "$xml" ] || continue
    base="${{xml##*/}}"
    cp -f "$xml" "$TARGET_ROOT/etc/device_features/$base" || abort_install "Copy $base failed"
    chown 0:0 "$TARGET_ROOT/etc/device_features/$base" 2>/dev/null
    chmod 0644 "$TARGET_ROOT/etc/device_features/$base"
    chcon u:object_r:system_file:s0 "$TARGET_ROOT/etc/device_features/$base" 2>/dev/null
done
chown 0:0 "$TARGET_ROOT/etc/device_features" 2>/dev/null
chmod 0755 "$TARGET_ROOT/etc/device_features"
chcon u:object_r:system_file:s0 "$TARGET_ROOT/etc/device_features" 2>/dev/null

if [ -d "$TMPDIR/payload/system/framework" ]; then
    mkdir -p "$TARGET_ROOT/framework"
    for jar in "$TMPDIR/payload/system/framework/"*.jar; do
        [ -f "$jar" ] || continue
        jbase="${{jar##*/}}"
        cp -f "$jar" "$TARGET_ROOT/framework/$jbase" 2>/dev/null
        chown 0:0 "$TARGET_ROOT/framework/$jbase" 2>/dev/null
        chmod 0644 "$TARGET_ROOT/framework/$jbase"
        chcon u:object_r:system_file:s0 "$TARGET_ROOT/framework/$jbase" 2>/dev/null
    done
fi

if [ -d "$TMPDIR/payload/system/product/overlay" ]; then
    OV_DST="$TARGET_ROOT/overlay"
    if [ "$TARGET_KIND" = "system" ]; then
        if [ -d "$TARGET_ROOT/product/overlay" ] && [ -w "$TARGET_ROOT/product/overlay" ]; then
            OV_DST="$TARGET_ROOT/product/overlay"
        elif [ -d /product/overlay ] && [ -w /product/overlay ]; then
            OV_DST="/product/overlay"
        fi
    fi
    mkdir -p "$OV_DST"
    for ov in "$TMPDIR/payload/system/product/overlay/"*.apk; do
        [ -f "$ov" ] || continue
        obase="${{ov##*/}}"
        cp -f "$ov" "$OV_DST/$obase" 2>/dev/null
        chown 0:0 "$OV_DST/$obase" 2>/dev/null
        chmod 0644 "$OV_DST/$obase"
        chcon u:object_r:system_file:s0 "$OV_DST/$obase" 2>/dev/null
    done
fi

BUILD_PROP="$TARGET_ROOT/build.prop"
[ -f "$BUILD_PROP" ] || BUILD_PROP="$TARGET_ROOT/etc/build.prop"
if [ -f "$BUILD_PROP" ] && [ -w "$BUILD_PROP" ]; then
    for prop_line in \\
        "vendor.camera.aux.packagelist=com.android.camera,com.oplus.camera" \\
        "persist.vendor.camera.privapp.list=com.android.camera,com.oplus.camera" \\
        "persist.vendor.camera.expose.aux=1" \\
        "persist.vendor.cameraid.totalnum=6" \\
        "persist.camera.HAL3.enabled=1" \\
        "persist.vendor.camera.HAL3.enabled=1" \\
        "ro.theme_leica=true" \\
        "ro.theme_customize=LCC" \\
        "ro.miui.notch=1"; do
        key="${{prop_line%%=*}}"
        if ! grep -q "^${{key}}=" "$BUILD_PROP" 2>/dev/null; then
            echo "$prop_line" >> "$BUILD_PROP" 2>/dev/null
        fi
    done
fi

if [ -d /data/resource-cache ] || [ -d /data/system/package_cache ]; then
    rm -rf /data/resource-cache/* /data/system/package_cache/* 2>/dev/null || true
fi

rm -rf "$TMPDIR"
sync
for mpt in "$TARGET_ROOT" /system_root /system /product; do
    mount -o ro,remount "$mpt" 2>/dev/null
done

ui_print "- ZERO /vendor writes · Stock Oplus Camera (com.oplus.camera) untouched"
ui_print "- Done! Reboot to system to use Starlight Leica Camera v5.3 AOSP."
exit 0
"""


def build_recovery_zip(
    apk_path: Path,
    out_zip: Path,
    features_path: Path,
    safe_framework_dir: Path = None,
    safe_overlays_dir: Path = None,
    version: str = "v5.3-starlight",
):
    if not apk_path.is_file():
        raise FileNotFoundError(f"APK not found: {apk_path}")
    if not features_path.is_file():
        raise FileNotFoundError(f"device_features XML not found: {features_path}")

    features_xml = features_path.read_text(encoding="utf-8")
    framework_jars = []
    if safe_framework_dir and safe_framework_dir.is_dir():
        framework_jars = sorted(p for p in safe_framework_dir.glob("*.jar") if p.is_file())

    overlay_apks = []
    if safe_overlays_dir and safe_overlays_dir.is_dir():
        overlay_apks = sorted(p for p in safe_overlays_dir.glob("*.apk") if p.is_file())

    out_zip.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out_zip, "w") as zf:
        write_text_entry(
            zf,
            "META-INF/com/google/android/update-binary",
            make_recovery_update_binary(version),
            executable=True,
        )
        write_text_entry(zf, "META-INF/com/google/android/updater-script", UPDATER_SCRIPT)
        write_text_entry(zf, "payload/system/etc/permissions/privapp-permissions-com.android.camera.xml", PRIVAPP_PERMS_XML)
        write_text_entry(zf, "payload/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml", HIDDENAPI_WHITELIST_XML)
        for fname in DEVICE_FEATURE_NAMES:
            write_text_entry(zf, f"payload/system/etc/device_features/{fname}", features_xml)
        for jar in framework_jars:
            write_binary_entry(
                zf,
                f"payload/system/framework/{jar.name}",
                jar.read_bytes(),
                compress_type=zipfile.ZIP_STORED,
                mode=0o644,
            )
        for ov_apk in overlay_apks:
            write_binary_entry(
                zf,
                f"payload/system/product/overlay/{ov_apk.name}",
                ov_apk.read_bytes(),
                compress_type=zipfile.ZIP_STORED,
                mode=0o644,
            )
        write_binary_entry(
            zf,
            "payload/system/priv-app/MiuiCamera/MiuiCamera.apk",
            apk_path.read_bytes(),
            compress_type=zipfile.ZIP_STORED,
            mode=0o644,
        )

    with zipfile.ZipFile(out_zip, "r") as zchk:
        names = set(zchk.namelist())
        assert zchk.testzip() is None, "Corrupt Recovery ZIP generated!"
        for n in names:
            assert "vendor/" not in n.lower(), f"FORBIDDEN /vendor payload in Recovery ZIP: {n}"
        ub_body = zchk.read("META-INF/com/google/android/update-binary").decode("utf-8", errors="replace")
        assert "setenforce 0" not in ub_body, "FORBIDDEN setenforce 0 found in Recovery update-binary!"
        assert "ro.com.google.lens.oem_camera_package" not in ub_body, (
            "FORBIDDEN Google Lens OEM camera override found in Recovery update-binary!"
        )
        for req in (
            "META-INF/com/google/android/update-binary",
            "META-INF/com/google/android/updater-script",
            "payload/system/etc/permissions/privapp-permissions-com.android.camera.xml",
            "payload/system/etc/device_features/sweetin.xml",
            "payload/system/priv-app/MiuiCamera/MiuiCamera.apk",
        ):
            assert req in names, f"Missing required Recovery ZIP entry: {req}"

    digest = write_sha256(out_zip)
    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(f"[build_recovery_53_zip] SUCCESS: {out_zip} ({size_mb:.1f} MB, zero_vendor=TRUE) sha256={digest}")
    return digest


def main():
    ap = argparse.ArgumentParser(description="Build Starlight Leica Camera v5.3 Recovery-Flashable ZIP")
    ap.add_argument("--apk", required=True, help="Signed 4K-aligned LeicaCamera-5.3-Starlight-signed.apk")
    ap.add_argument("--out-zip", required=True, help="Output Recovery ZIP path")
    ap.add_argument(
        "--device-features",
        default="leica-5.3-port/files/device_features/sweet_features.xml",
        help="Path to sweet/sweetin device_features XML",
    )
    ap.add_argument("--safe-framework-dir", default="", help="Optional safe non-vendor AOSP framework JARs")
    ap.add_argument("--safe-overlays-dir", default="", help="Optional safe camera RRO overlay APKs")
    ap.add_argument("--version", default="v5.3-starlight", help="Release version label")
    args = ap.parse_args()

    build_recovery_zip(
        apk_path=Path(args.apk),
        out_zip=Path(args.out_zip),
        features_path=Path(args.device_features),
        safe_framework_dir=Path(args.safe_framework_dir) if args.safe_framework_dir else None,
        safe_overlays_dir=Path(args.safe_overlays_dir) if args.safe_overlays_dir else None,
        version=args.version,
    )


if __name__ == "__main__":
    main()
