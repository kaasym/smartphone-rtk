package com.gnssrtk.app.domain.repository

import com.gnssrtk.app.domain.model.NtripConfig
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    fun getActiveNtripConfig(): Flow<NtripConfig>
    suspend fun saveNtripConfig(config: NtripConfig)
    fun getAllNtripConfigs(): Flow<List<NtripConfig>>
    suspend fun deleteNtripConfig(id: Long)

    fun getElevationMask(): Flow<Float>
    suspend fun setElevationMask(degrees: Float)
    fun getCn0Threshold(): Flow<Float>
    suspend fun setCn0Threshold(dbHz: Float)
    fun getUpdateRateHz(): Flow<Int>
    suspend fun setUpdateRateHz(hz: Int)
    fun isMockLocationEnabled(): Flow<Boolean>
    suspend fun setMockLocationEnabled(enabled: Boolean)
    fun isRtkEnabled(): Flow<Boolean>
    suspend fun setRtkEnabled(enabled: Boolean)
}
