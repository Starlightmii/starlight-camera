.class public final Lcom/starlight/camera/probe/ProbeSessionCallback;
.super Landroid/hardware/camera2/CameraCaptureSession$StateCallback;

.field private final mActivity:Lcom/starlight/camera/probe/ProbeActivity;

.method public constructor <init>(Lcom/starlight/camera/probe/ProbeActivity;)V
    .locals 0

    invoke-direct {p0}, Landroid/hardware/camera2/CameraCaptureSession$StateCallback;-><init>()V

    iput-object p1, p0, Lcom/starlight/camera/probe/ProbeSessionCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    return-void
.end method


.method public onConfigured(Landroid/hardware/camera2/CameraCaptureSession;)V
    .locals 1

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeSessionCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    invoke-virtual {v0, p1}, Lcom/starlight/camera/probe/ProbeActivity;->onConfigured(Landroid/hardware/camera2/CameraCaptureSession;)V

    return-void
.end method


.method public onConfigureFailed(Landroid/hardware/camera2/CameraCaptureSession;)V
    .locals 1

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeSessionCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    invoke-virtual {v0, p1}, Lcom/starlight/camera/probe/ProbeActivity;->onConfigureFailed(Landroid/hardware/camera2/CameraCaptureSession;)V

    return-void
.end method
