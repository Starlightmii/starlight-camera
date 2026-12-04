#!/usr/bin/env python3
"""
Pure Stock-UI, Signature-Driven Smali Patcher for Xiaomi Leica Camera v6.4 HyperOS (ColorOS 17 / Android 17).

Zero UI or icon modifications — leaves Leica v6.4's viewfinder, top bar, submenu, shutter, themes,
and launcher icon 100% untouched. Applies ONLY non-visual Android 17 stability, ColorOS 17 feature
restoration, Core Settings submenu hub, pro audio, and high-FPS Pro Video HAL hooks:
  1. Android 17 CaptureRequest.containsTarget(Surface) -> StarlightHalGuard.containsTarget
  2. Android 17 Slow-Mo createHighSpeedRequestList & CameraCharacteristics.getAllVendorKeys guards
  3. Android 17 CandySDK.setLutBitmap ARGB_8888 sanitizer + SIGSEGV crash-sentinel bypass
  4. ActivityBase lifecycle hooks (onCreate / onResume / onPause / onDestroy / onActivityResult)
  5. BaseModule active-module & mode-change hook -> StarlightGlass.onModuleActive
  6. Core Camera Settings nested submenu injection (General & Video preference fragments)
  7. MiuiCameraSound pro acoustic sound interceptor (Stock default) -> StarlightSounds.interceptMiuiSound
  8. MediaRecorder bitrate, FPS & video-size hooks -> StarlightHalGuard (720p/1080p/4K max FPS)
  9. Android 17 MagicStringResources / ResourcesManager.getOrCreateActivityResourcesStructLocked
     guard in u8/e.smali (neutralizes fatal RuntimeException rethrow while keeping u8/c.smali 100% stock!)
 10. ColorOS 17 FeatureLoader / SmartFOV / persist.vendor.cameraid.totalnum / 0x9002 SAT guard ->
     StarlightFeatureCompat & StarlightHalGuard.createCaptureSessionSafe

Credits: Starlight.
"""

import argparse
import os
import re
import sys
from pathlib import Path

SL_GLASS = "Lcom/starlight/camera/StarlightGlass;"
SL_HAL = "Lcom/starlight/camera/StarlightHalGuard;"
SL_FILTER = "Lcom/starlight/camera/StarlightFilterEngine;"
SL_SOUNDS = "Lcom/starlight/camera/StarlightSounds;"
SL_COMPAT = "Lcom/starlight/camera/StarlightFeatureCompat;"


def iter_smali_files(smali_root: Path):
    """Yield every .smali file under all smali* directories of an apktool decode root."""
    for child in sorted(smali_root.iterdir()):
        if child.is_dir() and child.name.startswith("smali"):
            for root, _dirs, files in os.walk(child):
                for fn in files:
                    if fn.endswith(".smali"):
                        yield Path(root) / fn


def bump_locals(method_body: str, min_locals: int) -> str:
    """Ensure `.locals N` inside a method body is at least `min_locals`."""
    m = re.search(r"^([ \t]*\.locals[ \t]+)(\d+)", method_body, re.MULTILINE)
    if m:
        cur = int(m.group(2))
        if cur < min_locals:
            return method_body[: m.start(2)] + str(min_locals) + method_body[m.end(2) :]
        return method_body
    mr = re.search(r"^([ \t]*\.registers[ \t]+)(\d+)", method_body, re.MULTILINE)
    if mr:
        cur = int(mr.group(2))
        if cur < min_locals + 4:
            return method_body[: mr.start(2)] + str(cur + min_locals) + method_body[mr.end(2) :]
    return method_body


def inject_at_method_entry(text: str, method_regex: str, snippet: str, min_locals: int, marker: str):
    """Inject `snippet` right after `.locals`/`.registers`/`.param` at method entry."""
    if marker in text:
        return text, 0
    count = 0
    pattern = re.compile(
        r"(^\.method\s+[^\n]*" + method_regex + r"[^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )

    def _repl(m):
        nonlocal count
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if " abstract " in header or " native " in header or marker in body:
            return m.group(0)
        body = bump_locals(body, min_locals)
        lines = body.splitlines(keepends=True)
        insert_idx = 0
        in_annotation = False
        for idx, line in enumerate(lines):
            stripped = line.strip()
            if stripped.startswith(".annotation"):
                in_annotation = True
                insert_idx = idx + 1
                continue
            if in_annotation:
                insert_idx = idx + 1
                if stripped == ".end annotation":
                    in_annotation = False
                continue
            if (
                stripped == ""
                or stripped.startswith(".locals")
                or stripped.startswith(".registers")
                or stripped.startswith(".param")
                or stripped.startswith(".end param")
                or stripped.startswith(".prologue")
            ):
                insert_idx = idx + 1
                continue
            break
        lines.insert(insert_idx, f"    # {marker}\n{snippet}\n")
        count += 1
        return header + "".join(lines) + footer

    return pattern.sub(_repl, text), count


def inject_after_super_call(text: str, method_regex: str, super_regex: str, snippet: str, marker: str):
    """Inject `snippet` immediately after a `super.<method>(...)` call inside matching methods."""
    if marker in text:
        return text, 0
    count = 0
    pattern = re.compile(
        r"(^\.method\s+[^\n]*" + method_regex + r"[^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )

    def _repl(m):
        nonlocal count
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if marker in body:
            return m.group(0)
        sm = re.search(super_regex, body, re.MULTILINE)
        if not sm:
            return m.group(0)
        line_end = body.find("\n", sm.end())
        line_end = len(body) if line_end == -1 else line_end + 1
        count += 1
        return header + body[:line_end] + f"    # {marker}\n{snippet}\n" + body[line_end:] + footer

    return pattern.sub(_repl, text), count


def patch_contains_target(text: str):
    """1. Redirect Android 17 hidden CaptureRequest.containsTarget(Surface) -> StarlightHalGuard."""
    if "CaptureRequest;->containsTarget(Landroid/view/Surface;)Z" not in text:
        return text, 0
    pat = re.compile(
        r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest;->containsTarget\(Landroid/view/Surface;\)Z"
    )
    count = 0

    def _repl(m):
        nonlocal count
        count += 1
        rng = m.group(1) or ""
        return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->containsTarget(Landroid/hardware/camera2/CaptureRequest;Landroid/view/Surface;)Z"

    return pat.sub(_repl, text), count


def patch_vendor_keys_and_highspeed(text: str, norm_path: str = ""):
    """
    2. Android 17 Camera2 HAL & Slow-Motion Compatibility Shims:
       - Replaces removed CaptureRequest.getNativeCopy() high-speed request builders
         (fixes Android 17 Slow-Mo "Cannot connect to the camera, try again" NoSuchMethodError!)
       - Replaces removed CameraCharacteristics.getNativeCopy().getAllVendorKeys() -> ArrayList
       - Guards CameraCharacteristics.getAllVendorKeys & createHighSpeedRequestList
       - Sanitizes CameraDevice.createCaptureSession(SessionConfiguration) (SAT 0x9002, Night, UltraHD, SlowMo, ShortVideo, Vlog)
       - Remaps Xiaomi role camera IDs (21=UW, 22/24=Macro, 20/60=Wide) in CameraManager openCamera / getCameraCharacteristics
       - Bridges CamcorderProfile.hasProfile(II)Z so 4K/1080p/720p/HFR profiles are visible on sweet/sweetin
    """
    total = 0

    # 2a. Android 17 removed CaptureRequest.getNativeCopy() inside (CaptureRequest)List high-speed builders
    if "CaptureRequest;->getNativeCopy()" in text and "STARLIGHT_A17_HIGHSPEED_NATIVE" not in text:
        cls_m = re.search(r"^\.class\s+[^\n]*?(L[^;\s]+;)", text, re.MULTILINE)
        cls_desc = cls_m.group(1) if cls_m else None
        sess_field_m = re.search(
            r"^\.field\s+[^\n]*?\s+([A-Za-z0-9_$]+):Landroid/hardware/camera2/CameraCaptureSession;",
            text,
            re.MULTILINE,
        )
        sess_field = sess_field_m.group(1) if sess_field_m else None

        hs_method_pat = re.compile(
            r"(^\.method\s+[^\n]*\(Landroid/hardware/camera2/CaptureRequest;\)Ljava/util/List;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_hs_native(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if "CaptureRequest;->getNativeCopy()" not in body or " static " in header:
                return m.group(0)
            ann_block = _extract_method_annotations(body)
            total += 1
            if cls_desc and sess_field:
                load_sess = f"    iget-object v0, p0, {cls_desc}->{sess_field}:Landroid/hardware/camera2/CameraCaptureSession;\n"
            else:
                load_sess = "    const/4 v0, 0x0\n"
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_A17_HIGHSPEED_NATIVE\n"
                f"{load_sess}"
                f"    invoke-static {{v0, p1}}, {SL_HAL}->createHighSpeedRequestList(Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;\n"
                "    move-result-object v0\n"
                "    return-object v0\n"
            )
            return header + new_body + footer

        text = hs_method_pat.sub(_repl_hs_native, text)

    # 2b. Android 17 removed CameraCharacteristics.getNativeCopy().getAllVendorKeys(Class)ArrayList
    if "CameraCharacteristics;->getNativeCopy()" in text and "getAllVendorKeys(Ljava/lang/Class;)Ljava/util/ArrayList;" in text:
        native_vk_pat = re.compile(
            r"invoke-virtual\s+\{([vp]\d+)\},\s*Landroid/hardware/camera2/CameraCharacteristics;->getNativeCopy\(\)Landroid/hardware/camera2/impl/CameraMetadataNative;\s+"
            r"move-result-object\s+([vp]\d+)\s+"
            r"(?:const/4\s+[vp]\d+,\s*0x[0-7]\s+)?"
            r"((?:const-class\s+[vp]\d+,\s*L[^;]+;\s+)*)"
            r"(?:const/4\s+[vp]\d+,\s*0x[0-7]\s+)?"
            r"invoke-virtual\s+\{\2,\s*([vp]\d+)\},\s*Landroid/hardware/camera2/impl/CameraMetadataNative;->getAllVendorKeys\(Ljava/lang/Class;\)Ljava/util/ArrayList;\s+"
            r"move-result-object\s+([vp]\d+)",
            re.DOTALL,
        )

        def _repl_native_vk(m):
            nonlocal total
            cc_reg, cls_block, key_cls_reg, out_reg = m.group(1), m.group(3), m.group(4), m.group(5)
            total += 1
            return (
                f"{cls_block}"
                f"    # STARLIGHT_A17_NATIVE_VENDOR_KEYS\n"
                f"    invoke-static {{{cc_reg}, {key_cls_reg}}}, {SL_HAL}->getAllVendorKeysSafeArrayList(Landroid/hardware/camera2/CameraCharacteristics;Ljava/lang/Class;)Ljava/util/ArrayList;\n"
                f"    move-result-object {out_reg}"
            )

        text = native_vk_pat.sub(_repl_native_vk, text)

    if "CameraCharacteristics;->getAllVendorKeys(Ljava/lang/Class;)Ljava/util/List;" in text:
        pat_vk = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraCharacteristics;->getAllVendorKeys\(Ljava/lang/Class;\)Ljava/util/List;"
        )

        def _repl_vk(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->getAllVendorKeysSafe(Landroid/hardware/camera2/CameraCharacteristics;Ljava/lang/Class;)Ljava/util/List;"

        text = pat_vk.sub(_repl_vk, text)

    if "CameraConstrainedHighSpeedCaptureSession;->createHighSpeedRequestList(Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;" in text:
        pat_hs = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraConstrainedHighSpeedCaptureSession;->createHighSpeedRequestList\(Landroid/hardware/camera2/CaptureRequest;\)Ljava/util/List;"
        )

        def _repl_hs(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->createHighSpeedRequestList(Landroid/hardware/camera2/CameraConstrainedHighSpeedCaptureSession;Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;"

        text = pat_hs.sub(_repl_hs, text)

    if "CameraDevice;->createCaptureSession(Landroid/hardware/camera2/params/SessionConfiguration;)V" in text:
        pat_cs = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraDevice;->createCaptureSession\(Landroid/hardware/camera2/params/SessionConfiguration;\)V"
        )

        def _repl_cs(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->createCaptureSessionSafe(Landroid/hardware/camera2/CameraDevice;Landroid/hardware/camera2/params/SessionConfiguration;)V"

        text = pat_cs.sub(_repl_cs, text)

    # 2c. Remap Xiaomi role camera IDs (21=UW, 22/24=Macro, 20/60=Wide) at CameraManager openCamera & getCameraCharacteristics
    if "Landroid/hardware/camera2/CameraManager;->openCamera(" in text:
        pat_oc1 = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraManager;->openCamera\(Ljava/lang/String;Landroid/hardware/camera2/CameraDevice\$StateCallback;Landroid/os/Handler;\)V"
        )
        pat_oc2 = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraManager;->openCamera\(Ljava/lang/String;Ljava/util/concurrent/Executor;Landroid/hardware/camera2/CameraDevice\$StateCallback;\)V"
        )

        def _repl_oc1(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->openCameraSafe(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;Landroid/hardware/camera2/CameraDevice$StateCallback;Landroid/os/Handler;)V"

        def _repl_oc2(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->openCameraSafe(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;Ljava/util/concurrent/Executor;Landroid/hardware/camera2/CameraDevice$StateCallback;)V"

        text = pat_oc1.sub(_repl_oc1, text)
        text = pat_oc2.sub(_repl_oc2, text)

    if "Landroid/hardware/camera2/CameraManager;->getCameraCharacteristics(Ljava/lang/String;)Landroid/hardware/camera2/CameraCharacteristics;" in text:
        pat_gcc = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraManager;->getCameraCharacteristics\(Ljava/lang/String;\)Landroid/hardware/camera2/CameraCharacteristics;"
        )

        def _repl_gcc(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->getCameraCharacteristicsSafe(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;)Landroid/hardware/camera2/CameraCharacteristics;"

        text = pat_gcc.sub(_repl_gcc, text)

    # 2d. Android 17 safe setRepeatingRequest bridge (auto-converts to setRepeatingBurst on ConstrainedHighSpeed sessions)
    if "Landroid/hardware/camera2/CameraCaptureSession;->setRepeatingRequest(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I" in text:
        pat_srr = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraCaptureSession;->setRepeatingRequest\(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession\$CaptureCallback;Landroid/os/Handler;\)I"
        )

        def _repl_srr(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->setRepeatingRequestSafe(Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I"

        text = pat_srr.sub(_repl_srr, text)

    # 2e. Bridge CamcorderProfile.hasProfile(II)Z so 4K/1080p/720p/HFR video options are visible
    if "Landroid/media/CamcorderProfile;->hasProfile(II)Z" in text:
        pat_cp = re.compile(
            r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/media/CamcorderProfile;->hasProfile\(II\)Z"
        )

        def _repl_cp(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->hasCamcorderProfileSafe(II)Z"

        text = pat_cp.sub(_repl_cp, text)

    # 2f. Guard CaptureRequest.Builder.set(Key, Object) against ColorOS 17 CamX 108MP/64MP
    #     UnsupportedOperationException (Expected native type 1, but got 0 on JPEG_QUALITY/CONTROL_AF_MODE)
    if (
        "com/starlight/camera/" not in norm_path
        and "Landroid/hardware/camera2/CaptureRequest$Builder;->set(Landroid/hardware/camera2/CaptureRequest$Key;Ljava/lang/Object;)V" in text
    ):
        pat_cr_set = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest\$Builder;->set\(Landroid/hardware/camera2/CaptureRequest\$Key;Ljava/lang/Object;\)V"
        )

        def _repl_cr_set(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return (
                f"invoke-static{rng} {m.group(2)}, {SL_HAL}->setCaptureRequestKeySafe("
                f"Landroid/hardware/camera2/CaptureRequest$Builder;"
                f"Landroid/hardware/camera2/CaptureRequest$Key;"
                f"Ljava/lang/Object;)V"
            )

        text = pat_cr_set.sub(_repl_cr_set, text)

    return text, total


def patch_a17_resources_manager_guard(text: str):
    """9. Neutralize fatal RuntimeException rethrow in MagicStringResources ResourcesManager hook (u8/e.smali)."""
    if '"getOrCreateActivityResourcesStructLocked"' not in text or "STARLIGHT_A17_RESMGR_GUARD" in text:
        return text, 0

    method_pat = re.compile(
        r"(^\.method\s+[^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )
    count = 0

    def _repl_method(m):
        nonlocal count
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if '"getOrCreateActivityResourcesStructLocked"' not in body:
            return m.group(0)
        sig_m = re.search(r"\)(\S+)\s*$", header.strip())
        if not sig_m:
            return m.group(0)
        ret_type = sig_m.group(1)

        if ret_type == "V":
            safe_ret = "    # STARLIGHT_A17_RESMGR_GUARD\n    return-void"
            min_loc = 0
        elif ret_type in ("Z", "B", "S", "C", "I"):
            safe_ret = "    # STARLIGHT_A17_RESMGR_GUARD\n    const/4 v0, 0x0\n    return v0"
            min_loc = 1
        elif ret_type.startswith("L") or ret_type.startswith("["):
            safe_ret = "    # STARLIGHT_A17_RESMGR_GUARD\n    const/4 v0, 0x0\n    return-object v0"
            min_loc = 1
        else:
            return m.group(0)

        lines = body.splitlines(keepends=True)
        changed = False
        out_lines = []
        for idx, line in enumerate(lines):
            if re.match(r"^[ \t]*throw\s+[vp]\d+\b", line):
                window = "".join(lines[max(0, idx - 16) : idx])
                if "Ljava/lang/RuntimeException;-><init>" in window:
                    out_lines.append(safe_ret + "\n")
                    changed = True
                    count += 1
                    continue
            out_lines.append(line)

        if not changed:
            return m.group(0)
        new_body = "".join(out_lines)
        if min_loc > 0:
            new_body = bump_locals(new_body, min_loc)
        return header + new_body + footer

    return method_pat.sub(_repl_method, text), count


def patch_coloros_feature_compat(text: str):
    """
    10. ColorOS 17 sweet/sweetin feature & aux-lens restoration (100% ART verifier safe):
      - Redirects Build.DEVICE reads inside Xiaomi's FeatureLoader/FeatureParser classes to
        StarlightFeatureCompat.getXiaomiDeviceName() ("sweetin"/"sweet") so Build In Entries loads.
      - Redirects SystemProperties reads in methods referencing "persist.vendor.cameraid.totalnum"
        to StarlightFeatureCompat.getSystemPropInt/String (CameraManager fallback).
      - Supplies valid >=7-element SmartFOV zoom params in getOptimizedZoomRatioParamsForSmartFOV
        when MIUI V14 HAL omits the 6.4 vendor tag.
    """
    total = 0

    # 10a. FeatureLoader / FeatureParser Build.DEVICE -> sweetin/sweet (scoped strictly to MIUI feature classes)
    if (
        "STARLIGHT_FEATURE_DEVICE_COMPAT" not in text
        and "Landroid/os/Build;->DEVICE:Ljava/lang/String;" in text
        and (
            "MCAM_FeatureLoader" in text
            or "Build In Entries is NOT ready" in text
            or "device_features" in text
            or '"sweetin"' in text
        )
    ):
        pat_dev = re.compile(
            r"^([ \t]*)sget-object\s+([vp]\d+),\s*Landroid/os/Build;->DEVICE:Ljava/lang/String;",
            re.MULTILINE,
        )

        def _repl_dev(m):
            nonlocal total
            total += 1
            indent, reg = m.group(1), m.group(2)
            return (
                f"{indent}# STARLIGHT_FEATURE_DEVICE_COMPAT\n"
                f"{indent}invoke-static {{}}, {SL_COMPAT}->getXiaomiDeviceName()Ljava/lang/String;\n"
                f"{indent}move-result-object {reg}"
            )

        text = pat_dev.sub(_repl_dev, text)

    # 10b. persist.vendor.cameraid.totalnum fallback via CameraManager.getCameraIdList()
    if '"persist.vendor.cameraid.totalnum"' in text and "STARLIGHT_CAMERA_TOTALNUM_COMPAT" not in text:
        method_pat = re.compile(
            r"(^\.method\s+[^\n]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_totalnum_method(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if '"persist.vendor.cameraid.totalnum"' not in body:
                return m.group(0)
            orig_body = body
            body = re.sub(
                r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/os/SystemProperties;->getInt\(Ljava/lang/String;I\)I",
                lambda mm: f"    # STARLIGHT_CAMERA_TOTALNUM_COMPAT\n    invoke-static{mm.group(1) or ''} {mm.group(2)}, {SL_COMPAT}->getSystemPropInt(Ljava/lang/String;I)I",
                body,
            )
            body = re.sub(
                r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;Ljava/lang/String;\)Ljava/lang/String;",
                lambda mm: f"    # STARLIGHT_CAMERA_TOTALNUM_COMPAT\n    invoke-static{mm.group(1) or ''} {mm.group(2)}, {SL_COMPAT}->getSystemPropString(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                body,
            )
            body = re.sub(
                r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;\)Ljava/lang/String;",
                lambda mm: f"    # STARLIGHT_CAMERA_TOTALNUM_COMPAT\n    invoke-static{mm.group(1) or ''} {mm.group(2)}, {SL_COMPAT}->getSystemPropString(Ljava/lang/String;)Ljava/lang/String;",
                body,
            )
            if body != orig_body:
                total += 1
            return header + body + footer

        text = method_pat.sub(_repl_totalnum_method, text)

    # 10c. getOptimizedZoomRatioParamsForSmartFOV fallback (guarantees >=7-element [F so aux zoom switcher stays active)
    if "getOptimizedZoomRatioParamsForSmartFOV" in text and "STARLIGHT_SMARTFOV_FALLBACK" not in text:
        method_pat = re.compile(
            r"(^\.method\s+[^\n]*\)\[F\s*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_smartfov(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if "getOptimizedZoomRatioParamsForSmartFOV" not in header and "getOptimizedZoomRatioParamsForSmartFOV" not in body:
                return m.group(0)
            changed = False

            def _ret_repl(rm):
                nonlocal changed, total
                changed = True
                total += 1
                indent, reg = rm.group(1), rm.group(2)
                return (
                    f"{indent}# STARLIGHT_SMARTFOV_FALLBACK\n"
                    f"{indent}invoke-static/range {{{reg} .. {reg}}}, {SL_COMPAT}->fallbackSmartFovZoomParams([F)[F\n"
                    f"{indent}move-result-object {reg}\n"
                    f"{indent}return-object {reg}"
                )

            new_body = re.sub(r"^([ \t]*)return-object\s+([vp]\d+)\b", _ret_repl, body, flags=re.MULTILINE)
            return header + new_body + footer if changed else m.group(0)

        text = method_pat.sub(_repl_smartfov, text)

    return text, total


# Exact decompiled Leica v6.4 w7.b mode-gate tables (from ColorOS 17 sweetin analysis)
W7_E_SWEET_BOOL_GATES = {
    "k6": "night",          # NightModuleEntry (isSupportedSuperNightScene)
    "Z7": "pro_video",      # ProVideoModuleEntry (e.Z7() && e.a8())
    "a8": "pro_video_log",  # ProVideoModuleEntry
    "c4": "fast_motion",    # FastMotionModuleEntry
    "i6": "panorama",       # PanoramaModuleEntry
    "x5": "slow_shutter",   # SlowShutterModuleEntry
}

W7_E_MIVI_BOOL_GATES = {
    "F5": "moon",           # SuperMoon
    "M3": "clone",          # Clone
    "T3": "dolly_zoom",     # DollyZoom
    "a2": "cinematic",      # Cinematic
    "Y1": "cinemaster",     # Cinemaster
    "l3": "street",         # Street
    "a5": "dream",          # Dream
    "K5": "time_freeze",    # TimeFreeze
}

W7_A_SWEET_BOOL_GATES = {
    "A1": "pro_video",      # Pro Video facade
    "K1": "slow_motion",    # Slow Motion facade
    "h0": "document",       # Document facade
    "t1": "long_exposure",  # Long Exposure facade
    "S0": "wide_selfie",    # Wide Selfie facade
    "i1": "ai_watermark",   # AI Watermark facade
    "I0": "polaroid",       # Polaroid facade
    "z1": "pro_rec",        # Pro Rec facade
    "o0": "more_mode",      # More / Vlog drawer facade (keep More drawer accessible!)
}

W7_A_MIVI_BOOL_GATES = {
    "J1": "ambilight",      # Ambilight facade
}

W7_E_SIG_FINGERPRINTS = (
    " k6()Z",
    " Z7()Z",
    " a8()Z",
    " c4()Z",
    " i6()Z",
    " x5()Z",
    " n1()I",
    " F5()Z",
    " M3()Z",
    " T3()Z",
    " a2()Z",
    " Y1()Z",
    " l3()Z",
    " a5()Z",
    " K5()Z",
)

W7_A_SIG_FINGERPRINTS = (
    " A1()Z",
    " K1()Z",
    " h0()Z",
    " t1()Z",
    " S0()Z",
    " i1()Z",
    " I0()Z",
    " z1()Z",
    " J1()Z",
    " o0()Z",
)

W7_ANNOTATION_KEY_RE = re.compile(
    r'"((?:isSupport|isSupported|support)[A-Za-z0-9_]{3,60})"'
)

W7_MANAGED_ANNOTATION_SUBSTRS = (
    # Core & Night / Ultra HD
    "supernight",
    "mivi2",
    "mivinight",
    "ultrapixel",
    "highres",
    "pixel64",
    "pixel108",
    "superresolution",
    # Multi-lens sensor switcher (0.6x / 1x / 2x / Macro) — SAT strictly blocked
    "ultrawide",
    "uwcamera",
    "macro",
    "standalonemacro",
    "opticalzoom",
    "multicamera",
    "auxsensor",
    "backdual",
    "supportsat",
    "satzoom",
    "sat_zoom",
    "liveshot",
    # Video 4K60 / 1080p120 / 720p240 & v6.1 Video extras
    "4k60",
    "4k_60",
    "uhd60",
    "video60",
    "fps60",
    "60fps",
    "video120",
    "fps120",
    "120fps",
    "video240",
    "fps240",
    "240fps",
    "hfr",
    "moviesolid",
    "audiofocus",
    "videobeauty",
    "videofilter",
    "videobokeh",
    "macroinvideo",
    "ultrawideinvideo",
    "videotag",
    "subtitle",
    "provideo",
    "slowmotion",
    "fastmotion",
    # Photo AI Scene, Portrait & Beauty pencil icon, Filters
    "aiscene",
    "ai_scene",
    "supportedasd",
    "aienhanced",
    "aicamera",
    "beauty",
    "portraitbeauty",
    "portraitlighting",
    "portraitfilter",
    "skinbeauty",
    "makeup",
    "shadereffect",
    "bokeh",
    # Documents, Panorama, Long Exposure, Short Video, Vlog, More drawer
    "panorama",
    "document",
    "docmode2",
    "mediaeditor",
    "dynamicfeature",
    "needdownload",
    "longexposure",
    "slowshutter",
    "moremode",
    "shortvideo",
    "funmode",
    "milive",
    "vlog",
    "subvv",
    # MIVI-guarded modes
    "supermoon",
    "clonemode",
    "dollyzoom",
    "cinemaster",
    "ambilight",
    "timefreeze",
)

# Concrete *ModuleEntry classes in Leica v6.4's 47-entry loader (unobfuscated names)
MANAGED_MODULE_ENTRY_TOKENS = (
    # Hardware-backed sweet/sweetin modes + stock More drawer
    "night",
    "provideo",
    "prorec",
    "slowmotion",
    "fastmotion",
    "timelapse",
    "pano",
    "doc",
    "longexposure",
    "slowshutter",
    "ultrapixel",
    "pixel",
    "highres",
    "more",
    "edit",
    # Short Video entries (Fun paired ON; colliding MiLive/Live/VideoShort deduplicated cleanly in StarlightFeatureCompat)
    "fun",
    "shortvideo",
    "videoshort",
    "milive",
    "livemoduleentry",
    # Vlog entries (paired ON with offline dynamic-feature bypass)
    "vlog",
    "subvv",
    "vvmoduleentry",
    "wideselfie",
    "polaroid",
    "watermark",
    "dualvideo",
    "dualcam",
    # MIVI-guarded entries
    "supermoon",
    "moonmodule",
    "clone",
    "dollyzoom",
    "cinemaster",
    "cinematic",
    "film",
    "movie",
    "street",
    "ambilight",
    "dream",
    "timefreeze",
    "timebackflow",
)

SKIP_MODULE_ENTRY_EXACT = {
    "CaptureModuleEntry",
    "VideoModuleEntry",
    "PortraitModuleEntry",
    "ProModuleEntry",
    "BaseModuleEntry",
}


def _extract_method_annotations(body: str) -> str:
    """Preserves method-level .annotation ... .end annotation blocks cleanly."""
    blocks = re.findall(
        r"^[ \t]*\.annotation\b.*?^[ \t]*\.end annotation[ \t]*\n?",
        body,
        flags=re.MULTILINE | re.DOTALL,
    )
    return "".join(blocks)


def patch_w7_feature_gates(text: str, norm_path: str, matched_classes: list = None):
    """
    11. Obfuscation-proof sweet/sweetin capability bridge for Leica v6.4's w7 feature & facade classes:
      - Discovers the feature class (e) and facade class (a) by method-signature fingerprints across
        ALL smali* folders (never assumes a fixed obfuscated directory path like /w7/b/).
      - Redirects Build.DEVICE & ro.product.device reads inside matched w7 / DataItemFeature classes
        to sweetin/sweet so the device-config factory initializes sweet/sweetin.
      - Bridges exact decompiled mode gates on both e and a to StarlightFeatureCompat
        (HAL-safe sweetin modes & stock More drawer enabled; MIVI-only modes runtime-guarded).
      - Bridges annotated ()Z gates for Ultra-Wide (0.6x), Macro, High-Res (64/108MP), Optical Zoom,
        Beauty, and hard-blocks SAT (0x9002).
      - Zero try/catch wrapping; 100% ART Verifier clean.
    """
    e_sig_hits = sum(1 for sig in W7_E_SIG_FINGERPRINTS if sig in text)
    a_sig_hits = sum(1 for sig in W7_A_SIG_FINGERPRINTS if sig in text)

    is_e_class = ("isSupportedSuperNightScene" in text) or (e_sig_hits >= 3)
    is_a_class = a_sig_hits >= 3
    is_w7_factory = (
        "/w7/" in norm_path
        or "DataItemFeature" in text
        or is_e_class
        or is_a_class
    )

    if not is_w7_factory:
        return text, 0

    total = 0
    cls_m = re.search(r"^\.class\s+[^\n]*?(L[^;\s]+;)", text, re.MULTILINE)
    cls_desc = cls_m.group(1) if cls_m else norm_path

    # A. Redirect Build.DEVICE and SystemProperties device lookups inside w7 / feature factory classes
    if "STARLIGHT_W7_DEVICE_ID" not in text and "Landroid/os/Build;->DEVICE:Ljava/lang/String;" in text:
        dev_pat = re.compile(
            r"^([ \t]*)sget-object\s+([vp]\d+),\s*Landroid/os/Build;->DEVICE:Ljava/lang/String;",
            re.MULTILINE,
        )

        def _repl_w7_dev(m):
            nonlocal total
            indent, reg = m.group(1), m.group(2)
            total += 1
            return (
                f"{indent}# STARLIGHT_W7_DEVICE_ID\n"
                f"{indent}invoke-static {{}}, {SL_COMPAT}->getXiaomiDeviceName()Ljava/lang/String;\n"
                f"{indent}move-result-object {reg}"
            )

        text = dev_pat.sub(_repl_w7_dev, text)

    if "STARLIGHT_W7_SYSPROP" not in text and "SystemProperties;->get(" in text and (
        '"ro.product.device"' in text
        or '"ro.product.mod_device"' in text
        or '"ro.build.product"' in text
    ):
        sp2_pat = re.compile(
            r"^([ \t]*)invoke-static(/range)?\s+\{([^}]+)\},\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;Ljava/lang/String;\)Ljava/lang/String;",
            re.MULTILINE,
        )
        sp1_pat = re.compile(
            r"^([ \t]*)invoke-static(/range)?\s+\{([^}]+)\},\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;\)Ljava/lang/String;",
            re.MULTILINE,
        )

        def _repl_w7_sp2(m):
            nonlocal total
            total += 1
            rng = m.group(2) or ""
            return f"{m.group(1)}# STARLIGHT_W7_SYSPROP\n{m.group(1)}invoke-static{rng} {{{m.group(3)}}}, {SL_COMPAT}->getW7SystemProp(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"

        def _repl_w7_sp1(m):
            nonlocal total
            total += 1
            rng = m.group(2) or ""
            return f"{m.group(1)}# STARLIGHT_W7_SYSPROP\n{m.group(1)}invoke-static{rng} {{{m.group(3)}}}, {SL_COMPAT}->getW7SystemProp(Ljava/lang/String;)Ljava/lang/String;"

        text = sp2_pat.sub(_repl_w7_sp2, text)
        text = sp1_pat.sub(_repl_w7_sp1, text)

    if not (is_e_class or is_a_class):
        return text, total

    method_pat = re.compile(
        r"(^\.method\s+[^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )
    gate_hits_here = 0

    def _repl_gate(m):
        nonlocal total, gate_hits_here
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if " abstract " in header or " native " in header or "STARLIGHT_W7_MODE_GATE" in body:
            return m.group(0)

        sig_m = re.search(r"\s([A-Za-z0-9_$]+)\(\)([ZI])\s*$", header.strip())
        if not sig_m:
            return m.group(0)
        mname, ret_type = sig_m.group(1), sig_m.group(2)
        ann_block = _extract_method_annotations(body)

        # 1) Exact w7...e integer gate: e.n1() == 0 enables Fun mode
        if is_e_class and ret_type == "I" and mname == "n1":
            total += 1
            gate_hits_here += 1
            new_body = (
                "    .locals 2\n"
                f"{ann_block}"
                "    # STARLIGHT_W7_MODE_GATE\n"
                "    const-string v0, \"fun_mode_flag\"\n"
                "    const/4 v1, 0x0\n"
                f"    invoke-static {{v0, v1}}, {SL_COMPAT}->getSweetIntGate(Ljava/lang/String;I)I\n"
                "    move-result v0\n"
                "    return v0\n"
            )
            return header + new_body + footer

        if ret_type != "Z":
            return m.group(0)

        # 2) Exact decompiled method-name gates on e and a classes
        sweet_key = None
        mivi_key = None
        if is_e_class:
            sweet_key = W7_E_SWEET_BOOL_GATES.get(mname)
            mivi_key = W7_E_MIVI_BOOL_GATES.get(mname)
        if is_a_class and sweet_key is None and mivi_key is None:
            sweet_key = W7_A_SWEET_BOOL_GATES.get(mname)
            mivi_key = W7_A_MIVI_BOOL_GATES.get(mname)

        if sweet_key is not None:
            total += 1
            gate_hits_here += 1
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_W7_MODE_GATE\n"
                f"    const-string v0, \"{sweet_key}\"\n"
                f"    invoke-static {{v0}}, {SL_COMPAT}->isSweetModeEnabled(Ljava/lang/String;)Z\n"
                "    move-result v0\n"
                "    return v0\n"
            )
            return header + new_body + footer

        if mivi_key is not None:
            total += 1
            gate_hits_here += 1
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_W7_MODE_GATE\n"
                f"    const-string v0, \"{mivi_key}\"\n"
                f"    invoke-static {{v0}}, {SL_COMPAT}->isMiviModeEnabled(Ljava/lang/String;)Z\n"
                "    move-result v0\n"
                "    return v0\n"
            )
            return header + new_body + footer

        # 3) Annotation-driven bridge for Ultra-Wide (0.6x), Macro, High-Res (64/108MP), Optical Zoom, SAT block
        if ann_block:
            ann_m = W7_ANNOTATION_KEY_RE.search(ann_block)
            if ann_m:
                ann_key = ann_m.group(1)
                low = ann_key.lower()
                if any(sub in low for sub in W7_MANAGED_ANNOTATION_SUBSTRS):
                    total += 1
                    gate_hits_here += 1
                    new_body = (
                        "    .locals 2\n"
                        f"{ann_block}"
                        "    # STARLIGHT_W7_MODE_GATE\n"
                        f"    const-string v0, \"{ann_key}\"\n"
                        "    const/4 v1, 0x0\n"
                        f"    invoke-static {{v0, v1}}, {SL_COMPAT}->isFeatureAnnotationEnabled(Ljava/lang/String;Z)Z\n"
                        "    move-result v0\n"
                        "    return v0\n"
                    )
                    return header + new_body + footer

        return m.group(0)

    text = method_pat.sub(_repl_gate, text)
    if gate_hits_here > 0 and matched_classes is not None:
        role = "e+a" if (is_e_class and is_a_class) else ("e" if is_e_class else "a")
        matched_classes.append(f"{cls_desc}[{role}:{gate_hits_here}]")
    return text, total


def patch_module_entry_support(text: str, file_name: str, discovered_entries: list = None):
    """
    12. Direct *ModuleEntry.support()Z bridge (unobfuscated Leica v6.4 mode-entry classes):
      - Complements w7 feature/facade patches so no secondary obfuscated gate inside support()Z
        can drop hardware-backed sweet/sweetin modes or the stock More drawer.
      - Keeps Capture, Video, Portrait, Pro untouched and preserves stock Leica UI ordering
        (main bar + More drawer).
    """
    if not file_name.endswith("ModuleEntry.smali") or " support()Z" not in text:
        return text, 0
    if "STARLIGHT_MODULE_ENTRY_GATE" in text:
        return text, 0

    simple_name = file_name[:-len(".smali")]
    if discovered_entries is not None:
        discovered_entries.append(simple_name)

    if simple_name in SKIP_MODULE_ENTRY_EXACT or simple_name.startswith(("Base", "Abstract")):
        return text, 0

    low = simple_name.lower()
    if not any(tok in low for tok in MANAGED_MODULE_ENTRY_TOKENS):
        return text, 0

    method_pat = re.compile(
        r"(^\.method\s+[^\n]*\bsupport\(\)Z[ \t]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )
    count = 0

    def _repl_support(m):
        nonlocal count
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if " abstract " in header or " native " in header:
            return m.group(0)
        ann_block = _extract_method_annotations(body)
        count += 1
        new_body = (
            "    .locals 1\n"
            f"{ann_block}"
            "    # STARLIGHT_MODULE_ENTRY_GATE\n"
            f"    const-string v0, \"{simple_name}\"\n"
            f"    invoke-static {{v0}}, {SL_COMPAT}->isModuleEntrySupported(Ljava/lang/String;)Z\n"
            "    move-result v0\n"
            "    return v0\n"
        )
        return header + new_body + footer

    text = method_pat.sub(_repl_support, text, count=1)
    return text, count


def _expand_smali_regs(reg_spec: str):
    """Expand either `{v0, v1, v2}` or `{v0 .. v4}` register lists into explicit register names."""
    spec = reg_spec.strip()
    if ".." in spec:
        parts = [p.strip() for p in spec.split("..")]
        if len(parts) == 2 and parts[0][0] == parts[1][0]:
            prefix = parts[0][0]
            try:
                lo, hi = int(parts[0][1:]), int(parts[1][1:])
                return [f"{prefix}{i}" for i in range(lo, hi + 1)]
            except ValueError:
                return []
        return []
    return [r.strip() for r in spec.split(",") if r.strip()]


def patch_candy_lut(text: str):
    """
    3. Guard CandySDK.setLutBitmap against Android 17 libMiFilterSDK SIGSEGV (SEGV_ACCERR).
    Correctly handles Dalvik 64-bit `long` register pairs (J occupies 2 slots) and both
    regular `{...}` and `/range {vA .. vB}` invocations for 2-arg and 3-arg signatures.
    """
    if "setLutBitmap(JLandroid/graphics/Bitmap;" not in text or "STARLIGHT_LUT_GUARD" in text:
        return text, 0
    pat = re.compile(
        r"^([ \t]*)(invoke-(?:virtual|static|direct|interface)(?:/range)?\s+\{([^}]+)\},\s*(L[^;]+;->setLutBitmap\(JLandroid/graphics/Bitmap;(I)?\)V))",
        re.MULTILINE,
    )
    count = 0

    def _repl(m):
        nonlocal count
        indent, full_invoke, reg_list, has_size = m.group(1), m.group(2), m.group(3), m.group(4)
        regs = _expand_smali_regs(reg_list)
        if has_size:
            # Instance: {this, j_lo, j_hi, bmp, size} (5); Static: {j_lo, j_hi, bmp, size} (4)
            if len(regs) < 4:
                return m.group(0)
            bmp_reg = regs[-2]
            size_reg = regs[-1]
            # Only emit 2-arg non-range invoke-static when BOTH registers are local v0..v15
            # (parameter registers pN have index locals+N and can overflow 4-bit encoding!).
            try:
                bmp_num = int(bmp_reg[1:]) if bmp_reg.startswith("v") else 99
                size_num = int(size_reg[1:]) if size_reg.startswith("v") else 99
            except ValueError:
                bmp_num, size_num = 99, 99
            if bmp_num < 16 and size_num < 16:
                prep_call = f"invoke-static {{{bmp_reg}, {size_reg}}}, {SL_FILTER}->prepareNativeLut(Landroid/graphics/Bitmap;I)Landroid/graphics/Bitmap;"
            else:
                prep_call = f"invoke-static/range {{{bmp_reg} .. {bmp_reg}}}, {SL_FILTER}->prepareNativeLut(Landroid/graphics/Bitmap;)Landroid/graphics/Bitmap;"
        else:
            # Instance: {this, j_lo, j_hi, bmp} (4); Static: {j_lo, j_hi, bmp} (3)
            if len(regs) < 3:
                return m.group(0)
            bmp_reg = regs[-1]
            prep_call = f"invoke-static/range {{{bmp_reg} .. {bmp_reg}}}, {SL_FILTER}->prepareNativeLut(Landroid/graphics/Bitmap;)Landroid/graphics/Bitmap;"

        count += 1
        lbl = f":sl_lut_skip_{count}"
        return (
            f"{indent}# STARLIGHT_LUT_GUARD\n"
            f"{indent}{prep_call}\n"
            f"{indent}move-result-object {bmp_reg}\n"
            f"{indent}if-eqz {bmp_reg}, {lbl}\n"
            f"{indent}{full_invoke}\n"
            f"{indent}invoke-static {{}}, {SL_FILTER}->markNativeLutDone()V\n"
            f"{indent}{lbl}"
        )

    return pat.sub(_repl, text), count


def patch_activity_base(text: str):
    """4. Hook ActivityBase onCreate, onResume, onPause, onDestroy, onActivityResult."""
    total = 0
    text, c = inject_after_super_call(
        text,
        r"onCreate\(Landroid/os/Bundle;\)V",
        r"invoke-super(?:/range)?\s+\{p0[^\n]*\},\s*L[^;]+;->onCreate\(Landroid/os/Bundle;\)V",
        f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->install(Landroid/app/Activity;)V",
        "STARLIGHT_ON_CREATE",
    )
    if c == 0:
        text, c = inject_at_method_entry(
            text,
            r"onCreate\(Landroid/os/Bundle;\)V",
            f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->install(Landroid/app/Activity;)V",
            0,
            "STARLIGHT_ON_CREATE",
        )
    total += c

    for method_sig, hook_name, marker in (
        (r"onResume\(\)V", "onResume", "STARLIGHT_ON_RESUME"),
        (r"onPause\(\)V", "onPause", "STARLIGHT_ON_PAUSE"),
        (r"onDestroy\(\)V", "onDestroy", "STARLIGHT_ON_DESTROY"),
    ):
        text, c = inject_at_method_entry(
            text,
            method_sig,
            f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->{hook_name}(Landroid/app/Activity;)V",
            0,
            marker,
        )
        total += c

    text, c = inject_at_method_entry(
        text,
        r"onActivityResult\(IILandroid/content/Intent;\)V",
        f"    invoke-static/range {{p1 .. p3}}, {SL_GLASS}->onActivityResult(IILandroid/content/Intent;)V",
        0,
        "STARLIGHT_ON_ACTIVITY_RESULT",
    )
    total += c
    return text, total


def patch_base_module(text: str):
    """5. Dynamically discover Activity & modeIndex getters in BaseModule.smali."""
    if "STARLIGHT_MODULE_ACTIVE" in text:
        return text, 0

    cls_match = re.search(r"^\.class\s+[^\n]*(L[^;]+;)", text, re.MULTILINE)
    cls_desc = cls_match.group(1) if cls_match else "Lcom/android/camera/module/BaseModule;"

    act_method = None
    for pat_name, ret_desc in (
        (r"getActivity\(\)Lcom/android/camera/Camera;", "Lcom/android/camera/Camera;"),
        (r"getActivity\(\)Lcom/android/camera/ActivityBase;", "Lcom/android/camera/ActivityBase;"),
        (r"getActivity\(\)Landroid/app/Activity;", "Landroid/app/Activity;"),
    ):
        if re.search(r"\.method\s+[^\n]*\s+" + pat_name, text):
            act_method = f"getActivity(){ret_desc}"
            break
    if not act_method:
        m = re.search(
            r"\.method\s+(?:public|protected)\s+(?:final\s+)?([A-Za-z0-9_$]+)\(\)(Lcom/android/camera/(?:Camera|ActivityBase);)",
            text,
        )
        if m:
            act_method = f"{m.group(1)}(){m.group(2)}"

    mode_method = None
    if re.search(r"\.method\s+[^\n]*\s+getModuleIndex\(\)I", text):
        mode_method = "getModuleIndex()I"
    else:
        m = re.search(
            r"\.method\s+public\s+(?:final\s+)?([A-Za-z0-9_$]+)\(\)I\n[^\n]*\n\s*iget\s+v\d+,\s*p0,\s*[^\n]*mModuleIndex:I",
            text,
        )
        if m:
            mode_method = f"{m.group(1)}()I"

    if act_method and mode_method:
        snippet = (
            f"    invoke-virtual/range {{p0 .. p0}}, {cls_desc}->{act_method}\n"
            f"    move-result-object v0\n"
            f"    invoke-virtual/range {{p0 .. p0}}, {cls_desc}->{mode_method}\n"
            f"    move-result v1\n"
            f"    move-object/from16 v2, p0\n"
            f"    invoke-static {{v2, v0, v1}}, {SL_GLASS}->onModuleActive(Ljava/lang/Object;Landroid/app/Activity;I)V"
        )
    elif mode_method:
        snippet = (
            f"    const/4 v0, 0x0\n"
            f"    invoke-virtual/range {{p0 .. p0}}, {cls_desc}->{mode_method}\n"
            f"    move-result v1\n"
            f"    move-object/from16 v2, p0\n"
            f"    invoke-static {{v2, v0, v1}}, {SL_GLASS}->onModuleActive(Ljava/lang/Object;Landroid/app/Activity;I)V"
        )
    else:
        snippet = (
            f"    const/4 v0, 0x0\n"
            f"    const/16 v1, 0xa3\n"
            f"    move-object/from16 v2, p0\n"
            f"    invoke-static {{v2, v0, v1}}, {SL_GLASS}->onModuleActive(Ljava/lang/Object;Landroid/app/Activity;I)V"
        )

    total = 0
    for target_sig in (r"onResume\(\)V", r"onActive\(\)V", r"onModuleCreated\(IILandroid/os/Bundle;\)V"):
        text, c = inject_at_method_entry(text, target_sig, snippet, 3, "STARLIGHT_MODULE_ACTIVE")
        total += c
        if total > 0:
            break
    return text, total


def patch_settings_fragment(text: str, is_video: bool):
    """6. Inject Starlight General nested submenu hub or Video Max-FPS settings."""
    marker = "STARLIGHT_VIDEO_SETTINGS" if is_video else "STARLIGHT_MAIN_SETTINGS"
    if marker in text:
        return text, 0
    if is_video:
        snippet = f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->injectVideoSettings(Ljava/lang/Object;)V"
    else:
        snippet = f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->injectMainSettings(Ljava/lang/Object;)V"

    total = 0
    for sig in (
        r"updatePreferences\(\)V",
        r"onCreatePreferences\(Landroid/os/Bundle;Ljava/lang/String;\)V",
        r"onResume\(\)V",
        r"onStart\(\)V",
        r"onViewCreated\(Landroid/view/View;Landroid/os/Bundle;\)V",
    ):
        pat = re.compile(
            r"(^\.method\s+[^\n]*" + sig + r"[^\n]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )
        m = pat.search(text)
        if m and " abstract " not in m.group(1):
            header, body, footer = m.group(1), m.group(2), m.group(3)
            rv = list(re.finditer(r"^[ \t]*return-void\b", body, re.MULTILINE))
            if rv:
                pos = rv[-1].start()
                body = body[:pos] + f"    # {marker}\n{snippet}\n" + body[pos:]
                text = text[: m.start()] + header + body + footer + text[m.end() :]
                total += 1
                break
    return text, total


def patch_camera_sound(text: str):
    """7. Hook MiuiCameraSound.playSound -> StarlightSounds.interceptMiuiSound(I)Z (Stock default)."""
    total = 0
    for sig, tag in (
        (r"playSound\(I\)V", "i"),
        (r"playSound\(IF\)V", "if"),
        (r"playSound\(IFZ\)V", "ifz"),
    ):
        snippet = (
            f"    invoke-static/range {{p1 .. p1}}, {SL_SOUNDS}->interceptMiuiSound(I)Z\n"
            f"    move-result v0\n"
            f"    if-eqz v0, :sl_snd_orig_{tag}\n"
            f"    return-void\n"
            f"    :sl_snd_orig_{tag}"
        )
        text, c = inject_at_method_entry(text, sig, snippet, 1, f"STARLIGHT_SOUND_HOOK_{tag.upper()}")
        total += c
    return text, total


def patch_media_recorder_pro_video(text: str):
    """8. Redirect MediaRecorder bitrate, FPS & video size setters through StarlightHalGuard."""
    total = 0
    if "Landroid/media/MediaRecorder;->setVideoSize(II)V" in text:
        pat_sz = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/media/MediaRecorder;->setVideoSize\(II\)V"
        )

        def _repl_sz(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->applyVideoSize(Landroid/media/MediaRecorder;II)V"

        text = pat_sz.sub(_repl_sz, text)

    if "Landroid/media/MediaRecorder;->setVideoEncodingBitRate(I)V" in text:
        pat_br = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/media/MediaRecorder;->setVideoEncodingBitRate\(I\)V"
        )

        def _repl_br(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->applyVideoBitrateBoost(Landroid/media/MediaRecorder;I)V"

        text = pat_br.sub(_repl_br, text)

    if "Landroid/media/MediaRecorder;->setVideoFrameRate(I)V" in text:
        pat_fps = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/media/MediaRecorder;->setVideoFrameRate\(I\)V"
        )

        def _repl_fps(m):
            nonlocal total
            total += 1
            rng = m.group(1) or ""
            return f"invoke-static{rng} {m.group(2)}, {SL_HAL}->applyVideoFrameRate(Landroid/media/MediaRecorder;I)V"

        text = pat_fps.sub(_repl_fps, text)

    return text, total


VENDOR_TAG_CAST_TO_HELPER = {
    "[B": "getVendorTagAsByteArray",
    "[I": "getVendorTagAsIntArray",
    "[F": "getVendorTagAsFloatArray",
    "Ljava/lang/Byte;": "getVendorTagAsByte",
    "Ljava/lang/Integer;": "getVendorTagAsInteger",
    "Ljava/lang/Boolean;": "getVendorTagAsBoolean",
    "Ljava/lang/Float;": "getVendorTagAsFloat",
    "Ljava/lang/String;": "getVendorTagAsString",
}


def patch_vendor_tag_fallback_bridge(text: str, file_name: str):
    """
    13a. Type-Safe VendorTagHelper / Missing V14 Vendor-Tag Fallback Bridge:
    Redirects CameraCharacteristics.get(CameraCharacteristics$Key) inside VendorTagHelper
    (and R8-obfuscated vendor-tag reader classes like h0/k.smali) through StarlightFeatureCompat:
      - Layer 1: When immediately followed by `move-result-object vR` + `check-cast vR, <DESC>`
        for a primitive/array/String vendor type ([B, [I, [F, Byte, Integer, Boolean, Float, String),
        routes to the exact zero-extra-register typed bridge (e.g. `getVendorTagAsByteArray`),
        guaranteeing zero ClassCastException even if Android 17 blocks Key reflection or MIUI V14
        HAL wire format differs from HyperOS 6.4.
      - Complex non-vendor standard types (e.g. StreamConfigurationMap, Rect, Range[]) cast
        immediately after `get(Key)` are left untouched as raw `CameraCharacteristics.get()`.
      - Generic wrappers with no immediate `check-cast` (e.g. VendorTagHelper.getValueSafely)
        route to `getVendorTagSafe()` (Layer 2 Key/VendorTag introspection + Layer 3 fail-closed).
    """
    cc_get_sig = "Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;"
    if cc_get_sig not in text or "STARLIGHT_VENDOR_TAG_BRIDGE" in text:
        return text, 0

    is_vendor_tag_cls = (
        "VendorTag" in file_name
        or "VendorTagHelper" in text
        or '"com.xiaomi.' in text
        or '"xiaomi.' in text
        or '"org.quic.camera' in text
        or "getValueSafely" in text
        or "getValueQuietly" in text
    )
    if not is_vendor_tag_cls:
        return text, 0

    pat_get = re.compile(
        r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraCharacteristics;->get\(Landroid/hardware/camera2/CameraCharacteristics\$Key;\)Ljava/lang/Object;"
    )
    move_res_re = re.compile(
        r"^\s*(?:(?:\.line\s+\d+|\.local\b[^\n]*|#[^\n]*)\s+)*move-result-object\s+([vp]\d+)\b"
    )
    cast_re = re.compile(
        r"^\s*(?:(?:\.line\s+\d+|\.local\b[^\n]*|#[^\n]*|if-(?:eq|ne)z\s+[vp]\d+,\s*:\S+)\s+)*check-cast\s+([vp]\d+),\s*(\S+)"
    )
    count = 0

    def _repl_get(m):
        nonlocal count
        tail = text[m.end() : m.end() + 420]
        helper = "getVendorTagSafe"
        mv = move_res_re.match(tail)
        if mv:
            res_reg = mv.group(1)
            after_mv = tail[mv.end() :]
            cm = cast_re.match(after_mv)
            if cm and cm.group(1) == res_reg:
                cast_desc = cm.group(2)
                if cast_desc in VENDOR_TAG_CAST_TO_HELPER:
                    helper = VENDOR_TAG_CAST_TO_HELPER[cast_desc]
                else:
                    # Immediate cast to a complex standard Camera2 object (Rect, Size,
                    # StreamConfigurationMap, Range[], etc.): never synthesize or intercept!
                    return m.group(0)

        count += 1
        rng = m.group(1) or ""
        return (
            f"# STARLIGHT_VENDOR_TAG_BRIDGE\n"
            f"    invoke-static{rng} {m.group(2)}, {SL_COMPAT}->{helper}(Landroid/hardware/camera2/CameraCharacteristics;Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;"
        )

    return pat_get.sub(_repl_get, text), count


def patch_multi_lens_container_bridge(text: str):
    """
    13. Multi-Lens Sensor Switcher Bridge (Photo, Video, Night, Pro 0.6x / 1x / 2x / Macro):
    Bridges Leica v6.4 Camera2DataContainer getters (both unobfuscated names and R8-obfuscated
    role-ID getters referencing 0x15/0x16/0x18/0x3c) so ColorOS 17 public numeric IDs (0, 3, 4/5)
    resolve cleanly instead of returning -1 when Xiaomi role IDs 21/22/24 are absent.
    """
    if "STARLIGHT_LENS_ID_BRIDGE" in text:
        return text, 0

    target_methods = {
        "getUltraWideCameraId": "resolveUltraWideCameraId",
        "getStandaloneMacroCameraId": "resolveStandaloneMacroCameraId",
        "getMainBackCameraId": "resolveMainBackCameraId",
        "getAuxCameraId": "resolveUltraWideCameraId",
    }
    count = 0

    def _wrap_int_returns(body: str, helper: str):
        changed = False

        def _ret_repl(rm):
            nonlocal changed, count
            changed = True
            count += 1
            indent, reg = rm.group(1), rm.group(2)
            return (
                f"{indent}# STARLIGHT_LENS_ID_BRIDGE\n"
                f"{indent}invoke-static/range {{{reg} .. {reg}}}, {SL_COMPAT}->{helper}(I)I\n"
                f"{indent}move-result {reg}\n"
                f"{indent}return {reg}"
            )

        new_body = re.sub(r"^([ \t]*)return\s+([vp]\d+)\b", _ret_repl, body, flags=re.MULTILINE)
        return new_body, changed

    # 13.1 Exact unobfuscated Camera2DataContainer getters
    if any(f" {m}()I" in text for m in target_methods):
        method_pat = re.compile(
            r"(^\.method\s+[^\n]*\s+(" + "|".join(target_methods.keys()) + r")\(\)I[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_lens(m):
            header, mname, body, footer = m.group(1), m.group(2), m.group(3), m.group(4)
            if " abstract " in header or " native " in header:
                return m.group(0)
            new_body, changed = _wrap_int_returns(body, target_methods[mname])
            return header + new_body + footer if changed else m.group(0)

        text = method_pat.sub(_repl_lens, text)

    # 13.2 R8-obfuscated Camera2DataContainer fallback (signature + role-ID constant anchors)
    if count == 0:
        role_hits = sum(1 for tok in ("0x15", "0x16", "0x18", "0x3c") if tok in text)
        is_container_cls = (
            "Camera2DataContainer" in text
            or ("getCameraIdList()[Ljava/lang/String;" in text and role_hits >= 2)
        )
        if is_container_cls:
            r8_int_pat = re.compile(
                r"(^\.method\s+public\s+(?:final\s+)?[A-Za-z0-9_$]+\(\)I[ \t]*\n)(.*?)(^\.end method)",
                re.MULTILINE | re.DOTALL,
            )

            def _repl_r8_lens(m):
                header, body, footer = m.group(1), m.group(2), m.group(3)
                if " abstract " in header or " native " in header or "STARLIGHT_LENS_ID_BRIDGE" in body:
                    return m.group(0)
                helper = None
                if "0x15" in body or '"ultra_wide"' in body:
                    helper = "resolveUltraWideCameraId"
                elif "0x18" in body or "0x16" in body or '"macro"' in body:
                    helper = "resolveStandaloneMacroCameraId"
                elif "0x3c" in body or "0x14" in body or '"main_back"' in body:
                    helper = "resolveMainBackCameraId"
                if not helper:
                    return m.group(0)
                new_body, changed = _wrap_int_returns(body, helper)
                return header + new_body + footer if changed else m.group(0)

            text = r8_int_pat.sub(_repl_r8_lens, text)

    return text, count


def patch_video_fps_and_fov_pipeline(text: str, file_name: str):
    """
    14. Full Video FPS Matrix (4K30/60, 1080p30/60/120, 720p30/60/120/240) + v6.1 Video Extras:
      - Hooks CONTROL_AE_TARGET_FPS_RANGE CaptureRequest.Builder.set() -> StarlightHalGuard.adjustFpsRangeObj()
      - Hooks Video Quality/FPS component setComponentValue(ILjava/lang/String;)V -> onVideoFpsSelected()
        and unlocks 4K60 / 60fps / 120fps / High-FPS capability checks inside video quality components
      - Hooks VideoModule.updateVideoStabilization -> StarlightHalGuard.resolveVideoEis() for 1x Wide FOV
    """
    total = 0

    # 14a. CONTROL_AE_TARGET_FPS_RANGE -> adjustFpsRangeObj(Object)Object (100% ART verifier safe)
    if "CONTROL_AE_TARGET_FPS_RANGE" in text and "STARLIGHT_AE_FPS_HOOK" not in text:
        ae_pat = re.compile(
            r"(sget-object\s+([vp]\d+),\s*Landroid/hardware/camera2/CaptureRequest;->CONTROL_AE_TARGET_FPS_RANGE:Landroid/hardware/camera2/CaptureRequest\$Key;\s+)"
            r"(?:const/4\s+[vp]\d+,\s*0x[0-7]\s+)?"
            r"((?:invoke-virtual\s+\{([vp]\d+),\s*\2,\s*([vp]\d+)\},\s*Landroid/hardware/camera2/CaptureRequest\$Builder;->set\(Landroid/hardware/camera2/CaptureRequest\$Key;Ljava/lang/Object;\)V"
            r"|invoke-static\s+\{([vp]\d+),\s*\2,\s*([vp]\d+)\},\s*Lcom/starlight/camera/StarlightHalGuard;->setCaptureRequestKeySafe\(Landroid/hardware/camera2/CaptureRequest\$Builder;Landroid/hardware/camera2/CaptureRequest\$Key;Ljava/lang/Object;\)V))"
        )

        def _repl_ae(m):
            nonlocal total
            total += 1
            val_reg = m.group(5) or m.group(7)
            return (
                f"{m.group(1)}"
                f"    # STARLIGHT_AE_FPS_HOOK\n"
                f"    invoke-static/range {{{val_reg} .. {val_reg}}}, {SL_HAL}->adjustFpsRangeObj(Ljava/lang/Object;)Ljava/lang/Object;\n"
                f"    move-result-object {val_reg}\n"
                f"    {m.group(3)}"
            )

        text = ae_pat.sub(_repl_ae, text)

    # 14b. Video Quality / FPS selector component (unobfuscated + R8-obfuscated fallbacks)
    is_vid_quality_cls = (
        "ComponentConfigVideoQuality" in file_name
        or '"pref_camera_video_quality"' in text
        or ('"6,60"' in text and '"8,60"' in text)
        or ('"5,60"' in text and '"6,60"' in text)
        or ('0x63c' in text and '0x83c' in text)
        or ('0x678' in text and '0x5f0' in text)
    )
    if is_vid_quality_cls:
        if "STARLIGHT_VIDEO_FPS_SEL" not in text:
            if "setComponentValue(ILjava/lang/String;)V" in text:
                text, c = inject_at_method_entry(
                    text,
                    r"setComponentValue\(ILjava/lang/String;\)V",
                    f"    invoke-static/range {{p2 .. p2}}, {SL_HAL}->onVideoFpsSelected(Ljava/lang/String;)V",
                    0,
                    "STARLIGHT_VIDEO_FPS_SEL",
                )
                total += c
            # R8-obfuscated subclass methods (e.g. v(ILjava/lang/String;)V calling super.setComponentValue)
            if "STARLIGHT_VIDEO_FPS_SEL" not in text:
                r8_set_pat = re.compile(
                    r"(^\.method\s+[^\n]*\b[A-Za-z0-9_$]+\(ILjava/lang/String;\)V[ \t]*\n)(.*?)(^\.end method)",
                    re.MULTILINE | re.DOTALL,
                )

                def _repl_r8_set(m):
                    nonlocal total
                    header, body, footer = m.group(1), m.group(2), m.group(3)
                    if " abstract " in header or " native " in header or " static " in header:
                        return m.group(0)
                    if "invoke-super" not in body or "setComponentValue(ILjava/lang/String;)V" not in body:
                        return m.group(0)
                    lines = body.splitlines(keepends=True)
                    insert_idx = 0
                    in_ann = False
                    for idx, line in enumerate(lines):
                        s = line.strip()
                        if s.startswith(".annotation"):
                            in_ann = True
                            insert_idx = idx + 1
                            continue
                        if in_ann:
                            insert_idx = idx + 1
                            if s == ".end annotation":
                                in_ann = False
                            continue
                        if s == "" or s.startswith((".locals", ".registers", ".param", ".end param", ".prologue")):
                            insert_idx = idx + 1
                            continue
                        break
                    lines.insert(
                        insert_idx,
                        f"    # STARLIGHT_VIDEO_FPS_SEL\n"
                        f"    invoke-static/range {{p2 .. p2}}, {SL_HAL}->onVideoFpsSelected(Ljava/lang/String;)V\n",
                    )
                    total += 1
                    return header + "".join(lines) + footer

                text = r8_set_pat.sub(_repl_r8_set, text)

        if "STARLIGHT_VIDEO_4K60_UNLOCK" not in text:
            fps_gate_pat = re.compile(
                r"(^\.method\s+[^\n]*\b(?:isSupport4k60|isSupportVideo60fps|isSupport1080p60|isSupportHighFps|isSupportFps60|isSupport4K60|isSupport120fps|isSupport240fps)\([^)]*\)Z[ \t]*\n)(.*?)(^\.end method)",
                re.MULTILINE | re.DOTALL,
            )

            def _repl_vid_fps(m):
                nonlocal total
                header, body, footer = m.group(1), m.group(2), m.group(3)
                if " abstract " in header or " native " in header:
                    return m.group(0)
                ann_block = _extract_method_annotations(body)
                total += 1
                new_body = (
                    "    .locals 1\n"
                    f"{ann_block}"
                    "    # STARLIGHT_VIDEO_4K60_UNLOCK\n"
                    f"    invoke-static {{}}, {SL_GLASS}->is4k60Unlocked()Z\n"
                    "    move-result v0\n"
                    "    return v0\n"
                )
                return header + new_body + footer

            text = fps_gate_pat.sub(_repl_vid_fps, text)

            # R8-obfuscated video FPS capability gate fallback (e.g. s(IILea/c;)Z checking 0x83c/0x63c/0x678/0x5f0 or CamcorderProfile)
            if "STARLIGHT_VIDEO_4K60_UNLOCK" not in text:
                r8_fps_pat = re.compile(
                    r"(^\.method\s+[^\n]*\([^)]*\)Z[ \t]*\n)(.*?)(^\.end method)",
                    re.MULTILINE | re.DOTALL,
                )

                def _repl_r8_vid_fps(m):
                    nonlocal total
                    header, body, footer = m.group(1), m.group(2), m.group(3)
                    if " abstract " in header or " native " in header:
                        return m.group(0)
                    if "iput" in body or "sput" in body:
                        return m.group(0)
                    hex_hits = sum(1 for tok in ("0x83c", "0x63c", "0x53c", "0x678", "0x5f0") if tok in body)
                    has_cap_anchor = (
                        hex_hits >= 2
                        or "CamcorderProfile;->hasProfile" in body
                        or "getHighSpeedVideoSizes" in body
                        or '"4k60"' in body.lower()
                        or '"60fps"' in body.lower()
                    )
                    if not has_cap_anchor:
                        return m.group(0)
                    ann_block = _extract_method_annotations(body)
                    total += 1
                    new_body = (
                        "    .locals 1\n"
                        f"{ann_block}"
                        "    # STARLIGHT_VIDEO_4K60_UNLOCK\n"
                        f"    invoke-static {{}}, {SL_GLASS}->is4k60Unlocked()Z\n"
                        "    move-result v0\n"
                        "    return v0\n"
                    )
                    return header + new_body + footer

                text = r8_fps_pat.sub(_repl_r8_vid_fps, text)

    # 14c. VideoModule.updateVideoStabilization -> StarlightHalGuard.resolveVideoEis(Z)Z
    if (file_name == "VideoModule.smali" or "updateVideoStabilization(" in text) and "STARLIGHT_VIDEO_FOV_EIS" not in text:
        eis_pat = re.compile(
            r"(^\.method\s+[^\n]*\bupdateVideoStabilization\((L[^;]+;)?Z\)V[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_eis(m):
            nonlocal total
            header, obj_arg, body, footer = m.group(1), m.group(2), m.group(3), m.group(4)
            if " abstract " in header or " native " in header:
                return m.group(0)
            z_reg = "p2" if obj_arg else "p1"
            snippet = (
                f"    invoke-static/range {{{z_reg} .. {z_reg}}}, {SL_HAL}->resolveVideoEis(Z)Z\n"
                f"    move-result {z_reg}"
            )
            lines = body.splitlines(keepends=True)
            insert_idx = 0
            in_ann = False
            for idx, line in enumerate(lines):
                s = line.strip()
                if s.startswith(".annotation"):
                    in_ann = True
                    insert_idx = idx + 1
                    continue
                if in_ann:
                    insert_idx = idx + 1
                    if s == ".end annotation":
                        in_ann = False
                    continue
                if s == "" or s.startswith((".locals", ".registers", ".param", ".end param", ".prologue")):
                    insert_idx = idx + 1
                    continue
                break
            lines.insert(insert_idx, f"    # STARLIGHT_VIDEO_FOV_EIS\n{snippet}\n")
            total += 1
            return header + "".join(lines) + footer

        text = eis_pat.sub(_repl_eis, text)

    return text, total


def patch_beauty_ai_and_obfu_res(text: str, file_name: str, norm_path: str):
    """
    15. Photo/Portrait/Video Beauty Pencil Icon, Photo AI Camera & obfu_res Crash Guard:
      - Unlocks Beauty/Shine/Portrait/Filter/VideoBeauty checks in ComponentRunningShine,
        TypeElementsBeauty, FragmentBeauty, and Portrait beauty components.
      - Unlocks AI Scene capability checks in ComponentConfigAi / AiScene components.
      - Guards obfu_res/ AssetManager.open() calls in drawable loaders against FileNotFoundException
        (strictly skips u8/c.smali to preserve ART verification!).
    """
    total = 0

    # 15a. Photo / Portrait / Video Beauty & Filter pencil icon unlock (unobfuscated + R8 content-anchor fallback)
    beauty_targets = (
        "ComponentRunningShine.smali",
        "TypeElementsBeauty.smali",
        "FragmentBeauty.smali",
        "ComponentRunningPortrait",
        "ComponentConfigBeauty",
    )
    is_beauty_cls = (
        any(t in file_name for t in beauty_targets)
        or '"pref_beautify_' in text
        or '"shine_type"' in text
        or '"TYPE_SHINE_' in text
        or '"pref_camera_face_beauty' in text
    )
    if is_beauty_cls and "STARLIGHT_BEAUTY_UNLOCK" not in text:
        bty_pat = re.compile(
            r"(^\.method\s+public\s+(?:final\s+)?(?:isSupportBeauty|isBeautySupported|isSupportMakeups|"
            r"isSupportSkinColor|isSupportBeautyBody|isSupportVideoBeauty|isSupportFrontBeauty|"
            r"isSupportRearBeauty|isSupportPortraitBeauty|isSupportPortraitLighting|"
            r"isSupportPortraitFilter|isSupportFilter|isSupportShine)\(\)Z[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _inject_beauty_guard(header: str, body: str, footer: str):
            nonlocal total
            body = bump_locals(body, 1)
            total += 1
            lbl = f":sl_bty_orig_{total}"
            snippet = (
                f"    # STARLIGHT_BEAUTY_UNLOCK\n"
                f"    invoke-static {{}}, {SL_FILTER}->isBeautyUnlockEnabled()Z\n"
                f"    move-result v0\n"
                f"    if-eqz v0, {lbl}\n"
                f"    const/4 v0, 0x1\n"
                f"    return v0\n"
                f"    {lbl}\n"
            )
            lines = body.splitlines(keepends=True)
            insert_idx = 0
            in_ann = False
            for idx, line in enumerate(lines):
                s = line.strip()
                if s.startswith(".annotation"):
                    in_ann = True
                    insert_idx = idx + 1
                    continue
                if in_ann:
                    insert_idx = idx + 1
                    if s == ".end annotation":
                        in_ann = False
                    continue
                if s == "" or s.startswith((".locals", ".registers", ".param", ".end param", ".prologue")):
                    insert_idx = idx + 1
                    continue
                break
            lines.insert(insert_idx, snippet)
            return header + "".join(lines) + footer

        def _repl_bty(m):
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if " abstract " in header or " native " in header:
                return m.group(0)
            return _inject_beauty_guard(header, body, footer)

        text = bty_pat.sub(_repl_bty, text)

        # R8-obfuscated Beauty/Portrait/Filter ()Z capability check fallback
        if "STARLIGHT_BEAUTY_UNLOCK" not in text:
            r8_bty_pat = re.compile(
                r"(^\.method\s+public\s+(?:final\s+)?[A-Za-z0-9_$]+\(\)Z[ \t]*\n)(.*?)(^\.end method)",
                re.MULTILINE | re.DOTALL,
            )

            def _repl_r8_bty(m):
                header, body, footer = m.group(1), m.group(2), m.group(3)
                if " abstract " in header or " native " in header or "iput" in body or "sput" in body:
                    return m.group(0)
                if any(
                    tok in body
                    for tok in (
                        '"pref_beautify_',
                        '"shine_type"',
                        '"portrait_beauty"',
                        '"skin_beauty"',
                        '"support_camera_skin_beauty"',
                        "FeatureParser;->getBoolean",
                    )
                ):
                    return _inject_beauty_guard(header, body, footer)
                return m.group(0)

            text = r8_bty_pat.sub(_repl_r8_bty, text)

    # 15b. Photo AI Camera (ASD) unlock (unobfuscated + R8 content-anchor fallback)
    is_ai_cls = (
        "ComponentConfigAi" in file_name
        or "AiScene" in file_name
        or '"pref_camera_ai_scene_mode_key"' in text
        or '"pref_camera_ai_scene"' in text
    )
    if is_ai_cls and "STARLIGHT_AI_SCENE_UNLOCK" not in text:
        ai_pat = re.compile(
            r"(^\.method\s+public\s+(?:final\s+)?(?:isSupportAiScene|isAiSceneSupported|isSupportAiEnhancedVideo|isSupportAsd)\(\)Z[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_ai(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if " abstract " in header or " native " in header:
                return m.group(0)
            ann_block = _extract_method_annotations(body)
            total += 1
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_AI_SCENE_UNLOCK\n"
                '    const-string v0, "ai_scene"\n'
                f"    invoke-static {{v0}}, {SL_COMPAT}->isSweetModeEnabled(Ljava/lang/String;)Z\n"
                "    move-result v0\n"
                "    return v0\n"
            )
            return header + new_body + footer

        text = ai_pat.sub(_repl_ai, text)

        # R8-obfuscated AI Scene ()Z support gate fallback
        if "STARLIGHT_AI_SCENE_UNLOCK" not in text:
            r8_ai_pat = re.compile(
                r"(^\.method\s+public\s+(?:final\s+)?[A-Za-z0-9_$]+\(\)Z[ \t]*\n)(.*?)(^\.end method)",
                re.MULTILINE | re.DOTALL,
            )

            def _repl_r8_ai(m):
                header, body, footer = m.group(1), m.group(2), m.group(3)
                if " abstract " in header or " native " in header or "iput" in body or "sput" in body:
                    return m.group(0)
                if any(
                    tok in body
                    for tok in (
                        '"pref_camera_ai_scene_mode_key"',
                        '"support_camera_ai"',
                        "FeatureParser;->getBoolean",
                    )
                ):
                    return _repl_ai(m)
                return m.group(0)

            text = r8_ai_pat.sub(_repl_r8_ai, text)

    # 15c. obfu_res/ missing filter-thumbnail FileNotFoundException guard (NEVER touch u8/c.smali!)
    if (
        not norm_path.endswith("/u8/c.smali")
        and '"obfu_res' in text
        and "Landroid/content/res/AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;" in text
        and "STARLIGHT_OBFU_RES_GUARD" not in text
    ):
        # Guard any static Drawable loader calling AssetManager.open(String) on obfu_res assets.
        # CRITICAL ART VERIFIER RULE: R8 frequently reuses parameter register p1 (originally int resId)
        # to hold the String path "obfu_res/..." (e.g. x8.a.c). NEVER read p0/p1 in the catch handler!
        # Only the live String argument register passed to AssetManager.open() is guaranteed valid on
        # the throw edge (or 0-arg fallback when move-result-object aliases path_reg).
        open_pat = re.compile(
            r"^([ \t]*)(invoke-virtual(?:/range)?\s+\{([^}]+)\},\s*Landroid/content/res/AssetManager;->open\(Ljava/lang/String;\)Ljava/io/InputStream;)\s*\n([ \t]*move-result-object\s+([vp]\d+))",
            re.MULTILINE,
        )
        m_pat = re.compile(
            r"(^\.method\s+public\s+static\s+(?:final\s+)?[A-Za-z0-9_$]+\(Landroid/content/res/Resources;I[^)]*\)Landroid/graphics/drawable/Drawable;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_obfu_method(mm):
            nonlocal total
            header, body, footer = mm.group(1), mm.group(2), mm.group(3)
            if "AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;" not in body:
                return mm.group(0)
            body = bump_locals(body, 1)

            def _wrap_open(om):
                nonlocal total
                indent, open_invoke, reg_spec, move_stmt, out_reg = (
                    om.group(1),
                    om.group(2),
                    om.group(3),
                    om.group(4),
                    om.group(5),
                )
                regs = _expand_smali_regs(reg_spec)
                path_reg = regs[-1] if len(regs) >= 2 else None
                total += 1
                lbl_s = f":try_start_sl_obfu_{total}"
                lbl_e = f":try_end_sl_obfu_{total}"
                lbl_c = f":catch_sl_obfu_{total}"
                lbl_ok = f":cond_sl_obfu_ok_{total}"
                if path_reg and path_reg != out_reg:
                    fb_call = (
                        f"{indent}invoke-static/range {{{path_reg} .. {path_reg}}}, "
                        f"{SL_FILTER}->safeFallbackDrawableForAsset(Ljava/lang/String;)Landroid/graphics/drawable/Drawable;"
                    )
                else:
                    fb_call = (
                        f"{indent}invoke-static {{}}, "
                        f"{SL_FILTER}->safeFallbackDrawable()Landroid/graphics/drawable/Drawable;"
                    )
                return (
                    f"{indent}# STARLIGHT_OBFU_RES_GUARD\n"
                    f"{indent}{lbl_s}\n"
                    f"{indent}{open_invoke}\n"
                    f"{indent}{lbl_e}\n"
                    f"{indent}.catch Ljava/lang/Throwable; {{{lbl_s} .. {lbl_e}}} {lbl_c}\n"
                    f"{move_stmt}\n"
                    f"{indent}goto {lbl_ok}\n"
                    f"{indent}{lbl_c}\n"
                    f"{fb_call}\n"
                    f"{indent}move-result-object v0\n"
                    f"{indent}return-object v0\n"
                    f"{indent}{lbl_ok}"
                )

            new_body = open_pat.sub(_wrap_open, body, count=1)
            return header + new_body + footer

        text = m_pat.sub(_repl_obfu_method, text)

    return text, total


def patch_camera_snap_watchdog(text: str, file_name: str):
    """
    16. Night & Ultra HD Shutter Freeze Watchdog:
    Hooks CameraSnapView.setClickEnable(Z)V -> StarlightGlass.onShutterClickStateChanged(View, boolean)
    so a shutter button stuck disabled after capture recovers automatically (zero extra locals).
    """
    if file_name != "CameraSnapView.smali" or "setClickEnable(Z)V" not in text:
        return text, 0
    return inject_at_method_entry(
        text,
        r"setClickEnable\(Z\)V",
        f"    invoke-static/range {{p0 .. p1}}, {SL_GLASS}->onShutterClickStateChanged(Landroid/view/View;Z)V",
        0,
        "STARLIGHT_SHUTTER_WATCHDOG",
    )


def patch_docs_and_dynamic_feature_bypass(text: str, file_name: str):
    """
    17. Documents Mode ("Install Gallery Editor" Bypass) & Vlog Offline Dynamic-Feature Bypass:
      - Bypasses com.miui.mediaeditor package/install availability checks so Documents mode
        uses Leica v6.4's built-in on-device scanner & crop directly on ColorOS 17.
      - Bypasses MultiFeatureManager / SplitInstall / FeatureInstall online CDN download checks
        so Vlog and Short Video open offline cleanly without "Download failed / Network error".
    """
    total = 0

    # 17a. Documents Mode / Gallery Editor: bypass com.miui.mediaeditor installed/version checks
    if '"com.miui.mediaeditor"' in text:
        me_pat = re.compile(
            r"(^\.method\s+[^\n]*\b(?:isMediaEditor\w*|isSupportMediaEditor\w*|hasMediaEditor\w*|isInstallMediaEditor\w*|checkMediaEditor\w*|isGalleryEditor\w*)\([^)]*\)Z[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_me(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if " abstract " in header or " native " in header or "STARLIGHT_MEDIAEDITOR_BYPASS" in body:
                return m.group(0)
            ann_block = _extract_method_annotations(body)
            total += 1
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_MEDIAEDITOR_BYPASS\n"
                f"    invoke-static {{}}, {SL_COMPAT}->isMediaEditorAvailable()Z\n"
                "    move-result v0\n"
                "    return v0\n"
            )
            return header + new_body + footer

        text = me_pat.sub(_repl_me, text)

        # Fallback: any pure boolean PackageManager availability predicate for "com.miui.mediaeditor"
        _PM_QUERY_TOKENS = (
            "getPackageInfo",
            "getApplicationInfo",
            "getLaunchIntentForPackage",
            "queryIntentActivities",
            "resolveActivity",
            "getApplicationEnabledSetting",
            "isPackageAvailable",
            "getPackageGids",
            "PackageManager;->",
        )
        _LAUNCH_SIDE_EFFECT_TOKENS = (
            "startActivity",
            "startService",
            "sendBroadcast",
            "bindService",
        )

        pm_pat = re.compile(
            r"(^\.method\s+[^\n]*\([^)]*\)Z[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_pm_me(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if " abstract " in header or " native " in header or "STARLIGHT_MEDIAEDITOR_BYPASS" in body:
                return m.group(0)
            if '"com.miui.mediaeditor"' not in body:
                return m.group(0)
            if not any(tok in body for tok in _PM_QUERY_TOKENS):
                return m.group(0)
            if any(tok in body for tok in _LAUNCH_SIDE_EFFECT_TOKENS):
                return m.group(0)
            ann_block = _extract_method_annotations(body)
            total += 1
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_MEDIAEDITOR_BYPASS\n"
                f"    invoke-static {{}}, {SL_COMPAT}->isMediaEditorAvailable()Z\n"
                "    move-result v0\n"
                "    return v0\n"
            )
            return header + new_body + footer

        text = pm_pat.sub(_repl_pm_me, text)

        # Int / Long versionCode getters querying "com.miui.mediaeditor"
        ver_pat = re.compile(
            r"(^\.method\s+[^\n]*\([^)]*\)([IJ])[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_ver_me(m):
            nonlocal total
            header, ret_type, body, footer = m.group(1), m.group(2), m.group(3), m.group(4)
            if " abstract " in header or " native " in header or "STARLIGHT_MEDIAEDITOR_BYPASS" in body:
                return m.group(0)
            if '"com.miui.mediaeditor"' not in body:
                return m.group(0)
            if not any(tok in body for tok in ("->versionCode:I", "->getLongVersionCode()J", "->longVersionCode:J")):
                return m.group(0)
            if any(tok in body for tok in _LAUNCH_SIDE_EFFECT_TOKENS):
                return m.group(0)
            ann_block = _extract_method_annotations(body)
            total += 1
            if ret_type == "J":
                new_body = (
                    "    .locals 2\n"
                    f"{ann_block}"
                    "    # STARLIGHT_MEDIAEDITOR_BYPASS\n"
                    f"    invoke-static {{}}, {SL_COMPAT}->getMediaEditorLongVersionCode()J\n"
                    "    move-result-wide v0\n"
                    "    return-wide v0\n"
                )
            else:
                new_body = (
                    "    .locals 1\n"
                    f"{ann_block}"
                    "    # STARLIGHT_MEDIAEDITOR_BYPASS\n"
                    f"    invoke-static {{}}, {SL_COMPAT}->getMediaEditorVersionCode()I\n"
                    "    move-result v0\n"
                    "    return v0\n"
                )
            return header + new_body + footer

        text = ver_pat.sub(_repl_ver_me, text)

    # 17b. Vlog / Short Video / Dynamic Feature offline install bypass (unobfuscated + R8 string-anchor fallback)
    is_feat_mgr = (
        any(tok in file_name for tok in ("MultiFeatureManager", "FeatureInstall", "DynamicFeature", "SplitInstall"))
        or "hasFeatureInstalled(Ljava/lang/String;)Z" in text
        or "isFeatureInstalled(Ljava/lang/String;)Z" in text
        or '"com.xiaomi.camera.vlog"' in text
        or '"install_dynamic_feature"' in text
        or "SplitInstallManager" in text
    )
    if is_feat_mgr and "STARLIGHT_DYNAMIC_FEATURE_BYPASS" not in text:
        inst_pat = re.compile(
            r"(^\.method\s+[^\n]*\b(?:hasFeatureInstalled|isFeatureInstalled|isFeatureDownloaded|isModuleInstalled)\(Ljava/lang/String;\)Z[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_inst(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if " abstract " in header or " native " in header:
                return m.group(0)
            ann_block = _extract_method_annotations(body)
            str_reg = "p0" if " static " in header else "p1"
            total += 1
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_DYNAMIC_FEATURE_BYPASS\n"
                f"    invoke-static/range {{{str_reg} .. {str_reg}}}, {SL_COMPAT}->isDynamicFeatureInstalled(Ljava/lang/String;)Z\n"
                "    move-result v0\n"
                "    return v0\n"
            )
            return header + new_body + footer

        text = inst_pat.sub(_repl_inst, text)

        need_dl_pat = re.compile(
            r"(^\.method\s+[^\n]*\b(?:needDownload|isNeedDownload|isFeatureNeedDownload)\([^)]*\)Z[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_need_dl(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if " abstract " in header or " native " in header:
                return m.group(0)
            ann_block = _extract_method_annotations(body)
            total += 1
            new_body = (
                "    .locals 1\n"
                f"{ann_block}"
                "    # STARLIGHT_DYNAMIC_FEATURE_BYPASS\n"
                f"    invoke-static {{}}, {SL_COMPAT}->shouldSkipDynamicFeatureDownload()Z\n"
                "    move-result v0\n"
                "    xor-int/lit8 v0, v0, 0x1\n"
                "    return v0\n"
            )
            return header + new_body + footer

        text = need_dl_pat.sub(_repl_need_dl, text)

        # R8-obfuscated dynamic-feature install check fallback
        if "STARLIGHT_DYNAMIC_FEATURE_BYPASS" not in text:
            r8_feat_pat = re.compile(
                r"(^\.method\s+[^\n]*\b[A-Za-z0-9_$]+\(Ljava/lang/String;\)Z[ \t]*\n)(.*?)(^\.end method)",
                re.MULTILINE | re.DOTALL,
            )

            def _repl_r8_inst(m):
                header, body, footer = m.group(1), m.group(2), m.group(3)
                if " abstract " in header or " native " in header:
                    return m.group(0)
                if any(
                    tok in body
                    for tok in (
                        "getInstalledModules",
                        "SplitInstallManager",
                        '"com.xiaomi.camera.vlog"',
                        '"install_dynamic_feature"',
                    )
                ):
                    return _repl_inst(m)
                return m.group(0)

            text = r8_feat_pat.sub(_repl_r8_inst, text)

    return text, total


def main():
    ap = argparse.ArgumentParser(description="Pure Stock-UI Leica Camera v6.4 smali patcher")
    ap.add_argument("decode_dir", help="Apktool decoded directory containing smali* folders")
    args = ap.parse_args()

    decode_dir = Path(args.decode_dir)
    if not decode_dir.is_dir():
        print(f"ERROR: decode_dir does not exist: {decode_dir}", file=sys.stderr)
        sys.exit(2)

    smali_files = list(iter_smali_files(decode_dir))
    print(f"[patch_leica_64] Scanning {len(smali_files)} smali files (Pure Stock UI + ColorOS 17 Full Fix)...")

    stats = {
        "containsTarget_a17": 0,
        "vendorKeys_highSpeed_sat": 0,
        "vendorTag_fallback_bridge": 0,
        "a17_res_mgr_throw_guard": 0,
        "coloros_feature_compat": 0,
        "w7_mode_gates": 0,
        "module_entry_support": 0,
        "multi_lens_container_bridge": 0,
        "video_fps_and_fov_pipeline": 0,
        "beauty_ai_and_obfu_res": 0,
        "shutter_freeze_watchdog": 0,
        "docs_and_vlog_bypass": 0,
        "candySdk_lut_guard": 0,
        "activity_base": 0,
        "base_module": 0,
        "settings_general": 0,
        "settings_video": 0,
        "miui_camera_sound": 0,
        "media_recorder_pro_video": 0,
    }
    w7_matched_classes = []
    discovered_module_entries = []
    modified_files = 0
    modified_dex_dirs = set()
    activity_base_already_patched = False

    def record_modified(file_path: Path):
        nonlocal modified_files
        modified_files += 1
        try:
            rel = file_path.relative_to(decode_dir)
            if rel.parts and rel.parts[0].startswith("smali"):
                modified_dex_dirs.add(rel.parts[0])
        except ValueError:
            pass

    for p in smali_files:
        norm = p.as_posix()
        # Only skip our own injected com.starlight.camera shims; scan base APK /com/miui/ helpers too!
        if "/com/starlight/camera/" in norm:
            continue
        try:
            orig = p.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue

        cur = orig
        cur, c = patch_contains_target(cur)
        stats["containsTarget_a17"] += c

        cur, c = patch_vendor_keys_and_highspeed(cur, norm)
        stats["vendorKeys_highSpeed_sat"] += c

        cur, c = patch_vendor_tag_fallback_bridge(cur, p.name)
        stats["vendorTag_fallback_bridge"] += c

        cur, c = patch_a17_resources_manager_guard(cur)
        stats["a17_res_mgr_throw_guard"] += c

        cur, c = patch_coloros_feature_compat(cur)
        stats["coloros_feature_compat"] += c

        cur, c = patch_w7_feature_gates(cur, norm, w7_matched_classes)
        stats["w7_mode_gates"] += c

        cur, c = patch_module_entry_support(cur, p.name, discovered_module_entries)
        stats["module_entry_support"] += c

        cur, c = patch_multi_lens_container_bridge(cur)
        stats["multi_lens_container_bridge"] += c

        cur, c = patch_video_fps_and_fov_pipeline(cur, p.name)
        stats["video_fps_and_fov_pipeline"] += c

        cur, c = patch_beauty_ai_and_obfu_res(cur, p.name, norm)
        stats["beauty_ai_and_obfu_res"] += c

        cur, c = patch_camera_snap_watchdog(cur, p.name)
        stats["shutter_freeze_watchdog"] += c

        cur, c = patch_docs_and_dynamic_feature_bypass(cur, p.name)
        stats["docs_and_vlog_bypass"] += c

        cur, c = patch_candy_lut(cur)
        stats["candySdk_lut_guard"] += c

        cur, c = patch_media_recorder_pro_video(cur)
        stats["media_recorder_pro_video"] += c

        if norm.endswith("/com/android/camera/ActivityBase.smali"):
            if "STARLIGHT_ON_CREATE" in cur:
                activity_base_already_patched = True
            cur, c = patch_activity_base(cur)
            stats["activity_base"] += c
        elif norm.endswith("/com/android/camera/module/BaseModule.smali") or p.name == "BaseModule.smali":
            cur, c = patch_base_module(cur)
            stats["base_module"] += c
        elif p.name in (
            "CameraCommonPreferenceFragment.smali",
            "CameraPreferenceFragment.smali",
            "CameraSettingPreferenceFragment.smali",
        ):
            cur, c = patch_settings_fragment(cur, is_video=False)
            stats["settings_general"] += c
        elif p.name in (
            "CameraCamcorderPreferenceFragment.smali",
            "VideoPreferenceFragment.smali",
            "CamcorderPreferenceFragment.smali",
        ):
            cur, c = patch_settings_fragment(cur, is_video=True)
            stats["settings_video"] += c
        elif p.name == "MiuiCameraSound.smali" or (
            "MediaActionSound" in cur and "playSound(I" in cur
        ):
            cur, c = patch_camera_sound(cur)
            stats["miui_camera_sound"] += c

        if cur != orig:
            p.write_text(cur, encoding="utf-8")
            record_modified(p)

    # Fallback pass if Leica v6.4 renamed ActivityBase or Settings PreferenceFragment classes
    if stats["activity_base"] == 0 or stats["settings_general"] == 0 or stats["settings_video"] == 0:
        for p in smali_files:
            norm = p.as_posix()
            if "/com/starlight/camera/" in norm:
                continue
            try:
                orig = p.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            cur = orig

            if stats["activity_base"] == 0 and norm.endswith("/com/android/camera/Camera.smali"):
                if "STARLIGHT_ON_CREATE" in cur:
                    activity_base_already_patched = True
                cur, c = patch_activity_base(cur)
                stats["activity_base"] += c

            is_pref_frag = (
                "PreferenceFragment" in cur
                and (
                    "onCreatePreferences(Landroid/os/Bundle;Ljava/lang/String;)V" in cur
                    or "updatePreferences()V" in cur
                )
            )
            if is_pref_frag:
                if stats["settings_general"] == 0 and any(
                    k in cur
                    for k in (
                        '"pref_camera_recordlocation_key"',
                        '"pref_camera_sound_key"',
                        '"pref_camera_watermark_key"',
                    )
                ):
                    cur, c = patch_settings_fragment(cur, is_video=False)
                    stats["settings_general"] += c
                elif stats["settings_video"] == 0 and any(
                    k in cur
                    for k in (
                        '"pref_video_encoder_key"',
                        '"pref_video_encoder"',
                        '"pref_camera_video_encoder"',
                        '"pref_dolby_vision"',
                        '"pref_video_quality_key"',
                        '"pref_camera_video_sat_enable_key"',
                        '"pref_video_tag_key"',
                    )
                ):
                    cur, c = patch_settings_fragment(cur, is_video=True)
                    stats["settings_video"] += c

            if cur != orig:
                p.write_text(cur, encoding="utf-8")
                record_modified(p)

    manifest_file = decode_dir / ".starlight_modified_dex.txt"
    manifest_file.write_text("\n".join(sorted(modified_dex_dirs)) + ("\n" if modified_dex_dirs else ""), encoding="utf-8")

    print("\n=== Starlight Leica Camera v6.4 Hook Verification Report (Pure Stock UI) ===")
    for k, v in stats.items():
        status = "MATCHED" if v > 0 else "SKIPPED"
        print(f"  {k:<28s} : {status:<8s} ({v} site(s))")
    print(f"Matched w7 feature/facade : {w7_matched_classes}")
    print(f"Discovered *ModuleEntry   : {len(discovered_module_entries)} ({', '.join(sorted(discovered_module_entries))})")
    print(f"Total modified smali files: {modified_files}")
    print(f"Modified DEX folders      : {sorted(modified_dex_dirs)}")
    print("===========================================================================\n")

    if stats["activity_base"] == 0 and not activity_base_already_patched:
        print("WARNING: Neither ActivityBase.smali nor Camera.smali was hooked — check package layout in Leica v6.4!", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
