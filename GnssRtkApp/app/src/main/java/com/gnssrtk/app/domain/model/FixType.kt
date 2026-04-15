package com.gnssrtk.app.domain.model

enum class FixType(val label: String) {
    NONE("No Fix"),
    SPP("SPP"),
    DGNSS("DGNSS"),
    RTK_FLOAT("RTK Float"),
    RTK_FIX("RTK Fix");

    companion object {
        fun fromRtklibStat(stat: Int): FixType = when (stat) {
            1 -> RTK_FIX
            2 -> RTK_FLOAT
            3 -> DGNSS  // SBAS
            4 -> DGNSS
            5 -> SPP
            else -> NONE
        }
    }
}
