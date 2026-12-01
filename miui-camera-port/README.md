# Starlight MIUI Camera 6.1 Port — ColorOS 17 (`sweet` / `sweetin`)

**Credits: Starlight**

Native ColorOS 17 "Living Flow" soft liquid glass, deterministic StarUpscale, Assist Cam–rebuilt Live Stream (Local LAN + Online Server + Remote Control API), and Android 17 compatibility overhaul for MIUI Camera `6.1.000360.0` (`com.android.camera`) on Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`).

## Current APK

[`artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk`](artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk)

- versionCode `1502307083`, versionName `6.1.000360.0`, minSdk `29`, targetSdk `34`
- sha256 `978c39bce9fa068b36e2418f18df3edc2363728f45fa658301287fcf2bbf78a5`
- signed with `~/.starlight-keys/starlight.jks`
- installed on `dd89fda1`; glass rail verified. This is the compat17 artifact; the compat18 source in this tree is newer and has no signed artifact here yet.

## What Changed in `compat18`

1. **Zero Floating Viewfinder Overlays — Native Camera Chrome**:
   - Removed the floating left-edge glass rail (`✦ / SR / LIVE`) over the viewfinder completely.
   - **Photo & picture modes**: Anchors a single compact **Star (`✦`)** StarUpscale icon cleanly in MIUI Camera's top toolbar next to the **Leica Vibrant / Authentic** badge (Tap = toggle Auto StarUpscale ON/OFF; Hold = upscale the last captured photo).
   - **Video modes**: Injects a compact **SR** pill inside the native **Video submenu** (Tap = toggle Auto Video SR ON/OFF; Hold = enhance the last recorded video).
   - **Camera Modes → Live Stream (Assist Cam Rebuilt)**: Hooks MIUI Camera's built-in **Assist Cam / Friend mode** into a first-class **Live Stream** camera mode with a clean top broadcast bar (no floating popup dialogs).
   - **Unified Main Camera Settings**: Injects Starlight SR, ColorOS 17 Liquid Glass, Live Stream (Local LAN + Online), and `sweet`/`sweetin` toggles directly into MIUI Camera's Main Settings (`CameraCommonPreferenceFragment`).

2. **ColorOS 17 "Living Flow" Soft Liquid Glass**:
   - `GlassDrawable.java` now wires live `glass_intensity` (`0.35–1.25`), soft specular top-edge acrylic sheen, luminous gradient hairline rims, elastic spring feedback, and touch-reactive **Luminous Counter Glow**.

3. **Critical Bug Fixes**:
   - **Oversharpening Fix (`StarlightUpscale.java`)**: Replaced hardcoded `2.0f` sharpen with calibrated `0.45f` default (`0.10–1.00` range), added `StarlightTiff` DNG orientation fallback, fixed `latestVideoInfo()` scanning past already-enhanced clips, and added Potato thermal caps.
   - **Stream Drop Fix (`StarlightLiveService.java`)**: Cleared the 15-second client socket timeout (`setSoTimeout(0)`) before entering `/stream.mjpg`, upgraded Basic Auth to constant-time comparison, added Online RTMP/HTTP push relay support, and upgraded the `/` web controller to a full ColorOS 17 Liquid Glass remote dashboard.
   - **Expanded Assist Cam Remote Control API (`StarlightControl.java`)**: Fixed `1.0x` zoom clamp to support `0.6x–30x`, and added `/control/record`, `/control/switch`, `/control/flash`, `/control/ev`, `/control/leica`, `/control/sr`, and `/control/status`.
   - **Lifecycle & Permission Feedback (`StarlightGlass.java`)**: Fixed `onActivityResult` when screen-capture permission is canceled with `data == null`, and added `onDestroy` observer cleanup to prevent leaks.

4. **Android 17 (`sweet`/`sweetin`) Patcher & Safe Vendor-Only KernelSU Module**:
   - `scripts/patch_miui_a17.py`: Idempotently patches all 4 remaining `CaptureRequest.containsTarget(Surface)` sites, hooks `ActivityBase` (`install`, `onActivityResult`, `onDestroy`), injects `CameraCommonPreferenceFragment`, hooks Assist Cam/Friend mode, and verifies `b$b` / `sweet`/`sweetin` guards on `smali_out/`.
   - `scripts/build_ksu_vendor_module.py`: Builds a **vendor-only** KernelSU module mounting ONLY the 7 `libmialgoengine.so` vendor libraries + `public.libraries.txt` with an automatic anti-bootloop guard (no `/system` overlays, no automatic reboot).

## Build Pipeline (`compat18`)

```bash
# 1. Patch decoded smali_out/
python3 miui-camera-port/scripts/patch_miui_a17.py /path/to/smali_out

# 2. Compile updated classes8.dex from miui-camera-port/files/src/com/starlight/camera/*.java
#    and place alongside classes9.dex (Starlight Camera SR engine)

# 3. Rebuild, bump versionCode (1502307084), 4K-align, and sign
apktool b /path/to/smali_out -o MiuiCamera-6.1-compat18-unsigned.apk
python3 miui-camera-port/scripts/set_vc.py MiuiCamera-6.1-compat18-unsigned.apk MiuiCamera-6.1-compat18-vc.apk 1502307084
python3 miui-camera-port/scripts/align_zip.py MiuiCamera-6.1-compat18-vc.apk MiuiCamera-6.1-compat18-aligned.apk
apksigner sign --ks ~/.starlight-keys/starlight.jks --alignment-preserved true --min-sdk-version 29 \
  --out MiuiCamera-6.1-compat18-glass-vc1502307084-signed.apk MiuiCamera-6.1-compat18-aligned.apk

# 4. Optional vendor-only KernelSU engine module (do NOT reboot until ready)
python3 miui-camera-port/scripts/build_ksu_vendor_module.py \
  --stage /path/to/mialgo_stage/arm64 \
  --out starlight-miui61-vendor-ksu.zip
```
