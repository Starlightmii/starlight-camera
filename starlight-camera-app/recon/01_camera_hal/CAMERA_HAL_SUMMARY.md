# Camera HAL Summary

Source: `dumpsys media.camera` from ColorOS 17 `CPH2573` (sweet/sweetin),
Android 17, captured 2026-12-02. Parser: `parse_camera_dump.py`; derived
profile: `camera_profile.json`.

## Topology

- Camera provider HAL: `android.hardware.camera.provider@2.4` legacy, reporting
  provider v2.5 and HAL device v3.5.
- Nine HAL devices; six exposed to API1. The exact public mapping is:

| HAL device | Public API1 ID | Sensor | Role | Active array | QCFA / full-size | Standard max | Vendor max | JPEG max |
|---:|---:|---|---|---|---|---|---:|---:|
| 0 | 0 | `sweet_s5khm2` | Wide | 4000x3000 | 12000x9000 | 4000x3000 | 12000x9000 BLOB/YUV | 36,000,008 |
| 1 | 1 | `sweet_imx471_front` | Front | 2320x1744 | 4640x3488 | 2320x1744 | 4640x3488 BLOB | 12,138,248 |
| 2 | 2 | `sweet_gc02m1` | Depth | 1600x1200 | — | 1600x1200 | 1600x1200 | 5,760,008 |
| 3 | 3 | `sweet_ov5675_macro` | Macro | 2592x1944 | — | 2592x1944 | 2592x1944 | 15,116,552 |
| 4 | 7 | `sweet_imx355` | UltraWide | 3280x2464 | — | 3280x2464 | 3280x2464 | 24,245,768 |
| 5 | 8 | `sweet_s5khm2` | Wide logical | 4000x3000 | 12000x9000 | 4000x3000 | 12000x9000 BLOB/YUV | 36,000,008 |
| 6 | hidden | `sweet_s5khm2` | Wide logical | 4000x3000 | 12000x9000 | 4000x3000 | 12000x9000 BLOB/YUV | 36,000,008 |
| 7 | hidden | `sweet_s5khm2` | Wide | 4000x3000 | 12000x9000 | 4000x3000 | 12000x9000 BLOB/YUV | 36,000,008 |
| 8 | hidden | `sweet_imx471_front` | Front | 2320x1744 | 4640x3488 | 2320x1744 | 4640x3488 BLOB | 12,138,248 |

Logical camera relationships: device 5 has physical IDs `[2,0]` (depth + wide)
and maps to public 8. Device 6 has physical IDs `[4,0]` (ultra-wide + wide) and
is hidden. Device 7 is a hidden wide camera. Public 8 is therefore the
logical depth+wide camera, not the ultra-wide+wide camera.

The stock mapping is stored in the service header:

```
Device 0 -> "0"
Device 1 -> "1"
Device 2 -> "2"
Device 3 -> "3"
Device 4 -> "7"
Device 5 -> "8"
```

Runtime confirmation (2026-12-03): the stock Oplus camera opened camera 0 with
a `1440x1080` YUV preview and `4000x3000` JPEG still in Photo mode. Its HI-RES
mode showed `50 MP` and configured a `1440x1080` preview plus an `8192x6144`
JPEG BLOB; the BLOB stream had 0 frames because no capture was taken.
`8192x6144` is not listed in the standard `android.scaler.availableStreamConfigurations`;
the app requested it anyway and the HAL configured it. This custom-size path was
then extended to 12000x9000: the approved Camera2 probe (`results/hires108-probe/`)
opened camera 0, configured a 12000x9000 JPEG BLOB plus a 1440x1080 YUV preview,
and captured a real JPEG at height 9000 (format 256) using a default still-capture
template. Setting standard capture keys (`JPEG_QUALITY`, `CONTROL_AF_MODE`) on
that stream throws `UnsupportedOperationException: Expected native type 1, but
got 0`, but the default template works. MIUI
Camera opened hidden camera 6 with `1440x1080` preview, `3280x2464` BLOB, and
`4000x3000` BLOB streams. Hidden logical camera 6 is therefore reachable by a
normal data app; public 8 itself was not opened in this pass.

## 108 MP path

Standard `android.scaler.availableStreamConfigurations` and
`xiaomi.scaler.availableLimitStreamConfigurations` stop at 4000x3000. The
12000x9000 stream is exposed through two vendor paths:

- `org.codeaurora.qcamera3.quadra_cfa.availableStreamConfigurations`:
  `[33 12000 9000 0]`, `[35 12000 9000 0]`, `[35 12000 9000 1]`.
- `xiaomi.scaler.availableSuperResolutionStreamConfigurations`:
  `[33 12000 9000 0]`, `[35 12000 9000 0]`, `[35 12000 9000 1]`,
  plus private preview `[34 1440 1080 0]` and `[34 1440 1080 1]`.

`camxoverridesettings.txt` sets:

```
exposeFullSizeForQCFA=FALSE
useFeatureForQCFA=1
```

Interpretation: full-size QCFA is deliberately hidden from normal stream
configuration. The 108 MP output is a vendor “super-resolution” stream, not a
normal Camera2 JPEG/YUV stream. The app must discover and request the vendor
SR configuration; simply asking for a 4000x3000-class JPEG or a normal
`ImageReader` at 12000x9000 is not the exposed path.

The wide camera's QCFA dimension is 12000x9000 and the active/binned array is
4000x3000. The sensor mode table on the wide device includes
`12000x9000@6fps` (mode 6), `4000x3000@30fps`, `4000x2252@30fps`, and
`2252x1080@60fps` entries.

The stock Oplus Camera APK contains a generic high-resolution feature
(`com.oplus.camera.feature.high_resolution`), `108M` strings, remosaic keys,
and `getHighResolutionOutputSizes(35)`. The device-side config
(`my_product/etc/camera/config/oplus_camera_config`) sets
`com.oplus.high.picturesize=8192x6144`, `com.oplus.high.picturesize.yuv=1`,
`com.oplus.feature.high.pixel.support=1`, and
`com.oplus.feature.highpixel.merge.support=1`. It has no 108 MP key and the
APK has no `high_resolution_icons_108M` resource. On this device the stock
high-resolution UI therefore appears to target 8192x6144 (50 MP), not 108 MP;
`camera_mode_high_definition_108mp` is a generic string. The stock engineer
camera config likewise sets `first.rear.fullsize=8192x6144` and
`second.rear.fullsize=8192x6144`. The HAL advertises 12000x9000, but stock
capture treats 8192x6144 (50 MP) as full-size. The 12000x9000 vendor SR stream
was runtime-tested by a probe (see above) and returned a real full-height JPEG,
so it is not downscaled or rejected; only the standard capture-key quirk remains.

Open runtime question: whether an ordinary third-party package can request the
vendor SR stream, or whether the vendor tag is only honored for packages in
`vendor.camera.aux.packagelist` / the vendor privapp list. Resolved (2026-12-03):
an ordinary signed probe app requested and captured the 12000x9000 JPEG BLOB from
camera 0 without any vendor tag, package-list entry, or session parameter
(`results/hires108-probe/`). Remaining open item is the capture-key quirk.

## Formats and encoding

- Stream format IDs observed: `32=RAW_SENSOR`, `33=BLOB/JPEG`, `34=PRIVATE`,
  `35=YUV_420_888`, `36=RAW_OPAQUE`, `37=RAW10`.
- Standard max stream for all devices is format 34 (PRIVATE), not JPEG.
- Wide JPEG BLOB maximum size: 36,000,008 bytes.
- Front JPEG BLOB maximum size: 12,138,248 bytes.
- Depth: 5,760,008; macro: 15,116,552; ultra-wide: 24,245,768.
- Hardware codec XML is 4096x2160-class. There is no 108 MP HEIC encoder path;
  108 MP must use the vendor BLOB/YUV stream and app-side or vendor JPEG
  encoding, or a compressed vendor output.
- 108 MP HEIC is not viable with the exposed hardware encoders.

## Capabilities

All devices report `LEVEL_3` except the constraints implied by their sensor
sizes. Wide/front devices expose:

- `RAW`, `YUV_REPROCESSING`, `PRIVATE_REPROCESSING`
- `MANUAL_SENSOR`, `MANUAL_POST_PROCESSING`, `READ_SENSOR_SETTINGS`
- `BURST_CAPTURE`, `CONSTRAINED_HIGH_SPEED_VIDEO`
- `BACKWARD_COMPATIBLE`

Wide camera: f/1.9, 6.04 mm, no OIS (`availableOpticalStabilization=[0]`),
10x digital zoom, sensitivity ISO 50–2000, exposure 41.58 µs–39.08 s.
Front: f/2.45, 3.49 mm. Ultra-wide: f/2.2, 1.65 mm. Macro/depth: f/2.4.

`camera.disable_zsl_mode=1` is set globally: do not assume ZSL is available.
AE/AWB lock and manual sensor controls are available. Available control modes
are OFF/AUTO/USE_SCENE_MODE; scene modes include HDR.

## Video

- Normal encode ceiling: 4K30 for H.264/HEVC.
- High-speed: 1080p120, 720p240, 720p120/240, 480p240; batch sizes 4/8/2/4.
- No 1080p240 or 720p480 entry.
- Video stabilization modes: OFF/ON; EIS is present, no preview stabilization
  flag. `camxoverridesettings.txt` enables video beauty/filter/log/dual-video
  features and `isVideoBeautyEISSupported=TRUE`.
- `vendor.media.vpp.sr.internal.enable=1` and
  `vendor.media.vpp.osie.internal.enable=1` are set: media VPP exposes an
  internal video SR/OSIE path, separate from the camera HAL.
- `almalence_sr_params_wide.config` and `_tele.config` exist with multi-frame
  SR parameters (`maxSharpImages=10`, `superRes=1`, deep filter, deghost,
  alignment). No Almalence library was found in `/vendor/lib64` or
  `/system/lib64`; the params are present but the vendor SR implementation is
  not a public app library.

## Services and libraries

- `android.frameworks.cameraservice.service@2.0`, `@2.1`, `@2.2`.
- `android.hardware.camera.provider@2.4::ICameraProvider/legacy/0`.
- `media.camera`, `media.camera.proxy`.
- `vendor.oplus.hardware.sendextcamcmd.ISendExtCamCmdService/default`.
- No mialgo or camera post-processing HAL service is registered.
- Camera provider process: `vendor.camera-provider-2-4` (running).
- 67 camera library paths captured; QTI CamX/CHI plus ArcSoft nodes
  (`com.arcsoft.node.*`), `camera.qcom.so`, `com.qti.chi.override.so`,
  `com.qti.camx.chiiqutils.so`.
- MIUI-only `libmialgoengine.so` and the six large SR/AI dependencies exist
  only inside the disabled KSU module, not in active vendor/system paths.

## Implications for Starlight Camera

1. Use public Camera2 IDs 0/1/2/3/7/8 for normal operation. Use vendor/hidden
   discovery only for the logical UW+wide camera and 108 MP experiments.
2. Treat 108 MP as a vendor SR stream feature with preview + BLOB/YUV outputs;
   budget for 432 MB RGBA at 12000x9000 and tile all GPU work.
3. Prefer 4000x3000 private/YUV for preview/processing; use the 108 MP stream
   only for the final capture.
4. Do not promise 108 MP HEIC. Use JPEG BLOB or vendor compressed output.
5. Use 4K30 for normal video, 1080p120/720p240 for slow motion. Do not assume
   ZSL.
6. If LUT processing must apply to 108 MP, decode the BLOB or receive YUV and
   process in tiles; the Adreno 618 supports 16384px textures and 128 MB
   storage-buffer ranges, so a single 432 MB RGBA upload is not viable.

## Open validation

- Runtime request of `xiaomi.scaler.availableSuperResolutionStreamConfigurations`
  and `org.codeaurora.qcamera3.quadra_cfa.availableStreamConfigurations`
  — done: probe captured a 12000x9000 JPEG BLOB from camera 0.
- Vendor-key catalog extracted to `vendor_tags.json` (61 unique keys across
  `xiaomi.*`, `com.xiaomi.*`, `org.codeaurora.qcamera3.*`, `com.qti.*`),
  per legacy device. See `VENDOR_TAGS_SUMMARY.md`. The
  `android.request.available*Keys` arrays are numeric-coded in this dump, so
  vendor namespaces are read from the characteristic keys themselves.
- Whether the 108 MP SR stream requires a vendor session parameter, a
  privileged package, or only the vendor tag — none required (default template).
- The engineer app's `test_fullsize` preview extra did not produce an
  8192x6144 stream in the first pass (it stayed at 1440x1080 JPEG). The engineer
  UI also reports `CameraType: 0` for every camera, collapsing its type map; its
  per-ID size screen all reads 1440x1080 and is not reliable. The stock Oplus
  HI-RES mode separately proved that 8192x6144 is accepted, so no engineer-app
  full-size proof is needed.
- 12000x9000 runtime acceptance proven; the stock HI-RES proof (8192x6144) was
  extended to the 108 MP stream by the probe.
- Actual 108 MP BLOB size (12000x9000 confirmed via JPEG height 9000), quality,
  decode/tiling timing, and whether 12000x9000 YUV is deliverable.
- Public 8 (depth+wide logical) behavior; hidden 6 is confirmed reachable by
  MIUI Camera, but public 8 has not been opened.
- Front 4640x3488 full-size availability; no SR config is exposed for it.
- Gallery review: explicit Gallery2 review is confirmed; secure/lockscreen
  handoff is still unproven.
