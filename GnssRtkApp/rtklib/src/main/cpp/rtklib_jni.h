#ifndef RTKLIB_JNI_H
#define RTKLIB_JNI_H

#include <jni.h>

#ifdef __cplusplus
extern "C" {
#endif

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_init(JNIEnv *, jobject, jint, jdouble, jint);

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_inputRtcm(JNIEnv *, jobject, jbyteArray, jint);

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_inputObservation(JNIEnv *, jobject,
    jint, jint, jdouble, jint,
    jdouble, jdouble, jdouble, jdouble,
    jdouble, jdouble, jdouble, jdouble);

JNIEXPORT void JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_clearObservations(JNIEnv *, jobject);

JNIEXPORT jdoubleArray JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_solve(JNIEnv *, jobject);

JNIEXPORT jint JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_inputNavigation(JNIEnv *, jobject,
    jint, jint, jint, jbyteArray, jint);

JNIEXPORT void JNICALL
Java_com_gnssrtk_rtklib_RtklibNative_destroy(JNIEnv *, jobject);

#ifdef __cplusplus
}
#endif

#endif
