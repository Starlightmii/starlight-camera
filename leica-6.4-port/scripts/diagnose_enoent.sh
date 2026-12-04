#!/system/bin/sh
# Starlight Leica Camera v6.4 — Read-Only ColorOS 17 ENOENT & Namespace Diagnostic
#
# STRICT INVARIANTS:
#   - 100% READ-ONLY against /system, mounts, and SELinux (NEVER changes Enforcing state!)
#   - NEVER runs setenforce, NEVER edits /system, NEVER runs pkill -f, NEVER reboots
#   - Resolves H1/F8 (nsenter -r), F10/H4 (unfreeze without force-stop), F12 (systemui UID),
#     F3 (etc/permissions + etc/sysconfig visibility), F4 (dexopt), and SELinux file labels.
#
# Usage (from adb shell with root):
#   su -c sh /data/adb/modules/starlight_leica64_coloros17/starlight_diag_enoent.sh
#
# Credits: Starlight.

PKG="com.android.camera"
MODDIR="/data/adb/modules/starlight_leica64_coloros17"
APK_SYS="/system/priv-app/MiuiCamera/MiuiCamera.apk"
REPORT="/data/local/tmp/starlight_enoent_diag.txt"

# Locate busybox (for nsenter -r and setuidgid)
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

log() {
    printf '%s\n' "$1" | tee -a "$REPORT"
}

section() {
    log ""
    log "==================== $1 ===================="
}

: > "$REPORT"
chmod 0644 "$REPORT" 2>/dev/null

log "Starlight Leica v6.4 — ColorOS 17 Read-Only ENOENT Diagnostic"
log "Date: $(date 2>/dev/null || echo unknown)"
log "Kernel: $(uname -a 2>/dev/null)"
log "SELinux (read-only check): $(getenforce 2>/dev/null || cat /sys/fs/selinux/enforce 2>/dev/null)"
log "BusyBox: ${BB:-NOT_FOUND}"

section "1. Package, Privileges & Dexopt State (F4)"
PM_PATH="$(pm path "$PKG" 2>/dev/null | sed -n '1p' | sed 's/^package://')"
log "pm path $PKG = ${PM_PATH:-MISSING}"
DUMPSYS_OUT="$(dumpsys package "$PKG" 2>/dev/null)"
FLAGS_LINE="$(printf '%s\n' "$DUMPSYS_OUT" | grep -E 'pkgFlags=|privateFlags=' | head -n 4)"
DEXOPT_LINES="$(printf '%s\n' "$DUMPSYS_OUT" | grep -A 5 'Dexopt state:' | head -n 6)"
SYSCAM_PERM="$(printf '%s\n' "$DUMPSYS_OUT" | grep -E 'android\.permission\.(SYSTEM_CAMERA|CAMERA):' | head -n 4)"
log "$FLAGS_LINE"
log "$DEXOPT_LINES"
log "$SYSCAM_PERM"

DEXOPT_ERR=0
printf '%s\n' "$DEXOPT_LINES" | grep -q 'location is error' && DEXOPT_ERR=1

section "2. Permissions / Sysconfig XMLs & SELinux Labels (F3)"
PERM_VISIBLE=0
for p in \
    /system/etc/permissions/privapp-permissions-com.android.camera.xml \
    /product/etc/permissions/privapp-permissions-com.android.camera.xml \
    /system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml \
    /product/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml \
    /system/etc/device_features/sweetin.xml \
    /system/etc/device_features/OP595DL1.xml \
    /data/local/tmp/starlight_device_features/sweetin.xml; do
    if [ -f "$p" ]; then
        log "PRESENT: $(ls -laZ "$p" 2>/dev/null || ls -la "$p")"
        case "$p" in
            *privapp-permissions-com.android.camera.xml) PERM_VISIBLE=1 ;;
        esac
    else
        log "MISSING: $p"
    fi
done

MOD_APK="$MODDIR/system/priv-app/MiuiCamera/MiuiCamera.apk"
LABEL_BAD=0
if [ -f "$MOD_APK" ]; then
    MOD_Z="$(ls -laZ "$MOD_APK" 2>/dev/null || ls -la "$MOD_APK")"
    log "Module APK on disk: $MOD_Z"
    printf '%s\n' "$MOD_Z" | grep -q 'adb_data_file' && LABEL_BAD=1
fi
if [ -f "$APK_SYS" ]; then
    log "Mounted /system APK: $(ls -laZ "$APK_SYS" 2>/dev/null || ls -la "$APK_SYS")"
    log "Mounted stat -f: $(stat -f -c '%T' "$APK_SYS" 2>/dev/null || echo unknown)"
else
    log "Mounted /system APK: MISSING ($APK_SYS)"
fi

section "3. Init Mountinfo Stack (F1 / F2 / F3)"
PRIVAPP_MOUNTS="$(grep -E ' /system/priv-app(|/MiuiCamera) | /system/etc(/permissions|/sysconfig)? | /product/etc(/permissions|/sysconfig)? ' /proc/1/mountinfo 2>/dev/null)"
log "${PRIVAPP_MOUNTS:-<none>}"
PRIVAPP_COUNT="$(grep -c ' /system/priv-app ' /proc/1/mountinfo 2>/dev/null || echo 0)"
log "Init /system/priv-app overlay stack depth: $PRIVAPP_COUNT"

section "4. Real systemui UID Root-Switched Probe (F12)"
SUI_PID="$(pidof com.android.systemui 2>/dev/null | tr ' ' '\n' | head -n 1)"
SUI_FAIL=0
if [ -n "$SUI_PID" ] && [ -r "/proc/$SUI_PID/status" ]; then
    SUI_UID="$(awk '/^Uid:/ {print $2}' "/proc/$SUI_PID/status" 2>/dev/null)"
    SUI_CTX="$(cat "/proc/$SUI_PID/attr/current" 2>/dev/null | tr -d '\0')"
    SUI_NS="$(readlink "/proc/$SUI_PID/ns/mnt" 2>/dev/null)"
    log "systemui PID=$SUI_PID UID=$SUI_UID CTX=$SUI_CTX NS=$SUI_NS"
    TARGET_TEST="${PM_PATH:-$APK_SYS}"
    if [ -n "$BB" ] && [ -n "$SUI_UID" ]; then
        OLD_RES="$("$BB" nsenter -t "$SUI_PID" -m "$BB" setuidgid "$SUI_UID" head -c 2 "$TARGET_TEST" 2>&1)"
        OLD_RC=$?
        NEW_RES="$("$BB" nsenter -t "$SUI_PID" -m -r "/proc/$SUI_PID/root" "$BB" setuidgid "$SUI_UID" head -c 2 "$TARGET_TEST" 2>&1)"
        NEW_RC=$?
        log "systemui nsenter -m (NO -r)   rc=$OLD_RC out=[$OLD_RES]"
        log "systemui nsenter -m -r (ROOT) rc=$NEW_RC out=[$NEW_RES]"
        if [ "$NEW_RC" -ne 0 ] || [ "$NEW_RES" != "PK" ]; then
            SUI_FAIL=1
        fi
    else
        log "Skipped nsenter test (busybox or UID missing)"
    fi
else
    log "systemui PID not found"
fi

section "5. Decisive H1 / F8 / F10 Frozen Camera Process Test"
H1_MISMATCH=0
CAM_CRASHED=0
CATCH_FILE="/data/local/tmp/.starlight_diag_frozen_pid"
rm -f "$CATCH_FILE"

# Check if camera is already running; if not, spawn and SIGSTOP cleanly
EXISTING_PID="$(pidof "$PKG" 2>/dev/null | tr ' ' '\n' | head -n 1)"
if [ -n "$EXISTING_PID" ]; then
    log "Camera already alive (PID=$EXISTING_PID); inspecting live process without force-stop"
    CAM_PID="$EXISTING_PID"
    WAS_FROZEN=0
else
    WAS_FROZEN=1
    (
        i=0
        while [ "$i" -lt 600 ]; do
            p="$(pidof "$PKG" 2>/dev/null | tr ' ' '\n' | head -n 1)"
            if [ -n "$p" ]; then
                kill -STOP "$p" 2>/dev/null
                echo "$p" > "$CATCH_FILE"
                break
            fi
            i=$((i + 1))
            usleep 5000 2>/dev/null || sleep 0.01 2>/dev/null
        done
    ) &
    CATCHER_PID=$!
    am start -n "$PKG/$PKG.Camera" >/dev/null 2>&1
    wait "$CATCHER_PID" 2>/dev/null
    CAM_PID="$(cat "$CATCH_FILE" 2>/dev/null)"
    rm -f "$CATCH_FILE"
fi

if [ -n "$CAM_PID" ] && [ -d "/proc/$CAM_PID" ]; then
    CAM_UID="$(awk '/^Uid:/ {print $2}' "/proc/$CAM_PID/status" 2>/dev/null)"
    CAM_CAP="$(awk '/^CapEff:/ {print $2}' "/proc/$CAM_PID/status" 2>/dev/null)"
    CAM_STATE="$(awk '/^State:/ {print $2}' "/proc/$CAM_PID/status" 2>/dev/null)"
    CAM_CTX="$(cat "/proc/$CAM_PID/attr/current" 2>/dev/null | tr -d '\0')"
    CAM_NS="$(readlink "/proc/$CAM_PID/ns/mnt" 2>/dev/null)"
    INIT_NS="$(readlink /proc/1/ns/mnt 2>/dev/null)"
    CAM_ROOT_LINK="$(readlink "/proc/$CAM_PID/root" 2>/dev/null)"
    ROOT_DEV_INO="$(stat -c '%d:%i' "/proc/$CAM_PID/root" / 2>/dev/null | tr '\n' ' ')"
    log "Caught CAM_PID=$CAM_PID UID=$CAM_UID CapEff=$CAM_CAP State=$CAM_STATE CTX=$CAM_CTX"
    log "NS: cam=$CAM_NS init=$INIT_NS root_link=$CAM_ROOT_LINK dev:ino=[$ROOT_DEV_INO]"

    TARGET_TEST="${PM_PATH:-$APK_SYS}"
    PROC_ROOT_OUT="$(head -c 2 "/proc/$CAM_PID/root${TARGET_TEST}" 2>&1)"
    PROC_ROOT_RC=$?
    log "Direct /proc/$CAM_PID/root$TARGET_TEST rc=$PROC_ROOT_RC out=[$PROC_ROOT_OUT]"

    if [ -n "$BB" ] && [ -n "$CAM_UID" ]; then
        NS_NO_R_OUT="$("$BB" nsenter -t "$CAM_PID" -m "$BB" setuidgid "$CAM_UID" head -c 2 "$TARGET_TEST" 2>&1)"
        NS_NO_R_RC=$?
        NS_WITH_R_OUT="$("$BB" nsenter -t "$CAM_PID" -m -r "/proc/$CAM_PID/root" "$BB" setuidgid "$CAM_UID" head -c 2 "$TARGET_TEST" 2>&1)"
        NS_WITH_R_RC=$?
        log "Camera nsenter -m (NO -r)   rc=$NS_NO_R_RC out=[$NS_NO_R_OUT]"
        log "Camera nsenter -m -r (ROOT) rc=$NS_WITH_R_RC out=[$NS_WITH_R_OUT]"
        if [ "$NS_NO_R_RC" -eq 0 ] && [ "$NS_WITH_R_RC" -ne 0 ]; then
            H1_MISMATCH=1
        fi
    fi

    log "--- App /proc/$CAM_PID/mountinfo (root + priv-app) ---"
    log "$(grep -E ' / | /system/priv-app(|/MiuiCamera) ' "/proc/$CAM_PID/mountinfo" 2>/dev/null)"

    # F10 fix: Resume WITHOUT force-stop and correlate crash to exact CAM_PID
    if [ "$WAS_FROZEN" -eq 1 ]; then
        kill -CONT "$CAM_PID" 2>/dev/null
        sleep 4
        if [ -d "/proc/$CAM_PID" ]; then
            log "Post-resume (4s): CAM_PID=$CAM_PID is STILL ALIVE!"
        else
            CAM_CRASHED=1
            log "Post-resume (4s): CAM_PID=$CAM_PID EXITED/CRASHED. Matching logcat lines:"
            log "$(logcat -d -t 400 2>/dev/null | grep -E " $CAM_PID |MiuiCamera\.apk|FATAL EXCEPTION|CoreComponentFactory" | tail -n 20)"
        fi
    fi
else
    log "Could not catch a live $PKG PID within timeout. Recent logcat:"
    log "$(logcat -d -t 200 2>/dev/null | grep -E 'MiuiCamera\.apk|com\.android\.camera|CoreComponentFactory' | tail -n 20)"
fi

section "6. Verdict Summary"
VERDICTS=""
[ "$H1_MISMATCH" -eq 1 ] && VERDICTS="$VERDICTS H1_ROOT_MISMATCH"
[ "$SUI_FAIL" -eq 1 ] && VERDICTS="$VERDICTS SYSTEMUI_UID_ENOENT"
[ "$PRIVAPP_COUNT" -gt 1 ] && VERDICTS="$VERDICTS DOUBLE_OVERLAY_STACK($PRIVAPP_COUNT)"
[ "$PERM_VISIBLE" -eq 0 ] && VERDICTS="$VERDICTS PERMISSIONS_XML_MISSING_F3"
[ "$DEXOPT_ERR" -eq 1 ] && VERDICTS="$VERDICTS DEXOPT_LOCATION_ERROR_F4"
[ "$LABEL_BAD" -eq 1 ] && VERDICTS="$VERDICTS SELINUX_LABEL_ADB_DATA_FILE"
[ "$CAM_CRASHED" -eq 1 ] && VERDICTS="$VERDICTS CAMERA_PID_CRASHED"

if [ -z "$VERDICTS" ]; then
    case "$PM_PATH" in
        /data/app/*) VERDICTS="HEALTHY_DATA_APP_PRIVILEGED_UPDATE" ;;
        *) VERDICTS="HEALTHY_PRIVAPP" ;;
    esac
fi

log "VERDICT:$VERDICTS"
log "Saved full read-only diagnostic report to: $REPORT"
exit 0
