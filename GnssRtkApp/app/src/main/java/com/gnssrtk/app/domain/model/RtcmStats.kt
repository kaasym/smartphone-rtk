package com.gnssrtk.app.domain.model

data class RtcmStats(
    val bytesReceived: Long = 0,
    val bytesPerSecond: Double = 0.0,
    val messageCountByType: Map<Int, Int> = emptyMap(),
    val lastReceivedTime: Long = 0,
    val totalFrames: Int = 0
)
