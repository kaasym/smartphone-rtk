package com.gnssrtk.app.presentation.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Satellite
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(
    val route: String,
    val title: String,
    val icon: ImageVector? = null
) {
    data object Dashboard : Screen("dashboard", "Dashboard", Icons.Default.Dashboard)
    data object Skyplot : Screen("skyplot", "Skyplot", Icons.Default.Satellite)
    data object Signals : Screen("signals", "Signale", Icons.Default.BarChart)
    data object Settings : Screen("settings", "Einstellungen", Icons.Default.Settings)
    data object NtripConfig : Screen("ntrip_config", "NTRIP Config")
    data object Log : Screen("log", "Log")

    companion object {
        val bottomNavItems = listOf(Dashboard, Skyplot, Signals, Settings)
    }
}
