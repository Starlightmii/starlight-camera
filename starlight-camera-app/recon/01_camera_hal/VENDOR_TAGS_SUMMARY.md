# Vendor Camera Tags — extracted from dumpsys media.camera

Source: `dumpsys_media_camera.txt` (9 HAL devices, 6 public API1).
Unique global vendor keys: **61**

## Unique vendor keys by namespace

### com.qti (1)

- `com.qti.chi.multicamerasensorconfig.sensorsyncmodeconfig`

### com.xiaomi (21)

- `com.xiaomi.camera.algoup.dualCalibrationData`
- `com.xiaomi.camera.soundTimeWhenAnchor`
- `com.xiaomi.camera.supportedfeatures.3rdLightWeightSupported`
- `com.xiaomi.camera.supportedfeatures.AIEnhancementVersion`
- `com.xiaomi.camera.supportedfeatures.beautyMakeup`
- `com.xiaomi.camera.supportedfeatures.beautyVersion`
- `com.xiaomi.camera.supportedfeatures.bokehRelightModes`
- `com.xiaomi.camera.supportedfeatures.bokehRelightVerion`
- `com.xiaomi.camera.supportedfeatures.colorenhancement`
- `com.xiaomi.camera.supportedfeatures.dualVideo`
- `com.xiaomi.camera.supportedfeatures.exposuredelayfps`
- `com.xiaomi.camera.supportedfeatures.fovcEnable`
- `com.xiaomi.camera.supportedfeatures.isMacroMutexWithHdr`
- `com.xiaomi.camera.supportedfeatures.superVideoFilterVersion`
- `com.xiaomi.camera.supportedfeatures.videoBeauty`
- `com.xiaomi.camera.supportedfeatures.videobeautyeis`
- `com.xiaomi.camera.supportedfeatures.videofilter`
- `com.xiaomi.camera.supportedfeatures.videologformat`
- `com.xiaomi.camera.supportedfeatures.videomimovie`
- `com.xiaomi.cameraid.role.cameraId`
- `com.xiaomi.gpu.enableGPURotation`

### org.codeaurora.qcamera3 (20)

- `org.codeaurora.qcamera3.exposure_metering.available_modes`
- `org.codeaurora.qcamera3.histogram.buckets`
- `org.codeaurora.qcamera3.histogram.buckets_I`
- `org.codeaurora.qcamera3.histogram.buckets_hdr`
- `org.codeaurora.qcamera3.histogram.max_count`
- `org.codeaurora.qcamera3.histogram.max_count_I`
- `org.codeaurora.qcamera3.histogram.max_count_hdr`
- `org.codeaurora.qcamera3.instant_aec.instant_aec_available_modes`
- `org.codeaurora.qcamera3.iso_exp_priority.exposure_time_range`
- `org.codeaurora.qcamera3.iso_exp_priority.iso_available_modes`
- `org.codeaurora.qcamera3.logicalCameraType.logical_camera_type`
- `org.codeaurora.qcamera3.manualWB.color_temperature_range`
- `org.codeaurora.qcamera3.manualWB.gains_range`
- `org.codeaurora.qcamera3.platformCapabilities.IPEICACapabilities`
- `org.codeaurora.qcamera3.quadra_cfa.activeArraySize`
- `org.codeaurora.qcamera3.quadra_cfa.availableStreamConfigurations`
- `org.codeaurora.qcamera3.quadra_cfa.is_qcfa_sensor`
- `org.codeaurora.qcamera3.quadra_cfa.qcfa_dimension`
- `org.codeaurora.qcamera3.saturation.range`
- `org.codeaurora.qcamera3.sharpness.range`

### xiaomi (19)

- `xiaomi.ai.misd.MiAlgoAsdVersion`
- `xiaomi.capabilities.mfnr_bokeh_supported`
- `xiaomi.capabilities.quick_view_mask`
- `xiaomi.capabilities.quick_view_support`
- `xiaomi.capabilities.satAdaptiveSnapshotSizeSupported`
- `xiaomi.capabilities.videoStabilization.previewSupported`
- `xiaomi.capabilities.videoStabilization.quality`
- `xiaomi.imageQuality.available`
- `xiaomi.pro.video.movie.enabled`
- `xiaomi.scaler.availableLimitStreamConfigurations`
- `xiaomi.scaler.availableStreamConfigurations`
- `xiaomi.scaler.availableSuperResolutionStreamConfigurations`
- `xiaomi.sensor.info.sensitivityRange`
- `xiaomi.sensorDepurple.disable`
- `xiaomi.sensorname.Depth`
- `xiaomi.sensorname.Front`
- `xiaomi.sensorname.Macro`
- `xiaomi.sensorname.UltraWide`
- `xiaomi.sensorname.Wide`


## Request / result / session key arrays
The `android.request.availableRequestKeys` / `availableResultKeys` / `availableSessionKeys` arrays in this dump are **numeric-coded** (tag -> int, with a short `(name)` hint), so they do not expose vendor key namespaces as strings. Vendor namespaces are instead exposed as top-level characteristic keys, catalogued above and per device below.

## Per-device vendor key counts

- Device 0: 56 unique vendor keys
- Device 1: 53 unique vendor keys
- Device 2: 49 unique vendor keys
- Device 3: 49 unique vendor keys
- Device 4: 49 unique vendor keys
- Device 5: 56 unique vendor keys
- Device 6: 55 unique vendor keys
- Device 7: 55 unique vendor keys
- Device 8: 52 unique vendor keys
