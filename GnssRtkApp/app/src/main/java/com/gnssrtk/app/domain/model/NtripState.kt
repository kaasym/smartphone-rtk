package com.gnssrtk.app.domain.model

sealed class NtripState {
    data object Disconnected : NtripState()
    data object Connecting : NtripState()
    data class Connected(val mountpoint: String) : NtripState()
    data class Error(val message: String) : NtripState()
}
