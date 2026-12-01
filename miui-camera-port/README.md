# Starlight MIUI Camera 6.1 Port — ColorOS 17 (`sweet` / `sweetin`)

**Credits: Starlight**

All-in-one flashable KernelSU `priv-app` module and full signed APK (`compat20`, `vc 1502307086`) for MIUI Camera `6.1.000360.0` (`com.android.camera`) on Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`) running ColorOS 17 (Android 17 / SDK 37).

## Ready-to-Flash Artifacts (`compat20`)

- **All-in-One KernelSU Module (Flash & Reboot — Recommended)**:
  `artifacts/Starlight-MiuiCamera-6.1-compat20-vc1502307086-ColorOS17-KSU.zip` (`153.66 MB`)
  - SHA-256: `27dfc828815589291b35afe48543f75da20f97947ce86beb2166abd750015ea2`
  - Installs MIUI Camera 6.1 systemlessly into `/system/priv-app/MiuiCamera/MiuiCamera.apk` (uncompressed `ZIP_STORED`), grants `privapp-permissions` and `hiddenapi` whitelist, applies safe `sweet`/`sweetin` CamX non-ZSL + high-FPS + aux sensor `system.prop` overrides, includes a 3-strike anti-bootloop guard, and provides an optional `system/vendor/lib64/` drop-in slot. Stock `com.oplus.camera` is never touched.
- **Standalone Signed APK**:
  `artifacts/MiuiCamera-6.1-compat20-glass-vc1502307086-signed.apk` (`161,118,792` bytes)
  - SHA-256: `5d97b74c6ad45f55f12f0d52856d8d49774dbcf2f1295b2542aa180b1136b117`
  - `com.android.camera` `6.1.000360.0` (`versionCode 1502307086`, `minSdk 29`, `targetSdk 34`, APK Signature Scheme v3, 4K-aligned `.so`, 4-byte-aligned `resources.arsc`)
- **GitHub Releases**: Pushing to `main` automatically builds and publishes both full binaries directly under **GitHub Releases → `miui-6.1-compat20`** (zero Git LFS pointer issues).

## What Changed in `compat20`

1. **High-Res (64/108MP) & 4K60 HAL Crash Guard (`StarlightHalGuard.java` + `ea/p2.smali`)**:
   - Fixes the `com.qti.chi.override.so` `FeatureZSL::GetRequiredPipelines` SIGSEGV tombstone by sanitizing incompatible Xiaomi vendor `opMode >= 0x8000` sessions to `SESSION_REGULAR` (non-ZSL) with an automatic crash-guard fallback.
2. **True 1080p 60/120fps HFR & Video 1x Wide FOV (`d1/u0.smali`, `ea/z.smali`, `cj/u.smali`, `VideoModule.smali`)**:
   - Adds a proper `0x678 -> "6,120"` (`1080P 120FPS`) switch entry in `d1/u0.smali`, negotiates real hardware `CONTROL_AE_TARGET_FPS_RANGE` in `ea/z.smali`, and updates `MediaRecorder` FPS & bitrate in `cj/u.smali` — eliminating the `29.974fps` VLC lock.
   - Aligns Video `1x` FOV with Photo by disabling forced automatic EIS crop when `ShootSteady` is off.
3. **Live Stream Mode Crash Fixed (`FriendModule.smali` + `FriendModeParam.smali`)**:
   - Eliminates the `FriendModeParam.<init>` → `JSONObject(null)` `NullPointerException` when opening **Live Stream** from Extra/More Modes.
4. **3-Theme Switcher + Crisp `LV`/`LA` Leica Badge (`StarlightTheme.java` + `ge/a.smali`)**:
   - Choose between **ColorOS 17 Liquid Glass** (default), **MIUI Default**, and **Leica Dark** in Main Settings — dynamically skinning MIUI Camera's live zoom capsule, submenu tray, mode strip, pills, HUD, and native dark Settings dialogs.
   - Intercepts Xiaomi's 83-byte solid-white placeholder WebPs (`ic_west_coast_*` / `ic_cvtype_item_*`) and renders crisp custom **`LV` / `LA`** vector Leica badges.
5. **6 Camera & UI Sound Packs (`StarlightSounds.java` + `a0/d6.smali`)**:
   - Adds **Genshin Live** (Teyvat Kamera & dialog celesta chimes) and **Pro Mechanical** (Leica M / DSLR multi-transient shutter & brass detent) alongside **Sakura Chime**, **Cyber Mecha**, **Crystal**, and **Stock**.
6. **System Stats HUD Above Chevron + Live Adreno 618 GPU Telemetry (`StarlightStatsHud.java`)**:
   - Relocated **centered above the top-bar chevron (`v`)** inside the black top bezel so it never covers Pro Mode's histogram or viewfinder, now showing real `kgsl-3d0` Adreno 618 GPU load `%` & clock `MHz`, thermal °C, RAM, and live negotiated FPS.
7. **Visible Video SR Submenu Injection & Active `MiuiCameraDebug` Logging (`FragmentTopMenu.smali` + `StarlightLogger.java`)**:
   - Hooks `FragmentTopMenu.show()` and `refreshTopMenu()` so **Video SR** appears cleanly inside the pulled-down Video tray.
   - Bridges real-time lifecycle, mode, HAL session, FPS negotiation, upscale, and UI events directly into `MiuiCameraDebug` (replacing passive `heartbeat: alive` logs).

## Install Instructions

### Option 1: Single Flashable KernelSU Module (Recommended)

1. Download `Starlight-MiuiCamera-6.1-compat20-vc1502307086-ColorOS17-KSU.zip` from **GitHub Releases → `miui-6.1-compat20`** (or `miui-camera-port/artifacts/`).
2. Flash in **KernelSU Manager → Modules → Install** and reboot once.
3. MIUI Camera (`com.android.camera`) appears immediately in your launcher with full `priv-app` permissions and `sweet`/`sweetin` CamX props; stock Oplus Camera remains untouched.

### Option 2: Local One-Command Rebuild (APK + KSU Module)

```bash
bash miui-camera-port/scripts/rebuild_from_base.sh
```

### Host Debug Collector (`MiuiCameraDebug`)

```bash
bash miui-camera-port/scripts/collect_debug_logs.sh
```
