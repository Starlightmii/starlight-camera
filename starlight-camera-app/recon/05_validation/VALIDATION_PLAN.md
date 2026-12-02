# Runtime Validation Plan

Status: baseline, 50 MP HI-RES, hidden-camera observation, explicit Gallery review,
and the 12000x9000 vendor SR probe are complete. Remaining: secure/lockscreen
review.
Do not start a probe unless `adb devices -l` shows `dd89fda1` as `device`.

If `lsusb` shows `18d1:4e11` serial `dd89fda1` but adb is empty, restart the
host server with `adb kill-server; adb start-server` before touching the phone.

## Evidence rules

- Read-only phone operations only; no reboot, uninstall, remount, or protected
  partition edits.
- Save each result under `05_validation/results/<test>/`.
- Always use bounded logs: `logcat -d -t 500`, never a live unbounded stream.
- Do not install a probe APK without explicit approval.

## Test A — stable baseline

1. Confirm device and camera service:

```bash
adb devices -l
adb shell dumpsys media.camera | head -40
adb shell pidof cameraserver
```

2. Save `getprop`, `dumpsys media.camera`, and the active camera session while
   the stock Oplus camera is open. This is a control, not a 108 MP test.

Pass: serial stays online, camera service responds, no reboot.

Result: passed. Stock Oplus camera opened camera 0 with `1440x1080` YUV preview
and `4000x3000` JPEG. Evidence: `results/baseline/`.

## Test A2 — stock 50 MP HI-RES

1. Open `com.oplus.camera`, swipe the bottom mode bar left to open the mode
   drawer, and tap **HI-RES**.
2. Dump UI and `dumpsys media.camera` without pressing the shutter.

Result: passed. UI shows `50 MP`; camera 0 configures `1440x1080` preview plus an
`8192x6144` JPEG BLOB (`ImageReader-8192x6144f21m32`). The BLOB stream had 0
frames because no capture was taken. Evidence: `results/hires/`.

## Test B — vendor SR 12000x9000

The stock Oplus HI-RES mode proves 8192x6144 (50 MP), but stock UI cannot
request 12000x9000. Use a minimal Camera2 probe only after approval.

Probe requirements:

- Enumerate `CameraCharacteristics` for camera 0, including
  `SCALER_STREAM_CONFIGURATION_MAP`, `android.jpeg.maxSize`, and all
  `xiaomi.scaler.*` / `org.codeaurora.qcamera3.quadra_cfa.*` vendor tags.
- Open camera 0 with a 1440x1080 private preview.
- Configure one 12000x9000 output, first `YUV_420_888`, then `JPEG`.
- Submit a single still capture and record the `CameraCaptureSession` result,
  buffer dimensions, row/pixel stride, and capture latency.
- On failure, record the exact exception/HAL error and retry with camera 5/6/7
  only if the first attempt is inconclusive.

Status: passed. The approved Camera2 probe opened camera 0, configured a session
with a 12000x9000 JPEG BLOB plus a 1440x1080 YUV preview, and delivered a real
JPEG frame at height 9000 (format 256). Evidence: `results/hires108-probe/`.

Engineer-app shortcut attempted: `CameraAutoTest.REAR_CAMERA_PREVIEW --ez
test_fullsize true` opened camera 0 but still used `2400x1080` preview +
`1440x1080` JPEG; no 8192x6144 stream. Logcat showed a missing
`com.oplus.is.sdk.camera.package` session tag. Root cause: engineer UI reports
`CameraType: 0` for every camera, collapsing its type map, so the fullsize branch
never matches camera 0. Evidence: `results/fullsize_preview/`.

Pass criteria:

- Session configures and returns a buffer at the requested size; or
- HAL explicitly rejects 12000x9000 with a reproducible error.

Any returned buffer smaller than 12000x9000 must be recorded as a capped or
downscaled path, not as 108 MP.

Result: passed. `StarlightProbe` reported `camera=0 size=12000x9000`, then
`onConfigured: session ready`, `setRepeatingRequest ok`, `capture submitted`,
and `jpeg h=9000 format=256 finish code=0`. Note: setting standard capture keys
on this stream (`CaptureRequest.JPEG_QUALITY`, `CONTROL_AF_MODE`) throws
`UnsupportedOperationException: Expected native type 1, but got 0`; a default
still-capture template still produced the full-height JPEG. This indicates the
HAL's vendor-SR stream has non-standard metadata handling for common keys rather
than a stream rejection. The 108 MP path is reachable via a plain Camera2 still
capture on camera 0.

## Test C — public 8 vs hidden 6

- Compare `getCameraIdList()` and `getPhysicalCameraIds()` for public 8.
- If a probe is approved, open public 8 and hidden 6 only if hidden IDs are
  discoverable; record whether hidden 6 is reachable through vendor discovery.
- Confirm public 8 is depth+wide (`[2,0]`), not UW+wide (`[4,0]`).

Result: partial. MIUI Camera opened hidden camera 6 with `1440x1080` preview,
`3280x2464` BLOB, and `4000x3000` BLOB streams, proving hidden 6 is reachable
by a data app. Public 8 was not opened. Evidence: `results/hidden6/`.

## Test D — Gallery review

- Resolve explicit review actions:

```bash
adb shell cmd package query-activities -a com.oppo.gallery3d.action.review
adb shell cmd package query-activities -a oplus.gallery.action.review
adb shell cmd package query-activities -a com.android.camera.action.REVIEW
```

- Use one existing image URI from MediaStore and launch the explicit Gallery2
  review action. Do not delete or edit the image.
- Record whether `com.android.camera.action.REVIEW` shows the resolver or goes
  directly to Gallery2.

Result: passed. Explicit `com.oppo.gallery3d.action.review` launched Gallery2
`ViewGallery` and displayed the photo. `com.android.camera.action.REVIEW`
resolved to a chooser with Google Photos and Gallery2. Evidence:
`results/gallery/`.

## Test E — secure/lockscreen review

- No public secure review action was found. Test only with a disposable image
  and a locked device if explicitly approved.
- If no contract appears, plan an in-app secure review surface instead of
  relying on Gallery.

Status: pending; no public secure action found.

## Stop conditions

- Device disappears, returns `unauthorized`, or USB flaps.
- Camera service crashes or the stock camera is left in a bad state.
- Any proposed step needs a protected-partition write, reboot, or uninstall.
