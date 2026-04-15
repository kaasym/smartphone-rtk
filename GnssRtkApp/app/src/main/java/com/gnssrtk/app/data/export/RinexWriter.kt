package com.gnssrtk.app.data.export

import android.location.GnssMeasurement
import android.location.GnssMeasurementsEvent
import android.os.Build
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RinexWriter @Inject constructor() {

    fun writeObservationFile(events: List<GnssMeasurementsEvent>, file: File) {
        BufferedWriter(FileWriter(file)).use { w ->
            writeHeader(w)

            for (event in events) {
                writeEpoch(w, event)
            }
        }
    }

    private fun writeHeader(w: BufferedWriter) {
        val sdf = SimpleDateFormat("yyyyMMdd HHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val now = sdf.format(Date())

        w.write(String.format("%-60s%-20s\n", "3.04           OBSERVATION DATA    M (MIXED)", "RINEX VERSION / TYPE"))
        w.write(String.format("%-60s%-20s\n", "GnssRtkApp 1.0                      $now UTC", "PGM / RUN BY / DATE"))
        w.write(String.format("%-60s%-20s\n", "GNSS RTK App                                                ", "MARKER NAME"))
        w.write(String.format("%-60s%-20s\n", "                    GEODETIC                                ", "MARKER TYPE"))
        w.write(String.format("%-60s%-20s\n", "                                                            ", "OBSERVER / AGENCY"))
        w.write(String.format("%-60s%-20s\n", "ANDROID             SMARTPHONE        INTERNAL GNSS         ", "REC # / TYPE / VERS"))
        w.write(String.format("%-60s%-20s\n", "                    INTERNAL                                ", "ANT # / TYPE"))
        w.write(String.format("%-60s%-20s\n", "G    4 C1C L1C D1C S1C                                      ", "SYS / # / OBS TYPES"))
        w.write(String.format("%-60s%-20s\n", "E    4 C1C L1C D1C S1C                                      ", "SYS / # / OBS TYPES"))
        w.write(String.format("%-60s%-20s\n", "R    4 C1C L1C D1C S1C                                      ", "SYS / # / OBS TYPES"))
        w.write(String.format("%-60s%-20s\n", "C    4 C1C L1C D1C S1C                                      ", "SYS / # / OBS TYPES"))
        w.write(String.format("%-60s%-20s\n", "                                                            ", "END OF HEADER"))
    }

    private fun writeEpoch(w: BufferedWriter, event: GnssMeasurementsEvent) {
        val clock = event.clock
        val measurements = event.measurements

        if (measurements.isEmpty()) return

        // Compute GPS time
        val fullBiasNanos = clock.fullBiasNanos
        val timeNanos = clock.timeNanos
        val biasNanos = if (clock.hasBiasNanos()) clock.biasNanos else 0.0

        val gpsTimeNanos = timeNanos - fullBiasNanos - biasNanos.toLong()
        val gpsWeekNanos = 604800L * 1_000_000_000L
        val gpsWeek = (gpsTimeNanos / gpsWeekNanos).toInt()
        val gpsTowNanos = gpsTimeNanos - gpsWeek.toLong() * gpsWeekNanos
        val gpsTowSec = gpsTowNanos / 1e9

        // Convert to calendar for epoch line
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val gpsEpoch = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(1980, 0, 6, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        cal.timeInMillis = gpsEpoch.timeInMillis + (gpsTimeNanos / 1_000_000L)

        val numSats = measurements.size

        // Epoch line
        w.write(String.format(
            Locale.US,
            "> %4d %2d %2d %2d %2d%11.7f  0%3d\n",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000.0,
            numSats
        ))

        // Measurement lines
        for (m in measurements) {
            val satId = getSatId(m)
            val pseudorange = computePseudorange(m, clock)
            val carrierPhase = m.accumulatedDeltaRangeMeters
            val doppler = m.pseudorangeRateMetersPerSecond
            val cn0 = m.cn0DbHz

            w.write(String.format(
                Locale.US,
                "%s%14.3f  %14.3f  %14.3f  %14.3f  \n",
                satId,
                pseudorange,
                carrierPhase,
                doppler.toDouble(),
                cn0.toDouble()
            ))
        }
    }

    private fun getSatId(m: GnssMeasurement): String {
        val prefix = when (m.constellationType) {
            1 -> "G" // GPS
            3 -> "R" // GLONASS
            6 -> "E" // Galileo
            5 -> "C" // BeiDou
            4 -> "J" // QZSS
            2 -> "S" // SBAS
            else -> "X"
        }
        return String.format("%s%02d", prefix, m.svid)
    }

    private fun computePseudorange(m: GnssMeasurement, clock: android.location.GnssClock): Double {
        val SPEED_OF_LIGHT = 299792458.0
        val timeNanos = clock.timeNanos
        val fullBiasNanos = clock.fullBiasNanos
        val biasNanos = if (clock.hasBiasNanos()) clock.biasNanos else 0.0

        val tRxNanos = timeNanos - fullBiasNanos - biasNanos.toLong()

        val gpsWeekNanos = 604800L * 1_000_000_000L
        val tRxModWeek = tRxNanos % gpsWeekNanos

        val tTxNanos = m.receivedSvTimeNanos
        val prNanos = tRxModWeek - tTxNanos
        return prNanos * 1e-9 * SPEED_OF_LIGHT
    }
}
