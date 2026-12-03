# Leica 6.8 Port Base

**Folder purpose:** base image for the **Leica 6.8** build (`com.kobbin.leica.compat17u`, "徕卡风味版").
This build carries the **full Leica finishing pipeline** (Q51, LeicaDaylight, `leica-color-v3.rgb`) but **currently crashes on sweetin** unless the SAT/multi-camera path is patched.

> Full APK included in this folder: `LEICA_Camera_6.8.apk`

## Important warning
On the target device (sweetin / ColorOS 17) this build **fails to open** — the HAL SIGSEGVs in
`UsecaseMultiCamera::SetupOfflinePipelineMapping` (open of hidden multi-camera 6).
Static cause: the Legendary module requests SAT multi-camera session (`0x9002`) and the
`MomentCaptureChain`/`SoftwareRaw` wrapper can force physical camera IDs at zoom ≥ 5.

### Known patch (smali) to make it boot
- Force the module op-mode method to return `0x9005` (NORMAL) instead of `0x9002` (SAT), and/or
- Make `MomentCaptureChain.enabled()` return false; optionally drop the `CameraZoomCalibration.markers` call.

## Why keep this build
- It is the **source of the Leica finishing pieces** to graft onto the 6.4 base:
  - `classes13.dex` → `com.codex.leicaapp.LeicaDaylight` (JPEG daylight/indoor warmth + HDR gainmap)
  - `lib/arm64-v8a/libleicaq51base.so` (+ the `libleicaquality.so` JNI façade)
  - `assets/leica-color-v3.rgb` (M9 reference tone)
- Same `6.8.001960.0` core as the working `Leica.apk` (which avoided SAT). If patched, it is the fuller of the two 6.8-family builds.

## APK metadata (static, unverified until boot/patch-tested)
| Field | Value |
|---|---|
| File name | `LEICA_Camera_6.8.apk` |
| Size | 300,363,815 B (~286 MB) |
| SHA-256 | `6c095ded24102ec0131478bac345ee1372f6ddc960d1b90959c9681ad8d43fc4` |
| Package | `com.kobbin.leica.compat17u` |
| VersionName | `6.8.001960.0` |
| VersionCode | `680019600` |
| minSdk / targetSdk | 29 / 36 |
| Signer | Android Debug (`f6798ee9e94e4ceb7e6fcf6aa7b096cdfeba9646d6530deb6094a4d829d698b5`) |
| File / dex / lib counts | 7,190 / 13 / 66 |
| Key extras | `classes13.dex` (LeicaDaylight), `libleicaq51base.so`, `leica-color-v3.rgb` |

## Port checklist (for agents)
1. First apply the SAT/`0x9005` patch above so it boots on sweetin.
2. Verify main + aux sensors; the `CameraZoomCalibration` aux-zoom marker path may need a device guard.
3. Use this build's Leica finishing pieces to enrich the 6.4 base if preferred.
4. Record every change in a YAML manifest.

## Related
- `leica-6.4-port/` — the safe sweetin-aware base (recommended for the actual port).
- `starlight-camera-app/` — the modern Liquid Glass camera app baseline.
