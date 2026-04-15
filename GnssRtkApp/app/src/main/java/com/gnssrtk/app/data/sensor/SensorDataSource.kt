package com.gnssrtk.app.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

@Singleton
class SensorDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val _pressure = MutableStateFlow(0f)
    val pressure: StateFlow<Float> = _pressure.asStateFlow()

    private val _barometricAltitude = MutableStateFlow(Double.NaN)
    val barometricAltitude: StateFlow<Double> = _barometricAltitude.asStateFlow()

    private var started = false

    /** Reference pressure at sea level (hPa). Default 1013.25, can be calibrated
     *  with a known GNSS altitude to improve absolute accuracy. */
    @Volatile
    var referencePressure: Float = SensorManager.PRESSURE_STANDARD_ATMOSPHERE

    @Volatile private var eventCount = 0

    private val pressureListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val hPa = event.values[0]
            _pressure.value = hPa
            val altitude = SensorManager.getAltitude(referencePressure, hPa).toDouble()
            _barometricAltitude.value = altitude
            if (eventCount++ < 3) {
                Timber.i("BARO: pressure=%.2f hPa, altitude=%.1f m (p0=%.2f)", hPa, altitude, referencePressure)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
            Timber.d("Pressure sensor accuracy changed: $accuracy")
        }
    }

    fun startUpdates() {
        if (started) return
        val pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
        if (pressureSensor == null) {
            Timber.w("BARO: No barometer/pressure sensor available on this device!")
            return
        }
        val ok = sensorManager.registerListener(
            pressureListener,
            pressureSensor,
            SensorManager.SENSOR_DELAY_NORMAL  // ~200ms updates, sufficient for altitude
        )
        started = true
        Timber.i("BARO: started=%b sensor=%s vendor=%s range=%.1f",
            ok, pressureSensor.name, pressureSensor.vendor, pressureSensor.maximumRange)
    }

    fun stopUpdates() {
        if (!started) return
        sensorManager.unregisterListener(pressureListener)
        started = false
        Timber.d("Barometer stopped")
    }

    /** Calibrate reference pressure using a known GNSS altitude (ellipsoidal, meters).
     *  This improves barometric altitude from ±50m (standard atmosphere) to ±2-3m. */
    fun calibrateWithGnssAltitude(gnssAltitudeM: Double) {
        val currentPressure = _pressure.value
        if (currentPressure <= 0f) return
        // Inverse barometric formula: p0 = p / (1 - h/44330)^5.255
        val ratio = 1.0 - gnssAltitudeM / 44330.0
        if (ratio <= 0.0) return
        referencePressure = (currentPressure / ratio.pow(5.255)).toFloat()
        Timber.d("Barometer calibrated: p=%.1f hPa, gnssAlt=%.1f m → p0=%.2f hPa",
            currentPressure, gnssAltitudeM, referencePressure)
    }
}
