# Starlight Leica Camera v6.4 HyperOS Port Guide — Pure Stock UI Edition

Target Hardware: **Redmi Note 10 Pro / Pro Max (`sweet` / `sweetin`, Snapdragon 732G / Adreno 618)** running **ColorOS 17 / Android 17**.  
Credits: **Starlight**.

---

## Pure Stock Leica v6.4 UI Design

- **100% Untouched Stock Interface & App Icon**: Viewfinder, top bar, submenu, shutter, mode strip, and launcher icon remain authentic Xiaomi Leica Camera v6.4 HyperOS.
- **Everything Inside Core Camera Settings**: All Starlight features live cleanly inside native **Settings → General** and **Settings → Video** preference categories.
- **Zero Default Clutter**: Optional Stats HUD and AR overlays start **OFF** (unmounted from the viewfinder) and audio defaults to **Stock Leica HyperOS 6.4** until customized in Settings.

---

## Included Features in Core Camera Settings

1. **Android 17 Stability & Pro Video (`Settings → Video` + Background Guards)**
   - Universal `CaptureRequest.containsTarget(Surface)` shim, Slow-Mo `createHighSpeedRequestList` guard, and `CameraCharacteristics.getAllVendorKeys` safety wrapper.
   - `libMiFilterSDK.so` `CandySDK.setLutBitmap` ARGB_8888 sanitizer + pre-JNI crash-sentinel latch + Starlight 3D-LUT GPU fallback + Beauty unlock.
   - Auto `1080p 120fps` High-Speed Session on main rear lens, `4K 60fps` unlock, Movie `24fps` isolation, Wide FOV alignment, High-Res Non-ZSL fix (`64/108MP`), and Video Bitrate Boost tiers.
2. **Telemetry HUD & 11 DSP SFX Packs (`Settings → General`)**
   - Averaged multi-core CPU thermal zones + Battery/Skin °C, `/proc/stat` CPU%, free RAM, Battery%, and SELinux-safe KernelSU Adreno GPU load/MHz with FPS fallback — hidden by default with per-metric switches.
   - 11 selectable shutter & UI sound packs (defaults to Stock Leica HyperOS 6.4).
3. **StarUpscale GPU, Smart AI Auto-Naming & Optional AR Overlays (`Settings → General`)**
   - Direct one-tap **Run StarUpscale on Latest Photo Now** and **Run Video SR on Latest Video Now** actions plus Auto SR toggles, scale factor (`2x`–`4x`), edge sharpen slider, and Leica luma clarity.
   - Offline Smart AI Object Auto-Naming (`_Person`, `_Dog`, `_Food`, `_Sky`, etc.).
   - Optional AR Face Props (`Aviator`, `Cyber Visor`, `Gold Crown`, `Star Halo`, `Anime Ears`) and draggable Emoji Stickers — hidden by default, configured from Settings, and composited onto captured photos when active.
4. **Camera-Only LAN Live Stream & Remote Assist API (`Settings → General`)**
   - Direct **Start / Stop Camera-Only Live Stream** and **Copy Live Stream URL** actions right inside Settings.
   - Pure camera-only `PixelCopy` / `TextureView` feed (zero `MediaProjection`, zero screen capture) with browser remote control UI (`/`), `/stream.mjpeg`, `/snapshot.jpg`, `/control/*` & `/api/*`, Basic Auth, and RTMP/HTTP push.

---

## Release Artifacts (GitHub Release Tag: `leica-6.4-starlight`)

- **`Starlight-LeicaCamera-6.4-ColorOS17-KSU.zip`** — Recommended All-in-One KernelSU / APatch / Magisk priv-app module (stock `com.oplus.camera` untouched, 3-strike anti-bootloop guard, Android 17 `ACCESS_LOCAL_NETWORK` permission, active-only Adreno GPU mirror).
- **`LeicaCamera-6.4-Starlight-signed.apk`** — Standalone 4K-aligned signed APK.
- **`.sha256`** checksums for both artifacts.
