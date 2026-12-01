#!/usr/bin/env bash
# Starlight MIUI Camera 6.1 — Host Debug Log Collector (MiuiCameraDebug + DropBox)
# Credits: Starlight.
set -euo pipefail

OUT_DIR="${1:-./miui-debug-logs-$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$OUT_DIR"

echo "[Starlight] Triggering MiuiCameraDebug self-test on device..."
adb shell am broadcast -a com.starlight.camera.DEBUG --es cmd selftest || true
sleep 2

echo "[Starlight] Collecting logcat (MiuiCameraDebug, StarlightGlass, StarlightUpscale, StarlightLive, AndroidRuntime)..."
adb logcat -d -v threadtime -s MiuiCameraDebug StarlightGlass StarlightUpscale StarlightLive StarlightControl AndroidRuntime > "$OUT_DIR/logcat-starlight.txt"

echo "[Starlight] Collecting system dropbox crash reports..."
adb shell dumpsys dropbox --print data_app_crash > "$OUT_DIR/dropbox-crashes.txt" || true

echo "[Starlight] Pulling on-device Starlight camera log..."
adb pull /storage/emulated/0/Android/data/com.android.camera/files/logs/starlight-camera.log "$OUT_DIR/starlight-camera.log" 2>/dev/null || true

echo "[Starlight] Done! Logs saved to: $OUT_DIR"
