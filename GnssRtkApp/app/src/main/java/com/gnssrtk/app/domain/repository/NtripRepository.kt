package com.gnssrtk.app.domain.repository

import com.gnssrtk.app.domain.model.NtripConfig
import com.gnssrtk.app.domain.model.NtripState
import com.gnssrtk.app.domain.model.RtcmFrame
import com.gnssrtk.app.domain.model.RtcmStats
import com.gnssrtk.app.domain.model.SourceTableEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface NtripRepository {
    val state: StateFlow<NtripState>
    val rtcmStats: StateFlow<RtcmStats>
    val rtcmFrames: Flow<RtcmFrame>
    val rawRtcmData: Flow<ByteArray>

    suspend fun connect(config: NtripConfig)
    suspend fun disconnect()
    suspend fun fetchSourceTable(host: String, port: Int): List<SourceTableEntry>
    fun updateGga(gga: String)
}
