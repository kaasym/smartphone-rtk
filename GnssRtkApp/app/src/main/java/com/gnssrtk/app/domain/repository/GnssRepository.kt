package com.gnssrtk.app.domain.repository

import android.location.GnssMeasurementsEvent
import com.gnssrtk.app.domain.model.GnssPosition
import com.gnssrtk.app.domain.model.SatelliteInfo
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface GnssRepository {
    val position: StateFlow<GnssPosition?>
    val satellites: StateFlow<List<SatelliteInfo>>
    val rawMeasurements: SharedFlow<GnssMeasurementsEvent>

    fun startUpdates()
    fun stopUpdates()
}
