package com.siratcompanion.android.qibla

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import com.siratcompanion.android.core.AppLogger

/**
 * Accuracy levels reported by the heading source.
 *
 * Mirrors the ArkTS `SensorAccuracy` enum, which in turn mirrors the C enum
 * `Sensor_Accuracy` from `oh_sensor_type.h`:
 *   `SENSOR_ACCURACY_UNRELIABLE = 0`
 *   `SENSOR_ACCURACY_LOW        = 1`
 *   `SENSOR_ACCURACY_MEDIUM     = 2`
 *   `SENSOR_ACCURACY_HIGH       = 3`
 *
 * Android's `SensorManager.SENSOR_STATUS_*` constants use the same 0–3 numbering, so
 * [fromRaw] is a straight mapping and the calibration overlay logic ports unchanged.
 */
enum class SensorAccuracy(val raw: Int) {
    UNRELIABLE(0),
    LOW(1),
    MEDIUM(2),
    HIGH(3);

    companion object {
        /** Clamp a raw platform status (0–3, occasionally out of range) to the enum. */
        fun fromRaw(raw: Int): SensorAccuracy = when {
            raw <= UNRELIABLE.raw -> UNRELIABLE
            raw >= HIGH.raw -> HIGH
            else -> SensorAccuracy.entries.first { it.raw == raw }
        }
    }
}

/**
 * One heading sample.
 *
 * [heading], [isFlat] and [accuracy] keep the exact names and meanings of the ArkTS
 * `OrientationReading` interface. The three extra fields exist because the Android
 * port moves the filter and the declination correction *into* the helper (the HarmonyOS
 * page applied them itself, so its reading was a raw magnetic heading):
 *
 *  * [rawHeading] — unsmoothed magnetic heading, 0–360.
 *  * [unwrappedHeading] — the smoothed true heading as a **continuous** angle (not
 *    wrapped into 0–360) so rose/needle animations never spin the long way round.
 *  * [declination] — the correction that was applied for this sample, east positive.
 */
data class OrientationReading(
    /** Smoothed heading in degrees, 0–360, clockwise from **true** north. */
    val heading: Double,
    /** `true` when the device is held roughly flat (pitch and roll under 25°). */
    val isFlat: Boolean,
    /** Accuracy of the underlying sensor, driving the calibration overlay. */
    val accuracy: SensorAccuracy,
    /** Unsmoothed magnetic heading in degrees, 0–360. */
    val rawHeading: Double,
    /** Continuous (unwrapped) true heading in degrees; may fall outside 0–360. */
    val unwrappedHeading: Double,
    /** Magnetic declination applied to this sample, in degrees (east positive). */
    val declination: Double
)

/**
 * Heading source for the Qibla compass, ported from `qibla/QiblaSensorHelper.ets` and
 * the heading pipeline of `qibla/QiblaPage.ets`.
 *
 * ## Sensor ladder (same fallback order as the original)
 *
 *  1. [Sensor.TYPE_ROTATION_VECTOR] — fused, already tilt-compensated, carries an
 *     accuracy status. This is Android's equivalent of HarmonyOS `SensorId.ORIENTATION`.
 *  2. Accelerometer + magnetometer — `getRotationMatrix` → `getOrientation`.
 *  3. Magnetometer only — the original's raw `atan2(y, x)` fallback, reported with
 *     [SensorAccuracy.MEDIUM] and `isFlat = true` exactly as the ArkTS helper did, so the
 *     calibration overlay does not auto-open on devices that lack a fused sensor.
 *  4. Nothing usable — [register] returns `false`, the "sensor unavailable" state the
 *     original surfaces (its page then renders the `sensor_unavailable` label).
 *
 * ## Filtering and normalisation
 *
 * The low-pass filter is the app's own constant, [HEADING_SMOOTHING] (`0.35`, from
 * `QiblaPage.ets`), applied to the **shortest angular delta** so filtering across the
 * 359°→1° seam cannot drag the heading backwards. The same [shortestDelta] /
 * [normalise360] pair is used to unwrap the value handed to the UI.
 *
 * Declination is applied after smoothing — `trueHeading = smoothedMagnetic + declination`
 * — because the sensor reports magnetic north and the compass must show true north. The
 * declination is read from a provider on every sample so it follows a location change
 * without re-registering the sensors.
 *
 * Sampling is 100 ms (`SensorManager` takes microseconds; the ArkTS `interval` was
 * 100 000 000 ns), matching the original's 10 Hz.
 */
object QiblaSensorHelper {

    private const val TAG = "QiblaSensorHelper"

    /**
     * Low-pass coefficient for the heading: `heading += shortestDelta * HEADING_SMOOTHING`.
     * Unchanged from `QiblaPage.ets` (`const HEADING_SMOOTHING = 0.35`).
     */
    const val HEADING_SMOOTHING: Double = 0.35

    /** Sample period in microseconds — 100 ms, the original's 10 Hz. */
    private const val SENSOR_INTERVAL_US = 100_000

    /** "Flat" test threshold in degrees (ArkTS: `Math.abs(beta) < 25 && Math.abs(gamma) < 25`). */
    private const val FLAT_LIMIT_DEG = 25.0

    private var sensorManager: SensorManager? = null
    private var rotationVectorListener: SensorEventListener? = null
    private var accelerometerListener: SensorEventListener? = null
    private var magneticListener: SensorEventListener? = null

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var haveGravity = false
    private var haveGeomagnetic = false

    private var smoothedHeading = 0.0
    private var continuousHeading = 0.0
    private var firstReading = true
    private var registered = false

    /**
     * Registers the best available heading sensor, delivering samples to [onReading].
     *
     * @param context any context; the sensor service is read from the application context
     * @param declinationDegrees magnetic declination in degrees (east positive) for the
     *   current location — evaluated per sample so it can follow a location change
     * @return `true` when a sensor was successfully registered, `false` when the device
     *   has no usable heading sensor (the original's "sensor unavailable" state)
     */
    @Synchronized
    fun register(
        context: Context,
        declinationDegrees: () -> Double = { 0.0 },
        onReading: (OrientationReading) -> Unit
    ): Boolean {
        unregister()

        val manager = context.applicationContext
            .getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return false
        sensorManager = manager
        resetFilter()

        val handler = Handler(Looper.getMainLooper())

        // ---- 1. Rotation vector (fused, tilt-compensated) ----
        val rotationVector = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotationVector != null) {
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.values.size < 3) return
                    try {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        SensorManager.getOrientation(rotationMatrix, orientationAngles)
                        emitFromAngles(
                            orientationAngles,
                            SensorAccuracy.fromRaw(event.accuracy),
                            declinationDegrees(),
                            onReading
                        )
                    } catch (e: Exception) {
                        AppLogger.warn(TAG, "rotation vector sample failed: ${e.message}")
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            rotationVectorListener = listener
            val ok = try {
                manager.registerListener(listener, rotationVector, SENSOR_INTERVAL_US, handler)
            } catch (e: Exception) {
                AppLogger.warn(TAG, "rotation vector registration failed: ${e.message}")
                false
            }
            if (ok) {
                sensorManager = manager
                registered = true
                return true
            }
            rotationVectorListener = null
        }

        // ---- 2. Accelerometer + magnetometer ----
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetometer = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        if (accelerometer != null && magnetometer != null) {
            val accelListener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.values.size < 3) return
                    gravity[0] = event.values[0]
                    gravity[1] = event.values[1]
                    gravity[2] = event.values[2]
                    haveGravity = true
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            val magListener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.values.size < 3) return
                    geomagnetic[0] = event.values[0]
                    geomagnetic[1] = event.values[1]
                    geomagnetic[2] = event.values[2]
                    haveGeomagnetic = true
                    if (!haveGravity || !haveGeomagnetic) return
                    try {
                        val ok = SensorManager.getRotationMatrix(
                            rotationMatrix,
                            null,
                            gravity,
                            geomagnetic
                        )
                        if (!ok) return
                        SensorManager.getOrientation(rotationMatrix, orientationAngles)
                        emitFromAngles(
                            orientationAngles,
                            SensorAccuracy.fromRaw(event.accuracy),
                            declinationDegrees(),
                            onReading
                        )
                    } catch (e: Exception) {
                        AppLogger.warn(TAG, "accel/mag sample failed: ${e.message}")
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

            accelerometerListener = accelListener
            magneticListener = magListener
            val both = try {
                val a = manager.registerListener(
                    accelListener, accelerometer, SENSOR_INTERVAL_US, handler
                )
                val m = manager.registerListener(
                    magListener, magnetometer, SENSOR_INTERVAL_US, handler
                )
                a && m
            } catch (e: Exception) {
                AppLogger.warn(TAG, "accel/mag registration failed: ${e.message}")
                false
            }
            if (both) {
                sensorManager = manager
                registered = true
                return true
            }
            unregister()
        }

        // ---- 3. Magnetometer only (original's raw fallback) ----
        if (magnetometer != null) {
            val magListener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.values.size < 2) return
                    var heading = Math.atan2(
                        event.values[1].toDouble(),
                        event.values[0].toDouble()
                    ) * 180 / Math.PI
                    heading = normalise360(heading)
                    // The raw magnetometer reports no accuracy field. Report MEDIUM
                    // rather than HIGH so the calibration overlay does not auto-open
                    // (MEDIUM is treated as acceptable), while the manual "Calibrate"
                    // link stays available. Reporting HIGH previously suppressed every
                    // path to calibration on fallback devices.
                    emit(
                        rawHeading = heading,
                        isFlat = true,
                        accuracy = SensorAccuracy.MEDIUM,
                        declination = declinationDegrees(),
                        onReading = onReading
                    )
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            magneticListener = magListener
            val ok = try {
                manager.registerListener(magListener, magnetometer, SENSOR_INTERVAL_US, handler)
            } catch (e: Exception) {
                AppLogger.warn(TAG, "magnetometer registration failed: ${e.message}")
                false
            }
            if (ok) {
                sensorManager = manager
                registered = true
                return true
            }
            magneticListener = null
        }

        // ---- 4. Sensor unavailable ----
        AppLogger.warn(TAG, "No usable heading sensor (rotation vector / accelerometer / magnetometer)")
        unregister()
        return false
    }

    /** Unregisters every listener. Safe to call when nothing is registered. */
    @Synchronized
    fun unregister() {
        val manager = sensorManager
        if (manager != null) {
            rotationVectorListener?.let { runCatching { manager.unregisterListener(it) } }
            accelerometerListener?.let { runCatching { manager.unregisterListener(it) } }
            magneticListener?.let { runCatching { manager.unregisterListener(it) } }
        }
        rotationVectorListener = null
        accelerometerListener = null
        magneticListener = null
        sensorManager = null
        registered = false
        resetFilter()
    }

    /** `true` while a sensor listener is registered. */
    fun isRegistered(): Boolean = registered

    /**
     * `true` when the device can supply a heading at all — i.e. [register] would not hit
     * the "sensor unavailable" path. Does not register anything.
     */
    fun isSensorAvailable(context: Context): Boolean {
        val manager = context.applicationContext
            .getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return false
        return manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
            manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null
    }

    // ============================================================
    // HEADING PIPELINE
    // ============================================================

    private fun resetFilter() {
        smoothedHeading = 0.0
        continuousHeading = 0.0
        firstReading = true
        haveGravity = false
        haveGeomagnetic = false
        gravity.fill(0f)
        geomagnetic.fill(0f)
    }

    /** Convert Android's radians orientation triple (azimuth, pitch, roll) to a sample. */
    private fun emitFromAngles(
        angles: FloatArray,
        accuracy: SensorAccuracy,
        declination: Double,
        onReading: (OrientationReading) -> Unit
    ) {
        val azimuthDeg = Math.toDegrees(angles[0].toDouble())
        val pitchDeg = Math.toDegrees(angles[1].toDouble())
        val rollDeg = Math.toDegrees(angles[2].toDouble())

        // ArkTS: Math.abs(beta) < 25 && Math.abs(gamma) < 25
        val isFlat = Math.abs(pitchDeg) < FLAT_LIMIT_DEG &&
            Math.abs(rollDeg) < FLAT_LIMIT_DEG

        emit(
            rawHeading = azimuthDeg,
            isFlat = isFlat,
            accuracy = accuracy,
            declination = declination,
            onReading = onReading
        )
    }

    /**
     * Apply the low-pass filter and the declination correction, then publish.
     *
     * First sample seeds both state values directly, so the compass does not sweep in
     * from zero when the page opens.
     */
    private fun emit(
        rawHeading: Double,
        isFlat: Boolean,
        accuracy: SensorAccuracy,
        declination: Double,
        onReading: (OrientationReading) -> Unit
    ) {
        val normalisedRaw = normalise360(rawHeading)
        val trueHeading: Double

        if (firstReading) {
            smoothedHeading = normalisedRaw
            trueHeading = normalise360(smoothedHeading + declination)
            continuousHeading = trueHeading
            firstReading = false
        } else {
            // Filter on the shortest angular delta: 359° → 1° must be a +2° step, not -358°.
            val delta = shortestDelta(smoothedHeading, normalisedRaw)
            smoothedHeading = normalise360(smoothedHeading + delta * HEADING_SMOOTHING)
            trueHeading = normalise360(smoothedHeading + declination)
            // Unwrap for animation: stay continuous across the 0/360 seam.
            continuousHeading += shortestDelta(continuousHeading, trueHeading)
        }

        onReading(
            OrientationReading(
                heading = trueHeading,
                isFlat = isFlat,
                accuracy = accuracy,
                rawHeading = normalisedRaw,
                unwrappedHeading = continuousHeading,
                declination = declination
            )
        )
    }

    /** Normalise any angle into `[0, 360)`. Mirrors `(heading + 360) % 360`. */
    fun normalise360(degrees: Double): Double {
        var value = degrees % 360.0
        if (value < 0) value += 360.0
        return value
    }

    /** Shortest signed angular difference `to - from`, in `[-180, 180]`. */
    fun shortestDelta(from: Double, to: Double): Double {
        var delta = to - from
        while (delta > 180) delta -= 360
        while (delta < -180) delta += 360
        return delta
    }
}
