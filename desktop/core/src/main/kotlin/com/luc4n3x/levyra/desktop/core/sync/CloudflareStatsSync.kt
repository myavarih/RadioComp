package com.luc4n3x.levyra.desktop.core.sync

import com.luc4n3x.levyra.desktop.core.extractor.ExtractorHttp
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.HistoryEntry
import com.luc4n3x.levyra.desktop.core.storage.LibraryData
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore
import com.luc4n3x.levyra.desktop.core.storage.LocalPlaylist
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class CloudSyncResult(
    val ok: Boolean,
    val message: String,
    val mergedLibrary: LibraryData? = null,
    val remoteSnapshot: JSONObject? = null,
    val syncedAt: Long = 0L
)

object CloudflareStatsSyncEngine {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val syncIdRegex = Regex("^[a-zA-Z0-9_-]{8,64}$")
    private val idAlphabet = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun generateSyncId(): String =
        "rc-" + (1..16).map { idAlphabet[random.nextInt(idAlphabet.length)] }.joinToString("")

    fun isValidSyncId(syncId: String): Boolean = syncIdRegex.matches(syncId.trim())

    fun exportSnapshot(library: LibraryData, nowMillis: Long = System.currentTimeMillis()): JSONObject {
        val playCounts = JSONObject()
        val devId = library.deviceId.ifBlank { "desktop-local" }
        library.history.forEach { entry ->
            val tid = entry.track.id
            val localPlays = library.localDevicePlays[tid] ?: 0
            val baseCount = library.basePlayCounts[tid] ?: (entry.playCount - localPlays).coerceAtLeast(0)
            val byDevice = JSONObject()
            if (localPlays > 0) byDevice.put(devId, localPlays)
            playCounts.put(
                tid,
                JSONObject()
                    .put("count", entry.playCount.coerceAtLeast(1))
                    .put("baseCount", baseCount)
                    .put("byDevice", byDevice)
                    .put("lastPlayedAt", entry.playedAt)
                    .put("title", entry.track.title)
                    .put("artist", entry.track.artist)
                    .put("artworkUrl", entry.track.artworkUrl)
                    .put("durationMs", entry.track.durationMs)
            )
        }

        val ratings = JSONObject()
        val allRatingKeys = library.ratings.keys + library.ratingUpdatedAt.keys
        allRatingKeys.forEach { key ->
            val stars = library.ratings[key] ?: 0
            val updatedAt = library.ratingUpdatedAt[key] ?: 0L
            ratings.put(
                key,
                JSONObject()
                    .put("stars", stars.coerceIn(0, 5))
                    .put("updatedAt", updatedAt)
            )
        }

        val favorites = JSONObject()
        val favMap = library.favorites.associateBy { it.id }
        val allFavIds = favMap.keys + library.favoriteUpdatedAt.keys
        allFavIds.forEach { trackId ->
            val track = favMap[trackId]
            val updatedAt = library.favoriteUpdatedAt[trackId] ?: 0L
            favorites.put(
                trackId,
                JSONObject()
                    .put("active", track != null)
                    .put("updatedAt", updatedAt)
                    .put("title", track?.title.orEmpty())
                    .put("artist", track?.artist.orEmpty())
                    .put("artworkUrl", track?.artworkUrl.orEmpty())
                    .put("durationMs", track?.durationMs ?: 0L)
            )
        }

        val playlists = JSONObject()
        val activePlaylistIds = HashSet<String>(library.playlists.size)
        library.playlists.forEach { playlist ->
            activePlaylistIds += playlist.id
            val tracksArray = JSONArray()
            playlist.tracks.forEach { track ->
                tracksArray.put(trackToJson(track))
            }
            playlists.put(
                playlist.id,
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("createdAt", playlist.createdAt)
                    .put("updatedAt", if (playlist.updatedAt > 0L) playlist.updatedAt else playlist.createdAt)
                    .put("deleted", false)
                    .put("tracks", tracksArray)
            )
        }
        library.deletedPlaylists.forEach { (pid, deletedAt) ->
            if (pid.isNotBlank() && pid !in activePlaylistIds && deletedAt > 0L) {
                playlists.put(
                    pid,
                    JSONObject()
                        .put("id", pid)
                        .put("name", "")
                        .put("createdAt", 0L)
                        .put("updatedAt", deletedAt)
                        .put("deleted", true)
                        .put("tracks", JSONArray())
                )
            }
        }

        val history = JSONArray()
        library.history.take(LibraryStore.MAX_HISTORY).forEach { entry ->
            history.put(
                JSONObject()
                    .put("trackId", entry.track.id)
                    .put("title", entry.track.title)
                    .put("artist", entry.track.artist)
                    .put("artworkUrl", entry.track.artworkUrl)
                    .put("durationMs", entry.track.durationMs)
                    .put("playedAt", entry.playedAt)
                    .put("playCount", entry.playCount.coerceAtLeast(1))
            )
        }

        val followedArtists = JSONObject()
        val followedMap = library.followedArtists.associateBy { it.id.ifBlank { it.title.trim().lowercase() } }
        val allFollowedKeys = (followedMap.keys + library.followedArtistUpdatedAt.keys).filter { it.isNotBlank() }
        allFollowedKeys.forEach { key ->
            val artist = followedMap[key]
            val updatedAt = library.followedArtistUpdatedAt[key] ?: 0L
            followedArtists.put(
                key,
                JSONObject()
                    .put("artistKey", key)
                    .put("browseId", artist?.id ?: key)
                    .put("name", artist?.title.orEmpty())
                    .put("thumbnailUrl", artist?.artworkUrl.orEmpty())
                    .put("followedAt", updatedAt)
                    .put("updatedAt", updatedAt)
                    .put("active", artist != null)
            )
        }

        val excludedArtists = JSONObject()
        val excludedByKey = library.excludedArtists.entries.associate { (id, name) ->
            id.ifBlank { name.trim().lowercase() } to (id to name)
        }
        val allExcludedKeys = (excludedByKey.keys + library.excludedArtistUpdatedAt.keys).filter { it.isNotBlank() }
        allExcludedKeys.forEach { key ->
            val pair = excludedByKey[key]
            val updatedAt = library.excludedArtistUpdatedAt[key] ?: 0L
            excludedArtists.put(
                key,
                JSONObject()
                    .put("artistKey", key)
                    .put("browseId", pair?.first ?: key)
                    .put("name", pair?.second.orEmpty())
                    .put("excludedAt", updatedAt)
                    .put("updatedAt", updatedAt)
                    .put("active", pair != null)
            )
        }

        return JSONObject()
            .put("version", 2)
            .put("updatedAt", nowMillis)
            .put("playCounts", playCounts)
            .put("ratings", ratings)
            .put("favorites", favorites)
            .put("playlists", playlists)
            .put("followedArtists", followedArtists)
            .put("excludedArtists", excludedArtists)
            .put("history", history)
    }

    fun mergeSnapshotIntoLibrary(local: LibraryData, remote: JSONObject): LibraryData {
        val mergedRatings = local.ratings.toMutableMap()
        val mergedRatingUpdated = local.ratingUpdatedAt.toMutableMap()
        remote.optJSONObject("ratings")?.let { remoteRatings ->
            val keys = remoteRatings.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = remoteRatings.optJSONObject(key) ?: continue
                val remoteTs = obj.optLong("updatedAt", 0L)
                val localTs = mergedRatingUpdated[key] ?: -1L
                val shouldApply = remoteTs > localTs ||
                    (remoteTs == localTs && key !in mergedRatings && key !in mergedRatingUpdated) ||
                    (remoteTs == localTs && localTs <= 0L)
                if (shouldApply) {
                    val stars = obj.optInt("stars", 0).coerceIn(0, 5)
                    if (stars == 0) mergedRatings.remove(key) else mergedRatings[key] = stars
                    mergedRatingUpdated[key] = remoteTs
                }
            }
        }

        val favById = local.favorites.associateBy { it.id }.toMutableMap()
        val favUpdated = local.favoriteUpdatedAt.toMutableMap()
        remote.optJSONObject("favorites")?.let { remoteFavs ->
            val keys = remoteFavs.keys()
            while (keys.hasNext()) {
                val trackId = keys.next()
                val obj = remoteFavs.optJSONObject(trackId) ?: continue
                val remoteTs = obj.optLong("updatedAt", 0L)
                val localTs = favUpdated[trackId] ?: -1L
                if (remoteTs >= localTs) {
                    val active = obj.optBoolean("active", false)
                    if (!active) {
                        favById.remove(trackId)
                    } else if (trackId !in favById) {
                        favById[trackId] = Track(
                            id = trackId,
                            title = obj.optString("title").ifBlank { trackId },
                            artist = obj.optString("artist"),
                            artworkUrl = obj.optString("artworkUrl"),
                            durationMs = obj.optLong("durationMs", 0L),
                            videoUrl = "https://music.youtube.com/watch?v=$trackId"
                        )
                    }
                    favUpdated[trackId] = remoteTs
                }
            }
        }

        val playlistsById = local.playlists.associateBy { it.id }.toMutableMap()
        val deletedPlaylists = local.deletedPlaylists.toMutableMap()
        remote.optJSONObject("playlists")?.let { remotePlaylists ->
            val keys = remotePlaylists.keys()
            while (keys.hasNext()) {
                val pid = keys.next()
                val obj = remotePlaylists.optJSONObject(pid) ?: continue
                val remoteTs = obj.optLong("updatedAt", 0L)
                val existing = playlistsById[pid]
                val localDeletedAt = deletedPlaylists[pid] ?: -1L
                val localActiveTs = existing?.let { maxOf(it.updatedAt, it.createdAt) } ?: -1L
                val localTs = maxOf(localActiveTs, localDeletedAt)
                val remoteDeleted = obj.optBoolean("deleted", false)
                val shouldApply = remoteTs > localTs || (remoteTs == localTs && existing == null && localDeletedAt < 0L)
                if (shouldApply) {
                    if (remoteDeleted) {
                        playlistsById.remove(pid)
                        deletedPlaylists[pid] = maxOf(remoteTs, 1L)
                    } else {
                        val tracks = mutableListOf<Track>()
                        val arr = obj.optJSONArray("tracks")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val item = arr.optJSONObject(i) ?: continue
                                trackFromJson(item)?.let(tracks::add)
                            }
                        }
                        playlistsById[pid] = LocalPlaylist(
                            id = obj.optString("id").ifBlank { pid },
                            name = obj.optString("name").ifBlank { existing?.name ?: "Playlist" },
                            createdAt = obj.optLong("createdAt", existing?.createdAt ?: remoteTs),
                            tracks = tracks,
                            updatedAt = remoteTs
                        )
                        deletedPlaylists.remove(pid)
                    }
                }
            }
        }

        val historyById = local.history.associateBy { it.track.id }.toMutableMap()
        remote.optJSONArray("history")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val trackId = obj.optString("trackId").trim()
                if (trackId.isEmpty()) continue
                val playedAt = obj.optLong("playedAt", 0L)
                val playCount = obj.optInt("playCount", 1).coerceAtLeast(1)
                val existing = historyById[trackId]
                if (existing == null) {
                    historyById[trackId] = HistoryEntry(
                        track = Track(
                            id = trackId,
                            title = obj.optString("title").ifBlank { trackId },
                            artist = obj.optString("artist"),
                            artworkUrl = obj.optString("artworkUrl"),
                            durationMs = obj.optLong("durationMs", 0L),
                            videoUrl = "https://music.youtube.com/watch?v=$trackId"
                        ),
                        playedAt = playedAt,
                        playCount = playCount
                    )
                } else {
                    historyById[trackId] = existing.copy(
                        playedAt = maxOf(existing.playedAt, playedAt),
                        playCount = maxOf(existing.playCount, playCount)
                    )
                }
            }
        }
        val mergedBaseCounts = local.basePlayCounts.toMutableMap()
        remote.optJSONObject("playCounts")?.let { counts ->
            val keys = counts.keys()
            while (keys.hasNext()) {
                val trackId = keys.next()
                val obj = counts.optJSONObject(trackId) ?: continue
                val remoteBase = obj.optInt("baseCount", 0)
                if (remoteBase > (mergedBaseCounts[trackId] ?: 0)) {
                    mergedBaseCounts[trackId] = remoteBase
                }
                val byDevice = obj.optJSONObject("byDevice")
                var deviceSum = 0
                if (byDevice != null) {
                    val dKeys = byDevice.keys()
                    while (dKeys.hasNext()) {
                        deviceSum += byDevice.optInt(dKeys.next(), 0).coerceAtLeast(0)
                    }
                }
                val localDeviceCount = local.localDevicePlays[trackId] ?: 0
                val remoteLocalDevice = if (local.deviceId.isNotBlank()) byDevice?.optInt(local.deviceId, 0) ?: 0 else 0
                val extraLocal = (localDeviceCount - remoteLocalDevice).coerceAtLeast(0)
                val count = maxOf(obj.optInt("count", 0), remoteBase + deviceSum) + extraLocal
                val lastPlayedAt = obj.optLong("lastPlayedAt", 0L)
                if (count <= 0) continue
                val existing = historyById[trackId]
                if (existing == null) {
                    historyById[trackId] = HistoryEntry(
                        track = Track(
                            id = trackId,
                            title = obj.optString("title").ifBlank { trackId },
                            artist = obj.optString("artist"),
                            artworkUrl = obj.optString("artworkUrl"),
                            durationMs = obj.optLong("durationMs", 0L),
                            videoUrl = "https://music.youtube.com/watch?v=$trackId"
                        ),
                        playedAt = lastPlayedAt,
                        playCount = count
                    )
                } else {
                    historyById[trackId] = existing.copy(
                        playedAt = maxOf(existing.playedAt, lastPlayedAt),
                        playCount = maxOf(existing.playCount, count)
                    )
                }
            }
        }

        val mergedHistory = historyById.values
            .sortedByDescending { it.playedAt }
            .take(LibraryStore.MAX_HISTORY)

        val followedById = local.followedArtists.associateBy { it.id.ifBlank { it.title.trim().lowercase() } }.toMutableMap()
        val followedUpdated = local.followedArtistUpdatedAt.toMutableMap()
        remote.optJSONObject("followedArtists")?.let { remoteFollowed ->
            val keys = remoteFollowed.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = remoteFollowed.optJSONObject(key) ?: continue
                val artistKey = obj.optString("artistKey").ifBlank { key }
                val browseId = obj.optString("browseId").ifBlank { artistKey }
                val remoteTs = obj.optLong("updatedAt", obj.optLong("followedAt", 0L))
                val localTs = maxOf(followedUpdated[browseId] ?: -1L, followedUpdated[artistKey] ?: -1L)
                val active = if (obj.has("active")) obj.optBoolean("active", true) else true
                val shouldApply = remoteTs > localTs ||
                    (remoteTs == localTs && browseId !in followedById && artistKey !in followedById && localTs < 0L)
                if (shouldApply) {
                    if (!active) {
                        followedById.remove(artistKey)
                        followedById.remove(browseId)
                    } else {
                        val name = obj.optString("name").ifBlank { artistKey }
                        followedById[browseId] = com.luc4n3x.levyra.desktop.core.model.CollectionRef(
                            id = browseId,
                            kind = com.luc4n3x.levyra.desktop.core.model.CollectionKind.ARTIST,
                            title = name,
                            url = "https://music.youtube.com/channel/$browseId",
                            artworkUrl = obj.optString("thumbnailUrl")
                        )
                    }
                    followedUpdated[browseId] = remoteTs
                    if (artistKey != browseId) followedUpdated[artistKey] = remoteTs
                }
            }
        }

        val excludedMap = local.excludedArtists.toMutableMap()
        val excludedUpdated = local.excludedArtistUpdatedAt.toMutableMap()
        remote.optJSONObject("excludedArtists")?.let { remoteExcluded ->
            val keys = remoteExcluded.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = remoteExcluded.optJSONObject(key) ?: continue
                val artistKey = obj.optString("artistKey").ifBlank { key }
                val browseId = obj.optString("browseId").ifBlank { artistKey }
                val remoteTs = obj.optLong("updatedAt", obj.optLong("excludedAt", 0L))
                val localTs = maxOf(excludedUpdated[browseId] ?: -1L, excludedUpdated[artistKey] ?: -1L)
                val active = if (obj.has("active")) obj.optBoolean("active", true) else true
                val shouldApply = remoteTs > localTs ||
                    (remoteTs == localTs && browseId !in excludedMap && artistKey !in excludedMap && localTs < 0L)
                if (shouldApply) {
                    if (!active) {
                        excludedMap.remove(browseId)
                        excludedMap.remove(artistKey)
                    } else {
                        excludedMap[browseId] = obj.optString("name").ifBlank { artistKey }
                    }
                    excludedUpdated[browseId] = remoteTs
                    if (artistKey != browseId) excludedUpdated[artistKey] = remoteTs
                }
            }
        }

        return local.copy(
            favorites = favById.values.toList(),
            playlists = playlistsById.values.sortedBy { it.createdAt },
            followedArtists = followedById.values.toList(),
            excludedArtists = excludedMap,
            history = mergedHistory,
            ratings = mergedRatings,
            ratingUpdatedAt = mergedRatingUpdated,
            favoriteUpdatedAt = favUpdated,
            deletedPlaylists = deletedPlaylists,
            followedArtistUpdatedAt = followedUpdated,
            excludedArtistUpdatedAt = excludedUpdated,
            basePlayCounts = mergedBaseCounts
        )
    }

    suspend fun syncNow(
        workerBaseUrl: String,
        token: String,
        syncId: String,
        localLibrary: LibraryData,
        httpClient: OkHttpClient = ExtractorHttp.client
    ): CloudSyncResult = withContext(Dispatchers.IO) {
        val base = workerBaseUrl.trim().trimEnd('/')
        val cleanId = syncId.trim()
        if (!base.startsWith("https://")) {
            return@withContext CloudSyncResult(false, "Configure an https:// Cloudflare Worker URL first")
        }
        if (!isValidSyncId(cleanId)) {
            return@withContext CloudSyncResult(false, "Sync ID must be 8-64 characters (a-z, A-Z, 0-9, _, -)")
        }
        try {
            val now = System.currentTimeMillis()
            val payload = JSONObject().put("snapshot", exportSnapshot(localLibrary, now)).toString()
            val reqBuilder = Request.Builder()
                .url("$base/sync/$cleanId")
                .post(payload.toRequestBody(jsonMediaType))
            if (token.isNotBlank()) {
                reqBuilder.header("X-Levyra-Token", token.trim())
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body.string()
                if (!resp.isSuccessful) {
                    return@withContext CloudSyncResult(false, "Sync failed (HTTP ${resp.code}): ${body.take(120)}")
                }
                val parsed = JSONObject(body)
                val remoteSnapshot = parsed.optJSONObject("snapshot")
                    ?: return@withContext CloudSyncResult(false, "Invalid sync response")
                val merged = mergeSnapshotIntoLibrary(localLibrary, remoteSnapshot)
                CloudSyncResult(
                    ok = true,
                    message = "Synced ${merged.history.size} history, ${merged.ratings.size} ratings, ${merged.playlists.size} playlists",
                    mergedLibrary = merged,
                    remoteSnapshot = remoteSnapshot,
                    syncedAt = now
                )
            }
        } catch (error: Throwable) {
            CloudSyncResult(false, error.message ?: error.javaClass.simpleName)
        }
    }

    private fun trackToJson(track: Track): JSONObject = JSONObject()
        .put("id", track.id)
        .put("title", track.title)
        .put("artist", track.artist)
        .put("album", track.album)
        .put("artworkUrl", track.artworkUrl)
        .put("durationMs", track.durationMs)
        .put("videoUrl", track.videoUrl)

    private fun trackFromJson(obj: JSONObject): Track? {
        val id = obj.optString("id").trim()
        if (id.isEmpty()) return null
        return Track(
            id = id,
            title = obj.optString("title").ifBlank { id },
            artist = obj.optString("artist"),
            album = obj.optString("album"),
            artworkUrl = obj.optString("artworkUrl"),
            durationMs = obj.optLong("durationMs", 0L),
            videoUrl = obj.optString("videoUrl").ifBlank { "https://music.youtube.com/watch?v=$id" }
        )
    }
}
