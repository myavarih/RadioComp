package com.luc4n3x.levyra.data

import com.luc4n3x.levyra.domain.ListenPlayPolicy
import com.luc4n3x.levyra.ui.buildFavoriteHeroArtistPool
import com.luc4n3x.levyra.ui.components.splitTrackArtists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TracksRatingsAndPlayPolicyTest {

    @Test
    fun playCountsOnlyAfterHalfOfTrackDuration() {
        // 3:00 (180s) track -> needs >= 90s
        assertFalse(ListenPlayPolicy.isCountedPlay(listenedMs = 45_000L, trackDurationMs = 180_000L, completed = false))
        assertFalse(ListenPlayPolicy.isCountedPlay(listenedMs = 89_000L, trackDurationMs = 180_000L, completed = false))
        assertTrue(ListenPlayPolicy.isCountedPlay(listenedMs = 90_000L, trackDurationMs = 180_000L, completed = false))
        assertTrue(ListenPlayPolicy.isCountedPlay(listenedMs = 150_000L, trackDurationMs = 180_000L, completed = true))
        // Under 5s never counts
        assertFalse(ListenPlayPolicy.isCountedPlay(listenedMs = 4_000L, trackDurationMs = 6_000L, completed = true))
    }

    @Test
    fun parsesPowerampM3u8Ratings() {
        val m3u = """
            #EXTM3U
            #EXT-X-RATING:5
            #EXTINF:238,Radiohead - Creep
            /storage/emulated/0/Music/Radiohead - Creep.flac
            #EXT-X-RATING:4
            /storage/emulated/0/Music/Coldplay - Yellow.mp3
            #EXT-X-RATING:0
            /storage/emulated/0/Music/Unrated.mp3
        """.trimIndent()
        val rows = TrackRatingsStore.parseM3u8Ratings(m3u)
        assertEquals(2, rows.size)
        assertEquals("Radiohead", rows[0].artist)
        assertEquals("Creep", rows[0].title)
        assertEquals(5, rows[0].stars)
        assertEquals("Coldplay", rows[1].artist)
        assertEquals("Yellow", rows[1].title)
        assertEquals(4, rows[1].stars)
    }

    @Test
    fun mapsPopmBytesToFiveStars() {
        assertEquals(0, TrackRatingsStore.popmByteToStars(0))
        assertEquals(1, TrackRatingsStore.popmByteToStars(1))
        assertEquals(2, TrackRatingsStore.popmByteToStars(64))
        assertEquals(3, TrackRatingsStore.popmByteToStars(128))
        assertEquals(4, TrackRatingsStore.popmByteToStars(196))
        assertEquals(5, TrackRatingsStore.popmByteToStars(255))
    }

    @Test
    fun splitsMultipleArtistsCleanly() {
        assertEquals(listOf("Coldplay", "The Chainsmokers"), splitTrackArtists("Coldplay / The Chainsmokers"))
        assertEquals(listOf("Don Toliver", "Tame Impala", "FKA twigs"), splitTrackArtists("Don Toliver, Tame Impala & FKA twigs"))
        assertEquals(listOf("Daft Punk", "Pharrell Williams"), splitTrackArtists("Daft Punk feat. Pharrell Williams"))
        assertEquals(listOf("Radiohead"), splitTrackArtists("Radiohead"))
    }

    @Test
    fun homeHeroPrioritizesLocalTopArtistsOverRecentPlays() {
        val pool = buildFavoriteHeroArtistPool(
            preferredArtists = emptyList(),
            localTopArtists = listOf("Radiohead", "Imagine Dragons", "Cage The Elephant"),
            recentArtists = listOf("Ariana Grande")
        )
        assertEquals(listOf("Radiohead", "Imagine Dragons", "Cage The Elephant"), pool)
    }
}
