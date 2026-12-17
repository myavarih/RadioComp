package com.luc4n3x.levyra.desktop.app.ui.atelier

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luc4n3x.levyra.desktop.app.state.DiscoverUiState
import com.luc4n3x.levyra.desktop.app.ui.components.Artwork
import com.luc4n3x.levyra.desktop.app.ui.components.ScrollableColumn
import com.luc4n3x.levyra.desktop.app.ui.components.TrackActions
import com.luc4n3x.levyra.desktop.app.ui.theme.LocalAccentColor
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.LibraryData

@Composable
internal fun AtelierHomeScreen(
    library: LibraryData,
    discover: DiscoverUiState,
    currentTrack: Track?,
    displayName: String,
    actions: TrackActions,
    onOpenDiscover: () -> Unit,
    onOpenMoods: () -> Unit,
    onOpenForYou: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAccentColor.current
    val recent = remember(library.history) {
        library.history.sortedByDescending { it.playedAt }.map { it.track }.distinctBy { it.id }
    }
    val favorites = library.favorites
    val picks = discover.tracks

    ScrollableColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        item(key = "atelier-masthead") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "ATELIER · RADIOCOMP",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = if (displayName.isNotBlank()) "Welcome back, $displayName" else "Your Listening Room",
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Light),
                        color = Color(0xFFF2F2F5)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AtelierPillAction("FOR YOU", onOpenForYou)
                        AtelierPillAction("MOODS", onOpenMoods)
                        AtelierPillAction("CHARTS", onOpenDiscover)
                    }
                }
                HorizontalDivider(color = Color(0x1AFFFFFF))
            }
        }

        if (recent.isNotEmpty()) {
            item(key = "atelier-recent-crate") {
                AtelierSleeveShelf(
                    eyebrow = "RECENTLY SPUN",
                    tracks = recent.take(14),
                    currentId = currentTrack?.id,
                    accent = accent,
                    onPlay = { idx -> actions.onPlay(recent, idx) }
                )
            }
        }

        if (picks.isNotEmpty()) {
            item(key = "atelier-picks-crate") {
                AtelierSleeveShelf(
                    eyebrow = "CURATED PRESSINGS",
                    tracks = picks.take(16),
                    currentId = currentTrack?.id,
                    accent = accent,
                    onPlay = { idx -> actions.onPlay(picks, idx) }
                )
            }
        }

        if (favorites.isNotEmpty()) {
            item(key = "atelier-favorites-crate") {
                AtelierSleeveShelf(
                    eyebrow = "FAVORITE RECORDS",
                    tracks = favorites.take(14),
                    currentId = currentTrack?.id,
                    accent = accent,
                    onPlay = { idx -> actions.onPlay(favorites, idx) }
                )
            }
        }

        val rotation = if (recent.isNotEmpty()) recent.take(10) else picks.take(10)
        if (rotation.isNotEmpty()) {
            item(key = "atelier-rotation-header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("IN ROTATION", style = MaterialTheme.typography.labelMedium, color = accent)
                    HorizontalDivider(color = Color(0x1AFFFFFF))
                }
            }
            itemsIndexed(rotation, key = { _, t -> "atelier-rot-${t.id}" }) { index, track ->
                val isCurrent = currentTrack?.id == track.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { actions.onPlay(rotation, index) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "%02d".format(index + 1),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCurrent) accent else Color(0xFF6D6C78),
                        modifier = Modifier.width(28.dp)
                    )
                    Artwork(
                        url = track.artworkUrl,
                        modifier = Modifier.size(44.dp).border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(3.dp)),
                        cornerRadius = 3.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isCurrent) accent else Color(0xFFF2F2F5),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFA3A2AD),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = Color(0x12FFFFFF))
            }
        }
    }
}

@Composable
private fun AtelierSleeveShelf(
    eyebrow: String,
    tracks: List<Track>,
    currentId: String?,
    accent: Color,
    onPlay: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(text = eyebrow, style = MaterialTheme.typography.labelMedium, color = accent)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            itemsIndexed(tracks, key = { _, t -> "$eyebrow-${t.id}" }) { idx, track ->
                AtelierSleeveCard(
                    track = track,
                    active = track.id == currentId,
                    accent = accent,
                    onClick = { onPlay(idx) }
                )
            }
        }
    }
}

@Composable
private fun AtelierSleeveCard(
    track: Track,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val discPeek by animateDpAsState(
        targetValue = if (hovered || active) 22.dp else 8.dp,
        animationSpec = tween(220),
        label = "disc-peek"
    )

    Column(
        modifier = Modifier
            .width(176.dp)
            .hoverable(interaction)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(modifier = Modifier.size(width = 176.dp, height = 152.dp)) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = discPeek + 10.dp)
                    .size(140.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A0A0D))
                    .border(1.dp, Color(0x28FFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (active) accent.copy(alpha = 0.85f) else Color(0xFF1F1F24))
                )
            }
            Artwork(
                url = track.artworkUrl,
                modifier = Modifier
                    .size(152.dp)
                    .border(
                        width = 1.dp,
                        color = if (active) accent else Color(0x26FFFFFF),
                        shape = RoundedCornerShape(3.dp)
                    ),
                cornerRadius = 3.dp
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (active) accent else Color(0xFFF2F2F5),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFA3A2AD),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AtelierPillAction(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF151518))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFF2F2F5))
    }
}
