package com.luc4n3x.levyra.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luc4n3x.levyra.data.network.CloudflareWorkerConfig
import com.luc4n3x.levyra.data.network.CloudflareWorkerSettings
import com.luc4n3x.levyra.data.network.CloudflareWorkerTestResult
import com.luc4n3x.levyra.ui.theme.LevyraCyan
import com.luc4n3x.levyra.ui.theme.LevyraMuted
import com.luc4n3x.levyra.ui.theme.LevyraOnAccent
import com.luc4n3x.levyra.ui.theme.LevyraPanel
import com.luc4n3x.levyra.ui.theme.LevyraText
import kotlinx.coroutines.launch

@Composable
internal fun CloudflareWorkerSettingsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<CloudflareWorkerTestResult?>(null) }
    var savedNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        CloudflareWorkerConfig.initialize(context)
        val cur = CloudflareWorkerConfig.current()
        enabled = cur.enabled
        baseUrl = cur.baseUrl
        token = cur.token
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LevyraPanel)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Cloudflare Worker Proxy (No-VPN APIs)",
                    color = LevyraText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Text(
                    text = "Routes lyrics, charts, metadata, artwork, imports, SponsorBlock & search via your Worker.",
                    color = LevyraMuted,
                    fontSize = 12.sp
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    savedNote = null
                }
            )
        }

        OutlinedTextField(
            value = baseUrl,
            onValueChange = {
                baseUrl = it
                savedNote = null
            },
            label = { Text("Worker Base URL (e.g. https://proxy.yourdomain.com)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = token,
            onValueChange = {
                token = it
                savedNote = null
            },
            label = { Text("Optional X-Levyra-Token secret") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                enabled = !testing && baseUrl.isNotBlank(),
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        testResult = CloudflareWorkerConfig.testConnection(
                            CloudflareWorkerSettings(enabled = enabled, baseUrl = baseUrl, token = token)
                        )
                        testing = false
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (testing) "Testing..." else "Test Worker")
            }

            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = LevyraCyan,
                    contentColor = LevyraOnAccent
                ),
                onClick = {
                    CloudflareWorkerConfig.save(
                        context,
                        CloudflareWorkerSettings(enabled = enabled, baseUrl = baseUrl, token = token)
                    )
                    savedNote = if (enabled && baseUrl.trim().startsWith("https://")) {
                        "Saved & active — API requests now route through your Worker."
                    } else {
                        "Saved."
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Save & Apply")
            }
        }

        testResult?.let { result ->
            Text(
                text = (if (result.ok) "OK: " else "Failed: ") + result.message,
                color = if (result.ok) LevyraCyan else androidx.compose.ui.graphics.Color(0xFFFF6B6B),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        savedNote?.let { note ->
            Text(
                text = note,
                color = LevyraMuted,
                fontSize = 12.sp
            )
        }

        var syncEnabled by remember { mutableStateOf(false) }
        var syncId by remember { mutableStateOf("") }
        var syncing by remember { mutableStateOf(false) }
        var syncResult by remember { mutableStateOf<com.luc4n3x.levyra.data.network.CloudflareSyncResult?>(null) }

        LaunchedEffect(Unit) {
            val s = com.luc4n3x.levyra.data.network.CloudflareStatsSync.readSettings(context)
            syncEnabled = s.enabled
            syncId = s.syncId
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Cloudflare Stats & Library Sync",
                    color = LevyraText,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = "Sync play counts, 5-star ratings, favorites, playlists & history across devices.",
                    color = LevyraMuted,
                    fontSize = 12.sp
                )
            }
            Switch(
                checked = syncEnabled,
                onCheckedChange = { checked ->
                    syncEnabled = checked
                    com.luc4n3x.levyra.data.network.CloudflareStatsSync.saveSettings(
                        context,
                        com.luc4n3x.levyra.data.network.CloudflareSyncSettings(
                            enabled = checked,
                            syncId = syncId
                        )
                    )
                }
            )
        }

        OutlinedTextField(
            value = syncId,
            onValueChange = { syncId = it },
            label = { Text("Sync ID (same ID on Android & Desktop)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val generated = com.luc4n3x.levyra.data.network.CloudflareStatsSync.generateSyncId()
                    syncId = generated
                    com.luc4n3x.levyra.data.network.CloudflareStatsSync.saveSettings(
                        context,
                        com.luc4n3x.levyra.data.network.CloudflareSyncSettings(enabled = syncEnabled, syncId = generated)
                    )
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Generate ID")
            }

            Button(
                enabled = !syncing && syncId.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LevyraCyan,
                    contentColor = LevyraOnAccent
                ),
                onClick = {
                    CloudflareWorkerConfig.save(
                        context,
                        CloudflareWorkerSettings(enabled = enabled, baseUrl = baseUrl, token = token)
                    )
                    com.luc4n3x.levyra.data.network.CloudflareStatsSync.saveSettings(
                        context,
                        com.luc4n3x.levyra.data.network.CloudflareSyncSettings(enabled = syncEnabled, syncId = syncId.trim())
                    )
                    syncing = true
                    syncResult = null
                    scope.launch {
                        syncResult = com.luc4n3x.levyra.data.network.CloudflareStatsSync.syncNow(context)
                        syncing = false
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (syncing) "Syncing..." else "Sync Now")
            }
        }

        syncResult?.let { res ->
            Text(
                text = if (res.ok) "OK: ${res.message}" else "Failed: ${res.message}",
                color = if (res.ok) LevyraCyan else androidx.compose.ui.graphics.Color(0xFFFF6B6B),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
