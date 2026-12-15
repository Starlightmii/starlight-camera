# Starlight Leica Camera v5.3 r10 — Ultra HD lattice + upscale/viewfinder fix report

**Date:** 2026-12-15 · **Device:** OnePlus CPH2573 (ColorOS 17 / Android 17), ported Xiaomi
MiuiCamera (`com.android.camera`) · **Build:** `MiuiCamera-patched-r10b.apk`
SHA-256 `a71ccb97a0dfa9f7fc7ba4e72bbbfdbb7106c4255abd919cf140da2efa08171c`

## Defects

1. **Green band/strip (Ultra HD)** — bottom ~213 rows + left 98 columns chroma-corrupted
   in 4000×3000 output. Cause: truncated chroma plane after the MiFilter node (vendor
   dump is clean; JPEG chroma differs by ~77 in Cb). Fixed by structural repair
   (rebuild band/strip from healthy neighbours, q97 rewrite with verbatim APP1
   transplant). Verified: stock greenfrac 0.0938 → 0.0.
2. **Wavy faded layer (our bug, earlier builds)** — PWM comb pass with a wrong model
   painted streaks/haze. Fixed by disabling it in Ultra HD.
3. **Diagonal line lattice (Ultra HD)** — 36 ridges, period 83.33 rows, slope −1/48
   (phase = f(x+48y) mod 4000), amplitude linear in luma (+48 @20 → −34 @200): rows
   blended ~46% toward mid-grey after the clean HAL buffer dump (MiFilter *output*
   is the prime suspect; it dumps its input but never its output). Diagonal geometry
   rules out row-chunk/parallel splits. Fixed in-app (`StarlightBandRepair.latticePass`):
   gated median pull (dy −2..+1, deadband 4, two-sided, chroma untouched), plus a
   >64-span edge guard and a dark-frame path fix (lattice was unreachable when the
   band detector missed on dark frames). Device-verified: residual 8.6 → −0.14 luma,
   worst flat tile ≤0.77 (JPEG DC step = 2). The fix is **not retroactive**.
4. **Upscale apparently does nothing** — logged `sharpen=1.0` was fiction (applied
   clarity capped 0.35, threshold 10, clamp ±34); "2×" was silently 1.414× (24 MP
   cap); no colour-space handling (measured cast shift); `datetaken=now` mis-sorted
   copies; EXIF dimension tags missing. Fixed: caps/threshold/clamp raised, GPU CAS
   shader strengthened, 40 MP tier (~1.83× effective → 5477×7303), q100, forced sRGB
   decode, EXIF capture time + true output dims/ColorSpace. Measured: gradient
   sharpness 0.95× → **1.20×**, colour exact (float64 Δ≤0.04). Note: upscaled output
   is a **separate** `Upscaled_*` file (`replace=false` default); judge at 100% crop.
5. **Viewfinder looks better than saved photos** — preview GL is passthrough by
   default; the gap is HAL preview-vs-still tuning + P3 display + downscale masking.
   App-side contributors fixed: preview shader OETF mismatch (BT.709-out → sRGB),
   AI-scene filter gate removal at save (`getEffectForSaving`). Diagnostic verdict:
   with a Leica look selected the GL capture route *dispatches* (`filterId=327713`,
   `glFlag=1`) but output bytes stay vendor-identical ⇒ silent downstream fallback
   in the native GL render on this HAL. In-place LUT-at-save pass designed, deferred.

## Verification highlights (device dd89fda1)

- Ultra HD: `lattice fit n=3734 hit=64%`, 359,165 px fixed, band repair intact.
- Photo upscale: GPU Catmull-Rom+CAS, 5477×7303, q100, ~3.5 s, no OOM/crash.
- FFT notch evaluated against clean NV12 ground truth and **rejected** (7.47 vs
  median −0.21 luma residual): the blend is content-modulated, not additive-periodic.
- Display-moiré simulation: repaired files clean at 1440/1080 px under all resamplers;
  pre-fix files still show fit-to-screen lines (expected — not retroactive).
- Gaussian clarity kernel tried and reverted same-day (weights summed 24/16);
  verified cross kernel retained.

## Release files

| File | Bytes | SHA-256 |
|---|---|---|
| `MiuiCamera-patched-r10b.apk` | 402,580,044 | `a71ccb97a0dfa9f7fc7ba4e72bbbfdbb7106c4255abd919cf140da2efa08171c` |
| `Starlight-LeicaCamera-5.3-ColorOS17-KSU-r10.zip` | 233,434,415 | `2f77043f5aaabf11cfac2b2711edbc1ecdcdbaf1e01698774b3f758f8f411d4c` |
| `Starlight-LeicaCamera-5.3-ColorOS17-Recovery-r10.zip` | 402,628,777 | `6c204ce9ce5c835eb8054e73f49ba5114a825213ff687e9dc7dfae6a53980c52` |

Contained-APK hash verified inside both zips. Master append-only stage log:
`reports/cam-version-fix-report.md` (leica-cam-work tree).

## Deferred / known limits

- True 12000×9000 (108 MP) remains vendor-blocked (no QCFA/remosaic entry in this HAL).
- In-place LUT-at-save pass (Fix 1b) and noise-gated denoise-before-upscale: designed,
  not shipped (need filtered-night samples + larger risk budget).
- Sub-luma (±0.5) flat-area waves are the JPEG re-quantization floor of any
  pixel-domain repair; not removable through this HAL.

## Smali lessons recorded

- Assembler exits 0 on errors — always hash-compare dex before/after assembly.
- `invoke-static`/`move`/`add-int/2addr` encode only v0–v15 (35c/12x); use
  `/range`, `move/from16`, 23x forms for high registers.
- Float32 means over 40 Mpx lie; verify colour with float64.
