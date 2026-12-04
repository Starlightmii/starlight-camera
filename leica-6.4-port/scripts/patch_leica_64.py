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


def patch_vendor_keys_and_highspeed(text: str):
    """2. Android 17 getAllVendorKeys, createHighSpeedRequestList & SessionConfiguration SAT guards."""
    total = 0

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
    "supernight",
    "ultrawide",
    "uwcamera",
    "macro",
    "standalonemacro",
    "opticalzoom",
    "panorama",
    "document",
    "slowmotion",
    "fastmotion",
    "provideo",
    "longexposure",
    "slowshutter",
    "ultrapixel",
    "highres",
    "pixel64",
    "pixel108",
    "superresolution",
    "moremode",
    "beauty",
    "supportsat",
    "satzoom",
    "sat_zoom",
    "liveshot",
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
    "fun",
    "shortvideo",
    "milive",
    "wideselfie",
    "polaroid",
    "watermark",
    "dualvideo",
    "dualcam",
    # MIVI-guarded entries (routed to isMiviModeEnabled -> false unless MIVI libs/toggle)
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
    "vlog",
    "subvv",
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
            r"^([ \t]*)invoke-static\s+\{([^}]+)\},\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;Ljava/lang/String;\)Ljava/lang/String;",
            re.MULTILINE,
        )
        sp1_pat = re.compile(
            r"^([ \t]*)invoke-static\s+\{([^}]+)\},\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;\)Ljava/lang/String;",
            re.MULTILINE,
        )

        def _repl_w7_sp2(m):
            nonlocal total
            total += 1
            return f"{m.group(1)}# STARLIGHT_W7_SYSPROP\n{m.group(1)}invoke-static {{{m.group(2)}}}, {SL_COMPAT}->getW7SystemProp(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;"

        def _repl_w7_sp1(m):
            nonlocal total
            total += 1
            return f"{m.group(1)}# STARLIGHT_W7_SYSPROP\n{m.group(1)}invoke-static {{{m.group(2)}}}, {SL_COMPAT}->getW7SystemProp(Ljava/lang/String;)Ljava/lang/String;"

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


def patch_candy_lut(text: str):
    """3. Guard CandySDK.setLutBitmap against Android 17 libMiFilterSDK SIGSEGV."""
    if "setLutBitmap(JLandroid/graphics/Bitmap;" not in text or "STARLIGHT_LUT_GUARD" in text:
        return text, 0
    pat = re.compile(
        r"^([ \t]*)(invoke-(?:virtual|static|direct|interface)\s+\{([^}]+)\},\s*(L[^;]+;->setLutBitmap\(JLandroid/graphics/Bitmap;I?\)V))",
        re.MULTILINE,
    )
    count = 0

    def _repl(m):
        nonlocal count
        indent, full_invoke, reg_list = m.group(1), m.group(2), m.group(3)
        regs = [r.strip() for r in reg_list.split(",")]
        is_static = full_invoke.startswith("invoke-static")
        bmp_idx = 2 if is_static else 3
        if len(regs) <= bmp_idx:
            return m.group(0)
        bmp_reg = regs[bmp_idx]
        count += 1
        lbl = f":sl_lut_skip_{count}"
        return (
            f"{indent}# STARLIGHT_LUT_GUARD\n"
            f"{indent}invoke-static/range {{{bmp_reg} .. {bmp_reg}}}, {SL_FILTER}->prepareNativeLut(Landroid/graphics/Bitmap;)Landroid/graphics/Bitmap;\n"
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


def main():
    ap = argparse.ArgumentParser(description="Pure Stock-UI Leica Camera v6.4 smali patcher")
    ap.add_argument("decode_dir", help="Apktool decoded directory containing smali* folders")
    args = ap.parse_args()

    decode_dir = Path(args.decode_dir)
    if not decode_dir.is_dir():
        print(f"ERROR: decode_dir does not exist: {decode_dir}", file=sys.stderr)
        sys.exit(2)

    smali_files = list(iter_smali_files(decode_dir))
    print(f"[patch_leica_64] Scanning {len(smali_files)} smali files (Pure Stock UI + ColorOS 17 Compat)...")

    stats = {
        "containsTarget_a17": 0,
        "vendorKeys_highSpeed_sat": 0,
        "a17_res_mgr_throw_guard": 0,
        "coloros_feature_compat": 0,
        "w7_mode_gates": 0,
        "module_entry_support": 0,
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
        if "/com/starlight/camera/" in norm or "/miui/util/" in norm or "/com/miui/" in norm:
            continue
        try:
            orig = p.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue

        cur = orig
        cur, c = patch_contains_target(cur)
        stats["containsTarget_a17"] += c

        cur, c = patch_vendor_keys_and_highspeed(cur)
        stats["vendorKeys_highSpeed_sat"] += c

        cur, c = patch_a17_resources_manager_guard(cur)
        stats["a17_res_mgr_throw_guard"] += c

        cur, c = patch_coloros_feature_compat(cur)
        stats["coloros_feature_compat"] += c

        cur, c = patch_w7_feature_gates(cur, norm, w7_matched_classes)
        stats["w7_mode_gates"] += c

        cur, c = patch_module_entry_support(cur, p.name, discovered_module_entries)
        stats["module_entry_support"] += c

        cur, c = patch_candy_lut(cur)
        stats["candySdk_lut_guard"] += c

        cur, c = patch_media_recorder_pro_video(cur)
        stats["media_recorder_pro_video"] += c

        if norm.endswith("/com/android/camera/ActivityBase.smali"):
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

    if stats["activity_base"] == 0:
        print("WARNING: Neither ActivityBase.smali nor Camera.smali was hooked — check package layout in Leica v6.4!", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
