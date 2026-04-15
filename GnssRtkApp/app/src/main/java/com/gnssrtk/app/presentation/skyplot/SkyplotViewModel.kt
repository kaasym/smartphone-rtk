package com.gnssrtk.app.presentation.skyplot

import androidx.lifecycle.ViewModel
import com.gnssrtk.app.domain.model.SatelliteInfo
import com.gnssrtk.app.service.GnssServiceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class SkyplotViewModel @Inject constructor(
    serviceState: GnssServiceState
) : ViewModel() {
    val satellites: StateFlow<List<SatelliteInfo>> = serviceState.satellites
}
