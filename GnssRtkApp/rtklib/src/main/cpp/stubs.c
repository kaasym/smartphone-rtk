/*
 * Stubs for RTKLIB functions that require networking/GUI/receiver-raw modules
 * which are not needed for our Android RTK positioning use case.
 */
#include <stdio.h>
#include <string.h>
#include "rtklib/rtklib.h"

/* showmsg - called by various RTKLIB modules for progress/status display */
int showmsg(const char *format, ...) {
    return 0;
}

/* settspan - set time span for progress display */
void settspan(gtime_t ts, gtime_t te) {
}

/* settime - set current time for progress display */
void settime(gtime_t time) {
}

/* Stubs for receiver-specific raw data functions called by init_raw/input_raw
   in rcvraw.c. We only use the decode_frame/decode_gal_inav/etc. functions,
   not the receiver input pipeline. */
int init_rt17(raw_t *r) { return 1; }
void free_rt17(raw_t *r) {}
int input_oem4 (raw_t *r, unsigned char d) { return 0; }
int input_oem3 (raw_t *r, unsigned char d) { return 0; }
int input_ubx  (raw_t *r, unsigned char d) { return 0; }
int input_ss2  (raw_t *r, unsigned char d) { return 0; }
int input_cres (raw_t *r, unsigned char d) { return 0; }
int input_stq  (raw_t *r, unsigned char d) { return 0; }
int input_javad(raw_t *r, unsigned char d) { return 0; }
int input_nvs  (raw_t *r, unsigned char d) { return 0; }
int input_bnx  (raw_t *r, unsigned char d) { return 0; }
int input_rt17 (raw_t *r, unsigned char d) { return 0; }
int input_sbf  (raw_t *r, unsigned char d) { return 0; }
int input_cmr  (raw_t *r, unsigned char d) { return 0; }
int input_tersus(raw_t *r, unsigned char d) { return 0; }
int input_oem4f (raw_t *r, FILE *f) { return 0; }
int input_oem3f (raw_t *r, FILE *f) { return 0; }
int input_ubxf  (raw_t *r, FILE *f) { return 0; }
int input_ss2f  (raw_t *r, FILE *f) { return 0; }
int input_cresf (raw_t *r, FILE *f) { return 0; }
int input_stqf  (raw_t *r, FILE *f) { return 0; }
int input_javadf(raw_t *r, FILE *f) { return 0; }
int input_nvsf  (raw_t *r, FILE *f) { return 0; }
int input_bnxf  (raw_t *r, FILE *f) { return 0; }
int input_rt17f (raw_t *r, FILE *f) { return 0; }
int input_sbff  (raw_t *r, FILE *f) { return 0; }
int input_cmrf  (raw_t *r, FILE *f) { return 0; }
int input_tersusf(raw_t *r, FILE *f) { return 0; }
