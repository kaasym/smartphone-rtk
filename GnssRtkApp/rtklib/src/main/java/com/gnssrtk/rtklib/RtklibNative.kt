package com.gnssrtk.rtklib

object RtklibNative {

    init {
        System.loadLibrary("rtklib_jni")
    }

    /* Must match PMODE_* in rtklib.h */
    const val MODE_SPP = 0       /* PMODE_SINGLE */
    const val MODE_DGPS = 1      /* PMODE_DGPS */
    const val MODE_KINEMATIC = 2 /* PMODE_KINEMA */
    const val MODE_STATIC = 3    /* PMODE_STATIC */

    const val SYS_GPS = 0x01
    const val SYS_GLO = 0x04
    const val SYS_GAL = 0x08
    const val SYS_CMP = 0x20
    const val SYS_QZS = 0x02

    const val SOL_NONE = 0
    const val SOL_FIX = 1
    const val SOL_FLOAT = 2
    const val SOL_SBAS = 3
    const val SOL_DGPS = 4
    const val SOL_SINGLE = 5
    const val SOL_PPP = 6

    /** Initialize RTK session. Returns 0 on success. */
    external fun init(mode: Int, elevationMask: Double, numFrequencies: Int): Int

    /** Feed RTCM3 binary data. Returns number of decoded messages. */
    external fun inputRtcm(data: ByteArray, len: Int): Int

    /** Add one satellite observation for the current epoch. */
    external fun inputObservation(
        sat: Int, sys: Int, timeSec: Double, week: Int,
        pseudorangeL1: Double, carrierphaseL1: Double, dopplerL1: Double, cn0L1: Double,
        pseudorangeL5: Double, carrierphaseL5: Double, dopplerL5: Double, cn0L5: Double
    ): Int

    /** Clear observation buffer for new epoch. */
    external fun clearObservations()

    /** Compute RTK solution. Returns [lat, lon, alt, fixType, nSats, age, accuracy] or null. */
    external fun solve(): DoubleArray?

    /** Feed raw navigation message subframe data for ephemeris decoding.
     *  Returns 1 if ephemeris was updated, 0 otherwise. */
    external fun inputNavigation(svid: Int, sys: Int, type: Int, data: ByteArray, len: Int): Int

    /** Release all resources. */
    external fun destroy()
}
