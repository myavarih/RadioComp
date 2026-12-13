package com.luc4n3x.levyra.ui.mornye

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luc4n3x.levyra.data.mornye.MornyeAudioQuality
import com.luc4n3x.levyra.data.mornye.MornyeBridge
import com.luc4n3x.levyra.data.mornye.MornyeInstalledExtension
import com.luc4n3x.levyra.ui.artwork.SeamlessArtworkImage

/**
 * Mornye-style Download Picker sheet: lets the user pick both Service/Extension
 * (Auto, JioSaavn, Tidal, Qobuz, etc.) and Audio Quality (128k / 320k / FLAC / Hi-Res)
 * before starting a download.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MornyeDownloadPickerHost() {
    val request by MornyeBridge.pendingDownloadChoice.collectAsStateWithLifecycle()
    val active = request ?: return
    val context = LocalContext.current
    val settings = remember(active) { MornyeBridge.currentSettings() }

    var installed by remember(active) { mutableStateOf<List<MornyeInstalledExtension>>(emptyList()) }
    LaunchedEffect(active) {
        installed = runCatching {
            MornyeBridge.listInstalled(context).filter { it.enabled }
        }.getOrDefault(emptyList())
    }

    var selectedProviderId by remember(active) { mutableStateOf<String?>(null) } // null = Auto
    var selectedQuality by remember(active) { mutableStateOf(settings.downloadQuality) }

    val availableQualities = remember(selectedProviderId) {
        when (selectedProviderId) {
            "jiosaavn" -> listOf(MornyeAudioQuality.HIGH_320, MornyeAudioQuality.DATA_SAVER)
            "qobuz-web" -> listOf(MornyeAudioQuality.LOSSLESS, MornyeAudioQuality.HI_RES)
            else -> MornyeAudioQuality.entries
        }
    }
    LaunchedEffect(availableQualities) {
        if (selectedQuality !in availableQualities) {
            selectedQuality = availableQualities.first()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { MornyeBridge.dismissDownloadChoice() },
        containerColor = Color(0xFF14151B),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Track header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SeamlessArtworkImage(
                    url = active.track.largeThumbnailUrl.ifBlank { active.track.thumbnailUrl },
                    contentDescription = active.track.title,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    fallback = {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color.White.copy(alpha = 0.08f))
                        )
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = active.track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = active.track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Provider / Extension selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Source",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedProviderId == null,
                        onClick = { selectedProviderId = null },
                        label = { Text("Auto (Best)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF22D3EE).copy(alpha = 0.22f),
                            selectedLabelColor = Color(0xFF67E8F9)
                        )
                    )
                    installed.forEach { ext ->
                        FilterChip(
                            selected = selectedProviderId == ext.id,
                            onClick = { selectedProviderId = ext.id },
                            label = { Text(ext.name.ifBlank { ext.id }) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF22D3EE).copy(alpha = 0.22f),
                                selectedLabelColor = Color(0xFF67E8F9)
                            )
                        )
                    }
                }
            }

            // Quality cards
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Quality",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f)
                )
                availableQualities.forEach { quality ->
                    val isSelected = selectedQuality == quality
                    val (title, subtitle, badge) = when (quality) {
                        MornyeAudioQuality.DATA_SAVER -> Triple("Data Saver", "~3 MB · Fast & lightweight", "128k")
                        MornyeAudioQuality.HIGH_320 -> Triple("High (320 kbps)", "~7 MB · Crisp AAC / MP3", "320k")
                        MornyeAudioQuality.LOSSLESS -> Triple("Lossless FLAC", "~25–35 MB · 16-bit / 44.1 kHz", "FLAC")
                        MornyeAudioQuality.HI_RES -> Triple("Hi-Res Lossless", "~60–100 MB · 24-bit studio master", "24-BIT")
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedQuality = quality },
                        color = if (isSelected) Color(0xFF22D3EE).copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) Color(0xFF22D3EE).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = subtitle,
                                    color = Color.White.copy(alpha = 0.62f),
                                    fontSize = 12.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) Color(0xFF22D3EE).copy(alpha = 0.25f)
                                        else Color.White.copy(alpha = 0.09f)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = badge,
                                    color = if (isSelected) Color(0xFF67E8F9) else Color.White.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (isSelected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF22D3EE),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val confirm = active.onConfirm
                    MornyeBridge.dismissDownloadChoice()
                    confirm(selectedQuality, selectedProviderId)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF22D3EE),
                    contentColor = Color(0xFF0A0D12)
                )
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Download", fontWeight = FontWeight.Bold)
            }
        }
    }
}
