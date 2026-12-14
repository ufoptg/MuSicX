/**
 * MuSicX Project (C) 2026
 * Credits to Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.playback.DiagnosticReport
import com.metrolist.music.playback.DiagnosticStatus
import com.metrolist.music.playback.formatDiagnosticReport
import com.metrolist.music.playback.runPlaybackDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosePlaybackScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current

    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<DiagnosticReport?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.diagnose_playback_title)) },
                navigationIcon = {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.diagnose_playback_description),
                style = MaterialTheme.typography.bodyMedium,
            )

            Button(
                onClick = {
                    isRunning = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val currentMediaId = playerConnection?.player?.currentMediaItem?.mediaId
                            val hasNetwork = true // Simplified: assume connected for now
                            runPlaybackDiagnostics(
                                currentMediaId = currentMediaId,
                                hasNetwork = hasNetwork,
                                isMetered = false,
                            )
                        }
                        report = result
                        isRunning = false
                    }
                },
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    stringResource(
                        if (isRunning) R.string.diagnose_running else R.string.diagnose_run_button
                    )
                )
            }

            report?.let { diagnosticReport ->
                // Copy and Share buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val text = formatDiagnosticReport(diagnosticReport)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("Diagnostics", text)
                            clipboard.setPrimaryClip(clip)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.diagnose_copy))
                    }

                    OutlinedButton(
                        onClick = {
                            val text = formatDiagnosticReport(diagnosticReport)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                                putExtra(Intent.EXTRA_SUBJECT, "MuSicX Playback Diagnostics")
                            }
                            context.startActivity(Intent.createChooser(intent, "Share diagnostics"))
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.diagnose_share))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Report sections
                diagnosticReport.sections.forEach { section ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = when (section.status) {
                                    DiagnosticStatus.OK -> Icons.Filled.CheckCircle
                                    DiagnosticStatus.WARNING -> Icons.Filled.Warning
                                    DiagnosticStatus.FAILED -> Icons.Filled.Error
                                },
                                contentDescription = section.status.name,
                                tint = when (section.status) {
                                    DiagnosticStatus.OK -> Color(0xFF4CAF50)
                                    DiagnosticStatus.WARNING -> Color(0xFFFF9800)
                                    DiagnosticStatus.FAILED -> Color(0xFFF44336)
                                },
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = section.name,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = section.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
