package com.luc4n3x.levyra.desktop.core.taste

import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.share.DesktopShareFormatter
import com.luc4n3x.levyra.desktop.core.storage.JsonFileStore
import com.luc4n3x.levyra.desktop.core.storage.LibraryData
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopRatingsAndTasteTest {

    @Test
    fun `persists 5-star ratings and computes taste summary`() {
        val temp = Files.createTempDirectory("radiocomp-ratings-test").resolve("library.json")
        var clock = 1_000L
        val store = LibraryStore(
            store = JsonFileStore(
                file = temp,
                serializer = LibraryData.serializer(),
                defaultValue = { LibraryData() }
            ),
            nowMillis = { clock }
        )
        val track = Track(
            id = "abc123",
            title = "Midnight City",
            artist = "M83",
            durationMs = 243_000L,
            videoUrl = "https://music.youtube.com/watch?v=abc123"
        )

        store.recordPlayback(track)
        clock = 2_000L
        store.recordPlayback(track)
        clock = 3_000L
        store.setRating(track, 5)

        assertEquals(5, store.ratingFor(track))
        assertEquals(3_000L, store.current.ratingUpdatedAt[LibraryStore.ratingKey(track)])

        val summary = DesktopTasteEngine.summarize(store.current)
        assertEquals(2, summary.totalPlays)
        assertEquals(1, summary.ratedTracks)
        assertEquals(1, summary.fiveStarCount)
        assertEquals("M83", summary.topArtists.first().artist)
        assertEquals(35, DesktopTasteEngine.ratingBonusFor(store.current, track))

        store.setRating(track, 0)
        assertEquals(0, store.ratingFor(track))
    }

    @Test
    fun `formats playable link and lyrics share quote`() {
        val track = Track(
            id = "dQw4w9WgXcQ",
            title = "Song",
            artist = "Artist",
            videoUrl = "https://music.youtube.com/watch?v=dQw4w9WgXcQ"
        )
        assertEquals(
            "https://levyra-mornye-proxy.myavarih.workers.dev/play?t=Song&a=Artist&v=dQw4w9WgXcQ",
            DesktopShareFormatter.playableLink(track)
        )
        val quote = DesktopShareFormatter.lyricsQuote(track, listOf("Line one", "Line two"))
        assertTrue(quote.contains("Line one\nLine two"))
        assertTrue(quote.contains("RadioComp"))
    }
}
