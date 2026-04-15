package com.gnssrtk.app.di

import android.content.Context
import androidx.room.Room
import com.gnssrtk.app.data.local.AppDatabase
import com.gnssrtk.app.data.local.dao.NtripProfileDao
import com.gnssrtk.app.data.local.dao.PositionLogDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "gnss_rtk_db"
        ).build()
    }

    @Provides
    fun provideNtripProfileDao(db: AppDatabase): NtripProfileDao = db.ntripProfileDao()

    @Provides
    fun providePositionLogDao(db: AppDatabase): PositionLogDao = db.positionLogDao()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
