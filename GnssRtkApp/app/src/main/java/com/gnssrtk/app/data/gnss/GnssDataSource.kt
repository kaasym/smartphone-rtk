package com.gnssrtk.app.data.gnss

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssAntennaInfo
import android.location.GnssMeasurementsEvent
import android.location.GnssNavigationMessage
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import com.gnssrtk.app.domain.model.ConstellationType
import com.gnssrtk.app.domain.model.FixType
import com.gnssrtk.app.domain.model.GnssPosition
import com.gnssrtk.app.domain.model.SatelliteInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GnssDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _position = MutableStateFlow<GnssPosition?>(null)
    val position: StateFlow<GnssPosition?> = _position.asStateFlow()

    /** Real GPS position — always updated, never blocked by mock filter.
     *  Uses FUSED_PROVIDER which delivers real positions even when GPS_PROVIDER
     *  is replaced by a test provider. Essential for mock injection fallback. */
    private val _realGpsPosition = MutableStateFlow<GnssPosition?>(null)
    val realGpsPosition: StateFlow<GnssPosition?> = _realGpsPosition.asStateFlow()

    private val _satellites = MutableStateFlow<List<SatelliteInfo>>(emptyList())
    val satellites: StateFlow<List<SatelliteInfo>> = _satellites.asStateFlow()

    private val _rawMeasurements = MutableSharedFlow<GnssMeasurementsEvent>(extraBufferCapacity = 64)
    val rawMeasurements: SharedFlow<GnssMeasurementsEvent> = _rawMeasurements.asSharedFlow()

    private val _navigationMessages = MutableSharedFlow<GnssNavigationMessage>(extraBufferCapacity = 64)
    val navigationMessages: SharedFlow<GnssNavigationMessage> = _navigationMessages.asSharedFlow()

    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var started = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            // Ignore our own mock locations to prevent feedback loop:
            // When MockLocationProvider replaces GPS_PROVIDER, this listener
            // receives the injected positions back — creating a circular loop
            // that freezes the position when RTKLIB temporarily has no solution.
            val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                location.isMock
            } else {
                @Suppress("DEPRECATION")
                location.isFromMockProvider
            }
            if (isMock) {
                Timber.v("GPS_PROVIDER: skipping mock location (feedback loop prevention)")
                return
            }

            val pos = GnssPosition(
                latitude = location.latitude,
                longitude = location.longitude,
                altitude = location.altitude,
                accuracy = location.accuracy,
                speed = location.speed,
                bearing = location.bearing,
                timestamp = location.time,
                satellitesUsed = location.extras?.getInt("satellites", 0) ?: 0
            )
            _position.value = pos
            _realGpsPosition.value = pos  // also update real GPS baseline
        }

        override fun onProviderEnabled(provider: String) {
            Timber.d("Provider enabled: $provider")
        }

        override fun onProviderDisabled(provider: String) {
            Timber.d("Provider disabled: $provider")
        }
    }

    /** Fallback listener on FUSED_PROVIDER — NOT affected by addTestProvider(GPS_PROVIDER).
     *  Keeps realGpsPosition updated even when mock location replaces GPS_PROVIDER. */
    private val fusedLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            // Accept non-mock locations from fused provider as real GPS baseline
            val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                location.isMock
            } else {
                @Suppress("DEPRECATION")
                location.isFromMockProvider
            }
            if (isMock) return

            val pos = GnssPosition(
                latitude = location.latitude,
                longitude = location.longitude,
                altitude = location.altitude,
                accuracy = location.accuracy,
                speed = location.speed,
                bearing = location.bearing,
                timestamp = location.time,
                satellitesUsed = location.extras?.getInt("satellites", 0) ?: 0
            )
            _realGpsPosition.value = pos
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val gnssStatusCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val sats = mutableListOf<SatelliteInfo>()
            for (i in 0 until status.satelliteCount) {
                val hasFreq = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    status.hasCarrierFrequencyHz(i)
                } else false

                val freqHz = if (hasFreq && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    status.getCarrierFrequencyHz(i)
                } else 0f

                val isL5 = hasFreq && freqHz in 1170e6f..1180e6f

                sats.add(
                    SatelliteInfo(
                        svid = status.getSvid(i),
                        constellation = ConstellationType.fromGnssId(status.getConstellationType(i)),
                        cn0 = status.getCn0DbHz(i),
                        elevation = status.getElevationDegrees(i),
                        azimuth = status.getAzimuthDegrees(i),
                        usedInFix = status.usedInFix(i),
                        hasCarrierFrequency = hasFreq,
                        carrierFrequencyHz = freqHz,
                        isL5 = isL5
                    )
                )
            }
            _satellites.value = sats
        }
    }

    private val measurementsCallback = object : GnssMeasurementsEvent.Callback() {
        override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {
            _rawMeasurements.tryEmit(event)
        }
    }

    @SuppressLint("MissingPermission")
    fun startUpdates(intervalMs: Long = 1000L) {
        if (started) return
        started = true

        handlerThread = HandlerThread("GnssDataSource").apply { start() }
        handler = Handler(handlerThread!!.looper)

        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER,
            intervalMs,
            0f,
            locationListener,
            handlerThread!!.looper
        )

        // Fallback: FUSED_PROVIDER keeps delivering real positions even when
        // GPS_PROVIDER is replaced by mock test provider. This prevents GPS
        // position starvation that blocks the entire RTK pipeline.
        try {
            locationManager.requestLocationUpdates(
                LocationManager.FUSED_PROVIDER,
                intervalMs,
                0f,
                fusedLocationListener,
                handlerThread!!.looper
            )
            Timber.d("Fused location fallback registered")
        } catch (e: Exception) {
            Timber.w("Fused provider not available: ${e.message}")
        }

        locationManager.registerGnssStatusCallback(gnssStatusCallback, handler!!)
        locationManager.registerGnssMeasurementsCallback(measurementsCallback, handler!!)

        try {
            val navResult = locationManager.registerGnssNavigationMessageCallback(
                object : GnssNavigationMessage.Callback() {
                    override fun onGnssNavigationMessageReceived(event: GnssNavigationMessage) {
                        _navigationMessages.tryEmit(event)
                    }
                    override fun onStatusChanged(status: Int) {
                        Timber.d("NavMsg callback status=%d", status)
                    }
                },
                handler!!
            )
            Timber.d("NavMsg callback registered: result=$navResult")
        } catch (e: Exception) {
            Timber.w(e, "Navigation message callback not supported")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                locationManager.registerAntennaInfoListener(
                    { it.run() },
                    object : GnssAntennaInfo.Listener {
                        override fun onGnssAntennaInfoReceived(antennaInfos: MutableList<GnssAntennaInfo>) {
                            Timber.d("Antenna info received: ${antennaInfos.size} antennas")
                        }
                    }
                )
            } catch (e: Exception) {
                Timber.w("Antenna info not supported")
            }
        }

        Timber.d("GNSS updates started")
    }

    fun stopUpdates() {
        if (!started) return
        started = false

        locationManager.removeUpdates(locationListener)
        locationManager.removeUpdates(fusedLocationListener)
        locationManager.unregisterGnssStatusCallback(gnssStatusCallback)
        locationManager.unregisterGnssMeasurementsCallback(measurementsCallback)

        handlerThread?.quitSafely()
        handlerThread = null
        handler = null

        Timber.d("GNSS updates stopped")
    }
}
