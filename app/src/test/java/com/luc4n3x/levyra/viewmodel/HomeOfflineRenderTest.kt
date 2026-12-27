package com.luc4n3x.levyra.viewmodel

import com.luc4n3x.levyra.data.HomeOfflineContent
import com.luc4n3x.levyra.domain.AlbumHit
import com.luc4n3x.levyra.domain.DownloadedTrack
import com.luc4n3x.levyra.domain.HomeSection
import com.luc4n3x.levyra.domain.Playlist
import com.luc4n3x.levyra.domain.SpeedDial
import com.luc4n3x.levyra.domain.Track
import com.luc4n3x.levyra.ui.filterSpeedDialForLocalMode
import com.luc4n3x.levyra.ui.filterSpeedDialPinsForHome
import com.luc4n3x.levyra.ui.i18n.LevyraStrings
import com.luc4n3x.levyra.ui.resolveHomeNoticeSpec
import com.luc4n3x.levyra.ui.resolveLocalModeEmptyState
import com.luc4n3x.levyra.ui.shouldShowHomeGenreChips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeOfflineRenderTest {
    private val cachedSection = HomeSection("Quick picks", listOf(track("aaaaaaaaaaa")))

    @Test
    fun offlineHomeExposesLocalSectionsBuiltFromExistingStores() {
        val snapshot = buildHomeRenderSnapshot(offlineState())

        val offlineContent = snapshot.derived.offlineContent
        assertEquals(listOf("bbbbbbbbbbb"), offlineContent.downloads.map { it.id })
        assertEquals(listOf("offline-playlist"), offlineContent.playlists.map { it.id })
        assertEquals(listOf("ccccccccccc"), offlineContent.favorites.map { it.id })
        assertEquals(listOf("ddddddddddd"), offlineContent.recentlyPlayed.map { it.id })
    }

    @Test
    fun offlineHomeKeepsValidCachedRemoteContent() {
        val snapshot = buildHomeRenderSnapshot(offlineState())

        assertEquals(listOf(cachedSection), snapshot.state.homeSections)
        assertTrue(snapshot.derived.contentAvailability.hasUsableContent)
    }

    @Test
    fun onlineHomeBuildsNoOfflineSections() {
        val snapshot = buildHomeRenderSnapshot(offlineState().copy(isDeviceOffline = false))

        assertTrue(snapshot.derived.offlineContent.isEmpty)
        assertEquals(listOf(cachedSection), snapshot.state.homeSections)
    }

    @Test
    fun returningOnlineDropsTheOfflineSectionsAgain() {
        val offline = buildHomeRenderSnapshot(offlineState())
        val online = buildHomeRenderSnapshot(offlineState().copy(isDeviceOffline = false), offline)

        assertFalse(offline.derived.offlineContent.isEmpty)
        assertTrue(online.derived.offlineContent.isEmpty)
    }

    @Test
    fun homeRenderSnapshotReactsToConnectivityChanges() {
        val offline = buildHomeRenderSnapshot(offlineState())
        val online = buildHomeRenderSnapshot(offlineState().copy(isDeviceOffline = false))

        assertFalse(sameHomeRenderSnapshot(offline, online))
    }

    @Test
    fun frozenHomeRecoversWhenTheNetworkReturns() {
        val previous = buildHomeRenderSnapshot(offlineState())

        val frozen = buildStableHomeRenderSnapshot(
            state = offlineState().copy(isDeviceOffline = false),
            previous = previous,
            freezeContent = true
        )

        assertFalse(frozen.state.isDeviceOffline)
        assertTrue(frozen.derived.offlineContent.isEmpty)
    }

    @Test
    fun frozenHomeShowsOfflineContentWhenTheNetworkDrops() {
        val previous = buildHomeRenderSnapshot(offlineState().copy(isDeviceOffline = false))

        val frozen = buildStableHomeRenderSnapshot(
            state = offlineState(),
            previous = previous,
            freezeContent = true
        )

        assertTrue(frozen.state.isDeviceOffline)
        assertFalse(frozen.derived.offlineContent.isEmpty)
    }

    @Test
    fun localModeOnlineUsesLocalModeBannerHidesGenreChipsAndFiltersSpeedDial() {
        val strings = LevyraStrings.forCode("en")
        val notice = resolveHomeNoticeSpec(
            deviceOffline = false,
            localMode = true,
            strings = strings
        )

        assertNotNull(notice)
        assertTrue(notice!!.isLocalMode)
        assertEquals(strings.localModeTitle, notice.title)
        assertEquals(strings.localModeHomeMessage, notice.message)
        assertEquals(strings.localModeTurnOff, notice.actionLabel)
        assertFalse(notice.showOpenDownloads)
        assertFalse(notice.title.contains("offline", ignoreCase = true))
        assertFalse(notice.message.contains("offline", ignoreCase = true))

        assertFalse(shouldShowHomeGenreChips(localMode = true))
        assertTrue(shouldShowHomeGenreChips(localMode = false))

        val localTrack = track("local:1").copy(streamUrl = "content://media/external/audio/1")
        val downloadedTrack = track("dl-track-1")
        val remoteTrack = track("remote-only-1")
        val localPlaylist = Playlist(
            id = "pl-local",
            name = "Local Mix",
            coverUrl = "",
            tracks = listOf(localTrack),
            createdAt = 1L,
            updatedAt = 2L
        )
        val remotePlaylist = Playlist(
            id = "pl-remote",
            name = "Remote Mix",
            coverUrl = "",
            tracks = listOf(remoteTrack),
            createdAt = 1L,
            updatedAt = 2L
        )
        val pins = listOfNotNull(
            SpeedDial.song(localTrack, 1L),
            SpeedDial.song(downloadedTrack, 2L),
            SpeedDial.song(remoteTrack, 3L),
            SpeedDial.album(AlbumHit(title = "Album", artist = "Artist", year = "2026", thumbnailUrl = "", query = "Album Artist", browseId = "MPREb_1"), 4L),
            SpeedDial.artist(name = "Artist", browseId = "UC123", artworkUrl = "", now = 5L),
            SpeedDial.playlist(localPlaylist, 6L),
            SpeedDial.playlist(remotePlaylist, 7L)
        )

        val filtered = filterSpeedDialForLocalMode(
            pins = pins,
            localMode = true,
            locallyPlayableIds = setOf("local:1", "pl-local"),
            locallyPlayableIdentities = setOf("title dl-track-1|artist dl-track-1")
        )

        assertEquals(listOf("local:1", "dl-track-1", "pl-local"), filtered.map { it.targetId })
        assertEquals(pins, filterSpeedDialForLocalMode(pins, false, emptySet(), emptySet()))
    }

    @Test
    fun localModeEmptyContentExposesScanAndTurnOffActionsWhileOfflineHomeStaysIntact() {
        val strings = LevyraStrings.forCode("en")
        val emptySpec = resolveLocalModeEmptyState(
            deviceOffline = false,
            localMode = true,
            offlineContent = HomeOfflineContent.Empty,
            strings = strings
        )

        assertNotNull(emptySpec)
        assertEquals(strings.localModeEmptyTitle, emptySpec!!.title)
        assertEquals(strings.localModeEmptySubtitle, emptySpec.subtitle)
        assertEquals(strings.localModeScanAction, emptySpec.scanActionLabel)
        assertEquals(strings.localModeTurnOff, emptySpec.turnOffActionLabel)

        val nonEmpty = HomeOfflineContent(localTracks = listOf(track("local:1")))
        assertNull(resolveLocalModeEmptyState(false, true, nonEmpty, strings))
        assertNull(resolveLocalModeEmptyState(true, false, HomeOfflineContent.Empty, strings))

        val offlineNotice = resolveHomeNoticeSpec(
            deviceOffline = true,
            localMode = false,
            strings = strings
        )
        assertNotNull(offlineNotice)
        assertFalse(offlineNotice!!.isLocalMode)
        assertEquals(strings.offlineHomeTitle, offlineNotice.title)
        assertEquals(strings.offlineHomeMessage, offlineNotice.message)
        assertEquals(strings.offlineHomeRetry, offlineNotice.actionLabel)
        assertTrue(offlineNotice.showOpenDownloads)
    }

    @Test
    fun offlineAndLocalModeTogetherPrioritizeLocalModeNoticeAndEmptyState() {
        val strings = LevyraStrings.forCode("en")
        val notice = resolveHomeNoticeSpec(
            deviceOffline = true,
            localMode = true,
            strings = strings
        )

        assertNotNull(notice)
        assertTrue(notice!!.isLocalMode)
        assertEquals(strings.localModeTitle, notice.title)
        assertEquals(strings.localModeTurnOff, notice.actionLabel)
        assertFalse(notice.showOpenDownloads)

        val emptySpec = resolveLocalModeEmptyState(
            deviceOffline = true,
            localMode = true,
            offlineContent = HomeOfflineContent.Empty,
            strings = strings
        )
        assertNotNull(emptySpec)
        assertEquals(strings.localModeEmptyTitle, emptySpec!!.title)
    }

    @Test
    fun onlineWithoutLocalModeShowsNoHomeNotice() {
        val strings = LevyraStrings.forCode("en")
        assertNull(resolveHomeNoticeSpec(deviceOffline = false, localMode = false, strings = strings))
    }

    @Test
    fun filterSpeedDialPinsForHomeIgnoresUnplayableEntriesAndAcceptsDirectLocalUris() {
        val unplayableLocal = track("loc-bad").copy(streamUrl = "   ")
        val directFileTrack = track("direct-file").copy(streamUrl = "file:///storage/emulated/0/Music/direct.flac")
        val remoteMetaMatch = track("remote-id-1").copy(title = "Saved Song", artist = "Saved Artist")
        val unplayableDownload = download().copy(id = 2L, trackId = "dl-bad", title = "Broken", artist = "Artist", uri = "   ")
        val validDownload = download().copy(id = 3L, trackId = "dl-valid", title = "  saved song ", artist = "SAVED ARTIST")
        val localPlaylist = Playlist(
            id = "pl-local",
            name = "Local Mix",
            coverUrl = "",
            tracks = listOf(directFileTrack),
            createdAt = 1L,
            updatedAt = 2L
        )
        val remotePlaylist = Playlist(
            id = "pl-remote",
            name = "Cloud Mix",
            coverUrl = "",
            tracks = listOf(track("remote-only")),
            createdAt = 1L,
            updatedAt = 2L
        )

        val pins = listOfNotNull(
            SpeedDial.song(unplayableLocal, 1L),
            SpeedDial.song(directFileTrack, 2L),
            SpeedDial.song(remoteMetaMatch, 3L),
            SpeedDial.song(track("dl-bad"), 4L),
            SpeedDial.playlist(localPlaylist, 5L),
            SpeedDial.playlist(remotePlaylist, 6L),
            SpeedDial.artist(name = "Artist", browseId = "UC999", artworkUrl = "", now = 7L)
        )

        val filtered = filterSpeedDialPinsForHome(
            pins = pins,
            localMode = true,
            localSongs = listOf(unplayableLocal),
            downloads = listOf(unplayableDownload, validDownload),
            localPlaylists = listOf(localPlaylist)
        )

        assertEquals(listOf("direct-file", "remote-id-1", "pl-local"), filtered.map { it.targetId })
    }

    @Test
    fun homeRenderSnapshotReactsToLocalModeToggleIncludingWhenFrozen() {
        val onlineStandard = offlineState().copy(isDeviceOffline = false).withLocalMode(false)
        val onlineLocalMode = onlineStandard.withLocalMode(true)

        val standardSnapshot = buildHomeRenderSnapshot(onlineStandard)
        val localSnapshot = buildHomeRenderSnapshot(onlineLocalMode, standardSnapshot)

        assertTrue(standardSnapshot.derived.offlineContent.isEmpty)
        assertFalse(localSnapshot.derived.offlineContent.isEmpty)
        assertFalse(sameHomeRenderSnapshot(standardSnapshot, localSnapshot))

        val frozenToLocal = buildStableHomeRenderSnapshot(
            state = onlineLocalMode,
            previous = standardSnapshot,
            freezeContent = true
        )
        assertTrue(frozenToLocal.state.localMode)
        assertFalse(frozenToLocal.derived.offlineContent.isEmpty)

        val frozenBackToStandard = buildStableHomeRenderSnapshot(
            state = onlineStandard,
            previous = frozenToLocal,
            freezeContent = true
        )
        assertFalse(frozenBackToStandard.state.localMode)
        assertTrue(frozenBackToStandard.derived.offlineContent.isEmpty)
    }

    private fun offlineState(): LevyraUiState = LevyraUiState(
        isDeviceOffline = true,
        homeSections = listOf(cachedSection),
        tracks = cachedSection.tracks,
        downloads = listOf(download()),
        playlists = listOf(
            Playlist(
                id = "offline-playlist",
                name = "Saved",
                coverUrl = "",
                tracks = listOf(track("bbbbbbbbbbb")),
                createdAt = 1_000L,
                updatedAt = 2_000L
            )
        ),
        favorites = listOf(track("ccccccccccc")),
        recentListens = listOf(track("ddddddddddd"))
    )

    private fun download(): DownloadedTrack = DownloadedTrack(
        id = 1L,
        trackId = "bbbbbbbbbbb",
        title = "Title bbbbbbbbbbb",
        artist = "Artist bbbbbbbbbbb",
        album = "Album bbbbbbbbbbb",
        durationMs = 180_000L,
        fileName = "title.m4a",
        uri = "content://levyra/bbbbbbbbbbb",
        mimeType = "audio/mp4",
        embeddedMetadata = true,
        savedAt = 1_000L
    )

    private fun track(id: String): Track = Track(
        id = id,
        title = "Title $id",
        artist = "Artist $id",
        album = "Album $id",
        durationMs = 180_000L,
        streamUrl = "",
        videoUrl = "https://music.youtube.com/watch?v=$id",
        thumbnailUrl = "https://example.com/$id.jpg",
        largeThumbnailUrl = "https://example.com/$id.jpg",
        source = "YouTube Music",
        moodTags = emptySet(),
        energy = 50,
        vocal = 50,
        replayScore = 50,
        cacheScore = 0,
        accentStart = 0,
        accentEnd = 0
    )
}
