package com.gnssrtk.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.gnssrtk.app.domain.model.NtripConfig
import com.gnssrtk.app.domain.model.NtripVersion

@Entity(tableName = "ntrip_profiles")
data class NtripProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val host: String,
    val port: Int,
    val mountpoint: String,
    val username: String,
    val password: String,
    val ntripVersion: String,
    val ggaInterval: Int,
    val reconnectInterval: Int,
    val timeout: Int,
    val isActive: Boolean = false
) {
    fun toConfig(): NtripConfig = NtripConfig(
        id = id,
        name = name,
        host = host,
        port = port,
        mountpoint = mountpoint,
        username = username,
        password = password,
        ntripVersion = try { NtripVersion.valueOf(ntripVersion) } catch (_: Exception) { NtripVersion.V1 },
        ggaInterval = ggaInterval,
        reconnectInterval = reconnectInterval,
        timeout = timeout
    )

    companion object {
        fun fromConfig(config: NtripConfig, isActive: Boolean = false) = NtripProfileEntity(
            id = config.id,
            name = config.name,
            host = config.host,
            port = config.port,
            mountpoint = config.mountpoint,
            username = config.username,
            password = config.password,
            ntripVersion = config.ntripVersion.name,
            ggaInterval = config.ggaInterval,
            reconnectInterval = config.reconnectInterval,
            timeout = config.timeout,
            isActive = isActive
        )
    }
}
