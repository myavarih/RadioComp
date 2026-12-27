package com.luc4n3x.levyra.data

import com.luc4n3x.levyra.domain.DownloadedTrack
import com.luc4n3x.levyra.domain.Playlist
import com.luc4n3x.levyra.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeOfflineExperienceTest {
    @Test
    fun offlineDeviceSelectsTheOfflineHome() {
        assertTrue(HomeOfflinePolicy.showOfflineHome(deviceOffline = true))
        assertFalse(HomeOfflinePolicy.shouldAttemptRemoteRefresh(deviceOffline = true))
    }

    @Test
    fun backendFailureWithConnectivityIsNotTreatedAsDeviceOffline() {
        assertFalse(HomeOfflinePolicy.showOfflineHome(deviceOffline = false))
        assertTrue(HomeOfflinePolicy.shouldAttemptRemoteRefresh(deviceOffline = false))
        assertEquals(
            "Home unavailable",
            HomeOfflinePolicy.homeErrorAfterRemoteFailure(deviceOffline = false, fallback = "Home unavailable")
        )
    }

    @Test
    fun remotePlaceholdersNeverStayPendingWhenClearlyOffline() {
        assertFalse(HomeOfflinePolicy.remoteLoading(requested = true, deviceOffline = true))
        assertTrue(HomeOfflinePolicy.remoteLoading(requested = true, deviceOffline = false))
        assertFalse(HomeOfflinePolicy.shouldAttemptRemoteRefresh(deviceOffline = true))
    }

    @Test
    fun remoteFailureKeepsTheErrorOnlyWhenConnectivityExists() {
        assertNull(
            HomeOfflinePolicy.homeErrorAfterRemoteFailure(deviceOffline = true, fallback = "Home unavailable")
        )
        assertEquals(
            "Home unavailable",
            HomeOfflinePolicy.homeErrorAfterRemoteFailure(deviceOffline = false, fallback = "Home unavailable")
        )
    }

    @Test
    fun recoveryRunsOnlyOnTheOfflineToOnlineTransition() {
        assertTrue(HomeOfflinePolicy.shouldRecoverOnReconnect(previousOffline = true, deviceOffline = false))
        assertFalse(HomeOfflinePolicy.shouldRecoverOnReconnect(previousOffline = false, deviceOffline = false))
        assertFalse(HomeOfflinePolicy.shouldRecoverOnReconnect(previousOffline = true, deviceOffline = true))
    }

    @Test
    fun offlineContentExposesEveryAvailableLocalSection() {
        val favorite = track("fav1", "Fade", "Kanye")
        val recent = track("rec1", "Blue", "Joni")
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            downloads = listOf(download(1L, "dl1", "Fade", "Kanye")),
            playlists = listOf(playlist("p1", listOf(track("dl1", "Fade", "Kanye")))),
            favorites = listOf(favorite),
            recentListens = listOf(recent),
            artworkPool = listOf(favorite, recent)
        )

        assertEquals(listOf("dl1"), content.downloads.map { it.id })
        assertEquals(listOf("p1"), content.playlists.map { it.id })
        assertEquals(listOf("fav1"), content.favorites.map { it.id })
        assertEquals(listOf("rec1"), content.recentlyPlayed.map { it.id })
        assertFalse(content.isEmpty)
    }

    @Test
    fun offlineDownloadsBecomePlayableLocalTracks() {
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            downloads = listOf(download(1L, "dl1", "Fade", "Kanye")),
            playlists = emptyList(),
            favorites = emptyList(),
            recentListens = emptyList(),
            artworkPool = emptyList()
        )

        val offlineTrack = content.downloads.single()
        assertEquals("content://levyra/dl1", offlineTrack.streamUrl)
        assertEquals("Offline", offlineTrack.source)
        assertTrue(offlineTrack.hasPlayableStream)
    }

    @Test
    fun offlineDownloadsReuseKnownArtworkWhenAvailable() {
        val known = track("dl1", "Fade", "Kanye")
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            downloads = listOf(download(1L, "", "Fade", "Kanye")),
            playlists = emptyList(),
            favorites = emptyList(),
            recentListens = listOf(known),
            artworkPool = listOf(known)
        )

        assertEquals(known.thumbnailUrl, content.downloads.single().thumbnailUrl)
    }

    @Test
    fun downloadsWithoutStorageUriAreNotSurfaced() {
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            downloads = listOf(download(1L, "dl1", "Fade", "Kanye").copy(uri = "")),
            playlists = emptyList(),
            favorites = emptyList(),
            recentListens = emptyList(),
            artworkPool = emptyList()
        )

        assertTrue(content.downloads.isEmpty())
        assertTrue(content.isEmpty)
    }

    @Test
    fun playlistsWithoutDownloadedTracksAreNotSurfaced() {
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            downloads = listOf(download(1L, "dl1", "Fade", "Kanye")),
            playlists = listOf(playlist("p1", listOf(track("other", "Blue", "Joni")))),
            favorites = emptyList(),
            recentListens = emptyList(),
            artworkPool = emptyList()
        )

        assertTrue(content.playlists.isEmpty())
    }

    @Test
    fun hiddenPlaylistsStayHiddenOffline() {
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            downloads = listOf(download(1L, "dl1", "Fade", "Kanye")),
            playlists = listOf(playlist("p1", listOf(track("dl1", "Fade", "Kanye"))).copy(hidden = true)),
            favorites = emptyList(),
            recentListens = emptyList(),
            artworkPool = emptyList()
        )

        assertTrue(content.playlists.isEmpty())
    }

    @Test
    fun onlineDeviceBuildsNoOfflineContent() {
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = false,
            downloads = listOf(download(1L, "dl1", "Fade", "Kanye")),
            playlists = listOf(playlist("p1", listOf(track("dl1", "Fade", "Kanye")))),
            favorites = listOf(track("fav1", "Blue", "Joni")),
            recentListens = listOf(track("rec1", "Help", "Beatles")),
            artworkPool = emptyList()
        )

        assertTrue(content.isEmpty)
    }

    @Test
    fun offlineShelvesStayBounded() {
        val downloads = (1..80).map { index -> download(index.toLong(), "dl$index", "Song $index", "Artist $index") }
        val favorites = (1..80).map { index -> track("fav$index", "Fav $index", "Artist $index") }

        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            downloads = downloads,
            playlists = emptyList(),
            favorites = favorites,
            recentListens = emptyList(),
            artworkPool = emptyList()
        )

        assertEquals(HomeOfflineContentBuilder.SHELF_LIMIT, content.downloads.size)
        assertEquals(HomeOfflineContentBuilder.SHELF_LIMIT, content.favorites.size)
    }

    @Test
    fun localModeSelectsLocalHomeAndBlocksRemoteRefresh() {
        assertTrue(HomeOfflinePolicy.showOfflineHome(deviceOffline = false, localMode = true))
        assertFalse(HomeOfflinePolicy.shouldAttemptRemoteRefresh(deviceOffline = false, localMode = true))
        assertFalse(HomeOfflinePolicy.remoteLoading(requested = true, deviceOffline = false, localMode = true))
        assertNull(HomeOfflinePolicy.homeErrorAfterRemoteFailure(deviceOffline = false, fallback = "err", localMode = true))
        assertFalse(HomeOfflinePolicy.shouldRecoverOnReconnect(previousOffline = true, deviceOffline = false, localMode = true))
    }

    @Test
    fun disablingLocalModeRefreshesOnlyWhenOnline() {
        assertTrue(
            HomeOfflinePolicy.shouldRefreshOnLocalModeDisabled(
                previousLocalMode = true,
                localMode = false,
                deviceOffline = false
            )
        )
        assertFalse(
            HomeOfflinePolicy.shouldRefreshOnLocalModeDisabled(
                previousLocalMode = true,
                localMode = false,
                deviceOffline = true
            )
        )
        assertFalse(
            HomeOfflinePolicy.shouldRefreshOnLocalModeDisabled(
                previousLocalMode = false,
                localMode = true,
                deviceOffline = false
            )
        )
        assertFalse(
            HomeOfflinePolicy.shouldRefreshOnLocalModeDisabled(
                previousLocalMode = false,
                localMode = false,
                deviceOffline = false
            )
        )
        assertFalse(
            HomeOfflinePolicy.shouldRefreshOnLocalModeDisabled(
                previousLocalMode = true,
                localMode = true,
                deviceOffline = false
            )
        )
    }

    @Test
    fun localModeCombinesDeviceAudioAndDownloadsWithoutDuplicates() {
        val deviceOverlap = track("loc1", "Fade", "Kanye").copy(streamUrl = "content://media/external/audio/1")
        val deviceUnique = track("loc2", "Motion", "Radiohead").copy(streamUrl = "content://media/external/audio/2")
        val deviceUnplayable = track("loc3", "Unplayable", "Artist").copy(streamUrl = "")

        val content = HomeOfflineContentBuilder.build(
            deviceOffline = false,
            localMode = true,
            localSongs = listOf(deviceOverlap, deviceUnique, deviceUnplayable),
            downloads = listOf(
                download(1L, "dl1", "Fade", "Kanye"),
                download(2L, "dl2", "Pyramids", "Frank Ocean")
            ),
            playlists = emptyList(),
            favorites = emptyList(),
            recentListens = emptyList(),
            artworkPool = emptyList()
        )

        assertEquals(listOf("loc1", "loc2"), content.localTracks.map { it.id })
        assertEquals(listOf("dl2"), content.downloads.map { it.id })
        assertFalse(content.isEmpty)

        val localOnlyContent = HomeOfflineContentBuilder.build(
            deviceOffline = false,
            localMode = true,
            localSongs = listOf(deviceUnique),
            downloads = emptyList(),
            playlists = emptyList(),
            favorites = emptyList(),
            recentListens = emptyList(),
            artworkPool = emptyList()
        )
        assertEquals(listOf("loc2"), localOnlyContent.localTracks.map { it.id })
        assertTrue(localOnlyContent.downloads.isEmpty())
        assertFalse(localOnlyContent.isEmpty)
    }

    @Test
    fun localModeFiltersFavoritesRecentsAndPlaylistsToLocallyPlayableItems() {
        val localTrack = track("loc1", "Motion", "Radiohead").copy(streamUrl = "content://media/external/audio/1")
        val downloadedTrack = download(1L, "dl1", "Fade", "Kanye")
        val remoteFav = track("remote-fav", "Remote Song", "Remote Artist")
        val remoteRecent = track("remote-rec", "Another Remote", "Other Artist")
        val remoteInPlaylist = track("remote-pl", "Cloud Track", "Cloud Artist")

        val content = HomeOfflineContentBuilder.build(
            deviceOffline = false,
            localMode = true,
            localSongs = listOf(localTrack),
            downloads = listOf(downloadedTrack),
            playlists = listOf(
                playlist("p1", listOf(track("dl1", "Fade", "Kanye"), remoteInPlaylist)),
                playlist("p2", listOf(localTrack)),
                playlist("p3", listOf(remoteFav))
            ),
            favorites = listOf(localTrack, remoteFav, track("dl1", "Fade", "Kanye")),
            recentListens = listOf(remoteRecent, track("dl1", "Fade", "Kanye"), track("loc-match", "Motion", "Radiohead")),
            artworkPool = emptyList()
        )

        assertEquals(listOf("loc1", "dl1"), content.favorites.map { it.id })
        assertEquals("content://levyra/dl1", content.favorites.first { it.id == "dl1" }.streamUrl)
        assertEquals(listOf("dl1", "loc-match"), content.recentlyPlayed.map { it.id })
        assertEquals("content://media/external/audio/1", content.recentlyPlayed.first { it.id == "loc-match" }.streamUrl)
        assertEquals(listOf("p1", "p2"), content.playlists.map { it.id })
        assertEquals(
            listOf("dl1", "remote-pl"),
            content.playlists.first { it.id == "p1" }.tracks.map { it.id }
        )
    }

    @Test
    fun trueOfflineWithoutLocalModePreservesExistingUnfilteredFavoritesAndRecents() {
        val remoteFav = track("remote-fav", "Remote Song", "Remote Artist")
        val remoteRecent = track("remote-rec", "Another Remote", "Other Artist")

        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            localMode = false,
            localSongs = listOf(track("loc1", "Motion", "Radiohead").copy(streamUrl = "content://media/external/audio/1")),
            downloads = listOf(download(1L, "dl1", "Fade", "Kanye")),
            playlists = emptyList(),
            favorites = listOf(remoteFav),
            recentListens = listOf(remoteRecent),
            artworkPool = emptyList()
        )

        assertTrue(content.localTracks.isEmpty())
        assertEquals(listOf("remote-fav"), content.favorites.map { it.id })
        assertEquals(listOf("remote-rec"), content.recentlyPlayed.map { it.id })
    }

    @Test
    fun offlineAndLocalModeCombinedAppliesLocalModeFilteringAndBlocksRemoteRefresh() {
        assertTrue(HomeOfflinePolicy.showOfflineHome(deviceOffline = true, localMode = true))
        assertFalse(HomeOfflinePolicy.shouldAttemptRemoteRefresh(deviceOffline = true, localMode = true))
        assertFalse(HomeOfflinePolicy.remoteLoading(requested = true, deviceOffline = true, localMode = true))
        assertNull(HomeOfflinePolicy.homeErrorAfterRemoteFailure(deviceOffline = true, fallback = "err", localMode = true))

        val localTrack = track("loc1", "Motion", "Radiohead").copy(streamUrl = "content://media/external/audio/1")
        val remoteOnly = track("remote1", "Cloud Song", "Cloud Artist")
        val content = HomeOfflineContentBuilder.build(
            deviceOffline = true,
            localMode = true,
            localSongs = listOf(localTrack),
            downloads = emptyList(),
            playlists = emptyList(),
            favorites = listOf(remoteOnly, localTrack),
            recentListens = listOf(remoteOnly),
            artworkPool = emptyList()
        )

        assertEquals(listOf("loc1"), content.localTracks.map { it.id })
        assertEquals(listOf("loc1"), content.favorites.map { it.id })
        assertTrue(content.recentlyPlayed.isEmpty())
    }

    @Test
    fun localModeSkipsWhitespaceUrisAndResolvesBlankTrackIdDownloadsByNormalizedMetadata() {
        val whitespaceLocal = track("loc-bad", "Broken Local", "Artist").copy(streamUrl = "   \t  ")
        val whitespaceDownload = download(1L, "dl-bad", "Broken DL", "Artist").copy(uri = "   ")
        val blankIdDownload = download(7L, "", "  Fade  ", "  KANYE ")
        val remoteFavorite = track("remote-id", "fade", "kanye").copy(
            streamUrl = "https://example.com/stream",
            videoUrl = "https://music.youtube.com/watch?v=remote-id",
            thumbnailUrl = "",
            largeThumbnailUrl = ""
        )
        val artworkSource = track("art-1", "Fade", "Kanye")

        val content = HomeOfflineContentBuilder.build(
            deviceOffline = false,
            localMode = true,
            localSongs = listOf(whitespaceLocal),
            downloads = listOf(whitespaceDownload, blankIdDownload),
            playlists = emptyList(),
            favorites = listOf(remoteFavorite),
            recentListens = emptyList(),
            artworkPool = listOf(artworkSource)
        )

        assertTrue(content.localTracks.isEmpty())
        assertEquals(listOf("offline-7"), content.downloads.map { it.id })
        val resolvedFav = content.favorites.single()
        assertEquals("content://levyra/7", resolvedFav.streamUrl)
        assertEquals("", resolvedFav.videoUrl)
        assertEquals(artworkSource.thumbnailUrl, resolvedFav.thumbnailUrl)
        assertEquals(artworkSource.largeThumbnailUrl, resolvedFav.largeThumbnailUrl)
    }

    @Test
    fun localModePreservesDirectFileAndPathStreamUrisWithoutOverwriting() {
        val fileTrack = track("loc-file", "Local File", "Artist").copy(
            streamUrl = "file:///storage/emulated/0/Music/local.flac",
            videoUrl = ""
        )
        val pathTrack = track("loc-path", "Path File", "Artist").copy(
            streamUrl = "/storage/emulated/0/Music/path.mp3",
            videoUrl = ""
        )
        val downloadWithSameMeta = download(1L, "dl-1", "Local File", "Artist")

        val content = HomeOfflineContentBuilder.build(
            deviceOffline = false,
            localMode = true,
            localSongs = listOf(fileTrack, pathTrack),
            downloads = listOf(downloadWithSameMeta),
            playlists = emptyList(),
            favorites = listOf(fileTrack, pathTrack),
            recentListens = emptyList(),
            artworkPool = emptyList()
        )

        assertEquals(listOf("loc-file", "loc-path"), content.favorites.map { it.id })
        assertEquals("file:///storage/emulated/0/Music/local.flac", content.favorites[0].streamUrl)
        assertEquals("/storage/emulated/0/Music/path.mp3", content.favorites[1].streamUrl)
    }

    @Test
    fun localModeHidesHiddenPlaylistsAndEnforcesShelfAndPlaylistBounds() {
        val localSongs = (1..40).map { index ->
            track("loc-$index", "Local $index", "Artist $index").copy(
                streamUrl = "content://media/external/audio/$index"
            )
        }
        val downloads = (1..40).map { index ->
            download(index.toLong(), "dl-$index", "Download $index", "Artist $index")
        }
        val hiddenPlaylist = playlist("hidden", listOf(localSongs.first())).copy(hidden = true)
        val visiblePlaylists = (1..20).map { index ->
            playlist("pl-$index", listOf(localSongs.first()))
        }

        val content = HomeOfflineContentBuilder.build(
            deviceOffline = false,
            localMode = true,
            localSongs = localSongs,
            downloads = downloads,
            playlists = listOf(hiddenPlaylist) + visiblePlaylists,
            favorites = localSongs,
            recentListens = localSongs,
            artworkPool = emptyList()
        )

        assertEquals(HomeOfflineContentBuilder.SHELF_LIMIT, content.localTracks.size)
        assertEquals(HomeOfflineContentBuilder.SHELF_LIMIT, content.downloads.size)
        assertEquals(HomeOfflineContentBuilder.SHELF_LIMIT, content.favorites.size)
        assertEquals(HomeOfflineContentBuilder.SHELF_LIMIT, content.recentlyPlayed.size)
        assertEquals(HomeOfflineContentBuilder.PLAYLIST_LIMIT, content.playlists.size)
        assertTrue(content.playlists.none { it.id == "hidden" })
    }

    private fun download(id: Long, trackId: String, title: String, artist: String): DownloadedTrack = DownloadedTrack(
        id = id,
        trackId = trackId,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 180_000L,
        fileName = "$title.m4a",
        uri = "content://levyra/${trackId.ifBlank { id.toString() }}",
        mimeType = "audio/mp4",
        embeddedMetadata = true,
        savedAt = 1_000L
    )

    private fun playlist(id: String, tracks: List<Track>): Playlist = Playlist(
        id = id,
        name = "Playlist $id",
        coverUrl = "",
        tracks = tracks,
        createdAt = 1_000L,
        updatedAt = 2_000L
    )

    private fun track(id: String, title: String, artist: String): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 180_000L,
        streamUrl = "",
        videoUrl = "",
        thumbnailUrl = "https://example.com/$id.jpg",
        largeThumbnailUrl = "https://example.com/$id-large.jpg",
        source = "YouTube Music",
        moodTags = emptySet(),
        energy = 50,
        vocal = 50,
        replayScore = 50,
        cacheScore = 0,
        accentStart = 10,
        accentEnd = 20
    )
}
