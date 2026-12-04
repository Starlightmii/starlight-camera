# MiuiCamera v6.4 — Missing Modes Root‑Cause Report

**Device:** Redmi Note 10 Pro Max (sweet/sweetin) · ColorOS 17 · KernelSU‑Next (ksud 3.0.0) · SELinux Enforcing
**Module:** Starlight Leica v6.4 (r9) — `starlight_leica64_coloros17`
**Date:** 2026‑12‑04

## 1. Symptom
Camera launches and is stable, but the mode selector shows only **Photo, Portrait, Pro, Time‑lapse, Video**. All other stock modes (Night, Pro Video, Slow/Fast Motion, Panorama, Document, Fun, Clone, Street, Cinematic, Moon, Dolly Zoom, etc.) are missing.

## 2. What we already verified
- Mounting `/system/etc/device_features/{OP595DL1,ossi,sweet,sweetin}.xml` works on this kernel (overlayfs lowerdir‑only) and the files are present/readable at `/system/etc/device_features/sweetin.xml` (3977 B).
- `/system/etc/permissions/privapp-permissions-com.android.camera.xml` is also exposed by the same overlay.
- No SELinux `avc:` denials and no mount errors.
- Even after remounting and restarting the camera process, the same 5 modes remain.

## 3. Root cause (with decompiled evidence)
The mode list is built by `com.android.camera.module.entry` loader (`classes9.dex` → `p006c1/a.java`). It reflects **47 candidate module‑entry classes** and inserts only those whose `support()` returns `true`. The log `MCAM_FeatureLoader: Build In Entries is NOT ready` is a one‑time cache‑miss message, not an error.

Every missing mode’s `support()` returns `false` because it calls a **device‑feature accessor on the obfuscated `w7.b...e` object**. That object is populated from MIUI device features (normally MIUI’s `miui.util.FeatureParser`, reading `/system/etc/device_features/<product>.xml`). On ColorOS that MIUI source is absent/uninitialized, so the accessors return `false`/`0`.

Examples:

| Mode | `support()` gate |
|------|------------------|
| Night | `w7.b.b.a.e.k6()` — annotation key `isSupportedSuperNightScene` |
| Pro Video | `w7.b.b.a.A1()` → `e.Z7() && e.a8()` |
| Slow Motion | `w7.b.b.a.K1()` |
| Fast Motion | `w7.b.b.a.e.c4()` |
| Fun | `w7.b.b.a.e.n1() == 0` |
| Document | `w7.b.b.a.h0()` |
| Panorama | `w7.b.b.a.e.i6()` |
| Street | `w7.b.b.a.e.l3()` |
| Cinematic | `w7.b.b.a.e.a2()` |
| Moon | `w7.b.b.a.e.F5()` |
| Clone | `w7.b.b.a.e.M3()` |
| Dolly Zoom | `w7.b.b.a.e.T3()` |
| Polaroid | `w7.b.b.a.I0()` |
| Wide Selfie | `w7.b.b.a.S0()` |
| Ambilight | `w7.b.b.a.J1()` |
| AI Watermark | `w7.b.b.a.i1()` |
| Vlog/More | `w7.b.b.a.o0()` |
| Pro Rec | `w7.b.b.a.z1()` |
| Cinemaster | `w7.b.b.a.e.Y1() && !e.z1()` |
| Slow Shutter | `w7.b.b.a.e.x5()` |
| Dream | `w7.b.b.a.e.a5()` |
| Time Freeze | `w7.b.b.a.e.K5()` |
| Long Exposure | `w7.b.b.a.t1()` |

Photo (`CaptureModuleEntry`) and Video (`VideoModuleEntry`) return `true` unconditionally; that is why they always show.

**Key point:** The app’s own compatibility shim `StarlightFeatureCompat` does **not** feed the module gate. It only checks file existence (`getDeviceFeaturesStatus()`, `resolveDeviceFeaturesPath()`) and handles camera‑ID probing/vendor‑tag fallbacks. It never populates the `w7.b...e` feature object that `support()` consults, so mounting the XML files alone cannot restore the modes.

## 4. Additional contributing factor
The package is still installed as a plain `/data/app` app (no SYSTEM/PRIVILEGED flags), so signature‑level camera permissions (`SYSTEM_CAMERA`, `WRITE_MEDIA_STORAGE`, `INTERACT_ACROSS_USERS_FULL`) are denied. This affects HAL behavior but is separate from the mode‑gate logic above. The system/priv‑app mount is still recommended.

## 5. Suggested fixes (for Google AI Studio)
1. **Provide the MIUI device‑feature API** the gate expects: either port a minimal `miui.util.FeatureParser` (or stub) that reads `/system/etc/device_features/*.xml` and returns the correct booleans/ints, or **patch the app’s feature accessors** (`w7.b...e.*()`) to return the constants needed for sweet/sweetin.
2. **Short‑circuit the mode gates** by device identity (`ro.product.device` = sweet/sweetin) instead of FeatureParser.
3. Keep the fix to mount the package as **system/priv‑app** so both the mode gate’s prerequisites and the privileged camera permissions are satisfied.

## 6. Next step I can run
Locate the `e.h()` factory and enumerate, for each desired mode, the exact feature booleans/ints required, then produce a concrete patch list (e.g. `isSupportedSuperNightScene`, `Z7`, `a8`, `K1`, `c4`, `n1`, `h0`, …) for the AI Studio fix.
