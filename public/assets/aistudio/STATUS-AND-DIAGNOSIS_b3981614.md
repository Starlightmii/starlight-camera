# Starlight Leica Camera 6.4 — Current Status, KSU Fix, and Feature-Loss Diagnosis

**Date:** 2026-12-04
**Device:** Redmi Note 10 Pro Max (`sweet` / `sweetin`), ColorOS 17 (Android 17 / SDK 37)
**APK:** Leica/MIUI Camera 6.4 (`com.android.camera`), versionName `6.4.000530.0`, versionCode `640005301`
**Module:** `starlight_leica64_coloros17` — `v6.4-starlight-r7` / `versionCode 64007`
**APK SHA-256:** `3deb036bcb66f6f73c6aed606883655f2bd58f53a3592d8d2be5274d970f89e7`
**APK signer:** `CN=Starlight, OU=Leica64`, cert SHA-256 `1dcbb9d6ae9deb824e840c1d6a3599454066557de5fdedaa5f9f45b6e15bb8d1`
**Test device:** serial `dd89fda1` (SukiSU + SUSFS; end users may run plain KernelSU)

---

## 1. Goal

Port the HyperOS/Leica 6.4 camera to ColorOS 17 `sweetin` as a **standard KernelSU module** that:

- installs and launches with **plain KernelSU (KSU Manager)** — no mountify, no metamodule dependency;
- keeps the stock Oplus camera (`com.oplus.camera`) untouched;
- opens the camera, previews, and gives the full MIUI/Leica mode list and lens/sensor switch;
- is later also packaged as a **recovery-flashable module** for users who do not use KSU or whose SUSFS setup hides KSU mounts.

The current r7 APK is functionally alive and previews, but the app is only showing its **fallback mode list** and **no aux/lens switch**. This document records the mount fix and the exact evidence for the feature loss so the next APK can be fixed in Google AI Studio.

---

## 2. What is fixed and verified

- **VerifyError fixed by AI Studio r7:** the old AI Studio classes4 dex had `u8/c.smali` wrapped in try/catch and failed ART verification (`Verifier rejected class u8.c ... register v1 has type Conflict`). In r7 `u8/c` moved to `classes11.dex` and is byte-identical to stock (0 try blocks). Camera no longer dies with VerifyError.
- **Module installs and mounts:** APK is at `/system/priv-app/MiuiCamera/MiuiCamera.apk`, package resolves, `versionCode=640005301`, `versionName=6.4.000530.0`.
- **Permissions:** `SYSTEM_CAMERA`, `CAMERA`, `RECORD_AUDIO`, location, media, notifications are all granted. The feature loss is **not** a permission problem.
- **Camera launches and previews:** `am start` reaches `com.android.camera/.Camera`; `pidof com.android.camera` is alive; `Camera2Module.startPreview` and `MCAM_CRE_PreviewRenderEngine` run. The black viewfinder in `screencap` is only because the camera preview is on a hardware overlay plane, not because the camera is broken.
- **Stock Oplus camera untouched.**

---

## 3. Native KSU module fix (no mountify)

### 3.1 What broke

After installing r7 through the test device's SukiSU setup, the camera crashed at launch with:

```text
java.lang.NullPointerException: Attempt to invoke virtual method
'java.lang.String[] android.content.res.Resources.getStringArray(int)' on a null object reference
  at android.os.GraphicsEnvironment.queryAngleChoice(GraphicsEnvironment.java:483)
  at android.os.GraphicsEnvironment.setupAngle(GraphicsEnvironment.java:700)
  at android.os.GraphicsEnvironment.setup(GraphicsEnvironment.java:152)
  at android.app.ActivityThread.setupGraphicsSupport(ActivityThread.java:8745)
```

The real cause was underneath:

```text
W/ziparchive: Unable to open '/system/priv-app/MiuiCamera/MiuiCamera.apk': No such file or directory
E/ResourcesManager: Failed to open APK '/system/priv-app/MiuiCamera/MiuiCamera.apk': I/O error
```

The APK was mounted by **mountify** (a SukiSU metamodule) *after* zygote had already created app mount namespaces, and/or SUSFS was hiding the mount from non-su app processes. App processes therefore saw ENOENT, `ResourcesManager` returned null, and `GraphicsEnvironment` NPE'd. The shell could see the APK; camera/GMS processes could not.

This is **not acceptable for the target users**, who only have KSU Manager (and later recovery). The module must not depend on mountify.

### 3.2 What was changed

1. **Added a raw-KSU self-mount fallback to `post-fs-data.sh`.** It runs before zygote, so every app process inherits the overlay. It is skipped automatically when plain KSU's built-in mount already exposes the files.
2. **Disabled mountify and removed the SukiSU metamodule selection on the test device** (`/data/adb/metamodule` symlink moved aside). On this SukiSU build there is no native fallback mount when a metamodule is selected, so this proved the module can only rely on its own post-fs-data mount here.
3. **SUSFS was still hiding the mount from new app processes** on the test device (`ksud susfs hide-sus-mnts-for-non-su-procs`). SUSFS tags mounts at creation; toggling the runtime flag off does not untag the existing mount. After disabling the flag and re-creating the overlay mount, app processes could open the APK and the camera launched.
4. **Verified:** package scanned, camera process alive, preview started, no resource NPE.

### 3.3 The exact self-mount block (include in the next module)

`post-fs-data.sh` now contains, after the 3-strike guard:

```sh
# Raw-KernelSU fallback: mount the module overlays before zygote starts so
# every app process inherits them. On plain KernelSU the built-in mount has
# already made these paths visible, so the checks below simply skip.
# This keeps the camera module independent of mountify/metamodules.
LOG=/data/local/tmp/starlight_leica_pfd.log
echo "pfd start (count=$COUNT)" >> "$LOG" 2>/dev/null

if [ -d "$MODDIR/system/priv-app" ] && [ ! -f /system/priv-app/MiuiCamera/MiuiCamera.apk ]; then
    mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/priv-app:/system/priv-app" /system/priv-app >> "$LOG" 2>&1
    echo "priv-app mount rc=$?" >> "$LOG" 2>/dev/null
fi
if [ -f "$MODDIR/system/etc/permissions/privapp-permissions-com.android.camera.xml" ] && [ ! -f /system/etc/permissions/privapp-permissions-com.android.camera.xml ]; then
    mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/etc/permissions:/system/etc/permissions" /system/etc/permissions >> "$LOG" 2>&1
    echo "etc/permissions mount rc=$?" >> "$LOG" 2>/dev/null
fi
if [ -f "$MODDIR/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml" ] && [ ! -f /system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml ]; then
    mount -t overlay overlay -o ro,seclabel,noatime,lowerdir="$MODDIR/system/etc/sysconfig:/system/etc/sysconfig" /system/etc/sysconfig >> "$LOG" 2>&1
    echo "etc/sysconfig mount rc=$?" >> "$LOG" 2>/dev/null
fi
echo "pfd end" >> "$LOG" 2>/dev/null
```

The module still uses `/system/priv-app/MiuiCamera/MiuiCamera.apk` and the two XMLs:

- `system/etc/permissions/privapp-permissions-com.android.camera.xml`
- `system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml`

### 3.4 Behavior per user setup (important)

| User setup | What happens |
|---|---|
| Plain KernelSU | KSU built-in mount creates the path before zygote; self-mount checks see the APK/XMLs and skip. Camera works. |
| SukiSU + metamodule (mountify) | Do not use mountify for this module. With mountify selected, SukiSU mounts late/hidden; the module's post-fs-data mount is the reliable path, but mountify may still re-mount/hide. Disable or remove the metamodule. |
| SukiSU + SUSFS with "hide mounts for non-su processes" | This is the current test device. SUSFS hides module mounts from app processes. Options: turn the hide off (weakens integrity hiding), or use the recovery/system-flash module, where the APK is part of the real system image and is not a hidden mount. |
| Recovery-flash users | Planned next: write APK + XMLs into `/system/priv-app` (or `/product/priv-app`) with correct owner/mode/context. No mount dependency at all. |

**Test-device state right now:** mountify disabled, `/data/adb/metamodule` moved to `/data/adb/metamodule.mountify.bak`, SUSFS mount-hiding toggled off at runtime, overlay remounted after boot. A cold reboot will likely re-enable SUSFS hiding at boot and break the camera again until the hide is persistently off or the recovery module is used. This is a test-device workaround, not the final user path.

---

## 4. Current camera issues (what is missing and why)

### 4.1 Symptoms

- Camera opens; preview works (screenshot black is overlay-plane capture).
- Mode bar shows only the base set: **Pro, Video, Photo, Portrait, Time-lapse** (possibly scrollable but no additional modes are registered).
- No aux/lens switch (no 0.6×/2×/tele-style switch; only the front/back flip icon and a 1× zoom label).
- Many MIUI modes/features absent: Night, 50MP/High-Res, Short Video, Vlog, Panorama, Document, Slow Motion, Movie, Clone, Dual Video, Long Exposure, Super Moon, AI Beauty, Live Shot, Object Tracking, SAT fast zoom, Smart FOV, MIVI video features.
- No LEICA finishing pipeline (Q51/LeicaDaylight/`leica-color-v3.rgb`) — known 6.4 limitation, to be grafted from 6.8 later. This is separate from the missing MIUI modes.

### 4.2 Evidence from logcat (r7, camera PID 25072)

**Primary feature gate — MIUI feature loader is not ready:**

```text
W MCAM_FeatureLoader: Build In Entries is NOT ready.
```

**MIUI framework classes missing (feature gating falls back):**

```text
E DeviceUtils: static init(): Load Class Exception:
  java.lang.ClassNotFoundException: Didn't find class "com.miui.performance.DeviceLevelUtils"
E DeviceUtils: static init: ComputilityLevel Load Class Exception:
  java.lang.ClassNotFoundException: "com.miui.performance.ComputilityLevelUtils"
W MCAM_CameraOptManager: ClassNotFoundException: com.miui.cameraopt.CameraOptManager
W HapticCompat: ClassNotFoundException: miui.util.HapticFeedbackUtil
```

**Xiaomi vendor metadata tags are absent** — the app logs `VTNF` ("vendor tag not found") for every one of these; the corresponding features are disabled:

```text
W MCAM_VendorTagHelper: VTNF: com.xiaomi.lens.info.availableApertures
W MCAM_VendorTagHelper: VTNF: com.xiaomi.lens.info.availableApertureModes
W MCAM_VendorTagHelper: VTNF: com.xiaomi.customquality.enable
W MCAM_VendorTagHelper: VTNF: com.xiaomi.streetshoot.enabled
W MCAM_VendorTagHelper: VTNF: com.xiaomi.ext.control.liteGallery.status
W MCAM_VendorTagHelper: VTNF: com.xiaomi.objectTrackingConfig.zoom
W MCAM_VendorTagHelper: VTNF: com.xiaomi.liveshot.enabled
W MCAM_VendorTagHelper: VTNF: com.xiaomi.satFastzoom.isZoomSpeedUp
E MCAM_CameraCapabilities: ai beauty mode tag not defined!
```

**Smart FOV / zoom switch data missing:**

```text
W MCAM_CameraCapabilities: getOptimizedZoomRatioParamsForSmartFOV: tag is null or length < 7
```

**MIVI (Xiaomi multi-frame/video) is not implemented:**

```text
W MCAM_MIVICaptureManager: initImpl, IMPL: null, isSupportMIVI2: false,
  isSupportMIVI3OutputJpeg: false, isSupportMIVI2InMTK: false
E MCAM_LocalMivi4InfoDataSource: local config file is not exists!!!
```

**MIUI integrations missing (some gate UI/features):**

```text
W MCAM_GalleryUtil: NameNotFoundException: com.miui.gallery
W MCAM_SecurityCenterProviderStore: Not found content://com.miui.securitycenter.remoteprovider
W MCAM_PackageExt: isPackageAvailable: package not exist - com.xiaomi.scanner
```

**Camera count / aux detection:**

```text
W libc: Access denied finding property "persist.vendor.cameraid.totalnum"
```

On the device the property is **not set** (empty value); `getprop -Z` shows `u:object_r:vendor_default_prop:s0`. The app cannot read it and gets no camera count. The camera app only opened **device 0 (wide) and device 1 (front)** in the captured session; no aux ID was opened.

**HAL / camera-ID mapping:**

```text
E Camera3-Device: configureStreamsLocked: Unknown tag com.oplus.packageName, ignoring
E CHIUSECASE: [ERROR] chxextensionmodule.cpp:4583 MapCameraId() CameraId Map is Not supportedi!
E CamX: [ERROR][Assert] camxnode.cpp:7179 UpdateDeviceIndices(): 0 != deviceCount
```

The vendor camera HAL **is Xiaomi CHI** (the logs show `CHIUSECASE`, `MiSegment`, `MiBokeh`, `CHIWATERMARK`, and the vendor props `persist.vendor.camera.mi.module.info=WIDE=...;FRONT=...;ULTRA=...`). The problem is not a completely foreign HAL; it is the **version/ID mapping** between the 6.4 app and the older MIUI V14 vendor HAL on this port.

**Device truth on this ROM:**

- `ro.product.device=OP595DL1`, `ro.build.product=CPH2573`, `ro.product.name=CPH2573IN`, `ro.product.system.device=ossi`
- `ro.product.vendor.device=sweet`, `ro.product.odm.device=sweetin`
- **No `device_features` directory exists** under `/system/etc`, `/product/etc`, `/vendor/etc`, or `/odm/etc`.
- Vendor fingerprint is MIUI `V14.0.9.0.TKFMIXM` (sweet, Android 13), while the app is HyperOS 6.4 (targetSdk 36). This is a **newer app on an older vendor**.

### 4.3 Root causes, ranked

1. **MIUI feature framework/data is missing.**
   The app's `FeatureLoader` ("Build In Entries") never becomes ready, and `device_features` is absent for every candidate device name (`OP595DL1`, `ossi`, `sweetin`, `sweet`). `DeviceLevelUtils`/`ComputilityLevelUtils` are also missing. Result: the app keeps only the unconditional base modes and drops optional modes, beauty, and feature-dependent UI. **This is the primary reason for the short mode list.**

2. **The 6.4 app expects Xiaomi vendor metadata tags that the older MIUI V14 vendor HAL does not publish.**
   The `VTNF` list above disables lens/aperture info, AI beauty, Live Shot, Street Shoot, object tracking, SAT fast zoom, Smart FOV, and custom quality. The app's lens/aperture/zoom logic cannot run, so the lens/sensor switch never appears.

3. **Camera-ID / lens-role mapping is incomplete.**
   `persist.vendor.cameraid.totalnum` is empty and read-denied; the app only opened IDs 0/1; `CHIUSECASE MapCameraId()` reports the ID map is not supported. MIUI's `sweetin` role table expects physical roles (WIDE/FRONT/ULTRA/MACRO/DEPTH) exposed in MIUI's ID order, while the ColorOS port exposes a different public mapping (0 wide, 1 front, 2 depth, 3 macro, 4/5 logical UW+wide). Result: no 0.6×/UW sensor switch and no aux-camera use.

4. **MIVI is unimplemented.**
   `MIVICaptureManager IMPL=null` and the local MIVI config file is missing. Movie/video AI modes that depend on MIVI2/MIVI3 are disabled. The 7 MIUI vendor libs from the old `miuicamera_leica_61` module are **not present** in the r7 module (`libmialgoengine.so`, `libsdk_sr.so`, `lib_sr_models.so`, `libbeauty_face_interface.so`, `libmiai_portraitsupernight.so`, `libmialgo_ie_capture.so`, `librelight_only.so`).

5. **MIUI apps/providers are missing.**
   `com.miui.gallery`, `com.miui.securitycenter.remoteprovider`, `com.xiaomi.scanner`, `CameraOptManager`, MIUI haptics. Mostly integration/UX (gallery, scan, privacy provider), but some are used during feature gating. They should be made optional in code, not cause silent feature loss.

6. **HAL port/debug issues.**
   `Unknown tag com.oplus.packageName`, CamX `UpdateDeviceIndices` asserts, and the CHI `MapCameraId` error show the Oplus/Xiaomi hybrid HAL is being driven with an ID/session map it does not fully support. The core stream works (preview), but advanced sessions/modes need matching IDs and operation modes. Do **not** enable SAT `0x9002` on sweetin; the 6.8 build crashes there. Normal op-mode `0x9005` is the safe path.

7. **Not the cause:** permissions (all granted), APK signature, resources, dex verification, or the mount (fixed).

---

## 5. What Google AI Studio should change (action list)

### A. Make the feature loader work (highest priority — restores the mode list)

- Implement/replace `FeatureParser`/`FeatureLoader` so "Build In Entries" loads. Bundle a **sweet/sweetin feature config** (the HyperOS `device_features/sweet.xml` equivalent) inside the APK or read an overlay file.
- If the real MIUI `FeatureParser` is used, add `device_features` files for the real device names via the module: `/system/etc/device_features/OP595DL1.xml`, `ossi.xml`, `sweetin.xml`, `sweet.xml` (same sweet feature set). The parser must resolve at least one of them.
- Shim `com.miui.performance.DeviceLevelUtils` and `ComputilityLevelUtils` to a high device tier so performance-gated modes are not disabled.
- Make `CameraOptManager`, MIUI haptics, gallery, scanner, and security-center lookups fully optional (catch and continue) so they never gate camera features.

### B. Stop disabling features on missing Xiaomi vendor tags

Patch `MCAM_VendorTagHelper`/`MCAM_CameraCapabilities` to provide fallbacks instead of dropping features:

| Missing tag | Safe fallback |
|---|---|
| `com.xiaomi.lens.info.availableApertures` | derive from `LENS_INFO_AVAILABLE_APERTURES` |
| `com.xiaomi.lens.info.availableApertureModes` | static/default list |
| `com.xiaomi.customquality.enable` | true only if the stream/mode supports it, else skip |
| `com.xiaomi.streetshoot.enabled` | false/omit (feature not on this HAL) |
| `com.xiaomi.ext.control.liteGallery.status` | false |
| `com.xiaomi.objectTrackingConfig.zoom` | derive from zoom ratio range |
| `com.xiaomi.liveshot.enabled` | false/omit |
| `com.xiaomi.satFastzoom.isZoomSpeedUp` | false; use standard zoom |
| AI beauty mode tag | disable beauty gracefully, do not hide all modes |
| `getOptimizedZoomRatioParamsForSmartFOV` | derive from `CONTROL_ZOOM_RATIO_RANGE` / focal lengths |

The rule: **a missing optional vendor tag must not remove the base mode.** Only the dependent sub-feature should be unavailable.

### C. Fix sensor/lens switch

- Set `persist.vendor.cameraid.totalnum` (e.g. `5`) in `system.prop` and add a KSU sepolicy rule if the app's domain is denied read on `vendor_default_prop`; or patch the app to use `CameraManager.getCameraIdList()` instead of the MIUI prop.
- Patch the MIUI camera-ID/lens-role mapping to the actual ColorOS IDs:
  - 0 = wide (Samsung s5khm2)
  - 1 = front (Sony imx471)
  - 2 = depth (GC gc02m1)
  - 3 = macro (OV ov5675)
  - 4/5 = logical UW+wide / depth+wide (Sony imx355 UW)
- Expose and use aux cameras (`persist.vendor.camera.expose.aux=1` is already set; `vendor.camera.aux.packagelist` and `persist.vendor.camera.privapp.list` already include `com.android.camera`).
- Patch the lens-switch code to accept the ColorOS mapping instead of only MIUI's role table (`sweetin` table in classes5 `Lc/c`).
- Avoid the CHI `MapCameraId` unsupported path: keep normal operation mode `0x9005`, do not force SAT `0x9002`, and make the app's logical/physical ID map match the HAL's supported map.

### D. Modes that need more than patching

- **MIVI/video AI modes:** bundle the 7 MIUI libs from the old 6.1 module or disable MIVI-dependent modes cleanly. Provide the local MIVI config or stop checking it as a hard gate.
- **Night/50MP/SR/beauty:** may need the MIUI image-processing libs and HAL tags. If the libs/tags are unavailable, hide the mode instead of showing a broken one.
- **Panorama/Document/Slow Motion/Time-lapse:** usually standard Camera2 and can be enabled by feature-loader patch; test each.
- **Leica finishing (Q51/LeicaDaylight/`leica-color-v3.rgb`):** later graft from the 6.8 build; not the cause of the current missing-mode list.

### E. Packaging rules (do not regress)

- Keep the **standard KSU module layout**: `module.prop` at zip root, `customize.sh`, KSU stub `update-binary` (`#!/sbin/sh` + `exit 0`), `updater-script` (`#MAGISK`), `system/priv-app/MiuiCamera/MiuiCamera.apk`, the two XMLs, `post-fs-data.sh`, `service.sh`, `system.prop`.
- Keep the **self-mount fallback** in `post-fs-data.sh` (section 3.3). It is harmless on plain KSU and makes the module work without mountify.
- Do **not** require mountify, a metamodule, Magisk-only binaries, or a `/data/app` shadow install.
- Keep the 3-strike anti-bootloop guard and the stock-Oplus-camera warning.
- No `pm uninstall` of the system package is needed; only remove an old `/data/app` update if present.

### F. Verification checklist for AI Studio

1. Plain KSU (no mountify): install module, reboot; camera opens, no `ResourcesManager` ENOENT.
2. Logcat must **not** contain `MCAM_FeatureLoader: Build In Entries is NOT ready.`
3. Mode bar shows more than Pro/Video/Photo/Portrait/Time-lapse; logcat shows the modes' preference consumers.
4. Lens/sensor switch appears; opening aux IDs succeeds; no `MapCameraId ... Not supported` for normal preview.
5. Critical `VTNF` keys no longer disable whole modes; only dependent sub-features degrade.
6. No `SYSTEM_CAMERA`/privapp permission denials.
7. Reboot twice; self-mount still works; 3-strike counter clears on successful boot.

---

## 6. Current APK/module facts for reference

| Item | Value |
|---|---|
| Module zip | `Starlight-LeicaCamera-6.4-ColorOS17-KSU.zip` |
| Module zip SHA-256 | `bccc09e0914949a9456d7c6c20cef2c4013fb8d5e892e3b945f173eaa75e587c` |
| APK SHA-256 | `3deb036bcb66f6f73c6aed606883655f2bd58f53a3592d8d2be5274d970f89e7` |
| APK size | 206,042,321 B |
| DEX count | 12 (`classes.dex` … `classes12.dex`); `u8/c` in `classes11.dex` is stock-identical |
| Signer | `CN=Starlight, OU=Leica64`; cert SHA-256 `1dcbb9d6ae9deb824e840c1d6a3599454066557de5fdedaa5f9f45b6e15bb8d1` |
| Camera HAL | Xiaomi CHI/CamX on MIUI V14 vendor (sweet), public IDs 0–5; vendor props `persist.vendor.camera.mi.module.info=WIDE=Samsung_s5khm2_I;FRONT=Sony_imx471_I;ULTRA=Sony_imx355_I;` and `...module.infoext=DEPTH=GC_gc02m1_I;MACRO=OV_ov5675_I;` |
| Old 6.1 module libs (not in r7) | `libmialgoengine.so`, `libsdk_sr.so`, `lib_sr_models.so`, `libbeauty_face_interface.so`, `libmiai_portraitsupernight.so`, `libmialgo_ie_capture.so`, `librelight_only.so` |

---

## 7. Useful commands used during the fix

```sh
# Module state
adb shell 'su -c "cat /data/adb/modules/starlight_leica64_coloros17/.boot_strikes; \
  cat /data/adb/modules/starlight_leica64_coloros17/disable 2>/dev/null"'

# Check overlay/namespace visibility
adb shell 'su -c "mount | grep \"/system/priv-app\"; \
  pid=$(pidof com.android.launcher); \
  grep -E \"MiuiCamera|system/priv-app\" /proc/$pid/mountinfo"'

# Camera launch + logs
adb logcat -c
adb shell 'am start -W -n com.android.camera/com.android.camera.Camera'
adb logcat -d -v threadtime | grep -iE \
  "MCAM_(FeatureLoader|CameraCapabilities|VendorTagHelper|MIVICaptureManager)|MapCameraId|ResourcesManager"

# SUSFS test-device workaround (not for plain KSU)
adb shell 'su -c "/data/adb/ksud susfs hide-sus-mnts-for-non-su-procs 0"'
```

---

## 8. Summary

- **Mount side is solved** for raw KSU: self-mount overlay in `post-fs-data.sh`, no mountify dependency. On plain KSU the built-in mount already does the job; on SukiSU/SUSFS the mount must not be hidden (or a recovery/system module is needed).
- **Camera runs** but its **MIUI feature layer is starved**:
  - `FeatureLoader` not ready + no `device_features` → base-only mode list;
  - missing MIUI performance/feature classes → gated features off;
  - missing Xiaomi vendor tags → no lens/aperture/SmartFOV/AI beauty/live/SAT features;
  - empty/denied `persist.vendor.cameraid.totalnum` and unsupported `MapCameraId` → no aux/sensor switch;
  - MIVI config/impl and MIUI services absent → video AI/gallery/scan integrations off.
- The fix belongs in the **next AI Studio APK**: make the feature loader/device_features work, add safe vendor-tag fallbacks, remap camera IDs/lens roles, make missing MIUI services non-fatal, and (optionally) bundle the 7 MIUI libs for MIVI modes. Keep the raw-KSU self-mount in the module and do not reintroduce mountify.
