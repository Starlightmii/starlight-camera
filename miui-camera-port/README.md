# Starlight MIUI Camera 6.1 Port — ColorOS 17 (`sweet` / `sweetin`)

**Credits: Starlight**

All-in-one flashable KernelSU `priv-app` module and full signed APK (`compat21`, `vc 1502307087`) for MIUI Camera `6.1.000360.0` (`com.android.camera`) on Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`) running ColorOS 17 (Android 17 / SDK 37).

## Ready-to-Flash Artifacts (`compat21`)

- **All-in-One KernelSU Module (Flash & Reboot — Recommended)**:
  `artifacts/Starlight-MiuiCamera-6.1-compat21-vc1502307087-ColorOS17-KSU.zip` (`153.68 MB`)
  - SHA-256: `fcd88fb83e6b57ccdc6e5b39b4cc3466c418d40910fe8cfeb3a3c12d25404929`
  - Installs MIUI Camera 6.1 systemlessly into `/system/priv-app/MiuiCamera/MiuiCamera.apk` (uncompressed `ZIP_STORED`), grants `privapp-permissions` and `hiddenapi` whitelist, applies safe `sweet`/`sweetin` CamX non-ZSL + high-FPS + aux sensor `system.prop` overrides, runs an active-only root Adreno `kgsl-3d0` GPU telemetry mirror for the HUD, includes a 3-strike anti-bootloop guard, and provides an optional `system/vendor/lib64/` drop-in slot. Stock `com.oplus.camera` is never touched.
- **Standalone Signed APK**:
  `artifacts/MiuiCamera-6.1-compat21-pro-vc1502307087-signed.apk` (`161,135,176` bytes)
  - SHA-256: `d327cb9845c22c833b2f756e39a36f5a9533166e5c1d284a8b27977013880d0e`
  - `com.android.camera` `6.1.000360.0` (`versionCode 1502307087`, `minSdk 29`, `targetSdk 34`, APK Signature Scheme v3, 4K-aligned `.so`, 4-byte-aligned `resources.arsc`)
- **GitHub Releases**: Pushing to `main` automatically builds and publishes both full binaries directly under **GitHub Releases → `miui-6.1-compat21`** (zero Git LFS pointer issues).

## What Changed in `compat21`

1. **Liquid Glass Completely Removed → 4 Opaque Pro Camera Themes & 3 Switchable Fonts (`StarlightTheme.java` + `StarlightSettings.java`)**:
   - Zero grey translucent veil on the live viewfinder and zero Settings text bleed-through in dialogs.
   - Switch between **Pitch Black OLED** (pure `#000000` default), **Leica M Red** (`#CE1126`), **HyperOS Matte** (`#F5A623`), and **Hasselblad Amber** (`#F59E0B`), paired with **Leica Condensed** (default), **Modern Sans**, or **Tech Mono** typography and crisp pill buttons.
2. **Android 17 Slow Motion Crash Fixed (`StarlightHalGuard.java` + `ea/n0.smali` + `ea/c.smali`)**:
   - Eliminates `NoSuchMethodError: CaptureRequest.getNativeCopy()` in `ea/n0.d2` and `CameraCharacteristics.getNativeCopy()` in `ea/c` by routing high-speed request creation through official `CameraConstrainedHighSpeedCaptureSession.createHighSpeedRequestList()`.
3. **Top-Right Solid White Square Permanently Fixed (`StarlightGlass.bindTopBarIcon` + 4 MIUI Top-Bar ViewHolders)**:
   - Patches `StrikethroughImageViewHolder`, `ExtraTopBarImageViewHolder`, `LabelItemViewMM`, and `ExtraAdapter` to clear MIUI's white `SRC_IN` tint and render a tint-immune crisp **`LV` / `LA`** Leica badge.
4. **10 Synthesized Shutter & UI SFX Packs (`StarlightSounds.java` + `a0/d6.smali`)**:
   - Adds **Leica M11**, **Vintage Film SLR**, **Retro Arcade**, and **Sci-Fi HUD** alongside **Genshin Live**, **Pro Mechanical**, **Sakura Chime**, **Cyber Mecha**, **Crystal**, and **Stock**.
5. **Dedicated Live Stream Studio Environment (`StarlightGlass.java` + `StarlightLiveService.java`)**:
   - Sticky broadcast header (`STANDBY`/`ON AIR`, transport cycler, viewer count, `EXIT`) + bottom studio control deck (one-tap copyable URL, Quality & FPS pills, Flip/Flash/SR, and prominent `GO LIVE`/`STOP` pill) over the live viewfinder.
6. **Smart Offline AI Object Auto-Naming (`StarlightObjectTagger.java` + `z6/b.smali`)**:
   - Enabled by default (toggleable in Settings): hooks MIUI's built-in AI Scene Detector + Android `FaceDetector` + visual fallback to append `_Person`, `_Dog`, `_Food`, `_Sky`, `_Night`, `_Document`, etc. to newly captured photos and videos.
7. **Core Capture & StarUpscale Optimizations (`StarlightUpscale.java`)**:
   - Eliminates the 3x duplicate upscale bug via `IS_PENDING=0` filtering, `>=12KB` size gating, and MediaStore `_ID` deduplication; adds luminance-only edge-aware clarity + shadow noise gate for crisp indoor shots.
8. **Video SR Positioning & Real Adreno GPU HUD (`StarlightGlass.java` + `StarlightStatsHud.java` + KSU `service.sh`)**:
   - Anchors Video SR cleanly below `FragmentTopMenu`'s `RecyclerView` icons (zero overlap).
   - Streams real Adreno `kgsl-3d0` load `%` and clock `MHz` into the centered top-bezel Stats HUD via KSU's active-only root telemetry mirror + Choreographer fallback.

## Install Instructions

### Option 1: Single Flashable KernelSU Module (Recommended)

1. Download `Starlight-MiuiCamera-6.1-compat21-vc1502307087-ColorOS17-KSU.zip` from **GitHub Releases → `miui-6.1-compat21`**.
2. Flash in **KernelSU Manager → Modules → Install** and reboot once.
3. MIUI Camera (`com.android.camera`) appears immediately in your launcher with full `priv-app` permissions, root Adreno GPU telemetry mirror, and `sweet`/`sweetin` CamX props; stock Oplus Camera remains untouched.

### Option 2: Local One-Command Rebuild (APK + KSU Module)

```bash
bash miui-camera-port/scripts/rebuild_from_base.sh
```

### Host Debug Collector (`MiuiCameraDebug`)

```bash
bash miui-camera-port/scripts/collect_debug_logs.sh
```
