package com.gnssrtk.app.data.rtk

import android.location.GnssMeasurement
import android.location.GnssMeasurementsEvent
import android.location.GnssNavigationMessage
import android.location.GnssStatus
import com.gnssrtk.app.domain.model.FixType
import com.gnssrtk.app.domain.model.RtkSolution
import com.gnssrtk.rtklib.RtklibNative
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RtkEngine @Inject constructor() {

    private var initialized = false
    private val L5_FREQ_RANGE = 1170e6..1180e6
    private val BDS_B1I_FREQ = 1561.098e6
    private val BDS_B1C_FREQ = 1575.42e6
    private val BDS_B1I_RANGE = 1559e6..1563e6  // B1I ± 2 MHz

    fun start(mode: Int = RtklibNative.MODE_KINEMATIC, elevationMask: Double = 10.0, numFreq: Int = 1) {
        if (initialized) destroy()
        val result = RtklibNative.init(mode, elevationMask, numFreq)
        initialized = result == 0
        if (initialized) {
            Timber.d("RTK Engine started: mode=$mode, elMask=$elevationMask, nFreq=$numFreq")
        } else {
            Timber.e("RTK Engine init failed: $result")
        }
    }

    fun inputRtcm(data: ByteArray): Int {
        if (!initialized) return -1
        return RtklibNative.inputRtcm(data, data.size)
    }

    fun processEpoch(event: GnssMeasurementsEvent): RtkSolution? {
        if (!initialized) return null

        val clock = event.clock
        val measurements = event.measurements

        if (measurements.isEmpty()) return null

        // Compute GPS time from GnssClock
        if (!clock.hasFullBiasNanos()) {
            Timber.d("RTK: no fullBiasNanos available — GPS clock not synced yet")
            return null
        }
        val fullBiasNanos = clock.fullBiasNanos
        val biasNanos = if (clock.hasBiasNanos()) clock.biasNanos else 0.0
        val timeNanos = clock.timeNanos

        // GPS time in nanoseconds since GPS epoch (Jan 6, 1980)
        val gpsTimeNanos = timeNanos - fullBiasNanos - biasNanos.toLong()

        // GPS week and time-of-week
        val gpsWeekNanos = 604800_000_000_000L // one week in ns
        val week = (gpsTimeNanos / gpsWeekNanos).toInt()
        val towNanos = gpsTimeNanos % gpsWeekNanos
        val towSec = towNanos / 1_000_000_000.0

        Timber.d("RTK: epoch week=$week tow=%.3f nMeas=${measurements.size}", towSec)

        RtklibNative.clearObservations()

        var obsCount = 0
        // Group by satellite to handle L1 + L5
        val satMeasurements = measurements.groupBy { it.svid to it.constellationType }

        for ((key, meas) in satMeasurements) {
            val (svid, constType) = key
            val sys = androidConsTypeToRtklib(constType)
            if (sys == 0) continue

            val sat = svidToRtklibSat(svid, sys)
            if (sat <= 0) continue

            var prL1 = 0.0; var cpL1 = 0.0; var dpL1 = 0.0; var cn0L1 = 0.0
            var prL5 = 0.0; var cpL5 = 0.0; var dpL5 = 0.0; var cn0L5 = 0.0

            for (m in meas) {
                if (!isValidMeasurement(m)) {
                    Timber.v("RTK: skip svid=$svid sys=$sys state=0x${m.state.toString(16)} (TOW not decoded)")
                    continue
                }


                val pseudorange = computePseudorange(m, gpsTimeNanos, constType)
                if (pseudorange <= 0.0) {
                    Timber.v("RTK: skip svid=$svid pseudorange=%.0f (invalid travel time)", pseudorange)
                }
                if (pseudorange <= 0.0) continue

                // GLONASS: FDMA inter-frequency bias issues on Mediatek → pseudorange only.
                val carrierPhase = if (hasValidCarrierPhase(m) &&
                    constType != GnssStatus.CONSTELLATION_GLONASS) {
                    m.accumulatedDeltaRangeMeters / getWavelength(m, constType)
                } else 0.0

                val freq = if (m.hasCarrierFrequencyHz()) m.carrierFrequencyHz.toDouble() else 0.0
                val isL5 = freq in L5_FREQ_RANGE

                // BeiDou: process B1I and B1C both. B1C (processed after B1I in
                // frequency order) overwrites B1I when it has valid carrier phase.
                // Otherwise B1I pseudorange remains. Base sends B1C (after MSM fix).



                if (isL5) {
                    // Keep measurement with valid carrier phase; if both valid, prefer higher CN0
                    if (cpL5 == 0.0 || (carrierPhase != 0.0 && m.cn0DbHz > cn0L5)) {
                        prL5 = pseudorange
                        cpL5 = carrierPhase
                        dpL5 = m.pseudorangeRateMetersPerSecond
                        cn0L5 = m.cn0DbHz
                    }
                } else {
                    // Keep measurement with valid carrier phase; if both valid, prefer higher CN0.
                    // Critical: Mediatek provides multiple L1 signals per satellite (L1 C/A, L1C, B1I, B1C).
                    // Some have valid ADR, some don't. Without this guard, a later measurement
                    // with adrState=0x10 (no VALID) overwrites a valid carrier phase with 0.0.
                    if (cpL1 == 0.0 || (carrierPhase != 0.0 && m.cn0DbHz > cn0L1)) {
                        prL1 = pseudorange
                        cpL1 = carrierPhase
                        dpL1 = m.pseudorangeRateMetersPerSecond
                        cn0L1 = m.cn0DbHz
                    }
                }
            }

            if (prL1 > 0.0 || prL5 > 0.0) {
                // With nf=1 (L1 only), don't send L5 — RTKLIB ignores it but
                // the obs.code mismatch (rover L5I vs base L5Q) can cause
                // confusing debug output and wastes observation slots.
                RtklibNative.inputObservation(
                    sat, sys, towSec, week,
                    prL1, cpL1, dpL1, cn0L1,
                    0.0, 0.0, 0.0, 0.0  // L5 zeroed — nf=1 only uses L1
                )
                obsCount++
            }
        }

        if (obsCount == 0) {
            Timber.d("RTK: no valid observations in epoch")
            return null
        }

        Timber.d("RTK: solving with $obsCount observations")
        val result = RtklibNative.solve()
        if (result == null) {
            Timber.d("RTK: solve() returned null")
            return null
        }

        val fixType = when (result[3].toInt()) {
            RtklibNative.SOL_FIX -> FixType.RTK_FIX
            RtklibNative.SOL_FLOAT -> FixType.RTK_FLOAT
            RtklibNative.SOL_DGPS -> FixType.DGNSS
            RtklibNative.SOL_SINGLE, RtklibNative.SOL_SBAS -> FixType.SPP
            else -> FixType.NONE
        }

        Timber.d("RTK: stat=${result[3].toInt()} fix=$fixType lat=${result[0]} lon=${result[1]} nsat=${result[4].toInt()} age=${result[5]} acc=${result[6]}")

        // Only return solution if we got a valid position
        if (result[0] == 0.0 && result[1] == 0.0) {
            Timber.d("RTK: position is 0,0 — no valid solution")
            return null
        }

        return RtkSolution(
            latitude = result[0],
            longitude = result[1],
            altitude = result[2],
            fixType = fixType,
            satellitesUsed = result[4].toInt(),
            correctionAge = result[5].toFloat(),
            accuracy = result[6].toFloat()
        )
    }

    fun inputNavigationMessage(navMsg: GnssNavigationMessage) {
        if (!initialized) return

        val sys = when (navMsg.type and 0xFF00) {
            GnssNavigationMessage.TYPE_GPS_L1CA and 0xFF00 -> RtklibNative.SYS_GPS
            GnssNavigationMessage.TYPE_GLO_L1CA and 0xFF00 -> RtklibNative.SYS_GLO
            GnssNavigationMessage.TYPE_GAL_I and 0xFF00 -> RtklibNative.SYS_GAL
            GnssNavigationMessage.TYPE_BDS_D1 and 0xFF00 -> RtklibNative.SYS_CMP
            else -> 0
        }
        if (sys == 0) return

        val data = navMsg.data
        try {
            RtklibNative.inputNavigation(navMsg.svid, sys, navMsg.type, data, data.size)
        } catch (e: Exception) {
            Timber.e(e, "inputNavigation failed")
        }
    }

    fun destroy() {
        if (initialized) {
            RtklibNative.destroy()
            initialized = false
            Timber.d("RTK Engine destroyed")
        }
    }

    val isInitialized: Boolean get() = initialized

    private fun isValidMeasurement(m: GnssMeasurement): Boolean {
        val state = m.state
        // Accept if TOW is decoded or known (standard check)
        if ((state and GnssMeasurement.STATE_TOW_DECODED) != 0) return true
        if ((state and GnssMeasurement.STATE_TOW_KNOWN) != 0) return true
        // For GLONASS: accept if TOD is decoded or known
        if ((state and GnssMeasurement.STATE_GLO_TOD_DECODED) != 0) return true
        if ((state and GnssMeasurement.STATE_GLO_TOD_KNOWN) != 0) return true
        // Mediatek chipsets (e.g. Dimensity) may not set standard TOW flags for
        // BeiDou/GLONASS but still provide valid receivedSvTimeNanos.
        // Accept if we have at least CODE_LOCK + BIT_SYNC — pseudorange validation
        // in computePseudorange() will catch invalid measurements.
        if ((state and GnssMeasurement.STATE_CODE_LOCK) != 0 &&
            (state and GnssMeasurement.STATE_BIT_SYNC) != 0) return true
        return false
    }

    private fun hasValidCarrierPhase(m: GnssMeasurement): Boolean {
        val adrState = m.accumulatedDeltaRangeState
        // ADR_STATE_VALID must be set and ADR must be non-zero.
        // CYCLE_SLIP is acceptable — RTKLIB handles slips via its own detection.
        // RESET means the accumulation restarted — still usable, RTKLIB will detect the slip.
        return (adrState and GnssMeasurement.ADR_STATE_VALID) != 0 &&
               m.accumulatedDeltaRangeMeters != 0.0
    }

    private fun computePseudorange(m: GnssMeasurement, gpsTimeNanos: Long, constType: Int): Double {
        val gpsWeekNanos = 604800_000_000_000L
        val gpsDayNanos = 86400_000_000_000L
        val tTxNanos = m.receivedSvTimeNanos
        val tRxWeekNanos = gpsTimeNanos % gpsWeekNanos

        // Try multiple time bases — chipsets vary in what they report for each constellation.
        // Pick the first one that yields a valid GNSS travel time (50-120ms).
        val candidates = mutableListOf<Long>()

        // 1. GPS week modulo (GPS, Galileo, QZSS, and some chipsets for all constellations)
        var dt = tRxWeekNanos - tTxNanos
        if (dt < 0) dt += gpsWeekNanos
        candidates.add(dt)

        when (constType) {
            GnssStatus.CONSTELLATION_GLONASS -> {
                // 2. GLONASS day modulo (standard: receivedSvTimeNanos is time-of-day)
                val leapSeconds = 18L
                val glonassOffsetNanos = (3 * 3600L - leapSeconds) * 1_000_000_000L
                val tRxDayNanos = (gpsTimeNanos + glonassOffsetNanos) % gpsDayNanos
                var dtGlo = tRxDayNanos - tTxNanos
                if (dtGlo < 0) dtGlo += gpsDayNanos
                candidates.add(dtGlo)
            }
            GnssStatus.CONSTELLATION_BEIDOU -> {
                // 2. BDS with 14s offset (standard: BDS time = GPS time - 14s)
                val bdsGpsOffsetNanos = 14_000_000_000L
                var dtBds = tRxWeekNanos - (tTxNanos + bdsGpsOffsetNanos)
                if (dtBds < 0) dtBds += gpsWeekNanos
                candidates.add(dtBds)
            }
        }

        // Pick first valid candidate (50-120ms travel time)
        for (candidate in candidates) {
            val travelTimeMs = candidate / 1_000_000.0
            if (travelTimeMs in 50.0..120.0) {
                return candidate * 1e-9 * SPEED_OF_LIGHT
            }
        }
        return 0.0
    }

    private fun getWavelength(m: GnssMeasurement, constType: Int): Double {
        if (m.hasCarrierFrequencyHz() && m.carrierFrequencyHz > 0) {
            return SPEED_OF_LIGHT / m.carrierFrequencyHz
        }
        // Default L1 wavelength
        return SPEED_OF_LIGHT / L1_FREQ
    }

    private fun androidConsTypeToRtklib(type: Int): Int = when (type) {
        GnssStatus.CONSTELLATION_GPS -> RtklibNative.SYS_GPS
        GnssStatus.CONSTELLATION_GLONASS -> RtklibNative.SYS_GLO
        GnssStatus.CONSTELLATION_GALILEO -> RtklibNative.SYS_GAL
        GnssStatus.CONSTELLATION_BEIDOU -> RtklibNative.SYS_CMP
        GnssStatus.CONSTELLATION_QZSS -> RtklibNative.SYS_QZS
        else -> 0
    }

    private fun svidToRtklibSat(svid: Int, sys: Int): Int {
        // RTKLIB satno() equivalent: convert system+prn to continuous satellite number
        return when (sys) {
            RtklibNative.SYS_GPS -> svid                    // GPS: 1-32
            RtklibNative.SYS_GLO -> svid + 32               // GLONASS: 33-59
            RtklibNative.SYS_GAL -> svid + 59               // Galileo: 60-95
            RtklibNative.SYS_QZS -> svid + 192              // QZSS
            RtklibNative.SYS_CMP -> svid + 105              // BeiDou
            else -> -1
        }
    }

    companion object {
        private const val SPEED_OF_LIGHT = 299792458.0
        private const val L1_FREQ = 1575.42e6
    }
}
