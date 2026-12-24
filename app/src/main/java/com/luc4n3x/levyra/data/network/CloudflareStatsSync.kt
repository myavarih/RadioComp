package com.luc4n3x.levyra.data.network

import android.content.Context
import com.luc4n3x.levyra.data.TrackRatingsStore
import com.luc4n3x.levyra.data.local.LevyraDatabase
import com.luc4n3x.levyra.data.local.PlaylistEntity
import com.luc4n3x.levyra.data.local.toFavoriteTrackEntity
import com.luc4n3x.levyra.data.local.toPlaylistTrackEntity
import com.luc4n3x.levyra.domain.Track
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

data class CloudflareSyncSettings(
    val enabled: Boolean = false,
    val syncId: String = "",
    val lastSyncedAt: Long = 0L
)

data class CloudflareSyncResult(
    val ok: Boolean,
    val message: String,
    val syncedAt: Long = 0L
)

object CloudflareStatsSync {
    private const val PREFS_NAME = "levyra_cf_stats_sync"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_SYNC_ID = "sync_id"
    private const val KEY_LAST_SYNCED_AT = "last_synced_at"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_LOCAL_DEVICE_PLAYS = "local_device_plays_json"
    private val devicePlayLock = Any()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val syncIdRegex = Regex("^[a-zA-Z0-9_-]{8,64}$")
    private val idAlphabet = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    private val syncHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun generateSyncId(): String =
        "rc-" + (1..16).map { idAlphabet[random.nextInt(idAlphabet.length)] }.joinToString("")

    fun getOrCreateDeviceId(context: Context): String {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = sp.getString(KEY_DEVICE_ID, "").orEmpty()
        if (existing.isNotBlank()) return existing
        val created = "android-" + (1..8).map { idAlphabet[random.nextInt(idAlphabet.length)] }.joinToString("")
        sp.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun recordLocalPlay(context: Context, trackId: String, delta: Int = 1) {
        if (trackId.isBlank() || delta <= 0) return
        synchronized(devicePlayLock) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val map = runCatching { JSONObject(sp.getString(KEY_LOCAL_DEVICE_PLAYS, "{}") ?: "{}") }
                .getOrDefault(JSONObject())
            val next = map.optInt(trackId, 0) + delta
            map.put(trackId, next)
            sp.edit().putString(KEY_LOCAL_DEVICE_PLAYS, map.toString()).apply()
        }
    }

    private fun readLocalDevicePlays(context: Context): Map<String, Int> {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(sp.getString(KEY_LOCAL_DEVICE_PLAYS, "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        val out = mutableMapOf<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optInt(k, 0)
            if (v > 0) out[k] = v
        }
        return out
    }

    fun isValidSyncId(syncId: String): Boolean = syncIdRegex.matches(syncId.trim())

    fun readSettings(context: Context): CloudflareSyncSettings {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return CloudflareSyncSettings(
            enabled = sp.getBoolean(KEY_ENABLED, false),
            syncId = sp.getString(KEY_SYNC_ID, "").orEmpty(),
            lastSyncedAt = sp.getLong(KEY_LAST_SYNCED_AT, 0L)
        )
    }

    fun saveSettings(context: Context, settings: CloudflareSyncSettings) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putString(KEY_SYNC_ID, settings.syncId.trim().take(64))
            .putLong(KEY_LAST_SYNCED_AT, settings.lastSyncedAt)
            .apply()
    }

    suspend fun syncNow(context: Context): CloudflareSyncResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        CloudflareWorkerConfig.initialize(app)
        val worker = CloudflareWorkerConfig.current()
        val syncSettings = readSettings(app)
        val base = worker.normalizedBaseUrl
        val cleanId = syncSettings.syncId.trim()
        if (!base.startsWith("https://")) {
            return@withContext CloudflareSyncResult(false, "Configure an https:// Cloudflare Worker URL first")
        }
        if (!isValidSyncId(cleanId)) {
            return@withContext CloudflareSyncResult(false, "Sync ID must be 8-64 characters (a-z, A-Z, 0-9, _, -)")
        }

        try {
            val db = LevyraDatabase.get(app)
            TrackRatingsStore.loadSync(app)
            val now = System.currentTimeMillis()
            val snapshot = buildLocalSnapshot(app, db, now)

            val bodyJson = JSONObject().put("snapshot", snapshot).toString()
            val reqBuilder = Request.Builder()
                .url("$base/sync/$cleanId")
                .post(bodyJson.toRequestBody(jsonMediaType))
            if (worker.token.isNotBlank()) {
                reqBuilder.header("X-Levyra-Token", worker.token.trim())
            }

            syncHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext CloudflareSyncResult(false, "Sync failed (HTTP ${resp.code}): ${respBody.take(120)}")
                }
                val parsed = JSONObject(respBody)
                val remote = parsed.optJSONObject("snapshot")
                    ?: return@withContext CloudflareSyncResult(false, "Invalid sync response")
                val statsSummary = applyRemoteSnapshot(app, db, remote)
                saveSettings(app, syncSettings.copy(lastSyncedAt = now))
                CloudflareSyncResult(true, statsSummary, now)
            }
        } catch (error: Throwable) {
            Timber.w(error, "CloudflareStatsSync failed")
            CloudflareSyncResult(false, error.message ?: error.javaClass.simpleName)
        }
    }

    private suspend fun buildLocalSnapshot(context: Context, db: LevyraDatabase, now: Long): JSONObject {
        val deviceId = getOrCreateDeviceId(context)
        val localPlaysMap = readLocalDevicePlays(context)
        val lifetimeTracks = db.listenLifetimeDao().topTracks(1000)
        val lifetimeArtistsList = db.listenLifetimeDao().topArtists(500)
        val recentListenEvents = db.listenEventsDao().recentEvents(1000)
        val favoritesList = db.favoriteTracksDao().all()
        val playlistsList = db.playlistDao().allPlaylists()
        val followedList = db.followedArtistsDao().all()
        val excludedList = db.excludedArtistsDao().all()
        val ratingRecords = TrackRatingsStore.snapshotWithTimestamps(context)

        val playCounts = JSONObject()
        val history = JSONArray()
        lifetimeTracks.forEach { row ->
            val id = row.trackId.ifBlank { row.trackKey }
            val devPlays = localPlaysMap[id] ?: localPlaysMap[row.trackKey] ?: 0
            val baseCount = (row.countedPlays - devPlays).coerceAtLeast(0)
            val byDevice = JSONObject()
            if (devPlays > 0) byDevice.put(deviceId, devPlays)
            playCounts.put(
                id,
                JSONObject()
                    .put("count", row.countedPlays.coerceAtLeast(1))
                    .put("baseCount", baseCount)
                    .put("byDevice", byDevice)
                    .put("lastPlayedAt", row.lastPlayedAt)
                    .put("title", row.title)
                    .put("artist", row.artist)
                    .put("artworkUrl", "")
                    .put("durationMs", 0L)
            )
            if (history.length() < 200) {
                history.put(
                    JSONObject()
                        .put("trackId", id)
                        .put("title", row.title)
                        .put("artist", row.artist)
                        .put("artworkUrl", "")
                        .put("durationMs", 0L)
                        .put("playedAt", row.lastPlayedAt)
                        .put("playCount", row.countedPlays.coerceAtLeast(1))
                )
            }
        }

        val ratings = JSONObject()
        ratingRecords.forEach { (key, rec) ->
            ratings.put(
                key,
                JSONObject()
                    .put("stars", rec.stars.coerceIn(0, 5))
                    .put("updatedAt", rec.updatedAt)
            )
        }

        val favorites = JSONObject()
        favoritesList.forEach { fav ->
            favorites.put(
                fav.id,
                JSONObject()
                    .put("active", true)
                    .put("updatedAt", fav.createdAt)
                    .put("title", fav.title)
                    .put("artist", fav.artist)
                    .put("artworkUrl", fav.thumbnailUrl)
                    .put("durationMs", fav.durationMs)
            )
        }

        val playlists = JSONObject()
        playlistsList.forEach { pl ->
            val tracks = db.playlistDao().tracksOf(pl.id)
            val arr = JSONArray()
            tracks.forEach { t ->
                arr.put(
                    JSONObject()
                        .put("id", t.trackId)
                        .put("title", t.title)
                        .put("artist", t.artist)
                        .put("album", t.album)
                        .put("artworkUrl", t.thumbnailUrl)
                        .put("durationMs", t.durationMs)
                        .put("videoUrl", t.videoUrl)
                )
            }
            playlists.put(
                pl.id,
                JSONObject()
                    .put("id", pl.id)
                    .put("name", pl.name)
                    .put("createdAt", pl.createdAt)
                    .put("updatedAt", pl.updatedAt)
                    .put("deleted", false)
                    .put("tracks", arr)
            )
        }

        val lifetimeArtists = JSONObject()
        lifetimeArtistsList.forEach { a ->
            lifetimeArtists.put(
                a.artistKey,
                JSONObject()
                    .put("name", a.name)
                    .put("listenedMs", a.listenedMs)
                    .put("countedPlays", a.countedPlays)
                    .put("completedCount", a.completedCount)
                    .put("eventCount", a.eventCount)
                    .put("firstPlayedAt", a.firstPlayedAt)
                    .put("lastPlayedAt", a.lastPlayedAt)
            )
        }

        val listenEvents = JSONArray()
        recentListenEvents.forEach { ev ->
            listenEvents.put(
                JSONObject()
                    .put("trackId", ev.trackId)
                    .put("title", ev.title)
                    .put("artist", ev.artist)
                    .put("album", ev.album)
                    .put("durationMs", ev.durationMs)
                    .put("videoUrl", ev.videoUrl)
                    .put("thumbnailUrl", ev.thumbnailUrl)
                    .put("source", ev.source)
                    .put("listenedMs", ev.listenedMs)
                    .put("completed", ev.completed)
                    .put("startedAt", ev.startedAt)
                    .put("artistBrowseIds", ev.artistBrowseIds)
            )
        }

        val followedArtists = JSONObject()
        followedList.forEach { f ->
            followedArtists.put(
                f.artistKey,
                JSONObject()
                    .put("artistKey", f.artistKey)
                    .put("browseId", f.browseId)
                    .put("name", f.name)
                    .put("thumbnailUrl", f.thumbnailUrl)
                    .put("followedAt", f.followedAt)
            )
        }

        val excludedArtists = JSONObject()
        excludedList.forEach { e ->
            excludedArtists.put(
                e.artistKey,
                JSONObject()
                    .put("artistKey", e.artistKey)
                    .put("browseId", e.browseId)
                    .put("name", e.name)
                    .put("excludedAt", e.excludedAt)
            )
        }

        return JSONObject()
            .put("version", 2)
            .put("updatedAt", now)
            .put("playCounts", playCounts)
            .put("lifetimeArtists", lifetimeArtists)
            .put("listenEvents", listenEvents)
            .put("ratings", ratings)
            .put("favorites", favorites)
            .put("playlists", playlists)
            .put("followedArtists", followedArtists)
            .put("excludedArtists", excludedArtists)
            .put("history", history)
    }

    private suspend fun applyRemoteSnapshot(context: Context, db: LevyraDatabase, remote: JSONObject): String {
        var playCountUpdates = 0
        remote.optJSONObject("playCounts")?.let { counts ->
            val keys = counts.keys()
            while (keys.hasNext()) {
                val trackId = keys.next()
                val obj = counts.optJSONObject(trackId) ?: continue
                val count = obj.optInt("count", 0)
                if (count <= 0) continue
                val title = obj.optString("title").ifBlank { trackId }
                val artist = obj.optString("artist")
                val lastPlayedAt = obj.optLong("lastPlayedAt", System.currentTimeMillis())
                val durationMs = obj.optLong("durationMs", 180_000L).coerceAtLeast(30_000L)
                db.listenLifetimeDao().importTrackPlayCount(
                    trackKey = trackId,
                    trackId = trackId,
                    title = title,
                    artist = artist,
                    countedPlays = count,
                    listenedMs = durationMs * count,
                    playedAt = lastPlayedAt
                )
                playCountUpdates++
            }
        }

        val remoteRatingEntries = LinkedHashMap<String, TrackRatingsStore.RatingRecord>()
        remote.optJSONObject("ratings")?.let { remoteRatings ->
            val keys = remoteRatings.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = remoteRatings.optJSONObject(key) ?: continue
                val stars = obj.optInt("stars", 0).coerceIn(0, 5)
                val updatedAt = obj.optLong("updatedAt", 0L).coerceAtLeast(0L)
                remoteRatingEntries[key] = TrackRatingsStore.RatingRecord(stars, updatedAt)
            }
        }
        if (remoteRatingEntries.isNotEmpty()) {
            TrackRatingsStore.mergeRemoteRatings(context, remoteRatingEntries)
        }

        var favSynced = 0
        remote.optJSONObject("favorites")?.let { remoteFavs ->
            val existing = db.favoriteTracksDao().all().associateBy { it.id }.toMutableMap()
            val keys = remoteFavs.keys()
            while (keys.hasNext()) {
                val trackId = keys.next()
                val obj = remoteFavs.optJSONObject(trackId) ?: continue
                val active = obj.optBoolean("active", false)
                if (active && trackId !in existing) {
                    val track = Track(
                        id = trackId,
                        title = obj.optString("title").ifBlank { trackId },
                        artist = obj.optString("artist"),
                        album = "",
                        durationMs = obj.optLong("durationMs", 0L),
                        streamUrl = "",
                        videoUrl = "https://music.youtube.com/watch?v=$trackId",
                        thumbnailUrl = obj.optString("artworkUrl"),
                        largeThumbnailUrl = obj.optString("artworkUrl"),
                        source = "YOUTUBE",
                        moodTags = emptySet(),
                        energy = 50,
                        vocal = 50,
                        replayScore = 0,
                        cacheScore = 0,
                        accentStart = 0xFF2997FF.toInt(),
                        accentEnd = 0xFF818CF8.toInt()
                    )
                    existing[trackId] = track.toFavoriteTrackEntity(obj.optLong("updatedAt", System.currentTimeMillis()))
                    favSynced++
                }
            }
            if (favSynced > 0) {
                db.favoriteTracksDao().insertAllInternal(existing.values.toList())
            }
        }

        var playlistsSynced = 0
        remote.optJSONObject("playlists")?.let { remotePlaylists ->
            val keys = remotePlaylists.keys()
            while (keys.hasNext()) {
                val pid = keys.next()
                val obj = remotePlaylists.optJSONObject(pid) ?: continue
                if (obj.optBoolean("deleted", false)) continue
                val remoteUpdated = obj.optLong("updatedAt", 0L)
                val localPl = db.playlistDao().playlist(pid)
                if (localPl != null && localPl.updatedAt >= remoteUpdated) continue
                val name = obj.optString("name").ifBlank { localPl?.name ?: "Playlist" }
                val createdAt = obj.optLong("createdAt", localPl?.createdAt ?: remoteUpdated)
                val arr = obj.optJSONArray("tracks")
                val cover = if (arr != null && arr.length() > 0) {
                    arr.optJSONObject(0)?.optString("artworkUrl").orEmpty()
                } else {
                    localPl?.coverUrl.orEmpty()
                }
                db.playlistDao().upsertPlaylist(
                    PlaylistEntity(
                        id = pid,
                        name = name,
                        coverUrl = cover,
                        createdAt = createdAt,
                        updatedAt = remoteUpdated
                    )
                )
                if (arr != null && arr.length() > 0) {
                    val existingIds = db.playlistDao().tracksOf(pid).map { it.trackId }.toSet()
                    var pos = db.playlistDao().nextPosition(pid)
                    val toAdd = mutableListOf<com.luc4n3x.levyra.data.local.PlaylistTrackEntity>()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val tid = item.optString("id").trim()
                        if (tid.isEmpty() || tid in existingIds) continue
                        val track = Track(
                            id = tid,
                            title = item.optString("title").ifBlank { tid },
                            artist = item.optString("artist"),
                            album = item.optString("album"),
                            durationMs = item.optLong("durationMs", 0L),
                            streamUrl = "",
                            videoUrl = item.optString("videoUrl").ifBlank { "https://music.youtube.com/watch?v=$tid" },
                            thumbnailUrl = item.optString("artworkUrl"),
                            largeThumbnailUrl = item.optString("artworkUrl"),
                            source = "YOUTUBE",
                            moodTags = emptySet(),
                            energy = 50,
                            vocal = 50,
                            replayScore = 0,
                            cacheScore = 0,
                            accentStart = 0xFF2997FF.toInt(),
                            accentEnd = 0xFF818CF8.toInt()
                        )
                        toAdd += track.toPlaylistTrackEntity(pid, pos++, remoteUpdated)
                    }
                    if (toAdd.isNotEmpty()) {
                        db.playlistDao().insertTracks(toAdd)
                    }
                }
                playlistsSynced++
            }
        }

        var eventsSynced = 0
        remote.optJSONArray("listenEvents")?.let { arr ->
            val existingKeys = db.listenEventsDao().recentEvents(2000)
                .mapTo(hashSetOf()) { "${it.trackId}:${it.startedAt}" }
            val toInsert = mutableListOf<com.luc4n3x.levyra.data.local.ListenEventEntity>()
            for (i in 0 until arr.length()) {
                val ev = arr.optJSONObject(i) ?: continue
                val tid = ev.optString("trackId").trim()
                val startedAt = ev.optLong("startedAt", 0L)
                if (tid.isEmpty() || startedAt <= 0L) continue
                if ("$tid:$startedAt" in existingKeys) continue
                toInsert += com.luc4n3x.levyra.data.local.ListenEventEntity(
                    trackId = tid,
                    title = ev.optString("title").ifBlank { tid },
                    artist = ev.optString("artist"),
                    album = ev.optString("album"),
                    durationMs = ev.optLong("durationMs", 0L),
                    videoUrl = ev.optString("videoUrl").ifBlank { "https://music.youtube.com/watch?v=$tid" },
                    thumbnailUrl = ev.optString("thumbnailUrl"),
                    largeThumbnailUrl = ev.optString("thumbnailUrl"),
                    source = ev.optString("source").ifBlank { "YOUTUBE" },
                    listenedMs = ev.optLong("listenedMs", 0L),
                    completed = ev.optBoolean("completed", false),
                    startedAt = startedAt,
                    artistBrowseIds = ev.optString("artistBrowseIds")
                )
            }
            if (toInsert.isNotEmpty()) {
                db.listenEventsDao().insertAll(toInsert)
                eventsSynced = toInsert.size
            }
        }

        remote.optJSONObject("followedArtists")?.let { followed ->
            val rows = mutableListOf<com.luc4n3x.levyra.data.local.FollowedArtistEntity>()
            val removedKeys = mutableListOf<String>()
            val keys = followed.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = followed.optJSONObject(k) ?: continue
                val artistKey = obj.optString("artistKey").ifBlank { k }
                if (obj.has("active") && !obj.optBoolean("active", true)) {
                    removedKeys += artistKey
                } else {
                    rows += com.luc4n3x.levyra.data.local.FollowedArtistEntity(
                        artistKey = artistKey,
                        browseId = obj.optString("browseId"),
                        name = obj.optString("name").ifBlank { k },
                        thumbnailUrl = obj.optString("thumbnailUrl"),
                        followedAt = obj.optLong("followedAt", System.currentTimeMillis())
                    )
                }
            }
            if (rows.isNotEmpty()) db.followedArtistsDao().upsertAll(rows)
            removedKeys.forEach { runCatching { db.followedArtistsDao().delete(it) } }
        }

        remote.optJSONObject("excludedArtists")?.let { excluded ->
            val rows = mutableListOf<com.luc4n3x.levyra.data.local.ExcludedArtistEntity>()
            val removedKeys = mutableListOf<String>()
            val keys = excluded.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = excluded.optJSONObject(k) ?: continue
                val artistKey = obj.optString("artistKey").ifBlank { k }
                if (obj.has("active") && !obj.optBoolean("active", true)) {
                    removedKeys += artistKey
                } else {
                    rows += com.luc4n3x.levyra.data.local.ExcludedArtistEntity(
                        artistKey = artistKey,
                        browseId = obj.optString("browseId"),
                        name = obj.optString("name").ifBlank { k },
                        excludedAt = obj.optLong("excludedAt", System.currentTimeMillis())
                    )
                }
            }
            if (rows.isNotEmpty()) db.excludedArtistsDao().upsertAll(rows)
            removedKeys.forEach { runCatching { db.excludedArtistsDao().delete(it) } }
        }

        return "Synced $playCountUpdates plays, $eventsSynced events, ${remoteRatingEntries.size} ratings, $playlistsSynced playlists"
    }
}
