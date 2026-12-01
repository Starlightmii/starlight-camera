# Starlight MIUI Camera 6.1 Port — ColorOS 17 (`sweet` / `sweetin`)

**Credits: Starlight**

Native ColorOS 17 "Living Flow" soft liquid glass, deterministic StarUpscale, Assist Cam–rebuilt Live Stream (Local LAN + Online Server + Remote Control API), `MiuiCameraDebug` diagnostics, and Android 17 compatibility overhaul for MIUI Camera `6.1.000360.0` (`com.android.camera`) on Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`).

## Ready-to-Install Artifact (`compat18`)

- **APK**: `artifacts/MiuiCamera-6.1-compat18-glass-vc1502307084-signed.apk`
- **Checksum**: `artifacts/MiuiCamera-6.1-compat18-glass-vc1502307084-signed.apk.sha256`
- **Package / Version**: `com.android.camera` `6.1.000360.0` (`versionCode 1502307084`, `minSdk 29`, `targetSdk 34`, 4K-aligned `.so`, 4-byte-aligned `resources.arsc`)
- **Freshly Compiled DEX**: `files/dex/classes8.dex` (ColorOS 17 Liquid Glass + Native UI + StarUpscale + Live Stream + Remote Control API) alongside `classes7.dex` (`MiuiCameraDebug` / `CameraDiagnostics`) and `classes9.dex` (`StarlightSR` / `StarlightVideoTranscoder`)

## Current APK

[`artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk`](artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk)

- versionCode `1502307083`, versionName `6.1.000360.0`, minSdk `29`, targetSdk `34`
- sha256 `978c39bce9fa068b36e2418f18df3edc2363728f45fa658301287fcf2bbf78a5`
- signed with `~/.starlight-keys/starlight.jks`
- installed on `dd89fda1`; glass rail verified. This is the compat17 artifact; the compat18 source in this tree is newer and has no signed artifact here yet.

## What Changed in `compat18`

1. **Zero Floating Viewfinder Overlays — Native MIUI Camera Chrome**:
   - Removed the floating left-edge glass rail (`✦ / SR / LIVE`) over the viewfinder completely.
   - **Photo & picture modes**: Anchors a single compact **Star (`✦`)** StarUpscale icon cleanly in MIUI Camera's top toolbar next to the **Leica Vibrant / Authentic** badge (Tap = toggle Auto StarUpscale ON/OFF; Hold = upscale the last captured photo).
   - **Video modes** (`Video`, `Pro Video`, `SlowMo`, `FastMotion`, `Dual Video`, `Vlog`, `Movie`): Injects a compact **SR** pill inside the native **Video submenu** (Tap = toggle Auto Video SR ON/OFF; Hold = enhance the last recorded video).
   - **Camera Modes → Live Stream (Assist Cam Rebuilt)**: Unlocks and hooks MIUI Camera's built-in **Assist Cam / Friend Mode (`0xe2` / `226`)** directly into **Starlight Live Stream Mode** (bypassing Xiaomi's two-phone Wi-Fi Direct wizard) with a ColorOS 17 Liquid Glass top broadcast pill.
   - **Unified Main Camera Settings**: Hooks `CameraCommonPreferenceFragment` directly to inject native MIUI `CheckBoxPreference` toggles and interactive modal editors for **all** StarUpscale, ColorOS 17 Liquid Glass, Live Stream (Local LAN + Online RTMP/HTTP + Auth), `sweet`/`sweetin` profile, and `MiuiCameraDebug` controls inside Main Camera Settings.

2. **ColorOS 17 "Living Flow" Soft Liquid Glass**:
   - `GlassDrawable.java` wires live `glass_intensity` (`35%–120%`), soft specular top-edge acrylic sheen, luminous gradient hairline rims, elastic overshoot spring physics, and touch-reactive **Luminous Counter Glow**.

3. **Verified Android 17 & MIUI 6.1 Bytecode Fixes**:
   - **Real Mode-Change Hook (`BaseModule.onActive`)**: Automatically notifies `StarlightGlass.onModeChanged(activity, modeId)` across every MIUI mode transition.
   - **Lifecycle Cleanup (`ActivityBase.onDestroy` + `onActivityResult`)**: Unregisters MediaStore observers on destroy and fixes screen-capture denial handling when `data == null`.
   - **Android 17 Safety**: All `CaptureRequest.containsTarget(Surface)` calls routed through `CameraDebug.containsTarget`; verified `b$b` non-null capture guard (`if-nez p1`), `AudioParaManger` bypass, `FragmentBeauty` crash safety, and enabled `Street` / `Polaroid` / `Friend (Live Stream)` mode entries on `sweet`/`sweetin`.
   - **Oversharpening Fix (`StarlightUpscale.java`)**: Replaced hardcoded `2.0f` sharpen with calibrated `0.45f` default (`0.10–1.00`), added `StarlightTiff` DNG orientation fallback, fixed `latestVideoInfo()` scanning past already-enhanced clips, and added Potato thermal caps.
   - **Stream Drop Fix (`StarlightLiveService.java`)**: Cleared the 15-second client socket timeout (`setSoTimeout(0)`) before entering `/stream.mjpg`, upgraded Basic Auth to constant-time comparison, added Online RTMP/HTTP push relay support, and upgraded the `/` browser UI to a ColorOS 17 Liquid Glass remote dashboard.
   - **Expanded Assist Cam Remote Control API (`StarlightControl.java`)**: Fixed `1.0x` zoom clamp to support `0.6x–30x`, plus `/control/record`, `/control/switch`, `/control/flash`, `/control/ev`, `/control/leica`, `/control/sr`, and `/control/status`.

## Install & Optional Re-Sign Commands

### Silent Root Install (ColorOS 17 — bypasses live installer prompt)

```bash
adb push miui-camera-port/artifacts/MiuiCamera-6.1-compat18-glass-vc1502307084-signed.apk /data/local/tmp/miuicamera-silent.apk
adb shell 'su -c "pm install -r -d -g --user 0 /data/local/tmp/miuicamera-silent.apk"'
adb shell rm -f /data/local/tmp/miuicamera-silent.apk
adb shell pm enable --user 0 com.android.camera
```

### Optional: Re-Sign with Your Local `starlight.jks` (for in-place update without uninstalling `compat17`)

```bash
apksigner sign \
  --ks /home/starlight/.starlight-keys/starlight.jks \
  --ks-pass pass:starlight --key-pass pass:starlight \
  --alignment-preserved true --min-sdk-version 29 \
  --out MiuiCamera-6.1-compat18-glass-vc1502307084-local-signed.apk \
  miui-camera-port/artifacts/MiuiCamera-6.1-compat18-glass-vc1502307084-signed.apk
```

### Host Debug Collector (`MiuiCameraDebug`) & Safe Vendor-Only KernelSU Module

```bash
# Collect live MiuiCameraDebug + DropBox logs
bash miui-camera-port/scripts/collect_debug_logs.sh

# Build vendor-only KernelSU engine module (no /system overlay, anti-bootloop guard, no auto-reboot)
python3 miui-camera-port/scripts/build_ksu_vendor_module.py \
  --stage /path/to/mialgo_stage/arm64 \
  --out starlight-miui61-vendor-ksu.zip
```
