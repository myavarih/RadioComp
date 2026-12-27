package com.luc4n3x.levyra.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.luc4n3x.levyra.domain.Track
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

data class PowerampImportResult(
    val importedCount: Int,
    val importedPlayCounts: Int = 0,
    val fourAndFiveStarTracks: List<Track>,
    val sourceLabel: String
)

object TrackRatingsStore {
    private const val FILE_NAME = "levyra_track_ratings.json"
    private const val PREFS_NAME = "levyra_ratings_prefs"
    private const val KEY_FIVE_STAR_MODE = "five_star_favorites_mode"

    private val lock = Any()
    private val _ratings = MutableStateFlow<Map<String, Int>>(emptyMap())
    val ratingsFlow: StateFlow<Map<String, Int>> = _ratings.asStateFlow()
    private var ratingRecords: MutableMap<String, RatingRecord> = LinkedHashMap()

    data class RatingRecord(
        val stars: Int,
        val updatedAt: Long
    )

    private val _fiveStarMode = MutableStateFlow(false)
    val fiveStarModeFlow: StateFlow<Boolean> = _fiveStarMode.asStateFlow()

    @Volatile
    private var loaded = false

    fun loadSync(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val app = context.applicationContext
            val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _fiveStarMode.value = prefs.getBoolean(KEY_FIVE_STAR_MODE, false)
            val file = File(app.filesDir, FILE_NAME)
            val parsed = if (file.isFile) {
                runCatching { decodeRatingRecords(file.readText()) }
                    .onFailure { Timber.w(it, "TrackRatingsStore restore failed") }
                    .getOrDefault(LinkedHashMap())
            } else {
                LinkedHashMap()
            }
            ratingRecords = parsed.toMutableMap()
            _ratings.value = activeRatingsOf(ratingRecords)
            loaded = true
        }
    }

    fun isFiveStarMode(): Boolean = _fiveStarMode.value

    fun setFiveStarMode(context: Context, enabled: Boolean) {
        loadSync(context)
        val app = context.applicationContext
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FIVE_STAR_MODE, enabled)
            .apply()
        _fiveStarMode.value = enabled
    }

    fun ratingKey(artist: String, title: String): String {
        val a = artist.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        val t = title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        return "$a|$t"
    }

    fun ratingKey(track: Track): String = ratingKey(track.artist, track.title)

    fun ratingFor(track: Track): Int {
        val map = _ratings.value
        if (map.isEmpty()) return 0
        map[ratingKey(track)]?.let { return it }
        if (track.id.isNotBlank()) map[track.id]?.let { return it }
        return 0
    }

    fun ratingBonusFor(track: Track): Int {
        return when (ratingFor(track)) {
            5 -> 35
            4 -> 18
            2 -> -15
            1 -> -25
            else -> 0
        }
    }

    fun setRating(context: Context, track: Track, stars: Int, updatedAt: Long = System.currentTimeMillis()) {
        loadSync(context)
        val clamped = stars.coerceIn(0, 5)
        val key = ratingKey(track)
        synchronized(lock) {
            ratingRecords[key] = RatingRecord(clamped, updatedAt)
            if (clamped == 0 && track.id.isNotBlank() && track.id != key) {
                ratingRecords.remove(track.id)
            }
            _ratings.value = activeRatingsOf(ratingRecords)
            persistLocked(context.applicationContext, ratingRecords)
        }
        com.luc4n3x.levyra.data.network.CloudflareStatsSync.recordRatingChanged(context)
    }

    fun putBulkRatings(context: Context, entries: Map<String, Int>, updatedAt: Long = System.currentTimeMillis()) {
        if (entries.isEmpty()) return
        loadSync(context)
        synchronized(lock) {
            entries.forEach { (k, v) ->
                val clamped = v.coerceIn(1, 5)
                if (k.isNotBlank()) {
                    ratingRecords[k] = RatingRecord(clamped, updatedAt)
                }
            }
            _ratings.value = activeRatingsOf(ratingRecords)
            persistLocked(context.applicationContext, ratingRecords)
        }
        com.luc4n3x.levyra.data.network.CloudflareStatsSync.recordRatingChanged(context)
    }

    fun snapshotWithTimestamps(context: Context): Map<String, RatingRecord> {
        loadSync(context)
        synchronized(lock) {
            return LinkedHashMap(ratingRecords)
        }
    }

    fun mergeRemoteRatings(context: Context, remoteEntries: Map<String, RatingRecord>): Int {
        if (remoteEntries.isEmpty()) return 0
        loadSync(context)
        synchronized(lock) {
            var changed = 0
            remoteEntries.forEach { (key, remote) ->
                if (key.isBlank()) return@forEach
                val local = ratingRecords[key]
                val localTs = local?.updatedAt ?: -1L
                val remoteStars = remote.stars.coerceIn(0, 5)
                val shouldApply = remote.updatedAt > localTs ||
                    (remote.updatedAt == localTs && local == null) ||
                    (remote.updatedAt == localTs && localTs <= 0L && remoteStars != local?.stars)
                if (shouldApply) {
                    ratingRecords[key] = RatingRecord(remoteStars, remote.updatedAt)
                    changed++
                }
            }
            if (changed > 0) {
                _ratings.value = activeRatingsOf(ratingRecords)
                persistLocked(context.applicationContext, ratingRecords)
            }
            return changed
        }
    }

    /**
     * Imports ratings from a Poweramp export file:
     * - `.m3u` / `.m3u8` (Poweramp `#EXT-X-RATING:N` format)
     * - `.poweramp-backup` (ZIP containing `folders.db` SQLite or `.m3u8` / `.json`)
     * - `.json` or `.csv` exports
     */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        localSongs: List<Track>,
        mediaByUri: Map<String, com.luc4n3x.levyra.data.local.LocalMediaEntity> = emptyMap()
    ): PowerampImportResult = withContext(Dispatchers.IO) {
        loadSync(context)
        val app = context.applicationContext
        val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext PowerampImportResult(0, 0, emptyList(), "Unreadable file")

        val byKey = localSongs.associateBy { ratingKey(it) }
        val byExactFileName = HashMap<String, Track>(localSongs.size)
        val byTitle = localSongs.groupBy { normalizeStem(it.title) }
        val byFileHint = HashMap<String, Track>(localSongs.size)
        localSongs.forEach { track ->
            val displayName = mediaByUri[track.streamUrl]?.displayName.orEmpty().trim()
            if (displayName.isNotBlank()) {
                byExactFileName.putIfAbsent(displayName.lowercase(Locale.ROOT), track)
                byExactFileName.putIfAbsent(displayName.substringBeforeLast('.').lowercase(Locale.ROOT), track)
                val stem = normalizeStem(displayName.substringBeforeLast('.'))
                if (stem.isNotBlank()) byFileHint.putIfAbsent(stem, track)
            }
            val titleStem = normalizeStem(track.title)
            val artistTitleStem = normalizeStem("${track.artist} - ${track.title}")
            if (titleStem.isNotBlank()) byFileHint.putIfAbsent(titleStem, track)
            if (artistTitleStem.isNotBlank()) byFileHint.putIfAbsent(artistTitleStem, track)
        }

        val imported = LinkedHashMap<String, Int>()
        val matchedFourFive = ArrayList<Track>()
        val importedPlays = LinkedHashMap<String, Triple<Track, Int, Long>>()
        var sourceLabel = "Poweramp"

        fun recordRow(row: ParsedRatingRow) {
            val rawFile = row.fileName.substringAfterLast('/').substringAfterLast('\\')
            val rawStem = rawFile.substringBeforeLast('.')
            val key = if (row.artist.isNotBlank() && row.title.isNotBlank()) ratingKey(row.artist, row.title) else ""
            val matchedTrack = byExactFileName[rawFile.lowercase(Locale.ROOT)]
                ?: byExactFileName[rawStem.lowercase(Locale.ROOT)]
                ?: (if (key.isNotBlank()) byKey[key] else null)
                ?: byFileHint[normalizeStem(rawStem)]
                ?: byTitle[normalizeStem(row.title)]?.firstOrNull()
                ?: byTitle[normalizeStem(rawStem)]?.firstOrNull()

            if (row.stars in 1..5) {
                if (matchedTrack != null) {
                    val trackKey = ratingKey(matchedTrack)
                    imported[trackKey] = maxOf(imported[trackKey] ?: 0, row.stars)
                    if (row.stars >= 4) matchedFourFive += matchedTrack
                } else if (key.isNotBlank()) {
                    imported[key] = maxOf(imported[key] ?: 0, row.stars)
                }
            }
            if (row.playCount > 0 && matchedTrack != null) {
                val trackKey = matchedTrack.id.ifBlank { ratingKey(matchedTrack) }
                val existing = importedPlays[trackKey]
                if (existing == null || row.playCount > existing.second) {
                    importedPlays[trackKey] = Triple(matchedTrack, row.playCount, row.lastPlayedAtMs)
                }
            }
        }

        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        if (isZip) {
            sourceLabel = "Poweramp backup"
            ZipInputStream(bytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.lowercase(Locale.ROOT)
                    if (!entry.isDirectory) {
                        val entryBytes = zis.readBytes()
                        val isSqlite = entryBytes.size >= 16 &&
                            entryBytes.copyOfRange(0, 15).toString(Charsets.US_ASCII) == "SQLite format 3"
                        when {
                            isSqlite -> {
                                val tmpDb = File(app.cacheDir, "poweramp_import_tmp.db")
                                try {
                                    tmpDb.writeBytes(entryBytes)
                                    readPowerampSqlite(tmpDb).forEach(::recordRow)
                                } catch (e: Throwable) {
                                    Timber.w(e, "Poweramp SQLite read failed for %s", entry.name)
                                } finally {
                                    tmpDb.delete()
                                }
                            }
                            name.endsWith(".m3u") || name.endsWith(".m3u8") -> {
                                val text = entryBytes.toString(Charsets.UTF_8)
                                parseM3u8Ratings(text).forEach(::recordRow)
                            }
                            name.endsWith(".json") -> {
                                val text = entryBytes.toString(Charsets.UTF_8)
                                parseJsonRatings(text).forEach(::recordRow)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } else {
            val text = bytes.toString(Charsets.UTF_8)
            val trimmed = text.trimStart()
            when {
                trimmed.startsWith("#EXTM3U") || text.contains("#EXT-X-RATING", ignoreCase = true) -> {
                    sourceLabel = "Poweramp M3U8"
                    parseM3u8Ratings(text).forEach(::recordRow)
                }
                trimmed.startsWith("{") || trimmed.startsWith("[") -> {
                    sourceLabel = "JSON ratings"
                    parseJsonRatings(text).forEach(::recordRow)
                }
                else -> {
                    sourceLabel = "CSV ratings"
                    parseCsvRatings(text).forEach(::recordRow)
                }
            }
        }

        if (imported.isNotEmpty()) {
            putBulkRatings(app, imported)
        }
        if (importedPlays.isNotEmpty()) {
            val dao = com.luc4n3x.levyra.data.local.LevyraDatabase.get(app).listenLifetimeDao()
            importedPlays.values.forEach { (track, plays, playedAt) ->
                val dur = track.durationMs.takeIf { it > 0L } ?: 180_000L
                runCatching {
                    dao.importTrackPlayCount(
                        trackKey = track.id.ifBlank { ratingKey(track) },
                        trackId = track.id,
                        title = track.title,
                        artist = track.artist,
                        countedPlays = plays,
                        listenedMs = dur * plays.toLong(),
                        playedAt = playedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                }
            }
        }
        PowerampImportResult(
            importedCount = imported.size,
            importedPlayCounts = importedPlays.size,
            fourAndFiveStarTracks = matchedFourFive.distinctBy { it.id },
            sourceLabel = sourceLabel
        )
    }

    /**
     * Scans embedded ID3v2 POPM (MP3) and Vorbis RATING (FLAC/OGG) tags from local audio files.
     */
    suspend fun scanEmbeddedLocalRatings(
        context: Context,
        localSongs: List<Track>
    ): PowerampImportResult = withContext(Dispatchers.IO) {
        loadSync(context)
        val app = context.applicationContext
        val imported = LinkedHashMap<String, Int>()
        val fourFive = ArrayList<Track>()
        for (track in localSongs) {
            val uriStr = track.streamUrl.trim()
            if (!uriStr.startsWith("content://") && !uriStr.startsWith("file://")) continue
            val stars = runCatching {
                app.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
                    val header = ByteArray(65_536)
                    val read = stream.read(header)
                    if (read > 16) extractEmbeddedRatingStars(header, read) else 0
                } ?: 0
            }.getOrDefault(0)
            if (stars in 1..5) {
                imported[ratingKey(track)] = stars
                if (stars >= 4) fourFive += track
            }
        }
        if (imported.isNotEmpty()) putBulkRatings(app, imported)
        PowerampImportResult(imported.size, 0, fourFive, "Embedded POPM/RATING tags")
    }

    internal data class ParsedRatingRow(
        val artist: String,
        val title: String,
        val fileName: String,
        val stars: Int,
        val playCount: Int = 0,
        val lastPlayedAtMs: Long = 0L
    )

    internal fun parseM3u8Ratings(text: String): List<ParsedRatingRow> {
        val out = ArrayList<ParsedRatingRow>()
        var pendingRating = 0
        var pendingArtist = ""
        var pendingTitle = ""
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            when {
                line.startsWith("#EXT-X-RATING:", ignoreCase = true) -> {
                    pendingRating = line.substringAfter(':').trim().toIntOrNull()?.coerceIn(0, 5) ?: 0
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val info = line.substringAfter(',', "").trim()
                    if (info.contains(" - ")) {
                        pendingArtist = info.substringBefore(" - ").trim()
                        pendingTitle = info.substringAfter(" - ").trim()
                    } else {
                        pendingTitle = info
                    }
                }
                !line.startsWith("#") -> {
                    if (pendingRating in 1..5) {
                        val fileName = line.substringAfterLast('/').substringAfterLast('\\')
                        val stem = fileName.substringBeforeLast('.')
                        val artist = pendingArtist.ifBlank {
                            if (stem.contains(" - ")) stem.substringBefore(" - ").trim() else ""
                        }
                        val title = pendingTitle.ifBlank {
                            if (stem.contains(" - ")) stem.substringAfter(" - ").trim() else stem
                        }
                        out += ParsedRatingRow(artist, title, stem, pendingRating)
                    }
                    pendingRating = 0
                    pendingArtist = ""
                    pendingTitle = ""
                }
            }
        }
        return out
    }

    internal fun extractEmbeddedRatingStars(bytes: ByteArray, length: Int): Int {
        // 1. Check ID3v2 POPM frame (MP3)
        if (length > 10 && bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()) {
            val popmIdx = indexOfAscii(bytes, length, "POPM")
            if (popmIdx >= 10 && popmIdx + 12 < length) {
                var pos = popmIdx + 10 // skip frame header (4 id + 4 size + 2 flags)
                // Skip null-terminated email string
                while (pos < length && bytes[pos] != 0.toByte()) pos++
                pos++ // skip null terminator
                if (pos < length) {
                    val raw = bytes[pos].toInt() and 0xFF
                    return popmByteToStars(raw)
                }
            }
        }
        // 2. Check Vorbis comment RATING= (FLAC / OGG / OPUS)
        val ratingIdx = indexOfAsciiIgnoreCase(bytes, length, "RATING=")
        if (ratingIdx >= 0 && ratingIdx + 7 < length) {
            val sb = StringBuilder()
            var pos = ratingIdx + 7
            while (pos < length && sb.length < 4) {
                val c = bytes[pos].toInt().toChar()
                if (c.isDigit()) sb.append(c) else break
                pos++
            }
            val num = sb.toString().toIntOrNull() ?: 0
            return when {
                num in 1..5 -> num
                num in 6..100 -> ((num + 10) / 20).coerceIn(1, 5)
                else -> 0
            }
        }
        return 0
    }

    internal fun popmByteToStars(raw: Int): Int = when {
        raw <= 0 -> 0
        raw <= 54 -> 1
        raw <= 117 -> 2
        raw <= 185 -> 3
        raw <= 241 -> 4
        else -> 5
    }

    private fun readPowerampSqlite(dbFile: File): List<ParsedRatingRow> {
        val out = ArrayList<ParsedRatingRow>()
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        db.use {
            val tables = HashSet<String>()
            it.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                while (c.moveToNext()) tables += c.getString(0).orEmpty().lowercase(Locale.ROOT)
            }
            if ("folder_files" in tables) {
                runCatching {
                    val hasArtists = "artists" in tables
                    val sql = if (hasArtists) {
                        "SELECT f.name, f.title_tag, COALESCE(a.artist, ''), f.rating " +
                            "FROM folder_files f LEFT JOIN artists a ON f.artist_id = a._id WHERE f.rating > 0"
                    } else {
                        "SELECT name, title_tag, '', rating FROM folder_files WHERE rating > 0"
                    }
                    it.rawQuery(sql, null).use { c ->
                        while (c.moveToNext()) {
                            val fileName = c.getString(0).orEmpty().substringAfterLast('/').substringBeforeLast('.')
                            val title = c.getString(1).orEmpty().ifBlank { fileName }
                            val artist = c.getString(2).orEmpty()
                            val rating = c.getInt(3).coerceIn(1, 5)
                            out += ParsedRatingRow(artist, title, fileName, rating)
                        }
                    }
                }
            }
            if (out.isEmpty() && "tracks" in tables) {
                runCatching {
                    val cols = HashSet<String>()
                    it.rawQuery("PRAGMA table_info(tracks)", null).use { c ->
                        while (c.moveToNext()) cols += c.getString(1).orEmpty().lowercase(Locale.ROOT)
                    }
                    if ("rating" in cols || "played_times" in cols || "total_played_times" in cols) {
                        val fileCol = listOf("path", "file", "filename", "name").firstOrNull { it in cols } ?: "''"
                        val titleCol = listOf("readable_name", "title", "title_tag", "name").firstOrNull { it in cols } ?: "''"
                        val artistCol = listOf("artist", "artist_tag").firstOrNull { it in cols } ?: "''"
                        val ratingCol = if ("rating" in cols) "COALESCE(rating, 0)" else "0"
                        val totalPlaysCol = if ("total_played_times" in cols) "COALESCE(total_played_times, 0)" else "0"
                        val playsCol = if ("played_times" in cols) "COALESCE(played_times, 0)" else "0"
                        val playedAtCol = if ("played_at" in cols) "COALESCE(played_at, 0)" else "0"
                        it.rawQuery(
                            "SELECT $fileCol, $titleCol, $artistCol, $ratingCol, MAX($totalPlaysCol, $playsCol), $playedAtCol " +
                                "FROM tracks WHERE $ratingCol > 0 OR $totalPlaysCol > 0 OR $playsCol > 0",
                            null
                        ).use { c ->
                            while (c.moveToNext()) {
                                val rawPath = c.getString(0).orEmpty()
                                val fileName = rawPath.substringAfterLast('/').substringAfterLast('\\')
                                val title = c.getString(1).orEmpty().ifBlank { fileName.substringBeforeLast('.') }
                                val artist = c.getString(2).orEmpty()
                                val rating = c.getInt(3).coerceIn(0, 5)
                                val plays = c.getInt(4).coerceAtLeast(0)
                                val playedAt = c.getLong(5).coerceAtLeast(0L)
                                out += ParsedRatingRow(artist, title, fileName, rating, plays, playedAt)
                            }
                        }
                    }
                }
            }
        }
        return out
    }

    private fun parseJsonRatings(text: String): List<ParsedRatingRow> {
        val out = ArrayList<ParsedRatingRow>()
        val arr = runCatching {
            val t = text.trimStart()
            if (t.startsWith("[")) JSONArray(t) else JSONObject(t).optJSONArray("tracks") ?: JSONArray()
        }.getOrDefault(JSONArray())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rating = o.optInt("rating", o.optInt("stars", 0))
            if (rating !in 1..5) continue
            out += ParsedRatingRow(
                artist = o.optString("artist"),
                title = o.optString("title"),
                fileName = o.optString("file", o.optString("filename")),
                stars = rating
            )
        }
        return out
    }

    private fun parseCsvRatings(text: String): List<ParsedRatingRow> {
        val out = ArrayList<ParsedRatingRow>()
        text.lineSequence().drop(1).forEach { line ->
            val parts = line.split(',')
            if (parts.size >= 3) {
                val stars = parts[2].trim().toIntOrNull() ?: return@forEach
                if (stars in 1..5) {
                    out += ParsedRatingRow(parts[0].trim(), parts[1].trim(), "", stars)
                }
            }
        }
        return out
    }

    private fun indexOfAscii(bytes: ByteArray, length: Int, needle: String): Int {
        val n = needle.length
        outer@ for (i in 0..(length - n)) {
            for (j in 0 until n) {
                if (bytes[i + j] != needle[j].code.toByte()) continue@outer
            }
            return i
        }
        return -1
    }

    private fun indexOfAsciiIgnoreCase(bytes: ByteArray, length: Int, needle: String): Int {
        val upper = needle.uppercase(Locale.ROOT)
        val n = upper.length
        outer@ for (i in 0..(length - n)) {
            for (j in 0 until n) {
                val b = bytes[i + j].toInt().toChar().uppercaseChar()
                if (b != upper[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun normalizeStem(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun activeRatingsOf(records: Map<String, RatingRecord>): Map<String, Int> {
        val out = LinkedHashMap<String, Int>(records.size)
        records.forEach { (k, rec) ->
            if (rec.stars in 1..5) out[k] = rec.stars
        }
        return out
    }

    private fun persistLocked(app: Context, records: Map<String, RatingRecord>) {
        runCatching {
            val obj = JSONObject()
            records.forEach { (k, rec) ->
                obj.put(
                    k,
                    JSONObject()
                        .put("stars", rec.stars.coerceIn(0, 5))
                        .put("updatedAt", rec.updatedAt)
                )
            }
            val target = File(app.filesDir, FILE_NAME)
            val tmp = File(app.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
        }.onFailure { Timber.w(it, "TrackRatingsStore persist failed") }
    }

    private fun decodeRatingRecords(raw: String): LinkedHashMap<String, RatingRecord> {
        val obj = JSONObject(raw)
        val out = LinkedHashMap<String, RatingRecord>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val nested = obj.optJSONObject(k)
            if (nested != null) {
                val stars = nested.optInt("stars", 0).coerceIn(0, 5)
                val updatedAt = nested.optLong("updatedAt", 0L).coerceAtLeast(0L)
                if (stars in 1..5 || updatedAt > 0L) {
                    out[k] = RatingRecord(stars, updatedAt)
                }
            } else {
                val v = obj.optInt(k, 0)
                if (v in 1..5) out[k] = RatingRecord(v, 0L)
            }
        }
        return out
    }
}
