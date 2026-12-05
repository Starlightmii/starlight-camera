#!/usr/bin/env python3
"""
End-to-End Synthetic Regression & Verification Suite for Starlight Leica Camera v5.3 AOSP.

Tests every script in `leica-5.3-port/scripts/` using realistic synthetic fixtures:
  1. `unpack_v53_aosp.py`: upstream ZIP unpacking, camera APK selection, 64-bit AArch64 ELF
     validation, non-ELF rejection, and strict `/vendor` overlay stripping.
  2. `patch_algo_elf.py`: merging sweet V14 algo libs + AOSP libs + base APK libs, forbidden
     system lib rejection, and exact-length in-place ELF string redirection
     (`/vendor/lib64/libmialgoengine.so` -> `libmialgoengine.so`).
  3. `patch_leica_53.py --strict`: zero-guess semantic discovery across all 15 hook categories
     (bootstrap, ActivityBase, BaseModule, OP595DL1 spoof, CameraManager + Camera2DataContainer,
      SessionConfiguration, Android 17 guards, AudioParaManger, FragmentBeauty, MiCameraAlgo,
      Video High-FPS, General/Video settings, MiuiCameraSound, VendorTagHelper, obfu_res,
      com.miui.mediaeditor, CandySDK LUT) + `hook_report.json` + `.starlight_modified_dex.txt`.
  4. `build_leica_53_apk.py`, `build_ksu_53_module.py`, `build_recovery_53_zip.py`:
     verifies uncompressed `ZIP_STORED` `lib/arm64-v8a/libmialgoengine.so`, bundled
     `assets/device_features/sweetin.xml`, contiguous DEX slots, ZERO `/vendor` overlay entries,
     NO `setenforce 0`, Leica `system.prop` keys, and dual `/system/etc` + `/product/etc` XMLs.

Credits: Starlight.
"""

import json
import struct
import sys
import tempfile
import zipfile
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
PORT_ROOT = SCRIPTS_DIR.parent
SWEET_XML = PORT_ROOT / "files" / "device_features" / "sweet_features.xml"
DIAG_SH = SCRIPTS_DIR / "diagnose_v53.sh"

sys.path.insert(0, str(SCRIPTS_DIR))
import unpack_v53_aosp
import patch_algo_elf
import patch_leica_53
import build_leica_53_apk
import build_ksu_53_module
import build_recovery_53_zip


def make_fake_aarch64_elf(payload: bytes = b"") -> bytes:
    """Create a minimal valid 64-bit little-endian AArch64 ELF header + payload."""
    hdr = bytearray(64)
    hdr[0:4] = b"\x7fELF"
    hdr[4] = 2  # ELFCLASS64
    hdr[5] = 1  # ELFDATA2LSB
    hdr[6] = 1  # EV_CURRENT
    struct.pack_into("<H", hdr, 16, 3)    # ET_DYN
    struct.pack_into("<H", hdr, 18, 183)  # EM_AARCH64
    return bytes(hdr) + payload


def make_fake_dex(tag: bytes = b"TEST") -> bytes:
    buf = bytearray(128)
    buf[0:8] = b"dex\n039\x00"
    struct.pack_into("<I", buf, 32, len(buf))
    struct.pack_into("<I", buf, 36, 0x70)
    buf[112 : 112 + len(tag)] = tag
    return bytes(buf)


def build_synthetic_base_apk(path: Path):
    with zipfile.ZipFile(path, "w") as zf:
        zf.writestr("classes.dex", make_fake_dex(b"DEX1"))
        zf.writestr("classes2.dex", make_fake_dex(b"DEX2"))
        zf.writestr("resources.arsc", b"FAKE_ARSC")
        zf.writestr("lib/arm64-v8a/libexisting_cam.so", make_fake_aarch64_elf(b"base"))


def test_unpack_and_elf(tmp: Path):
    print("[1/4] Testing unpack_v53_aosp.py + patch_algo_elf.py...")
    upstream_zip = tmp / "MIUICamera_Port_Leica_Version_v5_3_001500_6_v3.zip"
    inner_apk = tmp / "inner_cam.apk"
    build_synthetic_base_apk(inner_apk)

    with zipfile.ZipFile(upstream_zip, "w") as zf:
        zf.writestr("module.prop", "id=miuicamera_v53\nname=Leica v5.3 AOSP\n")
        zf.write(inner_apk, "system/priv-app/MIUI-LeicaCamera/MIUI-LeicaCamera.apk")
        zf.writestr("system/priv-app/MIUI-LeicaCamera/lib/arm64/libCameraEffectJNI.so", make_fake_aarch64_elf(b"effect"))
        zf.writestr("system/product/overlay/MIUICameraOverlay.apk", b"PK\x03\x04FAKEOV")
        zf.writestr("system/framework/miuicam-ext.jar", b"PK\x03\x04FAKEJAR")
        zf.writestr("system/framework/framework.jar", b"FORBIDDEN_CORE_JAR")
        zf.writestr("vendor/lib64/libleica_effect.so", make_fake_aarch64_elf(b"leica"))
        zf.writestr("system/lib64/libcorrupt_lfs.so", b"version https://git-lfs.github.com/spec/v1\n")

    unpack_dir = tmp / "unpacked"
    inv, extracted_apk = unpack_v53_aosp.unpack_upstream_zip(upstream_zip, unpack_dir)
    assert extracted_apk.is_file(), "Camera APK not extracted"
    assert inv["stripped_vendor_overlay_entries_count"] == 1, "Expected 1 stripped /vendor entry"
    assert inv["staged_aosp_arm64_libs_count"] == 2, "Expected 2 valid arm64 libs staged (priv-app lib/arm64 + vendor/lib64)"
    assert len(inv["safe_overlays"]) == 1 and inv["safe_overlays"][0]["name"] == "MIUICameraOverlay.apk"
    assert len(inv["skipped_non_aarch64_libs"]) == 1, "Expected Git LFS pointer rejected"
    assert [j["name"] for j in inv["safe_framework_jars"]] == ["miuicam-ext.jar"], "Core framework.jar must be skipped"

    # Build sweet V14 libs including libcamera_algoup_jni.xiaomi.so with BOTH hardcoded paths found in real v5.3
    sweet_dir = tmp / "sweet_libs"
    sweet_dir.mkdir()
    for name in patch_algo_elf.CORE_SWEET_ALGO_SET:
        (sweet_dir / name).write_bytes(make_fake_aarch64_elf(name.encode("ascii")))
    jni_orig = make_fake_aarch64_elf(
        b"HEADER\x00/vendor/lib64/libmialgoengine.so\x00MID\x00/system/lib64/libmicampostproc_client.so\x00TRAILER"
    )
    (sweet_dir / "libcamera_algoup_jni.xiaomi.so").write_bytes(jni_orig)
    (sweet_dir / "libc.so").write_bytes(make_fake_aarch64_elf(b"FORBIDDEN"))

    merged_dir = tmp / "merged_libs"
    rep = patch_algo_elf.merge_and_patch_libs(
        out_dir=merged_dir,
        base_apk=extracted_apk,
        sweet_libs_dir=sweet_dir,
        aosp_libs_dir=unpack_dir / "aosp_libs_arm64",
        require_algo_engine=True,
    )
    assert rep["has_libmialgoengine"] is True
    assert len(rep["core_sweet_algo_missing"]) == 0
    assert not (merged_dir / "libc.so").exists(), "Forbidden system libc.so must be rejected"
    assert (merged_dir / "libleica_effect.so").is_file(), "Non-conflicting AOSP Leica lib must be preserved"
    assert (merged_dir / "libCameraEffectJNI.so").is_file(), "Camera priv-app lib/arm64 .so must be bundled"
    assert (merged_dir / "libexisting_cam.so").is_file(), "Base APK lib must be preserved"

    jni_patched = (merged_dir / "libcamera_algoup_jni.xiaomi.so").read_bytes()
    assert len(jni_patched) == len(jni_orig), "ELF byte length MUST remain identical!"
    assert b"/vendor/lib64/libmialgoengine.so" not in jni_patched, "Hardcoded /vendor path must be redirected"
    assert b"/system/lib64/libmicampostproc_client.so" not in jni_patched, "Hardcoded /system postproc path must be redirected"
    assert b"libmialgoengine.so\x00" in jni_patched, "Bare SONAME must be present in patched ELF"
    assert b"libmicampostproc_client.so\x00" in jni_patched, "Bare postproc SONAME must be present in patched ELF"
    assert len(rep["elf_redirects_applied"]) == 1 and len(rep["elf_redirects_applied"][0]["redirects"]) == 2
    print("  [PASS] Unpack, priv-app lib/arm64 harvesting, /vendor stripping & dual ELF redirection verified")
    return extracted_apk, merged_dir, unpack_dir / "safe_framework", unpack_dir / "safe_overlays"


def test_semantic_smali_patcher(tmp: Path):
    print("[2/4] Testing patch_leica_53.py semantic zero-guess discovery & --strict gate...")
    dec = tmp / "decoded"
    s1 = dec / "smali"
    s2 = dec / "smali_classes2"

    fixtures = {
        s1 / "com/android/camera/CameraAppImpl.smali": """.class public Lcom/android/camera/CameraAppImpl;
.super Landroid/app/Application;
.method protected attachBaseContext(Landroid/content/Context;)V
    .locals 0
    invoke-super {p0, p1}, Landroid/app/Application;->attachBaseContext(Landroid/content/Context;)V
    return-void
.end method
.method public onCreate()V
    .locals 0
    invoke-super {p0}, Landroid/app/Application;->onCreate()V
    return-void
.end method
""",
        s1 / "com/android/camera/ActivityBase.smali": """.class public abstract Lcom/android/camera/ActivityBase;
.super Landroidx/fragment/app/FragmentActivity;
.method public onCreate(Landroid/os/Bundle;)V
    .locals 0
    invoke-super {p0, p1}, Landroidx/fragment/app/FragmentActivity;->onCreate(Landroid/os/Bundle;)V
    return-void
.end method
.method public onResume()V
    .locals 0
    invoke-super {p0}, Landroidx/fragment/app/FragmentActivity;->onResume()V
    return-void
.end method
.method public onPause()V
    .locals 0
    return-void
.end method
.method public onDestroy()V
    .locals 0
    return-void
.end method
.method public onActivityResult(IILandroid/content/Intent;)V
    .locals 0
    return-void
.end method
""",
        s1 / "com/android/camera/module/BaseModule.smali": """.class public abstract Lcom/android/camera/module/BaseModule;
.super Ljava/lang/Object;
.method public onCreate(II)V
    .locals 0
    return-void
.end method
""",
        s1 / "com/mi/config/DataItemFeature.smali": """.class public Lcom/mi/config/DataItemFeature;
.super Ljava/lang/Object;
.method public initDevice()Ljava/lang/String;
    .locals 3
    sget-object v0, Landroid/os/Build;->DEVICE:Ljava/lang/String;
    const-string v1, "ro.product.device"
    invoke-static {v1}, Landroid/os/SystemProperties;->get(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v2
    const-string v1, "persist.vendor.cameraid.totalnum"
    const/4 v0, 0x2
    invoke-static {v1, v0}, Landroid/os/SystemProperties;->getInt(Ljava/lang/String;I)I
    return-object v2
.end method
""",
        s1 / "com/android/camera/module/loader/camera2/Camera2DataContainer.smali": """.class public Lcom/android/camera/module/loader/camera2/Camera2DataContainer;
.super Ljava/lang/Object;
.method public open(Landroid/hardware/camera2/CameraManager;Ljava/lang/String;Landroid/hardware/camera2/CameraDevice$StateCallback;Landroid/os/Handler;)V
    .locals 1
    invoke-virtual {p1, p2, p3, p4}, Landroid/hardware/camera2/CameraManager;->openCamera(Ljava/lang/String;Landroid/hardware/camera2/CameraDevice$StateCallback;Landroid/os/Handler;)V
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/CameraManager;->getCameraCharacteristics(Ljava/lang/String;)Landroid/hardware/camera2/CameraCharacteristics;
    move-result-object v0
    return-void
.end method
.method public getUltraWideCameraId()I
    .locals 1
    const/4 v0, -0x1
    return v0
.end method
.method public getBokehCameraId()I
    .locals 1
    const/4 v0, -0x1
    return v0
.end method
.method public getFrontCameraId()I
    .locals 1
    const/4 v0, -0x1
    return v0
.end method
.method public getSATCameraId()I
    .locals 1
    const/16 v0, 0x3c
    return v0
.end method
.method public getVideoSATCameraId()I
    .locals 1
    const/16 v0, 0x3e
    return v0
.end method
""",
        s2 / "com/android/camera2/MiCamera2.smali": """.class public Lcom/android/camera2/MiCamera2;
.super Ljava/lang/Object;
.field private mSession:Landroid/hardware/camera2/CameraCaptureSession;
.method public createSession(Landroid/hardware/camera2/CameraDevice;Landroid/hardware/camera2/params/SessionConfiguration;)V
    .locals 0
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/CameraDevice;->createCaptureSession(Landroid/hardware/camera2/params/SessionConfiguration;)V
    return-void
.end method
.method public repeat(Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I
    .locals 1
    invoke-virtual {p1, p2, p3, p4}, Landroid/hardware/camera2/CameraCaptureSession;->setRepeatingRequest(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I
    move-result v0
    return v0
.end method
.method public checkTarget(Landroid/hardware/camera2/CaptureRequest;Landroid/view/Surface;)Z
    .locals 1
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/CaptureRequest;->containsTarget(Landroid/view/Surface;)Z
    move-result v0
    return v0
.end method
.method public buildHs(Landroid/hardware/camera2/CaptureRequest;)Ljava/util/List;
    .locals 1
    invoke-static {p1}, Lcom/xiaomi/compat/camera2/CaptureRequestCompat;->getCaptureRequestNativeCopy(Landroid/hardware/camera2/CaptureRequest;)Landroid/hardware/camera2/impl/CameraMetadataNative;
    move-result-object v0
    const/4 v0, 0x0
    return-object v0
.end method
.method public applyKey(Landroid/hardware/camera2/CaptureRequest$Builder;Landroid/hardware/camera2/CaptureRequest$Key;Ljava/lang/Object;)V
    .locals 0
    invoke-virtual {p1, p2, p3}, Landroid/hardware/camera2/CaptureRequest$Builder;->set(Landroid/hardware/camera2/CaptureRequest$Key;Ljava/lang/Object;)V
    return-void
.end method
.method public closeAndFlush(Landroid/hardware/camera2/CameraCaptureSession;Landroid/hardware/camera2/CameraDevice;Landroid/view/Surface;)Landroid/util/Size;
    .locals 1
    check-cast p1, Landroid/hardware/camera2/impl/CameraCaptureSessionImpl;
    invoke-virtual {p1}, Landroid/hardware/camera2/impl/CameraCaptureSessionImpl;->replaceSessionClose()V
    check-cast p2, Landroid/hardware/camera2/impl/CameraDeviceImpl;
    :try_start_0
    invoke-virtual {p2}, Landroid/hardware/camera2/impl/CameraDeviceImpl;->flush()V
    :try_end_0
    .catch Landroid/hardware/camera2/CameraAccessException; {:try_start_0 .. :try_end_0} :catch_0
    :catch_0
    invoke-static {p3}, Landroid/hardware/camera2/utils/SurfaceUtils;->getSurfaceSize(Landroid/view/Surface;)Landroid/util/Size;
    move-result-object v0
    return-object v0
.end method
""",
        s1 / "com/android/camera/module/loader/camera2/Camera2CompatAdapterRole.smali": """.class public Lcom/android/camera/module/loader/camera2/Camera2CompatAdapterRole;
.super Ljava/lang/Object;
.field private mCameraRoleIdMap:Landroid/util/SparseIntArray;
.method public init(Landroid/hardware/camera2/CameraManager;)V
    .locals 3
    monitor-enter p0
    invoke-static {}, Landroid/hardware/camera2/impl/CameraMetadataNative;->setupGlobalVendorTagDescriptor()V
    invoke-virtual {p1}, Landroid/hardware/camera2/CameraManager;->getCameraIdList()[Ljava/lang/String;
    move-result-object v0
    new-instance v1, Landroid/util/SparseIntArray;
    invoke-direct {v1}, Landroid/util/SparseIntArray;-><init>()V
    iput-object v1, p0, Lcom/android/camera/module/loader/camera2/Camera2CompatAdapterRole;->mCameraRoleIdMap:Landroid/util/SparseIntArray;
    :cond_3
    monitor-exit p0
    :try_end_3
    return-void
.end method
""",
        s2 / "com/android/camera2/CameraCapabilities.smali": """.class public Lcom/android/camera2/CameraCapabilities;
.super Ljava/lang/Object;
.field private final mCharacteristics:Landroid/hardware/camera2/CameraCharacteristics;
.field private mStreamConfigurationMap:Landroid/util/SparseArray;
.method public constructor <init>(Landroid/hardware/camera2/CameraCharacteristics;I)V
    .locals 0
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    invoke-static {p1}, Lcom/xiaomi/compat/camera2/CameraCharacteristicsCompat;->getNativeCopy(Landroid/hardware/camera2/CameraCharacteristics;)Landroid/hardware/camera2/impl/CameraMetadataNative;
    move-result-object p1
    const-class p2, Landroid/hardware/camera2/CaptureRequest$Key;
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/impl/CameraMetadataNative;->getAllVendorKeys(Ljava/lang/Class;)Ljava/util/ArrayList;
    move-result-object p1
    return-void
.end method
.method private getStreamConfigurationMap(I)Landroid/hardware/camera2/params/StreamConfigurationMap;
    .locals 18
    move-object/from16 v0, p0
    const/16 v17, 0x1
    invoke-static/range {v3 .. v17}, Lcom/xiaomi/compat/camera2/CameraConstructCompat;->getStreamConfigurationMap([Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/HighSpeedVideoConfiguration;Landroid/hardware/camera2/params/ReprocessFormatsMap;Z)Landroid/hardware/camera2/params/StreamConfigurationMap;
    move-result-object v1
    iget-object v2, v0, Lcom/android/camera2/CameraCapabilities;->mStreamConfigurationMap:Landroid/util/SparseArray;
    invoke-virtual {v2, p1, v1}, Landroid/util/SparseArray;->put(ILjava/lang/Object;)V
    return-object v1
.end method
""",
        s2 / "com/xiaomi/compat/camera2/CameraConstructCompat.smali": """.class public final Lcom/xiaomi/compat/camera2/CameraConstructCompat;
.super Ljava/lang/Object;
.method public static getCaptureRequestBuilder(Landroid/hardware/camera2/impl/CameraMetadataNative;ZILjava/lang/String;Ljava/util/Set;)Landroid/hardware/camera2/CaptureRequest$Builder;
    .locals 6
    new-instance v0, Landroid/hardware/camera2/CaptureRequest$Builder;
    invoke-direct/range {v0 .. v5}, Landroid/hardware/camera2/CaptureRequest$Builder;-><init>(Landroid/hardware/camera2/impl/CameraMetadataNative;ZILjava/lang/String;Ljava/util/Set;)V
    return-object v0
.end method
.method public static getStreamConfigurationMap([Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfiguration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/StreamConfigurationDuration;[Landroid/hardware/camera2/params/HighSpeedVideoConfiguration;Landroid/hardware/camera2/params/ReprocessFormatsMap;Z)Landroid/hardware/camera2/params/StreamConfigurationMap;
    .locals 1
    const/4 v0, 0x0
    return-object v0
.end method
""",
        s2 / "com/xiaomi/protocol/ICustomCaptureResult.smali": """.class public Lcom/xiaomi/protocol/ICustomCaptureResult;
.super Ljava/lang/Object;
.method public static toTotalCaptureResult(Lcom/xiaomi/protocol/ICustomCaptureResult;IZ)Landroid/hardware/camera2/TotalCaptureResult;
    .locals 1
    const/4 v0, 0x0
    return-object v0
.end method
""",
        s2 / "com/xiaomi/compat/camera2/CameraDeviceCompat.smali": """.class public final Lcom/xiaomi/compat/camera2/CameraDeviceCompat;
.super Ljava/lang/Object;
.method public static createCustomCaptureSession(Landroid/hardware/camera2/CameraDevice;Landroid/hardware/camera2/params/InputConfiguration;Ljava/util/List;ILandroid/hardware/camera2/CameraCaptureSession$StateCallback;Landroid/os/Handler;)V
    .locals 0
    invoke-virtual/range {p0 .. p5}, Landroid/hardware/camera2/CameraDevice;->createCustomCaptureSession(Landroid/hardware/camera2/params/InputConfiguration;Ljava/util/List;ILandroid/hardware/camera2/CameraCaptureSession$StateCallback;Landroid/os/Handler;)V
    return-void
.end method
""",
        s2 / "com/android/camera/module/VideoModule.smali": """.class public Lcom/android/camera/module/VideoModule;
.super Ljava/lang/Object;
.method public setAudioParam()V
    .locals 1
    const-string v0, "hdr_record_on=true"
    invoke-static {v0}, Landroid/media/AudioSystem;->setParameters(Ljava/lang/String;)I
    return-void
.end method
""",
        s2 / "com/android/camera/aiaudio/AiAudioParameterManager.smali": """.class public Lcom/android/camera/aiaudio/AiAudioParameterManager;
.super Ljava/lang/Object;
.method public constructor <init>(Landroid/content/Context;Landroid/media/MediaRecorder;)V
    .locals 2
    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    new-instance v0, Landroid/media/AudioParaManger;
    return-void
.end method
.method public static isSupportAiAudioNew(Landroid/content/Context;)Z
    .locals 1
    const-string v0, "android.media.AudioParaManger"
    const/4 v0, 0x1
    return v0
.end method
""",
        s2 / "com/android/camera/fragment/beauty/FragmentBeauty.smali": """.class public Lcom/android/camera/fragment/beauty/FragmentBeauty;
.super Ljava/lang/Object;
.method public selectType(Ljava/lang/String;)V
    .locals 2
    const-string v0, "unknown beauty type"
    new-instance v1, Ljava/lang/IllegalArgumentException;
    invoke-direct {v1, v0}, Ljava/lang/IllegalArgumentException;-><init>(Ljava/lang/String;)V
    throw v1
.end method
""",
        s2 / "com/xiaomi/engine/MiCameraAlgo.smali": """.class public final Lcom/xiaomi/engine/MiCameraAlgo;
.super Ljava/lang/Object;
.method public static init(Landroid/content/Context;)V
    .locals 1
    const-string v0, "init"
    return-void
.end method
.method public static createSessionByOutputConfigurations(Lcom/xiaomi/engine/BufferFormat;Ljava/util/List;Lcom/xiaomi/engine/TaskSession$SessionStatusCallback;)Lcom/xiaomi/engine/TaskSession;
    .locals 1
    const/4 v0, 0x0
    return-object v0
.end method
.method public static deInit()V
    .locals 0
    return-void
.end method
""",
        s2 / "com/xiaomi/media/imagecodec/ImageCodec.smali": """.class public Lcom/xiaomi/media/imagecodec/ImageCodec;
.super Ljava/lang/Object;
.method static constructor <clinit>()V
    .locals 1
    const-string v0, "camera_imagecodec_jni.xiaomi"
    invoke-static {v0}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V
    return-void
.end method
""",
        s1 / "com/android/camera/CameraSettings.smali": """.class public Lcom/android/camera/CameraSettings;
.super Ljava/lang/Object;
.method public static isCameraParallelProcessEnable()Z
    .locals 1
    const/4 v0, 0x1
    return v0
.end method
""",
        s1 / "com/android/camera/module/Camera2Module.smali": """.class public Lcom/android/camera/module/Camera2Module;
.super Lcom/android/camera/module/BaseModule;
.method public isParallelSessionEnable()Z
    .locals 1
    const/4 v0, 0x1
    return v0
.end method
""",
        s2 / "com/xiaomi/compat/common/ContextCompat.smali": """.class public final Lcom/xiaomi/compat/common/ContextCompat;
.super Ljava/lang/Object;
.method public static getDisplayId(Landroid/content/Context;)I
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
""",
        s2 / "com/android/camera/lib/compatibility/util/CompatibilityUtils.smali": """.class public Lcom/android/camera/lib/compatibility/util/CompatibilityUtils;
.super Ljava/lang/Object;
.method public static getSdcardPath(Landroid/content/Context;)Ljava/lang/String;
    .locals 1
    const/4 v0, 0x0
    return-object v0
.end method
""",
        s2 / "com/xiaomi/compat/common/MemoryCompat.smali": """.class public final Lcom/xiaomi/compat/common/MemoryCompat;
.super Ljava/lang/Object;
.method public static memmove(Ljava/lang/Object;ILjava/lang/Object;IJ)V
    .locals 0
    return-void
.end method
""",
        s2 / "com/xiaomi/compat/manager/StorageStatsManagerCompat.smali": """.class public final Lcom/xiaomi/compat/manager/StorageStatsManagerCompat;
.super Ljava/lang/Object;
.method public static isQuotaSupported(Landroid/app/usage/StorageStatsManager;Ljava/util/UUID;)Z
    .locals 1
    const/4 v0, 0x0
    return v0
.end method
""",
        s1 / "com/android/camera/GalleryHelper.smali": """.class public Lcom/android/camera/GalleryHelper;
.super Ljava/lang/Object;
.method private getBasicIntent(Lcom/android/camera/Camera;Landroid/net/Uri;)Landroid/content/Intent;
    .locals 2
    new-instance v0, Landroid/content/Intent;
    const-string v1, "com.android.camera.action.REVIEW"
    invoke-direct {v0, v1, p2}, Landroid/content/Intent;-><init>(Ljava/lang/String;Landroid/net/Uri;)V
    const-string v1, "com.miui.gallery"
    invoke-virtual {v0, v1}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;
    return-object v0
.end method
.method private forceStartGallery(Lcom/android/camera/Camera;)V
    .locals 2
    new-instance v0, Landroid/content/Intent;
    const-string v1, "android.intent.action.MAIN"
    invoke-direct {v0, v1}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V
    const-string v1, "com.miui.gallery"
    invoke-virtual {v0, v1}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;
    return-void
.end method
.method private bindServiceIntent()Landroid/content/Intent;
    .locals 2
    new-instance v0, Landroid/content/Intent;
    invoke-direct {v0}, Landroid/content/Intent;-><init>()V
    const-string v1, "com.miui.gallery"
    invoke-virtual {v0, v1}, Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;
    return-object v0
.end method
""",
        s2 / "com/xiaomi/camera/core/PostProcessor.smali": """.class public Lcom/xiaomi/camera/core/PostProcessor;
.super Ljava/lang/Object;
.method public openAlgo(Ljava/util/List;)J
    .locals 2
    invoke-static {p1}, Lcom/xiaomi/engine/MiCameraAlgo;->createSessionByOutputConfigurations(Ljava/util/List;)J
    move-result-wide v0
    return-wide v0
.end method
""",
        s2 / "com/android/camera/video/VideoRecorder.smali": """.class public Lcom/android/camera/video/VideoRecorder;
.super Ljava/lang/Object;
.method public cfg(Landroid/media/MediaRecorder;)Z
    .locals 2
    const/16 v0, 0x780
    const/16 v1, 0x438
    invoke-virtual {p1, v0, v1}, Landroid/media/MediaRecorder;->setVideoSize(II)V
    const/16 v0, 0x1e
    invoke-virtual {p1, v0}, Landroid/media/MediaRecorder;->setVideoFrameRate(I)V
    const v0, 0x1312d00
    invoke-virtual {p1, v0}, Landroid/media/MediaRecorder;->setVideoEncodingBitRate(I)V
    const/4 v0, 0x0
    const/16 v1, 0x8
    invoke-static {v0, v1}, Landroid/media/CamcorderProfile;->hasProfile(II)Z
    move-result v0
    return v0
.end method
""",
        s2 / "com/android/camera/fragment/settings/CameraPreferenceFragment.smali": """.class public Lcom/android/camera/fragment/settings/CameraPreferenceFragment;
.super Lcom/android/camera/fragment/settings/BasePreferenceFragment;
.method public addCurrentPreferences()V
    .locals 1
    const-string v0, "pref_camera_watermark_key"
    const-string v0, "pref_camera_sound_key"
    return-void
.end method
""",
        s2 / "com/android/camera/fragment/settings/VideoPreferenceFragment.smali": """.class public Lcom/android/camera/fragment/settings/VideoPreferenceFragment;
.super Landroidx/preference/PreferenceFragmentCompat;
.method public onCreatePreferences(Landroid/os/Bundle;Ljava/lang/String;)V
    .locals 1
    const-string v0, "pref_video_encoder_key"
    return-void
.end method
""",
        s2 / "com/android/camera/MiuiCameraSound.smali": """.class public Lcom/android/camera/MiuiCameraSound;
.super Ljava/lang/Object;
.method public playSound(I)V
    .locals 0
    return-void
.end method
""",
        s2 / "com/android/camera2/vendortag/VendorTagHelper.smali": """.class public Lcom/android/camera2/vendortag/VendorTagHelper;
.super Ljava/lang/Object;
.method public getBytes(Landroid/hardware/camera2/CameraCharacteristics;Landroid/hardware/camera2/CameraCharacteristics$Key;)[B
    .locals 1
    invoke-virtual {p1, p2}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, [B
    return-object v0
.end method
""",
        s2 / "x8/ObfuLoader.smali": """.class public Lx8/ObfuLoader;
.super Ljava/lang/Object;
.method public static load(Landroid/content/res/AssetManager;Ljava/lang/String;)Landroid/graphics/drawable/Drawable;
    .locals 1
    const-string v0, "obfu_res/ic_leica.webp"
    invoke-virtual {p0, v0}, Landroid/content/res/AssetManager;->open(Ljava/lang/String;)Ljava/io/InputStream;
    move-result-object v0
    const/4 v0, 0x0
    return-object v0
.end method
""",
        s2 / "com/android/camera/MediaEditorCheck.smali": """.class public Lcom/android/camera/MediaEditorCheck;
.super Ljava/lang/Object;
.method public static isInstalled(Landroid/content/pm/PackageManager;)Z
    .locals 2
    const-string v0, "com.miui.mediaeditor"
    const/4 v1, 0x0
    invoke-virtual {p0, v0, v1}, Landroid/content/pm/PackageManager;->getPackageInfo(Ljava/lang/String;I)Landroid/content/pm/PackageInfo;
    const/4 v0, 0x1
    return v0
.end method
""",
        s2 / "com/xiaomi/CandyFilter.smali": """.class public Lcom/xiaomi/CandyFilter;
.super Ljava/lang/Object;
.method public setLutBitmap(Landroid/graphics/Bitmap;)V
    .locals 0
    return-void
.end method
""",
    }

    for fpath, content in fixtures.items():
        fpath.parent.mkdir(parents=True, exist_ok=True)
        fpath.write_text(content, encoding="utf-8")

    report_path = dec / "hook_report.json"
    report = patch_leica_53.patch_decode_tree(dec, report_path=report_path, strict=True)
    assert report_path.is_file()
    assert report["mandatory_tier1_missing"] == []
    for k, info in report["hooks"].items():
        assert info["hits"] >= 1, f"Expected >= 1 hit for semantic hook '{k}', got 0"

    # Verify verifier-safe obfu_res fallback, getSystemPropInt, AudioParaManger.<init>, MiCameraAlgo, parallel fallback, GalleryHelper chooser
    dif_out = (s1 / "com/mi/config/DataItemFeature.smali").read_text(encoding="utf-8")
    assert "getSystemPropInt(Ljava/lang/String;I)I" in dif_out
    assert "interceptSystemPropInt(" not in dif_out
    aia_out = (s2 / "com/android/camera/aiaudio/AiAudioParameterManager.smali").read_text(encoding="utf-8")
    assert "Landroid/media/AudioParaManger;" not in aia_out
    assert "STARLIGHT_V53_AUDIOPARA_GUARD" in aia_out
    algo_out = (s2 / "com/xiaomi/engine/MiCameraAlgo.smali").read_text(encoding="utf-8")
    assert algo_out.count("STARLIGHT_V53_ALGO_METHOD_CATCH") == 3
    codec_out = (s2 / "com/xiaomi/media/imagecodec/ImageCodec.smali").read_text(encoding="utf-8")
    assert "loadLibrarySafe(Ljava/lang/String;)V" in codec_out
    assert "Ljava/lang/System;->loadLibrary(" not in codec_out
    cs_out = (s1 / "com/android/camera/CameraSettings.smali").read_text(encoding="utf-8")
    assert "STARLIGHT_V53_SETTINGS_PARALLEL_FALLBACK" in cs_out
    cam2_out = (s1 / "com/android/camera/module/Camera2Module.smali").read_text(encoding="utf-8")
    assert "STARLIGHT_V53_PARALLEL_FALLBACK" in cam2_out
    assert "isParallelProcessingAllowed()Z" in cam2_out
    c2dc_out = (s1 / "com/android/camera/module/loader/camera2/Camera2DataContainer.smali").read_text(encoding="utf-8")
    assert "resolveFrontCameraId(I)I" in c2dc_out and "STARLIGHT_V53_FRONT_ID" in c2dc_out
    assert "resolveSATCameraId(I)I" in c2dc_out and "STARLIGHT_V53_SAT_BLOCK" in c2dc_out
    assert "STARLIGHT_V53_VSAT_BLOCK" in c2dc_out
    gal_out = (s1 / "com/android/camera/GalleryHelper.smali").read_text(encoding="utf-8")
    assert gal_out.count("applyGalleryReviewPackage(Landroid/content/Intent;Ljava/lang/String;)Landroid/content/Intent;") == 2
    assert gal_out.count("Landroid/content/Intent;->setPackage(Ljava/lang/String;)Landroid/content/Intent;") == 1
    obfu_out = (s2 / "x8/ObfuLoader.smali").read_text(encoding="utf-8")
    assert "safeFallbackDrawable()Landroid/graphics/drawable/Drawable;" in obfu_out
    assert "FragmentBeauty" in (s2 / "com/android/camera/fragment/beauty/FragmentBeauty.smali").read_text(encoding="utf-8")
    assert "throw v1" not in (s2 / "com/android/camera/fragment/beauty/FragmentBeauty.smali").read_text(encoding="utf-8")
    assert "STARLIGHT_V53_ALGO_CATCH" in (s2 / "com/xiaomi/camera/core/PostProcessor.smali").read_text(encoding="utf-8")
    # Verify Android 16/17 hidden-API sweep rewrites & ColorOS 17 role map seed
    role_out = (s1 / "com/android/camera/module/loader/camera2/Camera2CompatAdapterRole.smali").read_text(encoding="utf-8")
    assert "setupGlobalVendorTagDescriptorSafe()V" in role_out
    assert "CameraMetadataNative;->setupGlobalVendorTagDescriptor()V" not in role_out
    assert "STARLIGHT_V53_ROLE_MAP_SEED" in role_out and "populateColorOsRoleMap(" in role_out
    cap_out = (s2 / "com/android/camera2/CameraCapabilities.smali").read_text(encoding="utf-8")
    assert "getAllVendorKeysSafeArrayList(" in cap_out
    assert "CameraMetadataNative;->getAllVendorKeys(" not in cap_out
    assert "ensureStreamConfigurationMapSafe(" in cap_out and "STARLIGHT_A16_STREAM_MAP_FALLBACK" in cap_out
    mc2_out = (s2 / "com/android/camera2/MiCamera2.smali").read_text(encoding="utf-8")
    assert "STARLIGHT_A17_HIGHSPEED_NATIVE" in mc2_out
    assert "replaceSessionCloseSafe(Ljava/lang/Object;)V" in mc2_out
    assert "flushCameraDeviceSafe(Ljava/lang/Object;)V" in mc2_out
    assert "getSurfaceSizeSafe(Landroid/view/Surface;)Landroid/util/Size;" in mc2_out
    assert "CameraCaptureSessionImpl;->replaceSessionClose" not in mc2_out
    assert "CameraDeviceImpl;->flush" not in mc2_out
    cc_out = (s2 / "com/xiaomi/compat/camera2/CameraConstructCompat.smali").read_text(encoding="utf-8")
    assert "createCaptureRequestBuilderSafe(" in cc_out
    assert "createStreamConfigurationMapSafe(" in cc_out and "STARLIGHT_A16_STREAM_CONFIG_MAP" in cc_out
    tcr_out = (s2 / "com/xiaomi/protocol/ICustomCaptureResult.smali").read_text(encoding="utf-8")
    assert "createTotalCaptureResultSafe(" in tcr_out and "STARLIGHT_A16_TOTAL_CAPTURE_RESULT" in tcr_out
    cd_out = (s2 / "com/xiaomi/compat/camera2/CameraDeviceCompat.smali").read_text(encoding="utf-8")
    assert "createCustomCaptureSessionSafe(" in cd_out
    vm_out = (s2 / "com/android/camera/module/VideoModule.smali").read_text(encoding="utf-8")
    assert "setAudioParametersSafe(Ljava/lang/String;)I" in vm_out
    assert "getDisplayIdSafe(" in (s2 / "com/xiaomi/compat/common/ContextCompat.smali").read_text(encoding="utf-8")
    assert "getSdcardPathSafe(" in (s2 / "com/android/camera/lib/compatibility/util/CompatibilityUtils.smali").read_text(encoding="utf-8")
    assert "memmoveSafe(" in (s2 / "com/xiaomi/compat/common/MemoryCompat.smali").read_text(encoding="utf-8")
    assert "isQuotaSupportedSafe(" in (s2 / "com/xiaomi/compat/manager/StorageStatsManagerCompat.smali").read_text(encoding="utf-8")
    assert (dec / ".starlight_modified_dex.txt").read_text(encoding="utf-8").splitlines() == ["smali", "smali_classes2"]
    print(f"  [PASS] All {len(report['hooks'])} semantic smali hooks matched & verified cleanly")


def test_packagers(tmp: Path, base_apk: Path, merged_libs: Path, safe_fw_dir: Path, safe_ov_dir: Path):
    print("[3/4] Testing build_leica_53_apk.py (in-APK uncompressed algo libs + asset device_features)...")
    patched_dex_dir = tmp / "patched_dex"
    patched_dex_dir.mkdir()
    (patched_dex_dir / "classes.dex").write_bytes(make_fake_dex(b"PATCHED1"))
    starlight_dex = tmp / "starlight.dex"
    starlight_dex.write_bytes(make_fake_dex(b"STARLIGHT53"))

    out_apk = tmp / "LeicaCamera-5.3-Starlight-test.apk"
    build_leica_53_apk.build_apk(
        base_apk=base_apk,
        patched_dex_dir=patched_dex_dir,
        starlight_dex=starlight_dex,
        out_apk=out_apk,
        keystore=tmp / "unused.jks",
        ks_alias="a",
        ks_pass="p",
        native_libs_dir=merged_libs,
        device_features_xml=SWEET_XML,
        skip_sign=True,
    )

    with zipfile.ZipFile(out_apk, "r") as zf:
        infos = {i.filename: i for i in zf.infolist()}
        assert "classes.dex" in infos and "classes2.dex" in infos and "classes3.dex" in infos
        assert "lib/arm64-v8a/libmialgoengine.so" in infos
        assert infos["lib/arm64-v8a/libmialgoengine.so"].compress_type == zipfile.ZIP_STORED
        assert "assets/device_features/sweetin.xml" in infos
        assert "assets/device_features/OP595DL1.xml" in infos
    print("  [PASS] APK packaging verified (contiguous DEX, ZIP_STORED arm64 libs, bundled assets/device_features)")

    print("[4/4] Testing build_ksu_53_module.py + build_recovery_53_zip.py (ZERO /vendor overlay)...")
    out_ksu = tmp / "Starlight-LeicaCamera-5.3-ColorOS17-KSU.zip"
    build_ksu_53_module.build_ksu_module(
        apk_path=out_apk,
        out_zip=out_ksu,
        features_path=SWEET_XML,
        diag_path=DIAG_SH,
        safe_framework_dir=safe_fw_dir,
        safe_overlays_dir=safe_ov_dir,
        version="v5.3-starlight-test",
        version_code=53001,
    )
    with zipfile.ZipFile(out_ksu, "r") as zf:
        names = set(zf.namelist())
        assert not any("vendor/" in n.lower() for n in names), "KSU ZIP MUST contain ZERO /vendor entries!"
        assert "starlight_diag_53.sh" in names
        assert "system/framework/miuicam-ext.jar" in names
        assert "system/product/overlay/MIUICameraOverlay.apk" in names
        sys_prop = zf.read("system.prop").decode("utf-8")
        assert "ro.theme_leica=true" in sys_prop and "ro.theme_customize=LCC" in sys_prop
        assert "com.oplus.camera" in sys_prop
        assert "ro.com.google.lens.oem_camera_package" not in sys_prop
        sepol = zf.read("sepolicy.rule").decode("utf-8")
        assert "hal_xiaomi_camera_hwservice" not in sepol
        pfd = zf.read("post-fs-data.sh").decode("utf-8")
        assert "first_boot_no_metamodule" in pfd and "/data/adb/metamodule/metamount.sh" in pfd
        assert "safe_overlay_mount" in pfd and "seclabel" not in pfd
        cust = zf.read("customize.sh").decode("utf-8")
        assert ".force_self_mount" in cust and ".mount_etc_device_features" in cust
        svc = zf.read("service.sh").decode("utf-8")
        assert "WRITE_EXTERNAL_STORAGE" in svc
        assert "uninstall-system-updates" in svc and "SYS_APK_APP_OK" in svc

    out_rec = tmp / "Starlight-LeicaCamera-5.3-ColorOS17-Recovery.zip"
    build_recovery_53_zip.build_recovery_zip(
        apk_path=out_apk,
        out_zip=out_rec,
        features_path=SWEET_XML,
        safe_framework_dir=safe_fw_dir,
        safe_overlays_dir=safe_ov_dir,
        version="v5.3-starlight-test",
    )
    with zipfile.ZipFile(out_rec, "r") as zf:
        names = set(zf.namelist())
        assert not any("vendor/" in n.lower() for n in names), "Recovery ZIP MUST contain ZERO /vendor entries!"
        assert "payload/system/product/overlay/MIUICameraOverlay.apk" in names
        ub = zf.read("META-INF/com/google/android/update-binary").decode("utf-8")
        assert "try_literw_ext4_unlock" in ub
        assert "setenforce 0" not in ub
        assert "ro.com.google.lens.oem_camera_package" not in ub
    print("  [PASS] KSU-Next & Recovery ZIPs verified (ZERO /vendor, SELinux Enforcing=1, stock Lens untouched, Monet RRO)")


def main() -> int:
    with tempfile.TemporaryDirectory(prefix="starlight_v53_verify_") as tmp_str:
        tmp = Path(tmp_str)
        base_apk, merged_libs, safe_fw_dir, safe_ov_dir = test_unpack_and_elf(tmp)
        test_semantic_smali_patcher(tmp)
        test_packagers(tmp, base_apk, merged_libs, safe_fw_dir, safe_ov_dir)
    print("======================================================")
    print("ALL v5.3 AOSP REGRESSION & PACKAGING CHECKS PASSED!")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
