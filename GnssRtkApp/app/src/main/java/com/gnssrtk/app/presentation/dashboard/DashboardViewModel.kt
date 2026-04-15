package com.gnssrtk.app.presentation.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gnssrtk.app.data.local.SettingsKeys
import com.gnssrtk.app.data.local.settingsDataStore
import com.gnssrtk.app.domain.model.FixType
import com.gnssrtk.app.domain.model.GnssPosition
import com.gnssrtk.app.domain.model.NtripConfig
import com.gnssrtk.app.domain.model.NtripState
import com.gnssrtk.app.domain.model.RtcmStats
import com.gnssrtk.app.domain.model.RtkSolution
import com.gnssrtk.app.domain.model.SatelliteInfo
import com.gnssrtk.app.service.GnssService
import com.gnssrtk.app.service.GnssServiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DashboardUiState(
    val ntripState: NtripState = NtripState.Disconnected,
    val rtcmStats: RtcmStats = RtcmStats(),
    val position: GnssPosition? = null,
    val fixType: FixType = FixType.NONE,
    val satellitesTracked: Int = 0,
    val satellitesUsed: Int = 0,
    val isRunning: Boolean = false,
    val connectionDuration: Long = 0,
    val mockLocationActive: Boolean = false,
    val rtkSolution: com.gnssrtk.app.domain.model.RtkSolution? = null,
    val gpsAccuracy: Float = 0f
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val application: Application,
    private val serviceState: GnssServiceState
) : AndroidViewModel(application) {

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<DashboardUiState> = combine(
        listOf(
            serviceState.ntripState,
            serviceState.rtcmStats,
            serviceState.position,
            serviceState.fixType,
            serviceState.satellites,
            serviceState.isRunning,
            serviceState.connectionDuration,
            serviceState.mockLocationActive,
            serviceState.rtkSolution,
            serviceState.gpsAccuracy
        )
    ) { values ->
        val sats = values[4] as List<SatelliteInfo>
        DashboardUiState(
            ntripState = values[0] as NtripState,
            rtcmStats = values[1] as RtcmStats,
            position = values[2] as GnssPosition?,
            fixType = values[3] as FixType,
            satellitesTracked = sats.size,
            satellitesUsed = sats.count { it.usedInFix },
            isRunning = values[5] as Boolean,
            connectionDuration = values[6] as Long,
            mockLocationActive = values[7] as Boolean,
            rtkSolution = values[8] as? RtkSolution,
            gpsAccuracy = values[9] as Float
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardUiState())

    // BUG-010: Auto-connect removed — user must explicitly press Connect

    fun connect(config: NtripConfig) {
        viewModelScope.launch {
            val prefs = application.settingsDataStore.data.first()
            val mockEnabled = prefs[SettingsKeys.MOCK_LOCATION] ?: false
            val intent = GnssService.startIntent(application, config, mockEnabled)
            application.startForegroundService(intent)
        }
    }

    fun disconnect() {
        val intent = GnssService.stopIntent(application)
        application.startService(intent)
    }
}
