#!/usr/bin/env python3
"""
Automated End-to-End Verification & Regression Suite for Starlight Leica Camera v6.4 HyperOS.

Validates:
  1. Unobfuscated smali fixture coverage across all 19 patch categories in patch_leica_64.py
  2. R8-obfuscated smali fixture coverage (Video Quality 0x63c/0x83c/0x678/0x5f0 + invoke-super,
     Camera2DataContainer role IDs 0x15/0x18/0x3c, VendorTagHelper CameraCharacteristics.get,
     Beauty/Portrait content anchors, AI Scene content anchors, Vlog SplitInstall anchors,
     base-APK /com/miui/ scanning, and non-_key Video PreferenceFragment fallback)
  3. Safety invariants:
     - u8/c.smali is 100% untouched (byte-for-byte SHA-256 identical)
     - Zero leftover raw unguarded Camera2 / Android 17 removed API calls in patched fixtures
     - 100% idempotent when patch_leica_64.py is run twice
  4. KSU & Recovery ZIP structural verification:
     - KSU module includes uninstall.sh, post-fs-data.sh, service.sh, module.prop, permissions XML,
       sweetin.xml + OP595DL1.xml, starlight_diag_enoent.sh, and ZERO setenforce calls
     - Recovery ZIP includes LiteRW try_literw_ext4_unlock, permissions XML, sweetin.xml, and ZERO setenforce calls

Credits: Starlight.
"""

import hashlib
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCRIPTS_DIR = ROOT / "scripts"
PATCHER = SCRIPTS_DIR / "patch_leica_64.py"
BUILD_KSU = SCRIPTS_DIR / "build_ksu_64_module.py"
BUILD_REC = SCRIPTS_DIR / "build_recovery_64_zip.py"


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def write_file(path: Path, content: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")


UNOBFUSCATED_FIXTURES = {
    "smali/com/android/camera/ActivityBase.smali": """.class public Lcom/android/camera/ActivityBase;
.super Landroid/app/Activity;
.method public onCreate(Landroid/os/Bundle;)V
    .locals 1
    invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V
    return-void
.end method
.method public onResume()V
    .locals 0
    invoke-super {p0}, Landroid/app/Activity;->onResume()V
    return-void
.end method
.method public onPause()V
    .locals 0
    invoke-super {p0}, Landroid/app/Activity;->onPause()V
    return-void
.end method
.method public onDestroy()V
    .locals 0
    invoke-super {p0}, Landroid/app/Activity;->onDestroy()V
    return-void
.end method
.method public onActivityResult(IILandroid/content/Intent;)V
    .locals 0
    return-void
.end method
""",
    "smali/com/android/camera/module/BaseModule.smali": """.class public Lcom/android/camera/module/BaseModule;
.super Ljava/lang/Object;
.method public getActivity()Lcom/android/camera/Camera;
    .locals 1
    const/4 v0, 0x0
    return-object v0
.end method
.method public getModuleIndex()I
    .locals 1
    const/16 v0, 0xa3
    return v0
.end method
.method public onResume()V
    .locals 0
    return-void
.end method
""",
    "smali/com/android/camera/fragment/settings/CameraCommonPreferenceFragment.smali": """.class public Lcom/android/camera/fragment/settings/CameraCommonPreferenceFragment;
.super Landroidx/preference/PreferenceFragmentCompat;
.method public updatePreferences()V
    .locals 0
    return-void
.end method
""",
    "smali/com/android/camera/fragment/settings/CameraCamcorderPreferenceFragment.smali": """.class public Lcom/android/camera/fragment/settings/CameraCamcorderPreferenceFragment;
.super Landroidx/preference/PreferenceFragmentCompat;
.method public updatePreferences()V
    .locals 0
    return-void
.end method
""",
    "smali/com/android/camera/MiuiCameraSound.smali": """.class public Lcom/android/camera/MiuiCameraSound;
.super Ljava/lang/Object;
.field private sound:Landroid/media/MediaActionSound;
.method public playSound(I)V
    .locals 0
    return-void
.end method
""",
    "smali/com/android/camera/HalSample.smali": """.class public Lcom/android/camera/HalSample;
.super Ljava/lang/Object;
.field private mSession:Landroid/hardware/camera2/CameraCaptureSession;
.method public checkTarget(Landroid/hardware/camera2/CaptureRequest;Landroid/view/Surface;)Z
    .locals 1
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/CaptureRequest;->containsTarget(Landroid/view/Surface;)Z
    move-result v0
    return v0
.end method
.method public buildHs(Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;
    .locals 1
    invoke-virtual {p1}, Landroid/hardware/camera2/CaptureRequest;->getNativeCopy()Landroid/hardware/camera2/impl/CameraMetadataNative;
    move-result-object v0
    const/4 v0, 0x0
    return-object v0
.end method
.method public getKeys(Landroid/hardware/camera2/CameraCharacteristics;)Ljava/util/ArrayList;
    .locals 2
    invoke-virtual {p1}, Landroid/hardware/camera2/CameraCharacteristics;->getNativeCopy()Landroid/hardware/camera2/impl/CameraMetadataNative;
    move-result-object v0
    const-class v1, Landroid/hardware/camera2/CaptureRequest$Key;
    invoke-virtual {v0, v1}, Landroid/hardware/camera2/impl/CameraMetadataNative;->getAllVendorKeys(Ljava/lang/Class;)Ljava/util/ArrayList;
    move-result-object v0
    return-object v0
.end method
.method public openAndConfig(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;Landroid/hardware/camera2/CameraDevice;Landroid/hardware/camera2/params/SessionConfiguration;Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CaptureRequest;)V
    .locals 2
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/CameraManager;->getCameraCharacteristics(Ljava/lang/String;)Landroid/hardware/camera2/CameraCharacteristics;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {p1, p2, v1, v1}, Landroid/hardware/camera2/CameraManager;->openCamera(Ljava/lang/String;Landroid/hardware/camera2/CameraDevice$StateCallback;Landroid/os/Handler;)V
    invoke-virtual {p3, p4}, Landroid/hardware/camera2/CameraDevice;->createCaptureSession(Landroid/hardware/camera2/params/SessionConfiguration;)V
    invoke-virtual {p5, p6, v1, v1}, Landroid/hardware/camera2/CameraCaptureSession;->setRepeatingRequest(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I
    const/4 v0, 0x0
    const/16 v1, 0x8
    invoke-static {v0, v1}, Landroid/media/CamcorderProfile;->hasProfile(II)Z
    return-void
.end method
.method public configRecorder(Landroid/media/MediaRecorder;)V
    .locals 2
    const/16 v0, 0x780
    const/16 v1, 0x438
    invoke-virtual {p1, v0, v1}, Landroid/media/MediaRecorder;->setVideoSize(II)V
    const v0, 0x1312d00
    invoke-virtual {p1, v0}, Landroid/media/MediaRecorder;->setVideoEncodingBitRate(I)V
    const/16 v0, 0x1e
    invoke-virtual {p1, v0}, Landroid/media/MediaRecorder;->setVideoFrameRate(I)V
    return-void
.end method
.method public setFps(Landroid/hardware/camera2/CaptureRequest$Builder;Landroid/util/Range;)V
    .locals 1
    sget-object v0, Landroid/hardware/camera2/CaptureRequest;->CONTROL_AE_TARGET_FPS_RANGE:Landroid/hardware/camera2/CaptureRequest$Key;
    invoke-virtual {p1, v0, p2}, Landroid/hardware/camera2/CaptureRequest$Builder;->set(Landroid/hardware/camera2/CaptureRequest$Key;Ljava/lang/Object;)V
    return-void
.end method
""",
    "smali/com/xiaomi/camera/VendorTagHelper.smali": """.class public Lcom/xiaomi/camera/VendorTagHelper;
.super Ljava/lang/Object;
.method public static getValueSafely(Landroid/hardware/camera2/CameraCharacteristics;Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    .locals 1
    const-string v0, "xiaomi.ai.asd.available"
    invoke-virtual {p0, p1}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v0
    return-object v0
.end method
""",
    "smali/u8/e.smali": """.class public Lu8/e;
.super Ljava/lang/Object;
.method public static hook()V
    .locals 2
    const-string v0, "getOrCreateActivityResourcesStructLocked"
    new-instance v1, Ljava/lang/RuntimeException;
    invoke-direct {v1, v0}, Ljava/lang/RuntimeException;-><init>(Ljava/lang/String;)V
    throw v1
.end method
""",
    "smali/u8/c.smali": """.class public Lu8/c;
.super Ljava/lang/Object;
.method public static load(Landroid/content/res/Resources;I)Landroid/graphics/drawable/Drawable;
    .locals 2
    const-string v0, "obfu_res/keep_stock.png"
    invoke-virtual {p0}, Landroid/content/res/Resources;->getAssets()Landroid/content/res/AssetManager;
    move-result-object v1
    invoke-virtual {v1, v0}, Landroid/content/res/AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;
    move-result-object v0
    const/4 v0, 0x0
    return-object v0
.end method
""",
    "smali/com/android/camera/FeatureLoader.smali": """.class public Lcom/android/camera/FeatureLoader;
.super Ljava/lang/Object;
.method public static load()Ljava/lang/String;
    .locals 2
    const-string v0, "MCAM_FeatureLoader"
    sget-object v1, Landroid/os/Build;->DEVICE:Ljava/lang/String;
    return-object v1
.end method
.method public static totalNum()I
    .locals 2
    const-string v0, "persist.vendor.cameraid.totalnum"
    const/4 v1, 0x0
    invoke-static {v0, v1}, Landroid/os/SystemProperties;->getInt(Ljava/lang/String;I)I
    move-result v0
    return v0
.end method
.method public static getOptimizedZoomRatioParamsForSmartFOV()[F
    .locals 1
    const/4 v0, 0x0
    return-object v0
.end method
""",
    "smali/w7/e.smali": """.class public Lw7/e;
.super Ljava/lang/Object;
.method public k6()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
.method public Z7()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
.method public a8()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
.method public c4()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
.method public i6()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
.method public n1()I
    .locals 1
    const/4 v0, 0x1
    return v0
.end method
.method public isSupport4k60()Z
    .locals 1
    .annotation runtime Lmiui/annotation/Feature;
        name = "isSupport4k60"
    .end annotation
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/com/android/camera/features/mode/night/NightModuleEntry.smali": """.class public Lcom/android/camera/features/mode/night/NightModuleEntry;
.super Lcom/android/camera/module/entry/BaseModuleEntry;
.method public support()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/com/android/camera/module/loader/camera2/Camera2DataContainer.smali": """.class public Lcom/android/camera/module/loader/camera2/Camera2DataContainer;
.super Ljava/lang/Object;
.method public getUltraWideCameraId()I
    .locals 1
    const/4 v0, -0x1
    return v0
.end method
.method public getStandaloneMacroCameraId()I
    .locals 1
    const/4 v0, -0x1
    return v0
.end method
.method public getMainBackCameraId()I
    .locals 1
    const/4 v0, -0x1
    return v0
.end method
""",
    "smali/com/android/camera/data/data/config/ComponentConfigVideoQuality.smali": """.class public Lcom/android/camera/data/data/config/ComponentConfigVideoQuality;
.super Ljava/lang/Object;
.method public setComponentValue(ILjava/lang/String;)V
    .locals 0
    return-void
.end method
.method public isSupport4k60()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/com/android/camera/module/VideoModule.smali": """.class public Lcom/android/camera/module/VideoModule;
.super Ljava/lang/Object;
.method public updateVideoStabilization(Z)V
    .locals 0
    return-void
.end method
""",
    "smali/com/android/camera/data/data/runing/ComponentRunningShine.smali": """.class public Lcom/android/camera/data/data/runing/ComponentRunningShine;
.super Ljava/lang/Object;
.method public isSupportPortraitBeauty()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/com/android/camera/data/data/config/ComponentConfigAi.smali": """.class public Lcom/android/camera/data/data/config/ComponentConfigAi;
.super Ljava/lang/Object;
.method public isSupportAiScene()Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/com/android/camera/DrawableLoader.smali": """.class public Lcom/android/camera/DrawableLoader;
.super Ljava/lang/Object;
.method public static load(Landroid/content/res/Resources;I)Landroid/graphics/drawable/Drawable;
    .locals 1
    const-string v0, "obfu_res/filter_thumb.png"
    invoke-virtual {p0}, Landroid/content/res/Resources;->getAssets()Landroid/content/res/AssetManager;
    move-result-object p0
    invoke-virtual {p0, v0}, Landroid/content/res/AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;
    move-result-object v0
    const/4 v0, 0x0
    return-object v0
.end method
""",
    "smali/com/android/camera/ui/CameraSnapView.smali": """.class public Lcom/android/camera/ui/CameraSnapView;
.super Landroid/view/View;
.method public setClickEnable(Z)V
    .locals 0
    return-void
.end method
""",
    "smali/com/android/camera/DocHelper.smali": """.class public Lcom/android/camera/DocHelper;
.super Ljava/lang/Object;
.method public static isMediaEditorInstalled(Landroid/content/Context;)Z
    .locals 1
    const-string v0, "com.miui.mediaeditor"
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/com/android/camera/MultiFeatureManager.smali": """.class public Lcom/android/camera/MultiFeatureManager;
.super Ljava/lang/Object;
.method public hasFeatureInstalled(Ljava/lang/String;)Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
.method public needDownload(Ljava/lang/String;)Z
    .locals 1
    const/4 v0, 0x1
    return v0
.end method
""",
    "smali/com/xiaomi/milab/videosdk/CandySDK.smali": """.class public Lcom/xiaomi/milab/videosdk/CandySDK;
.super Ljava/lang/Object;
.method public applyLut(JLandroid/graphics/Bitmap;I)V
    .locals 5
    invoke-virtual {p0, p1, p2, p3, p4}, Lcom/xiaomi/milab/videosdk/CandySDK;->setLutBitmap(JLandroid/graphics/Bitmap;I)V
    return-void
.end method
.method public setLutBitmap(JLandroid/graphics/Bitmap;I)V
    .locals 0
    return-void
.end method
""",
}

R8_OBFUSCATED_FIXTURES = {
    "smali/com/android/camera/Camera.smali": """.class public Lcom/android/camera/Camera;
.super Landroid/app/Activity;
.method public onCreate(Landroid/os/Bundle;)V
    .locals 1
    invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V
    return-void
.end method
""",
    "smali/d1/u0.smali": """.class public Ld1/u0;
.super Ld1/base;
.method public v(ILjava/lang/String;)V
    .locals 1
    const-string v0, "6,60"
    const-string v0, "8,60"
    invoke-super {p0, p1, p2}, Ld1/base;->setComponentValue(ILjava/lang/String;)V
    return-void
.end method
.method public s(II)Z
    .locals 2
    const/16 v0, 0x63c
    const/16 v1, 0x83c
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/ea/q2.smali": """.class public Lea/q2;
.super Ljava/lang/Object;
.method public init(Landroid/hardware/camera2/CameraManager;)[Ljava/lang/String;
    .locals 1
    invoke-virtual {p1}, Landroid/hardware/camera2/CameraManager;->getCameraIdList()[Ljava/lang/String;
    move-result-object v0
    return-object v0
.end method
.method public k()I
    .locals 1
    const/16 v0, 0x15
    return v0
.end method
.method public m()I
    .locals 1
    const/16 v0, 0x18
    return v0
.end method
.method public w()I
    .locals 1
    const/16 v0, 0x3c
    return v0
.end method
""",
    "smali/b6/k.smali": """.class public Lb6/k;
.super Ljava/lang/Object;
.method public static a(Landroid/hardware/camera2/CameraCharacteristics;Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    .locals 1
    const-string v0, "com.xiaomi.camera.portrait"
    invoke-virtual {p0, p1}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v0
    return-object v0
.end method
""",
    "smali/h0/k.smali": """.class public Lh0/k;
.super Ljava/lang/Object;
.method public I(Landroid/hardware/camera2/CameraCharacteristics;Landroid/hardware/camera2/CameraCharacteristics$Key;Landroid/hardware/camera2/CameraCharacteristics$Key;Landroid/hardware/camera2/CameraCharacteristics$Key;Landroid/hardware/camera2/CameraCharacteristics$Key;)[B
    .locals 4
    const-string v0, "xiaomi.ai.asd.availableSceneMode"
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v0
    .line 93
    if-eqz v0, :cond_null
    check-cast v0, [B
    :cond_null
    invoke-virtual {p1, p3}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v1
    check-cast v1, [I
    invoke-virtual {p1, p4}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Ljava/lang/Boolean;
    invoke-virtual {p1, p5}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Landroid/graphics/Rect;
    return-object v0
.end method
""",
    "smali/m2/CandyHighReg.smali": """.class public Lm2/CandyHighReg;
.super Ljava/lang/Object;
.method public apply(JLandroid/graphics/Bitmap;I)V
    .locals 16
    invoke-static/range {p1 .. p4}, Lcom/miui/filtersdk/CandySDK;->setLutBitmap(JLandroid/graphics/Bitmap;I)V
    return-void
.end method
""",
    "smali/w7/r.smali": """.class public Lw7/r;
.super Ljava/lang/Object;
.method public static dev(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    .locals 16
    const-string v0, "ro.product.device"
    invoke-static/range {p0 .. p1}, Landroid/os/SystemProperties;->get(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v0
    return-object v0
.end method
""",
    "smali/f4/m.smali": """.class public Lf4/m;
.super Ljava/lang/Object;
.method public b()Z
    .locals 2
    const-string v0, "pref_beautify_skin_smooth"
    const/4 v1, 0x0
    invoke-static {v0, v1}, Lmiui/util/FeatureParser;->getBoolean(Ljava/lang/String;Z)Z
    move-result v0
    return v0
.end method
""",
    "smali/f4/a.smali": """.class public Lf4/a;
.super Ljava/lang/Object;
.method public c()Z
    .locals 2
    const-string v0, "pref_camera_ai_scene_mode_key"
    const/4 v1, 0x0
    invoke-static {v0, v1}, Lmiui/util/FeatureParser;->getBoolean(Ljava/lang/String;Z)Z
    move-result v0
    return v0
.end method
""",
    "smali/g9/d.smali": """.class public Lg9/d;
.super Ljava/lang/Object;
.method public q(Ljava/lang/String;)Z
    .locals 1
    const-string v0, "com.xiaomi.camera.vlog"
    const-string v0, "SplitInstallManager"
    const/4 v0, 0x0
    return v0
.end method
""",
    "smali/com/miui/camera/DocGate.smali": """.class public Lcom/miui/camera/DocGate;
.super Ljava/lang/Object;
.method public static z(Landroid/content/pm/PackageManager;)Z
    .locals 2
    const-string v0, "com.miui.mediaeditor"
    const/4 v1, 0x0
    invoke-virtual {p0, v0, v1}, Landroid/content/pm/PackageManager;->getPackageInfo(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;
    const/4 v0, 0x0
    return v0
.end method
.method public static q(Landroid/content/pm/PackageManager;Landroid/content/Intent;)Z
    .locals 2
    const-string v0, "com.miui.mediaeditor"
    const/4 v1, 0x0
    invoke-virtual {p0, p1, v1}, Landroid/content/pm/PackageManager;->queryIntentActivities(Landroid/content/Intent;I)Ljava/util/List;
    const/4 v0, 0x0
    return v0
.end method
.method public static v(Landroid/content/pm/PackageManager;)I
    .locals 2
    const-string v0, "com.miui.mediaeditor"
    const/4 v1, 0x0
    invoke-virtual {p0, v0, v1}, Landroid/content/pm/PackageManager;->getPackageInfo(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;
    move-result-object v0
    iget v0, v0, Landroid/content/pm/PackageInfo;->versionCode:I
    return v0
.end method
.method public static vLong(Landroid/content/pm/PackageManager;)J
    .locals 2
    const-string v0, "com.miui.mediaeditor"
    const/4 v1, 0x0
    invoke-virtual {p0, v0, v1}, Landroid/content/pm/PackageManager;->getPackageInfo(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;
    move-result-object v0
    invoke-virtual {v0}, Landroid/content/pm/PackageInfo;->getLongVersionCode()J
    move-result-wide v0
    return-wide v0
.end method
.method public static launch(Landroid/content/Context;Landroid/content/Intent;)Z
    .locals 2
    const-string v0, "com.miui.mediaeditor"
    invoke-virtual {p0}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;
    move-result-object v1
    const/4 v0, 0x0
    invoke-virtual {v1, p1, v0}, Landroid/content/pm/PackageManager;->resolveActivity(Landroid/content/Intent;I)Landroid/content/pm/ResolveInfo;
    invoke-virtual {p0, p1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    const/4 v0, 0x1
    return v0
.end method
""",
    "smali/x8/a.smali": """.class public Lx8/a;
.super Ljava/lang/Object;
.method public static c(Landroid/content/res/Resources;ILandroid/content/res/Resources$Theme;)Landroid/graphics/drawable/Drawable;
    .locals 2
    const-string p1, "obfu_res/ic_leica_filter.webp"
    invoke-virtual {p0}, Landroid/content/res/Resources;->getAssets()Landroid/content/res/AssetManager;
    move-result-object v0
    invoke-virtual {v0, p1}, Landroid/content/res/AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;
    move-result-object v0
    const/4 v1, 0x0
    return-object v1
.end method
.method public static d(Landroid/content/res/Resources;I)Landroid/graphics/drawable/Drawable;
    .locals 1
    const-string p1, "obfu_res/ic_aliased.webp"
    invoke-virtual {p0}, Landroid/content/res/Resources;->getAssets()Landroid/content/res/AssetManager;
    move-result-object v0
    invoke-virtual {v0, p1}, Landroid/content/res/AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;
    move-result-object p1
    const/4 v0, 0x0
    return-object v0
.end method
""",
    "smali/y7/v.smali": """.class public Ly7/v;
.super Landroidx/preference/PreferenceFragmentCompat;
.method public onCreatePreferences(Landroid/os/Bundle;Ljava/lang/String;)V
    .locals 1
    const-string v0, "pref_dolby_vision"
    return-void
.end method
""",
}


def run_patcher(decode_dir: Path) -> str:
    res = subprocess.run(
        [sys.executable, str(PATCHER), str(decode_dir)],
        capture_output=True,
        text=True,
        check=True,
    )
    return res.stdout


def test_unobfuscated_suite():
    print("[1/4] Running unobfuscated 19-category smali regression suite...")
    with tempfile.TemporaryDirectory(prefix="starlight_unobf_") as tmp:
        root = Path(tmp)
        for rel, content in UNOBFUSCATED_FIXTURES.items():
            write_file(root / rel, content)

        u8c = root / "smali/u8/c.smali"
        u8c_before = sha256_bytes(u8c.read_bytes())

        out1 = run_patcher(root)
        print(out1)

        # Every single one of the 19 stats must be MATCHED
        skipped_lines = [ln.strip() for ln in out1.splitlines() if ": SKIPPED" in ln]
        assert not skipped_lines, f"Unexpected SKIPPED hooks in unobfuscated suite: {skipped_lines}"

        # u8/c.smali MUST remain 100% untouched
        assert sha256_bytes(u8c.read_bytes()) == u8c_before, "CRITICAL: u8/c.smali was modified!"

        # Verify no raw unguarded calls remain in HalSample.smali
        hal_txt = (root / "smali/com/android/camera/HalSample.smali").read_text(encoding="utf-8")
        for forbidden in (
            "CaptureRequest;->containsTarget(",
            "CaptureRequest;->getNativeCopy()",
            "CameraCharacteristics;->getNativeCopy()",
            "CameraManager;->openCamera(",
            "CameraManager;->getCameraCharacteristics(",
            "CameraDevice;->createCaptureSession(",
            "CameraCaptureSession;->setRepeatingRequest(",
            "CamcorderProfile;->hasProfile(",
            "CaptureRequest$Builder;->set(",
        ):
            assert forbidden not in hal_txt, f"Leftover unguarded call in HalSample.smali: {forbidden}"

        for required in (
            "StarlightHalGuard;->getCameraCharacteristicsSafe(",
            "StarlightHalGuard;->openCameraSafe(",
            "StarlightHalGuard;->createCaptureSessionSafe(",
            "StarlightHalGuard;->setRepeatingRequestSafe(",
            "StarlightHalGuard;->hasCamcorderProfileSafe(",
            "StarlightHalGuard;->setCaptureRequestKeySafe(",
            "StarlightHalGuard;->adjustFpsRangeObj(",
        ):
            assert required in hal_txt, f"Missing expected hook in HalSample.smali: {required}"

        # Verify VendorTagHelper bridge wired
        vt_txt = (root / "smali/com/xiaomi/camera/VendorTagHelper.smali").read_text(encoding="utf-8")
        assert "StarlightFeatureCompat;->getVendorTagSafe(" in vt_txt, "VendorTagHelper bridge missing!"

        # Verify Vlog needDownload calls shouldSkipDynamicFeatureDownload
        mfm_txt = (root / "smali/com/android/camera/MultiFeatureManager.smali").read_text(encoding="utf-8")
        assert "StarlightFeatureCompat;->shouldSkipDynamicFeatureDownload()Z" in mfm_txt, "shouldSkipDynamicFeatureDownload missing!"

        # Verify DrawableLoader obfu_res catch never reads clobbered p0/p1 parameter registers
        dl_txt = (root / "smali/com/android/camera/DrawableLoader.smali").read_text(encoding="utf-8")
        assert "StarlightFilterEngine;->safeFallbackDrawable()Landroid/graphics/drawable/Drawable;" in dl_txt, \
            "DrawableLoader aliased out_reg==path_reg must call zero-arg safeFallbackDrawable()!"
        assert "move/from16 v1, p1" not in dl_txt and "move-object/from16 v0, p0" not in dl_txt, \
            "DrawableLoader obfu_res catch must NOT read p0/p1!"

        # Verify idempotency: second run modifies 0 files
        out2 = run_patcher(root)
        assert "Total modified smali files: 0" in out2, f"Patcher not idempotent! Output:\n{out2}"
    print("  [PASS] All 19 unobfuscated hook categories, invariants & idempotency verified!")


def test_r8_obfuscated_suite():
    print("[2/4] Running R8-obfuscated smali fallback regression suite...")
    with tempfile.TemporaryDirectory(prefix="starlight_r8_") as tmp:
        root = Path(tmp)
        for rel, content in R8_OBFUSCATED_FIXTURES.items():
            write_file(root / rel, content)

        out = run_patcher(root)
        print(out)

        u0_txt = (root / "smali/d1/u0.smali").read_text(encoding="utf-8")
        assert "StarlightHalGuard;->onVideoFpsSelected(" in u0_txt, "R8 Video FPS invoke-super hook missed!"
        assert "StarlightGlass;->is4k60Unlocked()Z" in u0_txt, "R8 Video 0x63c/0x83c FPS gate unlock missed!"

        q2_txt = (root / "smali/ea/q2.smali").read_text(encoding="utf-8")
        assert "StarlightFeatureCompat;->resolveUltraWideCameraId(I)I" in q2_txt, "R8 UW role-ID 0x15 bridge missed!"
        assert "StarlightFeatureCompat;->resolveStandaloneMacroCameraId(I)I" in q2_txt, "R8 Macro role-ID 0x18 bridge missed!"
        assert "StarlightFeatureCompat;->resolveMainBackCameraId(I)I" in q2_txt, "R8 Main role-ID 0x3c bridge missed!"

        vt_txt = (root / "smali/b6/k.smali").read_text(encoding="utf-8")
        assert "StarlightFeatureCompat;->getVendorTagSafe(" in vt_txt, "R8 VendorTagHelper bridge missed!"

        h0k_txt = (root / "smali/h0/k.smali").read_text(encoding="utf-8")
        assert "StarlightFeatureCompat;->getVendorTagAsByteArray(" in h0k_txt, "h0/k.smali [B typed bridge missed across if-eqz!"
        assert "StarlightFeatureCompat;->getVendorTagAsIntArray(" in h0k_txt, "h0/k.smali [I typed bridge missed!"
        assert "StarlightFeatureCompat;->getVendorTagAsBoolean(" in h0k_txt, "h0/k.smali Boolean typed bridge missed!"
        assert "CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;" in h0k_txt, \
            "h0/k.smali standard Rect CameraCharacteristics.get() should NOT be intercepted!"

        candy_hi = (root / "smali/m2/CandyHighReg.smali").read_text(encoding="utf-8")
        assert "invoke-static/range {p3 .. p3}, Lcom/starlight/camera/StarlightFilterEngine;->prepareNativeLut(" in candy_hi, \
            "High-register pN CandySDK call MUST use invoke-static/range to avoid 4-bit Dalvik overflow!"

        w7r_txt = (root / "smali/w7/r.smali").read_text(encoding="utf-8")
        assert "invoke-static/range {p0 .. p1}, Lcom/starlight/camera/StarlightFeatureCompat;->getW7SystemProp(" in w7r_txt, \
            "w7/r.smali invoke-static/range SystemProperties.get hook missed!"

        bty_txt = (root / "smali/f4/m.smali").read_text(encoding="utf-8")
        assert "StarlightFilterEngine;->isBeautyUnlockEnabled()Z" in bty_txt, "R8 Beauty content-anchor unlock missed!"

        ai_txt = (root / "smali/f4/a.smali").read_text(encoding="utf-8")
        assert "StarlightFeatureCompat;->isSweetModeEnabled(" in ai_txt, "R8 AI Scene content-anchor unlock missed!"

        vlog_txt = (root / "smali/g9/d.smali").read_text(encoding="utf-8")
        assert "StarlightFeatureCompat;->isDynamicFeatureInstalled(" in vlog_txt, "R8 Vlog SplitInstall bypass missed!"

        doc_txt = (root / "smali/com/miui/camera/DocGate.smali").read_text(encoding="utf-8")
        assert doc_txt.count("StarlightFeatureCompat;->isMediaEditorAvailable()Z") == 2, \
            "DocGate getPackageInfo + queryIntentActivities bypasses expected (2 hits)!"
        assert "StarlightFeatureCompat;->getMediaEditorVersionCode()I" in doc_txt, \
            "DocGate int versionCode bypass missing!"
        assert "StarlightFeatureCompat;->getMediaEditorLongVersionCode()J" in doc_txt, \
            "DocGate long getLongVersionCode bypass missing!"
        assert "move-result-wide v0" in doc_txt and "return-wide v0" in doc_txt, \
            "DocGate long versionCode bypass must use move-result-wide / return-wide!"
        assert "startActivity(Landroid/content/Intent;)V" in doc_txt, \
            "DocGate launch() with startActivity must NOT be short-circuited!"

        # Exact r13 VerifyError regression: x8/a.smali overwrites p1 with String before AssetManager.open()
        x8a_txt = (root / "smali/x8/a.smali").read_text(encoding="utf-8")
        assert "invoke-static/range {p1 .. p1}, Lcom/starlight/camera/StarlightFilterEngine;->safeFallbackDrawableForAsset(Ljava/lang/String;)Landroid/graphics/drawable/Drawable;" in x8a_txt, \
            "x8/a.c() must pass live String path register to safeFallbackDrawableForAsset(String)!"
        assert "invoke-static {}, Lcom/starlight/camera/StarlightFilterEngine;->safeFallbackDrawable()Landroid/graphics/drawable/Drawable;" in x8a_txt, \
            "x8/a.d() with aliased out_reg==path_reg must call zero-arg safeFallbackDrawable()!"
        assert "move/from16 v1, p1" not in x8a_txt and "move-object/from16 v0, p0" not in x8a_txt, \
            "CRITICAL VerifyError regression: x8/a.smali catch handler must NEVER copy clobbered p0/p1!"
        assert "safeFallbackDrawable(Landroid/content/res/Resources;" not in x8a_txt, \
            "CRITICAL VerifyError regression: x8/a.smali must NOT call 3-arg int-resId safeFallbackDrawable!"

        vid_pref = (root / "smali/y7/v.smali").read_text(encoding="utf-8")
        assert "StarlightGlass;->injectVideoSettings(" in vid_pref, "R8 Video PreferenceFragment pref_dolby_vision hook missed!"
    print("  [PASS] All R8-obfuscated fallback hooks verified!")


def test_ksu_and_recovery_packages():
    print("[3/4] Verifying KSU module & Recovery ZIP builders & SELinux invariants...")
    device_features_xml = ROOT / "files" / "device_features" / "sweet_features.xml"
    diag_script = SCRIPTS_DIR / "diagnose_enoent.sh"
    with tempfile.TemporaryDirectory(prefix="starlight_pkg_") as tmp:
        root = Path(tmp)
        dummy_apk = root / "MiuiCamera.apk"
        with zipfile.ZipFile(dummy_apk, "w") as z:
            z.writestr("AndroidManifest.xml", b"dummy")
            z.writestr("classes.dex", b"dex\n039\x00")

        ksu_zip = root / "Starlight-Leica-6.4-KSU.zip"
        rec_zip = root / "Starlight-Leica-6.4-Recovery.zip"

        subprocess.run(
            [
                sys.executable, str(BUILD_KSU),
                "--apk", str(dummy_apk),
                "--out-zip", str(ksu_zip),
                "--device-features", str(device_features_xml),
                "--diag-script", str(diag_script),
                "--version", "v6.4-test",
                "--version-code", "64001",
            ],
            check=True,
        )
        subprocess.run(
            [
                sys.executable, str(BUILD_REC),
                "--apk", str(dummy_apk),
                "--out-zip", str(rec_zip),
                "--device-features", str(device_features_xml),
                "--version", "v6.4-test",
            ],
            check=True,
        )

        with zipfile.ZipFile(ksu_zip, "r") as z:
            assert z.testzip() is None, "KSU ZIP CRC integrity failure!"
            names = set(z.namelist())
            for req in (
                "module.prop",
                "customize.sh",
                "post-fs-data.sh",
                "service.sh",
                "uninstall.sh",
                "sepolicy.rule",
                "starlight_diag_enoent.sh",
                "system/priv-app/MiuiCamera/MiuiCamera.apk",
                "system/etc/permissions/privapp-permissions-com.android.camera.xml",
                "system/product/etc/permissions/privapp-permissions-com.android.camera.xml",
                "system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
                "system/etc/device_features/sweetin.xml",
                "system/etc/device_features/OP595DL1.xml",
                "system/etc/device_features/ossi.xml",
                "system/etc/device_features/sweet.xml",
                "system/product/etc/device_features/sweetin.xml",
                "system/product/etc/device_features/OP595DL1.xml",
                "system/product/etc/device_features/ossi.xml",
                "system/product/etc/device_features/sweet.xml",
            ):
                assert req in names, f"Missing required KSU ZIP entry: {req}"
            sys_prop = z.read("system.prop").decode("utf-8", errors="replace")
            assert "persist.vendor.cameraid.totalnum=6" in sys_prop, "Expected persist.vendor.cameraid.totalnum=6 in KSU system.prop!"
            for raw_line in sys_prop.splitlines():
                ln = raw_line.strip()
                if not ln or ln.startswith("#"):
                    continue
                k, v = ln.split("=", 1)
                assert len(k.encode("utf-8")) < 92 and len(v.encode("utf-8")) < 92, f"system.prop line >= 92 bytes: {ln}"

            pfs_sh = z.read("post-fs-data.sh").decode("utf-8", errors="replace")
            assert 'lowerdir="$MODDIR/system/etc:/system/etc" /system/etc' in pfs_sh, \
                "Expected clean /system/etc overlay mount in post-fs-data.sh for ColorOS device_features!"
            assert 'lowerdir="$MODDIR/system/product/etc:/product/etc" /product/etc' in pfs_sh, \
                "Expected /product/etc overlay mount in post-fs-data.sh!"
            assert ".mount_etc_device_features" in pfs_sh, \
                "Expected targeted .mount_etc_device_features overlay branch in post-fs-data.sh!"
            assert "[ -d /system/etc/device_features ]" not in pfs_sh, \
                "Broken [ -d /system/etc/device_features ] guard must NOT exist in post-fs-data.sh!"

            service_sh = z.read("service.sh").decode("utf-8", errors="replace")
            assert "cpu=${CPU_PCT}" in service_sh, "Expected active-only CPU% mirror token in KSU service.sh!"
            assert "ACCESS_LOCAL_NETWORK" in service_sh, "Expected ACCESS_LOCAL_NETWORK non-fatal grant in KSU service.sh!"
            assert ".mount_etc_device_features" in service_sh, \
                "Expected boot-time device_features mount check & .mount_etc_device_features arming in service.sh!"

            for sh in ("customize.sh", "post-fs-data.sh", "service.sh", "uninstall.sh", "starlight_diag_enoent.sh"):
                txt = z.read(sh).decode("utf-8", errors="replace")
                for line in txt.splitlines():
                    stripped = line.strip()
                    if stripped.startswith("#"):
                        continue
                    assert "setenforce" not in stripped, f"FORBIDDEN setenforce command in KSU {sh}: {stripped}"

        with zipfile.ZipFile(rec_zip, "r") as z:
            assert z.testzip() is None, "Recovery ZIP CRC integrity failure!"
            names = set(z.namelist())
            for req in (
                "META-INF/com/google/android/update-binary",
                "META-INF/com/google/android/updater-script",
                "payload/system/priv-app/MiuiCamera/MiuiCamera.apk",
                "payload/system/etc/permissions/privapp-permissions-com.android.camera.xml",
                "payload/system/etc/sysconfig/hiddenapi-package-whitelist-com.android.camera.xml",
                "payload/system/etc/device_features/sweetin.xml",
            ):
                assert req in names, f"Missing required Recovery ZIP entry: {req}"
            ub = z.read("META-INF/com/google/android/update-binary").decode("utf-8", errors="replace")
            assert "try_literw_ext4_unlock" in ub, "LiteRW ext4 unlock helper missing from Recovery update-binary!"
            assert "persist.vendor.cameraid.totalnum=6" in ub, "Expected persist.vendor.cameraid.totalnum=6 in Recovery update-binary!"
            for line in ub.splitlines():
                stripped = line.strip()
                if stripped.startswith("#"):
                    continue
                assert "setenforce" not in stripped, f"FORBIDDEN setenforce command in Recovery update-binary: {stripped}"

    print("  [PASS] KSU & Recovery ZIP contents, LiteRW helper & SELinux Enforcing=1 invariants verified!")


def test_device_features_xml() -> None:
    print("[4/4] Verifying sweet_features.xml schema & sweet/sweetin invariants...")
    import xml.etree.ElementTree as ET
    xml_path = ROOT / "files" / "device_features" / "sweet_features.xml"
    assert xml_path.is_file(), f"Missing {xml_path}"
    root = ET.parse(xml_path).getroot()
    bools = {elem.attrib["name"]: elem.text.strip().lower() for elem in root.findall("bool")}
    for must_true in (
        "is_xiaomi_device",
        "support_camera_4k_60fps",
        "support_camera_4k60",
        "support_camera_video_120fps",
        "support_camera_video_240fps",
        "support_camera_ai_scene",
        "support_portrait_beauty",
        "support_camera_ultra_wide",
        "support_camera_macro_mode",
        "support_camera_document_mode",
        "support_camera_vlog",
        "support_camera_short_video",
        "support_ultra_pixel_photography",
    ):
        assert bools.get(must_true) == "true", f"Expected {must_true}=true in sweet_features.xml"
    for must_false in ("is_support_sat_zoom", "support_mivi2", "support_document_mode2", "support_dynamic_feature"):
        assert bools.get(must_false) == "false", f"Expected {must_false}=false in sweet_features.xml"
    ints = {elem.attrib["name"]: int(elem.text.strip()) for elem in root.findall("integer")}
    assert ints.get("camera_aux_count") == 6, f"Expected camera_aux_count=6 in sweet_features.xml, got {ints.get('camera_aux_count')}"
    print("  [PASS] sweet_features.xml parsed cleanly with all sweet/sweetin invariants verified!")


def test_axml_patch_roundtrip() -> None:
    print("[5/5] Verifying binary AXML versionCode reader & patcher round-trip...")
    import struct
    sys.path.insert(0, str(SCRIPTS_DIR))
    import axml_patch

    # Synthesize minimal valid UTF-8 binary AXML containing <manifest android:versionCode="64000">
    strings = ["http://schemas.android.com/apk/res/android", "manifest", "versionCode"]
    encoded_strings = bytearray()
    offsets = []
    for st in strings:
        offsets.append(len(encoded_strings))
        b = st.encode("utf-8")
        encoded_strings.append(len(st))
        encoded_strings.append(len(b))
        encoded_strings.extend(b)
        encoded_strings.append(0)
    while len(encoded_strings) % 4 != 0:
        encoded_strings.append(0)

    sp_header_size = 28
    sp_strings_start = sp_header_size + 4 * len(strings)
    sp_chunk_size = sp_strings_start + len(encoded_strings)
    sp_chunk = struct.pack(
        "<HHIIIIII",
        0x0001,            # RES_STRING_POOL_TYPE
        sp_header_size,
        sp_chunk_size,
        len(strings),
        0,                 # styleCount
        1 << 8,            # UTF8_FLAG
        sp_strings_start,
        0,                 # stylesStart
    ) + struct.pack(f"<{len(offsets)}I", *offsets) + bytes(encoded_strings)

    # StartElement chunk (0x0102) for <manifest android:versionCode="64000">
    # Header: 16 bytes (type, hsz, csz, lineNo, comment)
    # Ext: 20 bytes (ns, name, attrStart=20, attrSize=20, attrCount=1, idIdx, classIdx, styleIdx)
    # Attr: 20 bytes (ns=0, name=2, rawValue=0xFFFFFFFF, typedValSize=8, res0=0, dataType=0x10, data=64000)
    elem_chunk_size = 16 + 20 + 20
    elem_chunk = (
        struct.pack("<HHIII", 0x0102, 16, elem_chunk_size, 1, 0xFFFFFFFF)
        + struct.pack("<IIHHHHHH", 0xFFFFFFFF, 1, 20, 20, 1, 0, 0, 0)
        + struct.pack("<IIIHBBI", 0, 2, 0xFFFFFFFF, 8, 0, 0x10, 64000)
    )

    total_size = 8 + len(sp_chunk) + len(elem_chunk)
    axml = bytearray(struct.pack("<HHI", 0x0003, 8, total_size) + sp_chunk + elem_chunk)

    assert axml_patch.read_version_code(axml) == 64000, "Failed to read initial AXML versionCode!"
    assert axml_patch.patch(axml, 0), "Auto +1 AXML patch returned False!"
    assert axml_patch.read_version_code(axml) == 64001, "Auto +1 AXML patch did not increment 64000 -> 64001!"
    assert axml_patch.patch(axml, 70005), "Explicit AXML patch returned False!"
    assert axml_patch.read_version_code(axml) == 70005, "Explicit AXML patch did not set 70005!"
    print("  [PASS] Binary AXML versionCode auto-bump (+1) and explicit override verified!")


def main() -> int:
    test_unobfuscated_suite()
    test_r8_obfuscated_suite()
    test_ksu_and_recovery_packages()
    test_device_features_xml()
    test_axml_patch_roundtrip()
    print("\n=== ALL STARLIGHT LEICA v6.4 VERIFICATION CHECKS PASSED ===")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
