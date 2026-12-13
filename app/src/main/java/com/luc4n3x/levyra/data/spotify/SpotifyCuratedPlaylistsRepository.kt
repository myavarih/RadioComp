package com.luc4n3x.levyra.data.spotify

import android.content.Context
import com.luc4n3x.levyra.data.LocalTasteProfileStore
import com.luc4n3x.levyra.data.network.LevyraHttpClientFactory
import com.luc4n3x.levyra.data.runCatchingPreservingCancellation
import com.luc4n3x.levyra.domain.ArtistHit
import com.luc4n3x.levyra.domain.PlaylistHit
import com.luc4n3x.levyra.domain.Track
import com.luc4n3x.levyra.domain.YoutubeMusicHomeItem
import com.luc4n3x.levyra.domain.YoutubeMusicHomeItemKind
import com.luc4n3x.levyra.domain.YoutubeMusicHomeShelf
import com.luc4n3x.levyra.domain.YoutubeMusicHomeShelfStyle
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

internal data class SpotifyCuratedEntry(
    val id: String,
    val fallbackTitle: String,
    val subtitle: String,
    val tags: Set<String>
)

internal data class SpotifyCuratedPlaylist(
    val id: String,
    val title: String,
    val owner: String,
    val coverUrl: String,
    val tracks: List<Track>,
    val savedAtMs: Long
) {
    fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - savedAtMs in 0L until CACHE_TTL_MS

    companion object {
        const val CACHE_TTL_MS = 12L * 60L * 60L * 1000L
    }
}

internal class SpotifyCuratedPlaylistsRepository private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val client: OkHttpClient by lazy {
        LevyraHttpClientFactory.general(appContext)
            .newBuilder()
            .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }
    private val cacheDir: File by lazy { File(appContext.cacheDir, CACHE_DIR) }
    private val memory = ConcurrentHashMap<String, SpotifyCuratedPlaylist>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val fetchGate = Semaphore(4)

    fun rankedCatalog(): List<SpotifyCuratedEntry> {
        val taste = LocalTasteProfileStore.current()
        if (taste.isEmpty) return CATALOG
        val genreWeights = taste.genreWeights
        val decadeWeights = taste.decadeWeights
        return CATALOG.sortedByDescending { entry ->
            var score = 0f
            entry.tags.forEach { tag ->
                score += genreWeights[tag] ?: 0f
                if (tag.endsWith("s") && tag.length == 5) {
                    score += (decadeWeights[tag] ?: 0f) * 0.6f
                }
            }
            score
        }
    }

    suspend fun curatedShelves(limit: Int = 18): List<YoutubeMusicHomeShelf> = withContext(Dispatchers.IO) {
        val entries = rankedCatalog().take(limit)
        val loaded = coroutineScope {
            entries.map { entry ->
                async {
                    val fetched = playlist(entry.id)
                    val title = fetched?.title?.takeIf(String::isNotBlank) ?: entry.fallbackTitle
                    val cover = fetched?.coverUrl.orEmpty()
                    if (cover.isBlank()) return@async null
                    val playlistId = "$PLAYLIST_ID_PREFIX${entry.id}"
                    YoutubeMusicHomeItem(
                        key = "spotify-curated-${entry.id}",
                        kind = YoutubeMusicHomeItemKind.Playlist,
                        title = title,
                        subtitle = entry.subtitle,
                        thumbnailUrl = cover,
                        playlist = PlaylistHit(
                            title = title,
                            author = fetched?.owner?.ifBlank { "Spotify" } ?: "Spotify",
                            thumbnailUrl = cover,
                            playlistId = playlistId
                        )
                    )
                }
            }.awaitAll().filterNotNull()
        }
        if (loaded.isEmpty()) return@withContext emptyList()
        listOf(
            YoutubeMusicHomeShelf(
                key = "spotify-curated",
                title = "Spotify Curated",
                strapline = "Spotify",
                thumbnailUrl = loaded.first().thumbnailUrl,
                style = YoutubeMusicHomeShelfStyle.Cards,
                items = loaded
            )
        )
    }

    suspend fun topHits(country: String, limit: Int = 50): List<Track> = withContext(Dispatchers.IO) {
        val normalized = country.trim().lowercase(Locale.ROOT)
        val playlistId = COUNTRY_HITS_PLAYLISTS[normalized] ?: TODAYS_TOP_HITS_ID
        val loaded = playlist(playlistId) ?: if (playlistId != TODAYS_TOP_HITS_ID) playlist(TODAYS_TOP_HITS_ID) else null
        loaded?.tracks.orEmpty().take(limit.coerceIn(1, 100))
    }

    suspend fun genreChartTracks(zoneId: String, limit: Int = 50): List<Track> = withContext(Dispatchers.IO) {
        val playlistId = playlistIdForGenre(zoneId) ?: return@withContext emptyList()
        playlist(playlistId)?.tracks.orEmpty().take(limit.coerceIn(1, 100))
    }

    suspend fun trendingArtists(limit: Int = 16): List<ArtistHit> = withContext(Dispatchers.IO) {
        val playlists = coroutineScope {
            TRENDING_ARTIST_PLAYLIST_IDS.map { id ->
                async { runCatchingPreservingCancellation { playlist(id) }.getOrNull() }
            }.awaitAll().filterNotNull()
        }
        if (playlists.isEmpty()) return@withContext emptyList()

        // Score artists by how prominently and frequently they appear across Spotify's top playlists
        val scores = LinkedHashMap<String, Pair<String, Int>>()
        playlists.forEachIndexed { playlistIdx, pl ->
            val playlistWeight = if (playlistIdx == 0) 3 else 1
            pl.tracks.forEachIndexed { trackIdx, track ->
                val primary = track.artist
                    .split(",", "&", " feat.", " ft.", " x ")
                    .firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (primary.length < 2) return@forEachIndexed
                val key = primary.lowercase(Locale.ROOT)
                if (key in GENERIC_ARTIST_KEYS) return@forEachIndexed
                val rankScore = (100 - trackIdx).coerceAtLeast(10) * playlistWeight
                val existing = scores[key]
                scores[key] = (existing?.first ?: primary) to ((existing?.second ?: 0) + rankScore)
            }
        }

        scores.values
            .sortedByDescending { it.second }
            .take(limit)
            .map { (name, _) ->
                ArtistHit(
                    name = name,
                    browseId = "",
                    thumbnailUrl = "",
                    subscribers = "Spotify",
                    accentStart = 0xFF1DB954.toInt(),
                    accentEnd = 0xFF121212.toInt(),
                    audienceIsSubscribers = false,
                    officialArtwork = false
                )
            }
    }

    suspend fun playlist(spotifyId: String): SpotifyCuratedPlaylist? = withContext(Dispatchers.IO) {
        val cleanId = parsePlaylistId(spotifyId) ?: return@withContext null
        locks.getOrPut(cleanId) { Mutex() }.withLock {
            val cached = readCache(cleanId)
            if (cached?.isFresh() == true) return@withLock cached
            val fetched = try {
                fetchGate.withPermit { fetchFromEmbed(cleanId) }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Throwable) {
                Timber.w(e, "Spotify curated playlist fetch failed for %s", cleanId)
                null
            }
            if (fetched == null || fetched.tracks.isEmpty()) return@withLock cached
            writeCache(cleanId, fetched)
            fetched
        }
    }

    private fun fetchFromEmbed(id: String): SpotifyCuratedPlaylist? {
        val request = Request.Builder()
            .url("https://open.spotify.com/embed/playlist/$id")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        val html = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string().orEmpty()
        }
        val match = NEXT_DATA_REGEX.find(html) ?: return null
        val root = JSONObject(match.groupValues[1])
        val entity = root.optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity")
            ?: return null

        val title = entity.optString("name").ifBlank { entity.optString("title") }.trim()
        val owner = entity.optString("subtitle").trim().ifBlank { "Spotify" }
        val coverUrl = extractCoverUrl(entity)
        val trackArray = entity.optJSONArray("trackList") ?: JSONArray()
        val tracks = ArrayList<Track>(trackArray.length())
        for (i in 0 until trackArray.length()) {
            val item = trackArray.optJSONObject(i) ?: continue
            val trackTitle = item.optString("title").replace('\u00A0', ' ').trim()
            val artist = item.optString("subtitle").replace('\u00A0', ' ').trim()
            if (trackTitle.isBlank() || artist.isBlank()) continue
            val durationMs = item.optLong("duration", 0L).coerceAtLeast(0L)
            val explicit = item.optBoolean("isExplicit", false)
            val uri = item.optString("uri").trim()
            val stableId = buildStableTrackId(uri, trackTitle, artist)
            val seed = stableId.hashCode() and Int.MAX_VALUE
            tracks += Track(
                id = stableId,
                title = trackTitle,
                artist = artist,
                album = title,
                durationMs = durationMs,
                streamUrl = "",
                videoUrl = "",
                thumbnailUrl = coverUrl,
                largeThumbnailUrl = coverUrl,
                source = SPOTIFY_CURATED_SOURCE,
                moodTags = setOf("spotify", "chart"),
                energy = 65,
                vocal = 60,
                replayScore = 82,
                cacheScore = 70,
                accentStart = 0xFF1DB954.toInt(),
                accentEnd = 0xFF000000.toInt() or (seed and 0x3F3F3F),
                explicit = explicit
            )
        }
        if (tracks.isEmpty()) return null
        return SpotifyCuratedPlaylist(
            id = id,
            title = title,
            owner = owner,
            coverUrl = coverUrl,
            tracks = tracks,
            savedAtMs = System.currentTimeMillis()
        )
    }

    private fun extractCoverUrl(entity: JSONObject): String {
        val visualImages = entity.optJSONObject("visualIdentity")?.optJSONArray("image")
        if (visualImages != null && visualImages.length() > 0) {
            var bestUrl = ""
            var bestWidth = -1
            for (i in 0 until visualImages.length()) {
                val img = visualImages.optJSONObject(i) ?: continue
                val url = img.optString("url").trim()
                val w = img.optInt("maxWidth", 0)
                if (url.isNotBlank() && w >= bestWidth) {
                    bestWidth = w
                    bestUrl = url
                }
            }
            if (bestUrl.isNotBlank()) return bestUrl
        }
        val sources = entity.optJSONObject("coverArt")?.optJSONArray("sources")
        if (sources != null && sources.length() > 0) {
            return sources.optJSONObject(0)?.optString("url").orEmpty().trim()
        }
        return ""
    }

    private fun readCache(id: String): SpotifyCuratedPlaylist? {
        memory[id]?.let { return it }
        val file = File(cacheDir, "$id.json")
        if (!file.isFile || file.length() > MAX_CACHE_BYTES) return null
        return runCatching { decode(file.readText()) }.getOrNull()?.also { memory[id] = it }
    }

    private fun writeCache(id: String, playlist: SpotifyCuratedPlaylist) {
        memory[id] = playlist
        runCatching {
            cacheDir.mkdirs()
            val target = File(cacheDir, "$id.json")
            val tmp = File(cacheDir, "$id.json.tmp")
            tmp.writeText(encode(playlist))
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
        }.onFailure { Timber.w(it, "Spotify curated cache write failed for %s", id) }
    }

    private fun encode(playlist: SpotifyCuratedPlaylist): String {
        val arr = JSONArray()
        playlist.tracks.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("album", t.album)
                    .put("durationMs", t.durationMs)
                    .put("cover", t.thumbnailUrl)
                    .put("explicit", t.explicit)
            )
        }
        return JSONObject()
            .put("id", playlist.id)
            .put("title", playlist.title)
            .put("owner", playlist.owner)
            .put("coverUrl", playlist.coverUrl)
            .put("savedAtMs", playlist.savedAtMs)
            .put("tracks", arr)
            .toString()
    }

    private fun decode(raw: String): SpotifyCuratedPlaylist? {
        val obj = JSONObject(raw)
        val id = obj.optString("id").ifBlank { return null }
        val title = obj.optString("title")
        val owner = obj.optString("owner").ifBlank { "Spotify" }
        val coverUrl = obj.optString("coverUrl")
        val savedAtMs = obj.optLong("savedAtMs", 0L)
        val arr = obj.optJSONArray("tracks") ?: return null
        val tracks = ArrayList<Track>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val tId = item.optString("id").ifBlank { continue }
            val tTitle = item.optString("title").ifBlank { continue }
            val tArtist = item.optString("artist").ifBlank { continue }
            val cover = item.optString("cover").ifBlank { coverUrl }
            tracks += Track(
                id = tId,
                title = tTitle,
                artist = tArtist,
                album = item.optString("album").ifBlank { title },
                durationMs = item.optLong("durationMs", 0L),
                streamUrl = "",
                videoUrl = "",
                thumbnailUrl = cover,
                largeThumbnailUrl = cover,
                source = SPOTIFY_CURATED_SOURCE,
                moodTags = setOf("spotify", "chart"),
                energy = 65,
                vocal = 60,
                replayScore = 82,
                cacheScore = 70,
                accentStart = 0xFF1DB954.toInt(),
                accentEnd = 0xFF121212.toInt(),
                explicit = item.optBoolean("explicit", false)
            )
        }
        return SpotifyCuratedPlaylist(id, title, owner, coverUrl, tracks, savedAtMs)
    }

    companion object {
        const val PLAYLIST_ID_PREFIX = "spotify:playlist:"
        const val SPOTIFY_CURATED_SOURCE = "Spotify"
        private const val CACHE_DIR = "spotify-curated"
        private const val CALL_TIMEOUT_S = 20L
        private const val MAX_CACHE_BYTES = 512L * 1024L
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val TODAYS_TOP_HITS_ID = "37i9dQZF1DXcBWIGoYBM5M"

        private val NEXT_DATA_REGEX = Regex(
            """<script\s+id="__NEXT_DATA__"\s+type="application/json">(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        private val SPOTIFY_ID_REGEX = Regex("^[A-Za-z0-9]{22}$")
        private val GENERIC_ARTIST_KEYS = setOf("various artists", "various", "unknown", "unknown artist", "spotify")

        private val TRENDING_ARTIST_PLAYLIST_IDS = listOf(
            "37i9dQZF1DXcBWIGoYBM5M", // Today's Top Hits
            "37i9dQZF1DX0XUsuxWHRQd", // RapCaviar
            "37i9dQZF1DWXRqgorJj26U", // Rock Classics
            "37i9dQZF1DX2Nc3B70tvx0", // Indie's Top 50
            "37i9dQZF1DX4SBhb3fqCJd", // RNB X
            "37i9dQZF1DX4dyzvuaRJ0n"  // mint
        )

        private val COUNTRY_HITS_PLAYLISTS: Map<String, String> = mapOf(
            "us" to "37i9dQZF1DXcBWIGoYBM5M",
            "gb" to "37i9dQZF1DXcBWIGoYBM5M",
            "es" to "37i9dQZF1DX10zKzsJ2jva",
            "mx" to "37i9dQZF1DX10zKzsJ2jva",
            "ar" to "37i9dQZF1DX10zKzsJ2jva",
            "co" to "37i9dQZF1DX10zKzsJ2jva"
        )

        val CATALOG: List<SpotifyCuratedEntry> = listOf(
            SpotifyCuratedEntry("37i9dQZF1DXcBWIGoYBM5M", "Today's Top Hits", "Spotify Editorial", setOf("pop", "hits")),
            SpotifyCuratedEntry("37i9dQZF1DWXRqgorJj26U", "Rock Classics", "Spotify Editorial", setOf("rock", "classic rock", "alternative")),
            SpotifyCuratedEntry("37i9dQZF1DX9GRpeH4CL0S", "Essential Alternative", "Spotify Editorial", setOf("alternative", "alt rock", "rock", "indie")),
            SpotifyCuratedEntry("37i9dQZF1DX2Nc3B70tvx0", "Indie's Top 50", "Spotify Editorial", setOf("indie", "indie rock", "alternative")),
            SpotifyCuratedEntry("37i9dQZF1DX0XUsuxWHRQd", "RapCaviar", "Spotify Editorial", setOf("hip hop", "rap", "trap")),
            SpotifyCuratedEntry("37i9dQZF1DX4WYpdgoIcn6", "Chill Hits", "Spotify Editorial", setOf("chill", "pop", "acoustic")),
            SpotifyCuratedEntry("37i9dQZF1DWZeKCadgRdKQ", "Deep Focus", "Spotify Editorial", setOf("ambient", "focus", "instrumental", "classical")),
            SpotifyCuratedEntry("37i9dQZF1DX4sWSpwq3LiO", "Peaceful Piano", "Spotify Editorial", setOf("piano", "classical", "soundtrack", "instrumental")),
            SpotifyCuratedEntry("37i9dQZF1DWWQRwui0ExPn", "lofi beats", "Spotify Editorial", setOf("lofi", "chill", "instrumental", "electronic")),
            SpotifyCuratedEntry("37i9dQZF1DX2pSTOxoPbx9", "Dark & Stormy", "Spotify Editorial", setOf("moody", "alternative", "indie", "pop")),
            SpotifyCuratedEntry("37i9dQZF1DX1rVvRgjX59F", "90s Rock Anthems", "Spotify Editorial", setOf("rock", "alternative", "grunge", "1990s")),
            SpotifyCuratedEntry("37i9dQZF1DX3oM43CtKnRV", "00s Rock Anthems", "Spotify Editorial", setOf("rock", "alternative", "2000s")),
            SpotifyCuratedEntry("37i9dQZF1DX4o1oenSJRJd", "All Out 2000s", "Spotify Editorial", setOf("pop", "rock", "2000s")),
            SpotifyCuratedEntry("37i9dQZF1DX5Ejj0EkURtP", "All Out 2010s", "Spotify Editorial", setOf("pop", "indie", "2010s")),
            SpotifyCuratedEntry("37i9dQZF1DXbTxeAdrVG2l", "All Out 90s", "Spotify Editorial", setOf("pop", "rock", "1990s")),
            SpotifyCuratedEntry("37i9dQZF1DX4UtSsGT1Sbe", "All Out 80s", "Spotify Editorial", setOf("rock", "pop", "1980s")),
            SpotifyCuratedEntry("37i9dQZF1DWTJ7xPn4vNaz", "All Out 70s", "Spotify Editorial", setOf("classic rock", "rock", "1970s")),
            SpotifyCuratedEntry("37i9dQZF1DXaKIA8E7WcJj", "All Out 60s", "Spotify Editorial", setOf("classic rock", "oldies", "1960s")),
            SpotifyCuratedEntry("37i9dQZF1DX4dyzvuaRJ0n", "mint", "Spotify Editorial", setOf("electronic", "dance", "house", "edm")),
            SpotifyCuratedEntry("37i9dQZF1DX4SBhb3fqCJd", "RNB X", "Spotify Editorial", setOf("rnb", "soul", "r&b")),
            SpotifyCuratedEntry("37i9dQZF1DX76Wlfdnj7AP", "Beast Mode", "Spotify Editorial", setOf("workout", "hip hop", "rock", "electronic")),
            SpotifyCuratedEntry("37i9dQZF1DX3rxVfibe1L0", "Mood Booster", "Spotify Editorial", setOf("pop", "happy", "dance")),
            SpotifyCuratedEntry("37i9dQZF1DX10zKzsJ2jva", "Viva Latino", "Spotify Editorial", setOf("latin", "reggaeton")),
            SpotifyCuratedEntry("37i9dQZF1DX1lVhptIYRda", "Hot Country", "Spotify Editorial", setOf("country", "folk"))
        )

        fun parsePlaylistId(raw: String): String? {
            val trimmed = raw.trim()
            val candidate = if (trimmed.startsWith(PLAYLIST_ID_PREFIX, ignoreCase = true)) {
                trimmed.removePrefix(PLAYLIST_ID_PREFIX)
            } else {
                trimmed
            }
            return candidate.takeIf { SPOTIFY_ID_REGEX.matches(it) }
        }

        fun isSpotifyPlaylistId(raw: String): Boolean =
            raw.trim().startsWith(PLAYLIST_ID_PREFIX, ignoreCase = true) && parsePlaylistId(raw) != null

        fun playlistIdForGenre(zoneId: String): String? = when (zoneId.trim().lowercase(Locale.ROOT)) {
            "pop-global", "new-releases", "local-wave" -> "37i9dQZF1DXcBWIGoYBM5M" // Today's Top Hits
            "rap-drill" -> "37i9dQZF1DX0XUsuxWHRQd"                                // RapCaviar
            "elettronica" -> "37i9dQZF1DX4dyzvuaRJ0n"                              // mint
            "rnb-soul" -> "37i9dQZF1DX4SBhb3fqCJd"                                 // RNB X
            "rock-alt" -> "37i9dQZF1DWXRqgorJj26U"                                 // Rock Classics
            "latino" -> "37i9dQZF1DX10zKzsJ2jva"                                   // Viva Latino
            "lofi-chill" -> "37i9dQZF1DWWQRwui0ExPn"                               // lofi beats
            "chart-indie" -> "37i9dQZF1DX2Nc3B70tvx0"                              // Indie's Top 50
            "chart-metal" -> "37i9dQZF1DX9GRpeH4CL0S"                              // Essential Alternative
            "chart-jazz" -> "37i9dQZF1DX4sWSpwq3LiO"                               // Peaceful Piano
            "chart-kpop", "anime-jpop" -> "37i9dQZF1DX3rxVfibe1L0"                 // Mood Booster
            "afrobeats" -> "37i9dQZF1DX4WYpdgoIcn6"                                // Chill Hits
            else -> null
        }

        private fun buildStableTrackId(uri: String, title: String, artist: String): String {
            val spotifyTrackId = uri.substringAfter("spotify:track:", "").trim()
            if (spotifyTrackId.length == 22) return "sp-$spotifyTrackId"
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$title|$artist".lowercase(Locale.ROOT).toByteArray())
            return "sp-" + digest.take(8).joinToString("") { "%02x".format(it) }
        }

        @Volatile
        private var instance: SpotifyCuratedPlaylistsRepository? = null

        fun get(context: Context): SpotifyCuratedPlaylistsRepository =
            instance ?: synchronized(this) {
                instance ?: SpotifyCuratedPlaylistsRepository(context.applicationContext).also { instance = it }
            }
    }
}
