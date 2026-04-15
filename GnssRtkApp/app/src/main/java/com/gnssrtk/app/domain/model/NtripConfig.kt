package com.gnssrtk.app.domain.model

data class NtripConfig(
    val id: Long = 0,
    val name: String = "Default",
    val host: String = "192.168.1.100",
    val port: Int = 2102,
    val mountpoint: String = "BASE1",
    val username: String = "",
    val password: String = "",
    val ntripVersion: NtripVersion = NtripVersion.TCP_DIRECT,
    val ggaInterval: Int = 5,
    val reconnectInterval: Int = 5,
    val timeout: Int = 15
)

enum class NtripVersion(val label: String) {
    V1("NTRIP v1"),
    V2("NTRIP v2"),
    AUTO("Auto"),
    TCP_DIRECT("TCP Direct")
}
