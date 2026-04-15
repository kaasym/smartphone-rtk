package com.gnssrtk.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.gnssrtk.app.data.local.entity.NtripProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NtripProfileDao {

    @Query("SELECT * FROM ntrip_profiles ORDER BY name")
    fun getAll(): Flow<List<NtripProfileEntity>>

    @Query("SELECT * FROM ntrip_profiles WHERE isActive = 1 LIMIT 1")
    fun getActive(): Flow<NtripProfileEntity?>

    @Query("SELECT * FROM ntrip_profiles WHERE id = :id")
    suspend fun getById(id: Long): NtripProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: NtripProfileEntity): Long

    @Query("DELETE FROM ntrip_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE ntrip_profiles SET isActive = 0")
    suspend fun deactivateAll()

    @Query("UPDATE ntrip_profiles SET isActive = 1 WHERE id = :id")
    suspend fun activate(id: Long)
}
