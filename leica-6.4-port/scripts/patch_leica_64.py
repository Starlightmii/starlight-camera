#!/usr/bin/env python3
"""
Pure Stock-UI, Signature-Driven Smali Patcher for Xiaomi Leica Camera v6.4 HyperOS (ColorOS 17 / Android 17).

Zero UI or icon modifications — leaves Leica v6.4's viewfinder, top bar, submenu, shutter,
and launcher icon 100% untouched. Applies ONLY non-visual Android 17 stability, Core Settings,
audio, AI scene, and Pro Video HAL hooks:
  1. Android 17 CaptureRequest.containsTarget(Surface) -> StarlightHalGuard.containsTarget
  2. Android 17 Slow-Mo createHighSpeedRequestList & CameraCharacteristics.getAllVendorKeys guards
  3. Android 17 CandySDK.setLutBitmap ARGB_8888 sanitizer + SIGSEGV crash-sentinel bypass
  4. ActivityBase lifecycle hooks (onCreate / onResume / onPause / onDestroy / onActivityResult)
  5. BaseModule active-module & mode-change hook -> StarlightGlass.onModuleActive
  6. Core Camera Settings injection (General & Video preference fragments)
  7. MiuiCameraSound 11-pack DSP sound interceptor (Stock default) -> StarlightSounds.interceptMiuiSound
  8. AI Scene detection hook -> StarlightObjectTagger.onMiuiAiScene
  9. MediaRecorder bitrate & FPS hooks -> StarlightHalGuard
  10. Android 17 MagicStringResources / ResourcesManager.getOrCreateActivityResourcesStructLocked
      & custom Instrumentation.callActivityOnCreate crash guards (fixes launch crash on ColorOS 17)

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
SL_TAGGER = "Lcom/starlight/camera/StarlightObjectTagger;"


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
    """2. Android 17 getAllVendorKeys & createHighSpeedRequestList guards."""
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

    return text, total


def patch_a17_resources_manager_guard(text: str):
    """10a. Neutralize fatal RuntimeException rethrow in MagicStringResources ResourcesManager hook."""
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
        # Determine return type from method signature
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
                # Check recent preceding lines for RuntimeException constructor (safe outside monitor-exit)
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


def patch_a17_instrumentation_guard(text: str):
    """10b. Guard helper calls inside custom Instrumentation.callActivityOnCreate against Android 17 hidden-API crashes."""
    if ".super Landroid/app/Instrumentation;" not in text or "STARLIGHT_A17_INSTR_GUARD" in text:
        return text, 0
    if "callActivityOnCreate(" not in text:
        return text, 0

    method_pat = re.compile(
        r"(^\.method\s+[^\n]*callActivityOnCreate\(Landroid/app/Activity;Landroid/os/Bundle;(?:Landroid/os/PersistableBundle;)?\)V[^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )
    invoke_void_pat = re.compile(
        r"^([ \t]*)(invoke-(?:static|virtual|direct|interface)(?:/range)?\s+\{[^}]+\},\s*(L[^;]+;->([^(\s]+)\([^)]*\)V))\s*$",
        re.MULTILINE,
    )
    count = 0

    def _repl_method(m):
        nonlocal count
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if " abstract " in header or " native " in header:
            return m.group(0)

        def _wrap_invoke(im):
            nonlocal count
            indent, full_invoke, target, method_name = im.group(1), im.group(2), im.group(3), im.group(4)
            # Never swallow the actual Instrumentation.callActivityOnCreate delegation or framework calls
            if method_name == "callActivityOnCreate":
                return im.group(0)
            if target.startswith(("Landroid/", "Ljava/", "Landroidx/", "Lcom/starlight/")):
                return im.group(0)
            count += 1
            lbl = f"sl_a17_instr_{count}"
            return (
                f"{indent}# STARLIGHT_A17_INSTR_GUARD\n"
                f"{indent}:try_start_{lbl}\n"
                f"{indent}{full_invoke}\n"
                f"{indent}:try_end_{lbl}\n"
                f"{indent}.catch Ljava/lang/Throwable; {{:try_start_{lbl} .. :try_end_{lbl}}} :catch_{lbl}\n"
                f"{indent}:catch_{lbl}"
            )

        new_body = invoke_void_pat.sub(_wrap_invoke, body)
        return header + new_body + footer

    return method_pat.sub(_repl_method, text), count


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
            f"{indent}invoke-static {{{bmp_reg}}}, {SL_FILTER}->prepareNativeLut(Landroid/graphics/Bitmap;)Landroid/graphics/Bitmap;\n"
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
    """6. Inject Starlight General or Video settings into Leica core preference fragments."""
    marker = "STARLIGHT_VIDEO_SETTINGS" if is_video else "STARLIGHT_MAIN_SETTINGS"
    if marker in text:
        return text, 0
    if is_video:
        snippet = f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->injectVideoSettings(Ljava/lang/Object;)V"
    else:
        snippet = f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->injectMainSettings(Ljava/lang/Object;)V"
    min_loc = 0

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
            body = bump_locals(body, min_loc)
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


def patch_ai_scene(text: str):
    """8. Hook AI Scene callbacks -> StarlightObjectTagger.onMiuiAiScene(I)."""
    if "onAiSceneChanged(I)V" not in text and "notifyAiSceneChanged(I)V" not in text:
        return text, 0
    total = 0
    for sig in (r"onAiSceneChanged\(I\)V", r"notifyAiSceneChanged\(I\)V"):
        text, c = inject_at_method_entry(
            text,
            sig,
            f"    invoke-static/range {{p1 .. p1}}, {SL_TAGGER}->onMiuiAiScene(I)V",
            0,
            "STARLIGHT_AI_SCENE_HOOK",
        )
        total += c
    return text, total


def patch_media_recorder_pro_video(text: str):
    """9. Redirect MediaRecorder bitrate & frame-rate setters through StarlightHalGuard."""
    total = 0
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
    print(f"[patch_leica_64] Scanning {len(smali_files)} smali files (Pure Stock UI mode)...")

    stats = {
        "containsTarget_a17": 0,
        "vendorKeys_highSpeed_a17": 0,
        "a17_res_mgr_throw_guard": 0,
        "a17_instrumentation_guard": 0,
        "candySdk_lut_guard": 0,
        "activity_base": 0,
        "base_module": 0,
        "settings_general": 0,
        "settings_video": 0,
        "miui_camera_sound": 0,
        "ai_scene_tagger": 0,
        "media_recorder_pro_video": 0,
    }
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
        if "/com/starlight/camera/" in norm:
            continue
        try:
            orig = p.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue

        cur = orig
        cur, c = patch_contains_target(cur)
        stats["containsTarget_a17"] += c

        cur, c = patch_vendor_keys_and_highspeed(cur)
        stats["vendorKeys_highSpeed_a17"] += c

        cur, c = patch_a17_resources_manager_guard(cur)
        stats["a17_res_mgr_throw_guard"] += c

        cur, c = patch_a17_instrumentation_guard(cur)
        stats["a17_instrumentation_guard"] += c

        cur, c = patch_candy_lut(cur)
        stats["candySdk_lut_guard"] += c

        cur, c = patch_ai_scene(cur)
        stats["ai_scene_tagger"] += c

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
    print(f"Total modified smali files: {modified_files}")
    print(f"Modified DEX folders      : {sorted(modified_dex_dirs)}")
    print("===========================================================================\n")

    if stats["activity_base"] == 0:
        print("WARNING: Neither ActivityBase.smali nor Camera.smali was hooked — check package layout in Leica v6.4!", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
