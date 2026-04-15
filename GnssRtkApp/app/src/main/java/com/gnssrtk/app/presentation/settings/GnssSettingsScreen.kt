package com.gnssrtk.app.presentation.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import java.util.Locale

@Composable
fun GnssSettingsScreen(
    onNavigateToConfig: () -> Unit,
    onNavigateToLog: () -> Unit,
    viewModel: GnssSettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text("Einstellungen", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(12.dp))

        // NTRIP Config shortcut
        Card(
            modifier = Modifier.fillMaxWidth(),
            onClick = onNavigateToConfig
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("NTRIP Konfiguration", fontWeight = FontWeight.Bold)
                Text("Host, Port, Mountpoint, Zugangsdaten", style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            onClick = onNavigateToLog
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Log-Ansicht", fontWeight = FontWeight.Bold)
                Text("NTRIP, RTCM, Position Logs", style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text("GNSS Einstellungen", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        // Elevation Mask
        Text(String.format(Locale.US, "Elevationsmaske: %.0f\u00B0", state.elevationMask))
        Slider(
            value = state.elevationMask,
            onValueChange = { viewModel.setElevationMask(it) },
            valueRange = 0f..45f,
            steps = 8,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        // CN0 Threshold
        Text(String.format(Locale.US, "CN0 Schwellwert: %.0f dB-Hz", state.cn0Threshold))
        Slider(
            value = state.cn0Threshold,
            onValueChange = { viewModel.setCn0Threshold(it) },
            valueRange = 0f..35f,
            steps = 6,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Mock Location
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Mock Location Provider")
                Text("Korrigierte Position an Android senden", style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = state.mockLocationEnabled,
                onCheckedChange = { viewModel.setMockLocationEnabled(it) }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // RTK
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("RTK Engine (RTKLIB)")
                Text("Eigene Positionsberechnung aus Rohmessungen", style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = state.rtkEnabled,
                onCheckedChange = { viewModel.setRtkEnabled(it) }
            )
        }
    }
}
