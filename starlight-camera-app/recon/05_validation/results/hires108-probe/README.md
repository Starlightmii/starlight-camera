# Runtime validation — vendor SR 12000x9000 probe (108 MP)

Date: 2026-12-03. Device: `OP595DL1`/`CPH2573` (sweet/sweetin), ColorOS 17.

## Result: PASS

An ordinary signed Camera2 app (`com.starlight.camera.probe`) can:
1. open camera 0 (`sweet_s5khm2`, public wide),
2. configure a capture session with a **12000x9000 JPEG BLOB** plus a
   1440x1080 YUV preview,
3. submit a default still-capture request, and
4. receive a **real JPEG frame at height 9000, format 256** (JPEG).

No vendor session parameter, privileged/privapp package, or vendor tag was
required. This is the first proof that the 108 MP (12000x9000) super-resolution
path is reachable from a normal app on this device.

## Evidence

- `probe_logcat_12000x9000.txt` — full probe log for one run:
  - `camera=0 size=12000x9000`
  - `onConfigured: session ready`
  - `setRepeatingRequest ok`, `capture submitted`
  - `jpeg h=9000 format=256 finish code=0`
- `StarlightProbe.apk` — signed probe APK (v3, CN=StarlightProbe).
- `ProbeActivity.smali`, `ProbeDeviceCallback.smali`, `ProbeSessionCallback.smali`
  — smali sources (reproducible build).
- `Pix array 4000x3000` reported by `SENSOR_INFO_PIXEL_ARRAY_SIZE` (the QCFA
  sensor reports binned 4000x3000; the 12000x9000 SR stream is separate).

## Quirks

- **Setting standard capture keys on the 12000x9000 stream throws**
  `UnsupportedOperationException: Expected native type 1, but got 0` for
  `CaptureRequest.JPEG_QUALITY` and `CONTROL_AF_MODE`. A default
  `TEMPLATE_STILL_CAPTURE` request (no `set()` calls) produces the full-height
  JPEG. The HAL's vendor-SR stream therefore has non-standard metadata handling
  for common keys, but the stream itself is fully usable.
- Verified settings (tests) still to run: public camera 8 behavior, and 108 MP
  decode/tiling timing on the 432 MB RGBA path.

## References

- Parent plan: `../../VALIDATION_PLAN.md` Test B.
- HAL/stream notes: `../01_camera_hal/CAMERA_HAL_SUMMARY.md`.
- Stock 50 MP (8192x6144) evidence: `../hires/`.
