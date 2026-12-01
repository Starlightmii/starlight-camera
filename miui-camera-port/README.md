# Starlight MIUI Camera 6.1 Port — ColorOS 17 (`sweet` / `sweetin`)

**Credits: Starlight**

All-in-one flashable KernelSU `priv-app` module and full signed APK (`compat19`, `vc 1502307085`) for MIUI Camera `6.1.000360.0` (`com.android.camera`) on Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`) running ColorOS 17 (Android 17 / SDK 37).

## Ready-to-Flash Artifacts (`compat19`)

- **All-in-One KernelSU Module (Flash & Reboot — Recommended)**:
  `artifacts/Starlight-MiuiCamera-6.1-compat19-vc1502307085-ColorOS17-KSU.zip` (`153.65 MB`)
  - SHA-256: `3167fb6c664bc12b70245f8a11035f672a584bea676e3222d49d3811b69875a5`
  - Installs MIUI Camera 6.1 systemlessly into `/system/priv-app/MiuiCamera/MiuiCamera.apk` (uncompressed `ZIP_STORED`), grants `privapp-permissions` and `hiddenapi` whitelist, includes a 3-strike anti-bootloop guard, and provides an optional `system/vendor/lib64/` drop-in slot. Stock `com.oplus.camera` is never touched.
- **Standalone Signed APK**:
  `artifacts/MiuiCamera-6.1-compat19-glass-vc1502307085-signed.apk` (`161,106,504` bytes)
  - SHA-256: `1e1d554d5c81d65730cb6145b03495d7613143a3cbc0f90a1c29c39279d6ad3a`
  - `com.android.camera` `6.1.000360.0` (`versionCode 1502307085`, `minSdk 29`, `targetSdk 34`, APK Signature Scheme v3, 4K-aligned `.so`, 4-byte-aligned `resources.arsc`)
- **GitHub Releases**: Pushing to `main` automatically builds and publishes both full binaries directly under **GitHub Releases → `miui-6.1-compat19`** (zero Git LFS pointer issues).

## What Changed in `compat19`

1. **Fatal Crash, Main Settings & White-Square Leica Icon Fixed (`ge/a.smali`)**:
   - Patched both `ge/a;->c` and `ge/a;->d` (`DrawableManager`) so missing `obfu_res/` assets (including `obfu_res/res/drawable/ic_west_coast_princess.webp`) safely fall back via `StarlightGlass.safeFallbackDrawable()` to the real unobfuscated `res/drawable/` resource.
   - Restores Main Camera Settings (`CameraCommonPreferenceFragment`) and the top-right Leica icon with zero crashes on Android 17.
   - Removed the compat18 `StreetModuleEntry` force-enable that caused Fastshot `"Can't connect to the camera"`.
2. **Exact Native Button Alignment & Zero Overlap**:
   - **Star (`✦`)**: Vertically aligned in real time to `MainTopBarLayout` (`0x7f0b07e6`) and shown **strictly in Photo (`163`), Portrait (`171`), and Night (`173`)** — never overlaps Pro `JPG` or Video controls.
   - **Video `SR`**: Embedded **strictly inside the pulled-down Video submenu (`FragmentTopMenu.q`, `0x7f0b07f6`)** across Video modes — never floats over the live viewfinder.
3. **Live Stream Mode Surfaced in Extra / More Modes (`0xe2`)**:
   - Added `FriendModuleEntry.getModeItem()` labeled `"Live Stream"` and appended `0xe2` into `g1/n.smali` so **Live Stream** appears directly inside MIUI Camera's **More Modes** drawer, launching the Local LAN + Online RTMP/HTTP + Remote Control API studio.
4. **ColorOS 17 "Living Flow" Liquid Soft Glass & 4 Anime Sound Packs**:
   - Upgraded `GlassDrawable.java` with multi-layer obsidian frost, diagonal refraction tint, top-edge acrylic sheen, touch-reactive Luminous Counter Glow, and Android 12–17 `RenderEffect` backdrop blur helper.
   - Added `StarlightSounds.java` hooked into `MiuiCameraSound` (`a0/d6.smali`) with 4 selectable sound packs in Main Camera Settings (with live preview): **Sakura Chime**, **Cyber Mecha**, **Crystal**, and **Stock**.
5. **GCam-Style System Stats HUD, GPU Acceleration & Live Upscaling UI**:
   - Added `StarlightStatsHud.java` displaying live SoC/CPU temperature (°C), free/total RAM, GPU/EGL + System Acceleration status, and active mode/FPS/SR badge.
   - Added `StarlightProgressUi.java` providing both a live ongoing Android progress notification (`Notification.Builder.setProgress`) and an animated ColorOS 17 Liquid Glass circular progress ring during upscaling/SR processing.
   - Enabled GPU EGL hardware upscaling + high-priority system thread acceleration (`Process.THREAD_PRIORITY_DISPLAY`).
6. **`sweet` / `sweetin` Hardware Tuning & Video FPS Unlock (`d1/u0.smali`)**:
   - Unlocks **4K 60fps** (`s()` gate) and **1080p 120fps / 156fps+ HAL Push** (`0x678` entry) with dedicated `sweet` (108MP HM2) and `sweetin` (64MP GW3) Snapdragon 732G (`sm6150`) profiles selectable in Main Camera Settings.

## Install Instructions

### Option 1: Single Flashable KernelSU Module (Recommended)

1. Download `Starlight-MiuiCamera-6.1-compat19-vc1502307085-ColorOS17-KSU.zip` from **GitHub Releases → `miui-6.1-compat19`** (or `miui-camera-port/artifacts/`).
2. Flash in **KernelSU Manager → Modules → Install** and reboot once.
3. MIUI Camera (`com.android.camera`) appears immediately in your launcher with full `priv-app` permissions; stock Oplus Camera remains untouched.

### Option 2: Local One-Command Rebuild (APK + KSU Module)

```bash
bash miui-camera-port/scripts/rebuild_from_base.sh
```

### Host Debug Collector (`MiuiCameraDebug`)

```bash
bash miui-camera-port/scripts/collect_debug_logs.sh
```
