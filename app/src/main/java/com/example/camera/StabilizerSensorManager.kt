package com.example.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * High-frequency sensor fusion for Gimbal-like EIS Stabilization & Horizon Leveling.
 * Supports hardware Gyroscope + Accelerometer with graceful fallback on devices without Gyroscope.
 */
class StabilizerSensorManager(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyroSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var isRunning = false
    private var lastGyroTimestampNs: Long = 0L

    // Integrated raw angular motion (radians)
    private var rawYaw = 0f
    private var rawPitch = 0f
    private var rawRoll = 0f

    // Smoothed camera trajectory ("slow intentional pan")
    private var smoothYaw = 0f
    private var smoothPitch = 0f
    private var smoothRoll = 0f

    // Accelerometer fallback shake estimation
    private var hpAccelX = 0f
    private var hpAccelY = 0f
    private var gravX = 0f
    private var gravY = 0f
    private var gravZ = 9.81f

    // Thread-safe EIS compensation state read by GL thread
    @Volatile
    var compensationX: Float = 0f
        private set

    @Volatile
    var compensationY: Float = 0f
        private set

    @Volatile
    var compensationRollRad: Float = 0f
        private set

    @Volatile
    var stabilizationStrength: Float = 0.72f

    private val _horizonAngleDeg = MutableStateFlow(0f)
    val horizonAngleDeg: StateFlow<Float> = _horizonAngleDeg.asStateFlow()

    fun start() {
        if (isRunning) return
        isRunning = true
        lastGyroTimestampNs = 0L
        resetFilters()
        gyroSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        accelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        sensorManager.unregisterListener(this)
    }

    fun resetFilters() {
        rawYaw = 0f
        rawPitch = 0f
        rawRoll = 0f
        smoothYaw = 0f
        smoothPitch = 0f
        smoothRoll = 0f
        hpAccelX = 0f
        hpAccelY = 0f
        compensationX = 0f
        compensationY = 0f
        compensationRollRad = 0f
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> handleGyro(event)
            Sensor.TYPE_ACCELEROMETER -> handleAccel(event)
        }
    }

    private fun handleGyro(event: SensorEvent) {
        if (lastGyroTimestampNs == 0L) {
            lastGyroTimestampNs = event.timestamp
            return
        }
        val dt = ((event.timestamp - lastGyroTimestampNs) * 1e-9f).coerceIn(0f, 0.05f)
        lastGyroTimestampNs = event.timestamp
        if (dt <= 0f) return

        // Device portrait axes: x = pitch, y = yaw, z = roll
        val gx = event.values[0]
        val gy = event.values[1]
        val gz = event.values[2]

        rawPitch += gx * dt
        rawYaw += gy * dt
        rawRoll += gz * dt

        // Slow follow factor creates floating gimbal damping:
        // lower followAlpha = steadier, slower-gliding stabilization against shake
        val strength = stabilizationStrength.coerceIn(0f, 1f)
        val followAlpha = (0.08f - 0.055f * strength).coerceIn(0.015f, 0.12f)

        smoothPitch += (rawPitch - smoothPitch) * followAlpha
        smoothYaw += (rawYaw - smoothYaw) * followAlpha
        smoothRoll += (rawRoll - smoothRoll) * followAlpha

        // Gentle center leak so integrator never drifts
        rawPitch *= 0.996f
        rawYaw *= 0.996f
        rawRoll *= 0.996f
        smoothPitch *= 0.996f
        smoothYaw *= 0.996f
        smoothRoll *= 0.996f

        val deltaYaw = (rawYaw - smoothYaw) * strength
        val deltaPitch = (rawPitch - smoothPitch) * strength
        val deltaRoll = (rawRoll - smoothRoll) * strength

        // Map radians to UV texture shift (approx FOV ~65 deg -> ~0.9 UV/rad)
        val maxShift = 0.068f * strength
        compensationX = (-deltaYaw * 0.85f).coerceIn(-maxShift, maxShift)
        compensationY = (deltaPitch * 0.85f).coerceIn(-maxShift, maxShift)
        compensationRollRad = (-deltaRoll * 0.80f).coerceIn(-0.07f * strength, 0.07f * strength)
    }

    private fun handleAccel(event: SensorEvent) {
        val alpha = 0.88f
        gravX = alpha * gravX + (1f - alpha) * event.values[0]
        gravY = alpha * gravY + (1f - alpha) * event.values[1]
        gravZ = alpha * gravZ + (1f - alpha) * event.values[2]

        // Horizon tilt calculation (0 deg when vertical portrait)
        val norm = sqrt(gravX * gravX + gravY * gravY + gravZ * gravZ).coerceAtLeast(0.1f)
        val angleRad = atan2(gravX / norm, gravY / norm)
        val angleDeg = Math.toDegrees(angleRad.toDouble()).toFloat()
        _horizonAngleDeg.value = angleDeg

        // Fallback stabilization if device lacks hardware gyroscope
        if (gyroSensor == null) {
            val linearX = event.values[0] - gravX
            val linearY = event.values[1] - gravY
            val strength = stabilizationStrength.coerceIn(0f, 1f)
            hpAccelX = hpAccelX * 0.72f + linearX * 0.28f
            hpAccelY = hpAccelY * 0.72f + linearY * 0.28f
            val maxShift = 0.055f * strength
            compensationX = (-hpAccelX * 0.012f * strength).coerceIn(-maxShift, maxShift)
            compensationY = (hpAccelY * 0.012f * strength).coerceIn(-maxShift, maxShift)
            compensationRollRad = (-angleDeg * 0.004f * strength).coerceIn(-0.045f, 0.045f)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
