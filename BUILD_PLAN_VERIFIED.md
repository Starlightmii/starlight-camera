# Starlight Camera — Verified Hardware & Architecture Plan

## Verified Hardware Target (`starlight-camera-app/recon/`)
- **Device**: Redmi Note 10 Pro / Pro Max (`sweet` 108 MP S5KHM2 / `sweetin` 64 MP GW3 & 108 MP HM2), Snapdragon 732G (SM7150), Adreno 618 (GLES 3.2 / Vulkan 1.1.128), `1080×2400 @ 120 Hz` (440 dpi, top inset `93 px`, punch-hole `507–573 px`).
- **ROM / Runtime**: ColorOS 17 (Android 17 / API 37) over `sweet` MIUI 14 CamX Camera2 HAL, SELinux Enforcing, KernelSU 3.0.0.
- **Public Camera2 Topology**:
  - `"0"`: Wide (`sweet_s5khm2`, `LEVEL_3`, RAW, Manual Sensor, normal `4000×3000`, proven QCFA/SR `12000×9000` 108 MP & `9248×6936` 64 MP on `sweetin`, `8192×6144` 50 MP, f/1.9, 6.04 mm, ISO 50–2000, shutter `41.58 µs – 39.08 s`, 10x hardware zoom).
  - `"1"`: Front (`sweet_imx471_front`, `2320×1744`, f/2.45, 3.49 mm).
  - `"2"`: Depth (`sweet_gc02m1`, `1600×1200`, f/2.4).
  - `"3"`: Macro (`sweet_ov5675_macro`, `2592×1944`, f/2.4).
  - `"7"`: UltraWide (`sweet_imx355`, `3280×2464`, f/2.2, 1.65 mm).
  - `"8"`: Logical Depth+Wide (`physicalIds [2, 0]`).
- **Proven 108 MP Capture Rule (`hires108-probe` PASS)**:
  - Public camera `"0"` accepts `12000×9000` JPEG BLOB + `1440×1080` preview from a standard APK with zero vendor session params.
  - **Mandatory Workaround**: Omit `CaptureRequest.JPEG_QUALITY` and `CaptureRequest.CONTROL_AF_MODE` on the `12000×9000` capture request (CamX throws `UnsupportedOperationException: Expected native type 1, but got 0` if set).
- **Video & Stability Ground Truth**:
  - `camera.disable_zsl_mode=1` globally (never rely on ZSL).
  - Normal video: `4K30` H.264/HEVC, EIS supported (`OFF`/`ON`).
  - Constrained high-speed video: `1920×1080@120fps` (batch 4), `1280×720@240fps` (batch 8), `720×480@240fps` (batch 4).
- **Android 17 Safety Compliance (Compiled with SDK 36)**:
  - Declares `android.permission.ACCESS_LOCAL_NETWORK` for LAN Live Stream & mDNS.
  - Zero `static final` reflection, zero `MessageQueue` reflection.
  - Tiled `2048×2048` FBO GPU processing for 64/108 MP and StarUpscale (`MemoryLimiter` & Adreno 128 MB SSBO safe).
  - `useLegacyPackaging = false`.
- **Verified Assets Copied**:
  - 28 verified PNG LUTs (strictly excluding 23 encrypted files & 138 zero-byte previews).
  - 24 shutter/UI sounds across `default`, `modern`, `art`, `old`.
  - 3 watermark WebPs + `LG1055-Light.ttf`, `Space Grotesk`, `JetBrains Mono`.
- **KernelSU Prop Safety (`< 92` bytes)**:
  - `vendor.camera.aux.packagelist` -> 79 bytes (appends `,com.starlight.camera`).
  - `persist.vendor.camera.privapp.list` -> 56 bytes (appends `,com.starlight.camera`).
  - Stock `com.oplus.camera` is never modified or disabled.

**Credits: Starlight**
