package com.gnssrtk.app.domain.repository

import com.gnssrtk.app.domain.model.GnssPosition
import kotlinx.coroutines.flow.Flow

interface LogRepository {
    val logMessages: Flow<String>

    fun startRtcmLogging(filename: String)
    fun stopRtcmLogging()
    fun logRtcmData(data: ByteArray)

    fun startRawMeasurementLogging(filename: String)
    fun stopRawMeasurementLogging()

    fun startPositionLogging(filename: String)
    fun stopPositionLogging()
    fun logPosition(position: GnssPosition)

    suspend fun getPositionHistory(startTime: Long, endTime: Long): List<GnssPosition>
    fun addLogMessage(message: String)
}
