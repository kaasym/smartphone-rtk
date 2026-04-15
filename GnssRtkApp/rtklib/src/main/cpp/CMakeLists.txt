cmake_minimum_required(VERSION 3.22.1)
project(rtklib_jni C)

set(RTKLIB_DIR ${CMAKE_CURRENT_SOURCE_DIR}/rtklib)

add_library(rtklib_jni SHARED
    rtklib_jni.c
    ${RTKLIB_DIR}/rtkcmn.c
    ${RTKLIB_DIR}/rtkpos.c
    ${RTKLIB_DIR}/pntpos.c
    ${RTKLIB_DIR}/rtcm.c
    ${RTKLIB_DIR}/rtcm2.c
    ${RTKLIB_DIR}/rtcm3.c
    ${RTKLIB_DIR}/rtcm3e.c
    ${RTKLIB_DIR}/ephemeris.c
    ${RTKLIB_DIR}/lambda.c
    ${RTKLIB_DIR}/ionex.c
    ${RTKLIB_DIR}/preceph.c
    ${RTKLIB_DIR}/ppp.c
    ${RTKLIB_DIR}/ppp_ar.c
    ${RTKLIB_DIR}/solution.c
    ${RTKLIB_DIR}/rinex.c
    ${RTKLIB_DIR}/sbas.c
    ${RTKLIB_DIR}/geoid.c
    ${RTKLIB_DIR}/datum.c
    ${RTKLIB_DIR}/options.c
    ${RTKLIB_DIR}/tides.c
    ${RTKLIB_DIR}/rcvraw.c
    stubs.c
)

target_include_directories(rtklib_jni PRIVATE
    ${RTKLIB_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}
)

target_compile_definitions(rtklib_jni PRIVATE
    ENAGLO
    ENAGAL
    ENACMP
    ENAQZS
    ENAIRN
    TRACE
    NFREQ=3
    NEXOBS=0
)

# Suppress warnings in RTKLIB code
target_compile_options(rtklib_jni PRIVATE
    -Wno-unused-variable
    -Wno-unused-function
    -Wno-unused-but-set-variable
    -Wno-sometimes-uninitialized
    -Wno-format
    -Wno-parentheses
)

target_link_libraries(rtklib_jni
    log
    m
)
