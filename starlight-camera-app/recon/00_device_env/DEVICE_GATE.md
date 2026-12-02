# Device Gate — Runtime Baseline Captured

**Last capture:** 2026-12-03, serial `dd89fda1`, Android 17 / SDK 37,
arm64-v8a, KernelSU, SELinux Enforcing.

**Latest check:** the device is online. An apparent disconnect after launching
the stock camera was a stale adb server, not a USB drop: `lsusb` still showed
`18d1:4e11` with serial `dd89fda1`, and `adb kill-server; adb start-server`
restored the device. No reboot or phone-side change was needed.

## Status

Phases 0–4 raw evidence is complete:

- Device identity, display, GPU/GLES/Vulkan, codecs, root/SELinux/KSU.
- `dumpsys media.camera`, parser, `camera_profile.json`, HAL topology.
- Props, property lengths, `/vendor/etc/camera`, permissions, public libs,
  KSU modules.
- Oplus/MIUI package dumps, launch intents, Gallery contract.
- MIUI/Oplus asset extraction and manifests.

Phase 5 synthesis is written in `../RECON_REPORT.md` and the per-phase
`*_SUMMARY.md` files. Static analysis of the device-side Oplus camera config
(`../03_coloros_integration/OPLUS_CONFIG_HIGHLIGHTS.md`) shows the stock
high-resolution UI and the stock engineer camera are configured for 50 MP
(`8192x6144`), not 108 MP. Decompiled stock code selects that config value and
contains no 12000x9000 size constant.

Runtime baseline is captured under `../05_validation/results/`:

- Stock Oplus camera launches `com.oplus.camera/.Camera`, opens camera 0, and
  configures `1440x1080` YUV preview + `4000x3000` JPEG still in Photo mode.
  This is the normal 12 MP path. The mode drawer's HI-RES mode shows `50 MP` and
  configures `1440x1080` preview + an accepted `8192x6144` JPEG BLOB (no capture
  pressed). General, Photo, and Formats settings expose no high-resolution
  toggle; HI-RES is a mode.
- MIUI Camera launches `com.android.camera/.Camera` and opens hidden camera 6
  with `1440x1080` preview, `3280x2464` BLOB, and `4000x3000` BLOB streams.
  Hidden logical camera 6 is reachable by a data app.
- Explicit `com.oppo.gallery3d.action.review` opens Gallery2 `ViewGallery` and
  displays the image. `com.android.camera.action.REVIEW` resolves to a chooser
  (Google Photos + Gallery2), not directly to Gallery2.
- `com.oplus.engineercamera` `V4.0` is installed. Its main diagnostic UI lists
  camera IDs 0–8 but reports only `1440x1080` per ID; no 108 MP/full-size
  capture control was visible. Its `test_fullsize` preview extra also stayed at
  `2400x1080` preview + `1440x1080` JPEG, with a missing
  `com.oplus.is.sdk.camera.package` tag warning. The UI reports `CameraType: 0`
  for all IDs and `1440x1080` for all raw/JPEG lists, so its type map collapses
  and the fullsize branch never matches camera 0. No capture/calibration action
  was run.
- No secure/lockscreen review action is exposed.

Remaining work: vendor SR 12000x9000 probe and secure-review behavior. The
runtime checklist is in `../05_validation/VALIDATION_PLAN.md`.

## Required to continue

1. Keep the phone connected over USB.
2. Enable Developer options → USB debugging.
3. Accept the RSA authorization prompt on the phone.
4. Confirm:

```bash
adb devices -l
```

Expected state: the `dd89fda1` line ends with `device`, not `unauthorized` or
`offline`. If `lsusb` shows `18d1:4e11` with serial `dd89fda1` but adb is
empty, restart the host adb server before touching the phone.

## Validation order

1. Done: stable baseline with stock Oplus camera and `dumpsys media.camera`.
2. Done: MIUI camera observation; hidden camera 6 is reachable.
3. Done: explicit and broad Gallery review resolution; explicit review opens
   photo view.
4. Pending: Camera2 vendor-SR probe for 12000x9000 BLOB/YUV on camera 0/5/6/7.
   This requires explicit approval to build/install a probe APK.
5. Pending: determine whether the requester must be in
   `vendor.camera.aux.packagelist` or `persist.vendor.camera.privapp.list`.
6. Pending: secure/lockscreen review behavior.
7. Only then decide the 108 MP feature scope and app architecture.

## Constraints

- No reboots.
- No uninstall, rm, mv, remount, or protected-partition edits.
- Do not enable the disabled `miuicamera_leica_61` KSU module without explicit
  approval; its package-list properties exceed the 92-byte limit.
- Do not modify stock `com.oplus.camera`.
- No unbounded `logcat`; use `-d` or `-t`.
