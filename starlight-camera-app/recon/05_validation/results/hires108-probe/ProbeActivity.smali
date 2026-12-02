.class public Lcom/starlight/camera/probe/ProbeActivity;
.super Landroid/app/Activity;
.implements Landroid/media/ImageReader$OnImageAvailableListener;
.implements Ljava/lang/Runnable;

.field private static final TAG:Ljava/lang/String; = "StarlightProbe"

.field private mCameraManager:Landroid/hardware/camera2/CameraManager;

.field private mCameraDevice:Landroid/hardware/camera2/CameraDevice;

.field private mSession:Landroid/hardware/camera2/CameraCaptureSession;

.field private mJpegReader:Landroid/media/ImageReader;

.field private mPreviewReader:Landroid/media/ImageReader;

.field private mHandler:Landroid/os/Handler;

.field private mCameraId:Ljava/lang/String;

.field private mWidth:I

.field private mHeight:I

.field private mDone:Z


.method public constructor <init>()V
    .locals 0

    invoke-direct {p0}, Landroid/app/Activity;-><init>()V

    return-void
.end method


.method protected onCreate(Landroid/os/Bundle;)V
    .locals 8

    invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V

    const-string v0, "StarlightProbe"
    const-string v1, "onCreate"
    invoke-static {v0, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    invoke-virtual {p0}, Lcom/starlight/camera/probe/ProbeActivity;->getIntent()Landroid/content/Intent;
    move-result-object v0

    const-string v1, "camera_id"
    invoke-virtual {v0, v1}, Landroid/content/Intent;->getStringExtra(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v1
    if-nez v1, :cond_camera_id
    const-string v1, "0"
    :cond_camera_id
    iput-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraId:Ljava/lang/String;

    const-string v1, "width"
    const/16 v2, 0x2ee0
    invoke-virtual {v0, v1, v2}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I
    move-result v1
    iput v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mWidth:I

    const-string v1, "height"
    const/16 v2, 0x2328
    invoke-virtual {v0, v1, v2}, Landroid/content/Intent;->getIntExtra(Ljava/lang/String;I)I
    move-result v1
    iput v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHeight:I

    new-instance v1, Landroid/os/Handler;
    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v2
    invoke-direct {v1, v2}, Landroid/os/Handler;-><init>(Landroid/os/Looper;)V
    iput-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHandler:Landroid/os/Handler;

    const-string v1, "StarlightProbe"
    new-instance v2, Ljava/lang/StringBuilder;
    invoke-direct {v2}, Ljava/lang/StringBuilder;-><init>()V
    const-string v3, "camera="
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget-object v3, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraId:Ljava/lang/String;
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v3, " size="
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v3, p0, Lcom/starlight/camera/probe/ProbeActivity;->mWidth:I
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v3, "x"
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v3, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHeight:I
    invoke-virtual {v2, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v2
    invoke-static {v1, v2}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    const-string v1, "camera"
    invoke-virtual {p0, v1}, Lcom/starlight/camera/probe/ProbeActivity;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v1
    check-cast v1, Landroid/hardware/camera2/CameraManager;
    iput-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraManager:Landroid/hardware/camera2/CameraManager;

    :try_start_ids
    invoke-virtual {v1}, Landroid/hardware/camera2/CameraManager;->getCameraIdList()[Ljava/lang/String;
    move-result-object v2
    const-string v3, "StarlightProbe.ids"
    invoke-static {v2}, Ljava/util/Arrays;->toString([Ljava/lang/Object;)Ljava/lang/String;
    move-result-object v2
    invoke-static {v3, v2}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_ids
    .catch Ljava/lang/Exception; {:try_start_ids .. :try_end_ids} :catch_ids

    :goto_meta
    :try_start_meta
    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraManager:Landroid/hardware/camera2/CameraManager;
    iget-object v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraId:Ljava/lang/String;
    invoke-virtual {v1, v2}, Landroid/hardware/camera2/CameraManager;->getCameraCharacteristics(Ljava/lang/String;)Landroid/hardware/camera2/CameraCharacteristics;
    move-result-object v1

    sget-object v2, Landroid/hardware/camera2/CameraCharacteristics;->SENSOR_INFO_PIXEL_ARRAY_SIZE:Landroid/hardware/camera2/CameraCharacteristics$Key;
    invoke-virtual {v1, v2}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v2
    const-string v3, "StarlightProbe.pixel"
    invoke-static {v2}, Ljava/lang/String;->valueOf(Ljava/lang/Object;)Ljava/lang/String;
    move-result-object v2
    invoke-static {v3, v2}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    sget-object v2, Landroid/hardware/camera2/CameraCharacteristics;->SCALER_STREAM_CONFIGURATION_MAP:Landroid/hardware/camera2/CameraCharacteristics$Key;
    invoke-virtual {v1, v2}, Landroid/hardware/camera2/CameraCharacteristics;->get(Landroid/hardware/camera2/CameraCharacteristics$Key;)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Landroid/hardware/camera2/params/StreamConfigurationMap;
    sget v3, Landroid/graphics/ImageFormat;->JPEG:I
    invoke-virtual {v2, v3}, Landroid/hardware/camera2/params/StreamConfigurationMap;->getOutputSizes(I)[Landroid/util/Size;
    move-result-object v2
    const-string v3, "StarlightProbe.jpegSizes"
    invoke-static {v2}, Ljava/util/Arrays;->toString([Ljava/lang/Object;)Ljava/lang/String;
    move-result-object v2
    invoke-static {v3, v2}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_meta
    .catch Ljava/lang/Exception; {:try_start_meta .. :try_end_meta} :catch_meta

    :goto_create
    :try_start_create
    iget v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mWidth:I
    iget v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHeight:I
    sget v3, Landroid/graphics/ImageFormat;->JPEG:I
    const/4 v4, 0x1
    invoke-static {v1, v2, v3, v4}, Landroid/media/ImageReader;->newInstance(IIII)Landroid/media/ImageReader;
    move-result-object v1
    iput-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mJpegReader:Landroid/media/ImageReader;
    iget-object v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHandler:Landroid/os/Handler;
    invoke-virtual {v1, p0, v2}, Landroid/media/ImageReader;->setOnImageAvailableListener(Landroid/media/ImageReader$OnImageAvailableListener;Landroid/os/Handler;)V

    const/16 v1, 0x5a0
    const/16 v2, 0x438
    sget v3, Landroid/graphics/ImageFormat;->YUV_420_888:I
    const/4 v4, 0x2
    invoke-static {v1, v2, v3, v4}, Landroid/media/ImageReader;->newInstance(IIII)Landroid/media/ImageReader;
    move-result-object v1
    iput-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mPreviewReader:Landroid/media/ImageReader;
    iget-object v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHandler:Landroid/os/Handler;
    invoke-virtual {v1, p0, v2}, Landroid/media/ImageReader;->setOnImageAvailableListener(Landroid/media/ImageReader$OnImageAvailableListener;Landroid/os/Handler;)V
    :try_end_create
    .catch Ljava/lang/Exception; {:try_start_create .. :try_end_create} :catch_create

    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHandler:Landroid/os/Handler;
    const-wide/16 v2, 0x4e20
    invoke-virtual {v1, p0, v2, v3}, Landroid/os/Handler;->postDelayed(Ljava/lang/Runnable;J)Z

    :try_start_open
    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraManager:Landroid/hardware/camera2/CameraManager;
    iget-object v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraId:Ljava/lang/String;
    new-instance v4, Lcom/starlight/camera/probe/ProbeDeviceCallback;
    invoke-direct {v4, p0}, Lcom/starlight/camera/probe/ProbeDeviceCallback;-><init>(Lcom/starlight/camera/probe/ProbeActivity;)V
    iget-object v3, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHandler:Landroid/os/Handler;
    invoke-virtual {v1, v2, v4, v3}, Landroid/hardware/camera2/CameraManager;->openCamera(Ljava/lang/String;Landroid/hardware/camera2/CameraDevice$StateCallback;Landroid/os/Handler;)V
    :try_end_open
    .catch Ljava/lang/Exception; {:try_start_open .. :try_end_open} :catch_open

    return-void

    :catch_ids
    move-exception v2
    const-string v3, "StarlightProbe.ids"
    invoke-virtual {v2}, Ljava/lang/Exception;->toString()Ljava/lang/String;
    move-result-object v2
    invoke-static {v3, v2}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    goto :goto_meta

    :catch_meta
    move-exception v2
    const-string v3, "StarlightProbe.meta"
    invoke-virtual {v2}, Ljava/lang/Exception;->toString()Ljava/lang/String;
    move-result-object v2
    invoke-static {v3, v2}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    goto :goto_create

    :catch_create
    move-exception v1
    const-string v2, "StarlightProbe.create"
    invoke-virtual {v1}, Ljava/lang/Exception;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v2, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/4 v1, 0x5
    const-string v2, "reader creation failed"
    invoke-direct {p0, v1, v2}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V
    return-void

    :catch_open
    move-exception v1
    const-string v2, "StarlightProbe.open"
    invoke-virtual {v1}, Ljava/lang/Exception;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v2, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/4 v1, 0x3
    const-string v2, "open failed"
    invoke-direct {p0, v1, v2}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V
    return-void
.end method


.method public onOpened(Landroid/hardware/camera2/CameraDevice;)V
    .locals 4

    const-string v0, "StarlightProbe"
    const-string v1, "onOpened"
    invoke-static {v0, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    iput-object p1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraDevice:Landroid/hardware/camera2/CameraDevice;

    new-instance v0, Ljava/util/ArrayList;
    invoke-direct {v0}, Ljava/util/ArrayList;-><init>()V

    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mPreviewReader:Landroid/media/ImageReader;
    invoke-virtual {v1}, Landroid/media/ImageReader;->getSurface()Landroid/view/Surface;
    move-result-object v1
    invoke-virtual {v0, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z

    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mJpegReader:Landroid/media/ImageReader;
    invoke-virtual {v1}, Landroid/media/ImageReader;->getSurface()Landroid/view/Surface;
    move-result-object v1
    invoke-virtual {v0, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z

    :try_start_session
    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraDevice:Landroid/hardware/camera2/CameraDevice;
    new-instance v3, Lcom/starlight/camera/probe/ProbeSessionCallback;
    invoke-direct {v3, p0}, Lcom/starlight/camera/probe/ProbeSessionCallback;-><init>(Lcom/starlight/camera/probe/ProbeActivity;)V
    iget-object v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHandler:Landroid/os/Handler;
    invoke-virtual {v1, v0, v3, v2}, Landroid/hardware/camera2/CameraDevice;->createCaptureSession(Ljava/util/List;Landroid/hardware/camera2/CameraCaptureSession$StateCallback;Landroid/os/Handler;)V
    :try_end_session
    .catch Ljava/lang/Exception; {:try_start_session .. :try_end_session} :catch_session

    return-void

    :catch_session
    move-exception v1
    const-string v2, "StarlightProbe.session"
    invoke-virtual {v1}, Ljava/lang/Exception;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v2, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/4 v1, 0x6
    const-string v2, "createCaptureSession failed"
    invoke-direct {p0, v1, v2}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V
    return-void
.end method


.method public onConfigured(Landroid/hardware/camera2/CameraCaptureSession;)V
    .locals 6

    const-string v0, "StarlightProbe"
    const-string v1, "onConfigured: session ready"
    invoke-static {v0, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    iput-object p1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mSession:Landroid/hardware/camera2/CameraCaptureSession;

    :try_start_request
    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraDevice:Landroid/hardware/camera2/CameraDevice;
    const/4 v1, 0x2
    invoke-virtual {v0, v1}, Landroid/hardware/camera2/CameraDevice;->createCaptureRequest(I)Landroid/hardware/camera2/CaptureRequest$Builder;
    move-result-object v0

    const-string v1, "StarlightProbe.step"
    const-string v5, "createCaptureRequest(still) ok"
    invoke-static {v1, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mJpegReader:Landroid/media/ImageReader;
    invoke-virtual {v1}, Landroid/media/ImageReader;->getSurface()Landroid/view/Surface;
    move-result-object v1
    invoke-virtual {v0, v1}, Landroid/hardware/camera2/CaptureRequest$Builder;->addTarget(Landroid/view/Surface;)V

    const-string v1, "StarlightProbe.step"
    const-string v5, "addTarget(jpeg) ok"
    invoke-static {v1, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mPreviewReader:Landroid/media/ImageReader;
    invoke-virtual {v1}, Landroid/media/ImageReader;->getSurface()Landroid/view/Surface;
    move-result-object v1
    invoke-virtual {v0, v1}, Landroid/hardware/camera2/CaptureRequest$Builder;->addTarget(Landroid/view/Surface;)V

    const-string v1, "StarlightProbe.step"
    const-string v5, "addTarget(preview) ok"
    invoke-static {v1, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    const-string v1, "StarlightProbe.step"
    const-string v5, "skip set() calls"
    invoke-static {v1, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    invoke-virtual {v0}, Landroid/hardware/camera2/CaptureRequest$Builder;->build()Landroid/hardware/camera2/CaptureRequest;
    move-result-object v0

    const-string v1, "StarlightProbe.step"
    const-string v5, "build(still) ok"
    invoke-static {v1, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    iget-object v1, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraDevice:Landroid/hardware/camera2/CameraDevice;
    const/4 v2, 0x1
    invoke-virtual {v1, v2}, Landroid/hardware/camera2/CameraDevice;->createCaptureRequest(I)Landroid/hardware/camera2/CaptureRequest$Builder;
    move-result-object v1

    iget-object v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mPreviewReader:Landroid/media/ImageReader;
    invoke-virtual {v2}, Landroid/media/ImageReader;->getSurface()Landroid/view/Surface;
    move-result-object v2
    invoke-virtual {v1, v2}, Landroid/hardware/camera2/CaptureRequest$Builder;->addTarget(Landroid/view/Surface;)V

    const-string v2, "StarlightProbe.step"
    const-string v5, "build(preview) ok"
    invoke-static {v2, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    invoke-virtual {v1}, Landroid/hardware/camera2/CaptureRequest$Builder;->build()Landroid/hardware/camera2/CaptureRequest;
    move-result-object v1

    iget-object v2, p0, Lcom/starlight/camera/probe/ProbeActivity;->mSession:Landroid/hardware/camera2/CameraCaptureSession;
    const/4 v3, 0x0
    iget-object v4, p0, Lcom/starlight/camera/probe/ProbeActivity;->mHandler:Landroid/os/Handler;
    invoke-virtual {v2, v1, v3, v4}, Landroid/hardware/camera2/CameraCaptureSession;->setRepeatingRequest(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I

    const-string v1, "StarlightProbe.step"
    const-string v5, "setRepeatingRequest ok"
    invoke-static {v1, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    invoke-virtual {v2, v0, v3, v4}, Landroid/hardware/camera2/CameraCaptureSession;->capture(Landroid/hardware/camera2/CaptureRequest;Landroid/hardware/camera2/CameraCaptureSession$CaptureCallback;Landroid/os/Handler;)I

    const-string v0, "StarlightProbe"
    const-string v1, "capture submitted"
    invoke-static {v0, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I
    :try_end_request
    .catch Ljava/lang/Exception; {:try_start_request .. :try_end_request} :catch_request

    return-void

    :catch_request
    move-exception v0
    const-string v1, "StarlightProbe.request"
    invoke-virtual {v0}, Ljava/lang/Exception;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-static {v1, v0}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/4 v0, 0x7
    const-string v1, "capture request failed"
    invoke-direct {p0, v0, v1}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V
    return-void
.end method


.method public onConfigureFailed(Landroid/hardware/camera2/CameraCaptureSession;)V
    .locals 2

    const-string v0, "StarlightProbe"
    const-string v1, "onConfigureFailed"
    invoke-static {v0, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/16 v0, 0x8
    const-string v1, "configure failed"
    invoke-direct {p0, v0, v1}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V

    return-void
.end method


.method public onImageAvailable(Landroid/media/ImageReader;)V
    .locals 6

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mJpegReader:Landroid/media/ImageReader;
    if-ne p1, v0, :cond_preview

    invoke-virtual {p1}, Landroid/media/ImageReader;->acquireNextImage()Landroid/media/Image;
    move-result-object v0
    if-eqz v0, :cond_return

    invoke-virtual {v0}, Landroid/media/Image;->getWidth()I
    move-result v1
    invoke-virtual {v0}, Landroid/media/Image;->getHeight()I
    move-result v2
    invoke-virtual {v0}, Landroid/media/Image;->getFormat()I
    move-result v3

    const-string v4, "StarlightProbe.jpeg"
    const-string v5, "jpeg image received"
    invoke-static {v4, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    const-string v4, "StarlightProbe.jpeg.w"
    invoke-static {v1}, Ljava/lang/Integer;->toString(I)Ljava/lang/String;
    move-result-object v5
    invoke-static {v4, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    const-string v4, "StarlightProbe.jpeg.h"
    invoke-static {v2}, Ljava/lang/Integer;->toString(I)Ljava/lang/String;
    move-result-object v5
    invoke-static {v4, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    const-string v4, "StarlightProbe.jpeg.format"
    invoke-static {v3}, Ljava/lang/Integer;->toString(I)Ljava/lang/String;
    move-result-object v5
    invoke-static {v4, v5}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    invoke-virtual {v0}, Landroid/media/Image;->close()V

    const/4 v0, 0x0
    const-string v1, "jpeg frame"
    invoke-direct {p0, v0, v1}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V
    return-void

    :cond_preview
    invoke-virtual {p1}, Landroid/media/ImageReader;->acquireNextImage()Landroid/media/Image;
    move-result-object v0
    if-eqz v0, :cond_return
    invoke-virtual {v0}, Landroid/media/Image;->close()V

    :cond_return
    return-void
.end method


.method public onClosed(Landroid/hardware/camera2/CameraDevice;)V
    .locals 2

    const-string v0, "StarlightProbe"
    const-string v1, "onClosed"
    invoke-static {v0, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    return-void
.end method


.method public onDisconnected(Landroid/hardware/camera2/CameraDevice;)V
    .locals 2

    const-string v0, "StarlightProbe"
    const-string v1, "onDisconnected"
    invoke-static {v0, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/16 v0, 0x9
    const-string v1, "disconnected"
    invoke-direct {p0, v0, v1}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V

    return-void
.end method


.method public onError(Landroid/hardware/camera2/CameraDevice;I)V
    .locals 3

    const-string v0, "StarlightProbe"
    new-instance v1, Ljava/lang/StringBuilder;
    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V
    const-string v2, "onError: "
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v1, p2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v0, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/4 v0, 0x4
    const-string v1, "camera error"
    invoke-direct {p0, v0, v1}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V

    return-void
.end method


.method public run()V
    .locals 2

    const-string v0, "StarlightProbe"
    const-string v1, "TIMEOUT"
    invoke-static {v0, v1}, Landroid/util/Log;->e(Ljava/lang/String;Ljava/lang/String;)I
    const/4 v0, 0x2
    const-string v1, "timeout"
    invoke-direct {p0, v0, v1}, Lcom/starlight/camera/probe/ProbeActivity;->finishProbe(ILjava/lang/String;)V

    return-void
.end method


.method private finishProbe(ILjava/lang/String;)V
    .locals 4

    iget-boolean v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mDone:Z
    if-nez v0, :cond_done

    const/4 v0, 0x1
    iput-boolean v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mDone:Z

    const-string v0, "StarlightProbe"
    new-instance v1, Ljava/lang/StringBuilder;
    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V
    const-string v2, "finish code="
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v1, p1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v2, " "
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v1, p2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v0, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mSession:Landroid/hardware/camera2/CameraCaptureSession;
    if-eqz v0, :cond_no_session
    invoke-virtual {v0}, Landroid/hardware/camera2/CameraCaptureSession;->close()V
    :cond_no_session

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraDevice:Landroid/hardware/camera2/CameraDevice;
    if-eqz v0, :cond_no_device
    invoke-virtual {v0}, Landroid/hardware/camera2/CameraDevice;->close()V
    :cond_no_device

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mJpegReader:Landroid/media/ImageReader;
    if-eqz v0, :cond_no_jpeg
    invoke-virtual {v0}, Landroid/media/ImageReader;->close()V
    :cond_no_jpeg

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mPreviewReader:Landroid/media/ImageReader;
    if-eqz v0, :cond_no_preview
    invoke-virtual {v0}, Landroid/media/ImageReader;->close()V
    :cond_no_preview

    invoke-virtual {p0}, Lcom/starlight/camera/probe/ProbeActivity;->finish()V

    :cond_done
    return-void
.end method


.method protected onDestroy()V
    .locals 2

    const-string v0, "StarlightProbe"
    const-string v1, "onDestroy"
    invoke-static {v0, v1}, Landroid/util/Log;->i(Ljava/lang/String;Ljava/lang/String;)I

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mSession:Landroid/hardware/camera2/CameraCaptureSession;
    if-eqz v0, :cond_destroy_session
    invoke-virtual {v0}, Landroid/hardware/camera2/CameraCaptureSession;->close()V
    :cond_destroy_session

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mCameraDevice:Landroid/hardware/camera2/CameraDevice;
    if-eqz v0, :cond_destroy_device
    invoke-virtual {v0}, Landroid/hardware/camera2/CameraDevice;->close()V
    :cond_destroy_device

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mJpegReader:Landroid/media/ImageReader;
    if-eqz v0, :cond_destroy_jpeg
    invoke-virtual {v0}, Landroid/media/ImageReader;->close()V
    :cond_destroy_jpeg

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeActivity;->mPreviewReader:Landroid/media/ImageReader;
    if-eqz v0, :cond_destroy_preview
    invoke-virtual {v0}, Landroid/media/ImageReader;->close()V
    :cond_destroy_preview

    invoke-super {p0}, Landroid/app/Activity;->onDestroy()V

    return-void
.end method
