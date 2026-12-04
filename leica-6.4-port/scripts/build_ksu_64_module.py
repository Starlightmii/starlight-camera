#!/usr/bin/env python3
"""
All-in-One KernelSU-Next / KernelSU / SukiSU Nova / APatch / Magisk Priv-App Module Builder
for Starlight Leica Camera v6.4 HyperOS (ColorOS 17 · Android 16/17 · sweet / sweetin).

Key reliability fixes for ColorOS 17 + KernelSU-Next 3.0.0 (SELinux Enforcing = 1 untouched):
  - Explicit u:object_r:system_file:s0 labeling on module system/ files (never adb_data_file)
  - Clean single-layer KSU-Next mounting (no competing post-fs-data overlays that shadow
    /system/etc/permissions or /system/etc/sysconfig)
  - Dual placement of privapp-permissions & hiddenapi-package-whitelist XMLs in BOTH
    /system/etc/... AND /system/product/etc/... so SystemConfig always grants SYSTEM_CAMERA
  - Automatic privileged /data/app update fallback in service.sh: if app-range UIDs
    (systemui / com.android.camera) hit ENOENT on /system/priv-app overlays or dexopt reports
    [location is error], installs the identical signed APK via `pm install -r -g` on native
    f2fs /data/app while preserving FLAG_SYSTEM | FLAG_PRIVILEGED | SYSTEM_CAMERA!
  - Bundled read-only diagnostic script (starlight_diag_enoent.sh) for live H1/F10/F12 checks
  - Stock Oplus Camera (com.oplus.camera) is NEVER touched or disabled!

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
# Starlight Leica Camera v6.4 HyperOS — KernelSU-Next / KernelSU / SukiSU / APatch Installer
ui_print "- Starlight Leica Camera 6.4 (ColorOS 17)"
ui_print "- Installing MiuiCamera priv-app + dual permissions XML + sweetin device_features"

set_perm_recursive "$MODPATH/system" 0 0 0755 0644
set_perm "$MODPATH/system/priv-app/MiuiCamera" 0 0 0755
set_perm "$MODPATH/system/priv-app/MiuiCamera/MiuiCamera.apk" 0 0 0644
[ -d "$MODPATH/system/etc/device_features" ] && set_perm_recursive "$MODPATH/system/etc/device_features" 0 0 0755 0644
[ -d "$MODPATH/system/product/etc/device_features" ] && set_perm_recursive "$MODPATH/system/product/etc/device_features" 0 0 0755 0644
[ -d "$MODPATH/system/vendor/lib64" ] && set_perm_recursive "$MODPATH/system/vendor/lib64" 0 0 0755 0644
[ -f "$MODPATH/sepolicy.rule" ] && set_perm "$MODPATH/sepolicy.rule" 0 0 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
[ -f "$MODPATH/uninstall.sh" ] && set_perm "$MODPATH/uninstall.sh" 0 0 0755
[ -f "$MODPATH/starlight_diag_enoent.sh" ] && set_perm "$MODPATH/starlight_diag_enoent.sh" 0 0 0755

# Label module files inside MODPATH (never modifies real /system or SELinux enforcing state)
chcon -R u:object_r:system_file:s0 "$MODPATH/system" 2>/dev/null
[ -d "$MODPATH/system/vendor/lib64" ] && chcon -R u:object_r:vendor_file:s0 "$MODPATH/system/vendor/lib64" 2>/dev/null

# Clear stale /data/app update stamp so service.sh refreshes it cleanly if fallback is needed
rm -f "$MODPATH/.data_app_installed_sha256" 2>/dev/null

# Clear stale Android resource & package caches (HolyBear pattern) so SystemConfig / priv-app XMLs reload cleanly
ui_print "- Clearing stale resource-cache & package_cache entries"
rm -rf /data/resource-cache/* /data/system/package_cache/* 2>/dev/null || true

# Fix §4 plain /data/app install bug: if com.android.camera was previously installed as a plain
# non-privileged /data/app app (no FLAG_SYSTEM / FLAG_PRIVILEGED), uninstall it once so reboot
# registers /system/priv-app/MiuiCamera/MiuiCamera.apk with SYSTEM_CAMERA & signature permissions!
if command -v dumpsys >/dev/null 2>&1 && command -v pm >/dev/null 2>&1; then
  PKG_FLAGS="$(dumpsys package com.android.camera 2>/dev/null | grep -E 'pkgFlags=|privateFlags=' | head -n 4)"
  if [ -n "$PKG_FLAGS" ] && ! printf '%s\n' "$PKG_FLAGS" | grep -q 'PRIVILEGED'; then
    ui_print "- Plain non-privileged /data/app com.android.camera detected (missing FLAG_PRIVILEGED)."
    ui_print "- Removing plain /data/app copy so reboot registers priv-app with SYSTEM_CAMERA..."
    pm uninstall com.android.camera >/dev/null 2>&1 || true
  fi
fi

ui_print "- Clean single-layer KernelSU-Next mount + FLAG_PRIVILEGED guard enabled"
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
persist.vendor.cameraid.totalnum=6
persist.camera.HAL3.enabled=1
persist.vendor.camera.HAL3.enabled=1
ro.miui.notch=1
"""

POST_FS_DATA_SH = """#!/system/bin/sh
# Starlight Leica v6.4 · 3-Strike Anti-Bootloop Guard + Clean KSU-Next Labeling
# Never weakens SELinux enforcing state and never creates duplicate stacked overlays on KSU-Next!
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

LOG=/data/local/tmp/starlight_leica_pfd.log
echo "pfd start (count=$COUNT)" > "$LOG" 2>/dev/null

# Ensure module payload carries system_file context before KSU mounts it (never touches real /system)
chcon -R u:object_r:system_file:s0 "$MODDIR/system" 2>/dev/null
[ -d "$MODDIR/system/vendor/lib64" ] && chcon -R u:object_r:vendor_file:s0 "$MODDIR/system/vendor/lib64" 2>/dev/null

# Always expose readable sweet/sweetin device_features XML fallback for StarlightFeatureCompat
if [ -d "$MODDIR/system/etc/device_features" ]; then
    mkdir -p /data/local/tmp/starlight_device_features 2>/dev/null
    cp -f "$MODDIR/system/etc/device_features/"*.xml /data/local/tmp/starlight_device_features/ 2>/dev/null
    chmod 0755 /data/local/tmp/starlight_device_features 2>/dev/null
    chmod 0644 /data/local/tmp/starlight_device_features/*.xml 2>/dev/null
    chcon -R u:object_r:app_data_file:s0 /data/local/tmp/starlight_device_features 2>/dev/null
fi

# Clean single-layer mounting policy:
# On KernelSU-Next / Magisk / APatch / metamodule setups, let the root manager mount $MODDIR/system
# natively so we NEVER stack competing overlays over /system/priv-app or shadow /system/etc/*.
# Only run manual pre-zygote overlay self-mount when explicitly flagged by service.sh (.force_self_mount)
# on non-mounting raw-KSU/SukiSU builds, or if no root manager binary exists.
DO_SELF_MOUNT=0
if [ -f "$MODDIR/.force_self_mount" ]; then
    DO_SELF_MOUNT=1
elif [ ! -x /data/adb/ksud ] && [ ! -x /data/adb/magisk/magisk ] && [ ! -x /data/adb/apd ]; then
    DO_SELF_MOUNT=1
fi

if [ "$DO_SELF_MOUNT" -eq 1 ]; then
    echo "running raw-KSU pre-zygote self-mount fallback" >> "$LOG" 2>/dev/null
    if [ -d "$MODDIR/system/priv-app" ] && [ ! -f /system/priv-app/MiuiCamera/MiuiCamera.apk ]; then
        mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/priv-app:/system/priv-app" /system/priv-app >> "$LOG" 2>&1
        echo "priv-app mount rc=$?" >> "$LOG" 2>/dev/null
    fi
    # Overlay /system/etc directly (always exists on ColorOS) so permissions/, sysconfig/,
    # AND new /system/etc/device_features/{OP595DL1,ossi,sweetin,sweet}.xml all mount cleanly
    # in a single layer even when /system/etc/device_features does not exist on stock ColorOS!
    if [ -d "$MODDIR/system/etc" ] && { [ ! -f /system/etc/device_features/sweetin.xml ] || [ ! -f /system/etc/permissions/privapp-permissions-com.android.camera.xml ]; }; then
        mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/etc:/system/etc" /system/etc >> "$LOG" 2>&1
        echo "system/etc (permissions+sysconfig+device_features) mount rc=$?" >> "$LOG" 2>/dev/null
    fi
    if [ -d "$MODDIR/system/product/etc" ] && [ -d /product/etc ] && [ ! -f /product/etc/device_features/sweetin.xml ]; then
        mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/product/etc:/product/etc" /product/etc >> "$LOG" 2>&1
        echo "product/etc (dual permissions+device_features) mount rc=$?" >> "$LOG" 2>/dev/null
    fi
    if [ -d "$MODDIR/system/vendor/lib64" ] && ls "$MODDIR/system/vendor/lib64/"*.so >/dev/null 2>&1; then
        FIRST_SO="$(ls "$MODDIR/system/vendor/lib64/"*.so 2>/dev/null | head -n 1)"
        FIRST_NAME="${FIRST_SO##*/}"
        if [ -n "$FIRST_NAME" ] && [ ! -f "/vendor/lib64/$FIRST_NAME" ] && [ -d /vendor/lib64 ]; then
            mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/vendor/lib64:/vendor/lib64" /vendor/lib64 >> "$LOG" 2>&1
            echo "vendor/lib64 mount rc=$?" >> "$LOG" 2>/dev/null
        fi
    fi
elif [ -f "$MODDIR/.mount_etc_device_features" ]; then
    echo "running targeted /system/etc + /product/etc device_features overlay (priv-app kept native)" >> "$LOG" 2>/dev/null
    if [ -d "$MODDIR/system/etc" ] && [ ! -f /system/etc/device_features/sweetin.xml ]; then
        mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/etc:/system/etc" /system/etc >> "$LOG" 2>&1
        echo "targeted system/etc device_features mount rc=$?" >> "$LOG" 2>/dev/null
    fi
    if [ -d "$MODDIR/system/product/etc" ] && [ -d /product/etc ] && [ ! -f /product/etc/device_features/sweetin.xml ]; then
        mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/product/etc:/product/etc" /product/etc >> "$LOG" 2>&1
        echo "targeted product/etc device_features mount rc=$?" >> "$LOG" 2>/dev/null
    fi
else
    echo "deferring cleanly to native KernelSU-Next/root-manager mount (single layer)" >> "$LOG" 2>/dev/null
fi

echo "pfd end" >> "$LOG" 2>/dev/null
"""

SERVICE_SH = """#!/system/bin/sh
# Starlight Leica v6.4 · Boot Verification, Privileged /data/app ENOENT Fallback & Active-Only GPU Mirror
# Strictly respects SELinux Enforcing=1 and never modifies /system!
MODDIR="${0%/*}"
LOG="/data/local/tmp/starlight_leica_service.log"
PKG="com.android.camera"
MOD_APK="$MODDIR/system/priv-app/MiuiCamera/MiuiCamera.apk"
SYS_APK="/system/priv-app/MiuiCamera/MiuiCamera.apk"

# Wait for clean boot completion before clearing anti-bootloop strike counter
i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$i" -lt 120 ]; do
    sleep 1
    i=$((i + 1))
done
if [ "$(getprop sys.boot_completed)" = "1" ]; then
    rm -f "$MODDIR/.boot_strikes"
fi

# Give PackageManager and SystemUI a moment to settle
sleep 3
echo "service start: $(date 2>/dev/null)" > "$LOG" 2>/dev/null

# Detect whether KSU natively mounted the priv-app APK; if completely missing on a raw SukiSU setup,
# arm .force_self_mount for next boot while still healing this boot via /data/app if possible.
if [ -f "$MOD_APK" ] && [ ! -f "$SYS_APK" ]; then
    echo "SYS_APK missing after boot -> arming .force_self_mount for next boot" >> "$LOG" 2>/dev/null
    touch "$MODDIR/.force_self_mount"
elif [ -f "$SYS_APK" ] && [ -f "$MODDIR/.force_self_mount" ]; then
    echo "SYS_APK visible with .force_self_mount" >> "$LOG" 2>/dev/null
fi

# Verify /system/etc/device_features mounted (ColorOS lacks stock /system/etc/device_features dir);
# if native KSU skipped it, arm targeted /system/etc + /product/etc overlay without touching priv-app!
if [ -f "$MODDIR/system/etc/device_features/sweetin.xml" ]; then
    if [ ! -f /system/etc/device_features/sweetin.xml ] && [ ! -f /product/etc/device_features/sweetin.xml ]; then
        echo "device_features XML missing after boot -> arming .mount_etc_device_features for next boot" >> "$LOG" 2>/dev/null
        touch "$MODDIR/.mount_etc_device_features"
    else
        echo "device_features XML mounted healthy (/system/etc or /product/etc)" >> "$LOG" 2>/dev/null
    fi
fi

# Locate busybox for root-switched app-namespace probe (H1/F12 check)
BB=""
for cand in /data/adb/ksu/bin/busybox /data/adb/magisk/busybox /data/adb/ap/bin/busybox /system/xbin/busybox /system/bin/busybox; do
    if [ -x "$cand" ]; then
        BB="$cand"
        break
    fi
done
if [ -z "$BB" ] && command -v busybox >/dev/null 2>&1; then
    BB="$(command -v busybox)"
fi

# Automatic Privileged /data/app Update Fallback:
# On ColorOS 17 + KernelSU-Next, system_server (UID 1000) scans /system/priv-app/MiuiCamera/MiuiCamera.apk
# and grants FLAG_SYSTEM | FLAG_PRIVILEGED, but app-range UIDs (>=10000: com.android.camera & systemui)
# can get ENOENT on overlay mounts or dexopt can fail with [location is error].
# Installing the identical signed APK via `pm install -r -g` places runtime reads on native f2fs /data/app
# while preserving FLAG_SYSTEM | FLAG_PRIVILEGED | SYSTEM_CAMERA!
if [ -f "$MOD_APK" ] && [ ! -f "$MODDIR/.no_data_app_fallback" ]; then
    NEED_FALLBACK=0
    REASON=""

    PM_PATH="$(pm path "$PKG" 2>/dev/null | sed -n '1p' | sed 's/^package://')"
    PKG_DUMP="$(dumpsys package "$PKG" 2>/dev/null)"
    IS_PRIVILEGED=0
    printf '%s\n' "$PKG_DUMP" | grep -E 'pkgFlags=|privateFlags=' | grep -q 'PRIVILEGED' && IS_PRIVILEGED=1
    echo "initial pm path=$PM_PATH privileged=$IS_PRIVILEGED" >> "$LOG" 2>/dev/null

    # Guard against creating a non-privileged plain /data/app install (missing SYSTEM_CAMERA):
    # Only run /data/app update fallback AFTER system_server has registered the base priv-app
    # with FLAG_SYSTEM | FLAG_PRIVILEGED!
    if [ "$IS_PRIVILEGED" -eq 0 ]; then
        echo "base package not yet FLAG_PRIVILEGED -> skipping /data/app fallback to preserve priv-app registration" >> "$LOG" 2>/dev/null
        if [ ! -f "$SYS_APK" ]; then
            touch "$MODDIR/.force_self_mount"
            echo "armed .force_self_mount so next boot mounts /system/priv-app before zygote" >> "$LOG" 2>/dev/null
        fi
    else
        if [ -f "$MODDIR/.use_data_app_fallback" ]; then
            NEED_FALLBACK=1
            REASON="explicit_flag"
        fi

        case "$PM_PATH" in
            /data/app/*)
                NEED_FALLBACK=1
                REASON="refresh_existing_data_app"
                ;;
        esac

        # Check dexopt health (F4: [location is error])
        if [ "$NEED_FALLBACK" -eq 0 ]; then
            if printf '%s\n' "$PKG_DUMP" | grep -A 5 'Dexopt state:' | grep -q 'location is error'; then
                NEED_FALLBACK=1
                REASON="dexopt_location_error_F4"
            fi
        fi

        # Root-switched app-namespace probe via systemui real UID (H1/F12 check)
        if [ "$NEED_FALLBACK" -eq 0 ] && [ -n "$BB" ] && [ -n "$PM_PATH" ]; then
            SUI_PID="$(pidof com.android.systemui 2>/dev/null | tr ' ' '\n' | head -n 1)"
            if [ -n "$SUI_PID" ] && [ -r "/proc/$SUI_PID/status" ]; then
                SUI_UID="$(awk '/^Uid:/ {print $2}' "/proc/$SUI_PID/status" 2>/dev/null)"
                if [ -n "$SUI_UID" ]; then
                    PROBE_OUT="$("$BB" nsenter -t "$SUI_PID" -m -r "/proc/$SUI_PID/root" "$BB" setuidgid "$SUI_UID" head -c 2 "$PM_PATH" 2>/dev/null)"
                    PROBE_RC=$?
                    echo "systemui(pid=$SUI_PID uid=$SUI_UID) root-switched probe rc=$PROBE_RC out=[$PROBE_OUT]" >> "$LOG" 2>/dev/null
                    if [ "$PROBE_RC" -ne 0 ] || [ "$PROBE_OUT" != "PK" ]; then
                        NEED_FALLBACK=1
                        REASON="app_namespace_enoent_H1_F12"
                    fi
                fi
            fi
        fi

        if [ "$NEED_FALLBACK" -eq 1 ]; then
            STAMP_FILE="$MODDIR/.data_app_installed_sha256"
            CUR_SHA="$(sha256sum "$MOD_APK" 2>/dev/null | awk '{print $1}')"
            PREV_SHA="$(cat "$STAMP_FILE" 2>/dev/null)"
            ALREADY_ON_DATA=0
            case "$PM_PATH" in
                /data/app/*) ALREADY_ON_DATA=1 ;;
            esac

            if [ "$ALREADY_ON_DATA" -eq 1 ] && [ -n "$CUR_SHA" ] && [ "$CUR_SHA" = "$PREV_SHA" ]; then
                echo "data/app privileged update already current (sha=${CUR_SHA})" >> "$LOG" 2>/dev/null
            else
                echo "triggering privileged /data/app update fallback (reason=$REASON)" >> "$LOG" 2>/dev/null
                TMP_APK="/data/local/tmp/starlight_leica64_update.apk"
                cp -f "$MOD_APK" "$TMP_APK" 2>/dev/null
                chmod 0644 "$TMP_APK" 2>/dev/null
                chcon u:object_r:shell_data_file:s0 "$TMP_APK" 2>/dev/null
                INST_OUT="$(pm install -r -g --install-reason 0 "$TMP_APK" 2>&1)"
                INST_RC=$?
                rm -f "$TMP_APK" 2>/dev/null
                echo "pm install rc=$INST_RC out=[$INST_OUT]" >> "$LOG" 2>/dev/null
                if [ "$INST_RC" -eq 0 ]; then
                    [ -n "$CUR_SHA" ] && echo "$CUR_SHA" > "$STAMP_FILE" 2>/dev/null
                    NEW_PATH="$(pm path "$PKG" 2>/dev/null | sed -n '1p' | sed 's/^package://')"
                    echo "active pm path after fallback=$NEW_PATH (FLAG_PRIVILEGED preserved)" >> "$LOG" 2>/dev/null
                    (cmd package compile -m speed-profile -f "$PKG" >/dev/null 2>&1) &
                fi
            fi
        else
            echo "pure /system/priv-app mount verified healthy in app namespace!" >> "$LOG" 2>/dev/null
        fi
    fi
fi

# Ensure core runtime permissions are granted cleanly (non-fatal)
for perm in \
    android.permission.CAMERA \
    android.permission.RECORD_AUDIO \
    android.permission.ACCESS_FINE_LOCATION \
    android.permission.ACCESS_COARSE_LOCATION \
    android.permission.READ_MEDIA_IMAGES \
    android.permission.READ_MEDIA_VIDEO \
    android.permission.POST_NOTIFICATIONS \
    android.permission.ACCESS_LOCAL_NETWORK; do
    pm grant "$PKG" "$perm" >/dev/null 2>&1
done

# Active-only Adreno GPU + CPU% mirror (zero polling when com.android.camera is closed; SELinux Enforcing untouched)
GPU_BUSY="/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"
GPU_CLK="/sys/class/kgsl/kgsl-3d0/gpuclk"
MIRROR_DEV="/dev/starlight_gpu_stat"
MIRROR_TMP="/data/local/tmp/starlight_gpu_stat"

(
    PREV_CPU_TOT=0
    PREV_CPU_IDLE=0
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
            CPU_TOK=""
            if [ -r /proc/stat ]; then
                CPU_LINE="$(head -n 1 /proc/stat 2>/dev/null)"
                set -- $CPU_LINE
                if [ "$1" = "cpu" ] && [ -n "$5" ]; then
                    U="${2:-0}"; N="${3:-0}"; S="${4:-0}"; ID="${5:-0}"
                    IO="${6:-0}"; IR="${7:-0}"; SI="${8:-0}"
                    CUR_TOT=$((U + N + S + ID + IO + IR + SI))
                    CUR_IDLE=$((ID + IO))
                    if [ "$PREV_CPU_TOT" -gt 0 ] && [ "$CUR_TOT" -gt "$PREV_CPU_TOT" ]; then
                        DTOT=$((CUR_TOT - PREV_CPU_TOT))
                        DIDLE=$((CUR_IDLE - PREV_CPU_IDLE))
                        [ "$DIDLE" -lt 0 ] && DIDLE=0
                        CPU_PCT=$(( (DTOT - DIDLE) * 100 / DTOT ))
                        [ "$CPU_PCT" -lt 0 ] && CPU_PCT=0
                        [ "$CPU_PCT" -gt 100 ] && CPU_PCT=100
                        CPU_TOK=" cpu=${CPU_PCT}"
                    fi
                    PREV_CPU_TOT="$CUR_TOT"
                    PREV_CPU_IDLE="$CUR_IDLE"
                fi
            fi
            LINE="busy=${BUSY} freq=${FREQ_MHZ}${CPU_TOK}"
            echo "$LINE" > "$MIRROR_DEV" 2>/dev/null
            chmod 0644 "$MIRROR_DEV" 2>/dev/null
            chcon u:object_r:app_data_file:s0 "$MIRROR_DEV" 2>/dev/null
            echo "$LINE" > "$MIRROR_TMP" 2>/dev/null
            chmod 0644 "$MIRROR_TMP" 2>/dev/null
            sleep 1
        else
            PREV_CPU_TOT=0
            PREV_CPU_IDLE=0
            sleep 4
        fi
    done
) &
"""

UNINSTALL_SH = """#!/system/bin/sh
# Starlight Leica Camera v6.4 · Clean Module Uninstall (HolyBear cache cleanup pattern)
# Never modifies SELinux enforcing state or touches stock Oplus Camera (com.oplus.camera).
rm -rf /data/resource-cache/* /data/system/package_cache/* 2>/dev/null || true
rm -rf /data/local/tmp/starlight_device_features 2>/dev/null || true
rm -f /data/local/tmp/starlight_leica_pfd.log /data/local/tmp/starlight_leica_service.log 2>/dev/null || true
rm -f /data/local/tmp/starlight_gpu_stat /dev/starlight_gpu_stat 2>/dev/null || true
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
    ap = argparse.ArgumentParser(description="Build Starlight Leica Camera v6.4 KernelSU-Next Module ZIP")
    ap.add_argument("--apk", required=True, help="Signed 4K-aligned LeicaCamera-6.4-Starlight-signed.apk")
    ap.add_argument("--out-zip", required=True, help="Output KernelSU module ZIP path")
    ap.add_argument(
        "--device-features",
        default="leica-6.4-port/files/device_features/sweet_features.xml",
        help="Path to sweet/sweetin device_features XML",
    )
    ap.add_argument(
        "--diag-script",
        default="leica-6.4-port/scripts/diagnose_enoent.sh",
        help="Path to read-only ColorOS 17 ENOENT diagnostic shell script",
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

    diag_path = Path(args.diag_script)
    diag_script_text = diag_path.read_text(encoding="utf-8") if diag_path.is_file() else None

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
        f"description=Pure Stock-UI Xiaomi Leica Camera v6.4 HyperOS for ColorOS 17 (sweet/sweetin). "
        f"Clean single-layer KernelSU-Next mount, dual /system+/product privapp XMLs, SELinux Enforcing-safe "
        f"labels, automatic privileged /data/app ENOENT fallback, bundled diagnostic script, and nested Starlight settings.\n"
    )

    with zipfile.ZipFile(out_zip, "w") as zf:
        write_text_entry(zf, "module.prop", module_prop)
        write_text_entry(zf, "customize.sh", CUSTOMIZE_SH, executable=True)
        write_text_entry(zf, "system.prop", SYSTEM_PROP)
        write_text_entry(zf, "sepolicy.rule", SEPOLICY_RULE)
        write_text_entry(zf, "post-fs-data.sh", POST_FS_DATA_SH, executable=True)
        write_text_entry(zf, "service.sh", SERVICE_SH, executable=True)
        write_text_entry(zf, "uninstall.sh", UNINSTALL_SH, executable=True)
        if diag_script_text is not None:
            write_text_entry(zf, "starlight_diag_enoent.sh", diag_script_text, executable=True)
        write_text_entry(zf, "META-INF/com/google/android/update-binary", UPDATE_BINARY, executable=True)
        write_text_entry(zf, "META-INF/com/google/android/updater-script", UPDATER_SCRIPT)

        # Dual placement (/system/etc + /system/product/etc) prevents F3 vanishing XMLs
        for base in ("system/etc", "system/product/etc"):
            write_text_entry(
                zf,
                f"{base}/permissions/privapp-permissions-com.android.camera.xml",
                PRIVAPP_PERMS_XML,
            )
            write_text_entry(
                zf,
                f"{base}/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
                HIDDENAPI_WHITELIST_XML,
            )

        for base in ("system/etc", "system/product/etc"):
            for fname in DEVICE_FEATURE_NAMES:
                write_text_entry(zf, f"{base}/device_features/{fname}", features_xml)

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
            "uninstall.sh",
            "META-INF/com/google/android/update-binary",
            "META-INF/com/google/android/updater-script",
            "system/etc/permissions/privapp-permissions-com.android.camera.xml",
            "system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            "system/product/etc/permissions/privapp-permissions-com.android.camera.xml",
            "system/product/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
            "system/etc/device_features/OP595DL1.xml",
            "system/etc/device_features/ossi.xml",
            "system/etc/device_features/sweetin.xml",
            "system/etc/device_features/sweet.xml",
            "system/product/etc/device_features/OP595DL1.xml",
            "system/product/etc/device_features/ossi.xml",
            "system/product/etc/device_features/sweetin.xml",
            "system/product/etc/device_features/sweet.xml",
            "system/priv-app/MiuiCamera/MiuiCamera.apk",
        ):
            assert req in names, f"Missing required KSU root entry: {req}"
        if diag_script_text is not None:
            assert "starlight_diag_enoent.sh" in names

    digest = write_sha256(out_zip)
    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(
        f"[build_ksu_64_module] SUCCESS: {out_zip} ({size_mb:.1f} MB, "
        f"dual_etc_xmls=2, device_features=8, vendor_libs={len(vendor_libs)}, "
        f"diag_bundled={diag_script_text is not None}) sha256={digest}"
    )


if __name__ == "__main__":
    main()
