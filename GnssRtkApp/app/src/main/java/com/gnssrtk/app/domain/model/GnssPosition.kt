package com.gnssrtk.app.domain.model

data class GnssPosition(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val accuracy: Float,
    val speed: Float = 0f,
    val bearing: Float = 0f,
    val timestamp: Long = System.currentTimeMillis(),
    val fixType: FixType = FixType.SPP,
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val hdop: Float = 0f,
    val correctionAge: Float = -1f,
    val baseDistance: Double = -1.0,
    val barometricAltitude: Double = Double.NaN
)
