package com.gnssrtk.app.data.gnss

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import com.gnssrtk.app.domain.model.GnssPosition
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MockLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val prefs = context.getSharedPreferences("mock_location_state", Context.MODE_PRIVATE)
    private var active = false

    init {
        // Clean up leftover test provider from a previous crash/force-stop.
        // Check persistent flag — if mock was active when process died,
        // the GPS_PROVIDER is stuck as dead test provider (no locations injected).
        // This kills GPS for ALL apps on the device.
        val wasActive = prefs.getBoolean(KEY_MOCK_WAS_ACTIVE, false)
        if (wasActive) {
            Timber.w("Mock was active when app last exited — forcing cleanup!")
        }
        cleanupTestProvider()
    }

    /**
     * Aggressively removes any leftover test provider for GPS_PROVIDER.
     * Called at init and also externally by GnssService for extra safety.
     */
    fun cleanupTestProvider() {
        try {
            locationManager.removeTestProvider(LocationManager.GPS_PROVIDER)
            Timber.d("Cleaned up leftover mock location provider")
        } catch (e: SecurityException) {
            Timber.w("Cannot remove test provider (not mock location app?): ${e.message}")
        } catch (_: IllegalArgumentException) {
            // No leftover provider — normal case
        } catch (e: Exception) {
            Timber.w("Test provider cleanup failed: ${e.message}")
        }
        prefs.edit().putBoolean(KEY_MOCK_WAS_ACTIVE, false).apply()
        active = false
    }

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (active) return true
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                locationManager.addTestProvider(
                    LocationManager.GPS_PROVIDER,
                    false, false, false, false,
                    true, true, true,
                    ProviderProperties.POWER_USAGE_LOW,
                    ProviderProperties.ACCURACY_FINE
                )
            } else {
                @Suppress("DEPRECATION")
                locationManager.addTestProvider(
                    LocationManager.GPS_PROVIDER,
                    false, false, false, false,
                    true, true, true,
                    android.location.Criteria.POWER_LOW,
                    android.location.Criteria.ACCURACY_FINE
                )
            }
            locationManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
            active = true
            // Persist that mock is active — survives process death
            prefs.edit().putBoolean(KEY_MOCK_WAS_ACTIVE, true).apply()
            Timber.d("Mock location provider started")
            true
        } catch (e: SecurityException) {
            Timber.e(e, "App not selected as mock location provider in Developer Options!")
            false
        } catch (e: Exception) {
            Timber.e(e, "Failed to start mock location provider")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun setLocation(position: GnssPosition) {
        if (!active) return
        try {
            val location = Location(LocationManager.GPS_PROVIDER).apply {
                latitude = position.latitude
                longitude = position.longitude
                altitude = position.altitude
                accuracy = position.accuracy
                speed = position.speed
                bearing = position.bearing
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()

                extras = Bundle().apply {
                    putString("fix_type", position.fixType.name)
                    putFloat("correction_age", position.correctionAge)
                    putInt("num_satellites_used", position.satellitesUsed)
                    putDouble("base_distance", position.baseDistance)
                }
            }
            locationManager.setTestProviderLocation(LocationManager.GPS_PROVIDER, location)
        } catch (e: Exception) {
            Timber.e(e, "Failed to set mock location")
            // If injection fails, the test provider might be dead — stop cleanly
            stop()
        }
    }

    fun stop() {
        if (!active) return
        try {
            locationManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false)
            locationManager.removeTestProvider(LocationManager.GPS_PROVIDER)
            Timber.d("Mock location provider stopped")
        } catch (e: Exception) {
            Timber.e(e, "Failed to stop mock location provider — forcing cleanup")
            // Force cleanup even if normal stop failed
            try {
                locationManager.removeTestProvider(LocationManager.GPS_PROVIDER)
            } catch (_: Exception) { }
        }
        active = false
        prefs.edit().putBoolean(KEY_MOCK_WAS_ACTIVE, false).apply()
    }

    val isActive: Boolean get() = active

    companion object {
        private const val KEY_MOCK_WAS_ACTIVE = "mock_was_active"
    }
}
