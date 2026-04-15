package com.gnssrtk.app.domain.model

data class SatelliteInfo(
    val svid: Int,
    val constellation: ConstellationType,
    val cn0: Float,
    val elevation: Float,
    val azimuth: Float,
    val usedInFix: Boolean,
    val hasCarrierFrequency: Boolean = false,
    val carrierFrequencyHz: Float = 0f,
    val isL5: Boolean = false
) {
    val displayId: String
        get() = "${constellation.label[0]}$svid"
}
