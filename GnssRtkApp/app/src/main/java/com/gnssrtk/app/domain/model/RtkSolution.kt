package com.gnssrtk.app.domain.model

data class RtkSolution(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val fixType: FixType,
    val satellitesUsed: Int,
    val correctionAge: Float,
    val accuracy: Float,
    val timestamp: Long = System.currentTimeMillis()
)
