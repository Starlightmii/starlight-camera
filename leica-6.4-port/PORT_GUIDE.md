# Starlight Leica Camera v6.4 HyperOS Port Guide — Pure Stock UI Edition

Target Hardware: **Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`, Snapdragon 732G / Adreno 618)** running **ColorOS 17 / Android 17**.  
Credits: **Starlight**.

---

## Pure Stock Leica v6.4 UI Design

- **100% Untouched Stock Interface, Themes & App Icon**: Viewfinder, top bar, menus, themes, shutter, mode strip, and launcher icon remain authentic Xiaomi Leica Camera v6.4 HyperOS.
- **Clean Nested Settings Submenus**: All Starlight options are organized into 5 clean submenu rows inside **Settings → General** plus high-FPS controls in **Settings → Video**.
- **ColorOS 17 Mode & Aux Lens Restoration**: Bundled `sweet`/`sweetin` `device_features` XMLs (`OP595DL1`, `ossi`, `sweetin`, `sweet`), MIUI framework shims (`DeviceLevelUtils`, `ComputilityLevelUtils`, `CameraOptManager`, `HapticFeedbackUtil`), `persist.vendor.cameraid.totalnum` SELinux + `CameraManager` fallback, SmartFOV anchor fallback, and safe `SessionConfiguration` `0x9002 -> 0x9005` crash guard.

---

## Included Features in Core Camera Settings

1. **Live Stream & Assist Cam (`Settings → General → Live Stream & Assist Cam`)**
   - Camera-only LAN watch server started exclusively from Camera Settings (no viewfinder button, zero `MediaProjection`, zero screen capture).
   - Built-in browser Assist Cam remote control (`/`, `/stream.mjpeg`, `/snapshot.jpg`, `/control/*`, `/api/*`), optional Basic Auth, and RTMP/HTTP relay push.
2. **Photo Upscaling (`Settings → General → Photo Upscaling`)**
   - Photo-only automatic post-capture upscaling that waits for stock capture processing (`IS_PENDING=0` + stable size) before running.
   - Saves an upscaled copy by default with an optional **Replace Original Photo** toggle, configurable scale factor (`2x`–`4x`), edge sharpen, and Leica luma clarity.
3. **System Status Overlay (`Settings → General → System Status Overlay (HUD)`)**
   - Master On/Off toggle (OFF by default) with independent per-metric toggles for CPU Temperature, Battery Temperature, CPU %, Adreno GPU %/MHz, RAM, Battery %, and FPS.
4. **Shutter & UI Sounds (`Settings → General → Shutter & UI Sounds`)**
   - 9 curated pro acoustic packs (Stock Leica 6.4 default, Leica M11, Leica M6, Leica Q3 Leaf, Hasselblad X2D, Pro Full-Frame DSLR, Vintage Film SLR, Studio Optical Reference, Cinema Tally & Dial) plus UI click toggle.
5. **Performance, GPU & HAL Engine (`Settings → General → Performance, GPU & HAL Engine`)**
   - Dedicated **GPU Acceleration** and **System Acceleration** On/Off toggles, Beauty Mode Unlock, Filter LUT Crash Guard & Reset, High-Res Non-ZSL fix (`64/108MP`), Sensor Profile (`sweet` / `sweetin`), and Diagnostics.
6. **High-FPS Pro Video (`Settings → Video`)**
   - **4K Max FPS** (`30` / `60`), **1080p Max FPS** (`60` / `90` / `120` High-Speed), **720p Max FPS** (`60` / `120` / `240` High-Speed), Auto High-Speed Session, Wide FOV Alignment, Video Bitrate Boost tiers, and 4K60 / Slow-Mo / Movie 24fps stabilization.

---

## Release Artifacts (GitHub Release Tag: `leica-6.4-starlight`)

- **`Starlight-LeicaCamera-6.4-ColorOS17-KSU.zip`** — No-mountify KernelSU / SukiSU Nova / APatch module with pre-zygote overlay self-mount fallback, ColorOS 17 `device_features`, `sepolicy.rule`, Android 17 `ACCESS_LOCAL_NETWORK`, 3-strike anti-bootloop guard, and active-only Adreno GPU stat mirror (stock `com.oplus.camera` untouched).
- **`Starlight-LeicaCamera-6.4-ColorOS17-Recovery.zip`** — TWRP / OrangeFox / PitchBlack direct `/system` flashable ZIP with zero KSU/SUSFS mount dependency.
- **`LeicaCamera-6.4-Starlight-signed.apk`** — Standalone 4K-aligned signed APK.
- **`.sha256`** checksums for all artifacts.
