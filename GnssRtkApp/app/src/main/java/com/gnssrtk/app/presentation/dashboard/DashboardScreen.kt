package com.gnssrtk.app.presentation.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.gnssrtk.app.domain.model.NtripConfig
import com.gnssrtk.app.domain.model.NtripState
import java.util.Locale

@Composable
fun DashboardScreen(
    onNavigateToConfig: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Connection Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = when (state.ntripState) {
                    is NtripState.Connected -> Color(0xFF1B5E20).copy(alpha = 0.1f)
                    is NtripState.Connecting -> Color(0xFFF57F17).copy(alpha = 0.1f)
                    is NtripState.Error -> Color(0xFFB71C1C).copy(alpha = 0.1f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = when (val s = state.ntripState) {
                        is NtripState.Connected -> "Connected: ${s.mountpoint}"
                        is NtripState.Connecting -> "Connecting..."
                        is NtripState.Error -> "Error: ${s.message}"
                        is NtripState.Disconnected -> "Disconnected"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                if (state.isRunning) {
                    val duration = state.connectionDuration / 1000
                    Text(
                        text = String.format(
                            Locale.US, "Uptime: %02d:%02d:%02d",
                            duration / 3600, (duration % 3600) / 60, duration % 60
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Connect/Disconnect buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!state.isRunning) {
                Button(
                    onClick = { viewModel.connect(NtripConfig()) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Connect")
                }
                OutlinedButton(
                    onClick = onNavigateToConfig,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Config")
                }
            } else {
                Button(
                    onClick = { viewModel.disconnect() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Disconnect")
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // RTCM Stats
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("RTCM Data", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                InfoRow("Data Rate", String.format(Locale.US, "%.1f B/s", state.rtcmStats.bytesPerSecond))
                InfoRow("Total Bytes", "${state.rtcmStats.bytesReceived}")
                InfoRow("Frames", "${state.rtcmStats.totalFrames}")

                if (state.rtcmStats.messageCountByType.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Message Types:", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    state.rtcmStats.messageCountByType.toSortedMap().forEach { (type, count) ->
                        InfoRow("  Type $type", "$count")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // RTK Solution
        val rtk = state.rtkSolution
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = when (state.fixType) {
                    com.gnssrtk.app.domain.model.FixType.RTK_FIX -> Color(0xFF1B5E20).copy(alpha = 0.15f)
                    com.gnssrtk.app.domain.model.FixType.RTK_FLOAT -> Color(0xFFF57F17).copy(alpha = 0.15f)
                    com.gnssrtk.app.domain.model.FixType.DGNSS -> Color(0xFF0D47A1).copy(alpha = 0.1f)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("RTK Solution", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                InfoRow("Fix Type", state.fixType.label)
                if (state.gpsAccuracy > 0f) {
                    InfoRow("GPS Accuracy", String.format(Locale.US, "%.1f m", state.gpsAccuracy))
                }
                if (rtk != null) {
                    InfoRow("RTK Accuracy", String.format(Locale.US, "%.3f m", rtk.accuracy))
                    InfoRow("Satellites", "${rtk.satellitesUsed}")
                    InfoRow("Corr. Age", String.format(Locale.US, "%.1f s", rtk.correctionAge))
                } else {
                    InfoRow("RTK Status", if (state.isRunning) "Waiting for solution..." else "Inactive")
                }
                InfoRow("Mock Location", if (state.mockLocationActive) "Active" else "Off")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Position
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Position", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                val pos = state.position
                if (pos != null) {
                    InfoRow("Latitude", String.format(Locale.US, "%.8f", pos.latitude))
                    InfoRow("Longitude", String.format(Locale.US, "%.8f", pos.longitude))
                    InfoRow("Altitude", String.format(Locale.US, "%.1f m", pos.altitude))
                    if (!pos.barometricAltitude.isNaN()) {
                        InfoRow("Baro Alt", String.format(Locale.US, "%.1f m", pos.barometricAltitude))
                    }
                    InfoRow("Accuracy", String.format(Locale.US, "%.1f m", pos.accuracy))
                    InfoRow("Speed", String.format(Locale.US, "%.1f m/s", pos.speed))
                    InfoRow("Satellites", "${state.satellitesUsed} / ${state.satellitesTracked}")
                } else {
                    Text("No position", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
