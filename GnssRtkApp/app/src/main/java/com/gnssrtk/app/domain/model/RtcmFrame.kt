package com.gnssrtk.app.domain.model

data class RtcmFrame(
    val messageType: Int,
    val length: Int,
    val rawData: ByteArray,
    val timestamp: Long = System.currentTimeMillis()
) {
    val messageDescription: String
        get() = when (messageType) {
            in 1071..1077 -> "GPS MSM${messageType - 1070}"
            in 1081..1087 -> "GLONASS MSM${messageType - 1080}"
            in 1091..1097 -> "Galileo MSM${messageType - 1090}"
            in 1121..1127 -> "BeiDou MSM${messageType - 1120}"
            1005 -> "Base Coord (ARP)"
            1006 -> "Base Coord + Height"
            1033 -> "Antenna Descriptor"
            1230 -> "GLO Code-Phase Bias"
            else -> "Type $messageType"
        }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RtcmFrame) return false
        return messageType == other.messageType && timestamp == other.timestamp
    }

    override fun hashCode(): Int = 31 * messageType + timestamp.hashCode()
}
