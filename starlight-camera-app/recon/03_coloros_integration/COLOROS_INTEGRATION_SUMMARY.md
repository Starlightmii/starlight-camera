# ColorOS Integration Summary

Sources: `dumpsys package com.oplus.camera`,
`dumpsys package com.android.camera`, `dumpsys package com.oneplus.gallery`,
`gallery_query_activities.txt`, `gallery_review_resolve.txt`, and package core
dumps. Captured 2026-12-02.

## Stock Oplus Camera

| Field | Value |
|---|---|
| Package | `com.oplus.camera` |
| APK | `/product/app/OplusCamera/OplusCamera.apk` |
| Version | `7.006.191` / versionCode `60000` |
| SDK | minSdk 35, targetSdk 36 |
| ABI | arm64-v8a |
| Signing | APK v3; Oplus SHA-256 fingerprint recorded |
| Flags | `SYSTEM`, `HAS_CODE`, `LARGE_HEAP`, `PRODUCT` |
| Splits | `[base]` |
| APK SHA-256 | `d3b55fcee1f7bdbcbe997498a58ed14c789815b654058ce24c2240c7a08dcd36` |

The package is a privileged system app with `SYSTEM_CAMERA`,
`MANAGE_EXTERNAL_STORAGE`, `WRITE_MEDIA_STORAGE`, `WRITE_SECURE_SETTINGS`,
`CONTROL_KEYGUARD`, and many Oplus signature permissions. It is the stock
camera selected by `ro.oplus.system.camera.name` and Google Lens.

### Key components

| Action | Component |
|---|---|
| `android.media.action.IMAGE_CAPTURE` | `.component.CapturePhotoActivity` |
| `android.media.action.IMAGE_CAPTURE_SECURE` | `.Camera` |
| `android.media.action.STILL_IMAGE_CAMERA` | `.component.CameraImageActivity` |
| `android.media.action.STILL_IMAGE_CAMERA_SECURE` | `.Camera` |
| `oplus.media.action.STILL_IMAGE_CAMERA` | `.component.CameraOplusImageActivity` |
| `oplus.media.action.STILL_IMAGE_CAMERA_SECURE` | `.component.OplusCameraActivity` |
| `android.media.action.VIDEO_CAMERA` | `.component.VideoCameraActivity` |
| `android.media.action.VIDEO_CAPTURE` | `.component.VideoCameraActivity` |
| `com.oplus.action.VIDEO_CAMERA` | `.Camera` |
| `com.oplus.action.CAMERA` | `.Camera` |
| `android.intent.action.MAIN` | `.Camera` |
| `com.oplus.camera.action.IMPORT_PRESET` | `.Camera` with `camera:` scheme |
| `com.oplus.camera.action.REPLICA` | `.Camera` with `fuke:/replica_result` |
| `com.oplus.camera.action.SETTING_MENU` | `.setting.CameraSettingActivity` |
| `oplus.intent.action.APP_SETTINGS` | `.setting.CameraSettingActivity` |

Services include `ApsService`, `BlueToothScanService`, `MyTileService`,
`KeyMagicService`, `GalleryConnectionService` (AI master watermark), and
`RemoteService` (preview capture, protected). The only provider action is
`com.oplus.seedling.action.SEEDLING_CARD` via `FluidCardWidgetProvider`.

### High-resolution UI evidence

The stock APK resource strings include `camera_mode_high_definition_108mp`,
`1130485_High resolution`, `high_resolution_icons_44M/48M/50M/64M`,
`camera_high_resolution_zoom_not_support`, and
`camera_setting_high_resolution_new`. However, the device config at
`my_product/etc/camera/config/oplus_camera_config` sets
`com.oplus.high.picturesize=8192x6144` (50.3 MP),
`com.oplus.high.picturesize.yuv=1`,
`com.oplus.feature.high.pixel.support=1`, and
`com.oplus.feature.highpixel.merge.support=1`; it contains no 108 MP key and the
APK has no `high_resolution_icons_108M` resource. On this device, the stock
high-resolution UI is configured for 50 MP, not 108 MP. The `108M` string is
generic. 108 MP remains a vendor SR experiment, not a stock Oplus feature.

Runtime check (2026-12-03): launching
`android.media.action.STILL_IMAGE_CAMERA` with this package opens
`com.oplus.camera/.Camera` on camera 0 with a `1440x1080` YUV preview and
`4000x3000` JPEG still. This is the normal Photo-mode 12 MP path. The 50 MP path
is a separate **HI-RES** mode, reached by swiping the bottom mode bar left to
open the mode drawer. Selecting HI-RES shows a `50 MP` indicator and configures
camera 0 with a `1440x1080` preview plus an `8192x6144` JPEG BLOB output
(`ImageReader-8192x6144f21m32`); the BLOB stream was configured but had 0 frames
because no shutter was pressed. This is runtime proof of the stock 50 MP path.
`8192x6144` is not in the standard stream config, so the HAL accepted a
custom/unadvertised BLOB size; it still does not exercise 12000x9000. General/Photo/Formats settings still expose no
high-resolution switch; HI-RES is a mode, not a setting. Evidence:
`../../05_validation/results/hires/` and
`../../05_validation/results/baseline/ui_oplus_settings_*.xml`.

### Native exposure

- 38 arm64 native libraries, 47.7 MiB uncompressed.
- Uses `libcdsprpc.so`, `libOpenCL.so`, and Oplus SDK jars.
- Optional libraries: `com.oplus.camera.unit.sdk`,
  `com.oplus.camera.unit.sdk.adapter`, `androidx.camera.extensions.impl`,
  `org.apache.http.legacy`.
- The camera unit SDK is exposed through
  `/product/framework/com.oplus.camera.unit.sdk.jar` and is a public library.

## Engineer Camera

| Field | Value |
|---|---|
| Package | `com.oplus.engineercamera` |
| APK | `/system_ext/app/OplusCommercialEngineerCamera/OplusCommercialEngineerCamera.apk` |
| Version | `V4.0` / versionCode `40` |
| SDK | minSdk 33, targetSdk 36 |
| APK size | 34,125,737 bytes |
| APK SHA-256 | `a1d09b026bb06ba3d6eeacb61571b36be370c8056657240ed47e704c1e00d582` |

The package has no launcher icon. Its main screen starts with
`com.oplus.engineercamera.action.EngineerCameraMain` and exposes after-sale
test, state-verify, and other-information tabs. The "other" tab includes
`camera sensor config stream information`, per-camera sensor information, and
open-source licenses.

Runtime check (2026-12-03): the sensor stream information screen listed camera
IDs 0–8, including hidden 6/7/8, but reported only `1440x1080` for
`RawSizeSupported` and `JpegYuvSizeSupported` on every ID. The quick pass found
no 108 MP or full-size capture control. The package's
`com.oplus.engineercamera.action.Camera` activity did not come to the foreground
without extras. No engineer capture/calibration action was run.

Static check: `CameraAutoTest` parses a boolean intent extra `test_fullsize`.
When true, it calls `t0()`/`h0()` with the configured
`first.rear.fullsize` / `second.rear.fullsize` (8192x6144). Runtime check:
launching `...CameraAutoTest.REAR_CAMERA_PREVIEW --ez test_fullsize true`
opened camera 0 but still configured a `2400x1080` preview and `1440x1080` JPEG;
no 8192x6144 stream appeared. Logcat showed an
`IllegalArgumentException: Could not find tag for key
'com.oplus.is.sdk.camera.package'` during `createCaptureSession`, after which
the app continued with the smaller streams. No photo was captured.

Root cause found: the engineer UI reports `CameraType: 0` for every camera ID
0–8. `Camera2Characteristics` uses that vendor tag as its sparse-array key, so
all entries collapse onto key 0; `CameraAutoTest` compares the opened ID against
`Camera2Characteristics.a(0)` and never matches camera 0. The same screen shows
only `1440x1080` for every Raw/JPEG size list, so it is not a reliable size
inventory either. The engineer fullsize shortcut is therefore not usable on
this port; the extra is not sufficient by itself to exercise full-size capture.

## OnePlus Camera trampoline

`com.oneplus.camera` (`/system/app/OnePlusCameraTrampoline`, 12.7 KiB, v1.0,
platform-signed) is not a camera. Its only activity,
`com.oneplus.camera.CameraActivity`, handles `STILL_IMAGE_CAMERA` and
`STILL_IMAGE_CAMERA_SECURE`, forwards the action to `com.oplus.camera`, and
falls back to `com.android.camera` if that launch throws. It is `noHistory`,
`noDisplay`, and finishes immediately. It is one of three default
`STILL_IMAGE_CAMERA` handlers (with `com.oplus.camera/.component.CameraImageActivity`
and `com.android.camera/.AssistantCamera`); an unqualified start may show a
chooser. Use an explicit package for runtime tests.

## Gallery

| Field | Value |
|---|---|
| Package | `com.oneplus.gallery` |
| APK | `/product/priv-app/OppoGallery2/OppoGallery2.apk` |
| Version | `17.10.66` / versionCode `170100660` |
| SDK | minSdk 34, targetSdk 36 |
| ABI | arm64-v8a |
| Splits | `[base]` |

### Review contract

| Action | Resolution |
|---|---|
| `com.android.camera.action.REVIEW` | Two handlers: Google Photos `com.google.android.apps.photos/.pager.HostPhotoPagerActivity` and Gallery `com.oneplus.gallery/com.oppo.gallery3d.app.ViewGallery`; overall resolver chooses. |
| `com.oppo.gallery3d.action.review` | Unique/default: `com.oneplus.gallery/com.oppo.gallery3d.app.Gallery2`. |
| `oplus.gallery.action.review` | Unique/default: `com.oneplus.gallery/com.oppo.gallery3d.app.Gallery2`. |
| `android.media.action.REVIEW` | No handler found. |
| `android.intent.action.VIEW` with `content://...` | Resolver; explicit component needed for a deterministic Gallery launch. |

Runtime check (2026-12-03): `com.oppo.gallery3d.action.review` with
`content://media/external/images/media/6014` and `image/jpeg` launches
`com.oneplus.gallery/com.oppo.gallery3d.app.ViewGallery`, which displays the
photo. `com.android.camera.action.REVIEW` resolves to a chooser with Google
Photos and Gallery2, not directly to Gallery2. No secure/lockscreen gallery
review action was found in the captured package dump; secure review remains an
open runtime question.

## MIUI Camera on ColorOS

| Field | Value |
|---|---|
| Package | `com.android.camera` |
| Version | `6.1.000360.0` / versionCode `1502307088` (compat22) |
| APK | `/data/app/~~4XqodQEbDuh4SPIRFJGgpg==/com.android.camera-Cyta_d2BtGIUxhO7pWwHKw==/base.apk` |
| Size | 154 MB |
| SHA-256 | `eeb382658502cf62436b2b59ac1dfa64b7195037079ff9cbc0dd1e8a63e06ab0` |
| SDK | minSdk 29, targetSdk 34 |
| ABI | arm64-v8a |
| Flags | `HAS_CODE`, `ALLOW_CLEAR_USER_DATA`, `LARGE_HEAP` (data app, no `SYSTEM`) |
| Hidden API | `hiddenApiEnforcementPolicy=2`, `usesNonSdkApi=false` |
| Splits | `[base]`; qigsaw splits are not installed |
| Signatures | v3; `PackageSignatures{9deab8 version:3, signatures:[e3d1d1cc]}` |

Key actions: `android.media.action.IMAGE_CAPTURE` (`OneShotCamera`),
`IMAGE_CAPTURE_SECURE`, `STILL_IMAGE_CAMERA` (`AssistantCamera`),
`STILL_IMAGE_CAMERA_SECURE` (`Camera`/`AssistantCamera`), `VIDEO_CAMERA`
(`VideoCamera`), `VIDEO_CAPTURE` (`OneShotCamera`), `com.android.camera.action.IDPHOTO`,
and `hyperos.action.AIACTION_ACTIVITY`.

It requests `SYSTEM_CAMERA`, `WRITE_MEDIA_STORAGE`,
`MANAGE_EXTERNAL_STORAGE`, and Xiaomi/MediaTek signature permissions, but as a
data app it is **not granted** `SYSTEM_CAMERA`. Camera, media-read, and
microphone runtime permissions are granted.

Installed only base; the qigsaw manifest references 8 on-demand feature splits
(`mimojifu`, `mimojifu2`, `milive`, `panorama`, `ambilight`, `vlog2`, `clone`,
`movielens`), none installed.

Runtime check (2026-12-03): launching
`android.media.action.STILL_IMAGE_CAMERA` with this package opens
`com.android.camera/.Camera` on hidden camera 6. Active streams were
`1440x1080` preview, `3280x2464` BLOB, and `4000x3000` BLOB. The visible UI
showed Photo, Portrait, Video, Pro, and Documents modes; no 108 MP mode was
visible in the base install.

## Integration implications

1. New app can coexist with Oplus Camera. It should register the standard
   camera intents and let the user choose defaults; do not replace or disable
   `com.oplus.camera`.
2. Use `com.android.camera.action.REVIEW` with a content URI and `image/*` for
   the broad review path; if a deterministic Oplus Gallery launch is required,
   use `com.oppo.gallery3d.action.review` or `oplus.gallery.action.review` with
   `com.oneplus.gallery/com.oppo.gallery3d.app.Gallery2`.
3. Do not rely on `android.media.action.REVIEW`; it has no handler.
4. Secure/lockscreen review needs its own in-app screen or a verified vendor
   action; no public contract was found.
5. A normal app cannot use Oplus `SYSTEM_CAMERA`, `WRITE_MEDIA_STORAGE`, or
   signature permissions. Use MediaStore/scoped storage and public Camera2.
6. Oplus Camera is the only package with `SYSTEM_CAMERA` and the broad
   privileged camera permission set.
7. Oplus Camera and MIUI Camera both handle standard capture intents; if the
   new app registers them, Android may show a chooser unless the user sets a
   default.
8. MIUI Camera's engine/SR libs live only in the disabled KSU module; MIUI
   itself is a data app and lacks `SYSTEM_CAMERA`.

## Open validation

- Secure/lockscreen Gallery review action or intent extras.
- Whether `com.android.camera.action.REVIEW` needs a specific URI authority or
  `setPackage` for Oplus Gallery.
- Whether Oplus Camera can be invoked as an external capture activity with
  result URI and what extras it requires.
- Oplus Camera unit SDK public API surface.
- MIUI Camera engine binding and any 108 MP path on this ROM; startup and hidden
  camera 6 use are confirmed.
