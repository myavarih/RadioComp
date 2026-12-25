package com.luc4n3x.levyra.ui.game

import com.luc4n3x.levyra.domain.Track
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsGameSelectorTest {

    @Test
    fun `selectLyricsGameExcerpt avoids song title chorus and repeated hook lines`() {
        val lyrics = listOf(
            "[Chorus]",
            "Blinding lights keep me awake all night",
            "I said ooh I am blinded by the lights",
            "No I cannot sleep until I feel your touch",
            "Blinding lights keep me awake all night",
            "I said ooh I am blinded by the lights",
            "No I cannot sleep until I feel your touch",
            "[Verse 1]",
            "Walking down an empty avenue in winter rain",
            "Neon reflections shimmer across the wet pavement",
            "Every shadow stretches longer past midnight",
            "My coat is heavy with the chill of December",
            "Footsteps echo softly beside the quiet harbor",
            "Distant trains hum beneath the concrete bridge",
            "[Chorus]",
            "Blinding lights keep me awake all night",
            "I said ooh I am blinded by the lights",
            "No I cannot sleep until I feel your touch"
        )

        val excerpt = selectLyricsGameExcerpt(
            rawLines = lyrics,
            songTitle = "Blinding Lights (Remastered)",
            windowSize = 6,
            random = Random(42)
        )

        assertEquals(6, excerpt.size)
        assertTrue(excerpt.none { it.contains("Blinding lights", ignoreCase = true) })
        assertTrue(excerpt.none { it.contains("blinded by the lights", ignoreCase = true) })
        assertTrue(excerpt.first().contains("Walking down an empty avenue"))
    }

    @Test
    fun `selectLyricsGameExcerpt falls back gracefully when song is short`() {
        val lyrics = listOf(
            "Midnight rain on glass",
            "Midnight rain on glass",
            "City glows below us",
            "Nothing left to say"
        )
        val excerpt = selectLyricsGameExcerpt(lyrics, "Midnight Rain", windowSize = 6, random = Random(1))
        assertEquals(4, excerpt.size)
    }

    private fun testTrack(id: String, title: String, artist: String) = Track(
        id = id,
        title = title,
        artist = artist,
        album = "",
        durationMs = 180_000L,
        streamUrl = "",
        videoUrl = "",
        thumbnailUrl = "",
        largeThumbnailUrl = "",
        source = "Test",
        moodTags = emptySet(),
        energy = 0,
        vocal = 0,
        replayScore = 0,
        cacheScore = 0,
        accentStart = 0,
        accentEnd = 0
    )

    @Test
    fun `filterAndRankGameTracks matches from single character and prioritizes title prefix`() {
        val pool = listOf(
            testTrack(id = "1", title = "Starboy", artist = "The Weeknd"),
            testTrack(id = "2", title = "All of the Stars", artist = "Ed Sheeran"),
            testTrack(id = "3", title = "Midnight", artist = "Starset")
        )
        val ranked = filterAndRankGameTracks(pool, "sta")
        assertEquals(listOf("1", "2", "3"), ranked.map { it.id })
        assertFalse(filterAndRankGameTracks(pool, "s").isEmpty())
    }
}
