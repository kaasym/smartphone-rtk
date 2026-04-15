package com.gnssrtk.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.gnssrtk.app.data.local.entity.PositionLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PositionLogDao {

    @Insert
    suspend fun insert(entry: PositionLogEntity)

    @Query("SELECT * FROM position_log WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp")
    suspend fun getByTimeRange(startTime: Long, endTime: Long): List<PositionLogEntity>

    @Query("SELECT * FROM position_log ORDER BY timestamp DESC LIMIT :limit")
    fun getRecent(limit: Int = 100): Flow<List<PositionLogEntity>>

    @Query("SELECT COUNT(*) FROM position_log")
    suspend fun count(): Int

    @Query("DELETE FROM position_log WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long)
}
