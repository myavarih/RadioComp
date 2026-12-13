package com.luc4n3x.levyra.data.credits

import android.content.Context
import com.luc4n3x.levyra.data.apple.AppleMetadataEnricher
import com.luc4n3x.levyra.data.network.LevyraHttpClientFactory
import com.luc4n3x.levyra.domain.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.security.MessageDigest
import java.util.Locale

class TrackCreditsRepository private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val enricher = AppleMetadataEnricher(appContext)
    private val httpClient by lazy { LevyraHttpClientFactory.general(appContext) }
    private val cacheDir = File(context.applicationContext.cacheDir, CACHE_DIRECTORY)
    private val memoryGuard = Any()
    private val memory = object : LinkedHashMap<String, CachedCredits>(MEMORY_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedCredits>): Boolean =
            size > MEMORY_ENTRIES
    }
    private val keyLocks = Array(8) { Mutex() }

    suspend fun load(track: Track, retry: Boolean = false): TrackCredits = withContext(Dispatchers.IO) {
        val local = TrackCreditsParser.localFallback(track)
        val key = cacheKey(track)
        val lock = keyLocks[(key.hashCode() and Int.MAX_VALUE) % keyLocks.size]
        val remote = lock.withLock {
            val now = System.currentTimeMillis()
            readMemory(key, now)?.takeUnless { retry && !it.complete }?.let { return@withLock it.credits }
            readDisk(key, now)?.let { cached ->
                writeMemory(key, CachedCredits(cached, now + REMOTE_TTL_MS, complete = true))
                return@withLock cached
            }
            val resolved = withTimeoutOrNull(REMOTE_TIMEOUT_MS) { resolveRemote(track) }
            when {
                resolved == null -> writeMemory(key, CachedCredits(null, now + MISS_TTL_MS, complete = false))
                resolved.complete -> {
                    writeMemory(key, CachedCredits(resolved.credits, now + REMOTE_TTL_MS, complete = true))
                    writeDisk(key, resolved.credits)
                }
                else -> writeMemory(key, CachedCredits(resolved.credits, now + MISS_TTL_MS, complete = false))
            }
            resolved?.credits
        }
        if (remote == null) local else TrackCreditsParser.merge(remote, local)
    }

    private suspend fun resolveRemote(track: Track): RemoteCredits? {
        val apple = try {
            val match = enricher.matchMetadata(track, timeoutMs = MATCH_TIMEOUT_MS)
            val payload = match?.songId?.takeIf(String::isNotBlank)?.let { enricher.fetchSongCredits(it) }
            if (match == null || payload == null) {
                null
            } else {
                RemoteCredits(
                    credits = TrackCreditsParser.parseApple(payload.song, payload.credits, match.isReleaseMatch),
                    complete = payload.song != null && payload.credits != null
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.d(error, "Apple track credits lookup failed")
            null
        }
        if (apple != null && apple.credits.sections.isNotEmpty()) return apple

        val fallback = resolveFallbackCredits(track)
        if (fallback != null) {
            val merged = if (apple != null) TrackCreditsParser.merge(apple.credits, fallback) else fallback
            return RemoteCredits(credits = merged, complete = merged.sections.isNotEmpty())
        }
        return apple
    }

    private suspend fun resolveFallbackCredits(track: Track): TrackCredits? = withContext(Dispatchers.IO) {
        val cleanTitle = track.title
            .replace(Regex("\\([^)]*(official|lyrics?|audio|video|remaster)[^)]*\\)", RegexOption.IGNORE_CASE), "")
            .trim()
        val cleanArtist = track.artist.substringBefore(",").substringBefore("&").trim()
        if (cleanTitle.isBlank()) return@withContext null

        val deezer = fetchDeezerCredits(cleanTitle, cleanArtist)
        val mb = fetchMusicBrainzCredits(cleanTitle, cleanArtist, deezer?.release?.isrc.orEmpty().ifBlank { track.isrc })
        when {
            mb != null && deezer != null -> TrackCreditsParser.merge(mb, deezer)
            mb != null -> mb
            else -> deezer
        }
    }

    private fun fetchDeezerCredits(title: String, artist: String): TrackCredits? = runCatching {
        val query = if (artist.isNotBlank()) "artist:\"$artist\" track:\"$title\"" else title
        val searchUrl = "https://api.deezer.com/search/track".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("limit", "5")
            .build()
        val searchJson = executeJson(searchUrl.toString()) ?: return@runCatching null
        val first = searchJson.optJSONArray("data")?.optJSONObject(0) ?: return@runCatching null
        val trackId = first.optLong("id", 0L)
        if (trackId <= 0L) return@runCatching null
        val detail = executeJson("https://api.deezer.com/track/$trackId") ?: first

        val contributors = detail.optJSONArray("contributors")
        val artists = mutableListOf<TrackCreditPerson>()
        if (contributors != null) {
            for (i in 0 until contributors.length()) {
                val c = contributors.optJSONObject(i) ?: continue
                val name = c.optString("name").trim()
                val role = c.optString("role").trim().ifBlank { "Artist" }
                if (name.isNotBlank()) artists += TrackCreditPerson(name = name, roles = listOf(role))
            }
        }
        val albumObj = detail.optJSONObject("album")
        val sections = if (artists.isNotEmpty()) {
            listOf(TrackCreditSection(TrackCreditGroup.Artists, "Artists", artists))
        } else {
            emptyList()
        }
        TrackCredits(
            sections = sections,
            release = TrackReleaseCredits(
                album = albumObj?.optString("title").orEmpty().trim(),
                releaseDate = detail.optString("release_date").trim(),
                isrc = detail.optString("isrc").trim()
            ),
            provider = "Deezer",
            remoteResolved = true
        )
    }.getOrNull()

    private fun fetchMusicBrainzCredits(title: String, artist: String, isrc: String): TrackCredits? = runCatching {
        val lucene = if (isrc.isNotBlank()) {
            "isrc:$isrc"
        } else {
            buildString {
                append("recording:\"").append(title.replace("\"", "")).append('"')
                if (artist.isNotBlank()) append(" AND artist:\"").append(artist.replace("\"", "")).append('"')
            }
        }
        val searchUrl = "https://musicbrainz.org/ws/2/recording".toHttpUrl().newBuilder()
            .addQueryParameter("query", lucene)
            .addQueryParameter("fmt", "json")
            .addQueryParameter("limit", "3")
            .build()
        val searchJson = executeJson(searchUrl.toString()) ?: return@runCatching null
        val rec = searchJson.optJSONArray("recordings")?.optJSONObject(0) ?: return@runCatching null
        val mbid = rec.optString("id").trim()
        if (mbid.isBlank()) return@runCatching null

        val detailUrl = "https://musicbrainz.org/ws/2/recording/$mbid".toHttpUrl().newBuilder()
            .addQueryParameter("inc", "artist-rels+work-rels+releases+isrcs")
            .addQueryParameter("fmt", "json")
            .build()
        val detail = executeJson(detailUrl.toString()) ?: rec

        val grouped = linkedMapOf<TrackCreditGroup, MutableMap<String, MutableSet<String>>>()
        val rels = detail.optJSONArray("relations")
        if (rels != null) {
            for (i in 0 until rels.length()) {
                val rel = rels.optJSONObject(i) ?: continue
                val type = rel.optString("type").trim().lowercase(Locale.ROOT)
                val personName = rel.optJSONObject("artist")?.optString("name")?.trim().orEmpty()
                if (personName.isBlank()) continue
                val group = when {
                    type.contains("producer") || type.contains("mix") || type.contains("master") || type.contains("engineer") || type.contains("record") -> TrackCreditGroup.Production
                    type.contains("composer") || type.contains("lyric") || type.contains("writer") || type.contains("arrang") -> TrackCreditGroup.Composition
                    type.contains("vocal") || type.contains("instrument") || type.contains("perform") -> TrackCreditGroup.Performance
                    else -> TrackCreditGroup.Other
                }
                val attrs = rel.optJSONArray("attributes")
                val roleLabel = buildString {
                    append(type.replaceFirstChar { it.uppercaseChar() })
                    if (attrs != null && attrs.length() > 0) {
                        val extra = (0 until attrs.length()).mapNotNull { attrs.optString(it).takeIf(String::isNotBlank) }.joinToString(", ")
                        if (extra.isNotBlank()) append(" (").append(extra).append(')')
                    }
                }
                grouped.getOrPut(group) { linkedMapOf() }
                    .getOrPut(personName) { linkedSetOf() }
                    .add(roleLabel)
            }
        }
        val sections = grouped.mapNotNull { (group, peopleMap) ->
            val people = peopleMap.map { (name, roles) -> TrackCreditPerson(name, roles.toList()) }
            if (people.isEmpty()) null else TrackCreditSection(group, group.name, people)
        }
        val firstRelease = detail.optJSONArray("releases")?.optJSONObject(0)
        val firstIsrc = detail.optJSONArray("isrcs")?.optString(0).orEmpty().ifBlank { isrc }
        TrackCredits(
            sections = sections,
            release = TrackReleaseCredits(
                album = firstRelease?.optString("title").orEmpty().trim(),
                releaseDate = detail.optString("first-release-date").ifBlank { firstRelease?.optString("date").orEmpty() }.trim(),
                isrc = firstIsrc
            ),
            provider = "MusicBrainz",
            remoteResolved = true
        )
    }.getOrNull()

    private fun executeJson(url: String): JSONObject? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "LevyraMornye/1.0 (https://github.com/myavarih/RadioComp)")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body.string()
            if (body.isBlank()) null else JSONObject(body)
        }
    }.getOrNull()

    private fun readMemory(key: String, now: Long): CachedCredits? = synchronized(memoryGuard) {
        val cached = memory[key] ?: return@synchronized null
        if (cached.expiresAt > now) cached else {
            memory.remove(key)
            null
        }
    }

    private fun writeMemory(key: String, value: CachedCredits) = synchronized(memoryGuard) {
        memory[key] = value
    }

    private fun readDisk(key: String, now: Long): TrackCredits? {
        val file = File(cacheDir, fileName(key))
        if (!file.isFile) return null
        if (now - file.lastModified() > REMOTE_TTL_MS) {
            file.delete()
            return null
        }
        return runCatching { decode(JSONObject(file.readText())) }.getOrElse {
            file.delete()
            null
        }
    }

    private fun writeDisk(key: String, credits: TrackCredits) {
        runCatching {
            if (!cacheDir.isDirectory) cacheDir.mkdirs()
            val target = File(cacheDir, fileName(key))
            val temp = File(cacheDir, target.name + ".tmp")
            temp.writeText(encode(credits).toString())
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
            pruneDisk()
        }
    }

    private fun pruneDisk() {
        val files = cacheDir.listFiles { file -> file.isFile && file.name.endsWith(CACHE_EXTENSION) } ?: return
        if (files.size <= DISK_ENTRIES) return
        files.sortedBy(File::lastModified).take(files.size - DISK_ENTRIES).forEach(File::delete)
    }

    private fun encode(credits: TrackCredits): JSONObject = JSONObject()
        .put("version", CACHE_VERSION)
        .put("provider", credits.provider)
        .put("sections", JSONArray().apply {
            credits.sections.forEach { section ->
                put(
                    JSONObject()
                        .put("group", section.group.name)
                        .put("title", section.title)
                        .put("people", JSONArray().apply {
                            section.people.forEach { person ->
                                put(JSONObject().put("name", person.name).put("roles", JSONArray(person.roles)))
                            }
                        })
                )
            }
        })
        .put("release", JSONObject()
            .put("album", credits.release.album)
            .put("releaseDate", credits.release.releaseDate)
            .put("label", credits.release.label)
            .put("phonographicCopyright", credits.release.phonographicCopyright)
            .put("copyright", credits.release.copyright)
            .put("isrc", credits.release.isrc)
            .put("upc", credits.release.upc))

    private fun decode(json: JSONObject): TrackCredits? {
        if (json.optInt("version") != CACHE_VERSION) return null
        val sectionsJson = json.optJSONArray("sections") ?: JSONArray()
        val sections = (0 until sectionsJson.length()).mapNotNull { index ->
            val section = sectionsJson.optJSONObject(index) ?: return@mapNotNull null
            val group = TrackCreditGroup.entries.firstOrNull { it.name == section.optString("group") }
                ?: return@mapNotNull null
            val peopleJson = section.optJSONArray("people") ?: JSONArray()
            val people = (0 until peopleJson.length()).mapNotNull { personIndex ->
                val person = peopleJson.optJSONObject(personIndex) ?: return@mapNotNull null
                val name = person.optString("name").trim().takeIf(String::isNotBlank) ?: return@mapNotNull null
                val rolesJson = person.optJSONArray("roles") ?: JSONArray()
                TrackCreditPerson(
                    name = name,
                    roles = (0 until rolesJson.length()).mapNotNull { rolesJson.optString(it).trim().takeIf(String::isNotBlank) }
                )
            }
            if (people.isEmpty()) null else TrackCreditSection(group, section.optString("title"), people)
        }
        val release = json.optJSONObject("release") ?: JSONObject()
        return TrackCredits(
            sections = sections,
            release = TrackReleaseCredits(
                album = release.optString("album"),
                releaseDate = release.optString("releaseDate"),
                label = release.optString("label"),
                phonographicCopyright = release.optString("phonographicCopyright"),
                copyright = release.optString("copyright"),
                isrc = release.optString("isrc"),
                upc = release.optString("upc")
            ),
            provider = json.optString("provider"),
            remoteResolved = true
        )
    }

    private fun cacheKey(track: Track): String = listOf(
        track.title.trim().lowercase(Locale.ROOT),
        track.artist.trim().lowercase(Locale.ROOT),
        track.album.trim().lowercase(Locale.ROOT),
        track.isrc.trim().lowercase(Locale.ROOT),
        (track.durationMs / 5_000L).toString(),
        Locale.getDefault().country.uppercase(Locale.ROOT)
    ).joinToString("|")

    private fun fileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) } + CACHE_EXTENSION
    }

    private class CachedCredits(val credits: TrackCredits?, val expiresAt: Long, val complete: Boolean = true)

    private class RemoteCredits(val credits: TrackCredits, val complete: Boolean)

    companion object {
        private const val CACHE_DIRECTORY = "track-credits"
        private const val CACHE_EXTENSION = ".json"
        private const val CACHE_VERSION = 1
        private const val MEMORY_ENTRIES = 48
        private const val DISK_ENTRIES = 300
        private const val REMOTE_TIMEOUT_MS = 18_000L
        private const val MATCH_TIMEOUT_MS = 10_000L
        private const val REMOTE_TTL_MS = 14L * 24 * 60 * 60 * 1000
        private const val MISS_TTL_MS = 5L * 60 * 1000

        @Volatile
        private var instance: TrackCreditsRepository? = null

        fun get(context: Context): TrackCreditsRepository =
            instance ?: synchronized(this) {
                instance ?: TrackCreditsRepository(context.applicationContext).also { instance = it }
            }
    }
}
