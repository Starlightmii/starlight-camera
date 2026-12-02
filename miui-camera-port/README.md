# Starlight MIUI Camera 6.1 Port — ColorOS 17 (`sweet` / `sweetin`)

**Credits: Starlight**

All-in-one flashable KernelSU `priv-app` module and full signed APK (`compat22`, `vc 1502307088`) for MIUI Camera `6.1.000360.0` (`com.android.camera`) on Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`) running ColorOS 17 (Android 17 / SDK 37).

## Ready-to-Flash Artifacts (`compat22`)

- **All-in-One KernelSU Module (Flash & Reboot — Recommended)**:
  `Starlight-MiuiCamera-6.1-compat22-vc1502307088-ColorOS17-KSU.zip`
  - Installs MIUI Camera 6.1 systemlessly into `/system/priv-app/MiuiCamera/MiuiCamera.apk` (uncompressed `ZIP_STORED`), grants `privapp-permissions` and `hiddenapi` whitelist, applies safe `sweet`/`sweetin` CamX non-ZSL + high-FPS + aux sensor `system.prop` overrides, runs an active-only SELinux-safe root Adreno `kgsl-3d0` GPU telemetry mirror (`/dev/starlight_gpu_stat` + `/data/local/tmp/starlight_gpu_stat`), includes a 3-strike anti-bootloop guard, and provides an optional `system/vendor/lib64/` drop-in slot. Stock `com.oplus.camera` is never touched.
- **Standalone Signed APK**:
  `MiuiCamera-6.1-compat22-pro-vc1502307088-signed.apk`
  - `com.android.camera` `6.1.000360.0` (`versionCode 1502307088`, `minSdk 29`, `targetSdk 34`, APK Signature Scheme v3, 4K-aligned `.so`, 4-byte-aligned `resources.arsc`)
- **GitHub Releases**: Pushing to `main` automatically builds and publishes both full binaries directly under **GitHub Releases → `miui-6.1-compat22`** (zero Git LFS pointer issues).

## What Changed in `compat22`

1. **Custom Precision Leica Lens Launcher Icon (`files/icons/` + `build_miui_apk.py`)**:
   - Machined dark titanium Leica lens barrel with sapphire glass reflections and crimson `#CE1126` dot on obsidian `#0A0A0C`, injected into both the companion app and MIUI Camera 6.1 APK.
2. **Android 17 Filters Crash Fixed (`StarlightFilterEngine.java` + `CandySDK.smali`)**:
   - Intercepts `CandySDK.setLutBitmap` (`libMiFilterSDK.so` `SIGSEGV SEGV_ACCERR`) with a contiguous software `ARGB_8888` LUT sanitizer and persistent pre-JNI crash-sentinel latch that automatically switches to Starlight's in-process GPU LUT fallback if native JNI ever faults, plus safe Beauty capability unlocking.
3. **Full Live Camera Theme Skinning (`StarlightTheme.java`)**:
   - Actively skins the shutter halo ring, active mode labels, zoom capsule, opaque bezels, submenu drawer, HUD, and Settings across **Pitch Black OLED** (default), **Leica M Red**, **HyperOS Matte**, and **Hasselblad Amber** with **Leica Condensed**, **Modern Sans**, and **Tech Mono** fonts and zero translucent viewfinder haze.
4. **True 1080p 120fps Auto High-Speed Video + Movie 24fps Isolation (`StarlightHalGuard.java`)**:
   - Automatically engages `SESSION_HIGH_SPEED (0x1)` on the main rear lens (`cam 0`, 2 surfaces, EIS off, `[120, 120]` AE FPS) with fallback to 60fps regular session, keeps Movie mode locked to native 24fps, and adds configurable Video Bitrate Boost tiers.
5. **Unified Submenu Strip & Native Video Settings Tab (`StarlightGlass.java` + `StarlightSettings.java`)**:
   - Removes the floating top-bar Star button completely (zero Flash bar overlap) and docks **StarUpscale** (Photo/Portrait/Night/Pro/High-Res) and **Video SR** (Video/Pro Video/Movie/Slow-Mo) cleanly above `FragmentTopMenu`'s `RecyclerView`.
   - Injects Starlight Video controls natively into **Camera settings → Video** and deduplicates Verbose Debug Logs in **General**.
6. **Shutter Watchdog, Dual-Layer Leica Badge, 10 Distinct SFX Packs & Upgraded HUD**:
   - `CameraSnapView` 1.8s freeze watchdog auto-restores idle stuck shutter states.
   - Dual-layer `LV`/`LA` Leica badge binder kills the top-right solid white square across all MIUI ViewHolders and live view sweeps.
   - All 10 SFX packs re-engineered with distinct DSP synthesis and dual UI+Shutter previews.
   - Top-Bezel HUD displays live **Battery `%`** alongside SELinux-safe Adreno GPU load `%` & `MHz` and live FPS.
   - Live Stream Studio hides conflicting native MIUI chrome while active and restores cleanly on `EXIT`.

## Install Instructions

### Option 1: Single Flashable KernelSU Module (Recommended)

1. Download `Starlight-MiuiCamera-6.1-compat22-vc1502307088-ColorOS17-KSU.zip` from **GitHub Releases → `miui-6.1-compat22`**.
2. Flash in **KernelSU Manager → Modules → Install** and reboot once.
3. MIUI Camera (`com.android.camera`) appears immediately in your launcher with the new Precision Leica Lens icon, full `priv-app` permissions, SELinux-safe root Adreno GPU telemetry mirror, and `sweet`/`sweetin` CamX props; stock Oplus Camera remains untouched.

### Option 2: Local One-Command Rebuild (APK + KSU Module)

```bash
bash miui-camera-port/scripts/rebuild_from_base.sh
```

### Host Debug Collector (`MiuiCameraDebug`)

```bash
bash miui-camera-port/scripts/collect_debug_logs.sh
```
