package com.starlight.camera.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.sqrt

data class DeviceSensorSnapshot(
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val azimuthDeg: Float = 0f,
    val ambientLux: Float = 250f,
    val pressureHpa: Float = 1013.25f,
    val isNearPocket: Boolean = false,
    val stabilityScore: Float = 1.0f, // 1.0 = rock steady (ideal for Astro / 108MP)
    val gyroX: Float = 0f,
    val gyroY: Float = 0f,
    val gyroZ: Float = 0f,
    val rotationMatrix: FloatArray = FloatArray(16).apply {
        this[0] = 1f; this[5] = 1f; this[10] = 1f; this[15] = 1f
    },
    val availableSensors: List<String> = emptyList()
) {
    val isLevelAligned: Boolean get() = abs(rollDeg) < 1.8f && abs(pitchDeg) < 85f
    val isLowLight: Boolean get() = ambientLux < 22f
    val isVeryDarkAstro: Boolean get() = ambientLux < 4.5f
    val isHarshSunlight: Boolean get() = ambientLux > 18000f
}

/**
 * Full sweet/sweetin hardware sensor fusion hub:
 * - Rotation Vector + Gyroscope + Accelerometer -> 3D AR matrix, 3D spirit level, stability score, Super Steady assist
 * - Ambient Light (TYPE_LIGHT) -> low-light/astro suggestions, light-peak detection, 3D AR lighting match
 * - Magnetometer -> compass heading for EXIF & AR orientation
 * - Proximity -> pocket guard
 * - Barometer (if present) -> altitude EXIF telemetry
 * Credits: Starlight.
 */
class DeviceSensorHub(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val _snapshot = MutableStateFlow(DeviceSensorSnapshot(availableSensors = enumerateSensors()))
    val snapshot: StateFlow<DeviceSensorSnapshot> = _snapshot.asStateFlow()

    private val rotMatrix = FloatArray(16).apply {
        this[0] = 1f; this[5] = 1f; this[10] = 1f; this[15] = 1f
    }
    private val orientation = FloatArray(3)
    private var lastAccelMag = 9.81f
    private var running = false

    fun start() {
        if (running) return
        running = true
        register(Sensor.TYPE_ROTATION_VECTOR, SensorManager.SENSOR_DELAY_GAME)
        register(Sensor.TYPE_GYROSCOPE, SensorManager.SENSOR_DELAY_GAME)
        register(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_UI)
        register(Sensor.TYPE_LIGHT, SensorManager.SENSOR_DELAY_UI)
        register(Sensor.TYPE_PROXIMITY, SensorManager.SENSOR_DELAY_NORMAL)
        register(Sensor.TYPE_PRESSURE, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        if (!running) return
        running = false
        try {
            sensorManager.unregisterListener(this)
        } catch (_: Throwable) {
        }
    }

    private fun register(type: Int, rate: Int) {
        sensorManager.getDefaultSensor(type)?.let { sensor ->
            sensorManager.registerListener(this, sensor, rate)
        }
    }

    private fun enumerateSensors(): List<String> = try {
        sensorManager.getSensorList(Sensor.TYPE_ALL)
            .map { "${it.name} (${it.stringType.substringAfterLast('.')})" }
            .distinct()
            .take(18)
    } catch (_: Throwable) {
        emptyList()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val cur = _snapshot.value
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val azimuth = ((Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f)
                val pitch = Math.toDegrees(orientation[1].toDouble()).toFloat()
                val roll = Math.toDegrees(orientation[2].toDouble()).toFloat()
                _snapshot.value = cur.copy(
                    azimuthDeg = azimuth,
                    pitchDeg = pitch,
                    rollDeg = roll,
                    rotationMatrix = rotMatrix.copyOf()
                )
            }
            Sensor.TYPE_GYROSCOPE -> {
                val gx = event.values[0]
                val gy = event.values[1]
                val gz = event.values[2]
                val angVel = sqrt(gx * gx + gy * gy + gz * gz)
                val instStability = (1f - (angVel / 1.8f)).coerceIn(0f, 1f)
                val smoothed = cur.stabilityScore * 0.8f + instStability * 0.2f
                _snapshot.value = cur.copy(
                    gyroX = gx,
                    gyroY = gy,
                    gyroZ = gz,
                    stabilityScore = smoothed
                )
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]
                val mag = sqrt(ax * ax + ay * ay + az * az)
                val delta = abs(mag - lastAccelMag)
                lastAccelMag = mag
                if (delta > 0.35f) {
                    val penalty = (delta * 0.25f).coerceAtMost(0.4f)
                    _snapshot.value = cur.copy(
                        stabilityScore = (cur.stabilityScore - penalty).coerceIn(0f, 1f)
                    )
                }
            }
            Sensor.TYPE_LIGHT -> {
                _snapshot.value = cur.copy(ambientLux = event.values[0].coerceAtLeast(0f))
            }
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = event.sensor.maximumRange.coerceAtLeast(1f)
                _snapshot.value = cur.copy(isNearPocket = event.values[0] < minOf(3f, maxRange))
            }
            Sensor.TYPE_PRESSURE -> {
                _snapshot.value = cur.copy(pressureHpa = event.values[0])
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
