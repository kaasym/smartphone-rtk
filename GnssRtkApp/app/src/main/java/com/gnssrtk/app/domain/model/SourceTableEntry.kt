package com.gnssrtk.app.domain.model

data class SourceTableEntry(
    val type: String,
    val mountpoint: String,
    val identifier: String = "",
    val format: String = "",
    val formatDetails: String = "",
    val carrier: Int = 0,
    val navSystem: String = "",
    val network: String = "",
    val country: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val nmea: Boolean = false,
    val solution: String = "",
    val generator: String = "",
    val compression: String = "",
    val authentication: String = "",
    val fee: Boolean = false,
    val bitrate: Int = 0
)
