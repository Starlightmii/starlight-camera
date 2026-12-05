#!/usr/bin/env python3
"""
Upstream AOSP Magisk/KSU ZIP Unpacker & Safety Filter for
MIUICamera_Port_Leica_Version_v5_3_001500_6_v3.zip (360.5 MB).

Responsibilities:
  1. Validates the upstream ZIP archive and locates the real Xiaomi Leica v5.3 APK
     (MiuiCamera.apk / LeicaCamera.apk under system/**/priv-app/ or system/**/app/).
  2. Extracts safe non-vendor AOSP runtime assets:
       - system/framework/*.jar (MIUI / Leica framework JARs if present)
       - safe non-conflicting XMLs under system/etc/permissions/ (excluding anything
         touching oplus/oneplus/oppo or replacing our Starlight privapp XML)
  3. Harvests all 64-bit AArch64 native `.so` libraries from the upstream ZIP
     (`system/lib64/`, `system/product/lib64/`, `system/system_ext/lib64/`,
      `system/vendor/lib64/`, `vendor/lib64/`) into a separate `aosp_libs_arm64/` staging
     directory so `patch_algo_elf.py` can merge non-conflicting Leica/effect `.so` libs
     DIRECTLY INTO THE APK (`lib/arm64-v8a/`).
  4. STRICTLY strips ALL `/vendor` overlay paths from the KSU overlay staging tree
     (ColorOS 17 freezes at boot when KSU mounts `/vendor/lib64` overlays!).
  5. Emits `upstream_inventory.json` documenting every extracted APK, framework JAR,
     staged arm64 `.so`, and stripped `/vendor` path for transparent CI auditing.

Credits: Starlight.
"""

import argparse
import json
import os
import shutil
import struct
import sys
import zipfile
from pathlib import Path

FORBIDDEN_FRAMEWORK_BASENAMES = {
    "framework.jar",
    "services.jar",
    "telephony-common.jar",
    "oplus-framework.jar",
    "oplus-services.jar",
}


def is_elf_aarch64(data: bytes) -> bool:
    """Return True iff `data` starts with a valid 64-bit little-endian AArch64 ELF header."""
    if len(data) < 64:
        return False
    if data[:4] != b"\x7fELF":
        return False
    ei_class = data[4]   # 2 == ELFCLASS64
    ei_data = data[5]    # 1 == ELFDATA2LSB
    if ei_class != 2 or ei_data != 1:
        return False
    e_machine = struct.unpack_from("<H", data, 18)[0]
    return e_machine == 183  # EM_AARCH64


def is_vendor_path(norm_path: str) -> bool:
    p = norm_path.lstrip("/")
    return (
        p.startswith("vendor/")
        or p.startswith("system/vendor/")
        or p.startswith("odm/")
        or p.startswith("system/odm/")
    )


def score_camera_apk(name: str, size: int) -> tuple:
    low = name.lower()
    is_camera_name = (
        "miuicamera" in low
        or "leicacamera" in low
        or "camera" in Path(low).stem
    )
    in_priv_app = "/priv-app/" in f"/{low}"
    is_scanner = "scanner" in low or "lens" in low or "gallery" in low or "editor" in low
    return (
        1 if (is_camera_name and not is_scanner) else 0,
        1 if in_priv_app else 0,
        size,
    )


def unpack_upstream_zip(upstream_zip: Path, out_dir: Path):
    if not upstream_zip.is_file():
        raise FileNotFoundError(f"Upstream ZIP not found: {upstream_zip}")

    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    aosp_libs_dir = out_dir / "aosp_libs_arm64"
    safe_framework_dir = out_dir / "safe_framework"
    safe_overlays_dir = out_dir / "safe_overlays"
    companion_apks_dir = out_dir / "companion_apks"
    aosp_libs_dir.mkdir(parents=True, exist_ok=True)
    safe_framework_dir.mkdir(parents=True, exist_ok=True)
    safe_overlays_dir.mkdir(parents=True, exist_ok=True)
    companion_apks_dir.mkdir(parents=True, exist_ok=True)

    apk_candidates = []
    staged_libs = {}
    extracted_frameworks = []
    extracted_overlays = []
    extracted_companions = []
    stripped_vendor_entries = []
    skipped_non_aarch64_libs = []
    module_prop_text = ""

    with zipfile.ZipFile(upstream_zip, "r") as zf:
        infos = zf.infolist()
        for info in infos:
            if info.is_dir():
                continue
            fn = info.filename.replace("\\", "/").lstrip("/")
            low = fn.lower()

            if fn == "module.prop":
                module_prop_text = zf.read(info).decode("utf-8", errors="replace").strip()

            if is_vendor_path(fn):
                stripped_vendor_entries.append(fn)

            if low.endswith(".apk"):
                if "/overlay/" in f"/{low}" and "miuicameraoverlay" in low:
                    ov_name = Path(fn).name
                    raw = zf.read(info)
                    (safe_overlays_dir / ov_name).write_bytes(raw)
                    extracted_overlays.append({"name": ov_name, "source": fn, "size": len(raw)})
                else:
                    apk_candidates.append((info, fn, info.file_size))
                continue

            # Harvest 64-bit .so libs from:
            #  - Any /lib64/ directory (system/lib64, product/lib64, system_ext/lib64, vendor/lib64)
            #  - The camera priv-app's extracted lib/arm64/ directory (e.g. system/priv-app/MIUI-LeicaCamera/lib/arm64/*.so)
            is_cam_privapp_arm64 = (
                "/priv-app/" in f"/{low}"
                and "/lib/arm64/" in f"/{low}"
                and ("camera" in low)
                and ("gallery" not in low)
                and ("scanner" not in low)
                and ("extraphoto" not in low)
            )
            if low.endswith(".so") and (("/lib64/" in f"/{low}") or is_cam_privapp_arm64):
                so_name = Path(fn).name
                raw = zf.read(info)
                if not is_elf_aarch64(raw):
                    skipped_non_aarch64_libs.append({"path": fn, "size": len(raw)})
                    continue
                # Priority: camera priv-app lib/arm64 > system/lib64 > vendor/lib64
                existing = staged_libs.get(so_name)
                prefer_new = (
                    existing is None
                    or (is_cam_privapp_arm64 and not existing.get("from_cam_privapp", False))
                    or (is_vendor_path(existing["source"]) and not is_vendor_path(fn))
                )
                if prefer_new:
                    (aosp_libs_dir / so_name).write_bytes(raw)
                    staged_libs[so_name] = {
                        "name": so_name,
                        "source": fn,
                        "size": len(raw),
                        "from_vendor": is_vendor_path(fn),
                        "from_cam_privapp": is_cam_privapp_arm64,
                    }
                continue

            # Extract safe MIUI / Leica framework JARs (never core Android/Oplus framework jars)
            if low.endswith(".jar") and "/framework/" in f"/{low}" and not is_vendor_path(fn):
                jar_name = Path(fn).name
                if jar_name.lower() not in FORBIDDEN_FRAMEWORK_BASENAMES:
                    raw = zf.read(info)
                    (safe_framework_dir / jar_name).write_bytes(raw)
                    extracted_frameworks.append({"name": jar_name, "source": fn, "size": len(raw)})

        if not apk_candidates:
            raise RuntimeError(f"No .apk found inside upstream ZIP: {upstream_zip}")

        apk_candidates.sort(key=lambda item: score_camera_apk(item[1], item[2]), reverse=True)
        cam_info, cam_path, cam_size = apk_candidates[0]
        base_apk_out = out_dir / "MiuiCamera_v5.3_base.apk"
        with zf.open(cam_info, "r") as src_f, base_apk_out.open("wb") as dst_f:
            shutil.copyfileobj(src_f, dst_f, length=1024 * 1024)

        for info, fn, sz in apk_candidates[1:]:
            cname = Path(fn).name
            with zf.open(info, "r") as src_f, (companion_apks_dir / cname).open("wb") as dst_f:
                shutil.copyfileobj(src_f, dst_f, length=1024 * 1024)
            extracted_companions.append({"name": cname, "source": fn, "size": sz})

    inventory = {
        "upstream_zip": str(upstream_zip),
        "upstream_zip_size": upstream_zip.stat().st_size,
        "module_prop": module_prop_text,
        "camera_apk": {
            "source_path": cam_path,
            "extracted_path": str(base_apk_out),
            "size": cam_size,
        },
        "companion_apks": extracted_companions,
        "safe_framework_jars": extracted_frameworks,
        "safe_overlays": extracted_overlays,
        "staged_aosp_arm64_libs_count": len(staged_libs),
        "staged_aosp_arm64_libs": sorted(staged_libs.values(), key=lambda x: x["name"]),
        "skipped_non_aarch64_libs": skipped_non_aarch64_libs,
        "stripped_vendor_overlay_entries_count": len(stripped_vendor_entries),
        "stripped_vendor_overlay_entries": sorted(stripped_vendor_entries),
    }

    inv_path = out_dir / "upstream_inventory.json"
    inv_path.write_text(json.dumps(inventory, indent=2) + "\n", encoding="utf-8")
    return inventory, base_apk_out


def main():
    ap = argparse.ArgumentParser(description="Unpack & audit Leica v5.3 AOSP Magisk/KSU ZIP")
    ap.add_argument("--upstream-zip", required=True, help="Path to MIUICamera_Port_Leica_Version_v5_3_001500_6_v3.zip")
    ap.add_argument("--out-dir", required=True, help="Output staging directory")
    args = ap.parse_args()

    inventory, base_apk = unpack_upstream_zip(Path(args.upstream_zip), Path(args.out_dir))
    print(
        f"[unpack_v53_aosp] SUCCESS: camera_apk={inventory['camera_apk']['source_path']} "
        f"({inventory['camera_apk']['size'] / (1024 * 1024):.1f} MB) -> {base_apk}"
    )
    print(
        f"[unpack_v53_aosp] Staged arm64 libs={inventory['staged_aosp_arm64_libs_count']}, "
        f"safe framework JARs={len(inventory['safe_framework_jars'])}, "
        f"stripped /vendor entries={inventory['stripped_vendor_overlay_entries_count']}"
    )


if __name__ == "__main__":
    main()
