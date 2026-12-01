# Starlight Camera 6.1 — compat15 backup/state

Updated 2026-12-01 after the photo-capture null-guard correction.

## Installed APK
- Path: `/run/media/starlight/Data Storage/leica-cam-work/MiuiCamera-6.1-compat15-vc1502307081-signed.apk`
- Version: 6.1.000360.0, versionCode 1502307081, minSdk 29, targetSdk 34
- Installed and enabled on device `dd89fda1`.
- 52 arm64 libs, 4K aligned; 7 dex files (`classes7.dex` is diagnostics).
- Signed with `/home/starlight/.starlight-keys/starlight.jks`, alias/password `starlight`.

## Critical fix in compat15
`com.android.camera.b$b.l` had an inverted null guard (`if-eqz p1`) that logged
`onCaptureCompleted: null ICustomCaptureResult` for every **non-null** result and
returned early, skipping post-processing. Changed to `if-nez p1`:

```smali
if-nez p1, :cond_starlight_result
const-string v0, "onCaptureCompleted: null ICustomCaptureResult"
invoke-static {v0}, Lcom/android/camera/debug/CameraDebug;->e(Ljava/lang/String;)V
return-void
:cond_starlight_result
```

The `zf/a` fallback `ICustomCaptureResult` and the `fa/a$a` `Throwable` catch for
`CameraMetadataNative.set` remain in place.

## Silent root install
ColorOS live-installer prompts are bypassed with:

```sh
adb push <signed.apk> /data/local/tmp/miuicamera-silent.apk
adb shell 'su -c "pm install -r -d -g --user 0 /data/local/tmp/miuicamera-silent.apk"'
adb shell rm -f /data/local/tmp/miuicamera-silent.apk
```

Verified silently on compat15 (`Success`, no tap-through). Do not use `adb install`
on this device; it triggers the live installer.

## Backup contents
- `src/` — `CameraDiagnostics.java` source
- `classes7.dex`, `classes/classes.dex` — compiled diagnostics dex
- `patches/compat15/` — current camera/debug smali snapshots:
  `b$b.smali`, `zf/a.smali`, `fa/a$a.smali`, `CameraAppImpl.smali`,
  `CameraDebug.smali`, `CameraCommonPreferenceFragment.smali`,
  `CameraPreferenceFragment.smali`
- `tools/android.jar`, `tools/build-tools/` — compile/dex tooling
- `cam11b-debug-dark.png`, `window.xml` — debug UI proof/UI dump
- `STATE.md` — this file

## Build pipeline (compat15)
1. `cd smali_out && apktool b -o ../MiuiCamera-6.1-compat15-unsigned.apk`
2. Add to `lib/arm64-v8a/` and `classes7.dex`:
   - `deps/libcamera_algoup_jni.xiaomi.so`
   - `deps/libcamera_mianode_jni.xiaomi.so`
   - `deps/libgui_shim_miuicamera.so`
   - `camdebug-backup/classes7.dex`
3. `python3 set_vc.py <in> <out> 1502307081`
4. `python3 align_zip.py <in> <out>` (4K `.so`, 4-byte `resources.arsc`)
5. `apksigner sign ... --alignment-preserved true`
6. Silent root install command above.

## Working tree
- `/run/media/starlight/Data Storage/leica-cam-work/smali_out/`
- Credits: all 27,140 `@dulquersalmaan22` tags replaced with `Starlight`.
- Debug settings key: `pref_starlight_debug_logs`; category `category_starlight_debug`.
- Debug log: `/storage/emulated/0/Android/data/com.android.camera/files/logs/starlight-camera.log`
- FileLogger: `/data/user/0/com.android.camera/cache/debug_log/`
- Testing API: `adb shell am broadcast -a com.starlight.camera.DEBUG --es cmd selftest|export|clear|copy|log`

## Verified
- Silent root install works without live-installer taps.
- compat15 installed and launched (`1502307081`).
- Video recording on compat15 works: `/sdcard/DCIM/Camera/VID_20261201_101149.mp4`
  (14,689,252 B) recorded at 10:11.
- No new fatal after compat15 launch; the inverted null-guard log is gone.
- Debug settings/dialog, live refresh, heartbeat, selftest, export, clear verified
  on earlier builds and carried forward.

## Pending / blockers
- Clean **photo** capture still needs verification: launch Photo mode, shutter,
  confirm new full-resolution JPEG and no crash. The previous 1080x1440 image may
  have been a video-mode/photo-while-recording artifact.
- Engine needs `/vendor/lib64/libmialgoengine.so`; still missing.
  `/system/lib64/libmicampostproc_client.so` also missing.
- Camera module `/data/adb/modules/miuicamera_leica_61` is enabled now (no `disable`
  file), but mountify is still disabled (`/data/adb/modules/mountify/disable`).
  Engine overlay requires a controlled reboot; do not reboot without user
  `reboot now`.
- Missing qigsaw splits and no sweet hardware for physical validation.
