package com.gnssrtk.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.gnssrtk.app.data.local.dao.NtripProfileDao
import com.gnssrtk.app.data.local.dao.PositionLogDao
import com.gnssrtk.app.data.local.entity.NtripProfileEntity
import com.gnssrtk.app.data.local.entity.PositionLogEntity

@Database(
    entities = [
        NtripProfileEntity::class,
        PositionLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ntripProfileDao(): NtripProfileDao
    abstract fun positionLogDao(): PositionLogDao
}
