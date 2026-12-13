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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.luc4n3x.levyra.data.mornye.MornyeBridge
import com.luc4n3x.levyra.data.mornye.MornyeCatalogExtension
import com.luc4n3x.levyra.data.mornye.MornyeInstalledExtension
import com.luc4n3x.levyra.data.mornye.MornyeSettings
import com.luc4n3x.levyra.ui.theme.LevyraCyan
import com.luc4n3x.levyra.ui.theme.LevyraMuted
import com.luc4n3x.levyra.ui.theme.LevyraOnAccent
import com.luc4n3x.levyra.ui.theme.LevyraPanel
import com.luc4n3x.levyra.ui.theme.LevyraText
import kotlinx.coroutines.launch

@Composable
internal fun MornyeSettingsPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var settings by remember { mutableStateOf(MornyeSettings()) }
    var repoInput by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf<List<MornyeInstalledExtension>>(emptyList()) }
    var catalog by remember { mutableStateOf<List<MornyeCatalogExtension>>(emptyList()) }
    var cacheBytes by remember { mutableStateOf(0L) }
    var cacheFiles by remember { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    val tasteProfile by com.luc4n3x.levyra.data.LocalTasteProfileStore.profileFlow.collectAsState()

    suspend fun reloadAll() {
        MornyeBridge.ensurePrefs(context)
        settings = MornyeBridge.currentSettings()
        runCatching { MornyeBridge.listInstalled(context) }
            .onSuccess { installed = it }
            .onFailure { statusMessage = "Init warning: ${it.message}" }
        runCatching { MornyeBridge.cacheStats(context) }
            .onSuccess {
                cacheBytes = it.totalBytes.toLong()
                cacheFiles = it.fileCount.toLong()
            }
    }

    LaunchedEffect(Unit) {
        reloadAll()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(LevyraPanel)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Mornye Rust Engine (FLAC & Cache-on-Play)",
            color = LevyraText,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
        Text(
            text = "Add a Mornye extension repository and install extensions for no-VPN FLAC downloads and Cache-on-Play streaming.",
            color = LevyraMuted,
            fontSize = 12.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Cache-on-Play Streaming (Rust)", color = LevyraText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("Downloads tracks via Mornye into a rolling cache & plays immediately.", color = LevyraMuted, fontSize = 12.sp)
            }
            Switch(
                checked = settings.cacheOnPlayEnabled,
                onCheckedChange = { checked ->
                    settings = MornyeBridge.updateSettings(context) { it.copy(cacheOnPlayEnabled = checked) }
                }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("FLAC Downloads via Mornye", color = LevyraText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("Routes Levyra's Download button through your Mornye extensions.", color = LevyraMuted, fontSize = 12.sp)
            }
            Switch(
                checked = settings.flacDownloadsEnabled,
                onCheckedChange = { checked ->
                    settings = MornyeBridge.updateSettings(context) { it.copy(flacDownloadsEnabled = checked) }
                }
            )
        }

        // Streaming Quality selector (128k / 320k / FLAC / Hi-Res)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Streaming Quality: ${settings.streamingQuality.label} (${settings.streamingQuality.approxSize}/song)",
                color = LevyraText,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.luc4n3x.levyra.data.mornye.MornyeAudioQuality.entries.forEach { quality ->
                    val selected = settings.streamingQuality == quality
                    OutlinedButton(
                        onClick = {
                            settings = MornyeBridge.updateSettings(context) { it.copy(streamingQuality = quality) }
                        },
                        colors = if (selected) ButtonDefaults.buttonColors(
                            containerColor = LevyraCyan,
                            contentColor = LevyraOnAccent
                        ) else ButtonDefaults.outlinedButtonColors(contentColor = LevyraText),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(quality.shortLabel, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }

        // Download Quality selector (128k / 320k / FLAC / Hi-Res)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Download Quality: ${settings.downloadQuality.label} (${settings.downloadQuality.approxSize}/song)",
                color = LevyraText,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.luc4n3x.levyra.data.mornye.MornyeAudioQuality.entries.forEach { quality ->
                    val selected = settings.downloadQuality == quality
                    OutlinedButton(
                        onClick = {
                            settings = MornyeBridge.updateSettings(context) { it.copy(downloadQuality = quality) }
                        },
                        colors = if (selected) ButtonDefaults.buttonColors(
                            containerColor = LevyraCyan,
                            contentColor = LevyraOnAccent
                        ) else ButtonDefaults.outlinedButtonColors(contentColor = LevyraText),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(quality.shortLabel, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }

        // Repository input
        OutlinedTextField(
            value = repoInput,
            onValueChange = { repoInput = it },
            label = { Text("Mornye Extension Repo URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                enabled = !busy && repoInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = LevyraCyan, contentColor = LevyraOnAccent),
                onClick = {
                    busy = true
                    statusMessage = "Adding repository..."
                    scope.launch {
                        runCatching {
                            val resolved = MornyeBridge.addRegistryUrl(context, repoInput)
                            repoInput = ""
                            settings = MornyeBridge.currentSettings()
                            catalog = MornyeBridge.fetchCatalog(context, forceRefresh = true)
                            statusMessage = "Added repo: $resolved (${catalog.size} extensions)"
                        }.onFailure {
                            statusMessage = "Repo error: ${it.message}"
                        }
                        busy = false
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Add Repo")
            }

            OutlinedButton(
                enabled = !busy && settings.registryUrls.isNotEmpty(),
                onClick = {
                    busy = true
                    statusMessage = "Refreshing catalog..."
                    scope.launch {
                        runCatching {
                            catalog = MornyeBridge.fetchCatalog(context, forceRefresh = true)
                            statusMessage = "Loaded ${catalog.size} extensions from ${settings.registryUrls.size} repo(s)."
                        }.onFailure {
                            statusMessage = "Catalog error: ${it.message}"
                        }
                        busy = false
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Refresh Catalog")
            }
        }

        if (settings.registryUrls.isNotEmpty()) {
            Text("Configured Repositories", color = LevyraText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            settings.registryUrls.forEach { url ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = url,
                        color = LevyraMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                runCatching { MornyeBridge.removeRegistryUrl(context, url) }
                                settings = MornyeBridge.currentSettings()
                            }
                        }
                    ) {
                        Text("Remove")
                    }
                }
            }
        }

        if (catalog.isNotEmpty()) {
            Text("Available in Catalog", color = LevyraText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            catalog.forEach { ext ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${ext.name} ${ext.version}", color = LevyraText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        if (ext.description.isNotBlank()) {
                            Text(ext.description, color = LevyraMuted, fontSize = 11.sp)
                        }
                    }
                    Button(
                        enabled = !busy && !ext.installed,
                        onClick = {
                            busy = true
                            statusMessage = "Installing ${ext.name}..."
                            scope.launch {
                                runCatching {
                                    installed = MornyeBridge.installFromRegistry(context, ext.id, ext.registryUrl)
                                    catalog = catalog.map { if (it.id == ext.id) it.copy(installed = true) else it }
                                    statusMessage = "Installed ${ext.name}."
                                }.onFailure {
                                    statusMessage = "Install failed: ${it.message}"
                                }
                                busy = false
                            }
                        }
                    ) {
                        Text(if (ext.installed) "Installed" else "Install")
                    }
                }
            }
        }

        if (installed.isNotEmpty()) {
            Text("Installed Extensions (${installed.size})", color = LevyraText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            installed.forEach { ext ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${ext.name} ${ext.version}", color = LevyraText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(ext.id, color = LevyraMuted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = ext.enabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                runCatching {
                                    installed = MornyeBridge.setExtensionEnabled(context, ext.id, enabled)
                                }
                            }
                        }
                    )
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                runCatching {
                                    installed = MornyeBridge.uninstallExtension(context, ext.id)
                                    statusMessage = "Removed ${ext.name}."
                                }
                            }
                        }
                    ) {
                        Text("Remove")
                    }
                }
            }
        }

        // Rust Cache-on-Play storage controls
        val usedMb = cacheBytes / (1024L * 1024L)
        Text(
            text = "Cache-on-Play Storage: $usedMb MB / ${settings.maxCacheMb} MB ($cacheFiles tracks)",
            color = LevyraText,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(512L, 1024L, 2048L).forEach { mb ->
                FilterChip(
                    selected = settings.maxCacheMb == mb,
                    onClick = {
                        settings = MornyeBridge.updateSettings(context) { it.copy(maxCacheMb = mb) }
                    },
                    label = { Text(if (mb >= 1024L) "${mb / 1024} GB" else "$mb MB") }
                )
            }
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        runCatching {
                            val freed = MornyeBridge.clearCache(context)
                            reloadAll()
                            statusMessage = "Cleared ${freed / (1024L * 1024L)} MB from Cache-on-Play."
                        }
                    }
                }
            ) {
                Text("Clear")
            }
        }

        // Phone Music Taste Profile (feeds Your Orbit)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Your Orbit Phone Taste Profile: ${tasteProfile.totalTracksAnalyzed} songs analyzed",
                color = LevyraText,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            )
            if (tasteProfile.topArtists.isNotEmpty()) {
                Text(
                    text = "Top artists: ${tasteProfile.topArtists.take(5).joinToString(", ")}",
                    color = LevyraMuted,
                    fontSize = 11.sp
                )
            }
            if (tasteProfile.topGenres.isNotEmpty()) {
                Text(
                    text = "Top genres: ${tasteProfile.topGenres.take(4).joinToString(", ")}",
                    color = LevyraMuted,
                    fontSize = 11.sp
                )
            }
            val metaBits = buildList {
                if (tasteProfile.avgBpm > 40f) add("~${tasteProfile.avgBpm.toInt()} BPM")
                if (tasteProfile.avgEnergy > 0f) add("Energy ${tasteProfile.avgEnergy.toInt()}/100")
                if (tasteProfile.topDecades.isNotEmpty()) add("Eras: ${tasteProfile.topDecades.take(3).joinToString(", ")}")
                if (tasteProfile.topScripts.isNotEmpty()) add("Scripts: ${tasteProfile.topScripts.joinToString(", ")}")
                if (tasteProfile.discoveredTracks.isNotEmpty()) add("${tasteProfile.discoveredTracks.size} Deezer discoveries")
            }
            if (metaBits.isNotEmpty()) {
                Text(
                    text = metaBits.joinToString(" · "),
                    color = LevyraCyan,
                    fontSize = 11.sp
                )
            }
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    statusMessage = "Analyzing phone music for Your Orbit..."
                    scope.launch {
                        val updated = com.luc4n3x.levyra.data.LocalTasteProfileStore.runInitialFullAnalysisIfNeeded(
                            context = context,
                            force = true
                        )
                        statusMessage = "Analyzed ${updated.totalTracksAnalyzed} songs (${updated.artistWeights.size} artists) for Your Orbit."
                        busy = false
                    }
                }
            ) {
                Text("Re-scan Phone Music")
            }
        }

        statusMessage?.let { msg ->
            Text(text = msg, color = LevyraCyan, fontSize = 12.sp)
        }
    }
}
