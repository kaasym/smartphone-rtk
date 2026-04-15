#include <jni.h>
#include <string.h>
#include <stdlib.h>
#include <math.h>
#include <pthread.h>
#include <android/log.h>
#include "rtklib/rtklib.h"

#define LOG_TAG "RTKLIB_JNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

typedef struct {
    rtk_t rtk;
    nav_t nav;
    obs_t obs;
    rtcm_t rtcm;
    sol_t sol;
    int initialized;
    /* GPS subframe collection: 3 subframes × 30 bytes per satellite */
    unsigned char subfrm[MAXSAT][90];
    unsigned char subfrm_flags[MAXSAT]; /* bit 0=sf1, 1=sf2, 2=sf3 */
    /* Galileo I/NAV page collection: 5 word types × 16 bytes at 128-bit offsets */
    unsigned char gal_pages[MAXSAT][80]; /* 5 × 128 bits = 80 bytes */
    unsigned char gal_page_flags[MAXSAT]; /* bit 0-4 = word types 1-5 */
} rtk_session_t;

static rtk_session_t session = {0};
static pthread_mutex_t session_mutex = PTHREAD_MUTEX_INITIALIZER; /* BUG-001 */

/* Track previous rover carrier phase per satellite to detect phase resets.
 * Mediatek chipsets intermittently provide carrier phase (valid → 0 → valid).
 * Each restart has a new phase reference. Without LLI, RTKLIB won't detect
 * the slip and accumulates wrong ambiguities → position diverges. */
static double prev_rover_L1[MAXSAT] = {0};  /* previous L1 carrier phase (cycles) */

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_init(JNIEnv *env, jobject thiz,
        jint mode, jdouble elMask, jint nFreq) {
    prcopt_t prcopt = prcopt_default;
    solopt_t solopt = solopt_default;

    prcopt.mode = (int)mode;         /* PMODE_SINGLE=0, PMODE_DGPS=1, PMODE_KINEMA=2, PMODE_STATIC=3 */
    prcopt.nf = (int)nFreq;          /* number of frequencies (1=L1, 2=L1+L5) */
    prcopt.elmin = (double)elMask * D2R;
    /* Multi-GNSS for SPP (need enough sats for NX=8 = 4 pos + 4 clock offsets).
       DGPS DD will naturally use only GPS since selsat() picks common sats only
       and base currently sends GPS-only RTCM */
    prcopt.navsys = SYS_GPS | SYS_GLO | SYS_GAL | SYS_CMP | SYS_QZS;
    prcopt.ionoopt = IONOOPT_BRDC;
    prcopt.tropopt = TROPOPT_SAAS;
    prcopt.dynamics = 0;
    prcopt.tidecorr = 0;
    prcopt.posopt[4] = 0; /* no RAIM FDE */
    prcopt.outsingle = 1; /* output SPP solution when DGNSS fails */

    /* Android measurement error model.
       Pseudoranges are much noisier than dedicated receivers (~3-10m vs 0.3m).
       Carrier phase is available but with frequent cycle slips.
       err[0]=base (m), err[1]=elevation-dependent (m/sin(el)),
       err[2]=SNR-dependent, err[3]=base for carrier (m) */
    prcopt.err[0] = 100.0; /* pseudorange base error (m) */
    prcopt.err[1] = 0.01;  /* elevation-dependent (m) — relaxed for Android */
    prcopt.err[2] = 0.01;  /* SNR-dependent (m) */

    /* RTK: Fix & Hold AR — once ambiguities are fixed, hold them to survive
       Android's frequent cycle slips. Falls back to float/SPP via outsingle=1.
       GLONASS AR off (inter-frequency bias issues), BeiDou AR off (conservative) */
    prcopt.modear = 3;     /* AR mode: 3=fix-and-hold */
    prcopt.glomodear = 0;  /* GLONASS AR: off */
    prcopt.bdsmodear = 0;  /* BeiDou AR: off */

    /* Default base station position (ECEF WGS84, metres).
       NOTE: Set these to your own base station position before building.
       The RTCM 1006 message on the NTRIP stream will also deliver this
       dynamically; these hardcoded values are only the initial fallback
       until the first 1006 message is received. Determine your own base
       position via 24 h static observation + PPP (e.g. CSRS-PPP).
       Must be set on prcopt BEFORE rtkinit, because rtkpos() reads
       opt->rb[] to set rtk->rb[] on every call. */
    prcopt.rb[0] = 0.0; /* <BASE_ECEF_X> */
    prcopt.rb[1] = 0.0; /* <BASE_ECEF_Y> */
    prcopt.rb[2] = 0.0; /* <BASE_ECEF_Z> */

    memset(&session, 0, sizeof(rtk_session_t));

    rtkinit(&session.rtk, &prcopt);
    session.nav.eph = (eph_t *)calloc(MAXSAT * 2, sizeof(eph_t));
    session.nav.n = 0;
    session.nav.nmax = MAXSAT * 2;
    session.nav.geph = (geph_t *)calloc(MAXPRNGLO, sizeof(geph_t));
    session.nav.ng = 0;
    session.nav.ngmax = MAXPRNGLO;
    session.obs.data = (obsd_t *)calloc(MAXOBS, sizeof(obsd_t));
    session.obs.n = 0;
    session.obs.nmax = MAXOBS;

    init_rtcm(&session.rtcm);
    memset(prev_rover_L1, 0, sizeof(prev_rover_L1));
    session.initialized = 1;

    LOGI("RTKLIB initialized: mode=%d, nf=%d, elMask=%.1f deg, opt.rb=[%.3f,%.3f,%.3f]",
         prcopt.mode, prcopt.nf, elMask,
         session.rtk.opt.rb[0], session.rtk.opt.rb[1], session.rtk.opt.rb[2]);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_inputRtcm(JNIEnv *env, jobject thiz,
        jbyteArray data, jint len) {
    if (!session.initialized) return -1;
    pthread_mutex_lock(&session_mutex);

    jbyte *buf = (*env)->GetByteArrayElements(env, data, NULL);
    if (!buf) { pthread_mutex_unlock(&session_mutex); return -1; }

    int count = 0;
    for (int i = 0; i < len; i++) {
        int ret = input_rtcm3(&session.rtcm, (unsigned char)buf[i]);
        /* log all positive returns except frequent obs (1) */
        if (ret > 1) {
            LOGI("RTCM ret=%d sta.pos=[%.1f,%.1f,%.1f]", ret,
                 session.rtcm.sta.pos[0], session.rtcm.sta.pos[1], session.rtcm.sta.pos[2]);
        }
        /* Always check if station position was updated */
        if (session.rtcm.sta.pos[0] != 0.0 && session.rtk.opt.rb[0] == 0.0) {
            session.rtk.opt.rb[0] = session.rtcm.sta.pos[0];
            session.rtk.opt.rb[1] = session.rtcm.sta.pos[1];
            session.rtk.opt.rb[2] = session.rtcm.sta.pos[2];
            LOGI("Station pos set from sta: ECEF %.4f %.4f %.4f",
                 session.rtk.opt.rb[0], session.rtk.opt.rb[1], session.rtk.opt.rb[2]);
        }
        if (ret == 1) {
            /* store base station observations */
            LOGI("RTCM obs: %d satellites", session.rtcm.obs.n);
            count++;
        } else if (ret == 2) {
            /* ephemeris */
            int sat = session.rtcm.ephsat;
            if (sat > 0 && sat <= MAXSAT) {
                int sys = satsys(sat, NULL);
                if (sys == SYS_GLO) {
                    session.nav.geph[sat - 1] = session.rtcm.nav.geph[sat - 1];
                    session.nav.ng = MAXPRNGLO;
                    LOGI("RTCM ephemeris GLO: sat=%d", sat);
                } else {
                    session.nav.eph[sat - 1] = session.rtcm.nav.eph[sat - 1];
                    session.nav.n = MAXSAT * 2; /* ensure RTKLIB scans all slots */
                    LOGI("RTCM ephemeris: sat=%d sys=0x%02x nav.n=%d", sat, sys, session.nav.n);
                }
            }
            count++;
        } else if (ret >= 5) {
            /* station info (ret=5: antenna pos, ret=10: other station info) */
            if (session.rtcm.sta.pos[0] != 0.0 || session.rtcm.sta.pos[1] != 0.0) {
                session.rtk.opt.rb[0] = session.rtcm.sta.pos[0];
                session.rtk.opt.rb[1] = session.rtcm.sta.pos[1];
                session.rtk.opt.rb[2] = session.rtcm.sta.pos[2];
                LOGI("RTCM station pos (ret=%d): ECEF %.4f %.4f %.4f",
                     ret, session.rtk.opt.rb[0], session.rtk.opt.rb[1], session.rtk.opt.rb[2]);
                /* BUG-016: base position plausibility check */
                double rb_r = sqrt(session.rtk.opt.rb[0]*session.rtk.opt.rb[0] +
                                   session.rtk.opt.rb[1]*session.rtk.opt.rb[1] +
                                   session.rtk.opt.rb[2]*session.rtk.opt.rb[2]);
                if (rb_r < 6300000.0 || rb_r > 6400000.0) {
                    LOGE("Base position implausible: ECEF radius=%.0f", rb_r);
                }
            }
            count++;
        }
    }

    (*env)->ReleaseByteArrayElements(env, data, buf, JNI_ABORT);
    pthread_mutex_unlock(&session_mutex);
    return count;
}

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_inputObservation(JNIEnv *env, jobject thiz,
        jint sat, jint sys, jdouble time_sec, jint week,
        jdouble pseudorange_L1, jdouble carrierphase_L1, jdouble doppler_L1, jdouble cn0_L1,
        jdouble pseudorange_L5, jdouble carrierphase_L5, jdouble doppler_L5, jdouble cn0_L5) {
    if (!session.initialized) return -1;
    pthread_mutex_lock(&session_mutex);
    if (session.obs.n >= MAXOBS) { pthread_mutex_unlock(&session_mutex); return -2; }

    obsd_t *obs = &session.obs.data[session.obs.n];
    memset(obs, 0, sizeof(obsd_t));

    obs->time = gpst2time(week, time_sec);
    obs->sat = (unsigned char)sat;
    obs->rcv = 1; /* rover */

    if (session.obs.n < 3) { /* log first 3 observations per epoch */
        LOGI("obs[%d]: sat=%d sys=0x%x tow=%.3f P1=%.1f L1=%.1f cn0=%.1f",
             session.obs.n, sat, sys, time_sec, pseudorange_L1, carrierphase_L1, cn0_L1);
    }

    /* L1 — observation code must match base station RTCM signal type:
       GPS:     L1 C/A  → CODE_L1C (matches RTCM 1074 MSM)
       GLONASS: L1 C/A  → CODE_L1C (matches RTCM 1084 MSM)
       Galileo: E1 B/C  → CODE_L1C (matches RTCM 1094 MSM)
       BeiDou:  B1C      → CODE_L1P (matches RTCM 1124 MSM after table fix, 1575.42 MHz)
       QZSS:    L1 C/A  → CODE_L1C */
    if (pseudorange_L1 != 0.0) {
        obs->P[0] = pseudorange_L1;
        obs->L[0] = carrierphase_L1;
        obs->D[0] = (float)doppler_L1;
        obs->SNR[0] = (unsigned short)(cn0_L1 / SNR_UNIT + 0.5);
        /* BeiDou: use CODE_L1P (B1C) if carrier phase is present, else CODE_L2I (B1I).
           This matches the base which sends B1C with priority after MSM table fix. */
        if (sys == SYS_CMP) {
            obs->code[0] = (carrierphase_L1 != 0.0) ? CODE_L1P : CODE_L2I;
        } else {
            obs->code[0] = CODE_L1C;
        }

        /* Detect rover carrier phase resets: Mediatek intermittently drops ADR
         * (adrState=0x10, phase=0). When phase comes back, it has a new reference.
         * Mark as cycle slip so RTKLIB resets the ambiguity for this satellite. */
        int sat_idx = sat - 1;
        if (sat_idx >= 0 && sat_idx < MAXSAT) {
            if (carrierphase_L1 != 0.0 && prev_rover_L1[sat_idx] == 0.0) {
                obs->LLI[0] |= 1;  /* set slip flag */
            }
            prev_rover_L1[sat_idx] = carrierphase_L1;
        }
    }

    /* L5 — frequency index 2 for all systems (GPS L5, Galileo E5a, BeiDou B2a).
       Currently unused with nf=1, but stored for future dual-freq support. */
    if (pseudorange_L5 != 0.0) {
        int l5idx = 2; /* L5/E5a/B2a frequency index */
        obs->P[l5idx] = pseudorange_L5;
        obs->L[l5idx] = carrierphase_L5;
        obs->D[l5idx] = (float)doppler_L5;
        obs->SNR[l5idx] = (unsigned short)(cn0_L5 / SNR_UNIT + 0.5);
        if (sys == SYS_GAL) {
            obs->code[l5idx] = CODE_L5Q;
        } else {
            obs->code[l5idx] = CODE_L5I;
        }
    }

    session.obs.n++;
    int n = session.obs.n;
    pthread_mutex_unlock(&session_mutex);
    return n;
}

JNIEXPORT void JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_clearObservations(JNIEnv *env, jobject thiz) {
    pthread_mutex_lock(&session_mutex);
    if (session.initialized) {
        session.obs.n = 0;
    }
    pthread_mutex_unlock(&session_mutex);
}

JNIEXPORT jdoubleArray JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_solve(JNIEnv *env, jobject thiz) {
    if (!session.initialized || session.obs.n == 0) {
        return NULL;
    }
    pthread_mutex_lock(&session_mutex);

    /* sort rover observations by satellite number (required by selsat merge) */
    for (int i = 0; i < session.obs.n - 1; i++) {
        for (int j = i + 1; j < session.obs.n; j++) {
            if (session.obs.data[j].sat < session.obs.data[i].sat) {
                obsd_t tmp = session.obs.data[i];
                session.obs.data[i] = session.obs.data[j];
                session.obs.data[j] = tmp;
            }
        }
    }

    /* combine rover + base observations for rtkpos */
    /* BUG-003: clamp base obs count to prevent buffer overflow */
    int nbase = session.rtcm.obs.n;
    if (nbase > MAXOBS) nbase = MAXOBS;

    obsd_t *combined = (obsd_t *)calloc(session.obs.n + nbase, sizeof(obsd_t));
    /* BUG-002: check allocation */
    if (!combined) {
        LOGE("solve: calloc failed for %d observations", session.obs.n + nbase);
        pthread_mutex_unlock(&session_mutex);
        return NULL;
    }
    int nobs = 0;

    /* rover observations first (now sorted) */
    memcpy(combined, session.obs.data, session.obs.n * sizeof(obsd_t));
    nobs = session.obs.n;

    /* base observations (RTCM already sorted) */
    for (int i = 0; i < nbase; i++) {
        combined[nobs] = session.rtcm.obs.data[i];
        combined[nobs].rcv = 2; /* base */
        /* ByNav half-cycle ambiguity handling:
         * MSM4 analysis (2026-03-30) shows lock_time is 85% OK (phase continuous),
         * but half_cycle=1 on many signals → ByNav hasn't resolved half-cycle.
         * LLI bit 1 (half-cycle) prevents RTKLIB from accumulating ambiguities.
         *
         * Strategy: For signals WITH half-cycle ambiguity (LLI & 2):
         *   - Clear carrier phase → use only pseudorange from that signal
         *   - Keep LLI slip bit (bit 0) from lock_time for genuine slips
         * For signals WITHOUT half-cycle (clean lock):
         *   - Clear LLI entirely → allow ambiguity accumulation
         *   - These are the stable signals that enable RTK Fix */
        for (int f = 0; f < NFREQ + NEXOBS; f++) {
            if (combined[nobs].LLI[f] & 2) {
                /* Half-cycle unresolved: zero carrier phase, keep pseudorange */
                combined[nobs].L[f] = 0.0;
                combined[nobs].LLI[f] = 0;
            } else if (!(combined[nobs].LLI[f] & 1)) {
                /* No slip, no half-cycle: clear LLI for clean accumulation */
                combined[nobs].LLI[f] = 0;
            }
            /* LLI bit 0 only (real slip, no half-cycle): keep as-is */
        }
        nobs++;
    }

    /* Ensure base position is set on opt.rb (rtkpos copies opt.rb -> rtk.rb).
       If no RTCM 1006 has arrived yet, keep the hardcoded fallback values
       defined in rtklib_init() above. Replace those with your own base
       position before building. */
    if (session.rtk.opt.rb[0] == 0.0 && session.rtk.opt.rb[1] == 0.0) {
        session.rtk.opt.rb[0] = 0.0; /* <BASE_ECEF_X> */
        session.rtk.opt.rb[1] = 0.0; /* <BASE_ECEF_Y> */
        session.rtk.opt.rb[2] = 0.0; /* <BASE_ECEF_Z> */
    }

    /* Debug: compare rover vs base observation times and find common sats */
    if (session.obs.n > 0 && session.rtcm.obs.n > 0) {
        gtime_t rover_time = session.obs.data[0].time;
        gtime_t base_time  = session.rtcm.obs.data[0].time;
        double dt = timediff(rover_time, base_time);
        double rover_tow = time2gpst(rover_time, NULL);
        double base_tow  = time2gpst(base_time, NULL);

        /* Build sat lists and find common */
        char rover_sats[512] = "", base_sats[512] = "", common_sats[512] = ""; /* BUG-018 */
        int common_count = 0;
        for (int i = 0; i < session.obs.n; i++) {
            char tmp[8]; snprintf(tmp, sizeof(tmp), "%d ", session.obs.data[i].sat);
            strncat(rover_sats, tmp, sizeof(rover_sats) - strlen(rover_sats) - 1);
        }
        for (int i = 0; i < session.rtcm.obs.n; i++) {
            char tmp[8]; snprintf(tmp, sizeof(tmp), "%d ", session.rtcm.obs.data[i].sat);
            strncat(base_sats, tmp, sizeof(base_sats) - strlen(base_sats) - 1);
            /* check if this base sat is in rover */
            for (int j = 0; j < session.obs.n; j++) {
                if (session.obs.data[j].sat == session.rtcm.obs.data[i].sat) {
                    strncat(common_sats, tmp, sizeof(common_sats) - strlen(common_sats) - 1);
                    common_count++;
                    break;
                }
            }
        }
        LOGI("TIME: rover_tow=%.3f base_tow=%.3f dt=%.3fs", rover_tow, base_tow, dt);
        LOGI("SATS: rover=[%s] (%d)  base=[%s] (%d)  common=[%s] (%d)",
             rover_sats, session.obs.n, base_sats, session.rtcm.obs.n,
             common_sats, common_count);

        /* Debug: log obs.code[] for first GPS and first BeiDou common sat */
        int logged_gps = 0, logged_bds = 0;
        for (int i = 0; i < session.rtcm.obs.n; i++) {
            int bsat = session.rtcm.obs.data[i].sat;
            int is_bds = (bsat > 105 && bsat < 170);
            int is_gps = (bsat >= 1 && bsat <= 32);
            if ((is_gps && logged_gps) || (is_bds && logged_bds)) continue;
            if (!is_gps && !is_bds) continue;
            for (int j = 0; j < session.obs.n; j++) {
                if (session.obs.data[j].sat == bsat) {
                    obsd_t *r = &session.obs.data[j];
                    obsd_t *b = &session.rtcm.obs.data[i];
                    LOGI("OBS.CODE sat=%d rover=[%d,%d,%d] P=[%.1f,%.1f,%.1f] L=[%.1f,%.1f,%.1f] base=[%d,%d,%d] P=[%.1f,%.1f,%.1f] L=[%.1f,%.1f,%.1f]",
                         r->sat,
                         r->code[0], r->code[1], r->code[2], r->P[0], r->P[1], r->P[2], r->L[0], r->L[1], r->L[2],
                         b->code[0], b->code[1], b->code[2], b->P[0], b->P[1], b->P[2], b->L[0], b->L[1], b->L[2]);
                    if (is_gps) logged_gps = 1;
                    if (is_bds) logged_bds = 1;
                    break;
                }
            }
            if (logged_gps && logged_bds) break;
        }
    } else if (session.rtcm.obs.n == 0) {
        LOGI("TIME DEBUG: NO BASE OBS available! rover=%d", session.obs.n);
    }

    LOGI("solve: rover=%d base=%d total=%d nav.n=%d rb=[%.1f,%.1f,%.1f]",
         session.obs.n, session.rtcm.obs.n, nobs,
         session.nav.n,
         session.rtk.opt.rb[0], session.rtk.opt.rb[1], session.rtk.opt.rb[2]);

    /* solve */
    int stat = rtkpos(&session.rtk, combined, nobs, &session.nav);
    LOGI("rtkpos: stat=%d sol.stat=%d sol.ns=%d age=%.1f rr=[%.1f,%.1f,%.1f]",
         stat, session.rtk.sol.stat, session.rtk.sol.ns,
         session.rtk.sol.age,
         session.rtk.sol.rr[0], session.rtk.sol.rr[1], session.rtk.sol.rr[2]);

    /* Dump RTKLIB internal error messages */
    if (session.rtk.neb > 0 && session.rtk.neb < MAXERRMSG) { /* BUG-011 */
        session.rtk.errbuf[session.rtk.neb] = '\0';
        LOGI("RTKLIB errmsg: %s", session.rtk.errbuf);
        session.rtk.neb = 0; /* clear for next epoch */
    }

    free(combined);

    /* return [lat, lon, alt, fixType, nSats, age, accuracy] */
    jdoubleArray result = (*env)->NewDoubleArray(env, 7);
    if (!result) { pthread_mutex_unlock(&session_mutex); return NULL; }

    double pos[3], enu[3];
    double lat = 0, lon = 0, alt = 0;
    double accuracy = 999.0;

    if (stat) {
        ecef2pos(session.rtk.sol.rr, pos);
        lat = pos[0] * R2D;
        lon = pos[1] * R2D;
        alt = pos[2];

        /* accuracy from covariance */
        double qr[3];
        qr[0] = session.rtk.sol.qr[0]; /* xx */
        qr[1] = session.rtk.sol.qr[1]; /* yy */
        qr[2] = session.rtk.sol.qr[2]; /* zz */
        accuracy = sqrt(qr[0] + qr[1]); /* horizontal */
    }

    double buf[7] = {
        lat, lon, alt,
        (double)session.rtk.sol.stat,
        (double)session.rtk.sol.ns,
        session.rtk.sol.age,
        accuracy
    };
    (*env)->SetDoubleArrayRegion(env, result, 0, 7, buf);

    pthread_mutex_unlock(&session_mutex);
    return result;
}

/* Convert Android GPS subframe (40 bytes, 10 words × 4 bytes) to RTKLIB packed format (30 bytes).
   Android stores each 30-bit word left-justified in 4 bytes. We pack 10 × 30 bits = 300 bits
   into 38 bytes (rounded), but RTKLIB uses 240 bits = 30 bytes starting after TLM preamble.
   Actually RTKLIB decode_frame expects 3 subframes at 240-bit (30-byte) offsets with raw bits. */
static void android_subfrm_to_rtklib(const unsigned char *android, unsigned char *rtklib_30) {
    /* Pack 10 words × 30 bits into 300 bits (38 bytes). RTKLIB accesses at bit offset 24. */
    memset(rtklib_30, 0, 30);
    int bit_pos = 0;
    for (int w = 0; w < 10; w++) {
        /* Extract 30-bit word from 4-byte Android representation (MSB first) */
        unsigned int word = ((unsigned int)(android[w*4]   & 0xFF) << 24) |
                            ((unsigned int)(android[w*4+1] & 0xFF) << 16) |
                            ((unsigned int)(android[w*4+2] & 0xFF) <<  8) |
                            ((unsigned int)(android[w*4+3] & 0xFF));
        word >>= 2; /* remove 2 padding bits, now 30 bits in lower bits */
        /* Store 30 bits starting at bit_pos */
        for (int b = 29; b >= 0; b--) {
            if (word & (1u << b)) {
                rtklib_30[bit_pos / 8] |= (1u << (7 - (bit_pos % 8)));
            }
            bit_pos++;
        }
    }
}

/* Store ephemeris in nav, handling slot allocation */
static void store_eph(nav_t *nav, int sat, const eph_t *eph_new) {
    if (sat <= 0 || sat > MAXSAT) return;
    /* Use two slots per satellite (sat-1 and sat-1+MAXSAT) for old/new */
    int idx = sat - 1;
    /* If existing ephemeris is older or empty, overwrite */
    if (nav->eph[idx].toe.time == 0 ||
        timediff(eph_new->toe, nav->eph[idx].toe) > 0) {
        nav->eph[idx] = *eph_new;
        nav->eph[idx].sat = sat;
    }
    nav->n = MAXSAT * 2; /* ensure RTKLIB scans all slots */
}

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_inputNavigation(JNIEnv *env, jobject thiz,
        jint svid, jint sys, jint type, jbyteArray data, jint len) {
    if (!session.initialized) return -1;
    pthread_mutex_lock(&session_mutex);

    jbyte *buf = (*env)->GetByteArrayElements(env, data, NULL);
    if (!buf) { pthread_mutex_unlock(&session_mutex); return -1; }

    int ret = 0;
    const char *sysname = sys==SYS_GPS?"GPS":sys==SYS_GLO?"GLO":sys==SYS_GAL?"GAL":sys==SYS_CMP?"BDS":"???";
    LOGI("NAV %s svid=%d type=0x%x len=%d", sysname, svid, type, len);

    /* ---- GPS LNAV: collect subframes 1-3, decode when complete ---- */
    if (sys == SYS_GPS && len >= 40) {
        int sf_id = ((unsigned char)buf[5] >> 2) & 0x7;
        int sat = satno(SYS_GPS, svid);
        LOGI("GPS sf_id=%d sat=%d flags=0x%x", sf_id, sat, sat>0&&sat<=MAXSAT ? session.subfrm_flags[sat-1] : -1);

        if (sat > 0 && sat <= MAXSAT && sf_id >= 1 && sf_id <= 3) {
            /* Convert Android 40-byte subframe to RTKLIB 30-byte packed format */
            android_subfrm_to_rtklib((const unsigned char *)buf,
                                     session.subfrm[sat-1] + (sf_id-1) * 30);
            session.subfrm_flags[sat-1] |= (1 << (sf_id-1));

            /* When all 3 subframes collected, decode ephemeris */
            if ((session.subfrm_flags[sat-1] & 0x07) == 0x07) {
                eph_t eph = {0};
                if (decode_frame(session.subfrm[sat-1], &eph, NULL, NULL, NULL)) {
                    eph.sat = sat;
                    store_eph(&session.nav, sat, &eph);
                    LOGI("GPS eph decoded: svid=%d sat=%d iode=%d", svid, sat, eph.iode);
                    ret = 2;
                } else {
                    LOGI("GPS eph decode FAILED: svid=%d (sf flags=0x%x)", svid, session.subfrm_flags[sat-1]);
                }
                session.subfrm_flags[sat-1] = 0; /* reset for next set */
            }
        }
    }
    /* ---- Galileo I/NAV: collect word types 1-5, decode when complete ---- */
    else if (sys == SYS_GAL && len >= 32) {
        int sat = satno(SYS_GAL, svid);
        int word_type_raw = ((unsigned char)buf[0] >> 2) & 0x3F;
        LOGI("GAL svid=%d sat=%d word_type=%d len=%d flags=0x%x",
             svid, sat, word_type_raw, len, sat>0&&sat<=MAXSAT ? session.gal_page_flags[sat-1] : -1);

        if (sat > 0 && sat <= MAXSAT) {
            /* Extract word type from first 6 bits of the page data */
            int word_type = word_type_raw;

            if (word_type >= 1 && word_type <= 5) {
                /* Store 128 bits (16 bytes) at word_type offset */
                int offset = (word_type - 1) * 16;
                /* Galileo I/NAV from Android: page data starts at byte 0 */
                memcpy(session.gal_pages[sat-1] + offset, buf, 16);
                session.gal_page_flags[sat-1] |= (1 << (word_type - 1));

                /* When all 5 word types collected, decode */
                if ((session.gal_page_flags[sat-1] & 0x1F) == 0x1F) {
                    eph_t eph = {0};
                    if (decode_gal_inav(session.gal_pages[sat-1], &eph, NULL, NULL)) {
                        eph.sat = sat;
                        store_eph(&session.nav, sat, &eph);
                        LOGI("GAL eph decoded: svid=%d sat=%d", svid, sat);
                        ret = 2;
                    }
                    session.gal_page_flags[sat-1] = 0;
                }
            }
        }
    }
    /* ---- GLONASS: decode string data ---- */
    else if (sys == SYS_GLO && len >= 11) {
        int sat = satno(SYS_GLO, svid);
        if (sat > 0 && sat <= MAXPRNGLO) {
            geph_t geph = {0};
            if (decode_glostr((const uint8_t *)buf, &geph, NULL)) {
                geph.sat = sat;
                session.nav.geph[sat-1] = geph;
                session.nav.ng = MAXPRNGLO;
                LOGI("GLO eph decoded: svid=%d sat=%d", svid, sat);
                ret = 2;
            }
        }
    }
    /* ---- BeiDou D1: collect 3 subframes, decode when complete ---- */
    else if (sys == SYS_CMP && len >= 38) {
        int sat = satno(SYS_CMP, svid);
        if (sat > 0 && sat <= MAXSAT) {
            /* BeiDou D1 subframe ID from bits 15-17 of word 1 */
            int frn = ((unsigned char)buf[1] >> 4) & 0x07;

            if (frn >= 1 && frn <= 3) {
                memcpy(session.subfrm[sat-1] + (frn-1) * 30, buf, 30);
                session.subfrm_flags[sat-1] |= (1 << (frn-1));

                if ((session.subfrm_flags[sat-1] & 0x07) == 0x07) {
                    eph_t eph = {0};
                    if (decode_bds_d1(session.subfrm[sat-1], &eph, NULL, NULL)) {
                        eph.sat = sat;
                        store_eph(&session.nav, sat, &eph);
                        LOGI("BDS eph decoded: svid=%d sat=%d", svid, sat);
                        ret = 2;
                    }
                    session.subfrm_flags[sat-1] = 0;
                }
            }
        }
    }

    (*env)->ReleaseByteArrayElements(env, data, buf, JNI_ABORT);
    pthread_mutex_unlock(&session_mutex);
    return ret;
}

JNIEXPORT void JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_destroy(JNIEnv *env, jobject thiz) {
    if (!session.initialized) return;

    rtkfree(&session.rtk);
    free(session.nav.eph);
    free(session.nav.geph);
    free(session.obs.data);
    free_rtcm(&session.rtcm);

    memset(&session, 0, sizeof(rtk_session_t));
    LOGI("RTKLIB destroyed");
}
