# Starlight Camera Recon

Read-only reconnaissance workspace for the new first-party Starlight Camera:
Camera2/CamX + GLES3/Vulkan LUT pipeline + AGSL Liquid Glass UI, 108 MP and
all five sensors, StarUpscale, Live Stream, and Control API on ColorOS 17
(`sweet` / `sweetin`).

**No app code. No phone modifications. No reboots.**

## Status

Phases 0–4 are complete, Phase 5 synthesis is written, and the read-only
runtime baseline has been captured. Start with [`RECON_REPORT.md`](RECON_REPORT.md),
then the per-phase summaries:

- [`00_workspace_inventory.md`](00_workspace_inventory.md)
- [`01_camera_hal/CAMERA_HAL_SUMMARY.md`](01_camera_hal/CAMERA_HAL_SUMMARY.md)
- [`02_system_config/SYSTEM_CONFIG_SUMMARY.md`](02_system_config/SYSTEM_CONFIG_SUMMARY.md)
- [`03_coloros_integration/COLOROS_INTEGRATION_SUMMARY.md`](03_coloros_integration/COLOROS_INTEGRATION_SUMMARY.md)
- [`03_coloros_integration/OPLUS_CONFIG_HIGHLIGHTS.md`](03_coloros_integration/OPLUS_CONFIG_HIGHLIGHTS.md)
- [`04_extracted_assets/ASSET_SUMMARY.md`](04_extracted_assets/ASSET_SUMMARY.md)

Static analysis shows the stock Oplus high-resolution path and engineer camera
are configured for 50 MP (`8192x6144`), not 108 MP. Runtime baseline confirms
Photo mode uses the normal 12 MP path on camera 0, HI-RES mode shows `50 MP` and
configures an accepted `8192x6144` JPEG BLOB stream, MIUI camera opens hidden
camera 6, and explicit Gallery2 review works. The approved Camera2 probe
captured a real 12000x9000 JPEG from camera 0 (108 MP path proven); remaining
work is secure-review behavior. No app code has been written.

## Layout

| Folder | Contents |
|---|---|
| `00_device_env/` | Device identity, GPU/GLES/Vulkan, display, codec, SELinux, KernelSU. `DEVICE_GATE.md` records capture status and validation order. |
| `01_camera_hal/` | `dumpsys media.camera` raw dump, parser, `camera_profile.json`, vendor tags, HAL services. |
| `02_system_config/` | Props, prop-length checks, `/vendor/etc/camera`, permissions, public libraries, KSU module inventory. |
| `03_coloros_integration/` | Stock Oplus camera package, launch intents, privileged permissions, Gallery contract. |
| `04_extracted_assets/` | Reusable Leica/MIUI LUTs, watermarks, fonts, shutter sounds, split inventory, `ASSET_MANIFEST.json`. |
| `05_validation/` | Runtime validation plan; results go under `05_validation/results/`. |
| `RECON_REPORT.md` | Final executive handoff report with feasibility, risks, and validation plan. |

## Safety rules

- Never run `adb reboot`, `pm uninstall`, `rm`, `mv`, or remount system/vendor.
- Never modify `/data/adb/modules` or any protected partition.
- Use `su -c` only for read-only inspection/copying into
  `/data/local/tmp/starlight_recon_tmp`.
- No unbounded `logcat`; always use `-d` or `-t`.
- Do not modify stock `com.oplus.camera`.

## Resume validation

1. Reconnect USB and authorize the RSA prompt.
2. Confirm `adb devices -l` shows `dd89fda1` as `device`.
3. If adb is empty while `lsusb` shows `18d1:4e11`, run
   `adb kill-server; adb start-server`.
4. The stock 50 MP HI-RES baseline and the 12000x9000 vendor-SR probe are done
   (evidence under `05_validation/results/hires108-probe/`); probe APK has been
   uninstalled. Do not modify protected partitions.
5. Then validate public 8 vs hidden 6 and Gallery review/secure behavior.
6. Do not reboot or enable the disabled KSU module without explicit approval.
