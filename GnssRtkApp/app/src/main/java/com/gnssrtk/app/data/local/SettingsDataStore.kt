package com.gnssrtk.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

val Context.settingsDataStore by preferencesDataStore(name = "gnss_settings")

object SettingsKeys {
    val ELEVATION_MASK = floatPreferencesKey("elevation_mask")
    val CN0_THRESHOLD = floatPreferencesKey("cn0_threshold")
    val MOCK_LOCATION = booleanPreferencesKey("mock_location_enabled")
    val RTK_ENABLED = booleanPreferencesKey("rtk_enabled")
}
