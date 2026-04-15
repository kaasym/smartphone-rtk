package com.gnssrtk.app.presentation.config

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.gnssrtk.app.domain.model.NtripVersion

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NtripConfigScreen(
    onBack: () -> Unit,
    viewModel: NtripConfigViewModel = hiltViewModel()
) {
    val config by viewModel.currentConfig.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val sourceTable by viewModel.sourceTable.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    var showSourceTable by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text("NTRIP Configuration", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = config.name, onValueChange = { viewModel.updateName(it) },
            label = { Text("Profile Name") }, modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = config.host, onValueChange = { viewModel.updateHost(it) },
            label = { Text("Host") }, modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = config.port.toString(), onValueChange = { viewModel.updatePort(it) },
                label = { Text("Port") }, modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = config.mountpoint, onValueChange = { viewModel.updateMountpoint(it) },
                label = { Text("Mountpoint") }, modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = config.username, onValueChange = { viewModel.updateUsername(it) },
            label = { Text("Username") }, modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = config.password, onValueChange = { viewModel.updatePassword(it) },
            label = { Text("Password") }, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation()
        )
        Spacer(modifier = Modifier.height(8.dp))

        // NTRIP Version
        var versionExpanded by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(
            expanded = versionExpanded,
            onExpandedChange = { versionExpanded = it }
        ) {
            OutlinedTextField(
                value = config.ntripVersion.label,
                onValueChange = {},
                readOnly = true,
                label = { Text("NTRIP Version") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = versionExpanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = versionExpanded, onDismissRequest = { versionExpanded = false }) {
                NtripVersion.entries.forEach { version ->
                    DropdownMenuItem(
                        text = { Text(version.label) },
                        onClick = {
                            viewModel.updateVersion(version)
                            versionExpanded = false
                        }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = config.ggaInterval.toString(),
            onValueChange = { viewModel.updateGgaInterval(it) },
            label = { Text("GGA Interval (s)") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.saveProfile() }, modifier = Modifier.weight(1f)) {
                Text("Save Profile")
            }
            OutlinedButton(
                onClick = { viewModel.fetchSourceTable(); showSourceTable = true },
                modifier = Modifier.weight(1f)
            ) {
                Text("Source Table")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Back to Dashboard")
        }

        // Saved profiles
        if (profiles.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Text("Saved Profiles", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            for (profile in profiles) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable { viewModel.loadProfile(profile) }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, fontWeight = FontWeight.Bold)
                            Text("${profile.host}:${profile.port}/${profile.mountpoint}",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { viewModel.deleteProfile(profile.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
        }

        // Source Table Dialog
        if (showSourceTable && sourceTable.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { showSourceTable = false },
                title = { Text("Source Table") },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        for (entry in sourceTable) {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clickable {
                                        viewModel.selectMountpoint(entry.mountpoint)
                                        showSourceTable = false
                                    }
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(entry.mountpoint, fontWeight = FontWeight.Bold)
                                    Text("${entry.format} ${entry.navSystem}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSourceTable = false }) { Text("Close") }
                }
            )
        }
    }
}
