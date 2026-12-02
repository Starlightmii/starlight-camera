# Extracted Asset Summary

## Source

- MIUI Camera installed compat22 base APK, version `6.1.000360.0`
  (vc1502307088), pulled to `/tmp/opencode/MiuiCamera-base.apk`.
- SHA-256: `eeb382658502cf62436b2b59ac1dfa64b7195037079ff9cbc0dd1e8a63e06ab0`.
- Extraction root: `04_extracted_assets/`.
- Manifest: `ASSET_MANIFEST.json` (745 files, hashes and categories).
- Oplus assets extracted separately from `OplusCamera.apk`
  (`OPLUS_ASSET_MANIFEST.json`).

## MIUI asset inventory

| Category | Files | Bytes | Notes |
|---|---:|---:|---|
| LUTs | 260 | 30,558,742 | 237 readable images; 23 encrypted/unreadable. |
| Filter previews | 401 | 726,464 | 138 are zero-byte placeholders. |
| Watermarks | 12 | 46,316 | Dual/triple/quad/penta and front/back marks. |
| Sounds | 24 | 197,527 | Default/modern/art/old shutter sets + scanner/delay. |
| Shaders | 13 | 87,084 | GLSL/C sources + `hdrLut.png`. |
| Light effects | 11 | 728,080 | Light-painting/effect assets. |
| Effect guides | 8 | 1,884,840 | Tutorial/preview images. |
| Filters | 1 | 92,753 | Base filter asset. |
| Cloud filters | 2 | 46,542 | Cloud filter metadata/assets. |
| Ambilight | 4 | 9,211 | Ambilight effect assets. |
| Fonts | 1 | 55,520 | `LG1055-Light.ttf`. |
| ICC | 1 | 632 | Color profile. |
| Features | 2 | 4,433 | Feature metadata. |
| Metadata | 3 | 14,022 | Qigsaw, effect, VP info. |
| Vendor assets | 2 | 3,446,860 | Copied `Miui-Light.ttf` + watermark font. |
| **Total** | **745** | **~36.1 MiB** | |

## LUTs

- 255 PNG + 5 JPEG files; 260 total.
- Readable dimensions:
  - 104 x `64x64` RGB — 16³ 3D LUTs.
  - 77 x `512x512` RGB — 64³ 3D LUTs.
  - 42 x `512x512` RGBA — 64³ LUTs with alpha.
  - 8 x `64x64` RGBA — 16³ LUTs with alpha.
  - 5 x JPEG preview images (150–320 px class).
  - 1 file detected as OpenPGP data rather than an image.
- 23 unreadable/encrypted files:
  - 18 `lut_cvstyle_*.png` variants (common, food, human, night, plants,
    sunrise_sunset, fuxi, zizhan).
  - 5 `lut_normal_*.png` variants (blue, bright, dark, dark_high, natural).
- The encrypted files have `data`-style file signatures and no usable image
  header. Do not plan to ship them without the missing key/format.
- 512x512 RGB/RGBA maps to 64³ LUTs; 64x64 maps to 16³. These are directly
  suitable for GLES 3D LUT textures after unpacking; nearest/linear filtering
  and correct color-space handling are required.

## Filter previews

401 webp files, but 138 are zero bytes — likely resource placeholders or
omitted split content. Only 263 are usable previews. The usable names cover
master/video filters such as blackgold, fantasy, summer_day, rome, central,
memory, bbp, color_retention, lost, meet, orange, wind_sing, northern_europe,
image_none, and original_mm. The zero-byte entries must not be used as UI
thumbnails.

## Watermarks

12 WebP assets: `gen2_single/dual/triple/quad/penta`, CC front/back, and
`ic_water_mark_*` variants. Sizes are small (1–10 KiB), suitable for overlay
compositing. The matching vendor font is `watermark_font_2300_3199.dat`
(117 KiB), copied to `vendor_assets/`.

## Fonts and UI assets

- `LG1055-Light.ttf` 55 KiB — MIUI light display font.
- `Miui-Light.ttf` 3.3 MiB — vendor watermark/light font.
- `watermark_font_2300_3199.dat` 117 KiB.
- 24 shutter/UI sounds in five variants: `default`, `modern`, `art`, `old`,
  plus `scanner_success` and shutter-delay sounds.
- 13 shader/source files under `shaders/`, including `fragmentShader.frag`,
  `vertexShader.vert`, `hdrLut.png`, and `shading_script/` GLSL/C sources.
- 11 light-effect assets + 8 effect guide images.

## Oplus assets

- 128 files / 383,780 bytes (~375 KiB).
- 124 shader files (glsl/frag/vert/fs/vs/sh), including `filter_menu.frag`,
  `headline_frag.sh`, postprocess shaders (`gaussianBlur`, `blend`, `blit`,
  `maskblit`, `postprocess0..5`), and 100+ obfuscated `res/*.glsl` shaders.
- 4 fonts: `OnePlusSansText-55Rg.ttf`, `RadomirTinkovGilroy-Medium.otf`,
  `SlateForOnePlus-Bold.ttf`, `nhgoneplustext_regular.ttf`.
- The Oplus shader names are obfuscated; treat them as reference material and
  verify licenses before redistribution.

## Qigsaw feature splits

`metadata/qigsaw_5.0.0.0_2.0.json` lists 8 features. All are
`builtIn=false`, `onDemand=true`, and none are installed:

| Split | Size | MD5 |
|---|---:|---|
| `mimojifu` | 88.3 MiB | `a22e7e36fe831042ab1e1ec0ef9e0a9f` |
| `mimojifu2` | 171.3 MiB | `4ac3a70fff726259a6eabae04e63bd4b` |
| `milive` | 9.8 MiB | `6ba5d53e6da31d8ceae677cea04b59c5` |
| `panorama` | 17.4 MiB | `c0f75ef23b576c587f535fed0b5daa46` |
| `ambilight` | 2.7 MiB | `591badddf26ff89623e646417f98abf9` |
| `vlog2` | 26.3 MiB | `e4d72202ccd6d025da03ad17b5c569ef` |
| `clone` | 71.5 MiB | `4046e8a1d38d6731e3ebafb11d93ee6f` |
| `movielens` | 121.5 MiB | `4eb3620e15ffe732cac290f4448eea14` |

The JSON contains Xiaomi CDN URLs for each split. These are proprietary
on-demand plugins; they cannot be treated as bundled assets and are not needed
for a first-party camera.

## Reuse guidance

1. Ship only assets with clear redistribution rights. MIUI/Oplus LUTs,
   watermarks, fonts, and shaders are proprietary; confirm licensing before
   including them in a public APK.
2. Exclude the 23 encrypted LUTs and 138 zero-byte previews from the first
   catalog.
3. Convert 64³ LUTs to a 512x512 RGB/RGBA 3D texture; 16³ LUTs to 64x64.
   Validate color space and alpha semantics against the source assets.
4. Treat Oplus obfuscated shaders and MIUI `shading_script` sources as
   references for effect design, not drop-in production code.
5. Keep `Miui-Light.ttf` and `watermark_font_2300_3199.dat` only if the
   watermark feature is intentionally reproduced and licensed.

## Open items

- Decryption key/format for the 23 encrypted LUTs.
- Why 138 previews are zero-byte; determine whether runtime/cloud assets
  replace them.
- Redistribution terms for MIUI/Oplus assets and fonts.
- Whether Oplus `res/*.glsl` files are AGSL, GLSL ES, or a custom shader
  container; only the readable shader stages were extracted.
