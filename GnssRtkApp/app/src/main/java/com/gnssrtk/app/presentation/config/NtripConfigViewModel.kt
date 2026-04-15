package com.gnssrtk.app.presentation.config

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gnssrtk.app.data.local.dao.NtripProfileDao
import com.gnssrtk.app.data.local.entity.NtripProfileEntity
import com.gnssrtk.app.data.remote.NtripClient
import com.gnssrtk.app.domain.model.NtripConfig
import com.gnssrtk.app.domain.model.NtripVersion
import com.gnssrtk.app.domain.model.SourceTableEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NtripConfigViewModel @Inject constructor(
    private val ntripProfileDao: NtripProfileDao,
    private val ntripClient: NtripClient
) : ViewModel() {

    val profiles: StateFlow<List<NtripConfig>> = ntripProfileDao.getAll()
        .map { entities -> entities.map { it.toConfig() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentConfig = MutableStateFlow(NtripConfig())
    val currentConfig: StateFlow<NtripConfig> = _currentConfig.asStateFlow()

    private val _sourceTable = MutableStateFlow<List<SourceTableEntry>>(emptyList())
    val sourceTable: StateFlow<List<SourceTableEntry>> = _sourceTable.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun updateConfig(config: NtripConfig) {
        _currentConfig.value = config
    }

    fun updateHost(host: String) {
        _currentConfig.value = _currentConfig.value.copy(host = host)
    }

    fun updatePort(port: String) {
        _currentConfig.value = _currentConfig.value.copy(port = port.toIntOrNull() ?: 2101)
    }

    fun updateMountpoint(mount: String) {
        _currentConfig.value = _currentConfig.value.copy(mountpoint = mount)
    }

    fun updateUsername(user: String) {
        _currentConfig.value = _currentConfig.value.copy(username = user)
    }

    fun updatePassword(pass: String) {
        _currentConfig.value = _currentConfig.value.copy(password = pass)
    }

    fun updateVersion(version: NtripVersion) {
        _currentConfig.value = _currentConfig.value.copy(ntripVersion = version)
    }

    fun updateGgaInterval(interval: String) {
        _currentConfig.value = _currentConfig.value.copy(ggaInterval = interval.toIntOrNull() ?: 5)
    }

    fun updateName(name: String) {
        _currentConfig.value = _currentConfig.value.copy(name = name)
    }

    fun saveProfile() {
        viewModelScope.launch {
            val entity = NtripProfileEntity.fromConfig(_currentConfig.value)
            ntripProfileDao.insert(entity)
        }
    }

    fun deleteProfile(id: Long) {
        viewModelScope.launch {
            ntripProfileDao.deleteById(id)
        }
    }

    fun loadProfile(config: NtripConfig) {
        _currentConfig.value = config
    }

    fun fetchSourceTable() {
        viewModelScope.launch {
            _isLoading.value = true
            val config = _currentConfig.value
            val entries = ntripClient.fetchSourceTable(config.host, config.port)
            _sourceTable.value = entries
            _isLoading.value = false
        }
    }

    fun selectMountpoint(mountpoint: String) {
        _currentConfig.value = _currentConfig.value.copy(mountpoint = mountpoint)
    }
}
