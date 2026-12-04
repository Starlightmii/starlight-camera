#!/usr/bin/env python3
"""
Recovery-Flashable ZIP Builder (TWRP / OrangeFox / PitchBlack) for
Starlight Leica Camera v6.4 HyperOS (ColorOS 17 · Android 16/17 · sweet / sweetin).

Automatically installs MiuiCamera.apk, privapp permissions, hiddenapi whitelist,
sweet/sweetin device_features XMLs, and optional staged MIUI vendor libs directly into
a writable /system OR /product partition — zero KernelSU / overlay / namespace mount dependency!
Stock Oplus Camera (com.oplus.camera) is NEVER touched or disabled.

Credits: Starlight.
"""

import argparse
import sys
import zipfile
from pathlib import Path

from build_ksu_64_module import (
    DEVICE_FEATURE_NAMES,
    HIDDENAPI_WHITELIST_XML,
    PRIVAPP_PERMS_XML,
    write_binary_entry,
    write_sha256,
    write_text_entry,
)

UPDATER_SCRIPT = "# Starlight Leica Camera v6.4 Recovery Installer (TWRP / OrangeFox / PitchBlack)\n"


def make_recovery_update_binary(version: str) -> str:
    return f"""#!/sbin/sh
# Starlight Leica Camera {version} — Recovery Installer (TWRP / OrangeFox / PitchBlack)
# Direct /system or /product installation (zero overlay/namespace dependency; stock OplusCamera untouched)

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
        # Check free space (~215 MB needed for APK + XMLs; df -k returns KB)
        free_kb="$(df -k "$cand" 2>/dev/null | tail -n 1 | awk '{{for(i=NF;i>=1;i--) if($i ~ /^[0-9]+%$/ && i>1) {{print $(i-1); exit}}}}')"
        case "$free_kb" in
            ''|*[!0-9]*) return 0 ;;
        esac
        if [ "$free_kb" -ge 215000 ]; then
            return 0
        fi
        ui_print "- Skipping $cand (writable, but only $((free_kb / 1024)) MB free; need ~215 MB)"
    fi
    return 1
}}

ui_print "=========================================="
ui_print " Starlight Leica Camera {version}"
ui_print " ColorOS 17 / Android 17 (sweet/sweetin)"
ui_print " Recovery Direct System/Product Installer"
ui_print "=========================================="

TMPDIR="/tmp/starlight_leica64_rec"
rm -rf "$TMPDIR"
mkdir -p "$TMPDIR" || abort_install "Failed to create $TMPDIR"

ui_print "- Extracting payload..."
unzip -o "$ZIPFILE" "payload/*" -d "$TMPDIR" >/dev/null 2>&1 || abort_install "Failed to unzip payload"

# Mount candidate dynamic / SAR / A-B partitions
for mpt in /system_root /system /mnt/system /product /mnt/product; do
    mount "$mpt" 2>/dev/null
    mount -o rw,remount "$mpt" 2>/dev/null
done

try_literw_ext4_unlock() {{
    # LiteRW-inspired ext4-only shared_blocks unlock fallback (strictly skips EROFS/squashfs/data!)
    command -v e2fsck >/dev/null 2>&1 || return 1
    command -v resize2fs >/dev/null 2>&1 || return 1
    unlocked=0
    for mpt in /system_root /system /mnt/system /product /mnt/product; do
        line="$(awk -v m="$mpt" '$2 == m {{print $1 " " $3; exit}}' /proc/mounts 2>/dev/null)"
        [ -n "$line" ] || continue
        dev="${{line%% *}}"
        fstype="${{line#* }}"
        # Never touch EROFS, squashfs, f2fs, or non-block devices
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
        if command -v blockdev >/dev/null 2>&1; then
            blockdev --setrw "$dev" 2>/dev/null || true
        fi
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

# Auto-select first writable target with enough space: prefer /system, fall back to /product
select_writable_target || true

# If initial mount was RO, attempt LiteRW ext4-only unlock (cleanly skips EROFS partitions)
if [ -z "$TARGET_ROOT" ]; then
    if try_literw_ext4_unlock; then
        select_writable_target || true
    fi
fi

if [ -z "$TARGET_ROOT" ]; then
    ui_print "! Both /system and /product are READ-ONLY (EROFS) or lack ~215 MB free space."
    ui_print "! For EROFS ColorOS 17 ROMs, flash Starlight-LeicaCamera-6.4-ColorOS17-KSU.zip"
    ui_print "! in KernelSU-Next (includes automatic privileged /data/app ENOENT fallback)."
    abort_install "No writable /system or /product partition available"
fi

ui_print "- Selected writable $TARGET_KIND root: $TARGET_ROOT"

# Remove any conflicting copy in the alternate partition if writable so only one base priv-app exists
for alt in /system_root/system /system /product /system_root/product; do
    if [ "$alt" != "$TARGET_ROOT" ] && [ -d "$alt/priv-app/MiuiCamera" ]; then
        rm -rf "$alt/priv-app/MiuiCamera" 2>/dev/null
    fi
done

# Install MiuiCamera priv-app (stock com.oplus.camera is NEVER touched)
ui_print "- Installing MiuiCamera.apk -> $TARGET_ROOT/priv-app/MiuiCamera/"
mkdir -p "$TARGET_ROOT/priv-app/MiuiCamera" || abort_install "mkdir priv-app/MiuiCamera failed"
rm -rf "$TARGET_ROOT/priv-app/MiuiCamera/oat" 2>/dev/null
cp -f "$TMPDIR/payload/system/priv-app/MiuiCamera/MiuiCamera.apk" "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk" \\
    || abort_install "Copy MiuiCamera.apk failed (check free space on $TARGET_ROOT)"
chown 0:0 "$TARGET_ROOT/priv-app/MiuiCamera" "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk" 2>/dev/null
chmod 0755 "$TARGET_ROOT/priv-app/MiuiCamera"
chmod 0644 "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk"
chcon u:object_r:system_file:s0 "$TARGET_ROOT/priv-app/MiuiCamera" "$TARGET_ROOT/priv-app/MiuiCamera/MiuiCamera.apk" 2>/dev/null

# Install privapp permissions & hiddenapi whitelist
ui_print "- Installing privapp-permissions & hiddenapi whitelist..."
mkdir -p "$TARGET_ROOT/etc/permissions" "$TARGET_ROOT/etc/sysconfig"
cp -f "$TMPDIR/payload/system/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" || abort_install "Copy privapp XML failed"
cp -f "$TMPDIR/payload/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" || abort_install "Copy hiddenapi XML failed"
chown 0:0 "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" 2>/dev/null
chmod 0644 "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml"
chcon u:object_r:system_file:s0 "$TARGET_ROOT/etc/permissions/privapp-permissions-com.android.camera.xml" \\
    "$TARGET_ROOT/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" 2>/dev/null

# Install ColorOS 17 sweet/sweetin device_features XMLs
ui_print "- Installing sweet/sweetin device_features XMLs..."
mkdir -p "$TARGET_ROOT/etc/device_features"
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

# Optional: install staged 64-bit MIUI vendor libs if bundled and /vendor is writable
if [ -d "$TMPDIR/payload/vendor/lib64" ] && ls "$TMPDIR/payload/vendor/lib64/"*.so >/dev/null 2>&1; then
    mount /vendor 2>/dev/null
    mount -o rw,remount /vendor 2>/dev/null
    VPROBE="/vendor/.starlight_rw_test"
    if [ -d /vendor/lib64 ] && (echo ok > "$VPROBE" 2>/dev/null && rm -f "$VPROBE" 2>/dev/null); then
        ui_print "- Installing optional MIUI vendor libs into /vendor/lib64..."
        for so in "$TMPDIR/payload/vendor/lib64/"*.so; do
            [ -f "$so" ] || continue
            sobase="${{so##*/}}"
            cp -f "$so" "/vendor/lib64/$sobase" 2>/dev/null
            chown 0:0 "/vendor/lib64/$sobase" 2>/dev/null
            chmod 0644 "/vendor/lib64/$sobase" 2>/dev/null
            chcon u:object_r:vendor_file:s0 "/vendor/lib64/$sobase" 2>/dev/null
            if [ -f /vendor/etc/public.libraries.txt ] && ! grep -qx "$sobase" /vendor/etc/public.libraries.txt 2>/dev/null; then
                echo "$sobase" >> /vendor/etc/public.libraries.txt 2>/dev/null
            fi
        done
    else
        ui_print "- /vendor is read-only; skipping optional MIUI vendor libs (HAL fallbacks active)"
    fi
fi

# Apply safe sweet/sweetin aux camera props into build.prop if writable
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
        "ro.miui.notch=1"; do
        key="${{prop_line%%=*}}"
        if ! grep -q "^${{key}}=" "$BUILD_PROP" 2>/dev/null; then
            echo "$prop_line" >> "$BUILD_PROP" 2>/dev/null
        fi
    done
    ui_print "- Verified ColorOS 17 aux camera properties in $BUILD_PROP"
fi

# Clear stale Android resource & package caches (HolyBear pattern) if /data is mounted
if [ -d /data/resource-cache ] || [ -d /data/system/package_cache ]; then
    ui_print "- Clearing stale /data/resource-cache & /data/system/package_cache..."
    rm -rf /data/resource-cache/* /data/system/package_cache/* 2>/dev/null || true
fi

rm -rf "$TMPDIR"
sync
for mpt in "$TARGET_ROOT" /system_root /system /product /vendor; do
    mount -o ro,remount "$mpt" 2>/dev/null
done

ui_print "- Stock Oplus Camera (com.oplus.camera) untouched"
ui_print "- Done! Reboot to system to use Starlight Leica Camera v6.4."
exit 0
"""


def main():
    ap = argparse.ArgumentParser(
        description="Build Starlight Leica Camera v6.4 Recovery-Flashable ZIP (TWRP/OrangeFox)"
    )
    ap.add_argument("--apk", required=True, help="Signed 4K-aligned LeicaCamera-6.4-Starlight-signed.apk")
    ap.add_argument("--out-zip", required=True, help="Output Recovery ZIP path")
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
    ap.add_argument("--version", default="v6.4-starlight", help="Release version label")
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

    vendor_libs = []
    vdir = Path(args.vendor_libs_dir)
    if vdir.is_dir():
        vendor_libs = sorted(p for p in vdir.iterdir() if p.is_file() and p.suffix == ".so")

    out_zip = Path(args.out_zip)
    out_zip.parent.mkdir(parents=True, exist_ok=True)

    with zipfile.ZipFile(out_zip, "w") as zf:
        write_text_entry(
            zf,
            "META-INF/com/google/android/update-binary",
            make_recovery_update_binary(args.version),
            executable=True,
        )
        write_text_entry(zf, "META-INF/com/google/android/updater-script", UPDATER_SCRIPT)
        write_text_entry(
            zf,
            "payload/system/etc/permissions/privapp-permissions-com.android.camera.xml",
            PRIVAPP_PERMS_XML,
        )
        write_text_entry(
            zf,
            "payload/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            HIDDENAPI_WHITELIST_XML,
        )
        for fname in DEVICE_FEATURE_NAMES:
            write_text_entry(zf, f"payload/system/etc/device_features/{fname}", features_xml)

        for so_path in vendor_libs:
            write_binary_entry(
                zf,
                f"payload/vendor/lib64/{so_path.name}",
                so_path.read_bytes(),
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
        for req in (
            "META-INF/com/google/android/update-binary",
            "META-INF/com/google/android/updater-script",
            "payload/system/etc/permissions/privapp-permissions-com.android.camera.xml",
            "payload/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            "payload/system/etc/device_features/OP595DL1.xml",
            "payload/system/etc/device_features/ossi.xml",
            "payload/system/etc/device_features/sweetin.xml",
            "payload/system/etc/device_features/sweet.xml",
            "payload/system/priv-app/MiuiCamera/MiuiCamera.apk",
        ):
            assert req in names, f"Missing required Recovery ZIP entry: {req}"

    digest = write_sha256(out_zip)
    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(
        f"[build_recovery_64_zip] SUCCESS: {out_zip} ({size_mb:.1f} MB, "
        f"system+product_fallback=true, device_features=4, vendor_libs={len(vendor_libs)}) sha256={digest}"
    )


if __name__ == "__main__":
    main()
