package com.gnssrtk.app.service

import com.gnssrtk.app.domain.model.FixType
import com.gnssrtk.app.domain.model.GnssPosition
import com.gnssrtk.app.domain.model.NtripState
import com.gnssrtk.app.domain.model.RtcmStats
import com.gnssrtk.app.domain.model.RtkSolution
import com.gnssrtk.app.domain.model.SatelliteInfo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GnssServiceState @Inject constructor() {

    private val _ntripState = MutableStateFlow<NtripState>(NtripState.Disconnected)
    val ntripState: StateFlow<NtripState> = _ntripState.asStateFlow()

    private val _rtcmStats = MutableStateFlow(RtcmStats())
    val rtcmStats: StateFlow<RtcmStats> = _rtcmStats.asStateFlow()

    private val _position = MutableStateFlow<GnssPosition?>(null)
    val position: StateFlow<GnssPosition?> = _position.asStateFlow()

    private val _satellites = MutableStateFlow<List<SatelliteInfo>>(emptyList())
    val satellites: StateFlow<List<SatelliteInfo>> = _satellites.asStateFlow()

    private val _fixType = MutableStateFlow(FixType.NONE)
    val fixType: StateFlow<FixType> = _fixType.asStateFlow()

    private val _rtkSolution = MutableStateFlow<RtkSolution?>(null)
    val rtkSolution: StateFlow<RtkSolution?> = _rtkSolution.asStateFlow()

    private val _logMessages = MutableSharedFlow<String>(replay = 100, extraBufferCapacity = 500)
    val logMessages: SharedFlow<String> = _logMessages.asSharedFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _connectionDuration = MutableStateFlow(0L)
    val connectionDuration: StateFlow<Long> = _connectionDuration.asStateFlow()

    private val _mockLocationActive = MutableStateFlow(false)
    val mockLocationActive: StateFlow<Boolean> = _mockLocationActive.asStateFlow()

    private val _gpsAccuracy = MutableStateFlow(0f)
    val gpsAccuracy: StateFlow<Float> = _gpsAccuracy.asStateFlow()

    fun updateNtripState(state: NtripState) { _ntripState.value = state }
    fun updateRtcmStats(stats: RtcmStats) { _rtcmStats.value = stats }
    fun updatePosition(position: GnssPosition) { _position.value = position }
    fun updateSatellites(sats: List<SatelliteInfo>) { _satellites.value = sats }
    fun updateFixType(fix: FixType) { _fixType.value = fix }
    fun updateRtkSolution(sol: RtkSolution?) { _rtkSolution.value = sol }
    fun updateIsRunning(running: Boolean) { _isRunning.value = running }
    fun updateConnectionDuration(ms: Long) { _connectionDuration.value = ms }
    fun updateMockLocationActive(active: Boolean) { _mockLocationActive.value = active }
    fun updateGpsAccuracy(accuracy: Float) { _gpsAccuracy.value = accuracy }

    /** Atomic update of position + fix type to avoid observers seeing inconsistent state */
    fun updatePositionAndFix(position: GnssPosition, fix: FixType) {
        _fixType.value = fix
        _position.value = position
    }

    fun log(message: String) {
        _logMessages.tryEmit("[${System.currentTimeMillis()}] $message")
    }
}
