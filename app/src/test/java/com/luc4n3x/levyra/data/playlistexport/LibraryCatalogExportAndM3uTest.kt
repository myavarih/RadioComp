package com.luc4n3x.levyra.data.playlistexport

import com.luc4n3x.levyra.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCatalogExportAndM3uTest {

    private fun sampleTrack(
        id: String,
        artist: String,
        title: String,
        album: String = "Album",
        streamUrl: String = "content://media/external/audio/media/$id"
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 210_000L,
        streamUrl = streamUrl,
        videoUrl = "",
        thumbnailUrl = "",
        largeThumbnailUrl = "",
        source = "LOCAL",
        moodTags = setOf("electronic"),
        energy = 0,
        vocal = 0,
        replayScore = 0,
        cacheScore = 0,
        accentStart = 0,
        accentEnd = 0
    )

    @Test
    fun exportLibraryForAiFormatsColumnsAndRatings() {
        val t1 = sampleTrack("1", "Aurora Synth", "Midnight Echoes", "Neon Horizons")
        val exported = LibraryCatalogExportAndM3u.exportLibraryForAi(
            tracks = listOf(t1),
            ratings = mapOf("aurora synth|midnight echoes" to 5),
            playCounts = mapOf("1" to 12)
        )
        assertTrue(exported.contains("Aurora Synth | Midnight Echoes | Neon Horizons | 5★ | 12 | electronic | 210 | content://media/external/audio/media/1"))
    }

    @Test
    fun parseAndMatchM3uMatchesByLocationMetadataAndYoutubeUrl() {
        val t1 = sampleTrack("1", "Aurora Synth", "Midnight Echoes")
        val t2 = sampleTrack("2", "Kaveh Collective", "Desert Pulse")
        val m3u = """
            #EXTM3U
            #PLAYLIST:Late Night Claude Mix
            #EXTINF:210,Aurora Synth - Midnight Echoes
            content://media/external/audio/media/1
            #EXTINF:195,Kaveh Collective - Desert Pulse
            /some/other/device/path/desert_pulse.mp3
            #EXTINF:240,Online Artist - Online Song
            https://music.youtube.com/watch?v=dQw4w9WgXcQ
        """.trimIndent()

        val result = LibraryCatalogExportAndM3u.parseAndMatchM3uPlaylist(
            content = m3u,
            fallbackName = "fallback.m3u8",
            libraryTracks = listOf(t1, t2)
        )

        assertEquals("Late Night Claude Mix", result.playlistName)
        assertEquals(3, result.totalEntries)
        assertEquals(3, result.matchedTracks.size)
        assertEquals(0, result.unmatchedCount)
        assertEquals("1", result.matchedTracks[0].id)
        assertEquals("2", result.matchedTracks[1].id)
        assertEquals("dQw4w9WgXcQ", result.matchedTracks[2].id)
    }
}
