#!/usr/bin/env python3
"""
Starlight MIUI Camera 6.1 — Android 17 (ColorOS 17 sweet/sweetin) Verified Smali Patcher.
Credits: Starlight.

Applies verified compat18 smali patches to an apktool-decoded `smali_out/` tree:
  1. Patches any remaining CaptureRequest.containsTarget(Surface) calls -> CameraDebug.containsTarget
  2. Hooks ActivityBase.smali: install(onCreate), onActivityResult, and onDestroy (miuix AppCompatActivity)
  3. Hooks BaseModule.onActive() -> StarlightGlass.onModeChanged(getActivity(), getModuleIndex())
     so Photo/Video/Live native toolbar visibility updates automatically on every mode switch
  4. Hooks CameraCommonPreferenceFragment.smali -> StarlightGlass.injectMainSettings(this, this.q)
     so all StarUpscale, ColorOS 17 Liquid Glass, Live Stream, and sweet/sweetin controls live in Main Settings
  5. Repurposes Assist Cam / Friend Mode (mode 226 / 0xe2):
     - Ensures FriendModuleEntry.support() returns true
     - Hooks FriendModule.onActive() -> StarlightGlass.openLiveMode(activity)
     - Redirects FriendWizardFragment.onResume() away from Xiaomi's two-phone Wi-Fi Direct wizard
       directly into Starlight Live Stream Mode
  6. Enables safe gated MIUI 6.1 modes (Street, Polaroid) and verifies b$b non-null capture guard

Usage:
  python3 patch_miui_a17.py /path/to/smali_out [--dry-run]
"""

import argparse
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
            "invoke-virtual {p0}, Lcom/android/camera/ActivityBase;->Bi()V\n\n"
            "    invoke-static {p0}, Lcom/starlight/camera/StarlightGlass;->install(Landroid/app/Activity;)V",
            1,
        )

    if "StarlightGlass;->onActivityResult(" not in updated:
        updated = updated.replace(
            "invoke-super {p0, p1, p2, p3}, Landroidx/fragment/app/FragmentActivity;->onActivityResult(IILandroid/content/Intent;)V",
            "invoke-super {p0, p1, p2, p3}, Landroidx/fragment/app/FragmentActivity;->onActivityResult(IILandroid/content/Intent;)V\n\n"
            "    invoke-static {p1, p2, p3}, Lcom/starlight/camera/StarlightGlass;->onActivityResult(IILandroid/content/Intent;)V",
            1,
        )

    if "StarlightGlass;->onDestroy(" not in updated:
        for super_destroy in (
            "invoke-super {p0}, Lmiuix/appcompat/app/AppCompatActivity;->onDestroy()V",
            "invoke-super {p0}, Landroidx/fragment/app/FragmentActivity;->onDestroy()V",
        ):
            if super_destroy in updated:
                updated = updated.replace(
                    super_destroy,
                    "invoke-static {p0}, Lcom/starlight/camera/StarlightGlass;->onDestroy(Landroid/app/Activity;)V\n\n"
                    f"    {super_destroy}",
                    1,
                )
                break

    return write_if_changed(target, text, updated, dry_run, "ActivityBase hooks")


def patch_base_module_mode_hook(smali_root: Path, dry_run: bool) -> bool:
    target = smali_root / "smali_classes2" / "com" / "android" / "camera" / "module" / "BaseModule.smali"
    if not target.exists():
        print(f"[SKIP] BaseModule.smali not found at {target}")
        return False
    text = target.read_text(encoding="utf-8", errors="ignore")
    if "StarlightGlass;->onModeChanged(" in text:
        return False

    marker = ".method public onActive()V\n    .locals 4"
    if marker not in text:
        print("[SKIP] BaseModule.onActive() marker not matched")
        return False

    hook = (
        f"{marker}\n\n"
        "    invoke-virtual {p0}, Lcom/android/camera/module/BaseModule;->getActivity()Landroidx/fragment/app/FragmentActivity;\n"
        "    move-result-object v0\n\n"
        "    invoke-virtual {p0}, Lcom/android/camera/module/BaseModule;->getModuleIndex()I\n"
        "    move-result v1\n\n"
        "    invoke-static {v0, v1}, Lcom/starlight/camera/StarlightGlass;->onModeChanged(Landroid/app/Activity;I)V"
    )
    updated = text.replace(marker, hook, 1)
    return write_if_changed(target, text, updated, dry_run, "BaseModule.onActive -> onModeChanged")


def patch_main_settings_injection(smali_root: Path, dry_run: bool) -> int:
    target = (
        smali_root
        / "smali"
        / "com"
        / "android"
        / "camera"
        / "fragment"
        / "settings"
        / "CameraCommonPreferenceFragment.smali"
    )
    if not target.exists():
        print(f"[SKIP] CameraCommonPreferenceFragment.smali not found at {target}")
        return 0
    text = target.read_text(encoding="utf-8", errors="ignore")
    if "StarlightGlass;->injectMainSettings(" in text:
        return 0

    anchor = '    const-string/jumbo v2, "pref_other_setting"'
    if anchor not in text:
        print("[SKIP] CameraCommonPreferenceFragment anchor not found")
        return 0

    inject = (
        "    iget-object v4, p0, Lcom/android/camera/fragment/settings/BasePreferenceFragment;->q:Landroidx/preference/PreferenceScreen;\n\n"
        "    invoke-static {p0, v4}, Lcom/starlight/camera/StarlightGlass;->injectMainSettings(Ljava/lang/Object;Ljava/lang/Object;)V\n\n"
        f"{anchor}"
    )
    updated = text.replace(anchor, inject, 1)
    return 1 if write_if_changed(target, text, updated, dry_run, "MainSettings Starlight injection") else 0


def patch_assist_cam_live_mode(smali_root: Path, dry_run: bool) -> int:
    patched = 0

    # 1. Force FriendModuleEntry.support() -> true on sweet/sweetin
    entry = smali_root / "smali" / "com" / "android" / "camera" / "features" / "mode" / "shothelper" / "FriendModuleEntry.smali"
    if entry.exists():
        text = entry.read_text(encoding="utf-8", errors="ignore")
        m = re.search(r"(\.method public support\(\)Z.*?\.end method)", text, re.S)
        if m and "const/4 v0, 0x1\n    return v0" not in m.group(1):
            repl = ".method public support()Z\n    .locals 1\n\n    const/4 v0, 0x1\n\n    return v0\n.end method"
            updated = text[: m.start()] + repl + text[m.end() :]
            if write_if_changed(entry, text, updated, dry_run, "FriendModuleEntry.support -> true"):
                patched += 1

    # 2. Hook FriendModule.onActive() -> StarlightGlass.openLiveMode(activity)
    friend_mod = smali_root / "smali_classes2" / "com" / "android" / "camera" / "module" / "FriendModule.smali"
    if friend_mod.exists():
        text = friend_mod.read_text(encoding="utf-8", errors="ignore")
        if "StarlightGlass;->openLiveMode(" not in text:
            anchor = (
                "    invoke-virtual {p0}, Lcom/android/camera/module/BaseModule;->getActivity()Landroidx/fragment/app/FragmentActivity;\n\n"
                "    move-result-object v0"
            )
            if anchor in text:
                updated = text.replace(
                    anchor,
                    anchor + "\n\n    invoke-static {v0}, Lcom/starlight/camera/StarlightGlass;->openLiveMode(Landroid/app/Activity;)V",
                    1,
                )
                if write_if_changed(friend_mod, text, updated, dry_run, "FriendModule.onActive -> openLiveMode"):
                    patched += 1

    # 3. Redirect FriendWizardFragment.onResume() straight into Starlight Live Mode
    wizard = (
        smali_root
        / "smali_classes2"
        / "com"
        / "android"
        / "camera2"
        / "compat"
        / "theme"
        / "custom"
        / "mm"
        / "friend"
        / "wizad"
        / "FriendWizardFragment.smali"
    )
    if wizard.exists():
        text = wizard.read_text(encoding="utf-8", errors="ignore")
        if "StarlightGlass;->openLiveMode(" not in text:
            anchor = "    invoke-super {p0}, Landroidx/fragment/app/Fragment;->onResume()V"
            if anchor in text:
                inject = (
                    f"{anchor}\n\n"
                    "    invoke-virtual {p0}, Landroidx/fragment/app/Fragment;->getActivity()Landroidx/fragment/app/FragmentActivity;\n\n"
                    "    move-result-object v0\n\n"
                    "    invoke-static {v0}, Lcom/starlight/camera/StarlightGlass;->openLiveMode(Landroid/app/Activity;)V\n\n"
                    "    invoke-virtual {p0}, Landroidx/fragment/app/DialogFragment;->dismissAllowingStateLoss()V\n\n"
                    "    return-void"
                )
                updated = text.replace(anchor, inject, 1)
                if write_if_changed(wizard, text, updated, dry_run, "FriendWizardFragment -> Starlight Live Mode"):
                    patched += 1

    return patched


def patch_gated_modes_and_guards(smali_root: Path, dry_run: bool) -> int:
    patched = 0

    # Verify b$b non-null capture guard
    bb = smali_root / "smali" / "com" / "android" / "camera" / "b$b.smali"
    if bb.exists():
        text = bb.read_text(encoding="utf-8", errors="ignore")
        if "if-eqz p1, :cond_starlight_result" in text:
            updated = text.replace("if-eqz p1, :cond_starlight_result", "if-nez p1, :cond_starlight_result")
            if write_if_changed(bb, text, updated, dry_run, "Fix inverted b$b null guard"):
                patched += 1

    # Enable safe gated MIUI 6.1 modes (Street, Polaroid) on sweet/sweetin
    for rel in (
        "smali/com/android/camera/features/mode/street/StreetModuleEntry.smali",
        "smali/com/android/camera/features/mode/polaroid/PolaroidModuleEntry.smali",
    ):
        p = smali_root / rel
        if not p.exists():
            continue
        text = p.read_text(encoding="utf-8", errors="ignore")
        m = re.search(r"(\.method public support\(\)Z.*?\.end method)", text, re.S)
        if m and "const/4 v0, 0x1\n\n    return v0" not in m.group(1):
            repl = ".method public support()Z\n    .locals 1\n\n    const/4 v0, 0x1\n\n    return v0\n.end method"
            updated = text[: m.start()] + repl + text[m.end() :]
            if write_if_changed(p, text, updated, dry_run, f"Enable mode ({p.name})"):
                patched += 1

    return patched


def main() -> int:
    parser = argparse.ArgumentParser(description="Starlight MIUI Camera 6.1 Android 17 smali patcher")
    parser.add_argument("smali_out", type=Path, help="Path to apktool-decoded smali_out directory")
    parser.add_argument("--dry-run", action="store_true", help="Report patches without modifying files")
    args = parser.parse_args()

    if not args.smali_out.is_dir():
        print(f"ERROR: directory not found: {args.smali_out}", file=sys.stderr)
        return 1

    print("=== Starlight MIUI Camera 6.1 (ColorOS 17 sweet/sweetin) Compat18 Patcher ===")
    ct = patch_contains_target(args.smali_out, args.dry_run)
    ab = patch_activity_base(args.smali_out, args.dry_run)
    bm = patch_base_module_mode_hook(args.smali_out, args.dry_run)
    ms = patch_main_settings_injection(args.smali_out, args.dry_run)
    lc = patch_assist_cam_live_mode(args.smali_out, args.dry_run)
    sg = patch_gated_modes_and_guards(args.smali_out, args.dry_run)

    print(
        f"Summary: containsTarget={ct}, activityBase={int(ab)}, baseModule={int(bm)}, "
        f"mainSettings={ms}, assistCamLive={lc}, modesAndGuards={sg}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
