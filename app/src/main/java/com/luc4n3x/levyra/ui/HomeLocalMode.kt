package com.luc4n3x.levyra.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luc4n3x.levyra.data.HomeOfflineContent
import com.luc4n3x.levyra.data.HomeOfflinePolicy
import com.luc4n3x.levyra.data.locallibrary.LocalMediaStoreScanner
import com.luc4n3x.levyra.domain.DownloadedTrack
import com.luc4n3x.levyra.domain.Playlist
import com.luc4n3x.levyra.domain.SpeedDialKind
import com.luc4n3x.levyra.domain.SpeedDialPin
import com.luc4n3x.levyra.domain.Track
import com.luc4n3x.levyra.ui.components.LevyraPressScale
import com.luc4n3x.levyra.ui.components.levyraPressable
import com.luc4n3x.levyra.ui.i18n.HOME_SUBTITLE_OFFLINE_DOWNLOADS
import com.luc4n3x.levyra.ui.i18n.HOME_SUBTITLE_OFFLINE_FAVORITES
import com.luc4n3x.levyra.ui.i18n.HOME_SUBTITLE_OFFLINE_PLAYLISTS
import com.luc4n3x.levyra.ui.i18n.HOME_SUBTITLE_OFFLINE_RECENT
import com.luc4n3x.levyra.ui.i18n.LevyraStrings
import com.luc4n3x.levyra.ui.i18n.LocalLevyraStrings
import com.luc4n3x.levyra.ui.i18n.defaultHomeSubtitle
import com.luc4n3x.levyra.ui.theme.LevyraCardDesign
import com.luc4n3x.levyra.ui.theme.LevyraCyan
import com.luc4n3x.levyra.ui.theme.LevyraHomeDesign
import com.luc4n3x.levyra.ui.theme.LevyraMuted
import com.luc4n3x.levyra.ui.theme.LevyraText
import com.luc4n3x.levyra.ui.theme.LevyraTypeRhythm
import com.luc4n3x.levyra.viewmodel.HomeViewModel
import com.luc4n3x.levyra.viewmodel.LevyraUiState
import java.util.Locale

internal data class HomeModeNoticeSpec(
    val isLocalMode: Boolean,
    val title: String,
    val message: String,
    val actionLabel: String,
    val showOpenDownloads: Boolean
)

internal data class HomeLocalEmptyStateSpec(
    val title: String,
    val subtitle: String,
    val scanActionLabel: String,
    val turnOffActionLabel: String
)

internal fun shouldShowHomeGenreChips(localMode: Boolean): Boolean = !localMode

internal fun resolveHomeNoticeSpec(
    deviceOffline: Boolean,
    localMode: Boolean,
    strings: LevyraStrings
): HomeModeNoticeSpec? {
    if (!HomeOfflinePolicy.showOfflineHome(deviceOffline, localMode)) return null
    return if (localMode) {
        HomeModeNoticeSpec(
            isLocalMode = true,
            title = strings.localModeTitle,
            message = strings.localModeHomeMessage,
            actionLabel = strings.localModeTurnOff,
            showOpenDownloads = false
        )
    } else {
        HomeModeNoticeSpec(
            isLocalMode = false,
            title = strings.offlineHomeTitle,
            message = strings.offlineHomeMessage,
            actionLabel = strings.offlineHomeRetry,
            showOpenDownloads = true
        )
    }
}

internal fun resolveLocalModeEmptyState(
    deviceOffline: Boolean,
    localMode: Boolean,
    offlineContent: HomeOfflineContent,
    strings: LevyraStrings
): HomeLocalEmptyStateSpec? {
    if (!localMode || !offlineContent.isEmpty) return null
    return HomeLocalEmptyStateSpec(
        title = strings.localModeEmptyTitle,
        subtitle = strings.localModeEmptySubtitle,
        scanActionLabel = strings.localModeScanAction,
        turnOffActionLabel = strings.localModeTurnOff
    )
}

internal fun filterSpeedDialForLocalMode(
    pins: List<SpeedDialPin>,
    localMode: Boolean,
    locallyPlayableIds: Set<String>,
    locallyPlayableIdentities: Set<String>
): List<SpeedDialPin> {
    if (!localMode || pins.isEmpty()) return pins
    return pins.filter { pin ->
        when (pin.kind) {
            SpeedDialKind.SONG -> {
                val id = pin.targetId.trim()
                val streamUrl = pin.track?.streamUrl.orEmpty()
                val hasLocalUri = streamUrl.startsWith("content://", ignoreCase = true) ||
                    streamUrl.startsWith("file://", ignoreCase = true)
                val identity = localPinIdentity(pin.title, pin.subtitle)
                (id.isNotEmpty() && id in locallyPlayableIds) ||
                    hasLocalUri ||
                    (identity.isNotEmpty() && identity in locallyPlayableIdentities)
            }
            SpeedDialKind.PLAYLIST -> {
                val id = pin.targetId.trim()
                id.isNotEmpty() && id in locallyPlayableIds
            }
            SpeedDialKind.ALBUM, SpeedDialKind.ARTIST -> false
        }
    }
}

internal fun filterSpeedDialPinsForHome(
    pins: List<SpeedDialPin>,
    localMode: Boolean,
    localSongs: List<Track>,
    downloads: List<DownloadedTrack>,
    localPlaylists: List<Playlist>
): List<SpeedDialPin> {
    if (!localMode || pins.isEmpty()) return pins
    val playableIds = buildSet {
        localSongs.forEach { track ->
            if (track.streamUrl.isNotBlank()) {
                val id = track.id.trim()
                if (id.isNotEmpty()) add(id)
            }
        }
        downloads.forEach { download ->
            if (download.uri.isNotBlank()) {
                val id = download.trackId.trim()
                if (id.isNotEmpty()) add(id)
            }
        }
        localPlaylists.forEach { playlist ->
            val id = playlist.id.trim()
            if (id.isNotEmpty()) add(id)
        }
    }
    val playableIdentities = buildSet {
        localSongs.forEach { track ->
            if (track.streamUrl.isNotBlank()) {
                val identity = localPinIdentity(track.title, track.artist)
                if (identity.isNotEmpty()) add(identity)
            }
        }
        downloads.forEach { download ->
            if (download.uri.isNotBlank()) {
                val identity = localPinIdentity(download.title, download.artist)
                if (identity.isNotEmpty()) add(identity)
            }
        }
    }
    return filterSpeedDialForLocalMode(
        pins = pins,
        localMode = true,
        locallyPlayableIds = playableIds,
        locallyPlayableIdentities = playableIdentities
    )
}

private fun localPinIdentity(title: String, artist: String): String {
    val normalizedTitle = title.trim().lowercase(Locale.ROOT)
    val normalizedArtist = artist.trim().lowercase(Locale.ROOT)
    if (normalizedTitle.isEmpty() && normalizedArtist.isEmpty()) return ""
    return "$normalizedTitle|$normalizedArtist"
}

@Composable
internal fun HomeLocalModeChip(
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalLevyraStrings.current
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (enabled) {
        colorScheme.primaryContainer
    } else {
        colorScheme.surfaceContainerHigh.copy(alpha = 0.86f)
    }
    val contentColor = if (enabled) {
        colorScheme.onPrimaryContainer
    } else {
        colorScheme.onSurfaceVariant
    }
    val borderColor = if (enabled) {
        colorScheme.primary.copy(alpha = 0.42f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                toggleableState = if (enabled) ToggleableState.On else ToggleableState.Off
            }
            .clip(CircleShape)
            .levyraPressable(
                onClick = onToggle,
                pressedScale = LevyraPressScale.Control,
                role = Role.Switch,
                onClickLabel = strings.localModeChipLabel
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = strings.localModeChipLabel,
                    color = contentColor,
                    fontSize = 12.sp,
                    lineHeight = LevyraTypeRhythm.lineHeight(12.sp),
                    fontWeight = if (enabled) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun HomeLocalModeNoticeCard(
    spec: HomeModeNoticeSpec,
    onTurnOff: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.24f)),
        shape = LevyraCardDesign.SurfaceShape,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = spec.title,
                    color = colorScheme.onSurface,
                    fontSize = 15.sp,
                    lineHeight = LevyraTypeRhythm.lineHeight(15.sp),
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = spec.message,
                    color = colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = LevyraTypeRhythm.lineHeight(12.sp),
                    fontWeight = FontWeight.Medium
                )
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(LevyraHomeDesign.MoodChipShape)
                    .levyraPressable(
                        onClick = onTurnOff,
                        pressedScale = LevyraPressScale.Control,
                        role = Role.Button,
                        onClickLabel = spec.actionLabel
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = spec.actionLabel,
                    color = colorScheme.primary,
                    fontSize = 13.sp,
                    lineHeight = LevyraTypeRhythm.lineHeight(13.sp),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeLocalModeEmptyStateCard(
    spec: HomeLocalEmptyStateSpec,
    onScanLocalMusic: () -> Unit,
    onRefreshAccess: () -> Unit,
    onTurnOffLocalMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            onRefreshAccess()
        }
    }
    Surface(
        color = colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = LevyraCardDesign.SurfaceShape,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = spec.title,
                    color = colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = spec.subtitle,
                    color = colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (LocalMediaStoreScanner(context).hasPermission()) {
                            onScanLocalMusic()
                        } else {
                            permissionLauncher.launch(LocalMediaStoreScanner.requiredPermission())
                        }
                    }
                ) {
                    Text(spec.scanActionLabel)
                }
                FilledTonalButton(onClick = onTurnOffLocalMode) {
                    Text(spec.turnOffActionLabel)
                }
            }
        }
    }
}

@Composable
internal fun HomeOfflineNotice(
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    onOpen: () -> Unit
) {
    val openLabel = com.luc4n3x.levyra.ui.i18n.downloadProgressCopy(LocalLevyraStrings.current.code).openDownloads
    Surface(
        color = CinematicGlass.copy(alpha = 0.62f),
        border = BorderStroke(1.dp, LevyraCyan.copy(alpha = 0.20f)),
        shape = LevyraCardDesign.SurfaceShape,
        modifier = Modifier
            .fillMaxWidth()
            .clip(LevyraCardDesign.SurfaceShape)
            .levyraPressable(
                onClick = onOpen,
                pressedScale = LevyraPressScale.Control,
                role = Role.Button,
                onClickLabel = openLabel
            )
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = LevyraCyan.copy(alpha = 0.82f),
                modifier = Modifier.size(22.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    color = LevyraText,
                    fontSize = 15.sp,
                    lineHeight = LevyraTypeRhythm.lineHeight(15.sp),
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = message,
                    color = LevyraMuted,
                    fontSize = 12.sp,
                    lineHeight = LevyraTypeRhythm.lineHeight(12.sp),
                    fontWeight = FontWeight.Medium
                )
            }
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(LevyraHomeDesign.MoodChipShape)
                    .levyraPressable(
                        onClick = onRetry,
                        pressedScale = LevyraPressScale.Control,
                        role = Role.Button,
                        onClickLabel = retryLabel
                    )
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = retryLabel,
                    color = LevyraCyan,
                    fontSize = 13.sp,
                    lineHeight = LevyraTypeRhythm.lineHeight(13.sp),
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = LevyraMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

internal fun LazyListScope.homeOfflineOrLocalSection(
    state: LevyraUiState,
    offlineContent: HomeOfflineContent,
    strings: LevyraStrings,
    compactHome: Boolean,
    animationsEnabled: Boolean,
    viewModel: HomeViewModel,
    onTrackActions: (Track) -> Unit
) {
    val noticeSpec = resolveHomeNoticeSpec(state.isDeviceOffline, state.localMode, strings)
    if (noticeSpec != null) {
        item(key = "home-offline-notice", contentType = "home-card") {
            HomeSectionLead(compactHome) {
                HomeSectionInset {
                    if (noticeSpec.isLocalMode) {
                        HomeLocalModeNoticeCard(
                            spec = noticeSpec,
                            onTurnOff = { viewModel.setLocalMode(false) }
                        )
                    } else {
                        HomeOfflineNotice(
                            title = noticeSpec.title,
                            message = noticeSpec.message,
                            retryLabel = noticeSpec.actionLabel,
                            onRetry = viewModel::retryHomeContent,
                            onOpen = viewModel::openDownloadsFolder
                        )
                    }
                }
            }
        }
    }
    val localEmptySpec = resolveLocalModeEmptyState(state.isDeviceOffline, state.localMode, offlineContent, strings)
    if (localEmptySpec != null) {
        item(key = "home-local-mode-empty", contentType = "home-card") {
            HomeSectionLead(compactHome) {
                HomeSectionInset {
                    HomeLocalModeEmptyStateCard(
                        spec = localEmptySpec,
                        onScanLocalMusic = { viewModel.requestLocalLibraryScan() },
                        onRefreshAccess = viewModel::refreshLocalLibraryAccess,
                        onTurnOffLocalMode = { viewModel.setLocalMode(false) }
                    )
                }
            }
        }
    }
    if (offlineContent.localTracks.isNotEmpty()) {
        item(key = "home-offline-local-tracks", contentType = HOME_DENSE_SHELF_CONTENT_TYPE) {
            HomeSectionLead(compactHome) {
                HomeQuickPicksShelf(
                    title = strings.localOnDevice,
                    subtitle = strings.localOnDeviceSubtitle,
                    medallionKey = HOME_SUBTITLE_OFFLINE_DOWNLOADS,
                    tracks = offlineContent.localTracks,
                    currentId = state.currentTrack?.id,
                    isPlaying = state.isPlaying,
                    isResolving = state.isResolving,
                    onPlay = { track -> viewModel.playFrom(offlineContent.localTracks, track) },
                    onTrackActions = onTrackActions
                )
            }
        }
    }
    if (offlineContent.downloads.isNotEmpty()) {
        item(key = "home-offline-downloads", contentType = HOME_DENSE_SHELF_CONTENT_TYPE) {
            HomeSectionLead(compactHome) {
                HomeQuickPicksShelf(
                    title = strings.offlineHomeDownloads,
                    subtitle = defaultHomeSubtitle(HOME_SUBTITLE_OFFLINE_DOWNLOADS, ""),
                    medallionKey = HOME_SUBTITLE_OFFLINE_DOWNLOADS,
                    tracks = offlineContent.downloads,
                    currentId = state.currentTrack?.id,
                    isPlaying = state.isPlaying,
                    isResolving = state.isResolving,
                    onPlay = { track -> viewModel.playFrom(offlineContent.downloads, track) },
                    onTrackActions = onTrackActions
                )
            }
        }
    }
    if (offlineContent.playlists.isNotEmpty()) {
        item(key = "home-offline-playlists-header", contentType = HOME_SECTION_HEADER_CONTENT_TYPE) {
            HomeSectionLead(compactHome) {
                HomeSectionInset { HomeSectionHeader(strings.offlineHomePlaylists, defaultHomeSubtitle(HOME_SUBTITLE_OFFLINE_PLAYLISTS, ""), medallionKey = HOME_SUBTITLE_OFFLINE_PLAYLISTS) }
            }
        }
        item(key = "home-offline-playlists-row", contentType = HOME_HORIZONTAL_ROW_CONTENT_TYPE) {
            HomeOfflinePlaylistRow(
                playlists = offlineContent.playlists,
                animationsEnabled = animationsEnabled,
                onOpen = { playlist -> viewModel.openPlaylist(playlist.id) }
            )
        }
    }
    if (offlineContent.favorites.isNotEmpty()) {
        item(key = "home-offline-favorites", contentType = HOME_DENSE_SHELF_CONTENT_TYPE) {
            HomeSectionLead(compactHome) {
                HomeQuickPicksShelf(
                    title = strings.offlineHomeFavorites,
                    subtitle = defaultHomeSubtitle(HOME_SUBTITLE_OFFLINE_FAVORITES, ""),
                    medallionKey = HOME_SUBTITLE_OFFLINE_FAVORITES,
                    tracks = offlineContent.favorites,
                    currentId = state.currentTrack?.id,
                    isPlaying = state.isPlaying,
                    isResolving = state.isResolving,
                    onPlay = { track -> viewModel.playFrom(offlineContent.favorites, track) },
                    onTrackActions = onTrackActions
                )
            }
        }
    }
    if (offlineContent.recentlyPlayed.isNotEmpty()) {
        item(key = "home-offline-recent", contentType = HOME_DENSE_SHELF_CONTENT_TYPE) {
            HomeSectionLead(compactHome) {
                HomeQuickPicksShelf(
                    title = strings.offlineHomeRecent,
                    subtitle = defaultHomeSubtitle(HOME_SUBTITLE_OFFLINE_RECENT, ""),
                    medallionKey = HOME_SUBTITLE_OFFLINE_RECENT,
                    tracks = offlineContent.recentlyPlayed,
                    currentId = state.currentTrack?.id,
                    isPlaying = state.isPlaying,
                    isResolving = state.isResolving,
                    onPlay = { track -> viewModel.playFrom(offlineContent.recentlyPlayed, track) },
                    onTrackActions = onTrackActions
                )
            }
        }
    }
}
