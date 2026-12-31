# Leica r65 — QA, fixes and native camera issues

**Scope:** Redmi Note 10 Pro / Pro Max sweet/sweetin; ColorOS 17 port; Android 17; matched Xiaomi vendor camera stack; SELinux Enforcing. This is a sanitized technical summary of live tests and offline validation. No user photos, recordings, account data, signing keys or unrestricted device logs are published.

## Release lineage

| Revision | Result |
| --- | --- |
| r52 | Initial live camera diagnostics, queued AI upscale and LUT work. |
| r53 | A camera-open callback guard caused a regression; it was reverted rather than shipped. |
| r54/r55 | Normal camera recovery and original capture preservation; actual fast upscale output validated. |
| r56–r58 | Preview renderer instrumentation, photo enhancement retained, guarded Dual Video, front Portrait and HDR capability corrections. |
| r59 | Fixed the exact live LUT failure; viewfinder testing confirmed it. |
| r60 | Added guarded Dual menu visibility; physical concurrent-camera test still failed. Normal camera recovered after restoring the guard. |
| r61–r63 | Diagnostic-only builds investigated session routing and Steady preview cadence/texture phases. |
| r64 | Experimental anti-flash frame retention was host-verified but **failed the owner's physical test**. Retired. |
| r65 | Clean final module based on unchanged r60 signed APK; excludes r61–r64 diagnostic/experimental changes. No unverified native HAL modification. |

## Confirmed fixes and evidence

### 1. Fast AI photo super-resolution

The live QuickSRNetSmall Vulkan FP16 test produced an original 4000×3000 image and a separate 6000×8000 (48 MP) image. Both outputs were published with `is_pending=0`; the original was retained. Inference took approximately **18.45 seconds**, with about 39 seconds total to publication in that run. These are observations, not a promise of processing time on other devices or settings. Heavy quality-mode upscaling takes longer. The optional grading controls remain, but output grading strength was not physically A/B verified.

### 2. Live custom LUT preview

Earlier builds accepted the selected LUT but rejected the live preview's actual `SRGB_LINEAR` color space. r59 adds the correct SDR linear-to-encoded LUT-domain conversion and inverse conversion for display, while retaining the encoded SDR path. Host EGL tests passed for the supported buffer cases.

Physical QA with Noir B&W at 100% confirmed the graded preview. Renderer receipts counted **738 successful native-source draws and 744 successful display draws** by the end of the enabled test. Turning Live LUT Preview OFF left the preview running at about 30 FPS while both success counters stopped, and the associated preference was verified false. The r65 payload preserves this working renderer.

This demonstrates live preview, not true pre-encoder LUT baking for videos. The photo application path is separate; its visual capture output still requires physical verification.

### 3. Legacy native video filters

The matched live vendor's `com.xiaomi.node.mifilter.so` and `libvideofilter_only.so` byte-matched the donor libraries. Twenty original 512×512 filter atlases were absent from the live camera configuration. Restoring those exact files via a temporary read-only systemless mount made the legacy video filters work by user observation. All 20 assets were SHA-verified in the camera provider's mount namespace; original 32 camera config entries were retained.

Native legacy IDs supported by the inspected switch are 102–113 and 121–128. Newer unsupported IDs are not presented as fixed. The separate persistent v1.1 companion has 15/15 host mount/rollback simulations passing and verifies the original files and donor hashes; actual boot persistence still requires device QA. It does not replace the vendor filter libraries or permanently modify the vendor partition.

### 4. Front Portrait and HDR capability

The Evolution X donor and live ROM matched the front sensor tuning, ArcSoft realtime bokeh, skin beautifier and relevant models. The native front portrait camera role 81 was absent on the port. The donor app supports a fallback to the normal front camera with compatible single-bokeh operation modes; the port had been falling through an unrecognized mode to NORMAL. A tightly gated front-only operation-mode correction passed 1,152 host guard combinations and full DEX roundtrip. Rear portrait and genuine role 81 routes were preserved. The device owner thought the front effect was working, but skipped dedicated visual A/B; therefore it remains provisional.

The video HDR UI exposed unsupported modes because two capability methods returned true on absent or empty feature data. The correction passed 384/384 truth-table tests, preserving other method code, photo HDR and LOG. Genuine video HDR10/HLG is not asserted where the HAL does not advertise a supported 10-bit route. A still HDR checker or preview flag alone cannot establish successful HDR fusion.

## Open native issues

### Steady viewfinder: old-frame flashes

**Reproduction:** normal Video preview is unaffected; enable Steady, observe stale older-image flashes even after 5–10 seconds. The owner confirmed that the saved Steady recording is clean. The issue was present with Live LUT Preview OFF, so it is not attributable to the new LUT shader.

- Native VIDHANCE recording-stream timeouts recur at approximately 500 ms intervals. Earlier traces also showed missing acceleration and invalid gravity, but those specific errors were not present in the later retained retest windows.
- Scoped Camera2 metadata watch found 100 contiguous rear frames at approximately 30 FPS, no frame-number gaps, and timestamps consistent with Android BOOTTIME sensor events. The private qtimer tag was not exposed in those monitored results. This does not establish a global clock offset.
- The r61 preview probe observed 858 frames across roughly 30 s. After the initial transition, the sustained rate was about 29.82 FPS; there were no duplicate/backward timestamps, invalid timestamps or transform changes. Timeouts continued even during zero-gap windows.
- r63 phase logging measured an initial switch-animation cache window (94 cached draws / 150 swaps). After settling, the subsequent windows had 90–91 fresh acquisitions and successful swaps per 3 seconds, no cached capture/switch draws, no held blur, no texture bind failure, no mixed live/cache path and stable texture/FBO identity. The owner explicitly confirmed the stale flashes continued after settling.
- These observations rule out the measured application timestamps, transform flips and startup cache as the sustained mechanism, but do not by themselves prove which vendor fence or producer content operation is wrong.

**ROM-side investigation target:** native custom video operation mode `0x800D` (32781), usecase `VideoSuperEIS3PreviewEIS2`. The inspected graph has distinct preview and recorded sinks:
- preview: IPE0 port 8 → ChiNodeWrapper2 port 0 → SinkBuffer0 (mask 1);
- recording: IPE0 port 9 → ChiNodeWrapper3 port 0 → SinkBuffer1 (mask 2).

A preview-only framework snapshot showed 1920×1080 PRIVATE SurfaceTexture output, eight outstanding HAL-dequeued buffers at the configured limit, while the GraphicBufferSource recording output had zero produced buffers. Queue occupancy alone is not proof of the defect. Trace per-request preview buffer identity, acquire/release fences, node completion, sequence ordering, frame content lifetime and presentation, independently of the recording sink. Preserve recording stabilization and existing horizon orientation behavior. The matched vendor library inventory did not expose a verified equivalent SuperEIS usecase that changes only the faulty preview path.

The r64 bounded GPU preview-only anti-replay experiment passed 10 synthetic EGL tests but did **not** repair the physical issue; it is excluded from r65. Do not force a fixed global sensor timestamp offset, arbitrarily mix vendor libraries, or claim a recording-path fix.

### Dual Video: concurrent session failure

The stock app has mode 204 and a dedicated native DualVideoPreview usecase. Controlled tests restored the missing menu, opened physical rear ID0 and front ID1, and entered the rear native DualVideoPreview pipeline; both preview streams were not confirmed configured. The user saw “Can't connect to camera” and auto-close. Native fence/released-buffer errors appeared during teardown, so they cannot alone establish the initiating failure.

The matched rear capability advertises the native dual operation mode; legitimate stock paths select rear `0x8010` and front `0x8009`. Earlier code incorrectly forced both to the front mode. Exact session-gate and visibility candidates corrected that and preserved validated stream conditions, but real concurrent capture still failed. Later diagnostic receipts were absent at the expected helper branch, so the initiating failure remains unresolved. Camera IDs7/8 are virtual reprocessing endpoints, not valid replacements for the physical live-preview pair.

The native provider has previously restarted, causing temporary “Can't connect to camera.” In the recent controlled tests the normal camera recovered after restoring the safe opt-in and all nine camera IDs were available. Dual is hidden/disabled by default on the affected port. Do not remove the guard merely to make the menu appear.

### Other remaining QA

- Genuine video HDR/10-bit route is not advertised on the tested matched HAL; no forced fake HDR.
- True real-time video LUT bake requires a separately validated encoder path. Preview grading is not video grading.
- Front Portrait, photo HDR fusion, final color-enhancement strength, custom filename variants and recorded filter-smearing behavior remain incompletely physically verified.

## Acceptance checklist for future changes

- Compare normal Video and Steady preview on the same scene; no stale-frame flashes after settling, unchanged clean saved Steady video and horizon behavior.
- Native preview and recording buffers must have valid per-request ownership and matching acquire/release fences. No persistent recording-stream timeout or provider restart.
- Dual requires genuinely configured front and rear sessions, both live previews, recording and clean teardown; verify ordinary camera recovery afterward.
- Live LUT Noir B&W toggles instantly ON/OFF without changing independent capture preference.
- Preserve original photo and fast upscale publication; confirm single photo LUT behavior, naming collisions and metadata.
- Confirm filter companion mount and video filter effect after an actual reboot on the exact target, not just host simulation.

Public Android references: [CameraService debugging](https://source.android.com/docs/core/camera/debugging), [Camera ITS](https://source.android.com/docs/compatibility/cts/camera-its-tests), [SurfaceTexture timestamp semantics](https://developer.android.com/reference/android/graphics/SurfaceTexture#getTimestamp()), [Camera2 HDR video capture](https://developer.android.com/media/camera/camera2/hdr-video-capture).
