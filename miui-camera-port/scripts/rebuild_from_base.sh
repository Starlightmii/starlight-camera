#!/usr/bin/env bash
# Starlight MIUI Camera 6.1 — One-Command Local Compat18 APK Rebuilder
# Credits: Starlight.
#
# Usage:
#   bash miui-camera-port/scripts/rebuild_from_base.sh [path/to/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk]
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
BASE_APK="${1:-$REPO_ROOT/miui-camera-port/artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk}"
OUT_APK="$REPO_ROOT/miui-camera-port/artifacts/MiuiCamera-6.1-compat18-glass-vc1502307084-signed.apk"
KEYSTORE="${STARLIGHT_KEYSTORE:-$HOME/.starlight-keys/starlight.jks}"
WORK="/tmp/starlight-miui-compat18"

if [ ! -f "$BASE_APK" ] || [ "$(stat -c%s "$BASE_APK")" -lt 100000000 ]; then
  echo "ERROR: Full 161 MB base APK not found at: $BASE_APK"
  echo "Run 'git lfs pull' or pass the local path to MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk"
  exit 1
fi

rm -rf "$WORK"
mkdir -p "$WORK"

APKTOOL_JAR="$WORK/apktool.jar"
curl -fL "https://github.com/iBotPeaches/Apktool/releases/download/v3.0.3/apktool_3.0.3.jar" -o "$APKTOOL_JAR"

echo "[1/4] Decompiling base APK (raw resources preserved)..."
java -Xmx4g -jar "$APKTOOL_JAR" d -r -f "$BASE_APK" -o "$WORK/smali_out"

echo "[2/4] Applying Compat18 Android 17 & Native UI smali patches..."
python3 "$REPO_ROOT/miui-camera-port/scripts/patch_miui_a17.py" "$WORK/smali_out"
find "$WORK/smali_out" -name "*.starlight.bak" -delete
rm -rf "$WORK/smali_out/smali_classes8"

echo "[3/4] Rebuilding patched smali..."
java -Xmx4g -jar "$APKTOOL_JAR" b "$WORK/smali_out" -o "$WORK/rebuilt-raw.apk"

echo "[4/4] Injecting compiled classes8.dex, 4K-aligning, signing, and verifying..."
python3 "$REPO_ROOT/miui-camera-port/scripts/build_miui_apk.py" \
  --in-apk "$WORK/rebuilt-raw.apk" \
  --classes8 "$REPO_ROOT/miui-camera-port/files/dex/classes8.dex" \
  --out-apk "$OUT_APK" \
  --version-code 1502307084 \
  --keystore "$KEYSTORE" \
  --ks-alias "${STARLIGHT_KS_ALIAS:-starlight}" \
  --ks-pass "${STARLIGHT_KS_PASS:-starlight}"

rm -f "$OUT_APK.idsig"
rm -rf "$WORK"
echo ""
echo "Built full signed APK: $OUT_APK"
ls -lh "$OUT_APK" "$OUT_APK.sha256"
