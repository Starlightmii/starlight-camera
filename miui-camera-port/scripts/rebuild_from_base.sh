#!/usr/bin/env bash
# Starlight MIUI Camera 6.1 — One-Command Local Compat22 APK & All-in-One KSU Module Rebuilder
# Credits: Starlight.
#
# Usage:
#   bash miui-camera-port/scripts/rebuild_from_base.sh [path/to/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk] [optional/vendor/lib64/dir]
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
BASE_APK="${1:-$REPO_ROOT/miui-camera-port/artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk}"
VENDOR_DIR="${2:-}"
OUT_APK="$REPO_ROOT/miui-camera-port/artifacts/MiuiCamera-6.1-compat22-pro-vc1502307088-signed.apk"
OUT_KSU="$REPO_ROOT/miui-camera-port/artifacts/Starlight-MiuiCamera-6.1-compat22-vc1502307088-ColorOS17-KSU.zip"
KEYSTORE="${STARLIGHT_KEYSTORE:-$HOME/.starlight-keys/starlight.jks}"
WORK="/tmp/starlight-miui-compat22"

if [ ! -f "$BASE_APK" ] || [ "$(stat -c%s "$BASE_APK")" -lt 100000000 ]; then
  echo "ERROR: Full 161 MB base APK not found at: $BASE_APK"
  echo "Run 'git lfs pull' or pass the local path to MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk"
  exit 1
fi

rm -rf "$WORK"
mkdir -p "$WORK"

APKTOOL_JAR="$WORK/apktool.jar"
curl -fL "https://github.com/iBotPeaches/Apktool/releases/download/v3.0.3/apktool_3.0.3.jar" -o "$APKTOOL_JAR"

echo "[1/5] Decompiling base APK (raw resources preserved)..."
java -Xmx4g -jar "$APKTOOL_JAR" d -r -f "$BASE_APK" -o "$WORK/smali_out"

echo "[2/5] Applying Compat22 Android 17 Filters/Slow-Mo/Leica/Beauty/Video-Settings/Shutter-Watchdog/HAL-Guard smali patches..."
python3 "$REPO_ROOT/miui-camera-port/scripts/patch_miui_a17.py" "$WORK/smali_out"
find "$WORK/smali_out" -name "*.starlight.bak" -delete
rm -rf "$WORK/smali_out/smali_classes8"

echo "[3/5] Rebuilding patched smali..."
java -Xmx4g -jar "$APKTOOL_JAR" b "$WORK/smali_out" -o "$WORK/rebuilt-raw.apk"

echo "[4/5] Injecting compiled classes8.dex + Precision Leica Lens icons, 4K-aligning, signing, and verifying..."
python3 "$REPO_ROOT/miui-camera-port/scripts/build_miui_apk.py" \
  --in-apk "$WORK/rebuilt-raw.apk" \
  --classes8 "$REPO_ROOT/miui-camera-port/files/dex/classes8.dex" \
  --icon-dir "$REPO_ROOT/miui-camera-port/files/icons" \
  --out-apk "$OUT_APK" \
  --version-code 1502307088 \
  --keystore "$KEYSTORE" \
  --ks-alias "${STARLIGHT_KS_ALIAS:-starlight}" \
  --ks-pass "${STARLIGHT_KS_PASS:-starlight}"

echo "[5/5] Building single flashable ColorOS 17 KernelSU module ZIP..."
if [ -n "$VENDOR_DIR" ] && [ -d "$VENDOR_DIR" ]; then
  python3 "$REPO_ROOT/miui-camera-port/scripts/build_ksu_allinone_module.py" \
    --apk "$OUT_APK" \
    --vendor-lib-dir "$VENDOR_DIR" \
    --out "$OUT_KSU"
else
  python3 "$REPO_ROOT/miui-camera-port/scripts/build_ksu_allinone_module.py" \
    --apk "$OUT_APK" \
    --out "$OUT_KSU"
fi

rm -f "$OUT_APK.idsig"
rm -rf "$WORK"
echo ""
echo "Built full signed APK: $OUT_APK"
echo "Built flashable KSU module: $OUT_KSU"
ls -lh "$OUT_APK" "$OUT_APK.sha256" "$OUT_KSU" "$OUT_KSU.sha256"
