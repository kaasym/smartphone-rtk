package com.gnssrtk.app.presentation.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gnssrtk.app.data.local.SettingsKeys
import com.gnssrtk.app.data.local.settingsDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val elevationMask: Float = 10f,
    val cn0Threshold: Float = 15f,
    val mockLocationEnabled: Boolean = false,
    val rtkEnabled: Boolean = false
)

@HiltViewModel
class GnssSettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = context.settingsDataStore.data
        .map { prefs ->
            SettingsUiState(
                elevationMask = prefs[SettingsKeys.ELEVATION_MASK] ?: 10f,
                cn0Threshold = prefs[SettingsKeys.CN0_THRESHOLD] ?: 15f,
                mockLocationEnabled = prefs[SettingsKeys.MOCK_LOCATION] ?: false,
                rtkEnabled = prefs[SettingsKeys.RTK_ENABLED] ?: false
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun setElevationMask(value: Float) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[SettingsKeys.ELEVATION_MASK] = value }
        }
    }

    fun setCn0Threshold(value: Float) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[SettingsKeys.CN0_THRESHOLD] = value }
        }
    }

    fun setMockLocationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[SettingsKeys.MOCK_LOCATION] = enabled }
        }
    }

    fun setRtkEnabled(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[SettingsKeys.RTK_ENABLED] = enabled }
        }
    }
}
