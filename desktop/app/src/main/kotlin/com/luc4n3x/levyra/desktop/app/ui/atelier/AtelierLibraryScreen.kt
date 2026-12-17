package com.luc4n3x.levyra.desktop.app.ui.atelier

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luc4n3x.levyra.desktop.app.ui.components.Artwork
import com.luc4n3x.levyra.desktop.app.ui.components.ScrollableColumn
import com.luc4n3x.levyra.desktop.app.ui.components.TrackActions
import com.luc4n3x.levyra.desktop.app.ui.theme.LocalAccentColor
import com.luc4n3x.levyra.desktop.core.storage.DownloadData
import com.luc4n3x.levyra.desktop.core.storage.DownloadStatus
import com.luc4n3x.levyra.desktop.core.storage.LibraryData
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore
import com.luc4n3x.levyra.desktop.core.taste.DesktopTasteEngine

private enum class AtelierLibTab(val label: String) {
    FAVORITES("FAVORITES"),
    PLAYLISTS("PLAYLISTS"),
    HISTORY("HISTORY"),
    DOWNLOADS("OFFLINE")
}

@Composable
internal fun AtelierLibraryScreen(
    library: LibraryData,
    downloads: DownloadData,
    actions: TrackActions,
    onOpenPlaylist: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAccentColor.current
    var tab by remember { mutableStateOf(AtelierLibTab.FAVORITES) }
    val taste = remember(library) { DesktopTasteEngine.summarize(library) }
    val completedDownloads = remember(downloads.records) {
        downloads.records.filter { it.status == DownloadStatus.COMPLETED }
    }

    ScrollableColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "atelier-lib-masthead") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("ATELIER · ARCHIVE", style = MaterialTheme.typography.labelSmall, color = accent)
                Text(
                    "Collection",
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Light),
                    color = Color(0xFFF2F2F5)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xB80E0E10))
                        .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(4.dp))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    AtelierStat("PLAYS", taste.totalPlays.toString(), accent)
                    AtelierStat("FAVORITES", library.favorites.size.toString(), Color(0xFFF2F2F5))
                    AtelierStat("RATED", taste.ratedTracks.toString(), Color(0xFFF2F2F5))
                    AtelierStat("5★", taste.fiveStarCount.toString(), Color(0xFFFFC107))
                    AtelierStat("PLAYLISTS", library.playlists.size.toString(), Color(0xFFF2F2F5))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    AtelierLibTab.entries.forEach { item ->
                        Column(
                            modifier = Modifier.clickable { tab = item }.padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (tab == item) accent else Color(0xFF8C8B97)
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(2.dp)
                                    .background(if (tab == item) accent else Color.Transparent)
                            )
                        }
                    }
                }
                HorizontalDivider(color = Color(0x1AFFFFFF))
            }
        }

        when (tab) {
            AtelierLibTab.FAVORITES -> {
                itemsIndexed(library.favorites, key = { _, t -> "at-fav-${t.id}" }) { idx, track ->
                    val stars = library.ratings[LibraryStore.ratingKey(track)] ?: 0
                    AtelierEditorialRow(
                        index = idx + 1,
                        title = track.title,
                        subtitle = track.artist,
                        artworkUrl = track.artworkUrl,
                        trailing = if (stars > 0) "★".repeat(stars) else "",
                        accent = accent,
                        onClick = { actions.onPlay(library.favorites, idx) }
                    )
                }
            }
            AtelierLibTab.PLAYLISTS -> {
                itemsIndexed(library.playlists, key = { _, p -> "at-pl-${p.id}" }) { idx, pl ->
                    AtelierEditorialRow(
                        index = idx + 1,
                        title = pl.name,
                        subtitle = "${pl.tracks.size} tracks",
                        artworkUrl = pl.artworkUrl,
                        trailing = "OPEN",
                        accent = accent,
                        onClick = { onOpenPlaylist(pl.id) }
                    )
                }
            }
            AtelierLibTab.HISTORY -> {
                val ordered = library.history.sortedByDescending { it.playedAt }
                val tracks = ordered.map { it.track }
                itemsIndexed(ordered, key = { _, h -> "at-hist-${h.track.id}" }) { idx, entry ->
                    AtelierEditorialRow(
                        index = idx + 1,
                        title = entry.track.title,
                        subtitle = entry.track.artist,
                        artworkUrl = entry.track.artworkUrl,
                        trailing = "${entry.playCount}×",
                        accent = accent,
                        onClick = { actions.onPlay(tracks, idx) }
                    )
                }
            }
            AtelierLibTab.DOWNLOADS -> {
                val tracks = completedDownloads.map { it.playableTrack() }
                itemsIndexed(completedDownloads, key = { _, d -> "at-dl-${d.id}" }) { idx, record ->
                    AtelierEditorialRow(
                        index = idx + 1,
                        title = record.track.title,
                        subtitle = record.track.artist,
                        artworkUrl = record.track.artworkUrl,
                        trailing = "LOCAL",
                        accent = accent,
                        onClick = { actions.onPlay(tracks, idx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AtelierStat(label: String, value: String, valueColor: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFF6D6C78))
        Text(value, style = MaterialTheme.typography.titleLarge, color = valueColor)
    }
}

@Composable
private fun AtelierEditorialRow(
    index: Int,
    title: String,
    subtitle: String,
    artworkUrl: String,
    trailing: String,
    accent: Color,
    onClick: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "%02d".format(index),
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF6D6C78),
                modifier = Modifier.width(28.dp)
            )
            Artwork(
                url = artworkUrl,
                modifier = Modifier.size(44.dp).border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(3.dp)),
                cornerRadius = 3.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Color(0xFFF2F2F5), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFFA3A2AD), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailing.isNotBlank()) {
                Text(trailing, style = MaterialTheme.typography.labelSmall, color = accent)
            }
        }
        HorizontalDivider(color = Color(0x12FFFFFF))
    }
}
