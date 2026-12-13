package com.luc4n3x.levyra.data.locallibrary

import com.luc4n3x.levyra.data.local.LocalMediaMatchRow
import com.luc4n3x.levyra.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LocalAudioMatchingTest {

    private fun localRow(
        id: Long = 1L,
        title: String,
        artist: String,
        album: String = "",
        albumArtist: String = "",
        durationMs: Long = 210_000L,
        bitrate: Int = 320_000
    ) = LocalMediaMatchRow(
        id = id,
        contentUri = "content://media/external/audio/media/$id",
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        durationMs = durationMs,
        bitrate = bitrate,
        levyraTrackId = ""
    )

    private fun onlineTrack(
        id: String = "online-1",
        title: String,
        artist: String,
        album: String = "",
        durationMs: Long = 210_000L,
        explicit: Boolean = false
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        streamUrl = "",
        videoUrl = "",
        thumbnailUrl = "",
        largeThumbnailUrl = "",
        source = "YouTube Music",
        moodTags = emptySet(),
        energy = 50,
        vocal = 50,
        replayScore = 50,
        cacheScore = 50,
        accentStart = 0xFF111111.toInt(),
        accentEnd = 0xFF222222.toInt(),
        explicit = explicit
    )

    @Test
    fun matchesRemasteredLocalAgainstStandardOnlineTitle() {
        val local = listOf(
            localRow(1L, "Cloudy Now (Remastered)", "Blackfield", "Blackfield", durationMs = 214_000L),
            localRow(2L, "Another Brick in the Wall, Pt. 2 (2011 Remastered Version)", "Pink Floyd", "The Wall", durationMs = 239_000L)
        )

        val m1 = findLocalAudioMatch(onlineTrack(title = "Cloudy Now", artist = "Blackfield", durationMs = 215_000L), local)
        assertNotNull(m1)
        assertEquals(1L, m1!!.id)

        val m2 = findLocalAudioMatch(onlineTrack(title = "Another Brick in the Wall, Pt. 2", artist = "Pink Floyd", durationMs = 240_000L), local)
        assertNotNull(m2)
        assertEquals(2L, m2!!.id)
    }

    @Test
    fun matchesSoundtrackParentheticalQualifier() {
        val local = listOf(
            localRow(
                id = 10L,
                title = "The Line (from the series Arcane League of Legends)",
                artist = "Twenty One Pilots",
                album = "Arcane League of Legends: Season 2",
                durationMs = 195_000L
            )
        )

        val match = findLocalAudioMatch(
            onlineTrack(title = "The Line", artist = "Twenty One Pilots", durationMs = 197_000L),
            local
        )
        assertNotNull(match)
        assertEquals(10L, match!!.id)
    }

    @Test
    fun matchesWithinRelaxedDurationTolerance() {
        val local = listOf(
            localRow(20L, "Creep", "Radiohead", "Pablo Honey", durationMs = 238_000L)
        )

        // 5s difference (common between YouTube/Apple Music and local MP3/FLAC)
        val match = findLocalAudioMatch(
            onlineTrack(title = "Creep", artist = "Radiohead", album = "Best Of", durationMs = 243_000L),
            local
        )
        assertNotNull(match)
        assertEquals(20L, match!!.id)

        // 20s difference should still be rejected
        val tooFar = findLocalAudioMatch(
            onlineTrack(title = "Creep", artist = "Radiohead", album = "Best Of", durationMs = 258_000L),
            local
        )
        assertNull(tooFar)
    }

    @Test
    fun matchesWhenOnlineDurationIsUnknown() {
        val local = listOf(
            localRow(30L, "Karma Police", "Radiohead", "OK Computer", durationMs = 264_000L),
            localRow(31L, "Intro", "The xx", "xx", durationMs = 127_000L)
        )

        // Chart/editorial track with durationMs == 0 and no album still matches
        val match = findLocalAudioMatch(
            onlineTrack(title = "Karma Police", artist = "Radiohead", album = "", durationMs = 0L),
            local
        )
        assertNotNull(match)
        assertEquals(30L, match!!.id)

        // Generic title "Intro" without album match and without duration should NOT falsely match
        val genericMiss = findLocalAudioMatch(
            onlineTrack(title = "Intro", artist = "The xx", album = "", durationMs = 0L),
            local
        )
        assertNull(genericMiss)
    }

    @Test
    fun matchesPersianAndArabicScriptVariants() {
        val local = listOf(
            // Persian yeh/kaf + ZWNJ
            localRow(40L, "می\u200Cخواهم تو را", "رضا مرتضوی", durationMs = 240_000L)
        )

        // Arabic yeh/kaf + regular space
        val match = findLocalAudioMatch(
            onlineTrack(title = "مي خواهم تو را", artist = "رضا مرتضوي", durationMs = 241_000L),
            local
        )
        assertNotNull(match)
        assertEquals(40L, match!!.id)
    }

    @Test
    fun stillRejectsLiveRemixAndAcousticMismatches() {
        val local = listOf(
            localRow(50L, "Creep (Acoustic)", "Radiohead", durationMs = 238_000L),
            localRow(51L, "Creep (Live)", "Radiohead", durationMs = 238_000L),
            localRow(52L, "Creep (Remix)", "Radiohead", durationMs = 238_000L)
        )

        val studioQuery = onlineTrack(title = "Creep", artist = "Radiohead", durationMs = 238_000L)
        assertNull(findLocalAudioMatch(studioQuery, local))
    }
}
