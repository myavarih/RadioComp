package com.luc4n3x.levyra.data.network

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.luc4n3x.levyra.data.TrackRatingsStore
import com.luc4n3x.levyra.data.favoritesStoreMutationMutex
import com.luc4n3x.levyra.data.invalidateFavoriteTimestampSnapshots
import com.luc4n3x.levyra.data.local.LevyraDatabase
import com.luc4n3x.levyra.data.local.PlaylistEntity
import com.luc4n3x.levyra.data.local.toFavoriteTrackEntity
import com.luc4n3x.levyra.data.local.toPlaylistTrackEntity
import com.luc4n3x.levyra.domain.Track
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private const val KEY_BASE_PLAY_COUNTS = "base_play_counts_json"
    private const val KEY_FAVORITE_UPDATED_AT = "favorite_updated_at_json"
    private const val KEY_DELETED_PLAYLISTS = "deleted_playlists_json"
    private const val KEY_FOLLOWED_ARTIST_UPDATED_AT = "followed_artist_updated_at_json"
    private const val KEY_EXCLUDED_ARTIST_UPDATED_AT = "excluded_artist_updated_at_json"
    private const val MAX_TRACKED_KEYS = 2_000
    private const val SYNC_DEBOUNCE_MS = 3_000L
    private const val SYNC_RETRY_MS = 15_000L
    private const val SYNC_PERIODIC_MS = 60_000L

    private val prefsLock = Any()
    private val syncMutex = Mutex()
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val debounceLock = Any()
    private var debouncedSyncJob: Job? = null
    private val dirty = AtomicBoolean(false)
    private val autoSyncStarted = AtomicBoolean(false)
    private val foregroundActivities = AtomicInteger(0)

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
        synchronized(prefsLock) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = sp.getString(KEY_DEVICE_ID, "").orEmpty()
            if (existing.isNotBlank()) return existing
            val created = "android-" + (1..8).map { idAlphabet[random.nextInt(idAlphabet.length)] }.joinToString("")
            sp.edit().putString(KEY_DEVICE_ID, created).apply()
            return created
        }
    }

    fun recordLocalPlay(context: Context, trackId: String, delta: Int = 1) {
        if (trackId.isBlank() || delta <= 0) return
        synchronized(prefsLock) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val map = readIntMapLocked(sp, KEY_LOCAL_DEVICE_PLAYS)
            map[trackId] = (map[trackId] ?: 0) + delta
            writeIntMapLocked(sp, KEY_LOCAL_DEVICE_PLAYS, map)
        }
        scheduleSync(context)
    }

    fun recordRatingChanged(context: Context) {
        scheduleSync(context)
    }

    fun recordFavoriteChanges(context: Context, trackIds: Collection<String>, updatedAt: Long = System.currentTimeMillis()) {
        val cleanIds = trackIds.asSequence().map(String::trim).filter(String::isNotBlank).toList()
        if (cleanIds.isEmpty()) return
        synchronized(prefsLock) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val map = readLongMapLocked(sp, KEY_FAVORITE_UPDATED_AT)
            cleanIds.forEach { id -> map[id] = maxOf(map[id] ?: 0L, updatedAt) }
            writeLongMapLocked(sp, KEY_FAVORITE_UPDATED_AT, map)
        }
        scheduleSync(context)
    }

    fun recordPlaylistChanged(context: Context, playlistId: String) {
        val cleanId = playlistId.trim()
        if (cleanId.isNotEmpty()) {
            synchronized(prefsLock) {
                val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val deleted = readLongMapLocked(sp, KEY_DELETED_PLAYLISTS)
                if (deleted.remove(cleanId) != null) {
                    writeLongMapLocked(sp, KEY_DELETED_PLAYLISTS, deleted)
                }
            }
        }
        scheduleSync(context)
    }

    fun recordPlaylistDeleted(context: Context, playlistId: String, deletedAt: Long = System.currentTimeMillis()) {
        val cleanId = playlistId.trim()
        if (cleanId.isEmpty()) return
        synchronized(prefsLock) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val deleted = readLongMapLocked(sp, KEY_DELETED_PLAYLISTS)
            deleted[cleanId] = maxOf(deleted[cleanId] ?: 0L, deletedAt)
            writeLongMapLocked(sp, KEY_DELETED_PLAYLISTS, deleted)
        }
        scheduleSync(context)
    }

    fun recordFollowedArtistChanges(context: Context, artistKeys: Collection<String>, updatedAt: Long = System.currentTimeMillis()) {
        val cleanKeys = artistKeys.asSequence().map(String::trim).filter(String::isNotBlank).toList()
        if (cleanKeys.isEmpty()) return
        synchronized(prefsLock) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val map = readLongMapLocked(sp, KEY_FOLLOWED_ARTIST_UPDATED_AT)
            cleanKeys.forEach { key -> map[key] = maxOf(map[key] ?: 0L, updatedAt) }
            writeLongMapLocked(sp, KEY_FOLLOWED_ARTIST_UPDATED_AT, map)
        }
        scheduleSync(context)
    }

    fun recordExcludedArtistChanges(context: Context, artistKeys: Collection<String>, updatedAt: Long = System.currentTimeMillis()) {
        val cleanKeys = artistKeys.asSequence().map(String::trim).filter(String::isNotBlank).toList()
        if (cleanKeys.isEmpty()) return
        synchronized(prefsLock) {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val map = readLongMapLocked(sp, KEY_EXCLUDED_ARTIST_UPDATED_AT)
            cleanKeys.forEach { key -> map[key] = maxOf(map[key] ?: 0L, updatedAt) }
            writeLongMapLocked(sp, KEY_EXCLUDED_ARTIST_UPDATED_AT, map)
        }
        scheduleSync(context)
    }

    fun isConfigured(context: Context): Boolean {
        val app = context.applicationContext
        val sync = readSettings(app)
        if (!sync.enabled || !isValidSyncId(sync.syncId)) return false
        CloudflareWorkerConfig.initialize(app)
        return CloudflareWorkerConfig.current().normalizedBaseUrl.startsWith("https://")
    }

    fun scheduleSync(context: Context, immediate: Boolean = false) {
        val app = context.applicationContext
        dirty.set(true)
        if (!isConfigured(app)) return
        synchronized(debounceLock) {
            debouncedSyncJob?.cancel()
            debouncedSyncJob = syncScope.launch {
                if (!immediate) delay(SYNC_DEBOUNCE_MS)
                val result = syncNow(app)
                if (!result.ok) {
                    CloudflareStatsSyncWorker.enqueueFlush(app)
                }
            }
        }
    }

    fun startAutoSync(application: Application) {
        if (!autoSyncStarted.compareAndSet(false, true)) return
        val app = application.applicationContext
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    if (foregroundActivities.incrementAndGet() == 1 && isConfigured(app)) {
                        syncScope.launch {
                            val result = syncNow(app)
                            if (!result.ok && dirty.get()) {
                                CloudflareStatsSyncWorker.enqueueFlush(app)
                            }
                        }
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    val remaining = foregroundActivities.decrementAndGet().coerceAtLeast(0)
                    if (remaining == 0 && dirty.get() && isConfigured(app)) {
                        CloudflareStatsSyncWorker.enqueueFlush(app)
                        syncScope.launch { syncNow(app) }
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
        )
        syncScope.launch {
            if (isConfigured(app)) {
                CloudflareStatsSyncWorker.ensurePeriodic(app)
                val initial = syncNow(app)
                if (!initial.ok) {
                    CloudflareStatsSyncWorker.enqueueFlush(app)
                }
            }
            while (isActive) {
                val interval = if (dirty.get()) SYNC_RETRY_MS else SYNC_PERIODIC_MS
                delay(interval)
                if (foregroundActivities.get() > 0 && isConfigured(app)) {
                    val result = syncNow(app)
                    if (!result.ok && dirty.get()) {
                        CloudflareStatsSyncWorker.enqueueFlush(app)
                    }
                }
            }
        }
    }

    private fun readIntMap(context: Context, key: String): MutableMap<String, Int> = synchronized(prefsLock) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        readIntMapLocked(sp, key)
    }

    private fun readIntMapLocked(sp: android.content.SharedPreferences, key: String): MutableMap<String, Int> {
        val obj = runCatching { JSONObject(sp.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
        val out = LinkedHashMap<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optInt(k, 0)
            if (v > 0) out[k] = v
        }
        return out
    }

    private fun writeIntMapLocked(sp: android.content.SharedPreferences, key: String, map: Map<String, Int>) {
        val obj = JSONObject()
        val entries = if (map.size > MAX_TRACKED_KEYS) {
            map.entries.sortedByDescending { it.value }.take(MAX_TRACKED_KEYS)
        } else {
            map.entries
        }
        entries.forEach { (k, v) -> if (k.isNotBlank() && v > 0) obj.put(k, v) }
        sp.edit().putString(key, obj.toString()).apply()
    }

    private fun readLongMap(context: Context, key: String): MutableMap<String, Long> = synchronized(prefsLock) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        readLongMapLocked(sp, key)
    }

    private fun readLongMapLocked(sp: android.content.SharedPreferences, key: String): MutableMap<String, Long> {
        val obj = runCatching { JSONObject(sp.getString(key, "{}") ?: "{}") }.getOrDefault(JSONObject())
        val out = LinkedHashMap<String, Long>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optLong(k, 0L)
            if (v > 0L) out[k] = v
        }
        return out
    }

    private fun writeLongMapLocked(sp: android.content.SharedPreferences, key: String, map: Map<String, Long>) {
        val obj = JSONObject()
        val entries = if (map.size > MAX_TRACKED_KEYS) {
            map.entries.sortedByDescending { it.value }.take(MAX_TRACKED_KEYS)
        } else {
            map.entries
        }
        entries.forEach { (k, v) -> if (k.isNotBlank() && v > 0L) obj.put(k, v) }
        sp.edit().putString(key, obj.toString()).apply()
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
        val app = context.applicationContext
        val sp = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sp.edit()
            .putBoolean(KEY_ENABLED, settings.enabled)
            .putString(KEY_SYNC_ID, settings.syncId.trim().take(64))
            .putLong(KEY_LAST_SYNCED_AT, settings.lastSyncedAt)
            .apply()
        if (settings.enabled && isValidSyncId(settings.syncId)) {
            CloudflareStatsSyncWorker.ensurePeriodic(app)
        }
    }

    suspend fun syncNow(context: Context): CloudflareSyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val app = context.applicationContext
            CloudflareWorkerConfig.initialize(app)
            val worker = CloudflareWorkerConfig.current()
            val syncSettings = readSettings(app)
            val base = worker.normalizedBaseUrl
            val cleanId = syncSettings.syncId.trim()
            if (!base.startsWith("https://")) {
                return@withLock CloudflareSyncResult(false, "Configure an https:// Cloudflare Worker URL first")
            }
            if (!isValidSyncId(cleanId)) {
                return@withLock CloudflareSyncResult(false, "Sync ID must be 8-64 characters (a-z, A-Z, 0-9, _, -)")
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
                        return@withLock CloudflareSyncResult(false, "Sync failed (HTTP ${resp.code}): ${respBody.take(120)}")
                    }
                    val parsed = JSONObject(respBody)
                    val remote = parsed.optJSONObject("snapshot")
                        ?: return@withLock CloudflareSyncResult(false, "Invalid sync response")
                    val statsSummary = applyRemoteSnapshot(app, db, remote)
                    saveSettings(app, syncSettings.copy(lastSyncedAt = now))
                    dirty.set(false)
                    CloudflareSyncResult(true, statsSummary, now)
                }
            } catch (error: Throwable) {
                Timber.w(error, "CloudflareStatsSync failed")
                CloudflareSyncResult(false, error.message ?: error.javaClass.simpleName)
            }
        }
    }

    internal fun resolveExportBasePlayCount(
        storedBaseCount: Int?,
        totalCountedPlays: Int,
        localDevicePlays: Int
    ): Int = storedBaseCount ?: (totalCountedPlays - localDevicePlays).coerceAtLeast(0)

    internal fun resolveMergedPlayCount(
        remoteCount: Int,
        remoteBaseCount: Int,
        byDeviceCounts: Map<String, Int>,
        localDeviceId: String,
        localDevicePlays: Int
    ): Int {
        val deviceSum = byDeviceCounts.values.sumOf { it.coerceAtLeast(0) }
        val remoteLocalDevice = if (localDeviceId.isNotBlank()) (byDeviceCounts[localDeviceId] ?: 0).coerceAtLeast(0) else 0
        val extraLocal = (localDevicePlays - remoteLocalDevice).coerceAtLeast(0)
        return maxOf(remoteCount, remoteBaseCount + deviceSum) + extraLocal
    }

    private suspend fun buildLocalSnapshot(context: Context, db: LevyraDatabase, now: Long): JSONObject {
        val deviceId = getOrCreateDeviceId(context)
        val localPlaysMap = readIntMap(context, KEY_LOCAL_DEVICE_PLAYS)
        val storedBaseMap = readIntMap(context, KEY_BASE_PLAY_COUNTS)
        val favUpdatedMap = readLongMap(context, KEY_FAVORITE_UPDATED_AT)
        val deletedPlaylistsMap = readLongMap(context, KEY_DELETED_PLAYLISTS)
        val followedUpdatedMap = readLongMap(context, KEY_FOLLOWED_ARTIST_UPDATED_AT)
        val excludedUpdatedMap = readLongMap(context, KEY_EXCLUDED_ARTIST_UPDATED_AT)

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
        var baseMapChanged = false
        lifetimeTracks.forEach { row ->
            val id = row.trackId.ifBlank { row.trackKey }
            val devPlays = localPlaysMap[id] ?: localPlaysMap[row.trackKey] ?: 0
            val existingBase = storedBaseMap[id]
            val baseCount = resolveExportBasePlayCount(existingBase, row.countedPlays, devPlays)
            if (existingBase == null && baseCount > 0) {
                storedBaseMap[id] = baseCount
                baseMapChanged = true
            }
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
        if (baseMapChanged) {
            synchronized(prefsLock) {
                val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                writeIntMapLocked(sp, KEY_BASE_PLAY_COUNTS, storedBaseMap)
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
        val activeFavMap = favoritesList.associateBy { it.id }
        val allFavIds = LinkedHashSet<String>(activeFavMap.size + favUpdatedMap.size).apply {
            addAll(activeFavMap.keys)
            addAll(favUpdatedMap.keys)
        }
        allFavIds.forEach { trackId ->
            val fav = activeFavMap[trackId]
            val ts = maxOf(fav?.createdAt ?: 0L, favUpdatedMap[trackId] ?: 0L)
            favorites.put(
                trackId,
                JSONObject()
                    .put("active", fav != null)
                    .put("updatedAt", ts)
                    .put("title", fav?.title.orEmpty())
                    .put("artist", fav?.artist.orEmpty())
                    .put("artworkUrl", fav?.thumbnailUrl.orEmpty())
                    .put("durationMs", fav?.durationMs ?: 0L)
            )
        }

        val playlists = JSONObject()
        val activePlaylistIds = HashSet<String>(playlistsList.size)
        playlistsList.forEach { pl ->
            activePlaylistIds += pl.id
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
        deletedPlaylistsMap.forEach { (pid, deletedAt) ->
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
        val activeFollowedMap = followedList.associateBy { it.artistKey }
        val allFollowedKeys = LinkedHashSet<String>(activeFollowedMap.size + followedUpdatedMap.size).apply {
            addAll(activeFollowedMap.keys)
            addAll(followedUpdatedMap.keys)
        }
        allFollowedKeys.forEach { key ->
            val f = activeFollowedMap[key]
            val ts = maxOf(f?.followedAt ?: 0L, followedUpdatedMap[key] ?: 0L)
            followedArtists.put(
                key,
                JSONObject()
                    .put("artistKey", key)
                    .put("browseId", f?.browseId ?: key)
                    .put("name", f?.name.orEmpty())
                    .put("thumbnailUrl", f?.thumbnailUrl.orEmpty())
                    .put("followedAt", f?.followedAt ?: ts)
                    .put("updatedAt", ts)
                    .put("active", f != null)
            )
        }

        val excludedArtists = JSONObject()
        val activeExcludedMap = excludedList.associateBy { it.artistKey }
        val allExcludedKeys = LinkedHashSet<String>(activeExcludedMap.size + excludedUpdatedMap.size).apply {
            addAll(activeExcludedMap.keys)
            addAll(excludedUpdatedMap.keys)
        }
        allExcludedKeys.forEach { key ->
            val e = activeExcludedMap[key]
            val ts = maxOf(e?.excludedAt ?: 0L, excludedUpdatedMap[key] ?: 0L)
            excludedArtists.put(
                key,
                JSONObject()
                    .put("artistKey", key)
                    .put("browseId", e?.browseId ?: key)
                    .put("name", e?.name.orEmpty())
                    .put("excludedAt", e?.excludedAt ?: ts)
                    .put("updatedAt", ts)
                    .put("active", e != null)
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
        val deviceId = getOrCreateDeviceId(context)
        val localPlaysMap = readIntMap(context, KEY_LOCAL_DEVICE_PLAYS)
        val mergedBaseMap = readIntMap(context, KEY_BASE_PLAY_COUNTS)
        var baseMapChanged = false

        var playCountUpdates = 0
        remote.optJSONObject("playCounts")?.let { counts ->
            val keys = counts.keys()
            while (keys.hasNext()) {
                val trackId = keys.next()
                val obj = counts.optJSONObject(trackId) ?: continue
                val remoteBase = obj.optInt("baseCount", 0).coerceAtLeast(0)
                if (remoteBase > (mergedBaseMap[trackId] ?: 0)) {
                    mergedBaseMap[trackId] = remoteBase
                    baseMapChanged = true
                }
                val byDeviceMap = LinkedHashMap<String, Int>()
                obj.optJSONObject("byDevice")?.let { byDevice ->
                    val dKeys = byDevice.keys()
                    while (dKeys.hasNext()) {
                        val dk = dKeys.next()
                        byDeviceMap[dk] = byDevice.optInt(dk, 0).coerceAtLeast(0)
                    }
                }
                val count = resolveMergedPlayCount(
                    remoteCount = obj.optInt("count", 0),
                    remoteBaseCount = remoteBase,
                    byDeviceCounts = byDeviceMap,
                    localDeviceId = deviceId,
                    localDevicePlays = localPlaysMap[trackId] ?: 0
                )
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
        if (baseMapChanged) {
            synchronized(prefsLock) {
                val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                writeIntMapLocked(sp, KEY_BASE_PLAY_COUNTS, mergedBaseMap)
            }
        }

        remote.optJSONObject("lifetimeArtists")?.let { remoteArtists ->
            val keys = remoteArtists.keys()
            while (keys.hasNext()) {
                val artistKey = keys.next()
                val obj = remoteArtists.optJSONObject(artistKey) ?: continue
                if (artistKey.isBlank()) continue
                db.listenLifetimeDao().importArtistStats(
                    artistKey = artistKey,
                    name = obj.optString("name").ifBlank { artistKey },
                    listenedMs = obj.optLong("listenedMs", 0L).coerceAtLeast(0L),
                    countedPlays = obj.optInt("countedPlays", 0).coerceAtLeast(0),
                    completedCount = obj.optInt("completedCount", 0).coerceAtLeast(0),
                    eventCount = obj.optInt("eventCount", 0).coerceAtLeast(0),
                    firstPlayedAt = obj.optLong("firstPlayedAt", 0L).coerceAtLeast(0L),
                    lastPlayedAt = obj.optLong("lastPlayedAt", 0L).coerceAtLeast(0L)
                )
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
            val favUpdated = readLongMap(context, KEY_FAVORITE_UPDATED_AT)
            var favTsChanged = false
            favoritesStoreMutationMutex.withLock {
                val existing = db.favoriteTracksDao().all().associateBy { it.id }.toMutableMap()
                val keys = remoteFavs.keys()
                while (keys.hasNext()) {
                    val trackId = keys.next()
                    val obj = remoteFavs.optJSONObject(trackId) ?: continue
                    val remoteTs = obj.optLong("updatedAt", 0L)
                    val localEntity = existing[trackId]
                    val localTs = maxOf(localEntity?.createdAt ?: -1L, favUpdated[trackId] ?: -1L)
                    val active = obj.optBoolean("active", false)
                    val shouldApply = remoteTs > localTs || (remoteTs == localTs && localEntity == null && (favUpdated[trackId] ?: -1L) < 0L)
                    if (shouldApply) {
                        if (!active) {
                            if (existing.remove(trackId) != null) favSynced++
                        } else if (trackId !in existing) {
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
                            existing[trackId] = track.toFavoriteTrackEntity(remoteTs.takeIf { it > 0L } ?: System.currentTimeMillis())
                            favSynced++
                        }
                        if (remoteTs > (favUpdated[trackId] ?: 0L)) {
                            favUpdated[trackId] = remoteTs
                            favTsChanged = true
                        }
                    }
                }
                if (favSynced > 0) {
                    db.favoriteTracksDao().replaceAll(existing.values.sortedByDescending { it.createdAt })
                    invalidateFavoriteTimestampSnapshots()
                }
            }
            if (favTsChanged) {
                synchronized(prefsLock) {
                    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    writeLongMapLocked(sp, KEY_FAVORITE_UPDATED_AT, favUpdated)
                }
            }
        }

        var playlistsSynced = 0
        remote.optJSONObject("playlists")?.let { remotePlaylists ->
            val deletedPlaylists = readLongMap(context, KEY_DELETED_PLAYLISTS)
            var deletedChanged = false
            val keys = remotePlaylists.keys()
            while (keys.hasNext()) {
                val pid = keys.next()
                val obj = remotePlaylists.optJSONObject(pid) ?: continue
                val remoteUpdated = obj.optLong("updatedAt", 0L)
                val remoteDeleted = obj.optBoolean("deleted", false)
                val localPl = db.playlistDao().playlist(pid)
                val localDeletedAt = deletedPlaylists[pid] ?: -1L
                val localTs = maxOf(localPl?.updatedAt ?: -1L, localDeletedAt)
                val shouldApply = remoteUpdated > localTs || (remoteUpdated == localTs && localPl == null && localDeletedAt < 0L)
                if (!shouldApply) continue

                if (remoteDeleted) {
                    if (localPl != null) {
                        db.playlistDao().deletePlaylist(pid)
                        playlistsSynced++
                    }
                    deletedPlaylists[pid] = maxOf(remoteUpdated, 1L)
                    deletedChanged = true
                    continue
                }

                val name = obj.optString("name").ifBlank { localPl?.name ?: "Playlist" }
                val createdAt = obj.optLong("createdAt", localPl?.createdAt ?: remoteUpdated)
                val arr = obj.optJSONArray("tracks")
                val cover = if (arr != null && arr.length() > 0) {
                    arr.optJSONObject(0)?.optString("artworkUrl").orEmpty().ifBlank { localPl?.coverUrl.orEmpty() }
                } else {
                    localPl?.coverUrl.orEmpty()
                }
                db.playlistDao().upsertPlaylist(
                    PlaylistEntity(
                        id = pid,
                        name = name,
                        coverUrl = cover,
                        createdAt = createdAt,
                        updatedAt = remoteUpdated,
                        coverMode = localPl?.coverMode ?: "AUTO",
                        hidden = localPl?.hidden ?: false
                    )
                )
                if (arr != null) {
                    val existingByTrackId = db.playlistDao().tracksOf(pid).associateBy { it.trackId }
                    val replacementTracks = ArrayList<com.luc4n3x.levyra.data.local.PlaylistTrackEntity>(arr.length())
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val tid = item.optString("id").trim()
                        if (tid.isEmpty()) continue
                        val preserved = existingByTrackId[tid]
                        if (preserved != null) {
                            replacementTracks += preserved.copy(position = replacementTracks.size)
                        } else {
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
                            replacementTracks += track.toPlaylistTrackEntity(pid, replacementTracks.size, remoteUpdated)
                        }
                    }
                    db.playlistDao().replaceTracks(pid, replacementTracks)
                    db.playlistDao().touch(pid, remoteUpdated)
                }
                if (deletedPlaylists.remove(pid) != null) {
                    deletedChanged = true
                }
                playlistsSynced++
            }
            if (deletedChanged) {
                synchronized(prefsLock) {
                    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    writeLongMapLocked(sp, KEY_DELETED_PLAYLISTS, deletedPlaylists)
                }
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
            val followedUpdated = readLongMap(context, KEY_FOLLOWED_ARTIST_UPDATED_AT)
            val existingMap = db.followedArtistsDao().all().associateBy { it.artistKey }
            val rows = mutableListOf<com.luc4n3x.levyra.data.local.FollowedArtistEntity>()
            val removedKeys = mutableListOf<String>()
            var tsChanged = false
            val keys = followed.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = followed.optJSONObject(k) ?: continue
                val artistKey = obj.optString("artistKey").ifBlank { k }
                val remoteTs = obj.optLong("updatedAt", obj.optLong("followedAt", 0L))
                val existing = existingMap[artistKey]
                val localTs = maxOf(existing?.followedAt ?: -1L, followedUpdated[artistKey] ?: -1L)
                val shouldApply = remoteTs > localTs || (remoteTs == localTs && existing == null && (followedUpdated[artistKey] ?: -1L) < 0L)
                if (!shouldApply) continue
                if (obj.has("active") && !obj.optBoolean("active", true)) {
                    removedKeys += artistKey
                } else {
                    rows += com.luc4n3x.levyra.data.local.FollowedArtistEntity(
                        artistKey = artistKey,
                        browseId = obj.optString("browseId"),
                        name = obj.optString("name").ifBlank { k },
                        thumbnailUrl = obj.optString("thumbnailUrl"),
                        followedAt = obj.optLong("followedAt", remoteTs.takeIf { it > 0L } ?: System.currentTimeMillis())
                    )
                }
                if (remoteTs > (followedUpdated[artistKey] ?: 0L)) {
                    followedUpdated[artistKey] = remoteTs
                    tsChanged = true
                }
            }
            if (rows.isNotEmpty()) db.followedArtistsDao().upsertAll(rows)
            removedKeys.forEach { runCatching { db.followedArtistsDao().delete(it) } }
            if (tsChanged) {
                synchronized(prefsLock) {
                    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    writeLongMapLocked(sp, KEY_FOLLOWED_ARTIST_UPDATED_AT, followedUpdated)
                }
            }
        }

        remote.optJSONObject("excludedArtists")?.let { excluded ->
            val excludedUpdated = readLongMap(context, KEY_EXCLUDED_ARTIST_UPDATED_AT)
            val existingMap = db.excludedArtistsDao().all().associateBy { it.artistKey }
            val rows = mutableListOf<com.luc4n3x.levyra.data.local.ExcludedArtistEntity>()
            val removedKeys = mutableListOf<String>()
            var tsChanged = false
            val keys = excluded.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = excluded.optJSONObject(k) ?: continue
                val artistKey = obj.optString("artistKey").ifBlank { k }
                val remoteTs = obj.optLong("updatedAt", obj.optLong("excludedAt", 0L))
                val existing = existingMap[artistKey]
                val localTs = maxOf(existing?.excludedAt ?: -1L, excludedUpdated[artistKey] ?: -1L)
                val shouldApply = remoteTs > localTs || (remoteTs == localTs && existing == null && (excludedUpdated[artistKey] ?: -1L) < 0L)
                if (!shouldApply) continue
                if (obj.has("active") && !obj.optBoolean("active", true)) {
                    removedKeys += artistKey
                } else {
                    rows += com.luc4n3x.levyra.data.local.ExcludedArtistEntity(
                        artistKey = artistKey,
                        browseId = obj.optString("browseId"),
                        name = obj.optString("name").ifBlank { k },
                        excludedAt = obj.optLong("excludedAt", remoteTs.takeIf { it > 0L } ?: System.currentTimeMillis())
                    )
                }
                if (remoteTs > (excludedUpdated[artistKey] ?: 0L)) {
                    excludedUpdated[artistKey] = remoteTs
                    tsChanged = true
                }
            }
            if (rows.isNotEmpty()) db.excludedArtistsDao().upsertAll(rows)
            removedKeys.forEach { runCatching { db.excludedArtistsDao().delete(it) } }
            if (tsChanged) {
                synchronized(prefsLock) {
                    val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    writeLongMapLocked(sp, KEY_EXCLUDED_ARTIST_UPDATED_AT, excludedUpdated)
                }
            }
        }

        return "Synced $playCountUpdates plays, $eventsSynced events, ${remoteRatingEntries.size} ratings, $favSynced favorites, $playlistsSynced playlists"
    }
}
