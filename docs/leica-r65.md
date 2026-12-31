# Starlight Leica Camera 5.3 — ColorOS 17 final r65

This is the **Leica / MIUI Camera port**, a separate track from this repository's earlier non-root GCam/LMC vMax builds. It is a KernelSU/KernelSU Next **systemless module**, not a standalone GCam APK.

## Release assets

| Asset | Purpose | SHA-256 |
| --- | --- | --- |
| `Starlight-LeicaCamera-5.3-ColorOS17-FINAL-r65.zip` | Final conservative camera package | `f26c583819cfb04cc18b59837e10fce2a86a110d473afdebd759e153665b568b` |
| `Starlight-NativeCamera-Filters-StockAssets-v1.1.0-Persistent-KSU-QA.zip` | Optional, donor-matched persistent legacy video filter assets | `c55c7d2c82f39a98a8e7f5cabdcfb5c808e05cab1ddc0d6efa49cd3dc3119568` |

Main module ID: `starlight_leica53_coloros17`, module version `v5.3-r65`, versionCode `53065`.
The embedded APK is the previously signed and device-installed r60 payload, SHA-256
`a8ed457022fa39e8d3bc3f174384d97a9d353f9124ee7b5a4b334495ddc85fae`.
The module ZIP, signer, alignment and entry checks were validated before release. **The r65 module itself has not yet completed a physical reboot test.** Do not treat the tag as certification of every camera mode.

## Compatibility

- Target: Xiaomi Redmi Note 10 Pro / Pro Max (sweet/sweetin), Snapdragon 732G + Adreno 618, specifically the live ColorOS 17 port reporting `OP611FL1` / `CPH2745_17.0.2.301(EX01)`, Android 17, SELinux Enforcing.
- Requires a compatible rooted KernelSU environment and matching Xiaomi camera vendor stack. This is not a generic Android camera module.
- The main module does not flash or overlay vendor/odm libraries. The optional filter module is a separate systemless camera-configuration asset repair; do not install it on unmatched ROMs.

## Install and rollback

1. Back up your data and keep a proven previous working camera module available before updating.
2. Verify the main ZIP SHA-256, install it through KernelSU and reboot. Allow boot services to finish; then open the camera and verify normal Photo/Video preview.
3. If you need legacy video filters after reboot, install the separate v1.1 filter companion only on the matching vendor. It has host mount/rollback tests, but its persistent boot behavior has not yet been confirmed on-device. It does not replace camera binaries.
4. Test live LUT by selecting Noir B&W at 100%, toggling **Live LUT Preview** ON and OFF. Applying a LUT to a captured photo is a separate control.
5. If camera access regresses, disable the camera module in KernelSU or reinstall a previously verified compatible module and reboot. Do not wipe app data or flash random HAL binaries as a first response.

## Feature status

| Area | Status |
| --- | --- |
| Normal camera access | Recovered after the controlled Dual Video experiments; normal rear preview works on the baseline. Not a guarantee of zero intermittent provider failures. |
| Live custom LUT preview | **User-confirmed working.** Linear-sRGB V1 preview correction; Noir B&W ON/OFF verified with actual renderer counters. |
| Legacy native video filters | **User-confirmed working with a live systemless asset mount.** Companion restores 20 matching original PNG atlases; persistence needs independent reboot QA. |
| Fast photo AI super-resolution | **Output verified:** QuickSRNetSmall Vulkan FP16, 12 MP input to 48 MP output in the measured test. Original retained. |
| AI photo enhancement | Color boost, adaptive contrast, sharpening and denoise controls remain; physical appearance comparison pending. |
| File naming | Original/standard/mode suffix/Starlight prefix controls retained; every naming variant has not been physically checked. |
| Front portrait and beauty | Donor-matched front native mode correction included. User observed likely working, but skipped a controlled visual test. |
| Photo HDR and LOG | Photo HDR controls retained; user observed HDR, actual fusion is not conclusively verified. LOG was reported working. |
| Video HDR | The false-positive capability check was corrected. Genuine 10-bit HDR capture is not advertised by the matched HAL; it is not enabled by forcing a flag. |
| Apply LUT to capture | Single-JPEG photo path included; physical graded capture test pending. An optional post-recording video copy is not live encoder LUT bake. |
| Steady video | Saved video reported clean. **Old-frame flashes in live viewfinder remain unresolved.** |
| Dual Video | **Unsupported on this ROM's current native concurrent path.** Hidden by default; do not force the experimental mode. |
| Recorded video smearing | Earlier symptom reported; not independently reproduced after filter repair. |

The final package excludes r61–r64 diagnostic and unsuccessful anti-flash experiments. It intentionally retains the last conservative signed camera APK rather than pretending native problems are fixed.

See [technical QA and known issues](../reports/leica-r65-qa.md) for reproducible evidence and the next ROM-side repair targets.
