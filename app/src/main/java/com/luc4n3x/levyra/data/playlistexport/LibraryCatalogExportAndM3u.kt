package com.luc4n3x.levyra.data.playlistexport

import com.luc4n3x.levyra.data.TrackRatingsStore
import com.luc4n3x.levyra.data.local.LocalMediaEntity
import com.luc4n3x.levyra.domain.Track
import java.util.Locale

data class M3uImportResult(
    val playlistName: String,
    val matchedTracks: List<Track>,
    val totalEntries: Int,
    val unmatchedCount: Int
)

object LibraryCatalogExportAndM3u {
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}]+")

    fun exportLibraryForAi(
        tracks: List<Track>,
        ratings: Map<String, Int>,
        playCounts: Map<String, Int>,
        mediaByUri: Map<String, LocalMediaEntity> = emptyMap()
    ): String = buildString(tracks.size * 96) {
        appendLine("# RadioComp Library Catalog (${tracks.size} tracks)")
        appendLine("# Give this file to Claude or any AI and ask for an .m3u8 playlist.")
        appendLine("# Columns: Artist | Title | Album | Rating | Plays | Genre | DurationSec | Location")
        tracks.forEach { track ->
            val key = TrackRatingsStore.ratingKey(track)
            val rating = ratings[key] ?: ratings[track.id] ?: 0
            val plays = maxOf(playCounts[track.id] ?: 0, playCounts[key] ?: 0)
            val genre = mediaByUri[track.streamUrl]?.genre.orEmpty()
                .ifBlank { track.moodTags.joinToString(",") }
            val durationSec = (track.durationMs / 1000L).coerceAtLeast(0L)
            val location = track.streamUrl.ifBlank { track.videoUrl.ifBlank { track.id } }
            append(cleanCell(track.artist)).append(" | ")
            append(cleanCell(track.title)).append(" | ")
            append(cleanCell(track.album)).append(" | ")
            append(if (rating > 0) "${rating}★" else "-").append(" | ")
            append(plays).append(" | ")
            append(cleanCell(genre)).append(" | ")
            append(durationSec).append(" | ")
            appendLine(cleanCell(location))
        }
    }

    fun parseAndMatchM3uPlaylist(
        content: String,
        fallbackName: String,
        libraryTracks: List<Track>,
        mediaByUri: Map<String, LocalMediaEntity> = emptyMap()
    ): M3uImportResult {
        var playlistName = fallbackName.substringBeforeLast('.').ifBlank { "Imported Playlist" }
        val byLocation = HashMap<String, Track>(libraryTracks.size * 2)
        val byFileName = HashMap<String, Track>(libraryTracks.size * 2)
        val byArtistTitle = HashMap<String, Track>(libraryTracks.size)
        val byTitle = HashMap<String, Track>(libraryTracks.size)

        libraryTracks.forEach { track ->
            if (track.streamUrl.isNotBlank()) byLocation.putIfAbsent(track.streamUrl.trim(), track)
            if (track.videoUrl.isNotBlank()) byLocation.putIfAbsent(track.videoUrl.trim(), track)
            if (track.id.isNotBlank()) byLocation.putIfAbsent(track.id.trim(), track)
            val displayName = mediaByUri[track.streamUrl]?.displayName.orEmpty().trim()
            if (displayName.isNotBlank()) {
                byFileName.putIfAbsent(displayName.lowercase(Locale.ROOT), track)
                byFileName.putIfAbsent(normalize(displayName.substringBeforeLast('.')), track)
            }
            val artistTitleKey = normalize("${track.artist} ${track.title}")
            if (artistTitleKey.isNotBlank()) byArtistTitle.putIfAbsent(artistTitleKey, track)
            val titleKey = normalize(track.title)
            if (titleKey.isNotBlank()) byTitle.putIfAbsent(titleKey, track)
        }

        val matched = ArrayList<Track>()
        val seenIds = HashSet<String>()
        var totalEntries = 0
        var unmatchedCount = 0
        var pendingArtist = ""
        var pendingTitle = ""
        var pendingDurationMs = 0L

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                    val customName = line.substringAfter(':').trim()
                    if (customName.isNotBlank()) playlistName = customName
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val payload = line.substringAfter(':')
                    val sec = payload.substringBefore(',').trim().substringBefore('.').toLongOrNull() ?: 0L
                    pendingDurationMs = sec.coerceAtLeast(0L) * 1000L
                    val label = payload.substringAfter(',', "").trim()
                    val dashIdx = label.indexOf(" - ")
                    if (dashIdx > 0) {
                        pendingArtist = label.substring(0, dashIdx).trim()
                        pendingTitle = label.substring(dashIdx + 3).trim()
                    } else {
                        pendingArtist = ""
                        pendingTitle = label
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    totalEntries++
                    val fileTail = line.replace('\\', '/').substringAfterLast('/').trim()
                    val stem = normalize(fileTail.substringBeforeLast('.'))
                    val found = byLocation[line]
                        ?: byFileName[fileTail.lowercase(Locale.ROOT)]
                        ?: byFileName[stem]
                        ?: run {
                            val combined = normalize("$pendingArtist $pendingTitle")
                            if (combined.isNotBlank()) byArtistTitle[combined] else null
                        }
                        ?: run {
                            val tKey = normalize(pendingTitle)
                            if (tKey.isNotBlank()) byTitle[tKey] else null
                        }
                        ?: byArtistTitle[stem]
                        ?: byTitle[stem]
                        ?: buildYoutubeTrackIfUrl(line, pendingArtist, pendingTitle, pendingDurationMs)

                    if (found != null) {
                        val dedupeKey = found.id.ifBlank { found.streamUrl.ifBlank { "${found.artist}|${found.title}" } }
                        if (seenIds.add(dedupeKey)) {
                            matched += found
                        }
                    } else {
                        unmatchedCount++
                    }
                    pendingArtist = ""
                    pendingTitle = ""
                    pendingDurationMs = 0L
                }
            }
        }

        return M3uImportResult(
            playlistName = playlistName,
            matchedTracks = matched,
            totalEntries = totalEntries,
            unmatchedCount = unmatchedCount
        )
    }

    private fun buildYoutubeTrackIfUrl(
        location: String,
        artist: String,
        title: String,
        durationMs: Long
    ): Track? {
        val videoId = extractYoutubeId(location) ?: return null
        return Track(
            id = videoId,
            title = title.ifBlank { videoId },
            artist = artist,
            album = "",
            durationMs = durationMs,
            streamUrl = "",
            videoUrl = "https://music.youtube.com/watch?v=$videoId",
            thumbnailUrl = "",
            largeThumbnailUrl = "",
            source = "YOUTUBE",
            moodTags = emptySet(),
            energy = 0,
            vocal = 0,
            replayScore = 0,
            cacheScore = 0,
            accentStart = 0,
            accentEnd = 0
        )
    }

    private fun extractYoutubeId(url: String): String? {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return null
        }
        val vParam = url.substringAfter("v=", "").substringBefore('&').trim()
        if (vParam.length == 11) return vParam
        if (url.contains("youtu.be/", ignoreCase = true)) {
            val shortId = url.substringAfter("youtu.be/").substringBefore('?').substringBefore('/').trim()
            if (shortId.length == 11) return shortId
        }
        return null
    }

    private fun normalize(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(nonWordRegex, " ").trim()

    private fun cleanCell(raw: String): String =
        raw.replace('|', '/').replace('\n', ' ').replace('\r', ' ').trim()
}
