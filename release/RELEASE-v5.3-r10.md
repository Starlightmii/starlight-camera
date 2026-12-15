## 📷 Starlight Leica Camera v5.3 r10 (ColorOS 17 / sweetin)

Xiaomi MiuiCamera Leica port for Redmi Note 10 Pro Max on ColorOS 17, with the
Ultra HD lattice/band repairs and a strengthened Photo upscale. Device-verified
2026-12-15.

### ⬇️ Downloads
| File | What it is |
|---|---|
| [Starlight-LeicaCamera-5.3-ColorOS17-KSU-r10.zip](https://github.com/Starlightmii/starlight-camera/releases/download/leica-v5.3-r10/Starlight-LeicaCamera-5.3-ColorOS17-KSU-r10.zip) | KernelSU module (233 MB) |
| [Starlight-LeicaCamera-5.3-ColorOS17-Recovery-r10.zip](https://github.com/Starlightmii/starlight-camera/releases/download/leica-v5.3-r10/Starlight-LeicaCamera-5.3-ColorOS17-Recovery-r10.zip) | Recovery-flashable zip (403 MB) |
| [MiuiCamera-patched-r10b.apk](https://github.com/Starlightmii/starlight-camera/releases/download/leica-v5.3-r10/MiuiCamera-patched-r10b.apk) | Patched camera APK (direct install) |

### 🔑 Verified SHA-256
```
a71ccb97a0dfa9f7fc7ba4e72bbbfdbb7106c4255abd919cf140da2efa08171c  MiuiCamera-patched-r10b.apk
2f77043f5aaabf11cfac2b2711edbc1ecdcdbaf1e01698774b3f758f8f411d4c  Starlight-LeicaCamera-5.3-ColorOS17-KSU-r10.zip
6c204ce9ce5c835eb8054e73f49ba5114a825213ff687e9dc7dfae6a53980c52  Starlight-LeicaCamera-5.3-ColorOS17-Recovery-r10.zip
```

### ✨ What's fixed in r10
- **Ultra HD line lattice removed** (diagonal 83-row grid, dark-frame path included) —
  residual −0.14 luma on device, down from +8.6.
- **Green bottom band / left strip repaired** in Ultra HD output.
- **Photo upscale actually sharpens now**: 5477×7303 (~1.83×), GPU bicubic + CAS +
  clarity (measured gradient energy 1.20× vs original), colours preserved exactly,
  correct EXIF dimensions and gallery `datetaken`.
- **Preview colour fixed** (matched sRGB OETF pair), rewrite quality q97.

### ⚠️ Notes
- Upscaled photos are separate `Upscaled_*` files next to the originals (by design);
  judge them at 100% crop.
- True 12000×9000 (108 MP) is not reachable through this HAL — Ultra HD delivers a
  clean 4000×3000.
- Full report: `reports/2026-12-15-leica-v53-r10-lattice-upscale-report.md`.
