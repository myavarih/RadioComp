package com.luc4n3x.levyra.data

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import com.luc4n3x.levyra.data.local.LevyraDatabase
import com.luc4n3x.levyra.data.network.LevyraHttpClientFactory
import com.luc4n3x.levyra.domain.SmartOrbitEngine
import com.luc4n3x.levyra.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.net.URLEncoder
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

data class LocalTasteProfile(
    val analyzedKeys: Set<String> = emptySet(),
    val artistWeights: Map<String, Float> = emptyMap(),
    val genreWeights: Map<String, Float> = emptyMap(),
    val decadeWeights: Map<String, Float> = emptyMap(),
    val scriptWeights: Map<String, Float> = emptyMap(),
    val timeBucketArtistWeights: Map<String, Map<String, Float>> = emptyMap(),
    val timeBucketEnergyAvg: Map<String, Float> = emptyMap(),
    val avgBpm: Float = 0f,
    val avgEnergy: Float = 0f,
    val audioSampleCount: Int = 0,
    val discoveredTracks: List<Track> = emptyList(),
    val topArtists: List<String> = emptyList(),
    val topGenres: List<String> = emptyList(),
    val topDecades: List<String> = emptyList(),
    val topScripts: List<String> = emptyList(),
    val totalTracksAnalyzed: Int = 0,
    val lastFullScanAtMs: Long = 0L,
    val lastDiscoverySeedAtMs: Long = 0L
) {
    val isEmpty: Boolean get() = totalTracksAnalyzed == 0 && artistWeights.isEmpty()

    fun bonusScoreFor(track: Track, hourOfDay: Int = currentHour()): Int {
        if (artistWeights.isEmpty() && genreWeights.isEmpty() && scriptWeights.isEmpty()) return 0
        val maxArtistWeight = artistWeights.values.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val maxGenreWeight = genreWeights.values.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val maxScriptWeight = scriptWeights.values.maxOrNull()?.coerceAtLeast(1f) ?: 1f

        var artistBonus = 0
        val trackArtists = splitArtists(track.artist)
        for (artist in trackArtists) {
            val w = artistWeights[artist] ?: continue
            val normalized = (ln(1.0 + w) / ln(1.0 + maxArtistWeight)).coerceIn(0.0, 1.0)
            val score = (18.0 + normalized * 47.0).roundToInt()
            if (score > artistBonus) artistBonus = score
        }

        var genreBonus = 0
        if (genreWeights.isNotEmpty() && track.moodTags.isNotEmpty()) {
            for (tag in track.moodTags) {
                val key = normalizeToken(tag)
                val w = genreWeights[key] ?: continue
                val normalized = (ln(1.0 + w) / ln(1.0 + maxGenreWeight)).coerceIn(0.0, 1.0)
                val score = (8.0 + normalized * 17.0).roundToInt()
                if (score > genreBonus) genreBonus = score
            }
        }

        // Script / language affinity (+18 max)
        var scriptBonus = 0
        if (scriptWeights.isNotEmpty()) {
            val script = detectScript("${track.title} ${track.artist}")
            val w = scriptWeights[script] ?: 0f
            if (w > 0f) {
                val normalized = (ln(1.0 + w) / ln(1.0 + maxScriptWeight)).coerceIn(0.0, 1.0)
                scriptBonus = (normalized * 18.0).roundToInt()
            }
        }

        // Real acoustic energy affinity (+20 max)
        var energyBonus = 0
        val bucket = timeBucketForHour(hourOfDay)
        val targetEnergy = timeBucketEnergyAvg[bucket]?.takeIf { it > 0f } ?: avgEnergy
        if (targetEnergy > 0f && track.energy > 0) {
            val diff = abs(track.energy.toFloat() - targetEnergy)
            energyBonus = ((1f - (diff / 60f)).coerceIn(0f, 1f) * 20f).roundToInt()
        }

        // Time-of-day artist affinity (+22 max)
        var timeBonus = 0
        val bucketArtists = timeBucketArtistWeights[bucket]
        if (!bucketArtists.isNullOrEmpty()) {
            val maxBucket = bucketArtists.values.maxOrNull()?.coerceAtLeast(1f) ?: 1f
            for (artist in trackArtists) {
                val w = bucketArtists[artist] ?: continue
                val normalized = (ln(1.0 + w) / ln(1.0 + maxBucket)).coerceIn(0.0, 1.0)
                val score = (normalized * 22.0).roundToInt()
                if (score > timeBonus) timeBonus = score
            }
        }

        val ratingBonus = TrackRatingsStore.ratingBonusFor(track)
        return (artistBonus + genreBonus + scriptBonus + energyBonus + timeBonus + ratingBonus).coerceIn(-30, 160)
    }

    companion object {
        val Empty = LocalTasteProfile()

        internal fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

        internal fun timeBucketForHour(hour: Int): String = when (hour) {
            in 5..11 -> "morning"
            in 12..17 -> "afternoon"
            in 18..22 -> "evening"
            else -> "night"
        }

        internal fun decadeLabel(year: Int): String =
            if (year in 1940..2035) "${(year / 10) * 10}s" else ""

        internal fun detectScript(text: String): String {
            var persianArabic = 0
            var persianSpecific = 0
            var cjk = 0
            var cyrillic = 0
            var latin = 0
            for (ch in text) {
                when (ch.code) {
                    0x067E, 0x0686, 0x0698, 0x06AF, 0x06A9, 0x06CC -> {
                        persianSpecific++
                        persianArabic++
                    }
                    in 0x0600..0x06FF -> persianArabic++
                    in 0x3040..0x30FF, in 0x4E00..0x9FFF, in 0xAC00..0xD7AF -> cjk++
                    in 0x0400..0x04FF -> cyrillic++
                    in 0x0041..0x005A, in 0x0061..0x007A -> latin++
                }
            }
            return when {
                persianSpecific > 0 -> "persian"
                persianArabic > latin && persianArabic > 2 -> "arabic"
                cjk > latin && cjk > 1 -> "cjk"
                cyrillic > latin && cyrillic > 2 -> "cyrillic"
                else -> "latin"
            }
        }

        internal fun normalizeToken(raw: String): String =
            raw.trim().lowercase().replace(Regex("\\s+"), " ")

        internal fun splitArtists(raw: String): List<String> {
            val cleaned = raw.trim()
            if (cleaned.isBlank() || cleaned.equals("<unknown>", ignoreCase = true) || cleaned.equals("unknown artist", ignoreCase = true)) {
                return emptyList()
            }
            return cleaned
                .split(Regex("\\s*(?:,|&|;|/|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bx\\b)\\s*", RegexOption.IGNORE_CASE))
                .map(::normalizeToken)
                .filter { it.length >= 2 && it != "various artists" && it != "unknown" }
                .distinct()
        }
    }
}

/**
 * Smart Phone Taste Engine powering Your Orbit & Your Sound Today:
 * 1. One big initial analysis across Local Library + Downloads + MediaStore
 *    (artists, genres, release decades, scripts/languages) + Deezer acoustic sampling (BPM & energy).
 * 2. Proactive Deezer related-artist discovery seeding for Your Orbit.
 * 3. Fast incremental updates on every new download + time-of-day listening buckets.
 */
object LocalTasteProfileStore {
    private const val FILE_NAME = "levyra_local_taste_profile.json"
    private const val FORMAT_VERSION = 2
    private const val DISCOVERY_REFRESH_MS = 24L * 60L * 60L * 1000L

    private val lock = Any()
    private val _profile = MutableStateFlow(LocalTasteProfile.Empty)
    val profileFlow: StateFlow<LocalTasteProfile> = _profile.asStateFlow()

    @Volatile
    private var loadedFromDisk = false

    fun current(): LocalTasteProfile = _profile.value

    fun bonusScoresFor(tracks: List<Track>): Map<String, Int> {
        val profile = _profile.value
        if (profile.isEmpty) return emptyMap()
        val hour = LocalTasteProfile.currentHour()
        val out = HashMap<String, Int>(tracks.size)
        for (track in tracks) {
            val bonus = profile.bonusScoreFor(track, hour)
            if (bonus > 0) {
                out[SmartOrbitEngine.trackKey(track)] = bonus
            }
        }
        return out
    }

    fun loadSync(context: Context): LocalTasteProfile {
        if (loadedFromDisk) return _profile.value
        synchronized(lock) {
            if (loadedFromDisk) return _profile.value
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            val parsed = if (file.isFile) {
                runCatching { decode(file.readText()) }
                    .onFailure { Timber.w(it, "LocalTasteProfile restore failed") }
                    .getOrDefault(LocalTasteProfile.Empty)
            } else {
                LocalTasteProfile.Empty
            }
            loadedFromDisk = true
            _profile.value = parsed
            return parsed
        }
    }

    /**
     * Runs one full analysis of all audio on the phone if not yet performed (or if [force] is true),
     * samples acoustic BPM/energy via Deezer, and seeds related-artist discoveries for Your Orbit.
     */
    suspend fun runInitialFullAnalysisIfNeeded(
        context: Context,
        force: Boolean = false
    ): LocalTasteProfile = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val existing = loadSync(appCtx)
        val now = System.currentTimeMillis()
        if (!force && existing.lastFullScanAtMs > 0L) {
            if (existing.topArtists.isNotEmpty() &&
                (existing.discoveredTracks.isEmpty() || now - existing.lastDiscoverySeedAtMs > DISCOVERY_REFRESH_MS)
            ) {
                val seeded = seedDiscoveriesFromDeezer(existing)
                if (seeded != existing) persist(appCtx, seeded)
                return@withContext seeded
            }
            return@withContext existing
        }

        val analyzedKeys = HashSet<String>()
        val artistWeights = HashMap<String, Float>()
        val genreWeights = HashMap<String, Float>()
        val decadeWeights = HashMap<String, Float>()
        val scriptWeights = HashMap<String, Float>()
        val sampleSongs = ArrayList<Pair<String, String>>()

        fun addSong(title: String, artist: String, genre: String, year: Int, weight: Float) {
            val normTitle = LocalTasteProfile.normalizeToken(title)
            val artists = LocalTasteProfile.splitArtists(artist)
            if (artists.isEmpty()) return
            val key = "${artists.first()}|$normTitle"
            if (!analyzedKeys.add(key)) return

            artists.forEachIndexed { idx, name ->
                val share = if (idx == 0) weight else weight * 0.6f
                artistWeights[name] = (artistWeights[name] ?: 0f) + share
            }
            val normGenre = LocalTasteProfile.normalizeToken(genre)
            if (normGenre.length >= 2 && normGenre != "unknown" && normGenre != "<unknown>") {
                genreWeights[normGenre] = (genreWeights[normGenre] ?: 0f) + weight
            }
            val decade = LocalTasteProfile.decadeLabel(year)
            if (decade.isNotEmpty()) {
                decadeWeights[decade] = (decadeWeights[decade] ?: 0f) + weight
            }
            val script = LocalTasteProfile.detectScript("$title $artist")
            scriptWeights[script] = (scriptWeights[script] ?: 0f) + weight

            if (title.isNotBlank() && sampleSongs.size < 40) {
                sampleSongs += title to artists.first()
            }
        }

        val db = LevyraDatabase.get(appCtx)
        runCatching {
            db.localMediaDao().all().forEach { item ->
                val effectiveArtist = item.artist.ifBlank { item.albumArtist }
                addSong(item.title, effectiveArtist, item.genre, item.year, weight = 1.0f)
            }
        }.onFailure { Timber.w(it, "LocalTasteProfile localMedia scan warning") }

        runCatching {
            db.downloadedTracksDao().all().forEach { dl ->
                addSong(dl.title, dl.artist, "", 0, weight = 1.5f)
            }
        }.onFailure { Timber.w(it, "LocalTasteProfile downloads scan warning") }

        runCatching {
            scanMediaStore(appCtx) { title, artist, genre, year ->
                addSong(title, artist, genre, year, weight = 1.0f)
            }
        }.onFailure { Timber.d(it, "LocalTasteProfile MediaStore scan skipped") }

        // Acoustic BPM / energy + release year sampling via Deezer (bounded to 8 diverse songs)
        var bpmSum = 0f
        var energySum = 0f
        var sampleCount = 0
        sampleSongs.distinctBy { it.second }.take(8).forEach { (title, artist) ->
            val acoustic = fetchDeezerAcousticSample(title, artist) ?: return@forEach
            if (acoustic.bpm > 40f) bpmSum += acoustic.bpm
            if (acoustic.energy > 0f) {
                energySum += acoustic.energy
                sampleCount++
            }
            val dec = LocalTasteProfile.decadeLabel(acoustic.year)
            if (dec.isNotEmpty()) {
                decadeWeights[dec] = (decadeWeights[dec] ?: 0f) + 1.0f
            }
        }

        val baseProfile = buildProfile(
            analyzedKeys = analyzedKeys,
            artistWeights = artistWeights,
            genreWeights = genreWeights,
            decadeWeights = decadeWeights,
            scriptWeights = scriptWeights,
            timeBucketArtistWeights = existing.timeBucketArtistWeights,
            timeBucketEnergyAvg = existing.timeBucketEnergyAvg,
            avgBpm = if (sampleCount > 0 && bpmSum > 0f) bpmSum / sampleCount else existing.avgBpm,
            avgEnergy = if (sampleCount > 0) energySum / sampleCount else existing.avgEnergy,
            audioSampleCount = sampleCount.coerceAtLeast(existing.audioSampleCount),
            discoveredTracks = existing.discoveredTracks,
            lastFullScanAtMs = now,
            lastDiscoverySeedAtMs = existing.lastDiscoverySeedAtMs
        )
        persist(appCtx, baseProfile)

        // Seed fresh related-artist discoveries from Deezer for Your Orbit
        val withDiscoveries = seedDiscoveriesFromDeezer(baseProfile)
        if (withDiscoveries != baseProfile) {
            persist(appCtx, withDiscoveries)
        }
        Timber.i(
            "LocalTasteProfile smart scan complete: %d songs, avgBpm=%.0f, avgEnergy=%.0f, %d discoveries",
            withDiscoveries.totalTracksAnalyzed,
            withDiscoveries.avgBpm,
            withDiscoveries.avgEnergy,
            withDiscoveries.discoveredTracks.size
        )
        withDiscoveries
    }

    /**
     * Fast incremental update whenever a new track is downloaded.
     */
    suspend fun ingestIncremental(
        context: Context,
        title: String,
        artist: String,
        genre: String = "",
        year: Int = 0,
        weight: Float = 1.5f
    ): LocalTasteProfile = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val current = loadSync(appCtx)
        val artists = LocalTasteProfile.splitArtists(artist)
        if (artists.isEmpty()) return@withContext current

        val key = "${artists.first()}|${LocalTasteProfile.normalizeToken(title)}"
        if (key in current.analyzedKeys) return@withContext current

        val updatedKeys = HashSet(current.analyzedKeys).apply { add(key) }
        val updatedArtists = HashMap(current.artistWeights)
        artists.forEachIndexed { idx, name ->
            val share = if (idx == 0) weight else weight * 0.6f
            updatedArtists[name] = (updatedArtists[name] ?: 0f) + share
        }
        val updatedGenres = HashMap(current.genreWeights)
        val normGenre = LocalTasteProfile.normalizeToken(genre)
        if (normGenre.length >= 2 && normGenre != "unknown") {
            updatedGenres[normGenre] = (updatedGenres[normGenre] ?: 0f) + weight
        }
        val updatedDecades = HashMap(current.decadeWeights)
        val dec = LocalTasteProfile.decadeLabel(year)
        if (dec.isNotEmpty()) updatedDecades[dec] = (updatedDecades[dec] ?: 0f) + weight

        val updatedScripts = HashMap(current.scriptWeights)
        val script = LocalTasteProfile.detectScript("$title $artist")
        updatedScripts[script] = (updatedScripts[script] ?: 0f) + weight

        // Optional lightweight Deezer acoustic sample for the newly downloaded track
        val acoustic = fetchDeezerAcousticSample(title, artists.first())
        val newSampleCount = if (acoustic != null && acoustic.energy > 0f) current.audioSampleCount + 1 else current.audioSampleCount
        val newAvgBpm = if (acoustic != null && acoustic.bpm > 40f) {
            if (current.avgBpm > 0f) (current.avgBpm * 0.85f + acoustic.bpm * 0.15f) else acoustic.bpm
        } else current.avgBpm
        val newAvgEnergy = if (acoustic != null && acoustic.energy > 0f) {
            if (current.avgEnergy > 0f) (current.avgEnergy * 0.85f + acoustic.energy * 0.15f) else acoustic.energy
        } else current.avgEnergy
        if (acoustic != null) {
            val aDec = LocalTasteProfile.decadeLabel(acoustic.year)
            if (aDec.isNotEmpty()) updatedDecades[aDec] = (updatedDecades[aDec] ?: 0f) + 1.0f
        }

        // Update current time-of-day bucket
        val bucket = LocalTasteProfile.timeBucketForHour(LocalTasteProfile.currentHour())
        val updatedTimeArtists = current.timeBucketArtistWeights.mapValues { HashMap(it.value) }.toMutableMap()
        val bucketMap = updatedTimeArtists.getOrPut(bucket) { HashMap() }
        artists.forEach { a -> bucketMap[a] = (bucketMap[a] ?: 0f) + weight }

        val updatedTimeEnergy = HashMap(current.timeBucketEnergyAvg)
        if (acoustic != null && acoustic.energy > 0f) {
            val prev = updatedTimeEnergy[bucket] ?: 0f
            updatedTimeEnergy[bucket] = if (prev > 0f) prev * 0.8f + acoustic.energy * 0.2f else acoustic.energy
        }

        val updated = buildProfile(
            analyzedKeys = updatedKeys,
            artistWeights = updatedArtists,
            genreWeights = updatedGenres,
            decadeWeights = updatedDecades,
            scriptWeights = updatedScripts,
            timeBucketArtistWeights = updatedTimeArtists,
            timeBucketEnergyAvg = updatedTimeEnergy,
            avgBpm = newAvgBpm,
            avgEnergy = newAvgEnergy,
            audioSampleCount = newSampleCount,
            discoveredTracks = current.discoveredTracks,
            lastFullScanAtMs = current.lastFullScanAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
            lastDiscoverySeedAtMs = current.lastDiscoverySeedAtMs
        )
        persist(appCtx, updated)
        updated
    }

    /**
     * Records a live listening event into the current time-of-day taste bucket.
     */
    suspend fun recordListenForTimeBucket(context: Context, track: Track) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val current = loadSync(appCtx)
        val artists = LocalTasteProfile.splitArtists(track.artist)
        if (artists.isEmpty()) return@withContext

        val bucket = LocalTasteProfile.timeBucketForHour(LocalTasteProfile.currentHour())
        val updatedTimeArtists = current.timeBucketArtistWeights.mapValues { HashMap(it.value) }.toMutableMap()
        val bucketMap = updatedTimeArtists.getOrPut(bucket) { HashMap() }
        artists.forEach { a -> bucketMap[a] = (bucketMap[a] ?: 0f) + 1.0f }

        val updatedTimeEnergy = HashMap(current.timeBucketEnergyAvg)
        if (track.energy > 0) {
            val prev = updatedTimeEnergy[bucket] ?: 0f
            updatedTimeEnergy[bucket] = if (prev > 0f) prev * 0.85f + track.energy * 0.15f else track.energy.toFloat()
        }

        val updated = current.copy(
            timeBucketArtistWeights = updatedTimeArtists,
            timeBucketEnergyAvg = updatedTimeEnergy
        )
        persist(appCtx, updated)
    }

    private data class DeezerAcoustic(val bpm: Float, val energy: Float, val year: Int)

    private fun fetchDeezerAcousticSample(title: String, artist: String): DeezerAcoustic? = runCatching {
        val client = LevyraHttpClientFactory.externalIntegrations()
        val query = URLEncoder.encode("$title $artist".trim(), "UTF-8")
        val searchReq = Request.Builder().url("https://api.deezer.com/search/track?q=$query&limit=1").get().build()
        val id = client.newCall(searchReq).execute().use { resp ->
            if (!resp.isSuccessful) return@use 0L
            val arr = JSONObject(resp.body.string()).optJSONArray("data") ?: return@use 0L
            arr.optJSONObject(0)?.optLong("id", 0L) ?: 0L
        }
        if (id <= 0L) return@runCatching null
        val detailReq = Request.Builder().url("https://api.deezer.com/track/$id").get().build()
        client.newCall(detailReq).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val obj = JSONObject(resp.body.string())
            val bpm = obj.optDouble("bpm", 0.0).toFloat()
            // Deezer gain is typically -14 dB (very loud/high energy) to -2 dB (quiet/chill)
            val gain = obj.optDouble("gain", -8.0).toFloat()
            val energyFromGain = (((-gain) - 2f) / 12f * 100f).coerceIn(15f, 95f)
            val energyFromBpm = if (bpm > 40f) ((bpm - 60f) / 100f * 100f).coerceIn(15f, 95f) else energyFromGain
            val energy = (energyFromGain * 0.6f + energyFromBpm * 0.4f)
            val year = obj.optString("release_date").take(4).toIntOrNull() ?: 0
            DeezerAcoustic(bpm = bpm, energy = energy, year = year)
        }
    }.getOrNull()

    private fun seedDiscoveriesFromDeezer(profile: LocalTasteProfile): LocalTasteProfile {
        if (profile.topArtists.isEmpty()) return profile
        val client = LevyraHttpClientFactory.externalIntegrations()
        val discovered = ArrayList<Track>()
        val seenKeys = HashSet(profile.analyzedKeys)

        for (artistName in profile.topArtists.take(8)) {
            if (discovered.size >= 24) break
            runCatching {
                val q = URLEncoder.encode(artistName, "UTF-8")
                val searchReq = Request.Builder().url("https://api.deezer.com/search/artist?q=$q&limit=1").get().build()
                val artistId = client.newCall(searchReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use 0L
                    JSONObject(resp.body.string()).optJSONArray("data")?.optJSONObject(0)?.optLong("id", 0L) ?: 0L
                }
                if (artistId <= 0L) return@runCatching

                val relReq = Request.Builder().url("https://api.deezer.com/artist/$artistId/related?limit=3").get().build()
                val relatedArtistIds = client.newCall(relReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList<Long>()
                    val data = JSONObject(resp.body.string()).optJSONArray("data") ?: return@use emptyList<Long>()
                    (0 until data.length()).mapNotNull { i -> data.optJSONObject(i)?.optLong("id", 0L)?.takeIf { it > 0L } }
                }

                for (relId in relatedArtistIds) {
                    if (discovered.size >= 20) break
                    val topReq = Request.Builder().url("https://api.deezer.com/artist/$relId/top?limit=2").get().build()
                    client.newCall(topReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val data = JSONObject(resp.body.string()).optJSONArray("data") ?: return@use
                        for (i in 0 until data.length()) {
                            val item = data.optJSONObject(i) ?: continue
                            val trackId = item.optLong("id", 0L)
                            val title = item.optString("title").trim()
                            val relArtist = item.optJSONObject("artist")?.optString("name").orEmpty().trim()
                            if (trackId <= 0L || title.isBlank() || relArtist.isBlank()) continue
                            val dedupKey = "${LocalTasteProfile.normalizeToken(relArtist)}|${LocalTasteProfile.normalizeToken(title)}"
                            if (!seenKeys.add(dedupKey)) continue

                            val albumObj = item.optJSONObject("album")
                            val album = albumObj?.optString("title").orEmpty().trim()
                            val cover = albumObj?.optString("cover_big")
                                ?.takeIf { it.isNotBlank() }
                                ?: albumObj?.optString("cover_medium").orEmpty()
                            val durationMs = item.optLong("duration", 0L) * 1000L
                            val estEnergy = if (profile.avgEnergy > 0f) profile.avgEnergy.roundToInt() else 65
                            discovered += Track(
                                id = "deezer-$trackId",
                                title = title,
                                artist = relArtist,
                                album = album,
                                durationMs = durationMs,
                                streamUrl = "",
                                videoUrl = "",
                                thumbnailUrl = cover,
                                largeThumbnailUrl = cover,
                                source = "Deezer Taste Discovery",
                                moodTags = profile.topGenres.take(2).toSet(),
                                energy = estEnergy,
                                vocal = 50,
                                replayScore = 80,
                                cacheScore = 50,
                                accentStart = 0xFF1F2A38.toInt(),
                                accentEnd = 0xFF0E141C.toInt()
                            )
                        }
                    }
                }
            }.onFailure {
                Timber.d(it, "Deezer discovery seed failed for %s", artistName)
            }
        }

        if (discovered.isEmpty()) return profile
        return profile.copy(
            discoveredTracks = discovered,
            lastDiscoverySeedAtMs = System.currentTimeMillis()
        )
    }

    private fun scanMediaStore(
        context: Context,
        onRow: (title: String, artist: String, genre: String, year: Int) -> Unit
    ) {
        val projection = buildList {
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.YEAR)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.GENRE)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            null
        )?.use { cursor ->
            val titleIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val yearIdx = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val genreIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else -1
            while (cursor.moveToNext()) {
                val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                val artist = if (artistIdx >= 0) cursor.getString(artistIdx).orEmpty() else ""
                val year = if (yearIdx >= 0) cursor.getInt(yearIdx) else 0
                val genre = if (genreIdx >= 0) cursor.getString(genreIdx).orEmpty() else ""
                if (artist.isNotBlank()) onRow(title, artist, genre, year)
            }
        }
    }

    private fun buildProfile(
        analyzedKeys: Set<String>,
        artistWeights: Map<String, Float>,
        genreWeights: Map<String, Float>,
        decadeWeights: Map<String, Float>,
        scriptWeights: Map<String, Float>,
        timeBucketArtistWeights: Map<String, Map<String, Float>>,
        timeBucketEnergyAvg: Map<String, Float>,
        avgBpm: Float,
        avgEnergy: Float,
        audioSampleCount: Int,
        discoveredTracks: List<Track>,
        lastFullScanAtMs: Long,
        lastDiscoverySeedAtMs: Long
    ): LocalTasteProfile {
        return LocalTasteProfile(
            analyzedKeys = analyzedKeys,
            artistWeights = artistWeights,
            genreWeights = genreWeights,
            decadeWeights = decadeWeights,
            scriptWeights = scriptWeights,
            timeBucketArtistWeights = timeBucketArtistWeights,
            timeBucketEnergyAvg = timeBucketEnergyAvg,
            avgBpm = avgBpm,
            avgEnergy = avgEnergy,
            audioSampleCount = audioSampleCount,
            discoveredTracks = discoveredTracks,
            topArtists = artistWeights.entries.sortedByDescending { it.value }.take(15).map { it.key },
            topGenres = genreWeights.entries.sortedByDescending { it.value }.take(10).map { it.key },
            topDecades = decadeWeights.entries.sortedByDescending { it.value }.take(4).map { it.key },
            topScripts = scriptWeights.entries.sortedByDescending { it.value }.take(3).map { it.key },
            totalTracksAnalyzed = analyzedKeys.size,
            lastFullScanAtMs = lastFullScanAtMs,
            lastDiscoverySeedAtMs = lastDiscoverySeedAtMs
        )
    }

    private fun persist(context: Context, profile: LocalTasteProfile) {
        synchronized(lock) {
            _profile.value = profile
            loadedFromDisk = true
            runCatching {
                val file = File(context.applicationContext.filesDir, FILE_NAME)
                val tmp = File(file.parentFile, "$FILE_NAME.tmp")
                tmp.writeText(encode(profile))
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText())
                    tmp.delete()
                }
            }.onFailure { Timber.w(it, "LocalTasteProfile persist failed") }
        }
    }

    private fun encodeFloatMap(map: Map<String, Float>): JSONObject =
        JSONObject().apply { map.forEach { (k, v) -> put(k, v.toDouble()) } }

    private fun decodeFloatMap(obj: JSONObject?): Map<String, Float> {
        if (obj == null) return emptyMap()
        val out = HashMap<String, Float>()
        obj.keys().forEach { k ->
            val v = obj.optDouble(k, 0.0).toFloat()
            if (v > 0f) out[k] = v
        }
        return out
    }

    private fun encode(profile: LocalTasteProfile): String {
        val timeArtists = JSONObject().apply {
            profile.timeBucketArtistWeights.forEach { (bucket, m) -> put(bucket, encodeFloatMap(m)) }
        }
        val discArr = JSONArray().apply {
            profile.discoveredTracks.forEach { put(TrackPayloadCodec.encode(it)) }
        }
        return JSONObject()
            .put("version", FORMAT_VERSION)
            .put("lastFullScanAtMs", profile.lastFullScanAtMs)
            .put("lastDiscoverySeedAtMs", profile.lastDiscoverySeedAtMs)
            .put("avgBpm", profile.avgBpm.toDouble())
            .put("avgEnergy", profile.avgEnergy.toDouble())
            .put("audioSampleCount", profile.audioSampleCount)
            .put("analyzedKeys", JSONArray(profile.analyzedKeys.toList()))
            .put("artistWeights", encodeFloatMap(profile.artistWeights))
            .put("genreWeights", encodeFloatMap(profile.genreWeights))
            .put("decadeWeights", encodeFloatMap(profile.decadeWeights))
            .put("scriptWeights", encodeFloatMap(profile.scriptWeights))
            .put("timeBucketArtistWeights", timeArtists)
            .put("timeBucketEnergyAvg", encodeFloatMap(profile.timeBucketEnergyAvg))
            .put("discoveredTracks", discArr)
            .toString()
    }

    private fun decode(raw: String): LocalTasteProfile {
        val root = JSONObject(raw)
        if (root.optInt("version") != FORMAT_VERSION) return LocalTasteProfile.Empty
        val keysArr = root.optJSONArray("analyzedKeys") ?: JSONArray()
        val keys = HashSet<String>(keysArr.length())
        for (i in 0 until keysArr.length()) {
            keysArr.optString(i).takeIf { it.isNotBlank() }?.let(keys::add)
        }
        val timeArtistsObj = root.optJSONObject("timeBucketArtistWeights")
        val timeArtists = HashMap<String, Map<String, Float>>()
        timeArtistsObj?.keys()?.forEach { b ->
            timeArtists[b] = decodeFloatMap(timeArtistsObj.optJSONObject(b))
        }
        val discArr = root.optJSONArray("discoveredTracks") ?: JSONArray()
        val discovered = ArrayList<Track>(discArr.length())
        for (i in 0 until discArr.length()) {
            TrackPayloadCodec.decode(discArr.optString(i))?.let(discovered::add)
        }
        return buildProfile(
            analyzedKeys = keys,
            artistWeights = decodeFloatMap(root.optJSONObject("artistWeights")),
            genreWeights = decodeFloatMap(root.optJSONObject("genreWeights")),
            decadeWeights = decodeFloatMap(root.optJSONObject("decadeWeights")),
            scriptWeights = decodeFloatMap(root.optJSONObject("scriptWeights")),
            timeBucketArtistWeights = timeArtists,
            timeBucketEnergyAvg = decodeFloatMap(root.optJSONObject("timeBucketEnergyAvg")),
            avgBpm = root.optDouble("avgBpm", 0.0).toFloat(),
            avgEnergy = root.optDouble("avgEnergy", 0.0).toFloat(),
            audioSampleCount = root.optInt("audioSampleCount", 0),
            discoveredTracks = discovered,
            lastFullScanAtMs = root.optLong("lastFullScanAtMs", 0L),
            lastDiscoverySeedAtMs = root.optLong("lastDiscoverySeedAtMs", 0L)
        )
    }
}
