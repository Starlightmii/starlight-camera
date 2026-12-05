#!/system/bin/sh
# Starlight Leica Camera v5.3 AOSP — 100% Read-Only ColorOS 17 Diagnostic Script
# Checks: SELinux Enforcing=1, priv-app registration, SYSTEM_CAMERA, Dexopt state,
# privapp-permissions & device_features mounts, Gallery REVIEW chooser handlers,
# in-APK sweet V14 libmialgoengine.so, Leica props, and recent Starlight / MiCameraAlgo logs.

PKG="com.android.camera"
echo "========================================================="
echo " Starlight Leica Camera v5.3 AOSP · ColorOS 17 Diagnostics"
echo "========================================================="
echo "[1] Device & SELinux (read-only):"
echo "  ro.product.device  = $(getprop ro.product.device)"
echo "  ro.build.version   = Android $(getprop ro.build.version.release) (SDK $(getprop ro.build.version.sdk))"
echo "  SELinux            = $(getenforce 2>/dev/null || echo unknown)"
echo "  ro.theme_leica     = $(getprop ro.theme_leica)"
echo "  ro.theme_customize = $(getprop ro.theme_customize)"
echo "  aux.packagelist    = $(getprop vendor.camera.aux.packagelist)"
echo "  cameraid.totalnum  = $(getprop persist.vendor.cameraid.totalnum)"
echo "  lens.oem_camera    = $(getprop ro.com.google.lens.oem_camera_package)"

echo ""
echo "[2] Package Registration, SYSTEM_CAMERA & Dexopt State:"
PM_PATH="$(pm path "$PKG" 2>/dev/null | sed -n '1p' | sed 's/^package://')"
echo "  pm path            = ${PM_PATH:-MISSING}"
PKG_DUMP="$(dumpsys package "$PKG" 2>/dev/null)"
printf '%s\n' "$PKG_DUMP" | grep -E 'versionName=|versionCode=|pkgFlags=|privateFlags=|SYSTEM_CAMERA' | head -n 10
printf '%s\n' "$PKG_DUMP" | grep -A 4 'Dexopt state:' | head -n 6

echo ""
echo "[3] Stock Oplus Camera & Gallery Review Chooser Check:"
echo "  com.oplus.camera   = $(pm path com.oplus.camera 2>/dev/null | sed -n '1p')"
echo "  com.oneplus.gallery= $(pm path com.oneplus.gallery 2>/dev/null | sed -n '1p')"
echo "  Google Photos      = $(pm path com.google.android.apps.photos 2>/dev/null | sed -n '1p')"

echo ""
echo "[4] Permissions XML & device_features Mounts:"
for p in \
    /system/etc/permissions/privapp-permissions-com.android.camera.xml \
    /product/etc/permissions/privapp-permissions-com.android.camera.xml \
    /system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml \
    /product/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml \
    /system/etc/device_features/sweetin.xml \
    /product/etc/device_features/sweetin.xml \
    /data/local/tmp/starlight_device_features/sweetin.xml; do
    if [ -f "$p" ]; then
        echo "  [OK] $p ($(wc -c < "$p" 2>/dev/null) bytes)"
    else
        echo "  [--] $p (not present)"
    fi
done

echo ""
echo "[5] In-APK Bundled sweet V14 Algo Engine Check:"
if [ -n "$PM_PATH" ] && [ -f "$PM_PATH" ]; then
    if command -v unzip >/dev/null 2>&1; then
        unzip -l "$PM_PATH" 2>/dev/null | grep -E 'libmialgoengine|libcamera_algoup_jni|libgui_shim_miuicamera|assets/device_features/sweetin.xml' || echo "  (inspect with unzip -l $PM_PATH)"
    else
        echo "  APK exists at $PM_PATH ($(wc -c < "$PM_PATH" 2>/dev/null) bytes)"
    fi
fi

echo ""
echo "[6] KernelSU-Next Boot Mount Logs:"
[ -f /data/local/tmp/starlight_leica53_pfd.log ] && sed 's/^/  pfd: /' /data/local/tmp/starlight_leica53_pfd.log || echo "  pfd log: not present"
[ -f /data/local/tmp/starlight_leica53_service.log ] && sed 's/^/  svc: /' /data/local/tmp/starlight_leica53_service.log || echo "  svc log: not present"

echo ""
echo "[7] Recent Starlight / V53_BOOT / A16_COMPAT / ALGO / Crash Logcat:"
logcat -d -t 400 2>/dev/null | grep -E 'Starlight|V53_BOOT|A16_COMPAT|ALGO|MiCameraAlgo|AudioParaManger|FragmentBeauty|NoSuchMethodError|VerifyError|UnsatisfiedLinkError' | tail -n 30
echo "========================================================="
