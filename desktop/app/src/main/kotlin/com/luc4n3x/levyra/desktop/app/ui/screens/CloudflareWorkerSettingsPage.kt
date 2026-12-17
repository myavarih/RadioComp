package com.luc4n3x.levyra.desktop.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.luc4n3x.levyra.data.network.CloudflareWorkerConfig
import com.luc4n3x.levyra.data.network.CloudflareWorkerSettings
import com.luc4n3x.levyra.data.network.CloudflareWorkerTestResult
import com.luc4n3x.levyra.desktop.app.ui.components.tracksTextInputFocus
import com.luc4n3x.levyra.desktop.core.model.DesktopSettings
import kotlinx.coroutines.launch

@Composable
internal fun CloudflareWorkerSettingsPage(
    settings: DesktopSettings,
    onUpdate: ((DesktopSettings) -> DesktopSettings) -> Unit,
    onSyncNow: (suspend () -> com.luc4n3x.levyra.desktop.core.sync.CloudSyncResult)? = null
) {
    val scope = rememberCoroutineScope()
    var enabled by remember(settings.cloudflareWorkerEnabled) { mutableStateOf(settings.cloudflareWorkerEnabled) }
    var baseUrl by remember(settings.cloudflareWorkerUrl) { mutableStateOf(settings.cloudflareWorkerUrl) }
    var token by remember(settings.cloudflareWorkerToken) { mutableStateOf(settings.cloudflareWorkerToken) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<CloudflareWorkerTestResult?>(null) }
    var savedBanner by remember { mutableStateOf(false) }

    LaunchedEffect(enabled, baseUrl, token) {
        savedBanner = false
    }

    SettingsSection(title = "Cloudflare Worker Proxy") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                Text(
                    "Enable Worker Proxy",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Route API, metadata, lyrics, and artwork requests through your Cloudflare Worker. Direct audio streams stay local.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    enabled = checked
                    onUpdate { it.copy(cloudflareWorkerEnabled = checked) }
                }
            )
        }

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Worker URL") },
            placeholder = { Text("https://levyra-mornye-proxy.your-subdomain.workers.dev") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().tracksTextInputFocus()
        )

        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Shared Token (optional)") },
            placeholder = { Text("X-Levyra-Token") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().tracksTextInputFocus()
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    val cleanedUrl = baseUrl.trim().trimEnd('/')
                    val cleanedToken = token.trim()
                    baseUrl = cleanedUrl
                    token = cleanedToken
                    onUpdate {
                        it.copy(
                            cloudflareWorkerEnabled = enabled,
                            cloudflareWorkerUrl = cleanedUrl,
                            cloudflareWorkerToken = cleanedToken
                        )
                    }
                    savedBanner = true
                }
            ) {
                Text("Save")
            }

            OutlinedButton(
                enabled = !testing && baseUrl.trim().startsWith("https://"),
                onClick = {
                    testing = true
                    testResult = null
                    scope.launch {
                        testResult = CloudflareWorkerConfig.testConnection(
                            CloudflareWorkerSettings(
                                enabled = true,
                                baseUrl = baseUrl,
                                token = token
                            )
                        )
                        testing = false
                    }
                }
            ) {
                Text(if (testing) "Testing..." else "Test Connection")
            }

            if (savedBanner) {
                Text(
                    "Saved",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        testResult?.let { result ->
            Text(
                text = if (result.ok) "✓ ${result.message}" else "✗ ${result.message}",
                style = MaterialTheme.typography.bodySmall,
                color = if (result.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
    }

    var syncEnabled by remember(settings.cloudSyncEnabled) { mutableStateOf(settings.cloudSyncEnabled) }
    var syncId by remember(settings.cloudSyncId) { mutableStateOf(settings.cloudSyncId) }
    var syncing by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf<com.luc4n3x.levyra.desktop.core.sync.CloudSyncResult?>(null) }

    SettingsSection(title = "Cloudflare Stats Sync") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                Text("Auto-Sync Stats & Library", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Sync play counts, 5-star ratings, favorites, playlists, and listening history across Android and Desktop using your Worker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = syncEnabled,
                onCheckedChange = { checked ->
                    syncEnabled = checked
                    onUpdate { it.copy(cloudSyncEnabled = checked) }
                }
            )
        }

        OutlinedTextField(
            value = syncId,
            onValueChange = { syncId = it },
            label = { Text("Sync ID (use the same ID on Android & Desktop)") },
            placeholder = { Text("rc-xxxxxxxxxxxx") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().tracksTextInputFocus()
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    val cleaned = syncId.trim()
                    syncId = cleaned
                    onUpdate { it.copy(cloudSyncEnabled = syncEnabled, cloudSyncId = cleaned) }
                }
            ) {
                Text("Save Sync ID")
            }

            OutlinedButton(
                onClick = {
                    val generated = com.luc4n3x.levyra.desktop.core.sync.CloudflareStatsSyncEngine.generateSyncId()
                    syncId = generated
                    onUpdate { it.copy(cloudSyncId = generated) }
                }
            ) {
                Text("Generate ID")
            }

            OutlinedButton(
                enabled = syncId.isNotBlank(),
                onClick = { com.luc4n3x.levyra.desktop.app.ui.components.copyTextToClipboard(syncId.trim()) }
            ) {
                Text("Copy ID")
            }

            if (onSyncNow != null) {
                OutlinedButton(
                    enabled = !syncing && syncId.isNotBlank(),
                    onClick = {
                        val cleaned = syncId.trim()
                        onUpdate { it.copy(cloudSyncId = cleaned, cloudflareWorkerUrl = baseUrl.trim().trimEnd('/'), cloudflareWorkerToken = token.trim()) }
                        syncing = true
                        syncStatus = null
                        scope.launch {
                            syncStatus = onSyncNow()
                            syncing = false
                        }
                    }
                ) {
                    Text(if (syncing) "Syncing..." else "Sync Now")
                }
            }
        }

        syncStatus?.let { result ->
            Text(
                text = if (result.ok) "✓ ${result.message}" else "✗ ${result.message}",
                style = MaterialTheme.typography.bodySmall,
                color = if (result.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
    }
}
