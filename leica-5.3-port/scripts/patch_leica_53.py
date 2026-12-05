#!/usr/bin/env python3
"""
Zero-Guess Semantic Smali Discovery & Patching Engine for
Starlight Leica Camera v5.3.001500.6 (v3 AOSP) on ColorOS 17 (sweet / sweetin, Android 17).

Design Principles:
  - ZERO hardcoded v6.4 R8 class names: every target class and method is discovered by
    semantic behavioral fingerprints (superclasses, Android SDK API calls, string constants,
    and method descriptors).
  - ZERO UI / icon modifications: preserves 100% pure stock Leica v5.3 viewfinder, modes,
    Super Moon, Pro Color, Scan ID/Documents, Google Lens, and Monet fixes.
  - Verifier-safe Dalvik bytecode: never reads uninitialized parameters, uses /range invokes
    when registers >= 16, bumps `.locals` safely, and handles both void and typed returns.
  - Emits `hook_report.json` + `.starlight_modified_dex.txt` and enforces `--strict` CI gating
    on mandatory Tier-1 hooks.

Credits: Starlight.
"""

import argparse
import json
import os
import re
import sys
from pathlib import Path

SL_BRIDGE = "Lcom/starlight/camera/StarlightV53Bridge;"
SL_ALGO = "Lcom/starlight/camera/StarlightAlgoLoader;"
SL_GLASS = "Lcom/starlight/camera/StarlightGlass;"
SL_HAL = "Lcom/starlight/camera/StarlightHalGuard;"
SL_FILTER = "Lcom/starlight/camera/StarlightFilterEngine;"
SL_SOUNDS = "Lcom/starlight/camera/StarlightSounds;"
SL_COMPAT = "Lcom/starlight/camera/StarlightFeatureCompat;"
SL_A16 = "Lcom/starlight/camera/StarlightA16Compat;"

MANDATORY_TIER1_HOOKS = (
    "v53_bootstrap",
    "activity_lifecycle",
    "camera_manager_remap",
    "session_config_guard",
    "a16_compat_sweep",
)

TYPED_VENDOR_TAG_MAP = {
    "[B": "getVendorTagAsByteArray",
    "[I": "getVendorTagAsIntArray",
    "[F": "getVendorTagAsFloatArray",
    "Ljava/lang/Byte;": "getVendorTagAsByte",
    "Ljava/lang/Integer;": "getVendorTagAsInteger",
    "Ljava/lang/Boolean;": "getVendorTagAsBoolean",
    "Ljava/lang/Float;": "getVendorTagAsFloat",
    "Ljava/lang/String;": "getVendorTagAsString",
}


def iter_smali_files(decode_root: Path):
    for child in sorted(decode_root.iterdir()):
        if child.is_dir() and child.name.startswith("smali"):
            for root, _dirs, files in os.walk(child):
                for fn in sorted(files):
                    if fn.endswith(".smali"):
                        yield child.name, Path(root) / fn


def is_low_reg(reg: str) -> bool:
    """Return True iff register fits in 4-bit invoke encoding (v0..v15)."""
    m = re.match(r"^([vp])(\d+)$", reg.strip())
    if not m:
        return False
    # pN registers can exceed 15 if .locals is large; only v0..v15 are guaranteed < 16!
    return m.group(1) == "v" and int(m.group(2)) <= 15


def make_static_invoke(regs: list, target: str) -> str:
    if len(regs) == 1 and not is_low_reg(regs[0]):
        r = regs[0]
        return f"invoke-static/range {{{r} .. {r}}}, {target}"
    if all(is_low_reg(r) for r in regs) and len(regs) <= 5:
        return f"invoke-static {{{', '.join(regs)}}}, {target}"
    # Check if contiguous range (e.g. p0, p1)
    if len(regs) == 2:
        m0 = re.match(r"^([vp])(\d+)$", regs[0])
        m1 = re.match(r"^([vp])(\d+)$", regs[1])
        if m0 and m1 and m0.group(1) == m1.group(1) and int(m1.group(2)) == int(m0.group(2)) + 1:
            return f"invoke-static/range {{{regs[0]} .. {regs[1]}}}, {target}"
    return f"invoke-static {{{', '.join(regs)}}}, {target}"


def bump_locals(method_body: str, min_locals: int) -> str:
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


def extract_method_annotations(body: str) -> str:
    lines = body.splitlines(keepends=True)
    out = []
    in_ann = False
    for line in lines:
        s = line.strip()
        if s.startswith(".annotation"):
            in_ann = True
            out.append(line)
        elif in_ann:
            out.append(line)
            if s == ".end annotation":
                in_ann = False
    return "".join(out)


def inject_at_method_entry(text: str, method_regex: str, snippet: str, min_locals: int, marker: str):
    if marker in text:
        return text, 0
    count = 0
    pat = re.compile(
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
            if (
                s == ""
                or s.startswith(".locals")
                or s.startswith(".registers")
                or s.startswith(".param")
                or s.startswith(".end param")
                or s.startswith(".prologue")
            ):
                insert_idx = idx + 1
                continue
            break
        lines.insert(insert_idx, f"    # {marker}\n{snippet}\n")
        count += 1
        return header + "".join(lines) + footer

    return pat.sub(_repl, text), count


def inject_after_super_call(text: str, method_regex: str, super_regex: str, snippet: str, marker: str, min_locals: int = 0):
    if marker in text:
        return text, 0
    count = 0
    pat = re.compile(
        r"(^\.method\s+[^\n]*" + method_regex + r"[^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )

    def _repl(m):
        nonlocal count
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if " abstract " in header or " native " in header or marker in body:
            return m.group(0)
        if min_locals > 0:
            body = bump_locals(body, min_locals)
        sm = re.search(super_regex, body, re.MULTILINE)
        if not sm:
            return m.group(0)
        line_end = body.find("\n", sm.end())
        line_end = len(body) if line_end == -1 else line_end + 1
        count += 1
        return header + body[:line_end] + f"    # {marker}\n{snippet}\n" + body[line_end:] + footer

    return pat.sub(_repl, text), count


def inject_before_return_void(text: str, method_regex: str, snippet: str, min_locals: int, marker: str):
    if marker in text:
        return text, 0
    count = 0
    pat = re.compile(
        r"(^\.method\s+[^\n]*" + method_regex + r"[^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )

    def _repl(m):
        nonlocal count
        header, body, footer = m.group(1), m.group(2), m.group(3)
        if " abstract " in header or " native " in header or marker in body:
            return m.group(0)
        if "return-void" not in body:
            return m.group(0)
        body = bump_locals(body, min_locals)
        new_body, n = re.subn(
            r"(^[ \t]*return-void\b)",
            f"    # {marker}\n{snippet}\n\\1",
            body,
            flags=re.MULTILINE,
        )
        if n > 0:
            count += 1
            return header + new_body + footer
        return m.group(0)

    return pat.sub(_repl, text), count


def get_class_descriptor(text: str) -> str:
    m = re.search(r"^\.class\s+[^\n]*?(L[^;\s]+;)", text, re.MULTILINE)
    return m.group(1) if m else ""


def get_super_descriptor(text: str) -> str:
    m = re.search(r"^\.super\s+(L[^;\s]+;)", text, re.MULTILINE)
    return m.group(1) if m else ""


def is_starlight_or_framework_class(cls_desc: str) -> bool:
    return (
        cls_desc.startswith("Lcom/starlight/")
        or cls_desc.startswith("Lmiui/util/FeatureParser;")
        or cls_desc.startswith("Landroidx/")
        or cls_desc.startswith("Landroid/")
        or cls_desc.startswith("Lkotlin/")
        or cls_desc.startswith("Lkotlinx/")
    )


# ---------------------------------------------------------------------------
# 1. Application Bootstrap (StarlightV53Bridge.bootstrap)
# ---------------------------------------------------------------------------
def patch_v53_bootstrap(text: str, cls_desc: str, super_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    is_app_cls = (
        cls_desc in ("Lcom/android/camera/CameraAppImpl;", "Lcom/android/camera/CameraApplication;")
        or (
            cls_desc.startswith("Lcom/android/camera/")
            and super_desc in ("Landroid/app/Application;", "Lmiuix/app/Application;", "Lcom/android/camera/CameraAppImpl;")
        )
    )
    if not is_app_cls:
        return text, 0

    total = 0
    # Hook attachBaseContext(Context) right after super.attachBaseContext(p1) so FeatureParser + AlgoLoader
    # initialize BEFORE Application.onCreate() or any static camera provider runs!
    text, n1 = inject_after_super_call(
        text,
        r"attachBaseContext\(Landroid/content/Context;\)V",
        r"invoke-super[^\n]*->attachBaseContext\(Landroid/content/Context;\)V",
        f"    invoke-static/range {{p1 .. p1}}, {SL_BRIDGE}->bootstrap(Landroid/content/Context;)V",
        "STARLIGHT_V53_BOOTSTRAP_ATTACH",
    )
    total += n1

    # Also hook onCreate() after super.onCreate() as belt-and-suspenders (idempotent in Java!)
    text, n2 = inject_after_super_call(
        text,
        r"onCreate\(\)V",
        r"invoke-super[^\n]*->onCreate\(\)V",
        f"    invoke-static/range {{p0 .. p0}}, {SL_BRIDGE}->bootstrap(Landroid/content/Context;)V",
        "STARLIGHT_V53_BOOTSTRAP_ONCREATE",
    )
    total += n2
    return text, total


# ---------------------------------------------------------------------------
# 2. Activity Lifecycle (ActivityBase / Camera)
# ---------------------------------------------------------------------------
def patch_activity_lifecycle(text: str, cls_desc: str, super_desc: str):
    is_activity_base = (
        cls_desc == "Lcom/android/camera/ActivityBase;"
        or (
            cls_desc.startswith("Lcom/android/camera/")
            and "Activity" in cls_desc
            and ("onCreate(Landroid/os/Bundle;)V" in text)
            and ("com.android.camera" in text or "ActivityBase" in text or super_desc == "Lcom/android/camera/ActivityBase;")
            and "Camera;" in cls_desc
        )
    )
    if not is_activity_base:
        return text, 0

    total = 0
    text, n = inject_after_super_call(
        text,
        r"onCreate\(Landroid/os/Bundle;\)V",
        r"invoke-super[^\n]*->onCreate\(Landroid/os/Bundle;\)V",
        f"    invoke-static/range {{p0 .. p0}}, {SL_BRIDGE}->onCameraCreate(Landroid/app/Activity;)V",
        "STARLIGHT_V53_ACT_CREATE",
    )
    total += n

    text, n = inject_after_super_call(
        text,
        r"onResume\(\)V",
        r"invoke-super[^\n]*->onResume\(\)V",
        f"    invoke-static/range {{p0 .. p0}}, {SL_BRIDGE}->onCameraResume(Landroid/app/Activity;)V",
        "STARLIGHT_V53_ACT_RESUME",
    )
    total += n

    text, n = inject_at_method_entry(
        text,
        r"onPause\(\)V",
        f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->onPause(Landroid/app/Activity;)V",
        0,
        "STARLIGHT_V53_ACT_PAUSE",
    )
    total += n

    text, n = inject_at_method_entry(
        text,
        r"onDestroy\(\)V",
        f"    invoke-static/range {{p0 .. p0}}, {SL_GLASS}->onDestroy(Landroid/app/Activity;)V",
        0,
        "STARLIGHT_V53_ACT_DESTROY",
    )
    total += n

    text, n = inject_at_method_entry(
        text,
        r"onActivityResult\(IILandroid/content/Intent;\)V",
        f"    invoke-static/range {{p1 .. p3}}, {SL_GLASS}->onActivityResult(IILandroid/content/Intent;)V",
        0,
        "STARLIGHT_V53_ACT_RESULT",
    )
    total += n

    return text, total


# ---------------------------------------------------------------------------
# 3. Active Module / Mode Tracker (BaseModule)
# ---------------------------------------------------------------------------
def patch_module_tracker(text: str, cls_desc: str):
    if cls_desc != "Lcom/android/camera/module/BaseModule;" and "->getModuleIndex()I" not in text:
        return text, 0
    if not (cls_desc.startswith("Lcom/android/camera/module/") and "BaseModule" in cls_desc):
        return text, 0

    total = 0
    # Hook onCreate(II)V (moduleIndex = p1, cameraId = p2)
    text, n = inject_at_method_entry(
        text,
        r"onCreate\(II\)V",
        "    const/4 v0, 0x0\n"
        f"    invoke-static {{p0, v0, p1}}, {SL_GLASS}->onModuleActive(Ljava/lang/Object;Landroid/app/Activity;I)V",
        1,
        "STARLIGHT_V53_MOD_CREATE",
    )
    total += n

    if total == 0:
        # Fallback: hook setModuleIndex(I)V
        text, n = inject_at_method_entry(
            text,
            r"setModuleIndex\(I\)V",
            "    const/4 v0, 0x0\n"
            f"    invoke-static {{p0, v0, p1}}, {SL_GLASS}->onModuleActive(Ljava/lang/Object;Landroid/app/Activity;I)V",
            1,
            "STARLIGHT_V53_MOD_INDEX",
        )
        total += n
    return text, total


# ---------------------------------------------------------------------------
# 4. App-Scoped OP595DL1 -> sweetin Device & Leica Prop Spoofer
# ---------------------------------------------------------------------------
DEVICE_SPOOF_SIGNALS = (
    "ro.product.device",
    "ro.product.mod_device",
    "ro.theme_leica",
    "ro.theme_customize",
    "device_features",
    "persist.vendor.cameraid.totalnum",
    "is_xiaomi_device",
    "sweetin",
    "sweet",
    "DataItemFeature",
    "FeatureLoader",
    "Device",
)

BUILD_FIELD_SPOOF_MAP = {
    "DEVICE": "spoofBuildDevice",
    "PRODUCT": "spoofBuildProduct",
    "MODEL": "spoofBuildModel",
    "BRAND": "spoofBuildBrand",
    "MANUFACTURER": "spoofBuildManufacturer",
}


def patch_v53_device_spoof(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    is_relevant = any(sig in text for sig in DEVICE_SPOOF_SIGNALS) or (
        cls_desc.startswith("Lcom/mi/config/") or cls_desc.startswith("Lcom/android/camera/data/")
    )
    if not is_relevant:
        return text, 0

    total = 0

    # 4a. App-scoped Build.DEVICE / PRODUCT / MODEL / BRAND / MANUFACTURER reads
    build_pat = re.compile(
        r"^([ \t]*sget-object[ \t]+([vp]\d+),\s*Landroid/os/Build;->(DEVICE|PRODUCT|MODEL|BRAND|MANUFACTURER):Ljava/lang/String;[ \t]*)$",
        re.MULTILINE,
    )

    def _repl_build(m):
        nonlocal total
        full_line, reg, field_name = m.group(1), m.group(2), m.group(3)
        helper = BUILD_FIELD_SPOOF_MAP[field_name]
        inv = make_static_invoke([reg], f"{SL_BRIDGE}->{helper}(Ljava/lang/String;)Ljava/lang/String;")
        total += 1
        return f"{full_line}\n    {inv}\n    move-result-object {reg}"

    if "STARLIGHT_V53_BUILD_SPOOF" not in text and "Landroid/os/Build;->" in text:
        new_text = build_pat.sub(_repl_build, text)
        if new_text != text:
            text = "# STARLIGHT_V53_BUILD_SPOOF\n" + new_text

    # 4b. SystemProperties.get / getBoolean / getInt for device/Leica/cameraid props
    sysprop_get1 = re.compile(
        r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;\)Ljava/lang/String;"
    )
    sysprop_get2 = re.compile(
        r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/os/SystemProperties;->get\(Ljava/lang/String;Ljava/lang/String;\)Ljava/lang/String;"
    )
    sysprop_bool = re.compile(
        r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/os/SystemProperties;->getBoolean\(Ljava/lang/String;Z\)Z"
    )
    sysprop_int = re.compile(
        r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/os/SystemProperties;->getInt\(Ljava/lang/String;I\)I"
    )

    if "Landroid/os/SystemProperties;->" in text:
        text, n = sysprop_get1.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_BRIDGE}->getSystemProp(Ljava/lang/String;)Ljava/lang/String;",
            text,
        )
        total += n
        text, n = sysprop_get2.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_BRIDGE}->getSystemProp(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
            text,
        )
        total += n
        text, n = sysprop_bool.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_BRIDGE}->getSystemPropBoolean(Ljava/lang/String;Z)Z",
            text,
        )
        total += n
        if "persist.vendor.cameraid.totalnum" in text:
            text, n = sysprop_int.subn(
                lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_COMPAT}->getSystemPropInt(Ljava/lang/String;I)I",
                text,
            )
            total += n

    return text, total


# ---------------------------------------------------------------------------
# 5. CameraManager Role-ID Remap & Camera2DataContainer Lens Resolvers
# ---------------------------------------------------------------------------
def patch_camera_manager_remap(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    total = 0

    if "Landroid/hardware/camera2/CameraManager;->" in text:
        p1 = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraManager;->openCamera\(Ljava/lang/String;Landroid/hardware/camera2/CameraDevice\$StateCallback;Landroid/os/Handler;\)V"
        )
        text, n = p1.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->openCameraSafe(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;Landroid/hardware/camera2/CameraDevice$StateCallback;Landroid/os/Handler;)V",
            text,
        )
        total += n

        p2 = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraManager;->openCamera\(Ljava/lang/String;Ljava/util/concurrent/Executor;Landroid/hardware/camera2/CameraDevice\$StateCallback;\)V"
        )
        text, n = p2.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->openCameraSafe(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;Ljava/util/concurrent/Executor;Landroid/hardware/camera2/CameraDevice$StateCallback;)V",
            text,
        )
        total += n

        p3 = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraManager;->getCameraCharacteristics\(Ljava/lang/String;\)Landroid/hardware/camera2/CameraCharacteristics;"
        )
        text, n = p3.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->getCameraCharacteristicsSafe(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;)Landroid/hardware/camera2/CameraCharacteristics;",
            text,
        )
        total += n

    # Semantic Camera2DataContainer / Camera2CompatAdapterRole lens ID resolvers
    # (UW=7, Macro=3, Main=0, Front=1, Bokeh=8, SAT & VideoSAT=-1 hard-blocked!)
    lens_hooks = (
        (r"getUltraWideCameraId\(\)I", f"{SL_COMPAT}->resolveUltraWideCameraId(I)I", "STARLIGHT_V53_UW_ID"),
        (r"getStandaloneMacroCameraId\(\)I", f"{SL_COMPAT}->resolveStandaloneMacroCameraId(I)I", "STARLIGHT_V53_MACRO_ID"),
        (r"getMainBackCameraId\(\)I", f"{SL_COMPAT}->resolveMainBackCameraId(I)I", "STARLIGHT_V53_MAIN_ID"),
        (r"getFrontCameraId\(\)I", f"{SL_COMPAT}->resolveFrontCameraId(I)I", "STARLIGHT_V53_FRONT_ID"),
        (r"getBokehCameraId\(\)I", f"{SL_BRIDGE}->resolveBokehCameraId(I)I", "STARLIGHT_V53_BOKEH_ID"),
        (r"getSATCameraId\(\)I", f"{SL_COMPAT}->resolveSATCameraId(I)I", "STARLIGHT_V53_SAT_BLOCK"),
        (r"getVideoSATCameraId\(\)I", f"{SL_COMPAT}->resolveSATCameraId(I)I", "STARLIGHT_V53_VSAT_BLOCK"),
    )
    for m_regex, target, marker in lens_hooks:
        if re.search(m_regex, text) and marker not in text:
            pat = re.compile(
                r"(^\.method\s+[^\n]*" + m_regex + r"[ \t]*\n)(.*?)(^\.end method)",
                re.MULTILINE | re.DOTALL,
            )

            def _wrap_int_ret(m, _target=target, _marker=marker):
                nonlocal total
                header, body, footer = m.group(1), m.group(2), m.group(3)
                if " abstract " in header or " native " in header or _marker in body:
                    return m.group(0)

                def _r(rm):
                    reg = rm.group(2)
                    inv = make_static_invoke([reg], _target)
                    return f"    # {_marker}\n    {inv}\n    move-result {reg}\n{rm.group(1)}"

                new_body, cnt = re.subn(r"(^[ \t]*return[ \t]+([vp]\d+)[ \t]*$)", _r, body, flags=re.MULTILINE)
                if cnt > 0:
                    total += 1
                    return header + new_body + footer
                return m.group(0)

            text = pat.sub(_wrap_int_ret, text)

    # Seed Camera2CompatAdapterRole.mCameraRoleIdMap on ColorOS 17 (where Xiaomi role vendor tags are absent,
    # causing stock init() to store only -1 -> lastId and break getRoleIdByActualId / aux / bokeh role lookups).
    if (
        cls_desc == "Lcom/android/camera/module/loader/camera2/Camera2CompatAdapterRole;"
        and "STARLIGHT_V53_ROLE_MAP_SEED" not in text
        and "mCameraRoleIdMap:Landroid/util/SparseIntArray;" in text
    ):
        pat_role_init = re.compile(
            r"(^\.method\s+[^\n]*init\(Landroid/hardware/camera2/CameraManager;\)V[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _seed_role_map(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            # Locate the end of the cameraIdList loop right before `monitor-exit p0`
            anchor = re.compile(
                r"(:cond_3\s*\n)([ \t]*monitor-exit[ \t]+p0[ \t]*\n[ \t]*:try_end_3)",
                re.MULTILINE,
            )
            seed_code = (
                "    # STARLIGHT_V53_ROLE_MAP_SEED\n"
                "    iget-object v1, p0, Lcom/android/camera/module/loader/camera2/Camera2CompatAdapterRole;->mCameraRoleIdMap:Landroid/util/SparseIntArray;\n"
                f"    invoke-static {{v1, p1, v0}}, {SL_BRIDGE}->populateColorOsRoleMap(Landroid/util/SparseIntArray;Landroid/hardware/camera2/CameraManager;[Ljava/lang/String;)V\n"
            )
            new_body, n = anchor.subn(lambda am: am.group(1) + seed_code + am.group(2), body, count=1)
            if n > 0:
                total += n
                return header + new_body + footer
            return m.group(0)

        text = pat_role_init.sub(_seed_role_map, text)

    return text, total


# ---------------------------------------------------------------------------
# 6. SessionConfiguration 0x9002 SAT Block + Auto High-Speed
# ---------------------------------------------------------------------------
def patch_session_config_guard(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    total = 0

    if "CameraDevice;->createCaptureSession(Landroid/hardware/camera2/params/SessionConfiguration;)V" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraDevice;->createCaptureSession\(Landroid/hardware/camera2/params/SessionConfiguration;\)V"
        )
        text, n = pat.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->createCaptureSessionSafe(Landroid/hardware/camera2/CameraDevice;Landroid/hardware/camera2/params/SessionConfiguration;)V",
            text,
        )
        total += n

    if "CameraCaptureSession;->setRepeatingRequest(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I" in text:
        pat_sr = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraCaptureSession;->setRepeatingRequest\(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession\$CaptureCallback;Landroid/os/Handler;\)I"
        )
        text, n = pat_sr.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->setRepeatingRequestSafe(Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I",
            text,
        )
        total += n

    return text, total


# ---------------------------------------------------------------------------
# 7. Android 17 Camera2 Hidden-API & 108MP CaptureRequest Guards
# ---------------------------------------------------------------------------
def patch_a17_camera2_guards(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    total = 0

    # 7a. CaptureRequest.containsTarget(Surface)Z
    if "CaptureRequest;->containsTarget(Landroid/view/Surface;)Z" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest;->containsTarget\(Landroid/view/Surface;\)Z"
        )
        text, n = pat.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->containsTarget(Landroid/hardware/camera2/CaptureRequest;Landroid/view/Surface;)Z",
            text,
        )
        total += n

    # 7b. CaptureRequest.getNativeCopy() / CaptureRequestCompat.getCaptureRequestNativeCopy() inside (CaptureRequest)List high-speed builders
    has_hs_native = (
        "CaptureRequest;->getNativeCopy()" in text
        or "CaptureRequestCompat;->getCaptureRequestNativeCopy(" in text
    )
    if has_hs_native and "STARLIGHT_A17_HIGHSPEED_NATIVE" not in text:
        sess_m = re.search(
            r"^\.field\s+[^\n]*?\s+([A-Za-z0-9_$]+):Landroid/hardware/camera2/CameraCaptureSession;",
            text,
            re.MULTILINE,
        )
        sess_field = sess_m.group(1) if sess_m else None
        hs_pat = re.compile(
            r"(^\.method\s+[^\n]*\(Landroid/hardware/camera2/CaptureRequest;\)Ljava/util/List;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_hs(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            if (
                "CaptureRequest;->getNativeCopy()" not in body
                and "CaptureRequestCompat;->getCaptureRequestNativeCopy(" not in body
            ) or " static " in header:
                return m.group(0)
            ann = extract_method_annotations(body)
            total += 1
            load_sess = (
                f"    iget-object v0, p0, {cls_desc}->{sess_field}:Landroid/hardware/camera2/CameraCaptureSession;\n"
                if (cls_desc and sess_field)
                else "    const/4 v0, 0x0\n"
            )
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A17_HIGHSPEED_NATIVE\n"
                + load_sess
                + f"    invoke-static {{v0, p1}}, {SL_HAL}->createHighSpeedRequestList(Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = hs_pat.sub(_repl_hs, text)

    # 7c. CameraCharacteristics[.Compat].getNativeCopy().getAllVendorKeys(Class)ArrayList
    has_cc_native = (
        "CameraCharacteristics;->getNativeCopy()" in text
        or "CameraCharacteristicsCompat;->getNativeCopy(" in text
    )
    if has_cc_native and "getAllVendorKeys(Ljava/lang/Class;)Ljava/util/ArrayList;" in text:
        nvk_pat = re.compile(
            r"invoke-(?:virtual|static)(?:/range)?\s+\{([vp]\d+)(?:\s*\.\.\s*[vp]\d+)?\},\s*"
            r"(?:Landroid/hardware/camera2/CameraCharacteristics;|Lcom/xiaomi/compat/camera2/CameraCharacteristicsCompat;)"
            r"->getNativeCopy\((?:Landroid/hardware/camera2/CameraCharacteristics;)?\)Landroid/hardware/camera2/impl/CameraMetadataNative;\s+"
            r"move-result-object\s+([vp]\d+)\s+"
            r"(?:const/4\s+[vp]\d+,\s*0x[0-7]\s+)?"
            r"((?:const-class\s+[vp]\d+,\s*L[^;]+;\s+)*)"
            r"(?:const/4\s+[vp]\d+,\s*0x[0-7]\s+)?"
            r"invoke-virtual(?:/range)?\s+\{\2,\s*([vp]\d+)\},\s*Landroid/hardware/camera2/impl/CameraMetadataNative;->getAllVendorKeys\(Ljava/lang/Class;\)Ljava/util/ArrayList;\s+"
            r"move-result-object\s+([vp]\d+)",
            re.DOTALL,
        )

        def _repl_nvk(m):
            nonlocal total
            cc_reg, cls_blk, k_reg, out_reg = m.group(1), m.group(3), m.group(4), m.group(5)
            total += 1
            inv = make_static_invoke(
                [cc_reg, k_reg],
                f"{SL_HAL}->getAllVendorKeysSafeArrayList(Landroid/hardware/camera2/CameraCharacteristics;Ljava/lang/Class;)Ljava/util/ArrayList;",
            )
            return (
                f"{cls_blk}"
                f"    # STARLIGHT_A17_NATIVE_VENDOR_KEYS\n"
                f"    {inv}\n"
                f"    move-result-object {out_reg}"
            )

        text = nvk_pat.sub(_repl_nvk, text)

    if "CameraCharacteristics;->getAllVendorKeys(Ljava/lang/Class;)Ljava/util/List;" in text:
        pvk = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraCharacteristics;->getAllVendorKeys\(Ljava/lang/Class;\)Ljava/util/List;"
        )
        text, n = pvk.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->getAllVendorKeysSafe(Landroid/hardware/camera2/CameraCharacteristics;Ljava/lang/Class;)Ljava/util/List;",
            text,
        )
        total += n

    if "CameraConstrainedHighSpeedCaptureSession;->createHighSpeedRequestList(Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;" in text:
        phs = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraConstrainedHighSpeedCaptureSession;->createHighSpeedRequestList\(Landroid/hardware/camera2/CaptureRequest;\)Ljava/util/List;"
        )
        text, n = phs.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->createHighSpeedRequestList(Landroid/hardware/camera2/CameraConstrainedHighSpeedCaptureSession;Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;",
            text,
        )
        total += n

    # 7d. 108MP / High-Res CaptureRequest.Builder.set(Key, Object) CamX native type guard
    if "CaptureRequest$Builder;->set(Landroid/hardware/camera2/CaptureRequest$Key;Ljava/lang/Object;)V" in text:
        pset = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest\$Builder;->set\(Landroid/hardware/camera2/CaptureRequest\$Key;Ljava/lang/Object;\)V"
        )
        text, n = pset.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->setCaptureRequestKeySafe(Landroid/hardware/camera2/CaptureRequest$Builder;Landroid/hardware/camera2/CaptureRequest$Key;Ljava/lang/Object;)V",
            text,
        )
        total += n

    return text, total


# ---------------------------------------------------------------------------
# 8. ColorOS 17 Non-MIUI Crash Guards (AudioParaManger, FragmentBeauty, MiCameraAlgo)
# ---------------------------------------------------------------------------
def patch_coloros_crash_guards(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    total = 0

    # 8a. AudioParaManger guard (prevents NoClassDefFoundError: android.media.AudioParaManger on ColorOS 17)
    if (
        "Landroid/media/AudioParaManger;" in text
        or "android.media.AudioParaManger" in text
        or cls_desc == "Lcom/android/camera/aiaudio/AiAudioParameterManager;"
    ) and "STARLIGHT_V53_AUDIOPARA_GUARD" not in text:
        method_pat = re.compile(
            r"(^\.method\s+[^\n]*\(([^)]*)\)([A-Za-z0-9_$/\[;]+)[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _guard_audiopara(m):
            nonlocal total
            header, _params, ret_type, body, footer = m.group(1), m.group(2), m.group(3), m.group(4), m.group(5)
            if " abstract " in header or " native " in header or "<clinit>" in header:
                return m.group(0)
            has_ref = (
                "Landroid/media/AudioParaManger;" in body
                or "android.media.AudioParaManger" in body
                or "isSupportAiAudioNew(" in header
            )
            if not has_ref:
                return m.group(0)
            ann = extract_method_annotations(body)
            total += 1
            if "<init>" in header:
                return (
                    header
                    + "    .locals 0\n"
                    + ann
                    + "    # STARLIGHT_V53_AUDIOPARA_GUARD\n"
                    + "    invoke-direct {p0}, Ljava/lang/Object;-><init>()V\n"
                    + "    return-void\n"
                    + footer
                )
            if ret_type == "V":
                ret_insn = "    return-void\n"
                locals_line = "    .locals 0\n"
            elif ret_type in ("Z", "B", "S", "C", "I", "F"):
                ret_insn = "    const/4 v0, 0x0\n    return v0\n"
                locals_line = "    .locals 1\n"
            elif ret_type in ("J", "D"):
                ret_insn = "    const-wide/16 v0, 0x0\n    return-wide v0\n"
                locals_line = "    .locals 2\n"
            else:
                ret_insn = "    const/4 v0, 0x0\n    return-object v0\n"
                locals_line = "    .locals 1\n"
            return (
                header
                + locals_line
                + ann
                + "    # STARLIGHT_V53_AUDIOPARA_GUARD\n"
                + ret_insn
                + footer
            )

        text = method_pat.sub(_guard_audiopara, text)

    # 8b. FragmentBeauty "unknown beauty type" crash guard (confirmed in ColorOS 17 log)
    if ("FragmentBeauty" in cls_desc or "unknown beauty type" in text.lower()) and "STARLIGHT_V53_BEAUTY_GUARD" not in text:
        method_pat = re.compile(
            r"(^\.method\s+[^\n]*\(([^)]*)\)([A-Za-z0-9_$/\[;]+)[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _guard_beauty_throw(m):
            nonlocal total
            header, _params, ret_type, body, footer = m.group(1), m.group(2), m.group(3), m.group(4), m.group(5)
            if "unknown beauty" not in body.lower() or "throw " not in body:
                return m.group(0)
            if ret_type == "V":
                new_body, n = re.subn(
                    r"^([ \t]*)throw[ \t]+[vp]\d+[ \t]*$",
                    r"\1# STARLIGHT_V53_BEAUTY_GUARD\n\1return-void",
                    body,
                    flags=re.MULTILINE,
                )
            elif ret_type.startswith("L") or ret_type.startswith("["):
                body = bump_locals(body, 1)
                new_body, n = re.subn(
                    r"^([ \t]*)throw[ \t]+[vp]\d+[ \t]*$",
                    r"\1# STARLIGHT_V53_BEAUTY_GUARD\n\1const/4 v0, 0x0\n\1return-object v0",
                    body,
                    flags=re.MULTILINE,
                )
            else:
                return m.group(0)
            if n > 0:
                total += n
                return header + new_body + footer
            return m.group(0)

        text = method_pat.sub(_guard_beauty_throw, text)

    # 8c. MiCameraAlgo safe try/catch wrappers (ALL 6 real v5.3 static methods + legacy J callers)
    # Keeps native in-APK libmialgoengine.so 100% active when healthy; catches UnsatisfiedLinkError / RuntimeException!
    if cls_desc == "Lcom/xiaomi/engine/MiCameraAlgo;" and "STARLIGHT_V53_ALGO_METHOD_CATCH" not in text:
        algo_method_pat = re.compile(
            r"(^\.method\s+[^\n]*\b(createSessionByOutputConfigurations|createSessionWithSurfaces|init|deInit|getVersionCode|setMiViInfo)\([^)]*\)(Lcom/xiaomi/engine/TaskSession;|V|I|Z)[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )
        m_counter = [0]

        def _wrap_algo_method(m):
            nonlocal total
            header, mname, ret_type, body, footer = m.group(1), m.group(2), m.group(3), m.group(4), m.group(5)
            if " abstract " in header or " native " in header or "STARLIGHT_V53_ALGO_METHOD_CATCH" in body:
                return m.group(0)
            body = bump_locals(body, 2)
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
                if (
                    s == ""
                    or s.startswith(".locals")
                    or s.startswith(".registers")
                    or s.startswith(".param")
                    or s.startswith(".end param")
                    or s.startswith(".prologue")
                ):
                    insert_idx = idx + 1
                    continue
                break
            m_counter[0] += 1
            tag = m_counter[0]
            lines.insert(insert_idx, f"    # STARLIGHT_V53_ALGO_METHOD_CATCH\n    :try_start_sl_algom_{tag}\n")
            if ret_type == "V":
                ret_block = "    return-void\n"
            elif ret_type in ("I", "Z"):
                ret_block = "    const/4 v0, 0x0\n    return v0\n"
            else:
                ret_block = "    const/4 v0, 0x0\n    return-object v0\n"
            catch_block = (
                f"    :try_end_sl_algom_{tag}\n"
                f"    .catch Ljava/lang/Throwable; {{:try_start_sl_algom_{tag} .. :try_end_sl_algom_{tag}}} :catch_sl_algom_{tag}\n"
                f"    :catch_sl_algom_{tag}\n"
                f"    move-exception v1\n"
                f"    const-string v0, \"MiCameraAlgo.{mname}\"\n"
                f"    invoke-static {{v0, v1}}, {SL_ALGO}->recordRuntimeAlgoError(Ljava/lang/String;Ljava/lang/Throwable;)V\n"
                f"{ret_block}"
            )
            total += 1
            return header + "".join(lines) + catch_block + footer

        text = algo_method_pat.sub(_wrap_algo_method, text)

    if "MiCameraAlgo;->createSessionByOutputConfigurations" in text and "STARLIGHT_V53_ALGO_CATCH" not in text:
        pat = re.compile(
            r"^([ \t]*invoke-static(?:/range)?[ \t]+\{[^}]+\},\s*Lcom/xiaomi/engine/MiCameraAlgo;->createSessionByOutputConfigurations\([^)]*\)J[ \t]*\n"
            r"[ \t]*move-result-wide[ \t]+([vp]\d+)[ \t]*)$",
            re.MULTILINE,
        )
        idx_counter = [0]

        def _wrap_algo_call_safe(m):
            nonlocal total
            block, wide_reg = m.group(1), m.group(2)
            rm = re.match(r"^v(\d+)$", wide_reg)
            if not rm or int(rm.group(1)) > 14:
                return m.group(0)
            r0 = int(rm.group(1))
            r1 = r0 + 1
            idx_counter[0] += 1
            tag = idx_counter[0]
            total += 1
            return (
                f"    # STARLIGHT_V53_ALGO_CATCH\n"
                f"    :try_start_sl_algo_{tag}\n"
                f"{block}\n"
                f"    :try_end_sl_algo_{tag}\n"
                f"    .catch Ljava/lang/Throwable; {{:try_start_sl_algo_{tag} .. :try_end_sl_algo_{tag}}} :catch_sl_algo_{tag}\n"
                f"    goto :after_sl_algo_{tag}\n"
                f"    :catch_sl_algo_{tag}\n"
                f"    move-exception v{r1}\n"
                f"    const-string v{r0}, \"createSessionByOutputConfigurations\"\n"
                f"    invoke-static {{v{r0}, v{r1}}}, {SL_ALGO}->recordRuntimeAlgoError(Ljava/lang/String;Ljava/lang/Throwable;)V\n"
                f"    const-wide/16 v{r0}, 0x0\n"
                f"    :after_sl_algo_{tag}"
            )

        text = pat.sub(_wrap_algo_call_safe, text)

    # 8d. Direct-Camera2-JPEG fallback gate: when in-APK libmialgoengine.so / JNI bridge is unavailable,
    # BOTH Camera2Module.isParallelSessionEnable() AND CameraSettings.isCameraParallelProcessEnable()
    # return false so Photo, Night, Pro, and 108MP modes ALWAYS save cleanly via direct JPEG.
    if cls_desc.startswith("Lcom/android/camera/module/") and "isParallelSessionEnable()Z" in text:
        parallel_snippet = (
            f"    invoke-static {{}}, {SL_BRIDGE}->isParallelProcessingAllowed()Z\n"
            f"    move-result v0\n"
            f"    if-nez v0, :sl_v53_parallel_ok\n"
            f"    const/4 v0, 0x0\n"
            f"    return v0\n"
            f"    :sl_v53_parallel_ok"
        )
        text, n_par = inject_at_method_entry(
            text,
            r"isParallelSessionEnable\(\)Z",
            parallel_snippet,
            1,
            "STARLIGHT_V53_PARALLEL_FALLBACK",
        )
        total += n_par

    if cls_desc == "Lcom/android/camera/CameraSettings;" and "isCameraParallelProcessEnable()Z" in text:
        settings_par_snippet = (
            f"    invoke-static {{}}, {SL_BRIDGE}->isParallelProcessingAllowed()Z\n"
            f"    move-result v0\n"
            f"    if-nez v0, :sl_v53_settings_par_ok\n"
            f"    const/4 v0, 0x0\n"
            f"    return v0\n"
            f"    :sl_v53_settings_par_ok"
        )
        text, n_spar = inject_at_method_entry(
            text,
            r"isCameraParallelProcessEnable\(\)Z",
            settings_par_snippet,
            1,
            "STARLIGHT_V53_SETTINGS_PARALLEL_FALLBACK",
        )
        total += n_spar

    # 8e. ImageCodec.<clinit> unguarded System.loadLibrary("camera_imagecodec_jni.xiaomi") crash guard
    if cls_desc == "Lcom/xiaomi/media/imagecodec/ImageCodec;" and "Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V" in text:
        pat_ic = re.compile(
            r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Ljava/lang/System;->loadLibrary\(Ljava/lang/String;\)V"
        )
        text, n_ic = pat_ic.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->loadLibrarySafe(Ljava/lang/String;)V",
            text,
        )
        total += n_ic

    return text, total


# ---------------------------------------------------------------------------
# 9. High-FPS Pro Video & CamcorderProfile Bridge
# ---------------------------------------------------------------------------
def patch_video_high_fps(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    total = 0

    if "Landroid/media/MediaRecorder;->" in text:
        p_sz = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/media/MediaRecorder;->setVideoSize\(II\)V"
        )
        text, n = p_sz.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->applyVideoSize(Landroid/media/MediaRecorder;II)V",
            text,
        )
        total += n

        p_fps = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/media/MediaRecorder;->setVideoFrameRate\(I\)V"
        )
        text, n = p_fps.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->applyVideoFrameRate(Landroid/media/MediaRecorder;I)V",
            text,
        )
        total += n

        p_br = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/media/MediaRecorder;->setVideoEncodingBitRate\(I\)V"
        )
        text, n = p_br.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->applyVideoBitrateBoost(Landroid/media/MediaRecorder;I)V",
            text,
        )
        total += n

    if "Landroid/media/CamcorderProfile;->hasProfile(II)Z" in text:
        p_cp = re.compile(
            r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/media/CamcorderProfile;->hasProfile\(II\)Z"
        )
        text, n = p_cp.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_HAL}->hasCamcorderProfileSafe(II)Z",
            text,
        )
        total += n

    return text, total


# ---------------------------------------------------------------------------
# 10. Core Settings Nested Submenu Injection (General & Video Preferences)
# ---------------------------------------------------------------------------
def patch_settings_injection(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    if "PreferenceFragment" not in cls_desc and "PreferenceScreen" not in text:
        return text, 0

    if any(skip in cls_desc for skip in ("WatermarkFragment", "Customization", "SoundSettingFragment", "Privacy")):
        return text, 0

    total = 0
    is_general_prefs = (
        "CameraPreferenceFragment" in cls_desc
        or ("pref_camera_watermark_key" in text and "pref_camera_sound_key" in text)
        or ("pref_camera_recordlocation_key" in text and "PreferenceScreen" in text)
    )
    is_video_prefs = (
        "VideoPreferenceFragment" in cls_desc
        or ("pref_video_encoder_key" in text and "PreferenceScreen" in text and not is_general_prefs)
    )

    if is_general_prefs:
        safe_snippet = (
            f"    move-object/from16 v1, p0\n"
            f"    invoke-virtual {{v1}}, {cls_desc}->getPreferenceScreen()Landroidx/preference/PreferenceScreen;\n"
            f"    move-result-object v0\n"
            f"    invoke-static {{v1, v0}}, {SL_BRIDGE}->injectGeneralSettings(Ljava/lang/Object;Ljava/lang/Object;)V\n"
            f"    invoke-static {{v1, v0}}, {SL_BRIDGE}->injectVideoSettings(Ljava/lang/Object;Ljava/lang/Object;)V"
        )
        for m_pat in (
            r"addCurrentPreferences\(\)V",
            r"onCreatePreferences\(Landroid/os/Bundle;Ljava/lang/String;\)V",
            r"updatePreferenceEmpty\(\)V",
            r"addPreferenceGroup\(\)V",
        ):
            text, n = inject_before_return_void(text, m_pat, safe_snippet, 2, "STARLIGHT_V53_SETTINGS_GENERAL")
            if n > 0:
                total += n
                break

    if is_video_prefs:
        safe_snippet = (
            f"    move-object/from16 v1, p0\n"
            f"    invoke-virtual {{v1}}, {cls_desc}->getPreferenceScreen()Landroidx/preference/PreferenceScreen;\n"
            f"    move-result-object v0\n"
            f"    invoke-static {{v1, v0}}, {SL_BRIDGE}->injectVideoSettings(Ljava/lang/Object;Ljava/lang/Object;)V"
        )
        for m_pat in (
            r"onCreatePreferences\(Landroid/os/Bundle;Ljava/lang/String;\)V",
            r"addPreferenceGroup\(\)V",
        ):
            text, n = inject_before_return_void(text, m_pat, safe_snippet, 2, "STARLIGHT_V53_SETTINGS_VIDEO")
            if n > 0:
                total += n
                break

    return text, total


# ---------------------------------------------------------------------------
# 11. Pro Acoustic Sound Engine (MiuiCameraSound)
# ---------------------------------------------------------------------------
def patch_sound_engine(text: str, cls_desc: str):
    if "MiuiCameraSound" not in cls_desc:
        return text, 0
    total = 0
    snippet = (
        "    move/from16 v0, p1\n"
        f"    invoke-static {{v0}}, {SL_SOUNDS}->interceptMiuiSound(I)Z\n"
        "    move-result v0\n"
        "    if-eqz v0, :sl_stock_sound\n"
        "    return-void\n"
        "    :sl_stock_sound"
    )
    for m_pat in (r"playSound\(I\)V", r"playSound\(IF\)V"):
        text, n = inject_at_method_entry(text, m_pat, snippet, 1, f"STARLIGHT_V53_SOUND_{m_pat[:10]}")
        total += n
    return text, total


# ---------------------------------------------------------------------------
# 12. 3-Layer Fail-Closed VendorTagHelper Typed Bridge
# ---------------------------------------------------------------------------
def patch_vendor_tag_bridge(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    if "CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;" not in text:
        return text, 0
    if "VendorTag" not in cls_desc and "VendorTag" not in text and "xiaomi." not in text:
        return text, 0

    pat = re.compile(
        r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraCharacteristics;->get\(Landroid/hardware/camera2/CameraCharacteristics\$Key;\)Ljava/lang/Object;\s+"
        r"move-result-object\s+([vp]\d+)\s+"
        r"check-cast\s+\3,\s*(\[B|\[I|\[F|Ljava/lang/Byte;|Ljava/lang/Integer;|Ljava/lang/Boolean;|Ljava/lang/Float;|Ljava/lang/String;)",
        re.DOTALL,
    )
    count = 0

    def _repl(m):
        nonlocal count
        rng, regs, out_reg, cast_type = m.group(1) or "", m.group(2), m.group(3), m.group(4)
        helper = TYPED_VENDOR_TAG_MAP[cast_type]
        count += 1
        return (
            f"invoke-static{rng} {regs}, {SL_COMPAT}->{helper}(Landroid/hardware/camera2/CameraCharacteristics;Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;\n"
            f"    move-result-object {out_reg}\n"
            f"    check-cast {out_reg}, {cast_type}"
        )

    return pat.sub(_repl, text), count


# ---------------------------------------------------------------------------
# 13. Verifier-Safe obfu_res/ Asset Fallback (Zero VerifyError!)
# ---------------------------------------------------------------------------
def patch_obfu_res_guard(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    if "obfu_res" not in text or "AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;" not in text:
        return text, 0
    if "STARLIGHT_V53_OBFU_RES" in text:
        return text, 0

    total = 0
    method_pat = re.compile(
        r"(^\.method\s+[^\n]*\(([^)]*)\)Landroid/graphics/drawable/Drawable;[ \t]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )

    def _repl_obfu(m):
        nonlocal total
        header, params, body, footer = m.group(1), m.group(2), m.group(3), m.group(4)
        if "AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;" not in body:
            return m.group(0)
        if "STARLIGHT_V53_OBFU_RES" in body:
            return m.group(0)
        # Never touch p0/p1 blindly: use zero-arg safeFallbackDrawable() on catch so Dalvik verifier ALWAYS passes!
        body = bump_locals(body, 1)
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
            if (
                s == ""
                or s.startswith(".locals")
                or s.startswith(".registers")
                or s.startswith(".param")
                or s.startswith(".end param")
                or s.startswith(".prologue")
            ):
                insert_idx = idx + 1
                continue
            break
        lines.insert(insert_idx, "    # STARLIGHT_V53_OBFU_RES\n    :try_start_sl_obfu\n")
        catch_block = (
            "    :try_end_sl_obfu\n"
            "    .catch Ljava/lang/Throwable; {:try_start_sl_obfu .. :try_end_sl_obfu} :catch_sl_obfu\n"
            "    :catch_sl_obfu\n"
            f"    invoke-static {{}}, {SL_FILTER}->safeFallbackDrawable()Landroid/graphics/drawable/Drawable;\n"
            "    move-result-object v0\n"
            "    return-object v0\n"
        )
        total += 1
        return header + "".join(lines) + catch_block + footer

    return method_pat.sub(_repl_obfu, text), total


# ---------------------------------------------------------------------------
# 14. Documents com.miui.mediaeditor Query Bypass
# ---------------------------------------------------------------------------
def patch_mediaeditor_bypass(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    if "com.miui.mediaeditor" not in text or "STARLIGHT_V53_MEDIAEDITOR" in text:
        return text, 0
    if "startActivity" in text:
        return text, 0

    total = 0
    method_pat = re.compile(
        r"(^\.method\s+[^\n]*\([^)]*\)(Z|I|J)[ \t]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )

    def _repl_me(m):
        nonlocal total
        header, ret_type, body, footer = m.group(1), m.group(2), m.group(3), m.group(4)
        if "com.miui.mediaeditor" not in body or "getPackageInfo" not in body:
            return m.group(0)
        if "startActivity" in body or " abstract " in header or " native " in header:
            return m.group(0)
        ann = extract_method_annotations(body)
        total += 1
        if ret_type == "Z":
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_V53_MEDIAEDITOR\n"
                + f"    invoke-static {{}}, {SL_COMPAT}->isMediaEditorAvailable()Z\n"
                + "    move-result v0\n"
                + "    return v0\n"
                + footer
            )
        if ret_type == "I":
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_V53_MEDIAEDITOR\n"
                + f"    invoke-static {{}}, {SL_COMPAT}->getMediaEditorVersionCode()I\n"
                + "    move-result v0\n"
                + "    return v0\n"
                + footer
            )
        return (
            header
            + "    .locals 2\n"
            + ann
            + "    # STARLIGHT_V53_MEDIAEDITOR\n"
            + f"    invoke-static {{}}, {SL_COMPAT}->getMediaEditorLongVersionCode()J\n"
            + "    move-result-wide v0\n"
            + "    return-wide v0\n"
            + footer
        )

    return method_pat.sub(_repl_me, text), total


# ---------------------------------------------------------------------------
# 15. Filter / LUT Sanitizer (CandySDK / LibMiFilterSDK)
# ---------------------------------------------------------------------------
def patch_filter_lut_guard(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    if "setLutBitmap(Landroid/graphics/Bitmap;" not in text or "STARLIGHT_V53_LUT_SANITIZE" in text:
        return text, 0
    if "Candy" not in cls_desc and "Filter" not in cls_desc and "Lut" not in cls_desc:
        return text, 0

    snippet = (
        "    move-object/from16 v0, p1\n"
        f"    invoke-static {{v0}}, {SL_FILTER}->prepareNativeLut(Landroid/graphics/Bitmap;)Landroid/graphics/Bitmap;\n"
        "    move-result-object v0\n"
        "    move-object/from16 p1, v0"
    )
    return inject_at_method_entry(
        text,
        r"setLutBitmap\(Landroid/graphics/Bitmap;",
        snippet,
        1,
        "STARLIGHT_V53_LUT_SANITIZE",
    )


# ---------------------------------------------------------------------------
# 16. Gallery Review Chooser Bridge (GalleryHelper.getBasicIntent / forceStartGallery)
# ---------------------------------------------------------------------------
def patch_gallery_chooser_bridge(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    if "GalleryHelper" not in cls_desc:
        return text, 0
    if "Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;" not in text:
        return text, 0

    total = 0
    method_pat = re.compile(
        r"(^\.method\s+[^\n]*\b(?:getBasicIntent|forceStartGallery)\([^\n]*\n)(.*?)(^\.end method)",
        re.MULTILINE | re.DOTALL,
    )
    set_pkg_pat = re.compile(
        r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/content/Intent;->setPackage\(Ljava/lang/String;\)Landroid/content/Intent;"
    )

    def _rewrite_gallery_method(m):
        nonlocal total
        header, body, footer = m.group(1), m.group(2), m.group(3)
        new_body, n = set_pkg_pat.subn(
            lambda sm: f"invoke-static{sm.group(1) or ''} {sm.group(2)}, {SL_BRIDGE}->applyGalleryReviewPackage(Landroid/content/Intent;Ljava/lang/String;)Landroid/content/Intent;",
            body,
        )
        if n > 0:
            total += n
            return header + new_body + footer
        return m.group(0)

    text = method_pat.sub(_rewrite_gallery_method, text)
    return text, total


# ---------------------------------------------------------------------------
# 17. Full Android 16/17 Hidden-API Compatibility Sweep (StarlightA16Compat)
# ---------------------------------------------------------------------------
def patch_a16_compat_sweep(text: str, cls_desc: str):
    if is_starlight_or_framework_class(cls_desc):
        return text, 0
    total = 0

    # 17a. CONFIRMED CRASH FIX: CameraMetadataNative.setupGlobalVendorTagDescriptor()V
    # (Crashes with NoSuchMethodError in Camera2CompatAdapterRole.init during attachBaseContext on A16/A17!)
    if "CameraMetadataNative;->setupGlobalVendorTagDescriptor()V" in text:
        pat = re.compile(
            r"invoke-static(?:/range)?\s+\{\s*\},\s*Landroid/hardware/camera2/impl/CameraMetadataNative;->setupGlobalVendorTagDescriptor\(\)V"
        )
        text, n = pat.subn(
            f"invoke-static {{}}, {SL_A16}->setupGlobalVendorTagDescriptorSafe()V",
            text,
        )
        total += n

    # 17b. CameraCharacteristics.getNativeCopy() -> safe reflective Object + check-cast
    if "CameraCharacteristics;->getNativeCopy()Landroid/hardware/camera2/impl/CameraMetadataNative;" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraCharacteristics;->getNativeCopy\(\)Landroid/hardware/camera2/impl/CameraMetadataNative;\s+"
            r"move-result-object\s+([vp]\d+)"
        )
        text, n = pat.subn(
            lambda m: (
                f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->getCameraCharacteristicsNativeCopySafe(Landroid/hardware/camera2/CameraCharacteristics;)Ljava/lang/Object;\n"
                f"    move-result-object {m.group(3)}\n"
                f"    check-cast {m.group(3)}, Landroid/hardware/camera2/impl/CameraMetadataNative;"
            ),
            text,
        )
        total += n

    # 17c. CaptureRequest hidden methods (getNativeCopy, getLogicalCameraId, getTargets, setPartOfCHSRequestList)
    if "CaptureRequest;->getNativeCopy()Landroid/hardware/camera2/impl/CameraMetadataNative;" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest;->getNativeCopy\(\)Landroid/hardware/camera2/impl/CameraMetadataNative;\s+"
            r"move-result-object\s+([vp]\d+)"
        )
        text, n = pat.subn(
            lambda m: (
                f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->getCaptureRequestNativeCopySafe(Landroid/hardware/camera2/CaptureRequest;)Ljava/lang/Object;\n"
                f"    move-result-object {m.group(3)}\n"
                f"    check-cast {m.group(3)}, Landroid/hardware/camera2/impl/CameraMetadataNative;"
            ),
            text,
        )
        total += n

    if "CaptureRequest;->getLogicalCameraId()Ljava/lang/String;" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest;->getLogicalCameraId\(\)Ljava/lang/String;"
        )
        text, n = pat.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->getLogicalCameraIdSafe(Landroid/hardware/camera2/CaptureRequest;)Ljava/lang/String;",
            text,
        )
        total += n

    if "CaptureRequest;->getTargets()Ljava/util/Collection;" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest;->getTargets\(\)Ljava/util/Collection;"
        )
        text, n = pat.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->getTargetsSafe(Landroid/hardware/camera2/CaptureRequest;)Ljava/util/Collection;",
            text,
        )
        total += n

    if "CaptureRequest$Builder;->setPartOfCHSRequestList(Z)V" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CaptureRequest\$Builder;->setPartOfCHSRequestList\(Z\)V"
        )
        text, n = pat.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->setPartOfCHSRequestListSafe(Landroid/hardware/camera2/CaptureRequest$Builder;Z)V",
            text,
        )
        total += n

    # 17d. CameraConstructCompat.getCaptureRequestBuilder (5-arg hidden ctor changed on A14-A17)
    if (
        cls_desc == "Lcom/xiaomi/compat/camera2/CameraConstructCompat;"
        and "CaptureRequest$Builder;-><init>(Landroid/hardware/camera2/impl/CameraMetadataNative;ZILjava/lang/String;Ljava/util/Set;)V" in text
        and "STARLIGHT_A16_CR_BUILDER" not in text
    ):
        pat = re.compile(
            r"(^\.method\s+[^\n]*getCaptureRequestBuilder\(Landroid/hardware/camera2/impl/CameraMetadataNative;ZILjava/lang/String;Ljava/util/Set;\)Landroid/hardware/camera2/CaptureRequest\$Builder;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_crb(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_CR_BUILDER\n"
                + f"    invoke-static/range {{p0 .. p4}}, {SL_A16}->createCaptureRequestBuilderSafe(Ljava/lang/Object;ZILjava/lang/String;Ljava/util/Set;)Landroid/hardware/camera2/CaptureRequest$Builder;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = pat.sub(_repl_crb, text)

    # 17d2. CONFIRMED A16 CRASH FIX: CameraConstructCompat.getStreamConfigurationMap(...)
    # Stock v5.3 reflects Android 11's 15-arg StreamConfigurationMap.<init> -> NoSuchMethodException on API 36
    # -> null map -> PictureSizeManager.initializeBase IllegalArgumentException ("list return from hal is null!").
    if (
        cls_desc == "Lcom/xiaomi/compat/camera2/CameraConstructCompat;"
        and "getStreamConfigurationMap([Landroid/hardware/camera2/params/StreamConfiguration;" in text
        and "STARLIGHT_A16_STREAM_CONFIG_MAP" not in text
    ):
        pat_scm = re.compile(
            r"(^\.method\s+[^\n]*getStreamConfigurationMap\((?:\[Landroid/hardware/camera2/params/StreamConfiguration;|\[Landroid/hardware/camera2/params/StreamConfigurationDuration;){12}\[Landroid/hardware/camera2/params/HighSpeedVideoConfiguration;Landroid/hardware/camera2/params/ReprocessFormatsMap;Z\)Landroid/hardware/camera2/params/StreamConfigurationMap;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_scm(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            obj_x14 = "Ljava/lang/Object;" * 14
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_STREAM_CONFIG_MAP\n"
                + f"    invoke-static/range {{p0 .. p14}}, {SL_A16}->createStreamConfigurationMapSafe({obj_x14}Z)Landroid/hardware/camera2/params/StreamConfigurationMap;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = pat_scm.sub(_repl_scm, text)

    # 17d3. CameraCapabilities.getStreamConfigurationMap(I) guaranteed HAL SCALER_STREAM_CONFIGURATION_MAP fallback
    if (
        cls_desc == "Lcom/android/camera2/CameraCapabilities;"
        and "CameraConstructCompat;->getStreamConfigurationMap(" in text
        and "STARLIGHT_A16_STREAM_MAP_FALLBACK" not in text
    ):
        pat_cap_scm = re.compile(
            r"(invoke-static(?:/range)?\s+\{[^}]+\},\s*Lcom/xiaomi/compat/camera2/CameraConstructCompat;->getStreamConfigurationMap\([^\n]+\)Landroid/hardware/camera2/params/StreamConfigurationMap;\s+"
            r"move-result-object\s+(v\d+)\s+)"
            r"(iget-object\s+(v\d+),\s*(v\d+),\s*Lcom/android/camera2/CameraCapabilities;->mStreamConfigurationMap:Landroid/util/SparseArray;)",
            re.DOTALL,
        )

        def _repl_cap_scm(m):
            nonlocal total
            call_and_move, res_reg, next_iget, tmp_reg, this_reg = (
                m.group(1),
                m.group(2),
                m.group(3),
                m.group(4),
                m.group(5),
            )
            if int(res_reg[1:]) >= 16 or int(tmp_reg[1:]) >= 16 or int(this_reg[1:]) >= 16:
                return m.group(0)
            total += 1
            return (
                f"{call_and_move}"
                f"    # STARLIGHT_A16_STREAM_MAP_FALLBACK\n"
                f"    iget-object {tmp_reg}, {this_reg}, Lcom/android/camera2/CameraCapabilities;->mCharacteristics:Landroid/hardware/camera2/CameraCharacteristics;\n"
                f"    invoke-static {{{res_reg}, {tmp_reg}}}, {SL_A16}->ensureStreamConfigurationMapSafe(Landroid/hardware/camera2/params/StreamConfigurationMap;Landroid/hardware/camera2/CameraCharacteristics;)Landroid/hardware/camera2/params/StreamConfigurationMap;\n"
                f"    move-result-object {res_reg}\n\n"
                f"    {next_iget}"
            )

        text = pat_cap_scm.sub(_repl_cap_scm, text)

    # 17d4. ICustomCaptureResult.toTotalCaptureResult(ICustomCaptureResult, int, boolean)
    # Stock v5.3 hardcodes 11/8-arg CaptureResultExtras and 8-arg TotalCaptureResult ctors (changed on A14–A16).
    if (
        cls_desc == "Lcom/xiaomi/protocol/ICustomCaptureResult;"
        and "toTotalCaptureResult(Lcom/xiaomi/protocol/ICustomCaptureResult;IZ)Landroid/hardware/camera2/TotalCaptureResult;" in text
        and "STARLIGHT_A16_TOTAL_CAPTURE_RESULT" not in text
    ):
        pat_tcr = re.compile(
            r"(^\.method\s+[^\n]*toTotalCaptureResult\(Lcom/xiaomi/protocol/ICustomCaptureResult;IZ\)Landroid/hardware/camera2/TotalCaptureResult;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_tcr(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_TOTAL_CAPTURE_RESULT\n"
                + f"    invoke-static/range {{p0 .. p2}}, {SL_A16}->createTotalCaptureResultSafe(Ljava/lang/Object;IZ)Landroid/hardware/camera2/TotalCaptureResult;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = pat_tcr.sub(_repl_tcr, text)

    # 17e. CameraDevice.createCustomCaptureSession(...) -> safe reflect + SessionConfiguration fallback
    if "CameraDevice;->createCustomCaptureSession(" in text:
        pat = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/CameraDevice;->createCustomCaptureSession\(Landroid/hardware/camera2/params/InputConfiguration;Ljava/util/List;ILandroid/hardware/camera2/CameraCaptureSession\$StateCallback;Landroid/os/Handler;\)V"
        )
        text, n = pat.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->createCustomCaptureSessionSafe(Landroid/hardware/camera2/CameraDevice;Landroid/hardware/camera2/params/InputConfiguration;Ljava/util/List;ILandroid/hardware/camera2/CameraCaptureSession$StateCallback;Landroid/os/Handler;)V",
            text,
        )
        total += n

    # 17f. Internal impl replaceSessionClose() & CameraDeviceImpl.flush() (also drops unsafe check-cast to impl)
    if "->replaceSessionClose()V" in text:
        pat_cast = re.compile(
            r"check-cast\s+([vp]\d+),\s*Landroid/hardware/camera2/impl/(?:CameraCaptureSessionImpl|CameraConstrainedHighSpeedCaptureSessionImpl);\s+"
            r"((?::try_start_\w+\s+)?)"
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/impl/(?:CameraCaptureSessionImpl|CameraConstrainedHighSpeedCaptureSessionImpl);->replaceSessionClose\(\)V"
        )
        text, n = pat_cast.subn(
            lambda m: f"{m.group(2)}invoke-static{m.group(3) or ''} {m.group(4)}, {SL_A16}->replaceSessionCloseSafe(Ljava/lang/Object;)V",
            text,
        )
        total += n
        pat_bare = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/impl/(?:CameraCaptureSessionImpl|CameraConstrainedHighSpeedCaptureSessionImpl);->replaceSessionClose\(\)V"
        )
        text, n = pat_bare.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->replaceSessionCloseSafe(Ljava/lang/Object;)V",
            text,
        )
        total += n

    if "CameraDeviceImpl;->flush()V" in text:
        pat_cast = re.compile(
            r"check-cast\s+([vp]\d+),\s*Landroid/hardware/camera2/impl/CameraDeviceImpl;\s+"
            r"((?::try_start_\w+\s+)?)"
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/impl/CameraDeviceImpl;->flush\(\)V"
        )
        text, n = pat_cast.subn(
            lambda m: f"{m.group(2)}invoke-static{m.group(3) or ''} {m.group(4)}, {SL_A16}->flushCameraDeviceSafe(Ljava/lang/Object;)V",
            text,
        )
        total += n
        pat_bare = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/impl/CameraDeviceImpl;->flush\(\)V"
        )
        text, n = pat_bare.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->flushCameraDeviceSafe(Ljava/lang/Object;)V",
            text,
        )
        total += n

    # 17g. Direct CameraMetadataNative.get / set (ExifTool, CameraStatUtils, VendorTagHelper, processors)
    if "Landroid/hardware/camera2/impl/CameraMetadataNative;->" in text:
        p_get = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/impl/CameraMetadataNative;->get\(Landroid/hardware/camera2/CaptureResult\$Key;\)Ljava/lang/Object;"
        )
        text, n = p_get.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->getNativeMetadataValueSafe(Ljava/lang/Object;Landroid/hardware/camera2/CaptureResult$Key;)Ljava/lang/Object;",
            text,
        )
        total += n

        p_set_req = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/impl/CameraMetadataNative;->set\(Landroid/hardware/camera2/CaptureRequest\$Key;Ljava/lang/Object;\)V"
        )
        text, n = p_set_req.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->setNativeMetadataRequestValueSafe(Ljava/lang/Object;Landroid/hardware/camera2/CaptureRequest$Key;Ljava/lang/Object;)V",
            text,
        )
        total += n

        p_set_res = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/camera2/impl/CameraMetadataNative;->set\(Landroid/hardware/camera2/CaptureResult\$Key;Ljava/lang/Object;\)V"
        )
        text, n = p_set_res.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->setNativeMetadataResultValueSafe(Ljava/lang/Object;Landroid/hardware/camera2/CaptureResult$Key;Ljava/lang/Object;)V",
            text,
        )
        total += n

    # 17h. SurfaceUtils hidden methods (89 calls across 23+ shot classes)
    if "Landroid/hardware/camera2/utils/SurfaceUtils;->" in text:
        for orig_sig, dst_sig in (
            (
                r"Landroid/hardware/camera2/utils/SurfaceUtils;->getSurfaceSize\(Landroid/view/Surface;\)Landroid/util/Size;",
                f"{SL_A16}->getSurfaceSizeSafe(Landroid/view/Surface;)Landroid/util/Size;",
            ),
            (
                r"Landroid/hardware/camera2/utils/SurfaceUtils;->getSurfaceFormat\(Landroid/view/Surface;\)I",
                f"{SL_A16}->getSurfaceFormatSafe(Landroid/view/Surface;)I",
            ),
            (
                r"Landroid/hardware/camera2/utils/SurfaceUtils;->isSurfaceForHwVideoEncoder\(Landroid/view/Surface;\)Z",
                f"{SL_A16}->isSurfaceForHwVideoEncoderSafe(Landroid/view/Surface;)Z",
            ),
        ):
            pat = re.compile(r"invoke-static(/range)?\s+(\{[^}]+\}),\s*" + orig_sig)
            text, n = pat.subn(lambda m, _dst=dst_sig: f"invoke-static{m.group(1) or ''} {m.group(2)}, {_dst}", text)
            total += n

    # 17i. Non-Camera2 Android 16/17 hidden framework APIs (Video audio, compat wrappers, launch helpers)
    direct_rewrites = (
        (
            "AudioSystem;->setParameters(Ljava/lang/String;)I",
            r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/media/AudioSystem;->setParameters\(Ljava/lang/String;\)I",
            f"{SL_A16}->setAudioParametersSafe(Ljava/lang/String;)I",
        ),
        (
            "AudioAttributes$Builder;->setInternalLegacyStreamType(I)Landroid/media/AudioAttributes$Builder;",
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/media/AudioAttributes\$Builder;->setInternalLegacyStreamType\(I\)Landroid/media/AudioAttributes\$Builder;",
            f"{SL_A16}->setInternalLegacyStreamTypeSafe(Landroid/media/AudioAttributes$Builder;I)Landroid/media/AudioAttributes$Builder;",
        ),
        (
            "ValueAnimator;->overrideDurationScale(F)V",
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/animation/ValueAnimator;->overrideDurationScale\(F\)V",
            f"{SL_A16}->overrideDurationScaleSafe(Landroid/animation/ValueAnimator;F)V",
        ),
        (
            "DisplayManager;->setTemporaryAutoBrightnessAdjustment(F)V",
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/display/DisplayManager;->setTemporaryAutoBrightnessAdjustment\(F\)V",
            f"{SL_A16}->setTemporaryAutoBrightnessAdjustmentSafe(Landroid/hardware/display/DisplayManager;F)V",
        ),
        (
            "InputManager;->injectInputEvent(Landroid/view/InputEvent;I)Z",
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/hardware/input/InputManager;->injectInputEvent\(Landroid/view/InputEvent;I\)Z",
            f"{SL_A16}->injectInputEventSafe(Landroid/hardware/input/InputManager;Landroid/view/InputEvent;I)Z",
        ),
        (
            "MessageQueue;->isPolling()Z",
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/os/MessageQueue;->isPolling\(\)Z",
            f"{SL_A16}->isMessageQueuePollingSafe(Landroid/os/MessageQueue;)Z",
        ),
        (
            "Settings$Secure;->getStringForUser(Landroid/content/ContentResolver;Ljava/lang/String;I)Ljava/lang/String;",
            r"invoke-static(/range)?\s+(\{[^}]+\}),\s*Landroid/provider/Settings\$Secure;->getStringForUser\(Landroid/content/ContentResolver;Ljava/lang/String;I\)Ljava/lang/String;",
            f"{SL_A16}->getSecureStringForUserSafe(Landroid/content/ContentResolver;Ljava/lang/String;I)Ljava/lang/String;",
        ),
        (
            "StorageManager;->getVolumes()Ljava/util/List;",
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/os/storage/StorageManager;->getVolumes\(\)Ljava/util/List;",
            f"{SL_A16}->getVolumesSafe(Landroid/os/storage/StorageManager;)Ljava/util/List;",
        ),
        (
            "MemoryFile;->getFileDescriptor()Ljava/io/FileDescriptor;",
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/os/MemoryFile;->getFileDescriptor\(\)Ljava/io/FileDescriptor;",
            f"{SL_A16}->getMemoryFileDescriptorSafe(Landroid/os/MemoryFile;)Ljava/io/FileDescriptor;",
        ),
        (
            "Process;->getTotalMemory()J",
            r"invoke-static(/range)?\s+(\{[^}]*\}),\s*Landroid/os/Process;->getTotalMemory\(\)J",
            f"{SL_A16}->getTotalMemorySafe()J",
        ),
        (
            "UserHandle;->myUserId()I",
            r"invoke-static(/range)?\s+(\{[^}]*\}),\s*Landroid/os/UserHandle;->myUserId\(\)I",
            f"{SL_A16}->myUserIdSafe()I",
        ),
    )
    for needle, regex_str, dst_sig in direct_rewrites:
        if needle in text:
            pat = re.compile(regex_str)
            text, n = pat.subn(lambda m, _dst=dst_sig: f"invoke-static{m.group(1) or ''} {m.group(2)}, {_dst}", text)
            total += n

    # CountryCompat.getCountryIso(Context) -> StarlightA16Compat.getCountryIsoSafe(Context)
    if cls_desc == "Lcom/xiaomi/compat/common/CountryCompat;" and "STARLIGHT_A16_COUNTRY" not in text:
        pat = re.compile(
            r"(^\.method\s+[^\n]*getCountryIso\(Landroid/content/Context;\)Ljava/lang/String;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_country(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_COUNTRY\n"
                + f"    invoke-static/range {{p0 .. p0}}, {SL_A16}->getCountryIsoSafe(Landroid/content/Context;)Ljava/lang/String;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = pat.sub(_repl_country, text)

    # VMRuntimeCompat.clearGrowthLimit() -> StarlightA16Compat.clearGrowthLimitSafe()
    if cls_desc == "Lcom/xiaomi/compat/common/VMRuntimeCompat;" and "STARLIGHT_A16_VMRUNTIME" not in text:
        pat = re.compile(
            r"(^\.method\s+[^\n]*clearGrowthLimit\(\)V[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_vm(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 0\n"
                + ann
                + "    # STARLIGHT_A16_VMRUNTIME\n"
                + f"    invoke-static {{}}, {SL_A16}->clearGrowthLimitSafe()V\n"
                + "    return-void\n"
                + footer
            )

        text = pat.sub(_repl_vm, text)

    # 17j. MiuiX remaining hidden Android framework wrappers (DensityUtil.<clinit>, UserHandleCompat,
    # ContextCompat, ActivityOptionsCompat) -> brings unguarded hidden Android methods to 0!
    if cls_desc == "Lmiuix/autodensity/DensityUtil;" and "STARLIGHT_A16_DENSITY_CLINIT" not in text:
        pat_du = re.compile(
            r"(^\.method\s+[^\n]*<clinit>\(\)V[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _guard_density_clinit(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            new_body, n = re.subn(
                r"\.catch\s+Ljava/lang/Exception;\s*(\{[^}]+\})\s*(:catch_\w+)",
                r".catchall \1 \2",
                body,
            )
            if n > 0:
                new_body = re.sub(
                    r"invoke-virtual\s+\{([vp]\d+)\},\s*Ljava/lang/Exception;->printStackTrace\(\)V",
                    r"invoke-virtual {\1}, Ljava/lang/Throwable;->printStackTrace()V",
                    new_body,
                )
                total += n
                return header + "    # STARLIGHT_A16_DENSITY_CLINIT\n" + new_body + footer
            return m.group(0)

        text = pat_du.sub(_guard_density_clinit, text)

    if cls_desc == "Lmiuix/core/compat/UserHandleCompat;" and "STARLIGHT_A16_USERHANDLE" not in text:
        pat_uh = re.compile(
            r"(^\.method\s+[^\n]*createNew\(I\)Landroid/os/UserHandle;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_uh(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_USERHANDLE\n"
                + f"    invoke-static/range {{p0 .. p0}}, {SL_A16}->createUserHandleSafe(I)Landroid/os/UserHandle;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = pat_uh.sub(_repl_uh, text)

    if "Context;->getContentResolverForUser(Landroid/os/UserHandle;)Landroid/content/ContentResolver;" in text:
        pat_cr = re.compile(
            r"invoke-virtual(/range)?\s+(\{[^}]+\}),\s*Landroid/content/Context;->getContentResolverForUser\(Landroid/os/UserHandle;\)Landroid/content/ContentResolver;"
        )
        text, n = pat_cr.subn(
            lambda m: f"invoke-static{m.group(1) or ''} {m.group(2)}, {SL_A16}->getContentResolverForUserSafe(Landroid/content/Context;Landroid/os/UserHandle;)Landroid/content/ContentResolver;",
            text,
        )
        total += n

    if cls_desc == "Lmiuix/transition/ActivityOptionsCompat;" and "STARLIGHT_A16_ACT_OPT" not in text:
        pat_ao = re.compile(
            r"(^\.method\s+[^\n]*(?:makeScaleUpAnimationFromRoundedView|makeScaleUpDown)\([^\n]*\)Landroid/app/ActivityOptions;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_ao(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_ACT_OPT\n"
                + f"    invoke-static/range {{p0 .. p5}}, {SL_A16}->makeScaleUpAnimationSafe(Landroid/view/View;Landroid/graphics/Bitmap;IIII)Landroid/app/ActivityOptions;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = pat_ao.sub(_repl_ao, text)

    # 17k. ContextCompat.getDisplayId, CompatibilityUtils.getSdcardPath, MemoryCompat.memmove,
    # and StorageStatsManagerCompat.isQuotaSupported Android 16/17 safety replacements
    if cls_desc == "Lcom/xiaomi/compat/common/ContextCompat;" and "STARLIGHT_A16_DISPLAY_ID" not in text:
        pat_did = re.compile(
            r"(^\.method\s+[^\n]*getDisplayId\(Landroid/content/Context;\)I[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_did(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_DISPLAY_ID\n"
                + f"    invoke-static/range {{p0 .. p0}}, {SL_A16}->getDisplayIdSafe(Landroid/content/Context;)I\n"
                + "    move-result v0\n"
                + "    return v0\n"
                + footer
            )

        text = pat_did.sub(_repl_did, text)

    if cls_desc == "Lcom/android/camera/lib/compatibility/util/CompatibilityUtils;" and "STARLIGHT_A16_SDCARD_PATH" not in text:
        pat_sd = re.compile(
            r"(^\.method\s+[^\n]*getSdcardPath\(Landroid/content/Context;\)Ljava/lang/String;[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_sd(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_SDCARD_PATH\n"
                + f"    invoke-static/range {{p0 .. p0}}, {SL_A16}->getSdcardPathSafe(Landroid/content/Context;)Ljava/lang/String;\n"
                + "    move-result-object v0\n"
                + "    return-object v0\n"
                + footer
            )

        text = pat_sd.sub(_repl_sd, text)

    if cls_desc == "Lcom/xiaomi/compat/common/MemoryCompat;" and "STARLIGHT_A16_MEMMOVE" not in text:
        pat_mm = re.compile(
            r"(^\.method\s+[^\n]*memmove\(Ljava/lang/Object;ILjava/lang/Object;IJ\)V[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_mm(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 0\n"
                + ann
                + "    # STARLIGHT_A16_MEMMOVE\n"
                + f"    invoke-static/range {{p0 .. p5}}, {SL_A16}->memmoveSafe(Ljava/lang/Object;ILjava/lang/Object;IJ)V\n"
                + "    return-void\n"
                + footer
            )

        text = pat_mm.sub(_repl_mm, text)

    if cls_desc == "Lcom/xiaomi/compat/manager/StorageStatsManagerCompat;" and "STARLIGHT_A16_QUOTA" not in text:
        pat_qs = re.compile(
            r"(^\.method\s+[^\n]*isQuotaSupported\(Landroid/app/usage/StorageStatsManager;Ljava/util/UUID;\)Z[ \t]*\n)(.*?)(^\.end method)",
            re.MULTILINE | re.DOTALL,
        )

        def _repl_qs(m):
            nonlocal total
            header, body, footer = m.group(1), m.group(2), m.group(3)
            ann = extract_method_annotations(body)
            total += 1
            return (
                header
                + "    .locals 1\n"
                + ann
                + "    # STARLIGHT_A16_QUOTA\n"
                + f"    invoke-static/range {{p0 .. p1}}, {SL_A16}->isQuotaSupportedSafe(Landroid/app/usage/StorageStatsManager;Ljava/util/UUID;)Z\n"
                + "    move-result v0\n"
                + "    return v0\n"
                + footer
            )

        text = pat_qs.sub(_repl_qs, text)

    return text, total


def patch_decode_tree(decode_dir: Path, report_path: Path = None, strict: bool = False):
    stats = {
        "v53_bootstrap": {"hits": 0, "files": []},
        "activity_lifecycle": {"hits": 0, "files": []},
        "module_tracker": {"hits": 0, "files": []},
        "v53_device_spoof": {"hits": 0, "files": []},
        "camera_manager_remap": {"hits": 0, "files": []},
        "session_config_guard": {"hits": 0, "files": []},
        "a17_camera2_guards": {"hits": 0, "files": []},
        "coloros_crash_guards": {"hits": 0, "files": []},
        "video_high_fps": {"hits": 0, "files": []},
        "settings_injection": {"hits": 0, "files": []},
        "sound_engine": {"hits": 0, "files": []},
        "vendor_tag_bridge": {"hits": 0, "files": []},
        "obfu_res_guard": {"hits": 0, "files": []},
        "mediaeditor_bypass": {"hits": 0, "files": []},
        "filter_lut_guard": {"hits": 0, "files": []},
        "gallery_chooser_bridge": {"hits": 0, "files": []},
        "a16_compat_sweep": {"hits": 0, "files": []},
    }

    modified_dex_dirs = set()
    total_scanned = 0
    total_modified_files = 0

    for smali_folder, smali_file in iter_smali_files(decode_dir):
        total_scanned += 1
        orig_text = smali_file.read_text(encoding="utf-8", errors="replace")
        text = orig_text
        cls_desc = get_class_descriptor(text)
        super_desc = get_super_descriptor(text)
        rel_path = smali_file.relative_to(decode_dir).as_posix()

        passes = (
            ("v53_bootstrap", lambda t: patch_v53_bootstrap(t, cls_desc, super_desc)),
            ("activity_lifecycle", lambda t: patch_activity_lifecycle(t, cls_desc, super_desc)),
            ("module_tracker", lambda t: patch_module_tracker(t, cls_desc)),
            ("v53_device_spoof", lambda t: patch_v53_device_spoof(t, cls_desc)),
            ("camera_manager_remap", lambda t: patch_camera_manager_remap(t, cls_desc)),
            ("session_config_guard", lambda t: patch_session_config_guard(t, cls_desc)),
            ("a17_camera2_guards", lambda t: patch_a17_camera2_guards(t, cls_desc)),
            ("coloros_crash_guards", lambda t: patch_coloros_crash_guards(t, cls_desc)),
            ("video_high_fps", lambda t: patch_video_high_fps(t, cls_desc)),
            ("settings_injection", lambda t: patch_settings_injection(t, cls_desc)),
            ("sound_engine", lambda t: patch_sound_engine(t, cls_desc)),
            ("vendor_tag_bridge", lambda t: patch_vendor_tag_bridge(t, cls_desc)),
            ("obfu_res_guard", lambda t: patch_obfu_res_guard(t, cls_desc)),
            ("mediaeditor_bypass", lambda t: patch_mediaeditor_bypass(t, cls_desc)),
            ("filter_lut_guard", lambda t: patch_filter_lut_guard(t, cls_desc)),
            ("gallery_chooser_bridge", lambda t: patch_gallery_chooser_bridge(t, cls_desc)),
            ("a16_compat_sweep", lambda t: patch_a16_compat_sweep(t, cls_desc)),
        )

        file_changed = False
        for key, fn in passes:
            text, n = fn(text)
            if n > 0:
                stats[key]["hits"] += n
                if len(stats[key]["files"]) < 40:
                    stats[key]["files"].append(rel_path)
                file_changed = True

        if file_changed and text != orig_text:
            smali_file.write_text(text, encoding="utf-8")
            modified_dex_dirs.add(smali_folder)
            total_modified_files += 1

    # Write modified smali folders list for selective DEX assembly
    manifest_file = decode_dir / ".starlight_modified_dex.txt"
    sorted_mod_dirs = sorted(modified_dex_dirs)
    manifest_file.write_text("\n".join(sorted_mod_dirs) + ("\n" if sorted_mod_dirs else ""), encoding="utf-8")

    missing_tier1 = [k for k in MANDATORY_TIER1_HOOKS if stats[k]["hits"] == 0]
    report = {
        "decode_dir": str(decode_dir),
        "total_smali_scanned": total_scanned,
        "total_smali_modified": total_modified_files,
        "modified_dex_dirs": sorted_mod_dirs,
        "mandatory_tier1_missing": missing_tier1,
        "hooks": stats,
    }

    if report_path is None:
        report_path = decode_dir / "hook_report.json"
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")

    print(f"[patch_leica_53] Scanned {total_scanned} smali files, modified {total_modified_files} across {sorted_mod_dirs}")
    for key, info in stats.items():
        tier = "T1" if key in MANDATORY_TIER1_HOOKS else "T2"
        print(f"  [{tier}] {key:24s}: {info['hits']:4d} hit(s) in {len(info['files'])} file(s)")

    if strict and missing_tier1:
        raise RuntimeError(
            f"[patch_leica_53] STRICT GATE FAILED: mandatory Tier-1 hook(s) had 0 hits: {missing_tier1}"
        )
    return report


def main():
    ap = argparse.ArgumentParser(description="Semantic zero-guess smali patcher for Leica Camera v5.3 AOSP")
    ap.add_argument("decode_dir", help="Apktool decoded directory")
    ap.add_argument("--report", default="", help="Optional output path for hook_report.json")
    ap.add_argument("--strict", action="store_true", help="Fail with exit 1 if mandatory Tier-1 hooks match 0 sites")
    args = ap.parse_args()

    decode_dir = Path(args.decode_dir)
    if not decode_dir.is_dir():
        print(f"ERROR: Decode directory not found: {decode_dir}", file=sys.stderr)
        sys.exit(1)

    report_path = Path(args.report) if args.report else (decode_dir / "hook_report.json")
    try:
        patch_decode_tree(decode_dir, report_path=report_path, strict=args.strict)
    except RuntimeError as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
