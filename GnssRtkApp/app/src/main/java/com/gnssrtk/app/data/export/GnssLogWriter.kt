package com.gnssrtk.app.data.export

import android.location.GnssMeasurementsEvent
import android.os.Build
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GnssLogWriter @Inject constructor() {

    private var writer: BufferedWriter? = null

    fun start(file: File) {
        writer = BufferedWriter(FileWriter(file))
        writer?.write("# Google GnssLogger compatible format\n")
        writer?.write("# Version: GnssRtkApp 1.0\n")
        writer?.write(HEADER + "\n")
        writer?.flush()
    }

    fun writeMeasurements(event: GnssMeasurementsEvent) {
        val clock = event.clock
        val w = writer ?: return

        for (m in event.measurements) {
            val line = String.format(
                Locale.US,
                "Raw,%d,%d,%d,%d,%.9f,%.9f,%.9f,%d,%d,%d,%.1f,%.9f,%.6f,%d,%.9f,%.9f,%d,%.1f,%.6f",
                clock.timeNanos,
                clock.fullBiasNanos,
                if (clock.hasBiasNanos()) (clock.biasNanos * 1e9).toLong() else 0L,
                if (clock.hasBiasUncertaintyNanos()) (clock.biasUncertaintyNanos * 1e9).toLong() else 0L,
                0.0, // DriftNanosPerSecond
                0.0, // DriftUncertainty
                0.0, // HardwareClockDiscontinuityCount
                m.svid,
                m.timeOffsetNanos.toLong(),
                m.state,
                m.receivedSvTimeNanos.toDouble(),
                m.receivedSvTimeUncertaintyNanos.toDouble(),
                m.cn0DbHz.toDouble(),
                m.pseudorangeRateMetersPerSecond.toLong(),
                m.pseudorangeRateUncertaintyMetersPerSecond.toDouble(),
                m.accumulatedDeltaRangeMeters,
                m.accumulatedDeltaRangeState,
                m.accumulatedDeltaRangeUncertaintyMeters.toDouble(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && m.hasCarrierFrequencyHz())
                    m.carrierFrequencyHz.toDouble() else 0.0
            )
            w.write(line + "\n")
        }
        w.flush()
    }

    fun stop() {
        writer?.close()
        writer = null
    }

    companion object {
        private const val HEADER = "Raw,utcTimeMillis,TimeNanos,FullBiasNanos,BiasNanos," +
                "BiasUncertaintyNanos,DriftNanosPerSecond,DriftUncertaintyNanosPerSecond," +
                "HardwareClockDiscontinuityCount,Svid,TimeOffsetNanos,State," +
                "ReceivedSvTimeNanos,ReceivedSvTimeUncertaintyNanos,Cn0DbHz," +
                "PseudorangeRateMetersPerSecond,PseudorangeRateUncertaintyMetersPerSecond," +
                "AccumulatedDeltaRangeMeters,AccumulatedDeltaRangeState," +
                "AccumulatedDeltaRangeUncertaintyMeters,CarrierFrequencyHz"
    }
}
