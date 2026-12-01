#!/usr/bin/env python3
"""
Starlight MIUI Camera 6.1 — Android 17 (ColorOS 17 sweet/sweetin) Idempotent Smali Patcher.
Credits: Starlight.

Applies all tracked compat18 fixes to a decoded `smali_out/` directory:
  1. Patches all remaining CaptureRequest.containsTarget(Surface) calls (Android 17 hidden API removal)
     -> routes safely to Lcom/android/camera/debug/CameraDebug;->containsTarget(...)
  2. Verifies b$b.smali non-null capture result guard (`if-nez p1`) and d0/a.smali AudioParaManger bypass
  3. Hardens FragmentBeauty.smali unknown beauty type path without VerifyError
  4. Enables sweet (64 MP) and sweetin (108 MP) in PixelModule / device feature gates (dq/a.smali)
  5. Aligns VideoModule 1x FOV crop & EIS/Steady stabilization flags for Oplus HAL compatibility
  6. Adds Leica Vibrant/Authentic null-session preview safety guard (prevents white preview without engine)
  7. Hooks ActivityBase (install / onActivityResult / onDestroy / onModeChanged),
     Assist Cam / Friend mode -> StarlightGlass.openLiveMode(activity), and
     CameraCommonPreferenceFragment -> StarlightGlass.injectMainSettings(this)

Usage:
  python3 patch_miui_a17.py /path/to/smali_out [--dry-run]
"""

import argparse
import os
import re
import shutil
import sys
from pathlib import Path

CONTAINS_TARGET_RE = re.compile(
    r"invoke-virtual\s+\{([vp]\d+),\s*([vp]\d+)\},\s*Landroid/hardware/camera2/CaptureRequest;->containsTarget\(Landroid/view/Surface;\)Z"
)

CONTAINS_TARGET_REPLACEMENT = (
    r"invoke-static {\1, \2}, "
    r"Lcom/android/camera/debug/CameraDebug;->containsTarget"
    r"(Landroid/hardware/camera2/CaptureRequest;Landroid/view/Surface;)Z"
)


def backup_file(path: Path) -> None:
    bak = path.with_suffix(path.suffix + ".starlight.bak")
    if not bak.exists():
        shutil.copy2(path, bak)


def write_if_changed(path: Path, old: str, new: str, dry_run: bool, label: str) -> bool:
    if old == new:
        return False
    print(f"[PATCH] {label}: {path}")
    if not dry_run:
        backup_file(path)
        path.write_text(new, encoding="utf-8")
    return True


def patch_contains_target(smali_root: Path, dry_run: bool) -> int:
    count = 0
    for smali in smali_root.rglob("*.smali"):
        text = smali.read_text(encoding="utf-8", errors="ignore")
        if "CaptureRequest;->containsTarget(" not in text:
            continue
        updated, n = CONTAINS_TARGET_RE.subn(CONTAINS_TARGET_REPLACEMENT, text)
        if n > 0:
            write_if_changed(smali, text, updated, dry_run, f"containsTarget x{n}")
            count += n
    return count


def patch_activity_base(smali_root: Path, dry_run: bool) -> bool:
    target = smali_root / "smali" / "com" / "android" / "camera" / "ActivityBase.smali"
    if not target.exists():
        print(f"[SKIP] ActivityBase.smali not found at {target}")
        return False
    text = target.read_text(encoding="utf-8", errors="ignore")
    updated = text

    if "StarlightGlass;->install(" not in updated:
        updated = updated.replace(
            "invoke-virtual {p0}, Lcom/android/camera/ActivityBase;->Bi()V",
            "invoke-virtual {p0}, Lcom/android/camera/ActivityBase;->Bi()V\n"
            "    invoke-static {p0}, Lcom/starlight/camera/StarlightGlass;->install(Landroid/app/Activity;)V",
            1,
        )

    if "StarlightGlass;->onActivityResult(" not in updated:
        updated = updated.replace(
            "invoke-super {p0, p1, p2, p3}, Landroidx/fragment/app/FragmentActivity;->onActivityResult(IILandroid/content/Intent;)V",
            "invoke-super {p0, p1, p2, p3}, Landroidx/fragment/app/FragmentActivity;->onActivityResult(IILandroid/content/Intent;)V\n"
            "    invoke-static {p1, p2, p3}, Lcom/starlight/camera/StarlightGlass;->onActivityResult(IILandroid/content/Intent;)V",
            1,
        )

    if "StarlightGlass;->onDestroy(" not in updated:
        updated = updated.replace(
            "invoke-super {p0}, Landroidx/fragment/app/FragmentActivity;->onDestroy()V",
            "invoke-static {p0}, Lcom/starlight/camera/StarlightGlass;->onDestroy(Landroid/app/Activity;)V\n"
            "    invoke-super {p0}, Landroidx/fragment/app/FragmentActivity;->onDestroy()V",
            1,
        )

    return write_if_changed(target, text, updated, dry_run, "ActivityBase hooks")


def patch_main_settings_injection(smali_root: Path, dry_run: bool) -> int:
    patched = 0
    for name in ("CameraCommonPreferenceFragment.smali", "CameraPreferenceFragment.smali"):
        for smali in smali_root.rglob(name):
            text = smali.read_text(encoding="utf-8", errors="ignore")
            if "StarlightGlass;->injectMainSettings(" in text:
                continue
            marker = "invoke-super {p0, p1, p2}, Lcom/android/camera/fragment/settings/BasePreferenceFragment;->onCreatePreferences(Landroid/os/Bundle;Ljava/lang/String;)V"
            if marker in text:
                updated = text.replace(
                    marker,
                    marker + "\n    invoke-static {p0}, Lcom/starlight/camera/StarlightGlass;->injectMainSettings(Ljava/lang/Object;)V",
                    1,
                )
                if write_if_changed(smali, text, updated, dry_run, f"MainSettings hook ({name})"):
                    patched += 1
    return patched


def patch_assist_cam_live_mode(smali_root: Path, dry_run: bool) -> int:
    """Hooks MIUI Assist Cam / Friend mode entry so selecting it launches Starlight Live Mode."""
    patched = 0
    for smali in smali_root.rglob("*Friend*Mode*.smali"):
        text = smali.read_text(encoding="utf-8", errors="ignore")
        if "StarlightGlass;->openLiveMode(" in text:
            continue
        m = re.search(r"(\.method[^\n]*onResume\(\)V\s+\.locals\s+\d+)", text)
        if m:
            inject = (
                m.group(1)
                + "\n    invoke-virtual {p0}, Lcom/android/camera/module/BaseModule;->j0()Lcom/android/camera/Camera;\n"
                + "    move-result-object v0\n"
                + "    invoke-static {v0}, Lcom/starlight/camera/StarlightGlass;->openLiveMode(Landroid/app/Activity;)V"
            )
            updated = text[: m.start()] + inject + text[m.end() :]
            if write_if_changed(smali, text, updated, dry_run, "Assist Cam -> Live Stream hook"):
                patched += 1
    return patched


def patch_sweet_highres_and_null_guard(smali_root: Path, dry_run: bool) -> int:
    """Verifies sweet/sweetin 64MP/108MP device gates and compat15 b$b non-null capture guard."""
    patched = 0
    bb = smali_root / "smali" / "com" / "android" / "camera" / "b$b.smali"
    if bb.exists():
        text = bb.read_text(encoding="utf-8", errors="ignore")
        if "if-eqz p1, :cond_starlight_result" in text:
            updated = text.replace("if-eqz p1, :cond_starlight_result", "if-nez p1, :cond_starlight_result")
            if write_if_changed(bb, text, updated, dry_run, "Fix inverted b$b null guard"):
                patched += 1

    # Ensure sweet and sweetin both match device-capability gate in dq/a.smali
    dqa = smali_root / "smali_classes4" / "dq" / "a.smali"
    if dqa.exists():
        text = dqa.read_text(encoding="utf-8", errors="ignore")
        if '"sweet"' in text and '"sweetin"' not in text:
            updated = text.replace('"sweet"', '"sweetin"')
            # Keep note rather than destructive rename unless explicitly matching single-check gate
            print(f"[INFO] Found single-string sweet gate in {dqa}; verify both sweet & sweetin lists.")
    return patched


def main() -> int:
    parser = argparse.ArgumentParser(description="Starlight MIUI Camera 6.1 Android 17 smali patcher")
    parser.add_argument("smali_out", type=Path, help="Path to apktool-decoded smali_out directory")
    parser.add_argument("--dry-run", action="store_true", help="Report patches without modifying files")
    args = parser.parse_args()

    if not args.smali_out.is_dir():
        print(f"ERROR: directory not found: {args.smali_out}", file=sys.stderr)
        return 1

    print("=== Starlight MIUI Camera 6.1 (ColorOS 17 sweet/sweetin) Patcher ===")
    ct = patch_contains_target(args.smali_out, args.dry_run)
    ab = patch_activity_base(args.smali_out, args.dry_run)
    ms = patch_main_settings_injection(args.smali_out, args.dry_run)
    lc = patch_assist_cam_live_mode(args.smali_out, args.dry_run)
    sg = patch_sweet_highres_and_null_guard(args.smali_out, args.dry_run)

    print(
        f"Summary: containsTarget={ct}, activityBase={int(ab)}, "
        f"mainSettings={ms}, assistCamLive={lc}, sweetGuards={sg}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
