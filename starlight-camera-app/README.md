# Starlight Camera App — Unified Liquid Glass Camera

Home of the new, first-party-feeling **native Android camera application** for the
Xiaomi Redmi Note 10 Pro Max (`sweet` / `sweetin`) running the ColorOS 17 port
over the `sweet` MIUI 14 CamX vendor HAL.

## Direction

This is a fresh start for the camera product. The app is built as a native
Camera2 + GLES3/Vulkan app — **not** a shell around first `com.oplus.camera`.
Target surface:

- Camera2 + CamX HAL on all 5 lenses (wide 108MP, ultrawide, macro, depth,
  front).
- 108 MP vendor super-resolution (`12000x9000`) — **runtime-proven** on camera 0.
- GLES3/Vulkan LUT & Leica pipeline.
- AGSL Liquid Glass UI.
- StarUpscale, Live Stream, and Control API modules.
- Clean integration into ColorOS 17 (launch intents, Gallery thumbnail contract).

## Repository layout

```
starlight-camera-app/
├── README.md            # this file
└── recon/               # deep device/workspace reconnaissance (portable evidence)
    ├── 00_device_env/           # identity, GPU/GLES/Vulkan, display, codecs, root/SELinux
    ├── 01_camera_hal/           # HAL/sensor map, 108MP vendor tags, camera_profile.json
    ├── 02_system_config/        # props, CamX configs, permissions, public libs, KSU modules
    ├── 03_coloros_integration/  # Oplus/Gallery intents, package/privapp surface
    ├── 04_extracted_assets/     # Leica/MIUI LUTs, watermarks, fonts, sounds, manifest
    ├── 05_validation/           # runtime validation plan + results (incl. 108MP probe)
    ├── RECON_REPORT.md          # executive handoff / feasibility / risks
    └── README.md                # recon scope & safety rules
```

## Mission mapping

The `recon/` tree is the deliverable of the deep reconnaissance mission:

| Mission phase | Location here |
|---|---|
| Phase 0 — env/device/workspace audit | `recon/00_device_env/`, `recon/00_workspace_inventory.md` |
| Phase 1 — camera HAL/sensor/vendor tags | `recon/01_camera_hal/` |
| Phase 2 — props/CamX configs/permissions | `recon/02_system_config/` |
| Phase 3 — ColorOS integration surface | `recon/03_coloros_integration/` |
| Phase 4 — reusable Leica/MIUI assets | `recon/04_extracted_assets/` |
| Phase 5 — synthesis & handoff | `recon/RECON_REPORT.md` |

## Status

- Recon complete and ported here from the previous workspace. Key proof points:
  - Camera 0 accepts & captures a real `12000x9000` JPEG (108 MP path works for a
    normal signed app). Evidence: `recon/05_validation/results/hires108-probe/`.
  - Stock Oplus HI-RES = 50 MP (`8192x6144`); the 108 MP stream is separate and
    requires default still-capture template (standard capture keys throw a
    `UnsupportedOperationException` quirk).
- App code has **not** been written yet — this is the reconnaissance baseline.

## Contributing agents

Other agents operate in this repo via `agents/` (see repo-root `AGENTS.md`).
Keep phone operations read-only; never flash/modify the live device.
