package com.gnssrtk.app.presentation.log

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gnssrtk.app.service.GnssServiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LogViewModel @Inject constructor(
    private val serviceState: GnssServiceState
) : ViewModel() {

    private val _logEntries = MutableStateFlow<List<String>>(emptyList())
    val logEntries: StateFlow<List<String>> = _logEntries.asStateFlow()

    init {
        viewModelScope.launch {
            serviceState.logMessages.collect { message ->
                _logEntries.value = (_logEntries.value + message).takeLast(500)
            }
        }
    }

    fun clearLog() {
        _logEntries.value = emptyList()
    }
}
