package com.luc4n3x.levyra.desktop.core.taste

import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.LibraryData
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore

data class ArtistTasteScore(
    val artist: String,
    val playCount: Int,
    val score: Double
)

data class DesktopTasteSummary(
    val totalPlays: Int,
    val uniqueTracks: Int,
    val ratedTracks: Int,
    val fiveStarCount: Int,
    val averageRating: Double,
    val topArtists: List<ArtistTasteScore>,
    val topTracks: List<Pair<Track, Int>>
)

object DesktopTasteEngine {
    fun summarize(library: LibraryData): DesktopTasteSummary {
        val totalPlays = library.history.sumOf { it.playCount.coerceAtLeast(1) }
        val uniqueTracks = library.history.size
        val activeRatings = library.ratings.values.filter { it in 1..5 }
        val ratedTracks = activeRatings.size
        val fiveStarCount = activeRatings.count { it == 5 }
        val averageRating = if (activeRatings.isEmpty()) 0.0 else activeRatings.average()

        val artistPlays = linkedMapOf<String, Int>()
        val artistScores = linkedMapOf<String, Double>()
        library.history.forEach { entry ->
            val artist = entry.track.artist.trim().ifBlank { return@forEach }
            val plays = entry.playCount.coerceAtLeast(1)
            artistPlays[artist] = (artistPlays[artist] ?: 0) + plays
            val rating = library.ratings[LibraryStore.ratingKey(entry.track)]
                ?: library.ratings[entry.track.id]
                ?: 0
            val bonus = when (rating) {
                5 -> 3.5
                4 -> 1.8
                2 -> -1.0
                1 -> -2.0
                else -> 0.0
            }
            artistScores[artist] = (artistScores[artist] ?: 0.0) + plays + bonus
        }
        library.favorites.forEach { track ->
            val artist = track.artist.trim().ifBlank { return@forEach }
            artistScores[artist] = (artistScores[artist] ?: 0.0) + 2.0
        }

        val topArtists = artistScores.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { (artist, score) ->
                ArtistTasteScore(
                    artist = artist,
                    playCount = artistPlays[artist] ?: 0,
                    score = score
                )
            }

        val topTracks = library.history
            .sortedByDescending { it.playCount }
            .take(10)
            .map { it.track to it.playCount }

        return DesktopTasteSummary(
            totalPlays = totalPlays,
            uniqueTracks = uniqueTracks,
            ratedTracks = ratedTracks,
            fiveStarCount = fiveStarCount,
            averageRating = averageRating,
            topArtists = topArtists,
            topTracks = topTracks
        )
    }

    fun ratingBonusFor(library: LibraryData, track: Track): Int {
        val stars = library.ratings[LibraryStore.ratingKey(track)]
            ?: library.ratings[track.id]
            ?: 0
        return when (stars) {
            5 -> 35
            4 -> 18
            2 -> -15
            1 -> -25
            else -> 0
        }
    }
}
