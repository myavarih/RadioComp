package com.luc4n3x.levyra.ui.lyrics

import com.luc4n3x.levyra.domain.LyricLine
import com.luc4n3x.levyra.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsShareMysteryTest {

    @Test
    fun `mystery song mode hides title artist and caption`() {
        val track = Track(
            id = "t1",
            title = "Secret Track",
            artist = "Famous Artist",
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
        val snapshot = lyricsShareSnapshot(
            track = track,
            selected = listOf(LyricLine(startMs = 0L, endMs = 3_000L, text = "Some unforgettable lyric line"))
        )!!

        val normal = lyricsShareCardContent(snapshot, LyricsShareTextMode.ORIGINAL, mysterySong = false)
        assertEquals("Secret Track", normal.title)
        assertEquals("Famous Artist", normal.artist)
        assertEquals("Secret Track — Famous Artist", lyricsShareCaption(normal))

        val mystery = lyricsShareCardContent(snapshot, LyricsShareTextMode.ORIGINAL, mysterySong = true)
        assertTrue(mystery.mysterySong)
        assertEquals("", mystery.title)
        assertEquals("", mystery.artist)
        assertEquals(listOf("Some unforgettable lyric line"), mystery.lyrics)
        assertEquals("Guess the song", lyricsShareCaption(mystery))
    }
}
