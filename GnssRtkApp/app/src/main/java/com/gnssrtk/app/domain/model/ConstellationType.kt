package com.gnssrtk.app.domain.model

import androidx.compose.ui.graphics.Color

enum class ConstellationType(
    val label: String,
    val color: Color,
    val gnssId: Int
) {
    GPS("GPS", Color(0xFF2196F3), 1),
    SBAS("SBAS", Color(0xFF9E9E9E), 2),
    GLONASS("GLONASS", Color(0xFFF44336), 3),
    QZSS("QZSS", Color(0xFF9C27B0), 4),
    BEIDOU("BeiDou", Color(0xFFFF9800), 5),
    GALILEO("Galileo", Color(0xFF4CAF50), 6),
    IRNSS("IRNSS", Color(0xFF795548), 7),
    UNKNOWN("Unknown", Color(0xFF607D8B), 0);

    companion object {
        fun fromGnssId(id: Int): ConstellationType =
            entries.find { it.gnssId == id } ?: UNKNOWN
    }
}
