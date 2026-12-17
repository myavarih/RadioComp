package com.luc4n3x.levyra.desktop.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.luc4n3x.levyra.desktop.app.ui.components.tracksTextInputFocus
import com.luc4n3x.levyra.desktop.core.model.DesktopSettings
import com.luc4n3x.levyra.desktop.core.mornye.DesktopMornyeCacheEngine
import com.luc4n3x.levyra.desktop.core.mornye.DesktopMornyeCatalogExtension
import com.luc4n3x.levyra.desktop.core.mornye.DesktopMornyeInstalledExtension
import com.luc4n3x.levyra.desktop.core.mornye.DesktopMornyeRustBridge
import kotlinx.coroutines.launch

@Composable
internal fun MornyeSettingsSection(
    settings: DesktopSettings,
    mornyeCache: DesktopMornyeCacheEngine,
    rustBridge: DesktopMornyeRustBridge?,
    onUpdate: ((DesktopSettings) -> DesktopSettings) -> Unit
) {
    val scope = rememberCoroutineScope()
    var jvmStats by remember { mutableStateOf(mornyeCache.stats()) }
    var rustStats by remember { mutableStateOf<com.luc4n3x.levyra.desktop.core.mornye.MornyeCacheStats?>(null) }
    var installed by remember { mutableStateOf<List<DesktopMornyeInstalledExtension>>(emptyList()) }
    var catalog by remember { mutableStateOf<List<DesktopMornyeCatalogExtension>>(emptyList()) }
    var loadingCatalog by remember { mutableStateOf(false) }
    var busyExtId by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var registryUrl by remember(settings.mornyeRegistryUrl) { mutableStateOf(settings.mornyeRegistryUrl) }

    LaunchedEffect(rustBridge) {
        if (rustBridge != null) {
            runCatching {
                installed = rustBridge.listInstalled()
                rustStats = rustBridge.rustCacheStats()
            }.onFailure {
                statusText = "Mornye Rust init: ${it.message ?: it.javaClass.simpleName}"
            }
        }
    }

    SettingsSection(title = "Mornye Rust Engine & Extensions") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                Text("Enable Mornye Cache-on-Play & Extensions", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Stream and download directly through Mornye Rust extensions (Tidal, Qobuz, JioSaavn, Deezer) before YouTube fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.mornyeCacheOnPlayEnabled,
                onCheckedChange = { checked -> onUpdate { it.copy(mornyeCacheOnPlayEnabled = checked) } }
            )
        }

        val totalEntries = jvmStats.entryCount + (rustStats?.entryCount ?: 0)
        val totalUsedMb = (jvmStats.totalBytes + (rustStats?.totalBytes ?: 0L)) / (1024 * 1024)
        Text(
            "Engine: ${rustBridge?.statusSummary() ?: "JVM fallback"} · Cached: $totalEntries tracks (${totalUsedMb} MB / ${settings.mornyeMaxCacheMb} MB)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = registryUrl,
            onValueChange = { registryUrl = it },
            label = { Text("Mornye Extension Registry URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().tracksTextInputFocus()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !loadingCatalog && rustBridge != null,
                onClick = {
                    val clean = registryUrl.trim()
                    onUpdate { it.copy(mornyeRegistryUrl = clean) }
                    loadingCatalog = true
                    statusText = null
                    scope.launch {
                        runCatching {
                            rustBridge?.updateRegistryUrl(clean)
                            catalog = rustBridge?.fetchCatalog(forceRefresh = true).orEmpty()
                            installed = rustBridge?.listInstalled().orEmpty()
                            statusText = "Loaded ${catalog.size} extension(s) from registry"
                        }.onFailure {
                            statusText = "Registry error: ${it.message ?: it.javaClass.simpleName}"
                        }
                        loadingCatalog = false
                    }
                }
            ) {
                Text(if (loadingCatalog) "Loading Catalog..." else "Load Registry Catalog")
            }

            OutlinedButton(onClick = {
                mornyeCache.clearCache()
                jvmStats = mornyeCache.stats()
                scope.launch {
                    rustBridge?.clearRustCache()
                    rustStats = rustBridge?.rustCacheStats()
                    statusText = "Mornye cache cleared"
                }
            }) {
                Text("Clear Cache")
            }
        }

        statusText?.let { msg ->
            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        if (installed.isNotEmpty()) {
            Text("Installed Extensions (${installed.size})", style = MaterialTheme.typography.labelLarge)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                installed.forEach { ext ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("${ext.name} (${ext.version})", style = MaterialTheme.typography.titleSmall)
                            if (ext.description.isNotBlank()) {
                                Text(ext.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = ext.enabled,
                                enabled = busyExtId == null,
                                onCheckedChange = { enabled ->
                                    busyExtId = ext.id
                                    scope.launch {
                                        runCatching {
                                            installed = rustBridge?.setExtensionEnabled(ext.id, enabled).orEmpty()
                                        }
                                        busyExtId = null
                                    }
                                }
                            )
                            OutlinedButton(
                                enabled = busyExtId == null,
                                onClick = {
                                    busyExtId = ext.id
                                    scope.launch {
                                        runCatching {
                                            installed = rustBridge?.uninstallExtension(ext.id).orEmpty()
                                            catalog = catalog.map { if (it.id == ext.id) it.copy(installed = false) else it }
                                        }
                                        busyExtId = null
                                    }
                                }
                            ) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }

        val available = catalog.filterNot { it.installed }
        if (available.isNotEmpty()) {
            Text("Available in Registry (${available.size})", style = MaterialTheme.typography.labelLarge)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                available.forEach { ext ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("${ext.name} (${ext.version})", style = MaterialTheme.typography.titleSmall)
                            if (ext.description.isNotBlank()) {
                                Text(ext.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Button(
                            enabled = busyExtId == null,
                            onClick = {
                                busyExtId = ext.id
                                statusText = "Installing ${ext.name}..."
                                scope.launch {
                                    runCatching {
                                        installed = rustBridge?.installExtension(ext.id, ext.registryUrl).orEmpty()
                                        catalog = catalog.map { if (it.id == ext.id) it.copy(installed = true) else it }
                                        statusText = "Installed ${ext.name}"
                                    }.onFailure {
                                        statusText = "Install failed for ${ext.name}: ${it.message ?: it.javaClass.simpleName}"
                                    }
                                    busyExtId = null
                                }
                            }
                        ) {
                            Text(if (busyExtId == ext.id) "Installing..." else "Install")
                        }
                    }
                }
            }
        }
    }
}
