# Oplus Camera Config Highlights

Source: `my_product/etc/camera/config/oplus_camera_config` in the ColorOS 17
`sweet` port tree.
SHA-256: `8c0c3bf22c0549c039c901b64ace3182cc6b3679dbad7ef1c145f7b146beab76`.

Related: `my_product/etc/camera/engineer_camera_config`
(SHA-256 `075c42fdc284234fb105010576592004dccd2806b86974106d3373ee7c6f3da1`)
sets `com.oplus.engineercamera.configure.first.rear.fullsize=8192x6144` and
`...second.rear.fullsize=8192x6144`, both with `support=1`.

This file records the device-side app configuration, not raw HAL capability.
It constrains the stock Oplus Camera UI; it does not by itself limit a new
Camera2 app.

## Still capture

| Key | Value | Meaning |
|---|---|---|
| `com.oplus.high.picturesize` | `8192x6144` | Stock high-resolution output, 50.3 MP |
| `com.oplus.high.picturesize.yuv` | `1` | High-res path uses YUV |
| `com.oplus.feature.high.pixel.support` | `1` | High-pixel feature enabled |
| `com.oplus.feature.highpixel.merge.support` | `1` | High-pixel merge enabled |
| `com.oplus.configure.stream.size.custom.support` | `1` | Custom stream-size support advertised |
| `com.oplus.ultra.wide.high.picturesize` | `0` | UW high-res disabled |
| `com.oplus.ultra.wide.high.supported.picturesize` | `8000x6000` | UW high-res size, disabled |
| `com.oplus.tele.high.picture.size.support` | `0` | Tele high-res disabled |
| `com.oplus.tele.high.supported.picturesize` | `9248x6944` | Tele high-res size, disabled |
| `com.oplus.feature.professional.raw.support` | `0` | No RAW in stock app |
| `com.oplus.feature.professional.super.raw.support` | `0` | No Super RAW |
| `com.oplus.10bits.heic.encode.support` | `0` | No 10-bit HEIC |
| `com.oplus.motion.capture.support` | `1` | Motion photo enabled |
| `com.oplus.camera.livephoto.support` | `0` | Live Photo disabled |
| `com.oplus.camera.docscan.mode.support` | `0` | Doc scan disabled |
| `com.oplus.feature.portrait.support` | `1` | Portrait enabled |
| `com.oplus.feature.suppernight.support` | `1` | Super Night enabled |
| `com.oplus.feature.id.photo.support` | `1` | ID photo enabled |
| `com.oplus.feature.macro.mode.support` | `1` | Macro mode enabled |

There is no 108 MP key in this config. `8192x6144` is 50.3 MP, so the stock
Oplus high-resolution UI and the stock engineer camera both treat 50 MP as the
"full-size" output. The APK also contains no `high_resolution_icons_108M`
resource; `108M` is a generic string. The HAL advertises a 12000x9000 vendor SR
stream, but stock capture does not use that resolution. Runtime check: the
stock camera's default Photo session on camera 0 was `1440x1080` YUV preview
plus `4000x3000` JPEG. The separate HI-RES mode shows `50 MP` and configures
`1440x1080` preview + `8192x6144` JPEG BLOB, so the configured 50 MP path is
accepted by the HAL; no capture was taken.

## Video

| Key | Value | Meaning |
|---|---|---|
| `com.oplus.feature.video.4k.support` | `1` | 4K enabled |
| `com.oplus.feature.video.4k.60fps.support` | `0` | No 4K60 |
| `com.oplus.feature.video.8k.support` | `0` | No 8K |
| `com.oplus.feature.video.1080p.60fps.support` | `1` | 1080p60 enabled |
| `com.oplus.feature.video.720p.60fps.support` | `1` | 720p60 enabled |
| `com.oplus.feature.video.front.1080p.60fps.support` | `0` | Front 1080p60 disabled |
| `com.oplus.feature.slowvideo.1080p.support` | `1` | 1080p slow motion enabled |
| `com.oplus.tunning.1080p.hfr.fps` | `120` | 1080p HFR ceiling |
| `com.oplus.tunning.720p.hfr.fps` | `240` | 720p HFR ceiling |
| `com.oplus.default.video.codec` | `H264` | Default codec |
| `com.oplus.feature.video.eis.support` | `0` | Oplus EIS feature flag off |
| `com.oplus.feature.video.super.eis.support` | `0` | Super EIS off |
| `com.oplus.feature.video.10bit.support` | `0` | No 10-bit video |
| `com.oplus.feature.movie.mode.support` | `0` | Movie mode off |
| `com.oplus.feature.movie.mode.log.support` | `0` | No movie LOG |

## Multi-camera and display

| Key | Value | Meaning |
|---|---|---|
| `com.oplus.third.party.app.sat.support` | `0` | Third-party apps do not get Oplus SAT behavior |
| `com.oplus.feature.hw.manufacturer.qualcomm` | `1` | Qualcomm-specific path |
| `com.oplus.feature.DCIP3.support` | `0` | Stock app does not force DCI-P3 |
| `com.oplus.wcg2.support` | `0` | No WCG2 flag |

## Implications

- Do not treat the stock Oplus `108M` string as proof of 108 MP support. The
  device config selects 50 MP high-resolution.
- `com.oplus.third.party.app.sat.support=0` means a new app must not depend on
  Oplus SAT behavior; use standard Camera2 logical/physical camera discovery.
- Decompiled stock code (`BaseMode`, `CaptureProcessor`) selects
  `com.oplus.high.picturesize` for high-resolution capture; it uses
  `getHighResolutionOutputSizes(35)` only to extend the candidate list and does
  not contain a 12000x9000 size constant. The extra candidate-extension step is
  gated by `com.oplus.custom.stream.configuration.support`, which this config
  does not set.
- The 12000x9000 vendor SR stream remains a separate HAL experiment.
- The stock APK contains debug strings `/data/vendor/camera_debug_ui/hal_config_set`
  and `/data/vendor/camera_debug_ui/iq_config_set`, but that directory does not
  exist on this build; it is not a currently usable override. `CameraConfig`
  has no `/sdcard` override for the stock app.
- The engineer app's `ConfigDataBase` does read
  `/sdcard/engineer_camera_config/engineer_camera_config.json` and
  `/my_product/etc/camera/engineer_camera_config`; it can override
  `first.rear.fullsize` and `camera.type.list`. On this build no `/sdcard`
  engineer config exists, and `CameraAutoTest` still targets camera 0 or 8
  depending on the action, while its `a(0)` check resolves to the last type-0
  camera. This is not a clean route to wide 108 MP; a Camera2 probe remains the
  direct test.
