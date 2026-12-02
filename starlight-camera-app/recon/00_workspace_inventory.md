# Starlight Camera Recon — Workspace Inventory

Read-only inventory captured 2026-12-03. No phone modifications, no app code.

## Recon root

Canonical home (2026-12-03): `/home/starlight/Projects/Starlight Ports/starlight-camera-app/recon/`
— this tree, committed in the Starlight Ports repo. It was ported from the
previous standalone workspace `/home/starlight/Projects/Starlight Camera/starlight-camera-recon/`
(evidence, extracted assets, pulled device files).

## Project roots

| Path | Purpose |
|---|---|
| `/home/starlight/Projects/Starlight Camera/` | Existing camera app source, artifacts, MIUI port, and this recon workspace. |
| `/home/starlight/Projects/Starlight Ports/` | ROM porting repo; ColorOS 17 fix/module definitions and manifests. |
| `/tmp/opencode/MiuiCamera-base.apk` | Pulled installed MIUI Camera compat22 base APK for extraction. Temporary. |
| `/tmp/opencode/miuilibs/libmialgoengine.so` | Pulled MIUI engine library for dependency inspection. Temporary. |

## Starlight Camera artifacts

| Artifact | Size | SHA-256 |
|---|---:|---|
| `artifacts/Starlight-Camera-vMax.51.apk` | 133 MiB | `cda6344ae47b87fa76c3629e1b7046cba547d1ec84911b79ae94a78c8a2176e8` |
| `artifacts/Starlight_EOS_R10_DSLR.so` | 95 MiB | `e536f90257fdeab40cf4d8a5af3d3850f393dde5481a4cbe7a9723c4ddcf3a11` |
| `artifacts/Starlight_Master.xml` | 154 KiB | `2735d2d966b79ae5a844bc6a6e27d5c4ab3e67889401c4a96815c85c0b51a2d7` |
| `miui-camera-port/artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk` | 154 MiB | `978c39bce9fa068b36e2418f18df3edc2363728f45fa658301287fcf2bbf78a5` |

Other local app artifacts: `StarlightVideoGL.java`, `orient_fix_compare.png`,
`upscaled_160500_fixed.jpg`, release notes, screenshots, and patch/config
folders.

## Reusable app source

`/home/starlight/Projects/Starlight Camera/src/com/starlight/camera/`

| Class | Reusable capability |
|---|---|
| `StarlightSR.java` | Still-image Lanczos3/RenderScript SR, Tensei color matrix, edge-gated unsharp, EXIF orientation, JPEG q100, 40 MP ceiling. |
| `StarlightSRDefault.java` | Older “Tensei” pipeline, multi-step 2x resize for 3x/4x, banded processing, q98, atomic output. |
| `StarlightVideoSR.java` | Experimental video SR proof of concept. |
| `StarlightVideoTranscoder.java` | Hardware decode -> GL -> hardware encode -> MediaMuxer video path. |
| `StarlightVideoGL.java` | Two-pass Gemini video GL pipeline: chroma bilateral, temporal accumulation, edge deblur, frequency separation, dithering. |
| `StarlightGL.java` | Tiled offscreen GLES2 renderer for SR/LUT-style per-pixel work. |
| `StarlightTiff.java` | Minimal TIFF/EXIF orientation reader for DNG/JPEG/TIFF. |
| `StarlightProvider.java` | Media/content provider plumbing. |
| `StarlightPolicy.java` | Low-end/potato policy and capability caps. |
| `StarlightCapabilities.java` | One-shot hardware capability probe. |
| `StarlightJobService.java`, `StarlightProgressNotifier.java`, `StarlightProcessingBar.java` | Background job/progress/notification plumbing. |
| `StarlightVideoReceiver.java` | Video processing broadcast entry point. |

These are source-level reusable components, not yet integrated into the new
Starlight Camera app.

## MIUI Camera port workspace

`/home/starlight/Projects/Starlight Camera/miui-camera-port/`

- `artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk` — local
  compat17 test build, vc1502307083, hash above.
- `docs/2026-12-01-miuicamera-61-a17.md` — current MIUI 6.1 port notes.
- `docs/miui-camera-session-log.md`, `miui-camera-update-goal.md` — session
  history and goals.
- `scripts/patch_miui_a17.py`, `align_zip.py`, `axml_patch.py`, `axml_vc.py`,
  `set_vc.py`, `build_ksu_vendor_module.py` — patching/build helpers.
- `manifest.yaml` — port manifest.

The installed device build is compat22 vc1502307088, versionName
`6.1.000360.0`; the local compat17 build is vc1502307083. The compat18
manifest exists but no compat18 artifact was found in the workspace.

## ColorOS 17 KSU fix

`/home/starlight/Projects/Starlight Ports/roms/coloros/fixes/miuicamera-ksu/`

- `module.prop` — `miuicamera_leica_61`, v6.1.000360.0-leica-r1.
- `post-fs-data.sh` — sets aux/privapp package lists; both values exceed the
  92-byte Android property limit (103 and 95 bytes).
- `system/priv-app/MiuiCamera/MiuiCamera.apk` — staged APK.
- `system/etc/permissions/privapp-permissions-MiuiCamera.xml` — privileged
  permission request.
- `system/etc/sysconfig/miuicamera-hiddenapi-package-allowlist.xml` — hidden
  API allowlist.
- `bake-in.sh`, `build.sh`, `manifest.yaml`, `README.md` — build/deploy docs.

The device-side `miuicamera_leica_61` module also contains seven large vendor
libraries under `system/vendor/lib64/`: `libmialgoengine.so`,
`libmialgo_ie_capture.so`, `libbeauty_face_interface.so`,
`libmiai_portraitsupernight.so`, `librelight_only.so`, `libsdk_sr.so`, and
`lib_sr_models.so`. The module is currently disabled, so they are not mounted.

## Stock APK references

| APK | Path | Note |
|---|---|---|
| Oplus Camera | `/home/starlight/Projects/Starlight Ports/roms/coloros/coloros17-sweet-17.0.0.181-live/apps/oplus/OplusCamera.apk` | Reference stock ColorOS 17 APK; device copy SHA-256 `d3b55fcee1f7bdbcbe997498a58ed14c789815b654058ce24c2240c7a08dcd36`. |
| MIUI Camera | `/tmp/opencode/MiuiCamera-base.apk` | Pulled installed compat22 base APK; 154 MB; SHA-256 `eeb382658502cf62436b2b59ac1dfa64b7195037079ff9cbc0dd1e8a63e06ab0`. |
| Local MIUI build | `miui-camera-port/artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk` | compat17 test artifact. |

## Git state

`/home/starlight/Projects/Starlight Camera` is a git repository with no commits
on `main`; `starlight-camera-recon/` is untracked. Nothing was committed.
