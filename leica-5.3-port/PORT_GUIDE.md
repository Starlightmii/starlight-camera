# Starlight Leica Camera v5.3 AOSP — ColorOS 17 Port Guide (`sweet` / `sweetin`)

## Target Hardware & ROM
- **Device:** Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`, Snapdragon 732G / SM7150, Adreno 618)
- **ROM:** ColorOS 17 (Android 17 / SDK 37, MIUI V14 non-MIVI2 CamX HAL, `ro.product.device=OP595DL1`)
- **Root:** KernelSU-Next (pure standalone patched APK + KSU module — **no LSPosed required**)
- **Base Archive:** `MIUICamera_Port_Leica_Version_v5_3_001500_6_v3.zip` (`@AMRGAMAL_STORE`, 360.5 MB AOSP port)

## Key Architectural Guarantees
1. **Zero `/vendor` Overlay in KernelSU-Next:** ColorOS 17 can freeze at boot when KSU mounts `/vendor/lib64` overlays. Instead, CI fetches `sweet` V14 `libmialgoengine.so` + its 6 dependencies (`lib_sr_models.so`, `libsdk_sr.so`, `librelight_only.so`, `libbeauty_face_interface.so`, `libmialgo_ie_capture.so`, `libmiai_portraitsupernight.so`) + `libgui_shim_miuicamera.so` + JNI libs, performs safe equal-length in-place ELF string redirection (`/vendor/lib64/libmialgoengine.so` -> `libmialgoengine.so`), and bundles them uncompressed (`ZIP_STORED`, 4K-aligned) inside `MiuiCamera.apk/lib/arm64-v8a/`. `StarlightAlgoLoader.init()` preloads them in topological order at process startup.
2. **App-Scoped `OP595DL1 -> sweetin` Spoofing:** Fixes `@AMRGAMAL1`'s device-spoofing crash warning (Portrait, Macro, 64/108MP) cleanly inside `com.android.camera` without altering global ColorOS system properties.
3. **3-Tier `FeatureParser` Cascade:** `/system/etc/device_features/` -> `/product/etc/device_features/` -> bundled APK `assets/device_features/{OP595DL1,ossi,sweetin,sweet}.xml` -> built-in `sweetin` defaults (guarantees `is_support_sat_zoom=false` even on Boot #1 before any mount!).
4. **ColorOS 17 Safety Invariants:**
   - SELinux stays strictly **Enforcing = 1** (`setenforce 0` is forbidden).
   - Stock Oplus Camera (`com.oplus.camera`) is never modified or disabled.
   - SAT op-mode `0x9002` is always remapped to `0x9005`.
   - `AudioParaManger`, `FragmentBeauty`, `MiCameraAlgo`, `obfu_res/`, `CaptureRequest.containsTarget`, `getNativeCopy()`, and `com.miui.mediaeditor` are guarded semantically via `patch_leica_53.py`.
5. **100% Starlight v6.4 Settings Feature Parity:** Live Stream & Assist Cam, Photo Upscaling (Lanczos-3), System Status Overlay HUD, 9 Pro Shutter & UI Sound Packs, High-FPS Pro Video, and Performance/Algo Engine Live Diagnostics — all nested cleanly under Core Camera Settings (General & Video tabs).

## Installation
1. **Recommended (KernelSU-Next / KernelSU / SukiSU / APatch):**
   - Flash `Starlight-LeicaCamera-5.3-ColorOS17-KSU.zip` from the `leica-5.3-starlight` GitHub Release and reboot.
2. **Recovery (TWRP / OrangeFox / PitchBlack on writable ext4 `/system` or `/product`):**
   - Flash `Starlight-LeicaCamera-5.3-ColorOS17-Recovery.zip` and reboot.
3. **On-Device Read-Only Verification:**
   ```sh
   su -c sh /data/adb/modules/starlight_leica53_coloros17/starlight_diag_53.sh
   ```
