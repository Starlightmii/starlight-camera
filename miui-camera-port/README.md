# MIUI Camera 6.1 — glass / StarUpscale / live

Built on the compat15 fallback tree (`versionCode 1502307081`).

## Artifact

`artifacts/MiuiCamera-6.1-compat17-glass-vc1502307083-signed.apk`

- versionCode `1502307083`
- sha256 `978c39bce9fa068b36e2418f18df3edc2363728f45fa658301287fcf2bbf78a5`
- signed with `~/.starlight-keys/starlight.jks` (`CN=Starlight Ports`)

Installed on `dd89fda1`; cold launch succeeded and the ✦/SR/LIVE glass rail is
visible. Panel actions, StarUpscale, live stream, and HTTP control still need
interactive device testing.

## How it is wired

- `classes8.dex` — `GlassDrawable`, `StarlightGlass`, `StarlightUpscale`, `StarlightLiveService`, `StarlightControl`
- `classes9.dex` — Starlight Camera vMax.51 `classes4.dex` (`StarlightSR`, `StarlightVideoTranscoder`, …)
- `ActivityBase.onCreate` after `Bi()` calls `StarlightGlass.install(activity)`
- `ActivityBase.onActivityResult` after `super` calls `StarlightGlass.onActivityResult(...)`
- Manifest adds the media-projection foreground service and permission

## Rebuild

1. Start from a decoded compat15 tree, for example `/tmp/opencode/compat15-full`.
2. Apply `files/patches/ActivityBase.glass.patch`, `AndroidManifest.glass.patch`, and `apktool.version.patch`.
3. Copy `files/dex/classes8.dex` and `files/dex/classes9.dex` into the tree.
4. `apktool b . -o MiuiCamera-6.1-compat17-glass-unsigned.apk`
5. `zipalign -f -p 4 <unsigned> <aligned>`
6. `apksigner sign --ks ~/.starlight-keys/starlight.jks --ks-key-alias starlight --ks-pass pass:starlight --key-pass pass:starlight --out <signed> <aligned>`

## Java sources

`files/src/com/starlight/camera/`

- `GlassDrawable.java` — translucent fill, sheen, hairline stroke, outline helper
- `StarlightGlass.java` — overlay rail, glass panel, live controls, auto-upscale observer
- `StarlightUpscale.java` — latest photo/video discovery, Starlight reflection, MediaStore save
- `StarlightLiveService.java` — MediaProjection → JPEG → MJPEG HTTP server
- `StarlightControl.java` — `/control/capture` and `/control/zoom` bridge into MIUI Camera

## Security / limits

- Live stream is plain HTTP with optional Basic auth. Use only on a trusted LAN.
- `/control/capture` sends an Enter key through the running camera; `/control/zoom?value=N` calls its zoom manager. Both use the app’s own camera activity.
- Starlight `classes4.dex` is reused verbatim; preserve its provenance.
- The MIUI engine JNI remains disabled; StarUpscale does not use it.


## Resources

- `docs/` — adapter log, goal list, session transcript, and compat15 state
- `scripts/` — versionCode patcher, zip aligner, AXML helpers
- `artifacts/` — signed APK and sha256
