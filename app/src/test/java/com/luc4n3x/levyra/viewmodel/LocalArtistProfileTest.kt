package com.luc4n3x.levyra.viewmodel

import com.luc4n3x.levyra.domain.ArtistProfile
import com.luc4n3x.levyra.domain.ArtistRelease
import com.luc4n3x.levyra.domain.DownloadedTrack
import com.luc4n3x.levyra.domain.ReleaseType
import com.luc4n3x.levyra.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalArtistProfileTest {

    private fun testTrack(
        id: String,
        title: String,
        artist: String,
        album: String = "",
        thumbnailUrl: String = "",
        streamUrl: String = ""
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        streamUrl = streamUrl,
        videoUrl = "",
        thumbnailUrl = thumbnailUrl,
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
    fun `buildLocalArtistProfile aggregates local songs downloads and albums immediately`() {
        val localSongs = listOf(
            testTrack(id = "l1", title = "Intro", artist = "Daft Punk", album = "Discovery", thumbnailUrl = "art://1"),
            testTrack(id = "l2", title = "Aerodynamic", artist = "Daft Punk & Friends", album = "Discovery", thumbnailUrl = "art://2")
        )
        val downloads = listOf(
            DownloadedTrack(
                id = 1L,
                trackId = "d1",
                title = "Instant Crush",
                artist = "Daft Punk feat. Julian Casablancas",
                album = "Random Access Memories",
                durationMs = 300_000L,
                fileName = "instant.m4a",
                uri = "content://downloads/1",
                mimeType = "audio/mp4",
                embeddedMetadata = true,
                savedAt = 100L,
                artworkUrl = "art://3"
            )
        )

        val profile = buildLocalArtistProfile(
            artistName = "Daft Punk",
            browseId = "",
            artworkHint = "",
            localSongs = localSongs,
            downloads = downloads,
            accentStart = 1,
            accentEnd = 2
        )

        assertNotNull(profile)
        assertEquals(3, profile!!.topSongs.size)
        assertEquals(2, profile.albums.size)
        assertEquals("art://1", profile.thumbnailUrl)
    }

    @Test
    fun `mergeLocalAndRemoteArtistProfile keeps local songs first and merges remote enrichment`() {
        val local = ArtistProfile(
            browseId = "",
            name = "Daft Punk",
            subscribers = "",
            monthlyListeners = "",
            thumbnailUrl = "art://local",
            bannerUrl = "art://local",
            topSongs = listOf(testTrack(id = "l1", title = "One More Time", artist = "Daft Punk", streamUrl = "file:///a.mp3")),
            albums = listOf(ArtistRelease("", "Discovery", "Daft Punk", "art://local", "", releaseType = ReleaseType.Album)),
            singles = emptyList(),
            accentStart = 1,
            accentEnd = 2
        )
        val remote = ArtistProfile(
            browseId = "UC123",
            name = "Daft Punk",
            subscribers = "10M",
            monthlyListeners = "25M",
            thumbnailUrl = "https://remote/portrait.jpg",
            bannerUrl = "https://remote/banner.jpg",
            topSongs = listOf(
                testTrack(id = "r1", title = "One More Time", artist = "Daft Punk"),
                testTrack(id = "r2", title = "Get Lucky", artist = "Daft Punk")
            ),
            albums = listOf(
                ArtistRelease("MPRE1", "Discovery", "Daft Punk", "https://remote/disc.jpg", "2001", releaseType = ReleaseType.Album),
                ArtistRelease("MPRE2", "Homework", "Daft Punk", "https://remote/hw.jpg", "1997", releaseType = ReleaseType.Album)
            ),
            singles = emptyList(),
            accentStart = 3,
            accentEnd = 4
        )

        val merged = mergeLocalAndRemoteArtistProfile(local, remote)
        assertEquals("UC123", merged.browseId)
        assertEquals("https://remote/portrait.jpg", merged.thumbnailUrl)
        assertEquals(listOf("l1", "r2"), merged.topSongs.map { it.id })
        assertTrue(merged.albums.any { it.browseId == "MPRE1" && it.title == "Discovery" })
        assertEquals(2, merged.albums.size)
    }
}
