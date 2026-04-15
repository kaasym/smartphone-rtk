package com.gnssrtk.app.presentation.skyplot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun SkyplotScreen(
    viewModel: SkyplotViewModel = hiltViewModel()
) {
    val satellites by viewModel.satellites.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            "Skyplot",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            "${satellites.size} satellites tracked, ${satellites.count { it.usedInFix }} in fix",
            style = MaterialTheme.typography.bodySmall
        )

        SkyplotCanvas(
            satellites = satellites,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}
