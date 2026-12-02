# Starlight Camera — Recon Report

Date: 2026-12-03. Device: OnePlus `CPH2573` / `OP595DL1` (sweet/sweetin),
ColorOS 17, Android 17. Read-only recon; no app code, no phone modifications,
no reboots.

Canonical location: `starlight-camera-app/recon/` in the Starlight Ports repo
(ported from the previous standalone workspace; local commit `4655843a`).

## Executive summary

The platform is capable of a first-party camera with native Camera2, GLES3/
Vulkan LUT processing, a 120 Hz AGSL glass UI, 4K30 video, 1080p120/720p240
slow motion, and app-level StarUpscale/Live Stream/Control API features.

The 12000x9000 stream is a vendor “super-resolution” stream, not a normal Camera2
stream. It is exposed through `org.codeaurora.qcamera3.quadra_cfa` and
`xiaomi.scaler.availableSuperResolutionStreamConfigurations`, while normal and
limit stream configurations stop at 4000x3000. Stock capture uses 8192x6144
(50 MP). Runtime testing (2026-12-03) confirmed an ordinary signed app can open
camera 0, configure a 12000x9000 JPEG BLOB, and capture a real full-height JPEG;
remaining risk is metadata quirks and tiling cost, not stream availability.

The MIUI Camera route is not a viable foundation for the new app: its engine
and SR libraries are only in a disabled KSU module, the module's package-list
properties exceed Android's 92-byte limit, and its qigsaw feature splits are not
installed. The new app should be a native Camera2/GLES app that coexists with
the stock Oplus camera.

## Device and runtime

| Field | Value |
|---|---|
| Device | `OP595DL1`, model `CPH2573`, serial `dd89fda1` |
| OS | ColorOS 17 / Android 17 / SDK 37 |
| Security patch | `2026-11-01` |
| SoC | SM7150 / Snapdragon 732G, arm64-v8a |
| Root | KernelSU 3.0.0, adb shell uid 0, SELinux Enforcing |
| Display | 1080x2400, 120 Hz/60 Hz, 440 dpi, punch-hole 507–573, top inset 93 px |
| GPU | Adreno 618, GLES 3.2, Vulkan 1.1.128; max 16384 texture, 128 MB SSBO, FP16 |
| Color | NATIVE/SRGB/DISPLAY_P3 modes; `ro.oplus.ui.hdr=false`; SurfaceFlinger wide-color support reported 0 |

`ro.hwui.use_vulkan=true`, `ro.hardware.egl=adreno`,
`ro.hardware.vulkan=adreno`. AGSL/RuntimeShader is available on Android 17 and
is suitable for the Liquid Glass UI; use GLES for camera preview and export.

## Camera topology

Nine HAL devices; six public API1 IDs:

| Public | HAL | Sensor | Role | Normal max | Vendor SR |
|---:|---:|---|---|---|---|
| 0 | 0 | `sweet_s5khm2` | Wide | 4000x3000 | advertised |
| 1 | 1 | `sweet_imx471_front` | Front | 2320x1744 | no (16 MP hidden) |
| 2 | 2 | `sweet_gc02m1` | Depth | 1600x1200 | no |
| 3 | 3 | `sweet_ov5675_macro` | Macro | 2592x1944 | no |
| 7 | 4 | `sweet_imx355` | UltraWide | 3280x2464 | no |
| 8 | 5 | `sweet_s5khm2` | Wide logical | 4000x3000 | yes |

Hidden HAL 6 is a logical UW+wide camera (`physicalIds [4,0]`); hidden HAL 7 is
another wide camera. Public 8 is the logical depth+wide camera
(`physicalIds [2,0]`), not UW+wide. The exact service mapping is:

```
Device 0 -> "0"
Device 1 -> "1"
Device 2 -> "2"
Device 3 -> "3"
Device 4 -> "7"
Device 5 -> "8"
```

Wide: f/1.9, 6.04 mm, no OIS, 10x digital zoom, ISO 50–2000. Front: f/2.45,
3.49 mm. Ultra-wide: f/2.2, 1.65 mm. Macro/depth: f/2.4.
`camera.disable_zsl_mode=1`; do not assume ZSL. AE/AWB lock and manual sensor
controls are available; HDR is via scene mode.

## 108 MP verdict

- Sensor: Samsung S5KHM2, QCFA 12000x9000, active/binned 4000x3000.
- Exposure paths:
  - `org.codeaurora.qcamera3.quadra_cfa.availableStreamConfigurations`:
    BLOB 12000x9000, YUV 12000x9000.
  - `xiaomi.scaler.availableSuperResolutionStreamConfigurations`: BLOB/YUV
    12000x9000 plus private 1440x1080 preview.
  - `xiaomi.scaler.availableLimitStreamConfigurations` and standard
    `android.scaler` stop at 4000x3000.
- `camxoverridesettings.txt` sets `exposeFullSizeForQCFA=FALSE` and
  `useFeatureForQCFA=1`.
- The stock Oplus camera is configured for `com.oplus.high.picturesize =
  8192x6144` (50 MP), not 108 MP; its `108M` string is generic and there is no
  108 MP config key or 108 MP icon. The stock engineer camera also uses
  `8192x6144` as full-size. Decompiled stock code selects that config value for
  high-resolution capture; it does not select a 12000x9000 size. Stock Oplus is
  not evidence that the 12000x9000 path is usable by a normal app; the
  12000x9000 stream may be downscaled to 50 MP or rejected.
- JPEG BLOB maximum: 36,000,008 bytes for wide; 12,138,248 front.
- Hardware encoders are 4096x2160-class. There is no 108 MP HEIC path.
- 12000x9000 RGBA is 432 MB; Adreno supports 16384 textures and 128 MB SSBOs,
  but not one 432 MB RGBA upload. Tile the processing.
- Required runtime test (2026-12-03): the approved Camera2 probe
  (`com.starlight.camera.probe`) opened camera 0, configured a session with a
  12000x9000 JPEG BLOB plus a 1440x1080 YUV preview, and delivered a real JPEG
  frame at height 9000 (format 256) using a default still-capture template. No
  session parameter or privileged package was required. Setting standard capture
  keys (`CaptureRequest.JPEG_QUALITY`, `CONTROL_AF_MODE`) on this stream throws
  `UnsupportedOperationException: Expected native type 1, but got 0`, so common
  metadata has non-standard handling here even though the stream itself works.
  Evidence: `05_validation/results/hires108-probe/`.

Fallback design: 12 MP binned capture via public camera 0/8, with optional
108 MP only when the vendor SR path succeeds. Do not make 108 MP the default or
promise 108 MP HEIC.

## Runtime baseline (2026-12-03)

- `android.media.action.STILL_IMAGE_CAMERA` with `com.oplus.camera` launches
  `com.oplus.camera/.Camera` and opens camera 0. In Photo mode, active streams
  were `1440x1080` YUV preview and `4000x3000` JPEG still; this is the normal
  12 MP path.
- The Oplus mode drawer exposes **HI-RES**. Selecting it shows `50 MP` and
  configures camera 0 with `1440x1080` preview plus an `8192x6144` JPEG BLOB
  (`ImageReader-8192x6144f21m32`). The BLOB stream had 0 frames because no
  shutter was pressed, but the session was accepted by the HAL. This proves the
  stock 50 MP path; it does not prove 12000x9000. Note that 8192x6144 is not in
  the standard `android.scaler.availableStreamConfigurations`; the app requested
  it anyway and the HAL accepted it, so custom BLOB sizes are accepted. Evidence:
  `05_validation/results/hires/`.
- General/Photo/Formats settings expose no high-resolution toggle; HI-RES is a
  mode, not a setting.
- The same action with `com.android.camera` launches MIUI
  `com.android.camera/.Camera` and opens hidden camera 6. Active streams were
  `1440x1080` preview, `3280x2464` BLOB, and `4000x3000` BLOB. Hidden logical
  camera 6 is reachable by a data app.
- `com.oppo.gallery3d.action.review` with a MediaStore image URI launches
  Gallery2 `ViewGallery` and displays the photo. `com.android.camera.action.REVIEW`
  resolves to a chooser containing Google Photos and Gallery2, not directly to
  Gallery2.
- `com.oplus.engineercamera` `V4.0` is installed in `/system_ext`; its
  `EngineerCameraMain` action opens a diagnostic UI with after-sale, state
  verify, and other tabs. Its sensor-info screen lists camera IDs 0–8 but reports
  only `1440x1080` for each; no 108 MP or full-size capture control was visible.
- The engineer app's `CameraAutoTest` accepts `--ez test_fullsize true` and
  should select `8192x6144`, but a preview-only run opened camera 0 with
  `2400x1080` preview and `1440x1080` JPEG. Logcat showed a missing vendor tag
  `com.oplus.is.sdk.camera.package` during `createCaptureSession`. No photo was
  captured. This is a negative result for the engineer full-size shortcut.
- The engineer UI reports `CameraType: 0` for all IDs 0–8; its
  `Camera2Characteristics` map collapses onto key 0, so the fullsize branch
  never matches camera 0. Its per-ID Raw/JPEG lists also all read
  `1440x1080`, so that screen is not a trustworthy size inventory.
- An apparent device disconnect after launching the stock camera was a stale
  host adb server: `lsusb` still showed `18d1:4e11`, serial `dd89fda1`.
  `adb kill-server; adb start-server` restored it without a phone change.
- Evidence: `05_validation/results/baseline/`, `05_validation/results/hidden6/`,
  `05_validation/results/gallery/`.

## Streams, video, and media

- Standard stream formats observed: 32 RAW_SENSOR, 33 BLOB, 34 PRIVATE,
  35 YUV_420_888, 36 RAW_OPAQUE, 37 RAW10.
- Normal video: 4K30 H.264/HEVC.
- High-speed: 1080p120, 720p240, 480p240; batch 4/8/2/4. No 1080p240/720p480.
- Stabilization: OFF/ON, EIS; no preview-stabilization flag.
- `vendor.media.vpp.sr.internal.enable=1` and
  `vendor.media.vpp.osie.internal.enable=1` are set; this is a vendor media
  VPP SR/OSIE path, not a camera HAL feature.
- `camera.disable_zsl_mode=1`; `android.jpeg.maxSize` varies by sensor.
- Camera HAL services: camera service 2.0/2.1/2.2, provider 2.4 legacy,
  `media.camera`, `media.camera.proxy`, and the Oplus sendextcamcmd service.
  No mialgo/postproc HAL service.
- 67 camera libs: QTI CamX/CHI + ArcSoft nodes; no active mialgo engine.

## UI and LUT pipeline

- Display is 1080x2400 at 120 Hz, with a 93 px cutout inset and punch-hole.
- Adreno 618 handles GLES 3.2 and Vulkan 1.1.128; AGSL is available.
- Recommended split: AGSL/RenderEffect for the glass chrome and blur; GLES
  SurfaceTexture for preview; GLES 3D LUT and tiled export for stills; MediaCodec
  surface path for video.
- Asset catalog: 237 usable LUTs, 12 watermarks, 24 sounds, 1 MIUI font, 13
  shader sources, 11 light effects, 8 effect guides.
- LUT formats: 104 x 16³ RGB, 77 x 64³ RGB, 42 x 64³ RGBA, 8 x 16³ RGBA,
  5 JPEG previews. 23 files are encrypted/unreadable (18 `cvstyle`, 5
  `normal_*`).
- 138 of 401 filter previews are zero-byte placeholders.
- Oplus assets: 124 shaders + 4 fonts; names are obfuscated; use as reference
  only after license review.
- `Miui-Light.ttf` (3.3 MiB) and `watermark_font_2300_3199.dat` are available,
  but licensing must be confirmed before shipping.

## StarUpscale and video SR

- Existing app code already has reusable pieces:
  - `StarlightSR` / `StarlightSRDefault` for still SR, color matrix, unsharp,
    EXIF, tiled/banded processing.
  - `StarlightGL` for tiled offscreen GLES SR.
  - `StarlightVideoGL` / `StarlightVideoTranscoder` for hardware decode -> GL
    -> hardware encode video SR.
- MIUI SR/AI libs (`libsdk_sr.so`, `lib_sr_models.so`,
  `libmiai_portraitsupernight.so`, etc.) exist only in the disabled
  `miuicamera_leica_61` KSU module (157.15 MiB total). They are not public
  libraries and cannot be assumed usable by an ordinary app.
- `almalence_sr_params_wide/tele.config` are vendor tuning files; no Almalence
  library was found in active vendor paths.
- Recommended: ship the app-side Starlight SR pipeline first, then evaluate
  vendor SR/OSIE only if a supported API appears.

## Live Stream and Control API

- No public Oplus camera preview stream API was found. Oplus
  `RemoteService` is protected by
  `com.oplus.camera.remote.service.permission.CAPTURE_PREVIEW`.
- Implement Live Stream internally: Camera2 -> GL -> MediaCodec -> local
  socket/HTTP/WebRTC-style transport; keep it app-level and permission-scoped.
- Control API should be app-local (Binder/foreground service or local socket)
  with explicit user consent; do not depend on Oplus signature permissions.
- VPP SR/OSIE may improve video, but no app-facing control was identified.

## ColorOS integration

- Stock camera: `com.oplus.camera` 7.006.191, system/privapp, `SYSTEM_CAMERA`,
  `MANAGE_EXTERNAL_STORAGE`, `WRITE_MEDIA_STORAGE`, broad Oplus signature
  permissions. Do not replace or disable it.
- New app can register standard camera intents and coexist; user chooses the
  default.
- `com.oneplus.camera` is only a 12.7 KiB platform-signed trampoline in
  `/system/app/OnePlusCameraTrampoline`; it forwards `STILL_IMAGE_CAMERA` to
  `com.oplus.camera`, falling back to `com.android.camera`. It is one of three
  default `STILL_IMAGE_CAMERA` handlers, so unqualified starts may show a
  chooser. Do not treat it as a camera implementation.
- Gallery: `com.oneplus.gallery` 17.10.66.
  - `com.android.camera.action.REVIEW` resolves via chooser to Google Photos or
    Gallery `ViewGallery`.
  - `com.oppo.gallery3d.action.review` and `oplus.gallery.action.review` resolve
    uniquely to `com.oneplus.gallery/com.oppo.gallery3d.app.Gallery2`.
  - `android.media.action.REVIEW` has no handler.
  - Secure/lockscreen review contract is unverified; plan an in-app review
    screen.
- Oplus Camera unit SDK jar is public; `androidx.camera.extensions.impl` is
  exposed. New app can use public camera extensions but not Oplus signature
  permissions.

## MIUI Camera status

- Installed `com.android.camera` 6.1.000360.0/vc1502307088 (compat22), data app,
  154 MB base APK, only base split installed.
- `SYSTEM_CAMERA` requested but not granted; hidden API enforcement disabled.
- Qigsaw features not installed: `mimojifu`, `mimojifu2`, `milive`,
  `panorama`, `ambilight`, `vlog2`, `clone`, `movielens`.
- `miuicamera_leica_61` KSU module is disabled. It contains seven libs
  (157.15 MiB) but its `post-fs-data.sh` sets 103/95-byte property values,
  exceeding the 92-byte limit. The device module tree lacks the privapp/hidden
  API XML present in the local fix source.
- MIUI is not the recommended base for Starlight Camera. Keep it as an
  experimental fallback only.

## Feasibility matrix

| Area | Verdict |
|---|---|
| Normal Camera2 photo/video | Green |
| Stock 50 MP HI-RES (`8192x6144`) | Green, session configured |
| All public sensors (wide/front/depth/macro/UW) | Green |
| Hidden logical UW+wide | Yellow, hidden-vendor discovery needed |
| 108 MP still | Green, probe delivered 12000x9000 JPEG; watch key quirk |
| 108 MP HEIC | Red, no hardware path |
| 108 MP LUT export | Yellow, tiling required |
| 4K30 / 1080p120 / 720p240 | Green |
| AGSL Liquid Glass UI | Green |
| 64³ LUT preview/export | Green |
| App-side StarUpscale | Green, reusable code exists |
| MIUI engine/SR reuse | Red/yellow, module/lib exposure unresolved |
| Live Stream | Green as app-level pipeline |
| Control API | Green as app-local service |
| Gallery review | Green; explicit Gallery2 review confirmed |
| Secure review | Yellow, contract unverified |

## Recommended next steps

1. Accept this recon handoff and write the architecture/feature spec.
2. Vendor-SR probe completed (see verdict): camera 0 accepts 12000x9000 BLOB and
   returns a real full-height JPEG; no privapp/package-list requirement found.
   Remaining probe follow-ups: public 8 behavior, 108 MP decode/tiling timing.
3. Build the first app milestone with public cameras only: preview, 12 MP
   photo, 4K30 video, LUT preview, AGSL glass shell.
4. Add tiled 64³ LUT export and app-side SR.
5. Add 108 MP now that the vendor-SR probe passed, with 12 MP fallback; handle
   the capture-key quirk (default template works, standard keys throw).
6. Add gallery review via explicit Gallery2 and an in-app secure review screen.

## Evidence index

- `00_device_env/` — identity, root/SELinux, display, GPU, codecs.
- `00_workspace_inventory.md` — local repos/artifacts/hashes/reusable code.
- `01_camera_hal/CAMERA_HAL_SUMMARY.md` — HAL topology, 108 MP, streams,
  services, implications.
- `02_system_config/SYSTEM_CONFIG_SUMMARY.md` — props, property limits,
  permissions, vendor camera configs, KSU modules.
- `03_coloros_integration/COLOROS_INTEGRATION_SUMMARY.md` — Oplus/MIUI/Gallery
  packages and intents.
- `04_extracted_assets/ASSET_SUMMARY.md` — LUTs, watermarks, sounds, shaders,
  qigsaw.
- `05_validation/VALIDATION_PLAN.md` and `05_validation/results/` — runtime
  baseline, hidden-camera observation, Gallery review, remaining probes.
- Raw dumps and manifests under each numbered directory.

## Known gaps

- Resolved: 108 MP vendor-stream runtime acceptance proven via probe; a known
  quirk is that setting standard capture keys on the 12000x9000 stream throws
  `UnsupportedOperationException`. Probe sources/artifacts under
  `05_validation/results/hires108-probe/`.
- Secure/lockscreen Gallery review is unproven; no public secure review action
  is exposed.
- Encrypted LUT key is unknown.
- MIUI module libs' transitive dependencies and public-library exposure are
  untested.
- Oplus Sailfish image pipeline and VPP SR/OSIE app control are undocumented.
- Asset licensing must be resolved before redistribution.
