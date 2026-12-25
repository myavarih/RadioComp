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
import androidx.compose.foundation.lazy.items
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
import com.luc4n3x.levyra.desktop.app.state.DesktopLocalHomeBuilder
import com.luc4n3x.levyra.desktop.app.state.DesktopLocalHomeContent
import com.luc4n3x.levyra.desktop.app.state.DiscoverUiState
import com.luc4n3x.levyra.desktop.app.state.desktopLocalHomeEmptyState
import com.luc4n3x.levyra.desktop.app.state.filterSpeedDialForLocalMode
import com.luc4n3x.levyra.desktop.app.state.shouldShowDesktopHomeGenreChips
import com.luc4n3x.levyra.desktop.app.ui.components.Artwork
import com.luc4n3x.levyra.desktop.app.ui.components.CollectionCard
import com.luc4n3x.levyra.desktop.app.ui.components.ScrollableColumn
import com.luc4n3x.levyra.desktop.app.ui.components.TrackActions
import com.luc4n3x.levyra.desktop.app.ui.i18n.LocalStrings
import com.luc4n3x.levyra.desktop.app.ui.theme.LocalAccentColor
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.LibraryData
import com.luc4n3x.levyra.desktop.core.storage.LocalPlaylist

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
    modifier: Modifier = Modifier,
    localMode: Boolean = false,
    onToggleLocalMode: () -> Unit = {},
    localTracks: List<Track> = emptyList(),
    downloadedTracks: List<Track> = emptyList(),
    onOpenPlaylist: (String) -> Unit = {},
    onAddLocalFolder: () -> Unit = {}
) {
    val accent = LocalAccentColor.current
    val strings = LocalStrings.current
    val recent = remember(library.history) {
        library.history.sortedByDescending { it.playedAt }.map { it.track }.distinctBy { it.id }
    }
    val favorites = library.favorites
    val picks = discover.tracks
    val localHome by androidx.compose.runtime.produceState(
        initialValue = DesktopLocalHomeContent.Empty,
        localMode,
        localTracks,
        downloadedTracks,
        library.playlists,
        favorites,
        recent
    ) {
        value = if (!localMode) {
            DesktopLocalHomeContent.Empty
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                DesktopLocalHomeBuilder.build(
                    localTracks = localTracks,
                    downloads = downloadedTracks,
                    playlists = library.playlists,
                    favorites = favorites,
                    recentlyPlayed = recent
                )
            }
        }
    }
    val localPlaylistIds = remember(localHome.playlists) {
        localHome.playlists.mapTo(HashSet()) { it.id }
    }
    val visibleSpeedDial = remember(library.pinnedArtists, localMode, localPlaylistIds) {
        filterSpeedDialForLocalMode(library.pinnedArtists, localMode, localPlaylistIds)
    }
    val localEmptyState = remember(localMode, localHome, strings) {
        desktopLocalHomeEmptyState(
            localMode = localMode,
            content = localHome,
            title = strings.localModeEmptyTitle,
            subtitle = strings.localModeEmptySubtitle,
            addFolderLabel = strings.localMusicAddFolder,
            turnOffLabel = strings.localModeTurnOff
        )
    }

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
                        if (shouldShowDesktopHomeGenreChips(localMode)) {
                            AtelierPillAction("FOR YOU", onOpenForYou)
                            AtelierPillAction("MOODS", onOpenMoods)
                            AtelierPillAction("CHARTS", onOpenDiscover)
                        }
                        AtelierPillAction(
                            label = strings.localModeChipLabel.uppercase(),
                            active = localMode,
                            accent = accent,
                            onClick = onToggleLocalMode
                        )
                    }
                }
                HorizontalDivider(color = Color(0x1AFFFFFF))
            }
        }

        if (localMode) {
            item(key = "atelier-local-banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF151518))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.localModeTitle.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                        Text(
                            text = strings.localModeHomeMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFC8C7D1)
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    AtelierPillAction(
                        label = strings.localModeTurnOff.uppercase(),
                        onClick = onToggleLocalMode
                    )
                }
            }

            if (visibleSpeedDial.isNotEmpty()) {
                item(key = "atelier-local-speed-dial") {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(text = "SPEED DIAL", style = MaterialTheme.typography.labelMedium, color = accent)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(visibleSpeedDial, key = { "atelier-pin-${it.id}" }) { pin ->
                                CollectionCard(pin, onClick = { onOpenPlaylist(pin.id) }, modifier = Modifier.width(152.dp))
                            }
                        }
                    }
                }
            }

            if (localEmptyState != null) {
                item(key = "atelier-local-empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF151518))
                            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(6.dp))
                            .padding(horizontal = 28.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = localEmptyState.title,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light),
                            color = Color(0xFFF2F2F5)
                        )
                        Text(
                            text = localEmptyState.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFA3A2AD)
                        )
                        Row(
                            modifier = Modifier.padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AtelierPillAction(
                                label = localEmptyState.addFolderLabel.uppercase(),
                                active = true,
                                accent = accent,
                                onClick = onAddLocalFolder
                            )
                            AtelierPillAction(
                                label = localEmptyState.turnOffLabel.uppercase(),
                                onClick = onToggleLocalMode
                            )
                        }
                    }
                }
            } else {
                if (localHome.localTracks.isNotEmpty()) {
                    item(key = "atelier-local-songs") {
                        AtelierSleeveShelf(
                            eyebrow = strings.localMusic.uppercase(),
                            tracks = localHome.localTracks,
                            currentId = currentTrack?.id,
                            accent = accent,
                            onPlay = { idx -> actions.onPlay(localHome.localTracks, idx) }
                        )
                    }
                }
                if (localHome.downloads.isNotEmpty()) {
                    item(key = "atelier-local-downloads") {
                        AtelierSleeveShelf(
                            eyebrow = strings.offlineHomeDownloads.uppercase(),
                            tracks = localHome.downloads,
                            currentId = currentTrack?.id,
                            accent = accent,
                            onPlay = { idx -> actions.onPlay(localHome.downloads, idx) }
                        )
                    }
                }
                if (localHome.playlists.isNotEmpty()) {
                    item(key = "atelier-local-playlists") {
                        AtelierPlaylistShelf(
                            eyebrow = strings.offlineHomePlaylists.uppercase(),
                            playlists = localHome.playlists,
                            tracksLabel = strings.playlistTracks,
                            accent = accent,
                            onOpenPlaylist = onOpenPlaylist
                        )
                    }
                }
                if (localHome.favorites.isNotEmpty()) {
                    item(key = "atelier-local-favorites") {
                        AtelierSleeveShelf(
                            eyebrow = strings.offlineHomeFavorites.uppercase(),
                            tracks = localHome.favorites,
                            currentId = currentTrack?.id,
                            accent = accent,
                            onPlay = { idx -> actions.onPlay(localHome.favorites, idx) }
                        )
                    }
                }
                if (localHome.recentlyPlayed.isNotEmpty()) {
                    item(key = "atelier-local-recents") {
                        AtelierSleeveShelf(
                            eyebrow = strings.offlineHomeRecent.uppercase(),
                            tracks = localHome.recentlyPlayed,
                            currentId = currentTrack?.id,
                            accent = accent,
                            onPlay = { idx -> actions.onPlay(localHome.recentlyPlayed, idx) }
                        )
                    }
                }
            }
            return@ScrollableColumn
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
private fun AtelierPlaylistShelf(
    eyebrow: String,
    playlists: List<LocalPlaylist>,
    tracksLabel: String,
    accent: Color,
    onOpenPlaylist: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(text = eyebrow, style = MaterialTheme.typography.labelMedium, color = accent)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            items(playlists, key = { "atelier-pl-${it.id}" }) { playlist ->
                Column(
                    modifier = Modifier
                        .width(152.dp)
                        .clickable { onOpenPlaylist(playlist.id) },
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Artwork(
                        url = playlist.artworkUrl,
                        modifier = Modifier
                            .size(152.dp)
                            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(3.dp)),
                        cornerRadius = 3.dp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color(0xFFF2F2F5),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${playlist.tracks.size} $tracksLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFA3A2AD),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AtelierPillAction(
    label: String,
    onClick: () -> Unit,
    active: Boolean = false,
    accent: Color = LocalAccentColor.current
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else Color(0xFF151518))
            .border(1.dp, if (active) accent else Color(0x26FFFFFF), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = if (active) accent else Color(0xFFF2F2F5))
    }
}
