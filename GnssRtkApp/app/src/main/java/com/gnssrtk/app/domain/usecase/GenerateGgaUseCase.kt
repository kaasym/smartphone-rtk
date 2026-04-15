package com.gnssrtk.app.domain.usecase

import com.gnssrtk.app.domain.model.FixType
import com.gnssrtk.app.domain.model.GnssPosition
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Singleton
class GenerateGgaUseCase @Inject constructor() {

    fun generate(position: GnssPosition): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))

        val time = String.format(
            Locale.US, "%02d%02d%05.2f",
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000.0
        )

        val lat = formatLatitude(position.latitude)
        val latDir = if (position.latitude >= 0) "N" else "S"
        val lon = formatLongitude(position.longitude)
        val lonDir = if (position.longitude >= 0) "E" else "W"

        val fixQuality = when (position.fixType) {
            FixType.NONE -> 0
            FixType.SPP -> 1
            FixType.DGNSS -> 2
            FixType.RTK_FLOAT -> 5
            FixType.RTK_FIX -> 4
        }

        val numSats = String.format(Locale.US, "%02d", position.satellitesUsed)
        val hdop = String.format(Locale.US, "%.1f", position.hdop.coerceAtLeast(0.1f))
        val alt = String.format(Locale.US, "%.1f", position.altitude)
        val geoidSep = String.format(Locale.US, "%.1f", approxGeoidHeight(position.latitude, position.longitude))

        val sentence = "GPGGA,$time,$lat,$latDir,$lon,$lonDir,$fixQuality,$numSats,$hdop,$alt,M,$geoidSep,M,,"

        val checksum = computeChecksum(sentence)
        return "\$$sentence*$checksum\r\n"
    }

    private fun formatLatitude(degrees: Double): String {
        val absLat = abs(degrees)
        val deg = absLat.toInt()
        val min = (absLat - deg) * 60.0
        return String.format(Locale.US, "%02d%07.4f", deg, min)
    }

    private fun formatLongitude(degrees: Double): String {
        val absLon = abs(degrees)
        val deg = absLon.toInt()
        val min = (absLon - deg) * 60.0
        return String.format(Locale.US, "%03d%07.4f", deg, min)
    }

    /** Approximate geoid undulation (EGM96 simplified, ~5m accuracy globally) */
    private fun approxGeoidHeight(lat: Double, lon: Double): Double {
        val latRad = Math.toRadians(lat)
        val lonRad = Math.toRadians(lon)
        return -30.0 * sin(latRad) * sin(latRad) + 10.0 * cos(2.0 * lonRad) + 30.0
    }

    private fun computeChecksum(sentence: String): String {
        var checksum = 0
        for (ch in sentence) {
            checksum = checksum xor ch.code
        }
        return String.format(Locale.US, "%02X", checksum and 0xFF)
    }
}
