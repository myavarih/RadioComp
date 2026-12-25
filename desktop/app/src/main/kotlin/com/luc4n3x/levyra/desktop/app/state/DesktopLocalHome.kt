package com.luc4n3x.levyra.desktop.app.state

import com.luc4n3x.levyra.desktop.core.model.CollectionKind
import com.luc4n3x.levyra.desktop.core.model.CollectionRef
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.LocalPlaylist
import java.util.Locale

data class DesktopLocalHomeContent(
    val localTracks: List<Track> = emptyList(),
    val downloads: List<Track> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val favorites: List<Track> = emptyList(),
    val recentlyPlayed: List<Track> = emptyList()
) {
    val isEmpty: Boolean
        get() = localTracks.isEmpty() &&
            downloads.isEmpty() &&
            playlists.isEmpty() &&
            favorites.isEmpty() &&
            recentlyPlayed.isEmpty()

    companion object {
        val Empty = DesktopLocalHomeContent()
    }
}

object DesktopLocalHomeBuilder {
    const val SHELF_LIMIT = 24
    const val PLAYLIST_LIMIT = 12

    fun build(
        localTracks: List<Track>,
        downloads: List<Track>,
        playlists: List<LocalPlaylist>,
        favorites: List<Track>,
        recentlyPlayed: List<Track>
    ): DesktopLocalHomeContent {
        val playableLocalTracks = localTracks.filter { it.isOffline }
        val uniqueLocalTracks = playableLocalTracks.distinctBy(::localHomeIdentity)
        val localIds = uniqueLocalTracks.mapNotNullTo(HashSet()) { it.id.trim().ifEmpty { null } }
        val localIdentities = uniqueLocalTracks.mapTo(HashSet(), ::localHomeIdentity)

        val playableDownloads = downloads.filter { it.isOffline }
        val uniqueDownloads = playableDownloads
            .distinctBy(::localHomeIdentity)
            .filterNot { track ->
                val id = track.id.trim()
                (id.isNotEmpty() && id in localIds) || localHomeIdentity(track) in localIdentities
            }

        val playableById = LinkedHashMap<String, Track>()
        val playableByIdentity = LinkedHashMap<String, Track>()
        (playableLocalTracks + playableDownloads).forEach { track ->
            val id = track.id.trim()
            if (id.isNotEmpty()) playableById.putIfAbsent(id, track)
            val identity = localTrackMetadataIdentity(track.title, track.artist)
            if (identity.isNotEmpty()) playableByIdentity.putIfAbsent(identity, track)
        }

        val localPlaylists = playlists
            .filter { playlist -> playlist.tracks.any { it.resolveLocalPlayable(playableById, playableByIdentity) != null } }
            .take(PLAYLIST_LIMIT)
        val localFavorites = favorites
            .mapNotNull { it.resolveLocalPlayable(playableById, playableByIdentity) }
            .distinctBy(::localHomeIdentity)
            .take(SHELF_LIMIT)
        val localRecents = recentlyPlayed
            .mapNotNull { it.resolveLocalPlayable(playableById, playableByIdentity) }
            .distinctBy(::localHomeIdentity)
            .take(SHELF_LIMIT)

        return DesktopLocalHomeContent(
            localTracks = uniqueLocalTracks.take(SHELF_LIMIT),
            downloads = uniqueDownloads.take(SHELF_LIMIT),
            playlists = localPlaylists,
            favorites = localFavorites,
            recentlyPlayed = localRecents
        )
    }

    private fun Track.resolveLocalPlayable(
        playableById: Map<String, Track>,
        playableByIdentity: Map<String, Track>
    ): Track? {
        if (isOffline) return this
        val match = id.trim().takeIf(String::isNotEmpty)?.let(playableById::get)
            ?: localTrackMetadataIdentity(title, artist).takeIf(String::isNotEmpty)?.let(playableByIdentity::get)
            ?: return null
        return copy(
            offlinePath = match.offlinePath,
            offlineMediaLabel = offlineMediaLabel.ifBlank { match.offlineMediaLabel },
            offlineSponsorSegments = offlineSponsorSegments.ifEmpty { match.offlineSponsorSegments }
        )
    }

    private fun localHomeIdentity(track: Track): String =
        localTrackMetadataIdentity(track.title, track.artist).ifBlank { track.id.trim().lowercase(Locale.ROOT) }

    private fun localTrackMetadataIdentity(title: String, artist: String): String {
        val normalizedTitle = title.trim().lowercase(Locale.ROOT)
        val normalizedArtist = artist.trim().lowercase(Locale.ROOT)
        if (normalizedTitle.isEmpty() && normalizedArtist.isEmpty()) return ""
        return "$normalizedTitle|$normalizedArtist"
    }
}

fun filterSpeedDialForLocalMode(
    pins: List<CollectionRef>,
    localMode: Boolean,
    localPlaylistIds: Set<String> = emptySet()
): List<CollectionRef> {
    if (!localMode || pins.isEmpty()) return pins
    return pins.filter { pin ->
        when (pin.kind) {
            CollectionKind.PLAYLIST -> pin.id.trim().let { it.isNotEmpty() && it in localPlaylistIds }
            CollectionKind.ALBUM, CollectionKind.ARTIST -> false
        }
    }
}

data class DesktopLocalHomeEmptyState(
    val title: String,
    val subtitle: String,
    val addFolderLabel: String,
    val turnOffLabel: String
)

fun shouldShowDesktopHomeRemoteShelves(localMode: Boolean): Boolean = !localMode

fun shouldShowDesktopHomeGenreChips(localMode: Boolean): Boolean = !localMode

fun desktopLocalHomeEmptyState(
    localMode: Boolean,
    content: DesktopLocalHomeContent,
    title: String,
    subtitle: String,
    addFolderLabel: String,
    turnOffLabel: String
): DesktopLocalHomeEmptyState? {
    if (!localMode || !content.isEmpty) return null
    return DesktopLocalHomeEmptyState(
        title = title,
        subtitle = subtitle,
        addFolderLabel = addFolderLabel,
        turnOffLabel = turnOffLabel
    )
}
