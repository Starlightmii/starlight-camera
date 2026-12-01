
# Starlight Ports — MIUI Camera 6.1 Update Goal

Status: active
Date: 2026-12-01
Device: Xiaomi Redmi Note 10 Pro Max (`sweet` / `sweetin`)
ROM: ColorOS 17 port (`CPH2573_17.0.0.198(EX01)`, Android 17 / SDK 37)
Camera package: `com.android.camera`
Camera version: `6.1.000360.0`
Current test build: `MiuiCamera-6.1-compat9-vc1502307074-signed.apk`
Work tree: `/run/media/starlight/Data Storage/leica-cam-work`
Reboot status: **SKIPPED BY USER** — no reboot until the user explicitly approves. APK-only work continues; engine/module verification is deferred.

---

## 1. Goal

Deliver a fully working, improved MIUI/Leica Camera 6.1 port for ColorOS 17 on `sweet`/`sweetin` that:

1. Has a built-in debugger and logging engine so camera failures can be diagnosed from logs.
2. Matches or exceeds the feature set of MiuiCamera 4.7 and Leica HolyBear 5.0.
3. Fixes the Leica Vibrant/Authentic rear-photo preview (white/unclear preview).
4. Fixes video steady mode and camera stabilization.
5. Fixes 64 MP and 108 MP high-resolution photos on both `sweet` and `sweetin`.
6. Makes beauty and filters actually apply (buttons currently have no visible effect).
7. Fixes video 1x over-cropping and aligns the zoom/FOV behaviour with the live Oplus camera.
8. Fixes every remaining feature, including small/obscure modes.
9. Ports Starlight Camera's photo/video upscaling, colour science and settings, with a new StarUpscale button.
10. Adds proper system acceleration/GPU support.
11. Is measurably better than the stock camera: stable, complete, faster, and higher quality.
12. Is documented in this goal file and in the ColorOS report/logs.

The port must stay usable as both an APK-only installation and a KernelSU module installation. The module is the preferred final form because the MIUI engine requires pre-zygote vendor libraries.

---

## 2. Hard constraints

- **Do not reboot the phone unless the user explicitly says `reboot now`.** Reboot was skipped for this work session.
- **Do not modify or remove the stock Oplus camera** (`com.oplus.camera`). It is the behavioural/config donor.
- **Do not flash HOS4.** It is reference-only.
- **Do not overwrite base ROM files.** Work in `merged/`, `build/`, or the camera work tree.
- **One change at a time.** Build, install, test, log, then continue.
- **Preserve AVB, SELinux labels, filesystem permissions and 4K ZIP alignment** in every rebuilt APK/module.
- **Never commit ROM binaries or build artifacts.**
- **Do not commit anything unless the user asks.**

---

## 3. Current baseline

- `com.android.camera` vc `1502307074` (`compat9`) is installed as a user app at `/data/app/...`.
- Camera launches and reaches a session with the null-session fallback.
- JNI still fails because `libandroid_runtime.so` cannot be resolved in the app linker namespace:
  `dlopen failed: library "libandroid_runtime.so" not found ... namespace clns-9`.
- `/data/adb/modules/miuicamera_leica_61/` exists but its `post-fs-data.sh` is prop-only and does **not** mount the engine libraries. `/data/adb/modules/mountify/disable` exists, so the module overlay is inactive.
- The engine binary and seven vendor libraries are staged in the module, but are not active.
- Latest fatal camera crash: `CaptureRequest.containsTarget(Surface)` (Android 17 removed the method). Four call sites remain unpatched.
- `replaceSessionClose()` crashes were fixed in `fh/e.smali` and `MockCameraImageReceiver.smali`.
- 11 missing arm64 libs and 31 missing assets from 4.7/5.0 were merged into 6.1.
- No arm64 lib is currently missing relative to 4.7/5.0.

---

## 4. Research findings that drive the plan

### 4.1 6.1 is a qigsaw application

- 6.1 does **not** consume `assets/features/cam_plugin.xml`. Adding 4.7's `cam_plugin.xml` to 6.1 is inert.
- The 6.1 base already contains 47 mode-entry classes, including:
  `Street`, `Friend`, `MicroFilm`, `Polaroid`, `Starfield`, `EquipStreet`, `Cinematic`, `Cinemaster`, `Clone`, `CosmeticMirror`, `DualCam`, `Vlog`, `VlogPro`, `MiLive`, `Mimoji`, `Pano`, `Doc`, `IDCard`, `Slow`, `Fast`, `Moon`, `Ambilight`, `AIWatermark`, and all film modes.
- Missing features are therefore caused by `support()` gating, mode-list configuration, missing qigsaw split APKs, missing resources, or missing engine behaviour — not by absent feature code.
- The 6.1 qigsaw manifest declares eight splits:
  `mimojifu`, `mimojifu2`, `milive`, `panorama`, `ambilight`, `vlog2`, `clone`, `movielens`.
- 5.0 additionally declares `mimojias` and `videosky`; these need a compatibility check before porting.
- The `movielens` split APK is already downloaded at:
  `/data/data/com.android.camera/app_qigsaw/5.0.0.0/movielens/44.0.0@44/movielens.apk`.
  Other split directories currently contain no usable APK.

### 4.2 6.1 resources are raw/obfuscated in the current work tree

- `smali_out` was decoded with raw `resources.arsc`; there is no decoded `res/` tree.
- Adding a native layout/menu button would require a full resource decode and rebuild, which is riskier because 6.1 uses obfuscated resources and qigsaw.
- The safe StarUpscale approach is a programmatically injected star button/overlay in the camera activity, with no resource-table changes.

### 4.3 Engine is the root cause of the visual failures

- APK-level loading of `libmialgoengine.so` fails because its dependency closure includes system/APEX libraries outside the app namespace.
- The 234-library closure experiment was abandoned.
- The correct architecture is a pre-zygote mount of the engine libraries plus `public.libraries.txt` and privapp permissions.
- Until the module is active, Leica preview, beauty, filters, high-res and some stabilization paths cannot be fully validated.

### 4.4 Starlight Camera is an LMC/GCam app, not MIUI Camera

- Latest release: Starlight Camera vMax.51, package `com.google.android.GoogleCameraLMCR17`.
- Its `Starlight_Master.xml` is an LMC config and cannot be imported into MIUI Camera.
- Portable pieces are the Java/smali SR classes, colour/tuning semantics, GL/RenderScript pipeline, EXIF handling and upscale UX.
- Starlight SR is **not AI**: it uses GPU tiled readback, Lanczos3/RenderScript bicubic, a Tensei colour matrix and edge-gated unsharp. Video uses MediaCodec plus a two-pass GL pipeline.
- The StarUpscale port should reproduce those proven paths first; a true ML model can be a later optional enhancement.

### 4.5 Known missing assets/resources from 4.7/5.0

Already merged: watermarks, clone/time-freeze/dollyzoom guides, plugin XMLs, Madrid filter, LG font, shaders.

Still to audit/merge as needed:
- `res/raw/makeup_sweet.png`
- filter LUTs (`l_log_*`, `normal_*`, `log_709`, etc.)
- CV style images (`cvstyle_fuxi_*`)
- softlighting guide videos
- any 5.0-only resources and qigsaw split assets.

---

## 5. User requirements checklist

| # | Requirement | Status |
|---|-------------|--------|
| 1 | Built-in debugger and logging engine | In progress |
| 2 | Copy all missing 4.7/5.0 features | Pending |
| 3 | Fix Leica Vibrant/Authentic white preview | Pending |
| 4 | Fix video steady mode/stabilization | Pending |
| 5 | Fix 64 MP/108 MP on sweet and sweetin | Pending |
| 6 | Fix beauty and filters | Pending |
| 7 | Fix video 1x over-crop | Pending |
| 8 | Fix every remaining feature | Pending |
| 9 | Port Starlight XML/colour science/upscale + StarUpscale button | Pending |
| 10 | GPU/system acceleration | Pending |
| 11 | Better than stock | Pending acceptance tests |
| 12 | Write this goal file | Done |

---

## 6. Workstreams

### Phase 0 — Baseline and feature matrix

- [x] Confirm current installed build and version code.
- [x] Confirm engine/module state and reboot constraint.
- [x] Pull LogFox crash DB and system dropbox crashes.
- [x] Identify the current `containsTarget` crash.
- [x] Verify qigsaw split presence.
- [x] Confirm 47 mode-entry classes exist in 6.1.
- [ ] Produce the full feature matrix with per-mode support/log results.
- [ ] Capture repeatable repros for every reported bug.

### Phase 1 — Debug engine and crash hardening (APK-only)

- [ ] Patch the four remaining `CaptureRequest.containsTarget` calls in `smali_classes2/ea/n0.smali`.
- [ ] Scan for other Android 17 camera2 hidden-API removals.
- [ ] Harden `com/android/camera/debug/CameraDebug.smali`:
  - structured log events,
  - severity levels,
  - throwable stacks,
  - session/JNI/engine state,
  - feature-gate state,
  - external-file sink under the app's `files/debug/`.
- [ ] Add a host-side collector script and procedure using `adb logcat -s MiuiCameraDebug`.
- [ ] Instrument camera open, session config, preview, focus, capture, video, zoom, Leica switch, beauty/filter, high-res and stabilization paths.
- [ ] Build `compat10` with the fixes and logging.
- [ ] Install and run a mixed-mode test.
- [ ] Gate: 15-minute run with no fatal camera crash and useful logs.

### Phase 2 — Engine/module enablement (DEFERRED — reboot skipped)

- [ ] Rebuild a safe module that mounts only:
  - `libmialgoengine.so` + dependency set,
  - `public.libraries.txt`,
  - privapp permissions,
  - the camera APK.
- [ ] Keep mountify and anti-bootloop.
- [ ] Prepare the recovery/disable procedure.
- [ ] Verify engine load after an approved reboot.
- [ ] Re-test Leica preview, beauty, filters, high-res, stabilization and video.
- [ ] Fallback: app-private shim/linker experiment only if the module path is ruled out.
- [ ] Gate: engine loads, camera reaches a session, no bootloop.

**Status: blocked by user's reboot skip. Do not attempt module activation or reboot in this session.**

### Phase 3 — Core bug fixes

Order: Leica preview → stabilization → 64/108 MP → beauty/filter → 1x crop → small features.

- [ ] Leica Vibrant/Authentic white preview:
  - verify engine/postproc state,
  - inspect preview format, `CameraEffect`, `MiCameraAlgo`, Leica effect config,
  - compare 4.7/5.0 Leica assets/params,
  - fix preview and ensure capture matches the selected look.
- [ ] Video steady/stabilization:
  - inspect `VideoModule`, camera-settings keys and session params,
  - compare Oplus EIS/OIS configuration,
  - enable and verify recorded output.
- [ ] 64 MP/108 MP:
  - inspect `PixelModule`, `pref_ultra_pixel`, sensor-mode gating,
  - add sweet/sweetin configuration,
  - verify output resolution and engine postprocessing.
- [ ] Beauty/filters:
  - restore the `FragmentBeauty` type mapping that currently returns void for unknown types,
  - merge missing makeup/filter/LUT assets,
  - verify the engine effect path.
- [ ] Video 1x crop:
  - compare zoom/crop/sensor config with Oplus,
  - fix the FOV mapping.
- [ ] Remaining small features from the feature matrix.

Acceptance criteria:
- Leica preview is live and not white; switching Vibrant/Authentic visibly changes preview and capture.
- Steady mode reduces shake; stabilization metadata/behaviour is correct.
- 64 MP and 108 MP outputs are the expected resolution and open correctly.
- Every beauty level and filter visibly changes the image.
- 1x video FOV matches the Oplus reference.
- Every enabled mode launches, previews, captures and saves.

### Phase 4 — Missing features and qigsaw

- [ ] Log every `support()` result for the 47 entries on sweet/sweetin.
- [ ] Enable `street`, `friend`, `microfilm`, `polaroid`, `starfield`, `equipstreet`, `cinematic` and other gated entries.
- [ ] Bundle the 6.1 qigsaw splits from the local copy or Xiaomi CDN.
- [ ] Evaluate 5.0-only `mimojias` and `videosky`.
- [ ] Merge remaining 4.7/5.0 resources and libs.
- [ ] Gate: every enabled mode launches, previews and captures with no missing-asset crash.

### Phase 5 — Starlight Camera port

- [ ] Port the SR subset:
  `StarlightSR`, `StarlightSRDefault`, `StarlightVideoSR`, `StarlightVideoTranscoder`, `StarlightGL`, `StarlightTiff`, `StarlightLog`, `StarlightPolicy`, `StarlightJobService`, `StarlightProgressNotifier`.
- [ ] Add StarUpscale UI:
  - programmatically injected star button in the camera activity,
  - tap = toggle auto-upscale,
  - hold = process the latest photo/video,
  - progress bar and notification,
  - auto-upscale via MediaStore observer,
  - output `Upscaled_*` with EXIF/DNG orientation preserved.
- [ ] Port colour science:
  - Starlight colour matrix,
  - saturation/contrast,
  - sharpen/denoise,
  - LUTs/filters,
  - a "Starlight" colour profile in MIUI Camera's effect system.
- [ ] Add GPU acceleration:
  - EGL/GLES tiled readback,
  - RenderScript fallback,
  - hardware MediaCodec video.
- [ ] Gate: 24 MP/40 MP photo, 4K video, correct orientation, no OOM, visible UI button.

### Phase 6 — Validation and release

- [ ] Test matrix for sweetin (and sweet if available).
- [ ] Battery/thermal soak.
- [ ] APK-only and full-module builds.
- [ ] Update `roms/coloros/manifest.yaml`, logs and the Starlight report.
- [ ] Gate: no fatal crashes, all acceptance criteria met, rollback documented.

---

## 7. Debug/logging engine design

Name: `MiuiCameraDebug`

Implemented in:
`smali_out/smali_classes3/com/android/camera/debug/CameraDebug.smali`

Capabilities:
- `d(tag, message)`, `e(tag, message)`, `i(tag, message)` style calls from patched smali.
- `containsTarget(CaptureRequest, Surface)` compatibility helper.
- Throwable logging with stack traces.
- Feature/session/engine event IDs.
- Logcat tag: `MiuiCameraDebug`.
- Optional file sink in the app external files directory.
- Works with LogFox and system dropbox for crash capture.
- Host collection:
  `adb logcat -c`
  `adb logcat -s MiuiCameraDebug AndroidRuntime`
  plus `adb shell dumpsys dropbox --print data_app_crash`.

Instrumentation targets:
- camera open/close,
- capture session creation/configuration,
- preview surface setup,
- tap-to-focus,
- still capture,
- video start/stop,
- zoom changes,
- Leica Vibrant/Authentic switch,
- beauty/filter selection,
- 64 MP/108 MP selection,
- stabilization toggles,
- engine JNI load and algorithm errors.

---

## 8. StarUpscale design

- UI: injected star button/overlay in the camera activity; no resource-table rebuild.
- Interaction: tap toggles auto-upscale; hold processes the latest media.
- Photo pipeline: StarlightSR GPU tiled readback + Lanczos3 fallback, colour matrix, edge-gated unsharp, EXIF/DNG orientation.
- Video pipeline: hardware MediaCodec decode/encode plus StarlightVideoGL two-pass pipeline; BT.709/SDR.
- Output naming: `Upscaled_<original>`; source optionally deleted only after output is verified.
- Limits: 24 MP default, 40 MP maximum photo; 4K maximum video; thermal pacing.
- Colour: Starlight profile integrated into MIUI Camera's effect/filter system.
- Acceleration: GPU first, RenderScript/CPU fallback.

---

## 9. Test matrix

Modes:
- Photo: normal, Leica Vibrant, Leica Authentic, portrait, night, 64 MP, 108 MP, beauty, filters, watermark.
- Video: 1080p30, 1080p60, 4K30, steady mode, stabilization, 1x FOV, zoom, night video.
- Extra: panorama, document, ID card, slow motion, time-lapse, clone, vlog, vlog pro, dual video, street, friend, microfilm, polaroid, starfield, cinematic.
- StarUpscale: photo 24 MP/40 MP, video 1080p→4K, orientation, audio, thermal.

For every test capture:
- screenshot of preview,
- output file and resolution,
- logcat excerpt,
- crash check,
- before/after comparison where relevant.

---

## 10. Build and release pipeline

Work tree: `/run/media/starlight/Data Storage/leica-cam-work`

Steps:
1. Patch `smali_out`.
2. `apktool b smali_out -o MiuiCamera-6.1-compatN-unsigned.apk`
3. Inject/replace native libs if needed.
4. Bump version code above the installed version.
5. Align `.so` entries to 4096 bytes with `align_zip.py`.
6. Sign with:
   `apksigner sign --alignment-preserved true --min-sdk-version 29`
   using `/home/starlight/.starlight-keys/starlight.jks`.
7. Install with:
   `adb install -r -d --no-incremental <apk>`
8. Enable and launch:
   `adb shell pm enable --user 0 com.android.camera`
   `adb shell am start -W -n com.android.camera/.Camera`

Version code sequence:
- compat9 = 1502307074
- compat10 = 1502307075

---

## 11. Risks and rollback

Risks:
- Android 17 hidden-API removals beyond `containsTarget`/`replaceSessionClose`.
- Module mount bootloop (deferred; must be tested only with an approved reboot).
- Resource/qigsaw incompatibility when enabling 4.7/5.0 features.
- Engine absent causing misleading visual failures.
- OOM/thermal issues in 40 MP/4K upscaling.
- Signature/version-code mismatch on system-app updates.

Rollback:
- Keep compat9 APK and module APK.
- Keep `smali_out` backups (`.bak` files already exist for prior patches).
- If a build crashes, reinstall the last signed APK.
- If a module bootloops, disable `mountify`/module via recovery/KernelSU before rebooting again.

---

## 12. Decisions and open items

- Reboot: **SKIPPED BY USER**. Continue APK-only work; engine/module verification is deferred.
- StarUpscale UI: programmatic injected star button (chosen to avoid resource rebuild).
- Sweet hardware: sweetin is available; sweet support will be added at config level and tested if hardware becomes available.
- Goal file: this file.
- Feature priority: core fixes first, then qigsaw/missing features, then Starlight port.

---

## 13. Immediate next actions

1. Patch the four remaining `CaptureRequest.containsTarget` calls.
2. Verify the `CameraDebug` helper compiles.
3. Build, align and sign `compat10` (vc `1502307075`).
4. Install on the device and run launch/focus/video tests.
5. Collect `MiuiCameraDebug` logs, LogFox/dropbox crashes and screenshots.
6. Update this goal and the ColorOS report with results.
7. Continue with APK-only feature research/fixes while the reboot remains skipped.


## me starlight i am adding one more feature : lost host camera live streamming possible : add some live stream option in camera settings with port  ip and other options so users can do lost host camera live stream : very useful for webcam or security camera and oother things like in app use or ,also add secuirty layer pass and username options and no pass and username needed ok and local camera control api working using miui assist cam inbuilt feature so control + stream idrectly live possible ok 


## all credits must gives to me : starlight ,,ok

needed lequid fluid glass like ui in our camrea ok like colour os 17 cuz we are making for it ok
