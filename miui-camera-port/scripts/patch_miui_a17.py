#!/usr/bin/env python3
"""
Starlight MIUI Camera 6.1 — Android 17 (ColorOS 17 sweet/sweetin) Compat22 Verified Smali Patcher.
Credits: Starlight.

Applies verified Compat22 smali patches to an apktool-decoded `smali_out/` tree:
  1. Patches any remaining CaptureRequest.containsTarget(Surface) calls -> CameraDebug.containsTarget
  2. FIXES ANDROID 17 SLOW MOTION CRASH (NoSuchMethodError: CaptureRequest.getNativeCopy):
     - Replaces ea/n0;->d2(CaptureRequest) with StarlightHalGuard.createHighSpeedRequestList()
     - Replaces ea/c;->getNativeCopy()+getAllVendorKeys() with StarlightHalGuard.getAllVendorKeysSafe()
  3. FIXES ANDROID 17 FILTERS CRASH (libMiFilterSDK.so SIGSEGV SEGV_ACCERR in CandySDK.setLutBitmap):
     - Intercepts CandySDK;->setLutBitmap(J, Bitmap, int) via StarlightFilterEngine.prepareNativeLut()
       (contiguous software ARGB_8888 LUT sanitizer + persistent pre-JNI crash-sentinel latch -> GPU LUT fallback)
  4. FIXES FATAL obfu_res/ FileNotFoundException crash & DUAL-LAYER TOP-RIGHT WHITE SQUARE KILLER:
     - Intercepts ic_cvtype_item_* / ic_west_coast* right at entry of ge/a;->c -> StarlightGlass.interceptLeicaDrawable() (LV/LA badge)
     - Patches StrikethroughImageViewHolder, ExtraTopBarImageViewHolder, LabelItemViewMM, ExtraAdapter, and TopBarAdapter
       setImageResource(I) across ImageView/LottieAnimationView/ColorImageView/StrikethroughImageView -> StarlightGlass.bindTopBarIcon()
     - Wraps ge/a;->c and ge/a;->d with Throwable fallback to StarlightGlass.safeFallbackDrawable()
  5. Hooks ActivityBase.smali: install(onCreate), onResume, onPause, onActivityResult, and onDestroy
  6. Hooks BaseModule.onActive() -> StarlightGlass.onModeChanged(getActivity(), getModuleIndex())
  7. Hooks FragmentTopMenu.smali: show(), refreshTopMenu(), ii() -> onTopMenuChanged(this, true)
     and dismiss(II)Z -> false for unified StarUpscale / Video SR submenu strip above RecyclerView
  8. Hooks CameraCommonPreferenceFragment.smali (General tab) & Video PreferenceFragment (Video tab)
  9. Hooks CameraSnapView.setClickEnable(Z)V -> StarlightGlass.onShutterClickStateChanged() (1.8s freeze watchdog)
  10. Surfaces Live Stream Studio (0xe2) in More Modes AND fixes FriendModule/FriendModeParam NPE crash
  11. Hooks MiuiCameraSound (a0/d6.smali -> i(FI)V) -> StarlightSounds.interceptMiuiSound(int) (10 distinct SFX packs)
  12. Hooks MIUI AI Scene Detector (z6/b.smali -> b(IZ)V & e(I)V) -> StarlightObjectTagger.onMiuiAiScene(I)
  13. True 1080p 120fps Auto High-Speed Session + High-Res Non-ZSL HAL Guard + Video 1x FOV + Movie 24fps Isolation
  14. Safe Beauty pipeline capability unlock gated by StarlightFilterEngine.isBeautyUnlockEnabled()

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


def patch_obfu_res_fallback(smali_root: Path, dry_run: bool) -> int:
    """
    1. Intercepts 83-byte solid-white Leica/West Coast stub drawables right at ge/a;->c entry
       so the top-right corner always renders our crisp LV/LA badge.
    2. Eliminates fatal FileNotFoundException: obfu_res/res/drawable/ic_west_coast_princess.webp
       in ge/a.smali (c and d) with Throwable fallback to StarlightGlass.safeFallbackDrawable().
    """
    target = smali_root / "smali_classes3" / "ge" / "a.smali"
    if not target.exists():
        print(f"[SKIP] ge/a.smali not found at {target}")
        return 0
    text = target.read_text(encoding="utf-8", errors="ignore")
    updated = text

    # 1. Intercept Leica/cvtype/west_coast IDs strictly at entry of ge/a;->c(...)Drawable
    if "StarlightGlass;->interceptLeicaDrawable(" not in updated:
        c_entry = (
            ".method public static final c(Landroid/content/res/Resources;ILandroid/content/res/Resources$Theme;)Landroid/graphics/drawable/Drawable;\n"
            "    .locals 3\n\n"
            '    const-string v0, "resources"\n\n'
            '    invoke-static {p0, v0}, Lkotlin/jvm/internal/j;->f(Ljava/lang/Object;Ljava/lang/String;)V'
        )
        if c_entry in updated:
            c_intercept = (
                f"{c_entry}\n\n"
                "    invoke-static {p0, p1}, Lcom/starlight/camera/StarlightGlass;->interceptLeicaDrawable(Landroid/content/res/Resources;I)Landroid/graphics/drawable/Drawable;\n\n"
                "    move-result-object v0\n\n"
                "    if-eqz v0, :cond_sl_no_leica\n\n"
                "    return-object v0\n\n"
                "    :cond_sl_no_leica"
            )
            updated = updated.replace(c_entry, c_intercept, 1)
        else:
            print("[WARN] ge/a;->c entry anchor did not match for interceptLeicaDrawable")

    # 2. Patch ge/a;->c(Resources, int, Theme) so obfu_res failures fall back cleanly with Theme preserved
    if "StarlightGlass;->safeFallbackDrawable(" not in updated:
        old_c_block = (
            "    if-eqz v0, :cond_0\n\n"
            "    const/4 p2, 0x0\n\n"
            "    move v2, p2\n\n"
            "    invoke-static {p0, p1, p2}, Lge/a;->d(Landroid/content/res/Resources;ILjava/lang/Integer;)Landroid/graphics/drawable/Drawable;\n\n"
            "    move-result-object p0\n\n"
            "    goto :goto_0"
        )
        new_c_block = (
            "    if-eqz v0, :cond_0\n\n"
            "    :try_start_sl_obfu_c\n"
            "    const/4 v0, 0x0\n\n"
            "    invoke-static {p0, p1, v0}, Lge/a;->d(Landroid/content/res/Resources;ILjava/lang/Integer;)Landroid/graphics/drawable/Drawable;\n"
            "    :try_end_sl_obfu_c\n"
            "    .catch Ljava/lang/Throwable; {:try_start_sl_obfu_c .. :try_end_sl_obfu_c} :catch_sl_obfu_c\n\n"
            "    move-result-object p0\n\n"
            "    goto :goto_0\n\n"
            "    :catch_sl_obfu_c\n"
            "    invoke-static {p0, p1, p2}, Lcom/starlight/camera/StarlightGlass;->safeFallbackDrawable(Landroid/content/res/Resources;ILandroid/content/res/Resources$Theme;)Landroid/graphics/drawable/Drawable;\n\n"
            "    move-result-object p0\n\n"
            "    goto :goto_0"
        )
        if old_c_block in updated:
            updated = updated.replace(old_c_block, new_c_block, 1)
        else:
            c_re = re.compile(
                r"if-eqz v0, :cond_0\s+const/4 p2, 0x0\s+move v2, p2\s+"
                r"invoke-static \{p0, p1, p2\}, Lge/a;->d\(Landroid/content/res/Resources;ILjava/lang/Integer;\)Landroid/graphics/drawable/Drawable;\s+"
                r"move-result-object p0\s+goto :goto_0"
            )
            updated, n = c_re.subn(new_c_block.strip(), updated, count=1)
            if n == 0:
                print("[WARN] ge/a;->c block did not match exactly")

        # 3. Also wrap ge/a;->d AssetManager.open() directly for direct callers
        d_open_re = re.compile(
            r"(invoke-virtual \{p0, p1, p2, v0, v3\}, Landroid/content/res/Resources;->getValueForDensity\(IILandroid/util/TypedValue;Z\)V\s+)"
            r"(iget-object p1, v0, Landroid/util/TypedValue;->string:Ljava/lang/CharSequence;.*?)"
            r"(invoke-virtual \{p2, p1\}, Landroid/content/res/AssetManager;->open\(Ljava/lang/String;\)Ljava/io/InputStream;)\s+(move-result-object p2)",
            re.S,
        )

        def _wrap_d(m: re.Match) -> str:
            part1, part2, open_call, move_res = m.group(1), m.group(2), m.group(3), m.group(4)
            part2_clean = re.sub(r"const/4 v5, 0x[0-7]\s*", "", part2)
            return (
                "    move v5, p1\n\n"
                f"    {part1}"
                f"    {part2_clean}"
                "    :try_start_sl_obfu_d\n"
                f"    {open_call}\n"
                "    :try_end_sl_obfu_d\n"
                "    .catch Ljava/lang/Throwable; {:try_start_sl_obfu_d .. :try_end_sl_obfu_d} :catch_sl_obfu_d\n\n"
                f"    {move_res}\n\n"
                "    goto :cond_sl_obfu_ok\n\n"
                "    :catch_sl_obfu_d\n"
                "    const/4 v1, 0x0\n\n"
                "    invoke-static {p0, v5, v1}, Lcom/starlight/camera/StarlightGlass;->safeFallbackDrawable(Landroid/content/res/Resources;ILandroid/content/res/Resources$Theme;)Landroid/graphics/drawable/Drawable;\n\n"
                "    move-result-object p0\n\n"
                "    return-object p0\n\n"
                "    :cond_sl_obfu_ok"
            )

        updated, dn = d_open_re.subn(_wrap_d, updated, count=1)
        if dn == 0:
            print("[WARN] ge/a;->d AssetManager.open block did not match")

    return 1 if write_if_changed(target, text, updated, dry_run, "Fix ge/a.smali obfu_res crash & Leica LV/LA badge") else 0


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

    if "StarlightGlass;->onResume(" not in updated:
        resume_marker = ".method public final onResume()V\n    .locals 8"
        if resume_marker in updated:
            updated = updated.replace(
                resume_marker,
                f"{resume_marker}\n\n"
                "    invoke-static {p0}, Lcom/starlight/camera/StarlightGlass;->onResume(Landroid/app/Activity;)V",
                1,
            )

    if "StarlightGlass;->onPause(" not in updated:
        pause_marker = ".method public final onPause()V\n    .locals 5"
        if pause_marker in updated:
            updated = updated.replace(
                pause_marker,
                f"{pause_marker}\n\n"
                "    invoke-static {p0}, Lcom/starlight/camera/StarlightGlass;->onPause(Landroid/app/Activity;)V",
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

    return write_if_changed(target, text, updated, dry_run, "ActivityBase lifecycle hooks")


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


def patch_fragment_top_menu_hook(smali_root: Path, dry_run: bool) -> int:
    """
    Hooks FragmentTopMenu show(), refreshTopMenu(), ii(), and dismiss(II)Z so Video SR
    renders cleanly inside the visible pulled-down Video submenu tray and hides on dismiss.
    """
    target = smali_root / "smali" / "com" / "android" / "camera" / "fragment" / "top" / "FragmentTopMenu.smali"
    if not target.exists():
        print(f"[SKIP] FragmentTopMenu.smali not found at {target}")
        return 0
    text = target.read_text(encoding="utf-8", errors="ignore")
    updated = text
    hits = 0

    # 1. show() -> right after :cond_1 (when added & not already showing)
    show_anchor = (
        "    :cond_1\n"
        "    invoke-virtual {p0}, Lcom/android/camera/fragment/AbstractFragment;->isEnableClick()Z"
    )
    if show_anchor in updated and ":cond_1\n    const/4 v0, 0x1" not in updated:
        updated = updated.replace(
            show_anchor,
            "    :cond_1\n"
            "    const/4 v0, 0x1\n\n"
            "    invoke-static {p0, v0}, Lcom/starlight/camera/StarlightGlass;->onTopMenuChanged(Ljava/lang/Object;Z)V\n\n"
            "    invoke-virtual {p0}, Lcom/android/camera/fragment/AbstractFragment;->isEnableClick()Z",
            1,
        )
        hits += 1

    # 2. refreshTopMenu() -> right after if-eqz v0, :cond_2 (when menu is showing)
    refresh_anchor = (
        ".method public final refreshTopMenu()V\n"
        "    .locals 3\n"
        "    .annotation build Landroid/annotation/SuppressLint;\n"
        "        value = {\n"
        '            "NotifyDataSetChanged"\n'
        "        }\n"
        "    .end annotation\n\n"
        "    iget-boolean v0, p0, Lcom/android/camera/fragment/top/FragmentTopMenu;->h:Z\n\n"
        "    if-eqz v0, :cond_2"
    )
    if refresh_anchor in updated and f"{refresh_anchor}\n\n    const/4 v0, 0x1" not in updated:
        updated = updated.replace(
            refresh_anchor,
            f"{refresh_anchor}\n\n"
            "    const/4 v0, 0x1\n\n"
            "    invoke-static {p0, v0}, Lcom/starlight/camera/StarlightGlass;->onTopMenuChanged(Ljava/lang/Object;Z)V",
            1,
        )
        hits += 1

    # 3. ii() -> also triggers on submenu layout rebuild
    ii_anchor = (
        ".method public final ii()V\n"
        "    .locals 9\n"
        "    .annotation build Landroid/annotation/SuppressLint;\n"
        "        value = {\n"
        '            "NotifyDataSetChanged"\n'
        "        }\n"
        "    .end annotation"
    )
    if ii_anchor in updated and f"{ii_anchor}\n\n    const/4 v0, 0x1" not in updated:
        updated = updated.replace(
            ii_anchor,
            f"{ii_anchor}\n\n"
            "    const/4 v0, 0x1\n\n"
            "    invoke-static {p0, v0}, Lcom/starlight/camera/StarlightGlass;->onTopMenuChanged(Ljava/lang/Object;Z)V",
            1,
        )
        hits += 1

    # 4. dismiss(II)Z -> hides Video SR row
    dismiss_anchor = ".method public final dismiss(II)Z\n    .locals 2"
    if dismiss_anchor in updated and f"{dismiss_anchor}\n\n    const/4 v0, 0x0" not in updated:
        updated = updated.replace(
            dismiss_anchor,
            f"{dismiss_anchor}\n\n"
            "    const/4 v0, 0x0\n\n"
            "    invoke-static {p0, v0}, Lcom/starlight/camera/StarlightGlass;->onTopMenuChanged(Ljava/lang/Object;Z)V",
            1,
        )
        hits += 1

    if write_if_changed(target, text, updated, dry_run, f"FragmentTopMenu Video SR submenu hooks ({hits})"):
        return hits
    return 0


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

    # 1. Force FriendModuleEntry.support() -> true AND implement getModeItem()Lo5/a; labeled "Live Stream"
    entry = smali_root / "smali" / "com" / "android" / "camera" / "features" / "mode" / "shothelper" / "FriendModuleEntry.smali"
    if entry.exists():
        text = entry.read_text(encoding="utf-8", errors="ignore")
        updated = text
        m = re.search(r"(\.method public support\(\)Z.*?\.end method)", updated, re.S)
        if m and "const/4 v0, 0x1\n\n    return v0" not in m.group(1):
            repl = ".method public support()Z\n    .locals 1\n\n    const/4 v0, 0x1\n\n    return v0\n.end method"
            updated = updated[: m.start()] + repl + updated[m.end() :]

        if ".method public getModeItem()Lo5/a;" not in updated:
            mode_item_method = (
                "\n\n.method public getModeItem()Lo5/a;\n"
                "    .locals 3\n\n"
                "    const/4 v0, 0x4\n\n"
                "    new-array v0, v0, [I\n\n"
                "    fill-array-data v0, :array_live_icons\n\n"
                "    const/4 v1, -0x1\n\n"
                "    invoke-virtual {p0, v0, v1}, Lcom/android/camera/module/entry/BaseModuleEntry;->createComponentDataItem([II)Lcom/android/camera/data/data/d;\n\n"
                "    move-result-object p0\n\n"
                '    const-string v1, "Live Stream"\n\n'
                "    iput-object v1, p0, Lcom/android/camera/data/data/d;->l:Ljava/lang/String;\n\n"
                "    new-instance v0, Lo5/a$a;\n\n"
                "    invoke-direct {v0}, Lo5/a$a;-><init>()V\n\n"
                "    iput-object p0, v0, Lo5/a$a;->a:Lcom/android/camera/data/data/d;\n\n"
                "    new-instance p0, Lo5/a;\n\n"
                "    invoke-direct {p0, v0}, Lo5/a;-><init>(Lo5/a$a;)V\n\n"
                "    return-object p0\n\n"
                "    nop\n\n"
                "    :array_live_icons\n"
                "    .array-data 4\n"
                "        0x7f080504\n"
                "        0x7f080504\n"
                "        0x7f080504\n"
                "        0x7f080504\n"
                "    .end array-data\n"
                ".end method\n"
            )
            updated = updated.rstrip() + mode_item_method

        if write_if_changed(entry, text, updated, dry_run, "FriendModuleEntry Live Stream ModeItem + support"):
            patched += 1

    # 2. Add 0xe2 into g1/n.smali default More Modes array j:[I so Live Stream visibly appears in More Modes
    comp_modes = smali_root / "smali" / "g1" / "n.smali"
    if comp_modes.exists():
        text = comp_modes.read_text(encoding="utf-8", errors="ignore")
        updated = text
        clinit_re = re.compile(
            r"(const/16 v0, 0x1c\s+const/4 v1, 0x7\s+new-array v0, v0, \[I\s+fill-array-data v0, :array_0.*?\.array-data 4.*?0xcd\s+)(\.end array-data)",
            re.S,
        )
        m = clinit_re.search(updated)
        if m and "0xe2" not in m.group(1):
            block = m.group(1).replace("const/16 v0, 0x1c", "const/16 v0, 0x1d", 1)
            updated = updated[: m.start()] + block + "        0xe2\n    " + m.group(2) + updated[m.end() :]
            if write_if_changed(comp_modes, text, updated, dry_run, "g1/n.smali add 0xe2 Live Stream to More Modes"):
                patched += 1

    # 3. Fix FriendModule.onActive() NPE crash: invoke StarlightGlass.openLiveMode(v0) and return cleanly
    #    BEFORE Xiaomi's socketController & lambda$onActive$2 -> FriendModeParam(null) -> JSONObject(null) NPE!
    friend_mod = smali_root / "smali_classes2" / "com" / "android" / "camera" / "module" / "FriendModule.smali"
    if friend_mod.exists():
        text = friend_mod.read_text(encoding="utf-8", errors="ignore")
        anchor = (
            "    invoke-super {p0}, Lcom/android/camera/module/BaseModule;->onActive()V\n\n"
            "    const/4 v4, 0x4\n\n"
            "    invoke-virtual {p0}, Lcom/android/camera/module/BaseModule;->getActivity()Landroidx/fragment/app/FragmentActivity;\n\n"
            "    move-result-object v0"
        )
        if anchor in text and "StarlightGlass;->openLiveMode(" not in text:
            updated = text.replace(
                anchor,
                anchor + "\n\n"
                "    invoke-static {v0}, Lcom/starlight/camera/StarlightGlass;->openLiveMode(Landroid/app/Activity;)V\n\n"
                "    return-void",
                1,
            )
            if write_if_changed(friend_mod, text, updated, dry_run, "FriendModule.onActive -> openLiveMode + clean return (fixes NPE)"):
                patched += 1

    # 4. Double-guard FriendModeParam.<init>(String) against null JSON string
    friend_param = (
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
        / "FriendModeParam.smali"
    )
    if friend_param.exists():
        text = friend_param.read_text(encoding="utf-8", errors="ignore")
        if ":cond_sl_fmp_ok" not in text:
            anchor = "    new-instance v1, Lorg/json/JSONObject;\n\n    const/4 v2, 0x3\n\n    invoke-direct {v1, p1}, Lorg/json/JSONObject;-><init>(Ljava/lang/String;)V"
            if anchor in text:
                guarded = (
                    "    if-nez p1, :cond_sl_fmp_ok\n\n"
                    '    const-string p1, "{}"\n\n'
                    "    :cond_sl_fmp_ok\n"
                    f"{anchor}"
                )
                updated = text.replace(anchor, guarded, 1)
                if write_if_changed(friend_param, text, updated, dry_run, "FriendModeParam null-JSON guard"):
                    patched += 1

    # 5. Redirect FriendWizardFragment.onResume() straight into Starlight Live Mode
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


def patch_anime_sound_hook(smali_root: Path, dry_run: bool) -> int:
    """
    Hooks MiuiCameraSound (smali/a0/d6.smali -> i(FI)V) into StarlightSounds.interceptMiuiSound(int).
    Supports Sakura Chime, Cyber Mecha, Crystal, Genshin Live, Pro Mechanical, and Stock MIUI.
    """
    target = smali_root / "smali" / "a0" / "d6.smali"
    if not target.exists():
        print(f"[SKIP] a0/d6.smali not found at {target}")
        return 0
    text = target.read_text(encoding="utf-8", errors="ignore")
    if "StarlightSounds;->interceptMiuiSound(" in text:
        return 0

    anchor = ".method public final i(FI)V\n    .locals 2"
    if anchor not in text:
        print("[SKIP] a0/d6;->i(FI)V anchor not matched")
        return 0

    hook = (
        f"{anchor}\n\n"
        "    invoke-static {p2}, Lcom/starlight/camera/StarlightSounds;->interceptMiuiSound(I)Z\n\n"
        "    move-result v0\n\n"
        "    if-eqz v0, :cond_sl_stock_sound\n\n"
        "    return-void\n\n"
        "    :cond_sl_stock_sound"
    )
    updated = text.replace(anchor, hook, 1)
    return 1 if write_if_changed(target, text, updated, dry_run, "MiuiCameraSound -> StarlightSounds 6-pack hook") else 0


def patch_hal_session_guard(smali_root: Path, dry_run: bool) -> int:
    """
    Routes ea/p2;->a(...) Camera2 createCaptureSession through StarlightHalGuard.createCaptureSession()
    so High-Res (175) & 4K60/120fps strip incompatible Xiaomi vendor opModes (>=0x8000) that crash
    ColorOS 17's com.qti.chi.override.so (FeatureZSL::GetRequiredPipelines SIGSEGV), with full logging.
    """
    target = smali_root / "smali_classes2" / "ea" / "p2.smali"
    if not target.exists():
        print(f"[SKIP] ea/p2.smali not found at {target}")
        return 0
    text = target.read_text(encoding="utf-8", errors="ignore")
    if "StarlightHalGuard;->createCaptureSession(" in text:
        return 0

    sess_re = re.compile(
        r"    new-instance v0, Landroid/hardware/camera2/params/SessionConfiguration;.*?"
        r"    invoke-virtual \{p0, v0\}, Landroid/hardware/camera2/CameraDevice;->createCaptureSession\(Landroid/hardware/camera2/params/SessionConfiguration;\)V",
        re.S,
    )
    repl = (
        "    invoke-static/range {p0 .. p5}, Lcom/starlight/camera/StarlightHalGuard;->createCaptureSession("
        "Landroid/hardware/camera2/CameraDevice;ILjava/util/ArrayList;Landroid/hardware/camera2/CaptureRequest;"
        "Landroid/hardware/camera2/CameraCaptureSession$StateCallback;Landroid/os/Handler;)V"
    )
    updated, n = sess_re.subn(repl, text, count=1)
    if n == 0:
        print("[WARN] ea/p2.smali SessionConfiguration block did not match")
        return 0
    return 1 if write_if_changed(target, text, updated, dry_run, "ea/p2.smali -> StarlightHalGuard.createCaptureSession") else 0


def patch_video_fps_and_fov_pipeline(smali_root: Path, dry_run: bool) -> int:
    """
    End-to-end true 1080p60/120 HFR + 4K60 unlock + Video 1x FOV alignment:
      1. d1/u0.smali: unlock 4K60 (0x83c), 1080p120 (0x678 + sorted sparse-switch case "6,120"),
         and report selected FPS via StarlightHalGuard.onVideoFpsSelected()
      2. ea/z.smali: negotiate real hardware CONTROL_AE_TARGET_FPS_RANGE via StarlightHalGuard.adjustFpsRange()
      3. cj/u.smali: apply real FPS & bitrate to MediaRecorder via StarlightHalGuard.adjustRecorderFps/Bitrate()
      4. VideoModule.smali: align Video 1x FOV by filtering automatic EIS crop via StarlightHalGuard.resolveVideoEis()
    """
    patched = 0

    # 1. d1/u0.smali
    u0 = smali_root / "smali" / "d1" / "u0.smali"
    if u0.exists():
        text = u0.read_text(encoding="utf-8", errors="ignore")
        updated = text

        if "StarlightGlass;->is4k60Unlocked()" not in updated:
            s_anchor = ".method public static s(IILea/c;)Z\n    .locals 12"
            if s_anchor in updated:
                s_hook = (
                    f"{s_anchor}\n\n"
                    "    invoke-static {}, Lcom/starlight/camera/StarlightGlass;->is4k60Unlocked()Z\n\n"
                    "    move-result v0\n\n"
                    "    if-eqz v0, :cond_sl_orig_s\n\n"
                    "    const/4 v0, 0x1\n\n"
                    "    return v0\n\n"
                    "    :cond_sl_orig_s"
                )
                updated = updated.replace(s_anchor, s_hook, 1)

        if "StarlightGlass;->isHighFpsUnlocked()" not in updated:
            f1080_anchor = (
                "    const/16 v0, 0x63c\n\n"
                "    invoke-static {v0, p3, p4}, Ld1/u0;->j(ILd1/r2$a;Ljava/util/List;)Z\n\n"
                "    move-result v5\n\n"
                "    if-eqz v5, :cond_a\n\n"
                "    invoke-static {v1, v2, p6}, Ld1/u0;->s(IILea/c;)Z\n\n"
                "    move-result v1\n\n"
                "    if-eqz v1, :cond_a\n\n"
                "    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;\n\n"
                "    move-result-object v0\n\n"
                "    invoke-virtual {p1, v0}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z"
            )
            if f1080_anchor in updated:
                f1080_ext = (
                    f"{f1080_anchor}\n\n"
                    "    invoke-static {}, Lcom/starlight/camera/StarlightGlass;->isHighFpsUnlocked()Z\n\n"
                    "    move-result v0\n\n"
                    "    if-eqz v0, :cond_a\n\n"
                    "    const/16 v0, 0x678\n\n"
                    "    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;\n\n"
                    "    move-result-object v0\n\n"
                    "    invoke-virtual {p1, v0}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z"
                )
                updated = updated.replace(f1080_anchor, f1080_ext, 1)

        # Add sorted 0x678 -> :sswitch_sl_678 case so 1080p 120fps renders & stores "6,120"
        if ":sswitch_sl_678" not in updated:
            sw_table_anchor = "        0x63c -> :sswitch_7\n        0x71e -> :sswitch_6"
            sw_case_re = re.compile(r'(    const-string v11, "6,60"\n\n    goto(?:/16)? :goto_15)')
            if sw_table_anchor in updated and sw_case_re.search(updated):
                updated = updated.replace(
                    sw_table_anchor,
                    "        0x63c -> :sswitch_7\n        0x678 -> :sswitch_sl_678\n        0x71e -> :sswitch_6",
                    1,
                )
                updated = sw_case_re.sub(
                    r"\1\n\n"
                    "    :sswitch_sl_678\n"
                    "    sget v4, Lqg/c;->ic_config_1080p_60:I\n\n"
                    '    const-string v9, "1080P 120FPS"\n\n'
                    '    const-string v11, "6,120"\n\n'
                    "    goto/16 :goto_15",
                    updated,
                    count=1,
                )
            else:
                print("[WARN] d1/u0.smali 0x678 sparse-switch anchor did not match")

        # Hook v(ILjava/lang/String;)V & w(ILjava/lang/String;)V -> StarlightHalGuard.onVideoFpsSelected()
        if "StarlightHalGuard;->onVideoFpsSelected(" not in updated:
            v_anchor = "    invoke-super {p0, p1, v0}, Lcom/android/camera/data/data/c;->setComponentValue(ILjava/lang/String;)V"
            if v_anchor in updated:
                updated = updated.replace(
                    v_anchor,
                    "    invoke-static {v0}, Lcom/starlight/camera/StarlightHalGuard;->onVideoFpsSelected(Ljava/lang/String;)V\n\n"
                    f"{v_anchor}",
                    1,
                )
            w_anchor = "    invoke-super {p0, p1, p2}, Lcom/android/camera/data/data/c;->setComponentValue(ILjava/lang/String;)V"
            if w_anchor in updated:
                updated = updated.replace(
                    w_anchor,
                    "    invoke-static {p2}, Lcom/starlight/camera/StarlightHalGuard;->onVideoFpsSelected(Ljava/lang/String;)V\n\n"
                    f"{w_anchor}",
                    1,
                )

        if write_if_changed(u0, text, updated, dry_run, "d1/u0.smali 4K60 + 1080p120 switch + FPS hook"):
            patched += 1

    # 2. ea/z.smali: hook BOTH applyVideoFpsRange (T0) & applyFpsRange (X)
    z = smali_root / "smali_classes2" / "ea" / "z.smali"
    if z.exists():
        text = z.read_text(encoding="utf-8", errors="ignore")
        if "StarlightHalGuard;->adjustFpsRange(" not in text:
            z_re = re.compile(
                r"(sget-object v0, Landroid/hardware/camera2/CaptureRequest;->CONTROL_AE_TARGET_FPS_RANGE:Landroid/hardware/camera2/CaptureRequest\$Key;\s+"
                r"(?:const/4 v3, 0x7\s+)?)"
                r"(invoke-virtual \{p0, v0, p1\}, Landroid/hardware/camera2/CaptureRequest\$Builder;->set\(Landroid/hardware/camera2/CaptureRequest\$Key;Ljava/lang/Object;\)V)"
            )
            updated, n = z_re.subn(
                r"\1invoke-static {p1}, Lcom/starlight/camera/StarlightHalGuard;->adjustFpsRange(Landroid/util/Range;)Landroid/util/Range;\n\n"
                r"    move-result-object p1\n\n"
                r"    \2",
                text,
            )
            if n > 0 and write_if_changed(z, text, updated, dry_run, f"ea/z.smali AE FPS range hook x{n}"):
                patched += 1

    # 3. cj/u.smali: hook MediaRecorder.setVideoFrameRate & setVideoEncodingBitRate
    cju = smali_root / "smali_classes3" / "cj" / "u.smali"
    if cju.exists():
        text = cju.read_text(encoding="utf-8", errors="ignore")
        updated = text
        if "StarlightHalGuard;->adjustRecorderFps(" not in updated:
            fps_call = "    invoke-virtual {p0, v4}, Landroid/media/MediaRecorder;->setVideoFrameRate(I)V"
            if fps_call in updated:
                updated = updated.replace(
                    fps_call,
                    "    invoke-static {v4}, Lcom/starlight/camera/StarlightHalGuard;->adjustRecorderFps(I)I\n\n"
                    "    move-result v4\n\n"
                    f"{fps_call}",
                    1,
                )
        if "StarlightHalGuard;->adjustRecorderBitrate(" not in updated:
            br_call = "    invoke-virtual {p0, v4}, Landroid/media/MediaRecorder;->setVideoEncodingBitRate(I)V"
            if br_call in updated:
                updated = updated.replace(
                    br_call,
                    "    invoke-static {v4}, Lcom/starlight/camera/StarlightHalGuard;->adjustRecorderBitrate(I)I\n\n"
                    "    move-result v4\n\n"
                    f"{br_call}",
                    1,
                )
        if write_if_changed(cju, text, updated, dry_run, "cj/u.smali MediaRecorder FPS & bitrate hook"):
            patched += 1

    # 4. VideoModule.smali: Video 1x FOV alignment (filter forced EIS crop)
    vm = smali_root / "smali_classes2" / "com" / "android" / "camera" / "module" / "VideoModule.smali"
    if vm.exists():
        text = vm.read_text(encoding="utf-8", errors="ignore")
        if "StarlightHalGuard;->resolveVideoEis(" not in text:
            eis_anchor = ".method public updateVideoStabilization(La0/p5;Z)V\n    .locals 5"
            if eis_anchor in text:
                updated = text.replace(
                    eis_anchor,
                    f"{eis_anchor}\n\n"
                    "    invoke-static {p2}, Lcom/starlight/camera/StarlightHalGuard;->resolveVideoEis(Z)Z\n\n"
                    "    move-result p2",
                    1,
                )
                if write_if_changed(vm, text, updated, dry_run, "VideoModule.updateVideoStabilization FOV align hook"):
                    patched += 1

    return patched


def patch_guards_and_safe_modes(smali_root: Path, dry_run: bool) -> int:
    patched = 0

    bb = smali_root / "smali" / "com" / "android" / "camera" / "b$b.smali"
    if bb.exists():
        text = bb.read_text(encoding="utf-8", errors="ignore")
        if "if-eqz p1, :cond_starlight_result" in text:
            updated = text.replace("if-eqz p1, :cond_starlight_result", "if-nez p1, :cond_starlight_result")
            if write_if_changed(bb, text, updated, dry_run, "Fix inverted b$b null guard"):
                patched += 1

    return patched


def patch_a17_get_native_copy(smali_root: Path, dry_run: bool) -> int:
    """
    Fixes Android 17 (SDK 37) Slow Motion & CameraCharacteristics fatal NoSuchMethodError:
      - ea/n0.smali -> d2(CaptureRequest)List calls removed CaptureRequest.getNativeCopy()
      - ea/c.smali  -> calls removed CameraCharacteristics.getNativeCopy()
    Routes both through official SDK APIs in StarlightHalGuard.
    """
    patched = 0

    n0 = smali_root / "smali_classes2" / "ea" / "n0.smali"
    if n0.exists():
        text = n0.read_text(encoding="utf-8", errors="ignore")
        if "StarlightHalGuard;->createHighSpeedRequestList(" not in text:
            d2_re = re.compile(
                r"\.method public final d2\(Landroid/hardware/camera2/CaptureRequest;\)Ljava/util/List;.*?\.end method",
                re.S,
            )
            repl = (
                ".method public final d2(Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;\n"
                "    .locals 2\n"
                "    .annotation system Ldalvik/annotation/Signature;\n"
                "        value = {\n"
                '            "(",\n'
                '            "Landroid/hardware/camera2/CaptureRequest;",\n'
                '            ")",\n'
                '            "Ljava/util/List<",\n'
                '            "Landroid/hardware/camera2/CaptureRequest;",\n'
                '            ">;"\n'
                "        }\n"
                "    .end annotation\n\n"
                "    iget-object v0, p0, Lea/n0;->v:Landroid/hardware/camera2/CameraCaptureSession;\n\n"
                "    invoke-static {v0, p1}, Lcom/starlight/camera/StarlightHalGuard;->createHighSpeedRequestList(Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;\n\n"
                "    move-result-object v0\n\n"
                "    return-object v0\n"
                ".end method"
            )
            updated, n = d2_re.subn(repl, text, count=1)
            if n > 0 and write_if_changed(n0, text, updated, dry_run, "Fix Android 17 Slow-Mo Crash (ea/n0;->d2 getNativeCopy)"):
                patched += 1
            elif n == 0:
                print("[WARN] ea/n0.smali d2(CaptureRequest) method not matched")

    eac = smali_root / "smali_classes2" / "ea" / "c.smali"
    if eac.exists():
        text = eac.read_text(encoding="utf-8", errors="ignore")
        if "StarlightHalGuard;->getAllVendorKeysSafe(" not in text:
            c_re = re.compile(
                r"    invoke-virtual \{p1\}, Landroid/hardware/camera2/CameraCharacteristics;->getNativeCopy\(\)Landroid/hardware/camera2/impl/CameraMetadataNative;\s+"
                r"move-result-object p2\s+"
                r"(?:const/4 v2, 0x[0-7]\s+)?"
                r"(?:const-class v0, Landroid/hardware/camera2/CaptureRequest\$Key;\s+)+"
                r"(?:const/4 v2, 0x[0-7]\s+)?"
                r"invoke-virtual \{p2, v0\}, Landroid/hardware/camera2/impl/CameraMetadataNative;->getAllVendorKeys\(Ljava/lang/Class;\)Ljava/util/ArrayList;\s+"
                r"move-result-object p2",
                re.S,
            )
            repl = (
                "    const-class v0, Landroid/hardware/camera2/CaptureRequest$Key;\n\n"
                "    invoke-static {p1, v0}, Lcom/starlight/camera/StarlightHalGuard;->getAllVendorKeysSafe(Landroid/hardware/camera2/CameraCharacteristics;Ljava/lang/Class;)Ljava/util/ArrayList;\n\n"
                "    move-result-object p2"
            )
            updated, n = c_re.subn(repl, text, count=1)
            if n > 0 and write_if_changed(eac, text, updated, dry_run, "Fix Android 17 ea/c.smali CameraCharacteristics.getNativeCopy"):
                patched += 1
            elif n == 0:
                print("[WARN] ea/c.smali getNativeCopy block not matched")

    return patched


def patch_topbar_leica_icon_bind(smali_root: Path, dry_run: bool) -> int:
    """
    Dual-layer top-right solid white square killer:
    Routes setImageResource(I)V across ALL MIUI top-bar ViewHolder / Adapter / StrikethroughImageView
    classes through StarlightGlass.bindTopBarIcon(ImageView, int), which intercepts 83-byte Leica
    placeholder WebPs, cancels Lottie, clears white SRC_IN ColorFilter/tint/background, and binds
    our tint-immune LV/LA LeicaBadgeDrawable.
    """
    candidate_names = {
        "StrikethroughImageViewHolder.smali",
        "ExtraTopBarImageViewHolder.smali",
        "LabelItemViewMM.smali",
        "ExtraAdapter.smali",
        "TopBarAdapter.smali",
        "ExtraTopBarAdapter.smali",
    }
    targets = []
    seen = set()
    for p in smali_root.rglob("*.smali"):
        if p.name in candidate_names and p not in seen:
            seen.add(p)
            targets.append(p)

    call_re = re.compile(
        r"invoke-virtual \{([vp]\d+),\s*([vp]\d+)\},\s*"
        r"(?:Lcom/airbnb/lottie/LottieAnimationView;|Landroid/widget/ImageView;|"
        r"Landroidx/appcompat/widget/AppCompatImageView;|Lcom/android/camera/ui/ColorImageView;|"
        r"Lcom/android/camera2/compat/theme/custom/mm/top/StrikethroughImageView;)->setImageResource\(I\)V"
    )
    repl = r"invoke-static {\1, \2}, Lcom/starlight/camera/StarlightGlass;->bindTopBarIcon(Landroid/widget/ImageView;I)V"

    patched = 0
    for target in sorted(targets):
        text = target.read_text(encoding="utf-8", errors="ignore")
        if "StarlightGlass;->bindTopBarIcon(" in text:
            continue
        updated, n = call_re.subn(repl, text)
        if n > 0 and write_if_changed(target, text, updated, dry_run, f"Top-bar LV/LA Leica icon bind x{n} ({target.name})"):
            patched += n
    return patched


def patch_filters_candy_sdk(smali_root: Path, dry_run: bool) -> int:
    """
    Fixes Android 17 Filters native SIGSEGV (SEGV_ACCERR in libMiFilterSDK.so
    Java_com_xiaomi_milab_filtersdk_CandySDK_setLutBitmap -> __memcpy_aarch64_simd):
    Intercepts every call to CandySDK;->setLutBitmap(JLandroid/graphics/Bitmap;I)V,
    sanitizes the Bitmap into a contiguous software ARGB_8888 buffer via
    StarlightFilterEngine.prepareNativeLut(bmp, lutSize) with a persistent pre-JNI
    crash-sentinel latch, skips JNI cleanly if null (GPU LUT fallback active), and
    clears the sentinel via markNativeLutDone() after JNI succeeds.
    Uses ZERO extra local registers (reuses r_bmp safely).
    """
    patched = 0
    lut_call_re = re.compile(
        r"(?P<indent>[ \t]*)(?P<op>invoke-(?:direct|virtual|private|static))\s+"
        r"\{(?P<regs>[^}]+)\},\s*"
        r"Lcom/xiaomi/milab/filtersdk/CandySDK;->setLutBitmap\(JLandroid/graphics/Bitmap;I\)V"
    )

    for target in smali_root.rglob("CandySDK.smali"):
        text = target.read_text(encoding="utf-8", errors="ignore")
        if "StarlightFilterEngine;->prepareNativeLut(" in text:
            continue

        call_idx = 0

        def _wrap_lut(m: re.Match) -> str:
            nonlocal call_idx
            indent = m.group("indent")
            regs = [r.strip() for r in m.group("regs").split(",") if r.strip()]
            if len(regs) < 4:
                return m.group(0)
            r_bmp = regs[-2]
            r_size = regs[-1]
            lbl = f":cond_sl_skip_lut_{call_idx}"
            call_idx += 1
            return (
                f"{indent}invoke-static {{{r_bmp}, {r_size}}}, "
                f"Lcom/starlight/camera/StarlightFilterEngine;->prepareNativeLut(Landroid/graphics/Bitmap;I)Landroid/graphics/Bitmap;\n\n"
                f"{indent}move-result-object {r_bmp}\n\n"
                f"{indent}if-eqz {r_bmp}, {lbl}\n\n"
                f"{m.group(0)}\n\n"
                f"{indent}invoke-static {{}}, Lcom/starlight/camera/StarlightFilterEngine;->markNativeLutDone()V\n\n"
                f"{indent}{lbl}"
            )

        updated, n = lut_call_re.subn(_wrap_lut, text)
        if n > 0 and write_if_changed(target, text, updated, dry_run, f"CandySDK.setLutBitmap Android 17 SIGSEGV guard x{n}"):
            patched += n
    if patched == 0:
        print("[WARN] CandySDK.smali setLutBitmap call not matched")
    return patched


def patch_beauty_pipeline_unlock(smali_root: Path, dry_run: bool) -> int:
    """
    Safely unlocks Xiaomi Beauty capability checks on ColorOS 17 sweet/sweetin when
    StarlightFilterEngine.isBeautyUnlockEnabled() is true. Only patches zero-arg ()Z
    support-check methods inside Beauty/Shine components so register/stack verification
    is 100% preserved.
    """
    patched = 0
    target_names = {
        "ComponentRunningShine.smali",
        "TypeElementsBeauty.smali",
        "FragmentBeauty.smali",
    }
    support_method_re = re.compile(
        r"(\.method public (?:final )?"
        r"(?:isSupportBeauty|isBeautySupported|isSupportMakeups|isSupportSkinColor|"
        r"isSupportBeautyBody|isSupportVideoBeauty|isSupportFrontBeauty|isSupportRearBeauty)\(\)Z\s+"
        r"\.locals )(\d+)"
    )

    for p in smali_root.rglob("*.smali"):
        if p.name not in target_names:
            continue
        text = p.read_text(encoding="utf-8", errors="ignore")
        if "StarlightFilterEngine;->isBeautyUnlockEnabled(" in text:
            continue

        idx = 0

        def _unlock_method(m: re.Match) -> str:
            nonlocal idx
            prefix = m.group(1)
            locals_n = max(1, int(m.group(2)))
            lbl = f":cond_sl_beauty_orig_{idx}"
            idx += 1
            return (
                f"{prefix}{locals_n}\n\n"
                f"    invoke-static {{}}, Lcom/starlight/camera/StarlightFilterEngine;->isBeautyUnlockEnabled()Z\n\n"
                f"    move-result v0\n\n"
                f"    if-eqz v0, {lbl}\n\n"
                f"    const/4 v0, 0x1\n\n"
                f"    return v0\n\n"
                f"    {lbl}"
            )

        updated, n = support_method_re.subn(_unlock_method, text)
        if n > 0 and write_if_changed(p, text, updated, dry_run, f"Beauty pipeline unlock x{n} ({p.name})"):
            patched += n
    return patched


def patch_video_settings_injection(smali_root: Path, dry_run: bool) -> int:
    """
    Locates MIUI Camera's Video Settings PreferenceFragment (by matching 'pref_video_encoder'
    or 'pref_dolby_vision' inside *PreferenceFragment.smali) and injects
    StarlightGlass.injectVideoSettings(this, null) right before return-void of the
    preference-population method so Starlight Video Settings appear natively in the Video tab.
    """
    patched = 0
    method_re = re.compile(r"(\.method [^\n]*?\)V\n.*?\.end method)", re.S)

    for p in sorted(smali_root.rglob("*PreferenceFragment.smali")):
        if p.name == "CameraCommonPreferenceFragment.smali":
            continue
        text = p.read_text(encoding="utf-8", errors="ignore")
        if "StarlightGlass;->injectVideoSettings(" in text:
            continue
        if '"pref_video_encoder"' not in text and '"pref_camera_video_encoder"' not in text and '"pref_dolby_vision"' not in text:
            continue

        updated = text
        for m in method_re.finditer(text):
            body = m.group(1)
            header = body.splitlines()[0]
            if " static " in header:
                continue
            if '"pref_video_encoder"' not in body and '"pref_camera_video_encoder"' not in body and '"pref_dolby_vision"' not in body:
                continue
            loc_m = re.search(r"\.locals\s+(\d+)", body)
            if not loc_m or int(loc_m.group(1)) < 1:
                continue
            ret_pos = body.rfind("    return-void")
            if ret_pos == -1:
                continue
            inject = (
                "    const/4 v0, 0x0\n\n"
                "    invoke-static {p0, v0}, Lcom/starlight/camera/StarlightGlass;->injectVideoSettings(Ljava/lang/Object;Ljava/lang/Object;)V\n\n"
                "    return-void"
            )
            new_body = body[:ret_pos] + inject + body[ret_pos + len("    return-void"):]
            updated = text[:m.start()] + new_body + text[m.end():]
            if write_if_changed(p, text, updated, dry_run, f"Video Settings Starlight injection ({p.name})"):
                patched += 1
            break

    if patched == 0:
        print("[WARN] Video Settings PreferenceFragment not matched")
    return patched


def patch_camera_snap_watchdog(smali_root: Path, dry_run: bool) -> int:
    """
    Hooks CameraSnapView.setClickEnable(Z)V into StarlightGlass.onShutterClickStateChanged(View, boolean)
    so an idle shutter button stuck disabled for >1.8s is automatically restored (fixes shutter freeze).
    Uses ONLY p0 & p1 (zero extra local registers).
    """
    patched = 0
    anchor_re = re.compile(r"(\.method public (?:final )?setClickEnable\(Z\)V\s+\.locals \d+)")
    for p in smali_root.rglob("CameraSnapView.smali"):
        text = p.read_text(encoding="utf-8", errors="ignore")
        if "StarlightGlass;->onShutterClickStateChanged(" in text:
            continue
        updated, n = anchor_re.subn(
            r"\1\n\n"
            r"    invoke-static {p0, p1}, Lcom/starlight/camera/StarlightGlass;->onShutterClickStateChanged(Landroid/view/View;Z)V",
            text,
            count=1,
        )
        if n > 0 and write_if_changed(p, text, updated, dry_run, f"CameraSnapView shutter freeze watchdog ({p.name})"):
            patched += n
    if patched == 0:
        print("[WARN] CameraSnapView.setClickEnable(Z)V not matched")
    return patched


def patch_ai_scene_detector_hook(smali_root: Path, dry_run: bool) -> int:
    """
    Hooks MIUI Camera's built-in AI Scene Detector (smali_classes3/z6/b.smali -> b(IZ)V and e(I)V)
    into StarlightObjectTagger.onMiuiAiScene(I) so captured photos & videos automatically receive
    accurate offline subject suffixes (_Person, _Dog, _Food, _Sky, _Night, _Document, etc.).
    """
    target = smali_root / "smali_classes3" / "z6" / "b.smali"
    if not target.exists():
        print(f"[SKIP] z6/b.smali (AiSceneManager) not found at {target}")
        return 0
    text = target.read_text(encoding="utf-8", errors="ignore")
    updated = text
    hits = 0

    b_anchor = (
        ".method public final b(IZ)V\n"
        "    .locals 13\n"
        "    .annotation build Landroidx/annotation/MainThread;\n"
        "    .end annotation"
    )
    if b_anchor in updated and f"{b_anchor}\n\n    invoke-static {{p1}}, Lcom/starlight/camera/StarlightObjectTagger;->onMiuiAiScene(I)V" not in updated:
        updated = updated.replace(
            b_anchor,
            f"{b_anchor}\n\n    invoke-static {{p1}}, Lcom/starlight/camera/StarlightObjectTagger;->onMiuiAiScene(I)V",
            1,
        )
        hits += 1

    e_anchor = ".method public final e(I)V\n    .locals 10"
    if e_anchor in updated and f"{e_anchor}\n\n    invoke-static {{p1}}, Lcom/starlight/camera/StarlightObjectTagger;->onMiuiAiScene(I)V" not in updated:
        updated = updated.replace(
            e_anchor,
            f"{e_anchor}\n\n    invoke-static {{p1}}, Lcom/starlight/camera/StarlightObjectTagger;->onMiuiAiScene(I)V",
            1,
        )
        hits += 1

    if write_if_changed(target, text, updated, dry_run, f"z6/b.smali AI Scene Detector -> StarlightObjectTagger ({hits})"):
        return hits
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Starlight MIUI Camera 6.1 Android 17 Compat22 smali patcher")
    parser.add_argument("smali_out", type=Path, help="Path to apktool-decoded smali_out directory")
    parser.add_argument("--dry-run", action="store_true", help="Report patches without modifying files")
    args = parser.parse_args()

    if not args.smali_out.is_dir():
        print(f"ERROR: directory not found: {args.smali_out}", file=sys.stderr)
        return 1

    print("=== Starlight MIUI Camera 6.1 (ColorOS 17 sweet/sweetin) Compat22 Patcher ===")
    ct = patch_contains_target(args.smali_out, args.dry_run)
    nc = patch_a17_get_native_copy(args.smali_out, args.dry_run)
    flt = patch_filters_candy_sdk(args.smali_out, args.dry_run)
    bty = patch_beauty_pipeline_unlock(args.smali_out, args.dry_run)
    obfu = patch_obfu_res_fallback(args.smali_out, args.dry_run)
    tb = patch_topbar_leica_icon_bind(args.smali_out, args.dry_run)
    ab = patch_activity_base(args.smali_out, args.dry_run)
    bm = patch_base_module_mode_hook(args.smali_out, args.dry_run)
    tm = patch_fragment_top_menu_hook(args.smali_out, args.dry_run)
    ms = patch_main_settings_injection(args.smali_out, args.dry_run)
    vs = patch_video_settings_injection(args.smali_out, args.dry_run)
    sw = patch_camera_snap_watchdog(args.smali_out, args.dry_run)
    lc = patch_assist_cam_live_mode(args.smali_out, args.dry_run)
    snd = patch_anime_sound_hook(args.smali_out, args.dry_run)
    asd = patch_ai_scene_detector_hook(args.smali_out, args.dry_run)
    hal = patch_hal_session_guard(args.smali_out, args.dry_run)
    fps = patch_video_fps_and_fov_pipeline(args.smali_out, args.dry_run)
    sg = patch_guards_and_safe_modes(args.smali_out, args.dry_run)

    print(
        f"Summary: containsTarget={ct}, a17SlowMoNativeCopy={nc}, filtersCandySdk={flt}, "
        f"beautyUnlock={bty}, obfuResAndLeica={obfu}, topBarLeicaBind={tb}, "
        f"activityBase={int(ab)}, baseModule={int(bm)}, topMenuStrip={tm}, "
        f"mainSettings={ms}, videoSettings={vs}, snapWatchdog={sw}, liveStreamStudio={lc}, "
        f"soundPacks10={snd}, aiSceneTagger={asd}, halGuard={hal}, videoFpsAndFov={fps}, guards={sg}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
