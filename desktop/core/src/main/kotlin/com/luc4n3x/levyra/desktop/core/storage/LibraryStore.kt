package com.luc4n3x.levyra.desktop.core.storage

import com.luc4n3x.levyra.desktop.core.model.CollectionRef
import com.luc4n3x.levyra.desktop.core.model.Track
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LibraryStore(
    private val store: JsonFileStore<LibraryData>,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private val state = MutableStateFlow(store.read())

    val library: StateFlow<LibraryData> = state.asStateFlow()

    val current: LibraryData get() = state.value

    fun isFavorite(trackId: String): Boolean = state.value.favorites.any { it.id == trackId }

    fun toggleFavorite(track: Track) = mutate { data ->
        val existing = data.favorites.any { it.id == track.id }
        val favorites = if (existing) {
            data.favorites.filterNot { it.id == track.id }
        } else {
            listOf(track) + data.favorites
        }
        val favUpdated = data.favoriteUpdatedAt + (track.id to nowMillis())
        data.copy(favorites = favorites, favoriteUpdatedAt = favUpdated)
    }

    fun ratingFor(track: Track): Int {
        val map = state.value.ratings
        if (map.isEmpty()) return 0
        map[ratingKey(track)]?.let { return it }
        if (track.id.isNotBlank()) map[track.id]?.let { return it }
        return 0
    }

    fun setRating(track: Track, stars: Int) = mutate { data ->
        val clamped = stars.coerceIn(0, 5)
        val key = ratingKey(track)
        val now = nowMillis()
        val nextRatings = data.ratings.toMutableMap()
        val nextUpdated = data.ratingUpdatedAt.toMutableMap()
        if (clamped == 0) {
            nextRatings.remove(key)
            if (track.id.isNotBlank()) nextRatings.remove(track.id)
        } else {
            nextRatings[key] = clamped
        }
        nextUpdated[key] = now
        data.copy(ratings = nextRatings, ratingUpdatedAt = nextUpdated)
    }

    fun applyMergedLibrary(updated: LibraryData) = mutate { updated }

    fun applyMergedLibraryTransform(transform: (LibraryData) -> LibraryData) = mutate(transform)

    fun toggleFollowArtist(artist: CollectionRef) = mutate { data ->
        val key = artist.id.ifBlank { artist.title.trim().lowercase() }
        val nextUpdated = if (key.isNotBlank()) data.followedArtistUpdatedAt + (key to nowMillis()) else data.followedArtistUpdatedAt
        data.copy(
            followedArtists = data.followedArtists.toggleArtist(artist),
            followedArtistUpdatedAt = nextUpdated
        )
    }

    fun togglePinnedArtist(artist: CollectionRef) = mutate { data ->
        data.copy(pinnedArtists = data.pinnedArtists.toggleArtist(artist))
    }

    fun toggleExcludedArtist(artist: CollectionRef) = mutate { data ->
        val excluded = data.excludedArtists
        val key = artist.id.ifBlank { artist.title.trim().lowercase() }
        val nextUpdated = if (key.isNotBlank()) data.excludedArtistUpdatedAt + (key to nowMillis()) else data.excludedArtistUpdatedAt
        data.copy(
            excludedArtists = if (artist.id in excluded) excluded - artist.id else excluded + (artist.id to artist.title),
            excludedArtistUpdatedAt = nextUpdated
        )
    }

    private fun List<CollectionRef>.toggleArtist(artist: CollectionRef): List<CollectionRef> =
        if (any { it.id == artist.id }) filterNot { it.id == artist.id } else this + artist

    fun createPlaylist(name: String): String {
        val trimmed = name.trim().ifBlank { "Nuova playlist" }
        val id = UUID.randomUUID().toString()
        val now = nowMillis()
        mutate { data ->
            data.copy(
                playlists = data.playlists + LocalPlaylist(
                    id = id,
                    name = trimmed,
                    createdAt = now,
                    updatedAt = now
                ),
                deletedPlaylists = data.deletedPlaylists - id
            )
        }
        return id
    }

    fun ensurePlaylist(playlistId: String, name: String) = mutate { data ->
        if (data.playlists.any { it.id == playlistId }) data
        else {
            val now = nowMillis()
            data.copy(
                playlists = data.playlists + LocalPlaylist(id = playlistId, name = name.trim(), createdAt = now, updatedAt = now),
                deletedPlaylists = data.deletedPlaylists - playlistId
            )
        }
    }

    fun renamePlaylist(playlistId: String, name: String) = mutate { data ->
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@mutate data
        data.copy(
            playlists = data.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(name = trimmed) else playlist
            }
        )
    }

    fun deletePlaylist(playlistId: String) = mutate { data ->
        val hadPlaylist = data.playlists.any { it.id == playlistId }
        val nextDeleted = if (hadPlaylist || playlistId in data.deletedPlaylists) {
            data.deletedPlaylists + (playlistId to nowMillis())
        } else {
            data.deletedPlaylists
        }
        data.copy(
            playlists = data.playlists.filterNot { it.id == playlistId },
            playlistSyncs = data.playlistSyncs.filterNot { it.playlistId == playlistId },
            deletedPlaylists = nextDeleted
        )
    }

    fun removeTracks(playlistId: String, trackIds: Set<String>) = mutate { data ->
        if (trackIds.isEmpty()) return@mutate data
        data.copy(playlists = data.playlists.map { playlist ->
            if (playlist.id == playlistId) playlist.copy(tracks = playlist.tracks.filterNot { it.id in trackIds }) else playlist
        })
    }

    fun saveSyncLink(link: PlaylistSyncLink): Boolean {
        var saved = false
        mutate { data ->
            if (data.playlists.none { it.id == link.playlistId }) return@mutate data
            val conflict = data.playlistSyncs.any {
                it.playlistId != link.playlistId && it.accountId == link.accountId && it.remotePlaylistId == link.remotePlaylistId
            }
            if (conflict) return@mutate data
            saved = true
            data.copy(playlistSyncs = data.playlistSyncs.filterNot { it.playlistId == link.playlistId } + link)
        }
        return saved
    }

    fun updateSyncLink(playlistId: String, accountId: String, remotePlaylistId: String, transform: (PlaylistSyncLink) -> PlaylistSyncLink) = mutate { data ->
        data.copy(playlistSyncs = data.playlistSyncs.map { link ->
            if (link.playlistId == playlistId && link.accountId == accountId && link.remotePlaylistId == remotePlaylistId) transform(link) else link
        })
    }

    fun removeSyncLink(playlistId: String) = mutate { data ->
        data.copy(playlistSyncs = data.playlistSyncs.filterNot { it.playlistId == playlistId })
    }

    fun addToPlaylist(playlistId: String, tracks: List<Track>) = mutate { data ->
        if (tracks.isEmpty()) return@mutate data
        data.copy(
            playlists = data.playlists.map { playlist ->
                if (playlist.id != playlistId) {
                    playlist
                } else {
                    val existing = playlist.tracks.map { it.id }.toSet()
                    val additions = tracks.distinctBy { it.id }.filterNot { it.id in existing }
                    playlist.copy(tracks = playlist.tracks + additions)
                }
            }
        )
    }

    fun removeFromPlaylist(playlistId: String, trackId: String) = mutate { data ->
        data.copy(
            playlists = data.playlists.map { playlist ->
                if (playlist.id != playlistId) {
                    playlist
                } else {
                    playlist.copy(tracks = playlist.tracks.filterNot { it.id == trackId })
                }
            }
        )
    }

    fun recordPlayback(track: Track) = mutate { data ->
        val deviceId = data.deviceId.ifBlank { "desktop-" + UUID.randomUUID().toString().take(8) }
        val previous = data.history.firstOrNull { it.track.id == track.id }?.playCount ?: 0
        val prevLocal = data.localDevicePlays[track.id] ?: 0
        val nextBase = if (track.id in data.basePlayCounts || prevLocal > 0) {
            data.basePlayCounts
        } else if (previous > 0) {
            data.basePlayCounts + (track.id to previous)
        } else {
            data.basePlayCounts
        }
        val nextLocal = data.localDevicePlays + (track.id to (prevLocal + 1))
        val entry = HistoryEntry(track = track, playedAt = nowMillis(), playCount = previous + 1)
        val history = (listOf(entry) + data.history.filterNot { it.track.id == track.id })
            .take(MAX_HISTORY)
        data.copy(
            history = history,
            deviceId = deviceId,
            localDevicePlays = nextLocal,
            basePlayCounts = nextBase
        )
    }

    fun clearHistory() = mutate { data -> data.copy(history = emptyList()) }

    fun recordSearch(query: String) = mutate { data ->
        val trimmed = query.trim()
        if (trimmed.length < 2) return@mutate data
        val searches = (listOf(trimmed) + data.recentSearches.filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(MAX_RECENT_SEARCHES)
        data.copy(recentSearches = searches)
    }

    fun clearRecentSearches() = mutate { data -> data.copy(recentSearches = emptyList()) }

    fun importPhoneLibrary(phone: PhoneLibrary): PhoneImportResult {
        var result = PhoneImportResult(0, 0, 0)
        mutate { data ->
            val (updated, counts) = PhoneLibraryImport.merge(data, phone, MAX_HISTORY, nowMillis()) { UUID.randomUUID().toString() }
            result = counts
            updated
        }
        return result
    }

    @Synchronized
    private fun mutate(transform: (LibraryData) -> LibraryData) {
        val previous = state.value
        val transformed = transform(previous)
        if (transformed == previous) return
        val before = previous.playlists.associateBy { it.id }
        val now = nowMillis()
        val updated = transformed.copy(playlists = transformed.playlists.map { playlist ->
            val old = before[playlist.id]
            if (old != null && old.name == playlist.name && old.tracks == playlist.tracks) playlist
            else playlist.copy(updatedAt = maxOf(now, playlist.updatedAt))
        })
        store.write(updated)
        state.value = updated
    }

    companion object {
        const val MAX_HISTORY = 200
        const val MAX_RECENT_SEARCHES = 12

        fun ratingKey(artist: String, title: String): String {
            val a = artist.trim().lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ")
            val t = title.trim().lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ")
            return "$a|$t"
        }

        fun ratingKey(track: Track): String = ratingKey(track.artist, track.title)

        fun create(paths: AppPaths): LibraryStore = LibraryStore(
            JsonFileStore(
                file = paths.libraryFile,
                serializer = LibraryData.serializer(),
                defaultValue = { LibraryData() }
            )
        )
    }
}
