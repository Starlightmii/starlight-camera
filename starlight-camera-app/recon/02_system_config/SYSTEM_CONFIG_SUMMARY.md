# System Config Summary

Sources: `all_props.txt`, `camera_props.txt`, `vendor_etc_camera/`,
`permissions/`, `public.libraries*.txt`, and the KSU module inventory.
Captured from ColorOS 17 `CPH2573` on 2026-12-02.

## Build and device identity

- Device: `OP595DL1`, model `CPH2573`, OnePlus brand; serial `dd89fda1`.
- Android 17 / SDK 37; security patch `2026-11-01`.
- `arm64-v8a`; `sm6150`/SM7150 SoC; vendor fingerprint from sweet MIUI 14
  (`Redmi/sweet_global/sweet:13/.../V14.0.9.0.TKFMIXM`).
- ColorOS: `ro.build.version.oplusrom=V17.0.0`,
  `ro.oplus.image.my_manifest.version=CPH2573_11.H.11_3110_202610302140.1B.e7ac5ce2`,
  OTA display `CPH2573_17.0.0.198(EX01)`.
- Root: adb shell `uid=0 context=u:r.ksu:s0`; SELinux `Enforcing`;
  KernelSU `ksud 3.0.0 (uapi: 6)`.

## Camera-related properties

- `ro.oplus.system.camera.name=com.oplus.camera`
- `ro.oplus.system.gallery.name=com.oneplus.gallery`
- `ro.com.google.lens.oem_camera_package=com.oplus.camera`
- `ro.com.google.lens.oem_image_package=com.oneplus.gallery,com.oplus.screenshot`
- `ro.camera.default_app_social_media_parity_enabled=true`
- `ro.camera.privileged.3rdpartyApp=com.mediatek.expert.mtkcamhelper;com.aiunit.aon;`
- `camera.disable_zsl_mode=1`
- `ro.camera.aux.packagelist` is not the active property; the active one is
  `vendor.camera.aux.packagelist`.
- `vendor.camera.aux.packagelist` = `org.codeaurora.snapcam,com.android.camera,com.oplus.camera`
  (58 chars).
- `persist.vendor.camera.privapp.list` = `com.android.camera,com.oplus.camera`
  (35 chars).
- `persist.vendor.camera.mi.module.info` =
  `WIDE=Samsung_s5khm2_I;FRONT=Sony_imx471_I;ULTRA=Sony_imx355_I;`
- `persist.vendor.camera.mi.module.infoext` =
  `DEPTH=GC_gc02m1_I;MACRO=OV_ov5675_I;`
- `vendor.media.vpp.sr.internal.enable=1`
- `vendor.media.vpp.osie.internal.enable=1`
- `vendor.media.vpp.osie.internal.version=osie2.0`
- `persist.sys.oplus.jpeg.decoder.sailfish=2`
- `persist.sys.oplus.picture.sailfish.feature=1`
- `persist.sys.oplus.pngpicture.sailfish.feature=1`
- `ro.oplus.ui.hdr=false`
- `ro.hwui.use_vulkan=true`
- `ro.hardware.egl=adreno`, `ro.hardware.vulkan=adreno`

The Sailfish properties indicate an Oplus image encode/decode enhancement path,
but its app-visible API and behavior are unverified. The VPP SR/OSIE flags are
vendor media-pipeline features, not camera HAL features.

## Property length problem

The device-side KSU module `miuicamera_leica_61` would set:

```
vendor.camera.aux.packagelist = android,com.android.camera,com.oneplus.camera,com.oppo.camera,com.oplus.engineercamera,com.oplus.camera
persist.vendor.camera.privapp.list = com.android.camera,com.oneplus.camera,com.oppo.camera,com.oplus.engineercamera,com.oplus.camera
```

Lengths: 103 and 95 bytes. Android property values are limited to 92 bytes, so
both values are invalid/truncated. The module cannot be enabled as-is. A shorter
package set must be chosen, e.g. adding only the app package to the current
58/35-char lists.

Measured live (2026-12-03, see `prop_lengths_aux_privapp.txt`): current
`vendor.camera.aux.packagelist` = 58 chars, `persist.vendor.camera.privapp.list`
= 35 chars — both OK (<92). The split variants (`.1`/`.2`) are empty. Adding
one package keeps each well under 92.

Current values already expose `com.android.camera` to aux cameras, which is why
the MIUI app can be in the list without the module.

## Permissions and native exposure

- `oplus_camera_default_grant_permissions_list.xml` grants CAMERA, RECORD_AUDIO,
  storage/media read, location, phone state, and notifications only to
  `com.oplus.camera`.
- `com.oplus.camera.unit.sdk_product.xml` exposes
  `/product/framework/com.oplus.camera.unit.sdk.jar`,
  `/product/framework/com.oplus.camera.unit.sdk.adapter.jar`, and
  `androidx.camera.extensions.impl`.
- `com.android.camera` is a data app, not a privapp. It requests
  `android.permission.SYSTEM_CAMERA` but is not granted it.
- Oplus camera is a system app and is granted `SYSTEM_CAMERA`,
  `MANAGE_EXTERNAL_STORAGE`, `WRITE_MEDIA_STORAGE`, and many Oplus signature
  permissions. A normal third-party app cannot match this privilege set.
- Public native libraries include ArcSoft nodes (`libarcsoft_beautyshot`,
  `libarcsoft_dualcam_refocus*`, `libarcsoft_portrait_lighting*`,
  `libarcsoft_distortion_correction`), `libmialgo_utils`,
  `libmibokeh_712`, `libmpbase`, `libxmi_hdr_checker`,
  `libxmi_high_dynamic_range`, and `libxml2_vendor`.
- `libmialgoengine.so`, `libsdk_sr.so`, and `lib_sr_models.so` are not in
  `public.libraries.txt`; do not assume an ordinary app can `dlopen` them.
- Camera HAL libs are not public app libraries.

## `/vendor/etc/camera`

`/vendor/etc/camera` was pulled wholesale (about 14 MiB). Key files:

- `camxoverridesettings.txt` — `multiCameraEnable=TRUE`,
  `exposeFullSizeForQCFA=FALSE`, `useFeatureForQCFA=1`,
  `enableInternalHALPixelStreamConfig=TRUE`, `enableOfflineNoiseReprocess=1`,
  `isVideoBeautifierSupported=TRUE`, `isVideoFilterSupported=TRUE`,
  `isVideoLogformatSupported=TRUE`, `isDualVideoSupported=TRUE`,
  `isColorEnhancementSupported=TRUE`, `isVideoMimovieSupported=TRUE`,
  `AIEnhancementVersion=2`, `FDFilterEngine=FD_Standard_ARM`,
  `enableGPURotation=TRUE`, `quickviewsupport=TRUE`.
- `CFR_para_config.xml` + `CFR_para_{W,UW,MARCO}_V01.bin` — Altek CFR tuning for
  S5KHM2, IMX355, OV5675.
- `LDC_*` binaries — lens distortion correction for vendor IDs 1/7.
- `almalence_sr_params_wide.config`, `almalence_sr_params_tele.config` —
  multi-frame SR tuning: deghost, deep filter, `maxSharpImages=10`,
  `superRes=1`, alignment.
- `beauty_ui9_intelligent_params.config` — 27 beauty/face/3D controls with
  male/female/body/preview tables.
- `hdr_ui9_params.config` — ArcHDR AE and tone parameters; rear 3-frame,
  front 2-frame.
- `Miui-Light.ttf` 3.3 MiB and `watermark_font_2300_3199.dat` 117 KiB —
  watermark/light UI fonts; copied into `04_extracted_assets/vendor_assets/`.
- `facedetectpp_0_5_2_model` 7.5 MiB, `lf_facerank_model.bin` 2.2 MiB,
  `eyelineblush.cng` 78 KiB, `mibokeh_712_opencl.bin` 556 KiB,
  `mibokeh_712_parameter.bin` 26 KiB, `sceneDetection.xml`.
- `sdm_ys_32p_120_21_5_perturb50.bin` 1.6 MiB — likely SR/deblur model.
- `vidhance_calibration`, `vidhance_calibration_108m`,
  `vidhance_calibration_64m` — Vidhance video stabilization calibration.
- Xiaomi dcal goldens: `com.xiaomi.dcal.wd.golden.108m`,
  `com.xiaomi.dcal.wu.golden.108m`, `...64m`, `...fake`.
- `golden_rear_dc_cal_wu.bin` is zero bytes.
- `back_dual_camera_caldata_wt.bin` — rear dual-camera calibration.

No populated `/odm/etc/camera` was observed.

## KSU modules

Device inventory (`all_modules.txt`):

| Module | State |
|---|---|
| `hypercool` v2.5.0 | enabled |
| `miuicamera_leica_61` v6.1.000360.0-leica-r1 | disabled |
| `mountify` v2.0.5 | disabled |
| `rezygisk` v1.0.0 | enabled |
| `starlight_colorui_unified` v2.0 | disabled |
| `starlight_sysui_bt_fix` v1.0 | disabled |
| `sweet_logo_studio` v2.2.0 | disabled |
| `zygisk_lsposed` v2.2.2 | enabled |

`miuicamera_leica_61` device tree contains only scripts plus seven large libs:

| Library | Size |
|---|---:|
| `lib_sr_models.so` | 2.17 MiB |
| `libbeauty_face_interface.so` | 3.94 MiB |
| `libmiai_portraitsupernight.so` | 26.64 MiB |
| `libmialgo_ie_capture.so` | 6.42 MiB |
| `libmialgoengine.so` | 0.45 MiB |
| `librelight_only.so` | 87.67 MiB |
| `libsdk_sr.so` | 29.85 MiB |

Total: 157.15 MiB. The module is disabled, so these are not mounted.

`libmialgoengine.so` direct `NEEDED` entries include the six MIUI libraries above
plus vendor/system libraries such as `libxmi_high_dynamic_range`,
`libhvx_interface`, `libarcsoft_*`, `libmialgo_utils`, `libalhLDC`, `libalCFR`,
`libmibokeh_712`, and `libxml2_vendor`. All six MIUI direct dependencies exist
in the module tree; transitive dependencies have not been tested.

The device-side module tree does not contain the privapp-permissions or hidden
API XML files that exist in the local `miuicamera-ksu` source. The installed
`com.android.camera` APK is in `/data/app`, not mounted from the module.

## Implications

- A new app can use public Camera2 IDs, public ArcSoft/Mialgo utility libraries,
  and standard media APIs without special privileges.
- Full vendor parity (108 MP SR, hidden logical cameras, system camera
  privileges, Oplus gallery internals) needs either vendor-public API support,
  a privileged system app, or a carefully scoped KSU module.
- Do not copy the current 103/95-char property lists into a new module.
- If reusing MIUI engine/SR libs, solve both public-library exposure and the
  92-byte property limit first.

## Open validation

- Whether the 108 MP SR stream works for an unprivileged package.
- Whether Sailfish JPEG encode/decode affects third-party image quality.
- Whether VPP SR/OSIE can be invoked by an app or only by Oplus media stack.
- Whether the MIUI module's seven libs load when enabled with a legal property
  list.
- Whether `libmialgoengine` transitive dependencies are complete on this ROM.
