# Leica 6.4 HyperOS Port Base

**Folder purpose:** base image for porting a *Leica-style camera* to the Xiaomi Redmi Note 10 Pro Max (`sweet` / `sweetin`) on ColorOS 17.
This is the **recommended working base** (see analysis below). It is stock MIUI/HyperOS camera, package `com.android.camera`.

> Full APK included in this folder: `LeicaCamera_v6.4_HyperOS.apk`

## Why this build
- **Safe to boot on sweetin** — does NOT trigger the vendor multi-camera HAL crash that breaks the 6.8 build (see `leica-6.8-port/`).
- **Natively knows sweetin** — `sweetin` is present in the internal device table, so camera/lens roles configure correctly.
- Ships **OCR** (`libmiocr_wrapper.so`) and Leica watermark / `leica_looks_*` assets.
- Does NOT ship the heavy Leica finishing pipeline (Q51/`libleicaq51base.so`, LeicaDaylight, `leica-color-v3.rgb`). Graft those from the 6.8 build for the full Leica look.

## APK metadata (static, unverified vs device until boot-tested)
| Field | Value |
|---|---|
| File name | `LeicaCamera_v6.4_HyperOS.apk` |
| Size | 204,891,108 B (~195 MB) |
| SHA-256 | `d4dd121dde26d6619af5cabc489b44bfb3f23535e55c9f4676ca5d6ab731b47f` |
| Package | `com.android.camera` (stock MIUI/HyperOS, not repackaged) |
| VersionName | `6.4.000530.0` |
| VersionCode | `640005300` |
| minSdk / targetSdk | 29 / 36 |
| Signer | AOSP test key (`CN=Android`, SHA-256 `a40da80a...`) |
| File / dex / lib counts | 10,127 / 8 / 57 |
| Native libs (notable) | `libmiocr_wrapper.so`, `libAIPOSE`, `libcamera_mi_handgesture`, `libmialgo_saliency` |
| Key strings | `sweetin` → classes5 (`Lc/c`), `persist.vendor.cameraid.totalnum` + role tag → classes2 |

## Static analysis notes (from deep read)
- **Camera adapter:** `H3/c` init pattern matches the other builds (role array, reset-on-exception); `persist.vendor.cameraid.totalnum` read is log-only.
- **Crash risk:** LOW. Normal capture op-mode resolves to `0x9005` NORMAL (not SAT `0x9002`), and the crash-causing `MomentCaptureChain` / `SoftwareRaw` / `CameraZoomCalibration` are absent. Expected to boot on sweetin.
- **What's missing for full Leica look:** `libleicaq51base.so` (Q51), `classes13.dex` (LeicaDaylight), `leica-color-v3.rgb`, `com.codex.*` mod layer, `device-profiles.json`.

## Port checklist (for agents)
1. Pull APK from this folder, unpack (apktool), deodex if needed.
2. Boot-test on sweetin first; confirm main camera + sensors.
3. To graft Leica finishing: copy `classes13.dex` (LeicaDaylight) + `libleicaq51base.so` + `leica-color-v3.rgb` from the 6.8 build.
4. Debloat per `roms/coloros/debloat.yaml` conventions.
5. Record every change in a YAML manifest.

## Related
- `leica-6.8-port/` — the richer 6.8 build (crashes unless SAT/session path patched; source of Leica finishing pieces).
- `starlight-camera-app/` — the modern Liquid Glass camera app baseline.
