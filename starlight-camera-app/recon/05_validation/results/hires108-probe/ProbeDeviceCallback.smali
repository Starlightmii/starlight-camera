.class public final Lcom/starlight/camera/probe/ProbeDeviceCallback;
.super Landroid/hardware/camera2/CameraDevice$StateCallback;

.field private final mActivity:Lcom/starlight/camera/probe/ProbeActivity;

.method public constructor <init>(Lcom/starlight/camera/probe/ProbeActivity;)V
    .locals 0

    invoke-direct {p0}, Landroid/hardware/camera2/CameraDevice$StateCallback;-><init>()V

    iput-object p1, p0, Lcom/starlight/camera/probe/ProbeDeviceCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    return-void
.end method


.method public onOpened(Landroid/hardware/camera2/CameraDevice;)V
    .locals 1

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeDeviceCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    invoke-virtual {v0, p1}, Lcom/starlight/camera/probe/ProbeActivity;->onOpened(Landroid/hardware/camera2/CameraDevice;)V

    return-void
.end method


.method public onClosed(Landroid/hardware/camera2/CameraDevice;)V
    .locals 1

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeDeviceCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    invoke-virtual {v0, p1}, Lcom/starlight/camera/probe/ProbeActivity;->onClosed(Landroid/hardware/camera2/CameraDevice;)V

    return-void
.end method


.method public onDisconnected(Landroid/hardware/camera2/CameraDevice;)V
    .locals 1

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeDeviceCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    invoke-virtual {v0, p1}, Lcom/starlight/camera/probe/ProbeActivity;->onDisconnected(Landroid/hardware/camera2/CameraDevice;)V

    return-void
.end method


.method public onError(Landroid/hardware/camera2/CameraDevice;I)V
    .locals 1

    iget-object v0, p0, Lcom/starlight/camera/probe/ProbeDeviceCallback;->mActivity:Lcom/starlight/camera/probe/ProbeActivity;

    invoke-virtual {v0, p1, p2}, Lcom/starlight/camera/probe/ProbeActivity;->onError(Landroid/hardware/camera2/CameraDevice;I)V

    return-void
.end method
