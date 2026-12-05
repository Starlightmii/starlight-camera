#!/usr/bin/env python3
"""
In-APK Native Library Merger & Safe ELF String Redirector for
Starlight Leica Camera v5.3 AOSP (ColorOS 17 · sweet / sweetin).

Why this exists:
  ColorOS 17 freezes on boot if a KernelSU module overlays `/vendor/lib64`, while
  `libcamera_algoup_jni.xiaomi.so` hardcodes `dlopen("/vendor/lib64/libmialgoengine.so")`.

What this script does cleanly with ZERO `/vendor` overlay:
  1. Merges native 64-bit AArch64 `.so` libraries from three tiers into `--out-dir`:
       - Tier A (highest priority for Xiaomi V14 algo engine): `--sweet-libs-dir`
         (`libmialgoengine.so`, `lib_sr_models.so`, `libsdk_sr.so`, `librelight_only.so`,
          `libbeauty_face_interface.so`, `libmialgo_ie_capture.so`,
          `libmiai_portraitsupernight.so`, `libgui_shim_miuicamera.so`,
          `libmicampostproc_client.so`, `libcamera_algoup_jni.xiaomi.so`,
          `libcamera_mianode_jni.xiaomi.so`)
       - Tier B: existing `lib/arm64-v8a/*.so` inside `--base-apk`
       - Tier C: non-conflicting Leica/effect arm64 `.so` libs from `--aosp-libs-dir`
         (unpacked from the 360.5 MB AOSP ZIP)
  2. Strictly validates every `.so` is a real 64-bit little-endian AArch64 ELF binary
     (rejects Git LFS text pointers, truncated files, or 32-bit ARMv7 libs).
  3. Performs equal-length in-place ELF `.rodata` string redirection inside every staged
     `.so` (especially `libcamera_algoup_jni.xiaomi.so` and `libcamera_mianode_jni.xiaomi.so`):
       `/vendor/lib64/libmialgoengine.so\0`        -> `libmialgoengine.so\0` + zero-padding
       `/system/vendor/lib64/libmialgoengine.so\0` -> `libmialgoengine.so\0` + zero-padding
       `/odm/lib64/libmialgoengine.so\0`           -> `libmialgoengine.so\0` + zero-padding
       `/vendor/lib64/libmicampostproc_client.so\0`-> `libmicampostproc_client.so\0` + zero-padding
     Because every replacement preserves exact byte length, ELF section headers, `PT_LOAD`
     segments, and page offsets remain 100% untouched!
  4. Emits `elf_patch_report.json` auditing every staged library and redirected ELF path.

Credits: Starlight.
"""

import argparse
import json
import shutil
import struct
import sys
import zipfile
from pathlib import Path

SWEET_PRIORITY_LIBS = {
    "libmialgoengine.so",
    "lib_sr_models.so",
    "libsdk_sr.so",
    "librelight_only.so",
    "libbeauty_face_interface.so",
    "libmialgo_ie_capture.so",
    "libmiai_portraitsupernight.so",
    "libgui_shim_miuicamera.so",
    "libmicampostproc_client.so",
    "libcamera_algoup_jni.xiaomi.so",
    "libcamera_mianode_jni.xiaomi.so",
}

CORE_SWEET_ALGO_SET = (
    "libmialgoengine.so",
    "lib_sr_models.so",
    "libsdk_sr.so",
    "librelight_only.so",
    "libbeauty_face_interface.so",
    "libmialgo_ie_capture.so",
    "libmiai_portraitsupernight.so",
)

# Exact-length NUL-terminated ELF path redirects (never shifts any section or offset!)
ELF_PATH_REDIRECTS = (
    (b"/system/vendor/lib64/libmialgoengine.so\x00", b"libmialgoengine.so\x00"),
    (b"/vendor/lib64/libmialgoengine.so\x00", b"libmialgoengine.so\x00"),
    (b"/odm/lib64/libmialgoengine.so\x00", b"libmialgoengine.so\x00"),
    (b"/system/vendor/lib64/libmicampostproc_client.so\x00", b"libmicampostproc_client.so\x00"),
    (b"/system/lib64/libmicampostproc_client.so\x00", b"libmicampostproc_client.so\x00"),
    (b"/vendor/lib64/libmicampostproc_client.so\x00", b"libmicampostproc_client.so\x00"),
    (b"/vendor/lib64/libmialgo_ie_capture.so\x00", b"libmialgo_ie_capture.so\x00"),
    (b"/vendor/lib64/libmiai_portraitsupernight.so\x00", b"libmiai_portraitsupernight.so\x00"),
    (b"/vendor/lib64/libVDClearShot.so\x00", b"libVDClearShot.so\x00"),
    (b"/vendor/lib64/libVDDualCameraClearShot.so\x00", b"libVDDualCameraClearShot.so\x00"),
)

# Never bundle core Android Bionic/system/HAL binder libraries that would clash with ColorOS 17's linker
FORBIDDEN_SYSTEM_LIBS = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libz.so",
    "libandroid.so",
    "libbinder.so",
    "libbinder_ndk.so",
    "libutils.so",
    "libcutils.so",
    "libhidlbase.so",
    "libhardware.so",
    "libEGL.so",
    "libGLESv2.so",
    "libGLESv3.so",
    "libvulkan.so",
    "libnativewindow.so",
    "libui.so",
    "libgui.so",
    "libcamera_client.so",
    "libcamera_metadata.so",
}


def is_valid_aarch64_elf(data: bytes) -> bool:
    if len(data) < 64:
        return False
    if data[:4] != b"\x7fELF":
        return False
    if data[4] != 2 or data[5] != 1:  # ELF64 + little-endian
        return False
    e_machine = struct.unpack_from("<H", data, 18)[0]
    return e_machine == 183  # EM_AARCH64


def redirect_elf_paths_in_place(data: bytes):
    """
    Replace hardcoded `/vendor/lib64/...` NUL-terminated ASCII strings with equal-length
    zero-padded bare SONAME strings so Android's linker resolves them inside the APK's
    `lib/arm64-v8a/` namespace.
    """
    buf = bytearray(data)
    replacements = []
    for old_b, new_b in ELF_PATH_REDIRECTS:
        assert len(new_b) <= len(old_b), f"Replacement longer than original: {new_b!r} > {old_b!r}"
        padded = new_b + (b"\x00" * (len(old_b) - len(new_b)))
        start = 0
        while True:
            idx = buf.find(old_b, start)
            if idx == -1:
                break
            buf[idx : idx + len(old_b)] = padded
            replacements.append(
                {
                    "offset": idx,
                    "from": old_b.rstrip(b"\x00").decode("ascii", errors="replace"),
                    "to": new_b.rstrip(b"\x00").decode("ascii", errors="replace"),
                }
            )
            start = idx + len(old_b)
    return bytes(buf), replacements


def merge_and_patch_libs(
    out_dir: Path,
    base_apk: Path = None,
    sweet_libs_dir: Path = None,
    aosp_libs_dir: Path = None,
    require_algo_engine: bool = False,
):
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    staged = {}  # so_name -> {"data": bytes, "source": str}
    rejected = []

    def consider(so_name: str, raw: bytes, source: str, force: bool = False):
        if so_name in FORBIDDEN_SYSTEM_LIBS:
            rejected.append({"name": so_name, "source": source, "reason": "forbidden_system_lib"})
            return
        if not is_valid_aarch64_elf(raw):
            rejected.append({"name": so_name, "source": source, "reason": "invalid_or_non_aarch64_elf", "size": len(raw)})
            return
        if force or so_name not in staged:
            staged[so_name] = {"data": raw, "source": source}

    # 1. Existing APK lib/arm64-v8a/*.so (baseline)
    if base_apk and base_apk.is_file():
        with zipfile.ZipFile(base_apk, "r") as zf:
            for info in zf.infolist():
                fn = info.filename
                if fn.startswith("lib/arm64-v8a/") and fn.endswith(".so"):
                    so_name = Path(fn).name
                    consider(so_name, zf.read(info), f"base_apk:{fn}", force=False)

    # 2. Non-conflicting Leica/effect arm64 libs from 360.5 MB AOSP ZIP
    if aosp_libs_dir and aosp_libs_dir.is_dir():
        for p in sorted(aosp_libs_dir.glob("*.so")):
            consider(p.name, p.read_bytes(), f"aosp_zip:{p.name}", force=False)

    # 3. Sweet V14 vendor algo libs (highest priority for Xiaomi V14 algo engine + JNI/shims!)
    if sweet_libs_dir and sweet_libs_dir.is_dir():
        for p in sorted(sweet_libs_dir.glob("*.so")):
            force = p.name in SWEET_PRIORITY_LIBS or p.name not in staged
            consider(p.name, p.read_bytes(), f"sweet_v14:{p.name}", force=force)

    elf_patches = []
    lib_records = []
    for so_name in sorted(staged.keys()):
        entry = staged[so_name]
        patched_bytes, repls = redirect_elf_paths_in_place(entry["data"])
        (out_dir / so_name).write_bytes(patched_bytes)
        if repls:
            elf_patches.append({"lib": so_name, "source": entry["source"], "redirects": repls})
        lib_records.append(
            {
                "name": so_name,
                "source": entry["source"],
                "size": len(patched_bytes),
                "redirected": len(repls),
            }
        )

    present_core = [n for n in CORE_SWEET_ALGO_SET if n in staged]
    missing_core = [n for n in CORE_SWEET_ALGO_SET if n not in staged]

    report = {
        "total_staged_arm64_libs": len(lib_records),
        "has_libmialgoengine": "libmialgoengine.so" in staged,
        "core_sweet_algo_present": present_core,
        "core_sweet_algo_missing": missing_core,
        "elf_redirects_applied": elf_patches,
        "rejected_files": rejected,
        "libs": lib_records,
    }

    report_path = out_dir / "elf_patch_report.json"
    report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")

    if require_algo_engine and not report["has_libmialgoengine"]:
        raise RuntimeError(
            "Required sweet V14 libmialgoengine.so was NOT staged! "
            f"missing_core={missing_core}"
        )
    return report


def main():
    ap = argparse.ArgumentParser(description="Merge & ELF-redirect sweet V14 algo libs for in-APK bundling")
    ap.add_argument("--base-apk", default="", help="Base MiuiCamera v5.3 APK")
    ap.add_argument("--sweet-libs-dir", default="", help="Directory of fetched sweet V14 algo .so libs")
    ap.add_argument("--aosp-libs-dir", default="", help="Directory of arm64 .so libs extracted from AOSP ZIP")
    ap.add_argument("--out-dir", required=True, help="Output directory for merged lib/arm64-v8a/*.so files")
    ap.add_argument(
        "--require-algo-engine",
        action="store_true",
        help="Fail with non-zero exit if libmialgoengine.so is missing",
    )
    args = ap.parse_args()

    report = merge_and_patch_libs(
        out_dir=Path(args.out_dir),
        base_apk=Path(args.base_apk) if args.base_apk else None,
        sweet_libs_dir=Path(args.sweet_libs_dir) if args.sweet_libs_dir else None,
        aosp_libs_dir=Path(args.aosp_libs_dir) if args.aosp_libs_dir else None,
        require_algo_engine=args.require_algo_engine,
    )
    print(
        f"[patch_algo_elf] SUCCESS: staged={report['total_staged_arm64_libs']} arm64 .so libs, "
        f"libmialgoengine={report['has_libmialgoengine']}, "
        f"core_algo={len(report['core_sweet_algo_present'])}/{len(CORE_SWEET_ALGO_SET)}, "
        f"elf_redirected_files={len(report['elf_redirects_applied'])}, "
        f"rejected={len(report['rejected_files'])}"
    )


if __name__ == "__main__":
    main()
