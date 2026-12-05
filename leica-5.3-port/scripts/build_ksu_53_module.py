#!/usr/bin/env python3
"""
KernelSU-Next / KernelSU / SukiSU / APatch / Magisk Priv-App Module Builder
for Starlight Leica Camera v5.3 AOSP (ColorOS 17 · Android 16/17 · sweet / sweetin).

Hard Safety Invariants Enforced for ColorOS 17:
  1. STRICTLY ZERO `/vendor` OVERLAY PATHS!
     All sweet V14 algo engine `.so` libraries (`libmialgoengine.so` + 6 deps + JNI/shims)
     are bundled uncompressed inside `MiuiCamera.apk` (`lib/arm64-v8a/`) and ELF-redirected,
     eliminating the ColorOS 17 `/vendor/lib64` boot freeze permanently!
  2. SELinux Enforcing = 1 ALWAYS untouched (never invokes `setenforce 0`).
  3. Stock Oplus Camera (`com.oplus.camera`) is NEVER touched, disabled, or replaced.
  4. Dual `/system/etc` + `/system/product/etc` placement for privapp-permissions,
     hiddenapi-package-whitelist, and `device_features/{OP595DL1,ossi,sweetin,sweet}.xml`.
  5. Safe Leica + CamX aux properties (`ro.theme_leica=true`, `ro.theme_customize=LCC`,
     `vendor.camera.aux.packagelist=com.android.camera,com.oplus.camera`, etc. — all < 92 bytes).
  6. 3-strike anti-bootloop guard, automatic privileged `/data/app` ENOENT fallback,
     active-only GPU+CPU HUD mirror, clean `uninstall.sh`, and `starlight_diag_53.sh`.

Credits: Starlight.
"""

import argparse
import hashlib
import sys
import zipfile
from pathlib import Path

MODULE_ID = "starlight_leica53_coloros17"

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

SEPOLICY_RULE = """# Starlight Leica Camera v5.3 AOSP · Safe Camera HAL & prop rules (SELinux Enforcing=1 intact)
allow priv_app vendor_default_prop file { read open getattr map }
allow untrusted_app vendor_default_prop file { read open getattr map }
allow system_app vendor_default_prop file { read open getattr map }
allow priv_app hal_camera_default binder { call transfer }
allow hal_camera_default priv_app binder { call transfer }
allow priv_app audio_config_prop file { getattr map open read }
allow priv_app vendor_fp_prop file { getattr map open read }
"""

CUSTOMIZE_SH = """#!/system/bin/sh
# Starlight Leica Camera v5.3 AOSP — KernelSU-Next / KernelSU / SukiSU / APatch Installer
ui_print "- Starlight Leica Camera v5.3 AOSP (ColorOS 17 · sweet/sweetin)"
ui_print "- Zero /vendor overlay (in-APK sweet V14 algo engine bundled)"
ui_print "- Installing MiuiCamera priv-app + dual permissions XML + sweetin device_features"

set_perm_recursive "$MODPATH/system" 0 0 0755 0644
set_perm "$MODPATH/system/priv-app/MiuiCamera" 0 0 0755
set_perm "$MODPATH/system/priv-app/MiuiCamera/MiuiCamera.apk" 0 0 0644
[ -d "$MODPATH/system/etc/device_features" ] && set_perm_recursive "$MODPATH/system/etc/device_features" 0 0 0755 0644
[ -d "$MODPATH/system/product/etc/device_features" ] && set_perm_recursive "$MODPATH/system/product/etc/device_features" 0 0 0755 0644
[ -d "$MODPATH/system/framework" ] && set_perm_recursive "$MODPATH/system/framework" 0 0 0755 0644
[ -d "$MODPATH/system/product/overlay" ] && set_perm_recursive "$MODPATH/system/product/overlay" 0 0 0755 0644
[ -f "$MODPATH/sepolicy.rule" ] && set_perm "$MODPATH/sepolicy.rule" 0 0 0644
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
set_perm "$MODPATH/service.sh" 0 0 0755
[ -f "$MODPATH/uninstall.sh" ] && set_perm "$MODPATH/uninstall.sh" 0 0 0755
[ -f "$MODPATH/starlight_diag_53.sh" ] && set_perm "$MODPATH/starlight_diag_53.sh" 0 0 0755

# Label module files inside MODPATH only (never touches real /system or SELinux enforcing)
chcon -R u:object_r:system_file:s0 "$MODPATH/system" 2>/dev/null

rm -f "$MODPATH/.data_app_installed_sha256" "$MODPATH/.force_self_mount" "$MODPATH/.mount_etc_device_features" 2>/dev/null

ui_print "- Clearing stale resource-cache & package_cache entries"
rm -rf /data/resource-cache/* /data/system/package_cache/* 2>/dev/null || true

# If a plain non-privileged /data/app copy of com.android.camera exists, remove it so reboot
# registers /system/priv-app/MiuiCamera/MiuiCamera.apk with FLAG_PRIVILEGED | SYSTEM_CAMERA.
if command -v dumpsys >/dev/null 2>&1 && command -v pm >/dev/null 2>&1; then
  PKG_FLAGS="$(dumpsys package com.android.camera 2>/dev/null | grep -E 'pkgFlags=|privateFlags=' | head -n 4)"
  if [ -n "$PKG_FLAGS" ] && ! printf '%s\\n' "$PKG_FLAGS" | grep -q 'PRIVILEGED'; then
    ui_print "- Plain non-privileged /data/app com.android.camera detected; cleaning for priv-app registration..."
    pm uninstall com.android.camera >/dev/null 2>&1 || true
  fi
fi

ui_print "- Clean single-layer KernelSU-Next mount + ZERO /vendor overlay verified"
ui_print "- Stock Oplus Camera (com.oplus.camera) untouched"
ui_print "- Reboot to activate Starlight Leica Camera v5.3 AOSP"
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

# Every key & value strictly < 92 bytes; stock com.oplus.camera (and Google Lens OEM prop) NEVER touched!
SYSTEM_PROP = """# Starlight Leica Camera v5.3 AOSP · ColorOS 17 · sweet / sweetin
# Safe Leica + CamX aux/HFR/HAL3 properties (all keys/values < 92 bytes; stock OplusCamera untouched)
vendor.camera.aux.packagelist=com.android.camera,com.oplus.camera
persist.vendor.camera.privapp.list=com.android.camera,com.oplus.camera
persist.vendor.camera.expose.aux=1
persist.vendor.cameraid.totalnum=6
persist.camera.HAL3.enabled=1
persist.vendor.camera.HAL3.enabled=1
ro.theme_leica=true
ro.theme_customize=LCC
ro.miui.notch=1
"""

POST_FS_DATA_SH = """#!/system/bin/sh
# Starlight Leica v5.3 AOSP · 3-Strike Anti-Bootloop Guard + Clean Single-Layer KSU-Next Labeling
# ZERO /vendor overlays · Never weakens SELinux enforcing state!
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

LOG=/data/local/tmp/starlight_leica53_pfd.log
echo "pfd start (count=$COUNT)" > "$LOG" 2>/dev/null

chcon -R u:object_r:system_file:s0 "$MODDIR/system" 2>/dev/null

# Always expose readable sweet/sweetin device_features XML fallback for FeatureParser
if [ -d "$MODDIR/system/etc/device_features" ]; then
    mkdir -p /data/local/tmp/starlight_device_features 2>/dev/null
    cp -f "$MODDIR/system/etc/device_features/"*.xml /data/local/tmp/starlight_device_features/ 2>/dev/null
    chmod 0755 /data/local/tmp/starlight_device_features 2>/dev/null
    chmod 0644 /data/local/tmp/starlight_device_features/*.xml 2>/dev/null
    chcon -R u:object_r:app_data_file:s0 /data/local/tmp/starlight_device_features 2>/dev/null
fi

HAS_NATIVE_MNT=0
if [ -x /data/adb/magisk/magisk ] || [ -x /data/adb/apd ]; then
    HAS_NATIVE_MNT=1
elif [ -x /data/adb/ksud ]; then
    # KernelSU-Next 3.x delegates system/ mounts to an active mount metamodule (e.g. meta-overlayfs / mountify).
    # Only defer when a mount metamodule is actually installed and enabled; otherwise auto-mount on boot #1!
    if [ -d /data/adb/metamodule ] && [ ! -f /data/adb/metamodule/disable ] && [ ! -f /data/adb/metamodule/remove ] && [ -f /data/adb/metamodule/metamount.sh ]; then
        HAS_NATIVE_MNT=1
    elif [ -d /data/adb/modules/mountify ] && [ ! -f /data/adb/modules/mountify/disable ] && [ ! -f /data/adb/modules/mountify/remove ]; then
        HAS_NATIVE_MNT=1
    elif [ -d /data/adb/modules/meta-overlayfs ] && [ ! -f /data/adb/modules/meta-overlayfs/disable ] && [ ! -f /data/adb/modules/meta-overlayfs/remove ]; then
        HAS_NATIVE_MNT=1
    fi
fi

DO_SELF_MOUNT=0
MOUNT_REASON="native_backend"
if [ -f "$MODDIR/.force_self_mount" ]; then
    DO_SELF_MOUNT=1
    MOUNT_REASON="force_self_mount"
elif [ "$HAS_NATIVE_MNT" -eq 0 ]; then
    DO_SELF_MOUNT=1
    MOUNT_REASON="first_boot_no_metamodule"
fi

safe_overlay_mount() {
    src="$1"
    dst="$2"
    mount -t overlay KSU -o "ro,lowerdir=$src:$dst" "$dst" >> "$LOG" 2>&1
    rc=$?
    if [ "$rc" -ne 0 ]; then
        mount -t overlay overlay -o "ro,noatime,lowerdir=$src:$dst" "$dst" >> "$LOG" 2>&1
        rc=$?
    fi
    echo "overlay $dst rc=$rc" >> "$LOG" 2>/dev/null
    return "$rc"
}

if [ "$DO_SELF_MOUNT" -eq 1 ]; then
    echo "running pre-zygote single-layer auto-mount (reason=$MOUNT_REASON, ZERO /vendor mounts)" >> "$LOG" 2>/dev/null
    if [ -d "$MODDIR/system/priv-app" ] && [ ! -f /system/priv-app/MiuiCamera/MiuiCamera.apk ]; then
        safe_overlay_mount "$MODDIR/system/priv-app" /system/priv-app
    fi
    if [ -d "$MODDIR/system/etc" ] && { [ ! -f /system/etc/device_features/sweetin.xml ] || [ ! -f /system/etc/permissions/privapp-permissions-com.android.camera.xml ]; }; then
        safe_overlay_mount "$MODDIR/system/etc" /system/etc
    fi
    if [ -d "$MODDIR/system/product/etc" ] && [ -d /product/etc ] && { [ ! -f /product/etc/device_features/sweetin.xml ] || [ ! -f /product/etc/permissions/privapp-permissions-com.android.camera.xml ]; }; then
        safe_overlay_mount "$MODDIR/system/product/etc" /product/etc
    fi
    if [ -d "$MODDIR/system/framework" ] && ls "$MODDIR/system/framework/"*.jar >/dev/null 2>&1; then
        safe_overlay_mount "$MODDIR/system/framework" /system/framework
    fi
    if [ -d "$MODDIR/system/product/overlay" ] && [ -d /product/overlay ] && ls "$MODDIR/system/product/overlay/"*.apk >/dev/null 2>&1; then
        safe_overlay_mount "$MODDIR/system/product/overlay" /product/overlay
    fi
elif [ -f "$MODDIR/.mount_etc_device_features" ]; then
    echo "running targeted /system/etc + /product/etc permissions & device_features overlay" >> "$LOG" 2>/dev/null
    if [ -d "$MODDIR/system/etc" ] && { [ ! -f /system/etc/device_features/sweetin.xml ] || [ ! -f /system/etc/permissions/privapp-permissions-com.android.camera.xml ]; }; then
        safe_overlay_mount "$MODDIR/system/etc" /system/etc
    fi
    if [ -d "$MODDIR/system/product/etc" ] && [ -d /product/etc ] && { [ ! -f /product/etc/device_features/sweetin.xml ] || [ ! -f /product/etc/permissions/privapp-permissions-com.android.camera.xml ]; }; then
        safe_overlay_mount "$MODDIR/system/product/etc" /product/etc
    fi
else
    echo "deferring cleanly to active mount metamodule/root-manager (single layer, zero /vendor)" >> "$LOG" 2>/dev/null
fi

echo "pfd end (self_mount=$DO_SELF_MOUNT reason=$MOUNT_REASON)" >> "$LOG" 2>/dev/null
"""

SERVICE_SH = """#!/system/bin/sh
# Starlight Leica v5.3 AOSP · Boot Verification, Privileged /data/app ENOENT Fallback & Active-Only GPU Mirror
# Strictly respects SELinux Enforcing=1 and never modifies /system or /vendor!
MODDIR="${0%/*}"
LOG="/data/local/tmp/starlight_leica53_service.log"
PKG="com.android.camera"
MOD_APK="$MODDIR/system/priv-app/MiuiCamera/MiuiCamera.apk"
SYS_APK="/system/priv-app/MiuiCamera/MiuiCamera.apk"

i=0
while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$i" -lt 120 ]; do
    sleep 1
    i=$((i + 1))
done
if [ "$(getprop sys.boot_completed)" = "1" ]; then
    rm -f "$MODDIR/.boot_strikes"
fi

sleep 3
echo "service start: $(date 2>/dev/null)" > "$LOG" 2>/dev/null

if [ -f "$MOD_APK" ] && [ ! -f "$SYS_APK" ]; then
    echo "SYS_APK missing after boot -> arming .force_self_mount for next boot" >> "$LOG" 2>/dev/null
    touch "$MODDIR/.force_self_mount"
fi

if [ -f "$MODDIR/system/etc/device_features/sweetin.xml" ]; then
    if [ ! -f /system/etc/device_features/sweetin.xml ] && [ ! -f /product/etc/device_features/sweetin.xml ]; then
        echo "device_features XML missing after boot -> arming .mount_etc_device_features (APK assets active immediately)" >> "$LOG" 2>/dev/null
        touch "$MODDIR/.mount_etc_device_features"
    else
        echo "device_features XML mounted healthy (/system/etc or /product/etc)" >> "$LOG" 2>/dev/null
    fi
fi

if [ ! -f /system/etc/permissions/privapp-permissions-com.android.camera.xml ] && [ ! -f /product/etc/permissions/privapp-permissions-com.android.camera.xml ]; then
    echo "privapp-permissions XML missing after boot -> arming .mount_etc_device_features" >> "$LOG" 2>/dev/null
    touch "$MODDIR/.mount_etc_device_features"
else
    echo "privapp-permissions XML mounted healthy (/system/etc or /product/etc)" >> "$LOG" 2>/dev/null
fi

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

if [ -f "$MOD_APK" ] && [ ! -f "$MODDIR/.no_data_app_fallback" ]; then
    NEED_FALLBACK=0
    REASON=""

    PM_PATH="$(pm path "$PKG" 2>/dev/null | sed -n '1p' | sed 's/^package://')"
    PKG_DUMP="$(dumpsys package "$PKG" 2>/dev/null)"
    IS_PRIVILEGED=0
    printf '%s\\n' "$PKG_DUMP" | grep -E 'pkgFlags=|privateFlags=' | grep -q 'PRIVILEGED' && IS_PRIVILEGED=1
    echo "initial pm path=$PM_PATH privileged=$IS_PRIVILEGED" >> "$LOG" 2>/dev/null

    if [ "$IS_PRIVILEGED" -eq 0 ]; then
        echo "base package not yet FLAG_PRIVILEGED -> preserving priv-app registration" >> "$LOG" 2>/dev/null
        if [ ! -f "$SYS_APK" ]; then
            touch "$MODDIR/.force_self_mount"
        fi
    else
        [ -f "$MODDIR/.use_data_app_fallback" ] && { NEED_FALLBACK=1; REASON="explicit_flag"; }

        # Helper probe: verify whether /system/priv-app/MiuiCamera/MiuiCamera.apk is readable
        # inside SystemUI's app mount namespace (avoids keeping upgraded users stuck in /data/app).
        SYS_APK_APP_OK=0
        if [ -f "$SYS_APK" ] && [ -n "$BB" ]; then
            SUI_PID="$(pidof com.android.systemui 2>/dev/null | tr ' ' '\\n' | head -n 1)"
            if [ -n "$SUI_PID" ] && [ -r "/proc/$SUI_PID/status" ]; then
                SUI_UID="$(awk '/^Uid:/ {print $2}' "/proc/$SUI_PID/status" 2>/dev/null)"
                if [ -n "$SUI_UID" ]; then
                    PROBE_SYS="$("$BB" nsenter -t "$SUI_PID" -m -r "/proc/$SUI_PID/root" "$BB" setuidgid "$SUI_UID" head -c 2 "$SYS_APK" 2>/dev/null)"
                    PROBE_SYS_RC=$?
                    if [ "$PROBE_SYS_RC" -eq 0 ] && [ "$PROBE_SYS" = "PK" ]; then
                        SYS_APK_APP_OK=1
                    fi
                fi
            fi
        fi

        case "$PM_PATH" in
            /data/app/*)
                if [ "$NEED_FALLBACK" -eq 0 ] && [ "$SYS_APK_APP_OK" -eq 1 ] && printf '%s\\n' "$PKG_DUMP" | grep -q 'Hidden system packages:'; then
                    echo "healthy /system/priv-app mount detected while on /data/app -> reverting system update for full priv-app linker namespace" >> "$LOG" 2>/dev/null
                    REV_OUT="$(pm uninstall-system-updates "$PKG" 2>&1)"
                    REV_RC=$?
                    echo "pm uninstall-system-updates rc=$REV_RC out=[$REV_OUT]" >> "$LOG" 2>/dev/null
                    if [ "$REV_RC" -eq 0 ]; then
                        rm -f "$MODDIR/.data_app_installed_sha256" 2>/dev/null
                        PM_PATH="$(pm path "$PKG" 2>/dev/null | sed -n '1p' | sed 's/^package://')"
                        PKG_DUMP="$(dumpsys package "$PKG" 2>/dev/null)"
                        echo "reverted pm path=$PM_PATH" >> "$LOG" 2>/dev/null
                    else
                        NEED_FALLBACK=1
                        REASON="refresh_existing_data_app"
                    fi
                elif [ "$NEED_FALLBACK" -eq 0 ]; then
                    NEED_FALLBACK=1
                    REASON="refresh_existing_data_app"
                fi
                ;;
        esac
        if [ "$NEED_FALLBACK" -eq 0 ]; then
            if printf '%s\\n' "$PKG_DUMP" | grep -A 5 'Dexopt state:' | grep -q 'location is error'; then
                NEED_FALLBACK=1
                REASON="dexopt_location_error"
            fi
        fi
        if [ "$NEED_FALLBACK" -eq 0 ] && [ -n "$BB" ] && [ -n "$PM_PATH" ]; then
            if [ "$PM_PATH" = "$SYS_APK" ] && [ "$SYS_APK_APP_OK" -eq 1 ]; then
                :
            else
                SUI_PID="$(pidof com.android.systemui 2>/dev/null | tr ' ' '\\n' | head -n 1)"
                if [ -n "$SUI_PID" ] && [ -r "/proc/$SUI_PID/status" ]; then
                    SUI_UID="$(awk '/^Uid:/ {print $2}' "/proc/$SUI_PID/status" 2>/dev/null)"
                    if [ -n "$SUI_UID" ]; then
                        PROBE_OUT="$("$BB" nsenter -t "$SUI_PID" -m -r "/proc/$SUI_PID/root" "$BB" setuidgid "$SUI_UID" head -c 2 "$PM_PATH" 2>/dev/null)"
                        PROBE_RC=$?
                        if [ "$PROBE_RC" -ne 0 ] || [ "$PROBE_OUT" != "PK" ]; then
                            NEED_FALLBACK=1
                            REASON="app_namespace_enoent"
                        fi
                    fi
                fi
            fi
        fi

        if [ "$NEED_FALLBACK" -eq 1 ]; then
            STAMP_FILE="$MODDIR/.data_app_installed_sha256"
            CUR_SHA="$(sha256sum "$MOD_APK" 2>/dev/null | awk '{print $1}')"
            PREV_SHA="$(cat "$STAMP_FILE" 2>/dev/null)"
            ALREADY_ON_DATA=0
            case "$PM_PATH" in /data/app/*) ALREADY_ON_DATA=1 ;; esac

            if [ "$ALREADY_ON_DATA" -eq 1 ] && [ -n "$CUR_SHA" ] && [ "$CUR_SHA" = "$PREV_SHA" ]; then
                echo "data/app privileged update already current" >> "$LOG" 2>/dev/null
            else
                echo "triggering privileged /data/app update fallback (reason=$REASON)" >> "$LOG" 2>/dev/null
                TMP_APK="/data/local/tmp/starlight_leica53_update.apk"
                cp -f "$MOD_APK" "$TMP_APK" 2>/dev/null
                chmod 0644 "$TMP_APK" 2>/dev/null
                chcon u:object_r:shell_data_file:s0 "$TMP_APK" 2>/dev/null
                INST_OUT="$(pm install -r -g --install-reason 0 "$TMP_APK" 2>&1)"
                INST_RC=$?
                rm -f "$TMP_APK" 2>/dev/null
                echo "pm install rc=$INST_RC out=[$INST_OUT]" >> "$LOG" 2>/dev/null
                if [ "$INST_RC" -eq 0 ]; then
                    [ -n "$CUR_SHA" ] && echo "$CUR_SHA" > "$STAMP_FILE" 2>/dev/null
                    (cmd package compile -m speed-profile -f "$PKG" >/dev/null 2>&1) &
                fi
            fi
        else
            echo "pure /system/priv-app mount verified healthy in app namespace!" >> "$LOG" 2>/dev/null
        fi
    fi
fi

for perm in \
    android.permission.CAMERA \
    android.permission.RECORD_AUDIO \
    android.permission.ACCESS_FINE_LOCATION \
    android.permission.ACCESS_COARSE_LOCATION \
    android.permission.READ_EXTERNAL_STORAGE \
    android.permission.WRITE_EXTERNAL_STORAGE \
    android.permission.READ_MEDIA_IMAGES \
    android.permission.READ_MEDIA_VIDEO \
    android.permission.POST_NOTIFICATIONS \
    android.permission.ACCESS_LOCAL_NETWORK; do
    pm grant "$PKG" "$perm" >/dev/null 2>&1
done

# Active-only Adreno GPU + CPU% mirror (zero polling when camera is closed; SELinux Enforcing=1 intact)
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
# Starlight Leica Camera v5.3 AOSP · Clean Module Uninstall
rm -rf /data/resource-cache/* /data/system/package_cache/* 2>/dev/null || true
rm -rf /data/local/tmp/starlight_device_features 2>/dev/null || true
rm -f /data/local/tmp/starlight_leica53_pfd.log /data/local/tmp/starlight_leica53_service.log 2>/dev/null || true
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


def build_ksu_module(
    apk_path: Path,
    out_zip: Path,
    features_path: Path,
    diag_path: Path = None,
    safe_framework_dir: Path = None,
    safe_overlays_dir: Path = None,
    version: str = "v5.3-starlight",
    version_code: int = 53001,
):
    if not apk_path.is_file():
        raise FileNotFoundError(f"APK not found: {apk_path}")
    if not features_path.is_file():
        raise FileNotFoundError(f"device_features XML not found: {features_path}")

    features_xml = features_path.read_text(encoding="utf-8")
    diag_script_text = diag_path.read_text(encoding="utf-8") if (diag_path and diag_path.is_file()) else None
    validate_system_prop(SYSTEM_PROP)

    framework_jars = []
    if safe_framework_dir and safe_framework_dir.is_dir():
        framework_jars = sorted(p for p in safe_framework_dir.glob("*.jar") if p.is_file())

    overlay_apks = []
    if safe_overlays_dir and safe_overlays_dir.is_dir():
        overlay_apks = sorted(p for p in safe_overlays_dir.glob("*.apk") if p.is_file())

    out_zip.parent.mkdir(parents=True, exist_ok=True)

    module_prop = (
        f"id={MODULE_ID}\n"
        f"name=Starlight Leica Camera v5.3 AOSP (ColorOS 17)\n"
        f"version={version}\n"
        f"versionCode={version_code}\n"
        f"author=Starlight\n"
        f"description=Pure Stock-UI Xiaomi Leica Camera v5.3.001500.6 AOSP for ColorOS 17 (sweet/sweetin). "
        f"ZERO /vendor overlay (in-APK sweet V14 algo engine bundled), dual /system+/product permissions & "
        f"device_features, SELinux Enforcing=1 safe, privileged /data/app ENOENT fallback, and nested Starlight settings.\n"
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
            write_text_entry(zf, "starlight_diag_53.sh", diag_script_text, executable=True)
        write_text_entry(zf, "META-INF/com/google/android/update-binary", UPDATE_BINARY, executable=True)
        write_text_entry(zf, "META-INF/com/google/android/updater-script", UPDATER_SCRIPT)

        for base in ("system/etc", "system/product/etc"):
            write_text_entry(zf, f"{base}/permissions/privapp-permissions-com.android.camera.xml", PRIVAPP_PERMS_XML)
            write_text_entry(zf, f"{base}/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml", HIDDENAPI_WHITELIST_XML)
            for fname in DEVICE_FEATURE_NAMES:
                write_text_entry(zf, f"{base}/device_features/{fname}", features_xml)

        for jar in framework_jars:
            write_binary_entry(
                zf,
                f"system/framework/{jar.name}",
                jar.read_bytes(),
                compress_type=zipfile.ZIP_STORED,
                mode=0o644,
            )

        for ov_apk in overlay_apks:
            write_binary_entry(
                zf,
                f"system/product/overlay/{ov_apk.name}",
                ov_apk.read_bytes(),
                compress_type=zipfile.ZIP_STORED,
                mode=0o644,
            )

        write_binary_entry(
            zf,
            "system/priv-app/MiuiCamera/MiuiCamera.apk",
            apk_path.read_bytes(),
            compress_type=zipfile.ZIP_STORED,
            mode=0o644,
        )

    # Hard verification: ZERO /vendor overlay entries and NO setenforce 0!
    with zipfile.ZipFile(out_zip, "r") as zchk:
        names = set(zchk.namelist())
        assert zchk.testzip() is None, "Corrupt KSU ZIP generated!"
        for n in names:
            low = n.lower()
            assert not (
                low.startswith("vendor/")
                or low.startswith("system/vendor/")
                or low.startswith("odm/")
                or low.startswith("system/odm/")
            ), f"FORBIDDEN /vendor overlay entry in KSU module: {n}"
        for sh_name in ("customize.sh", "post-fs-data.sh", "service.sh", "uninstall.sh"):
            body = zchk.read(sh_name).decode("utf-8", errors="replace")
            assert "setenforce 0" not in body, f"FORBIDDEN setenforce 0 found in {sh_name}"
        sys_prop_body = zchk.read("system.prop").decode("utf-8", errors="replace")
        assert "ro.com.google.lens.oem_camera_package" not in sys_prop_body, (
            "FORBIDDEN Google Lens OEM camera override found in system.prop!"
        )
        sepolicy_body = zchk.read("sepolicy.rule").decode("utf-8", errors="replace")
        assert "hal_xiaomi_camera_hwservice" not in sepolicy_body, (
            "FORBIDDEN nonexistent ColorOS SELinux type hal_xiaomi_camera_hwservice in sepolicy.rule!"
        )
        for req in (
            "module.prop",
            "customize.sh",
            "system.prop",
            "sepolicy.rule",
            "post-fs-data.sh",
            "service.sh",
            "uninstall.sh",
            "system/etc/permissions/privapp-permissions-com.android.camera.xml",
            "system/product/etc/permissions/privapp-permissions-com.android.camera.xml",
            "system/etc/device_features/sweetin.xml",
            "system/product/etc/device_features/sweetin.xml",
            "system/priv-app/MiuiCamera/MiuiCamera.apk",
        ):
            assert req in names, f"Missing required KSU entry: {req}"

    digest = write_sha256(out_zip)
    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(
        f"[build_ksu_53_module] SUCCESS: {out_zip} ({size_mb:.1f} MB, "
        f"zero_vendor_overlay=TRUE, framework_jars={len(framework_jars)}, "
        f"overlays={len(overlay_apks)}, diag_bundled={diag_script_text is not None}) sha256={digest}"
    )
    return digest


def main():
    ap = argparse.ArgumentParser(description="Build Starlight Leica Camera v5.3 KernelSU-Next Module ZIP")
    ap.add_argument("--apk", required=True, help="Signed 4K-aligned LeicaCamera-5.3-Starlight-signed.apk")
    ap.add_argument("--out-zip", required=True, help="Output KernelSU module ZIP path")
    ap.add_argument(
        "--device-features",
        default="leica-5.3-port/files/device_features/sweet_features.xml",
        help="Path to sweet/sweetin device_features XML",
    )
    ap.add_argument(
        "--diag-script",
        default="leica-5.3-port/scripts/diagnose_v53.sh",
        help="Path to read-only v5.3 ColorOS 17 diagnostic script",
    )
    ap.add_argument(
        "--safe-framework-dir",
        default="",
        help="Optional directory of safe non-vendor AOSP MIUI framework JARs extracted from v5.3 ZIP",
    )
    ap.add_argument(
        "--safe-overlays-dir",
        default="",
        help="Optional directory of safe camera RRO overlay APKs (e.g. MIUICameraOverlay.apk)",
    )
    ap.add_argument("--version", default="v5.3-starlight", help="Module version string")
    ap.add_argument("--version-code", type=int, default=53001, help="Module integer versionCode")
    args = ap.parse_args()

    build_ksu_module(
        apk_path=Path(args.apk),
        out_zip=Path(args.out_zip),
        features_path=Path(args.device_features),
        diag_path=Path(args.diag_script) if args.diag_script else None,
        safe_framework_dir=Path(args.safe_framework_dir) if args.safe_framework_dir else None,
        safe_overlays_dir=Path(args.safe_overlays_dir) if args.safe_overlays_dir else None,
        version=args.version,
        version_code=args.version_code,
    )


if __name__ == "__main__":
    main()
