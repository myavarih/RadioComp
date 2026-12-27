package com.luc4n3x.levyra.desktop.app.state

import com.luc4n3x.levyra.desktop.core.catalog.CatalogRepository
import com.luc4n3x.levyra.desktop.core.model.CollectionKind
import com.luc4n3x.levyra.desktop.core.model.CollectionRef
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.moods.MoodPlaylist
import com.luc4n3x.levyra.desktop.core.moods.MoodShelf
import com.luc4n3x.levyra.desktop.core.moods.MoodsRepository
import com.luc4n3x.levyra.desktop.core.storage.AppPaths
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore
import com.luc4n3x.levyra.desktop.core.storage.LocalPlaylist
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopLocalHomeTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun builderUnionsLocalAndDownloadsWithoutDuplicatesAndFiltersLibrarySections() {
        val localTrack = Track(
            id = "local:1",
            title = "Midnight City",
            artist = "M83",
            videoUrl = "",
            offlinePath = "/music/midnight.flac"
        )
        val duplicateDownload = Track(
            id = "yt-1",
            title = "  midnight city ",
            artist = "m83",
            videoUrl = "https://music.youtube.com/watch?v=yt-1",
            offlinePath = "/downloads/yt-1.m4a"
        )
        val uniqueDownload = Track(
            id = "yt-2",
            title = "Instant Crush",
            artist = "Daft Punk",
            videoUrl = "https://music.youtube.com/watch?v=yt-2",
            offlinePath = "/downloads/yt-2.m4a"
        )
        val remoteOnlyTrack = Track(
            id = "yt-remote",
            title = "Remote Only",
            artist = "Cloud Artist",
            videoUrl = "https://music.youtube.com/watch?v=yt-remote"
        )
        val mixedPlaylist = LocalPlaylist(
            id = "pl-mixed",
            name = "Mixed",
            createdAt = 1L,
            tracks = listOf(remoteOnlyTrack, uniqueDownload.asLibraryEntry())
        )
        val remoteOnlyPlaylist = LocalPlaylist(
            id = "pl-remote",
            name = "Remote",
            createdAt = 2L,
            tracks = listOf(remoteOnlyTrack)
        )

        val content = DesktopLocalHomeBuilder.build(
            localTracks = listOf(localTrack),
            downloads = listOf(duplicateDownload, uniqueDownload),
            playlists = listOf(mixedPlaylist, remoteOnlyPlaylist),
            favorites = listOf(remoteOnlyTrack, uniqueDownload.asLibraryEntry(), localTrack),
            recentlyPlayed = listOf(remoteOnlyTrack, localTrack, duplicateDownload.asLibraryEntry())
        )

        assertEquals(listOf("local:1"), content.localTracks.map { it.id })
        assertEquals(listOf("yt-2"), content.downloads.map { it.id })
        assertEquals(listOf("pl-mixed"), content.playlists.map { it.id })
        assertEquals(2, content.playlists.single().tracks.size)
        assertEquals(listOf("yt-2", "local:1"), content.favorites.map { it.id })
        assertTrue(content.favorites.all { it.isOffline })
        assertEquals("/downloads/yt-2.m4a", content.favorites.first { it.id == "yt-2" }.offlinePath)
        assertEquals(listOf("local:1"), content.recentlyPlayed.map { it.id })
        assertTrue(content.recentlyPlayed.all { it.isOffline })
    }

    @Test
    fun speedDialFilterHidesRemoteArtistsAndKeepsLocalPlaylistsWhenLocalModeEnabled() {
        val artistPin = CollectionRef("UC1", "Daft Punk", url = "https://music.youtube.com/channel/UC1", kind = CollectionKind.ARTIST)
        val localPlaylistPin = CollectionRef("pl-local", "Road Trip", url = "", kind = CollectionKind.PLAYLIST)
        val remotePlaylistPin = CollectionRef("pl-remote", "Cloud Mix", url = "", kind = CollectionKind.PLAYLIST)

        val filtered = filterSpeedDialForLocalMode(
            pins = listOf(artistPin, localPlaylistPin, remotePlaylistPin),
            localMode = true,
            localPlaylistIds = setOf("pl-local")
        )
        assertEquals(listOf("pl-local"), filtered.map { it.id })

        val unfiltered = filterSpeedDialForLocalMode(
            pins = listOf(artistPin, localPlaylistPin, remotePlaylistPin),
            localMode = false,
            localPlaylistIds = setOf("pl-local")
        )
        assertEquals(3, unfiltered.size)
    }

    @Test
    fun homeFeedControllerSkipsAndCancelsRemoteLoadsInLocalModeAndResumesWhenDisabled() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val curatedCalls = AtomicInteger(0)
        val videoCalls = AtomicInteger(0)
        val inFlightCurated = CompletableDeferred<List<MoodShelf>>()
        var cancelledInFlight = false

        val controller = HomeFeedController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            moods = MoodsRepository(),
            loadCuratedShelves = { _, _ ->
                val call = curatedCalls.incrementAndGet()
                if (call == 1) {
                    try {
                        inFlightCurated.await()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        cancelledInFlight = true
                        throw e
                    }
                } else {
                    listOf(MoodShelf("Focus", listOf(MoodPlaylist("p1", "Deep Focus", "", ""))))
                }
            },
            loadTrendingVideos = { _ ->
                videoCalls.incrementAndGet()
                listOf(Track("v1", "Video", "Artist", videoUrl = "https://youtube.com/watch?v=v1"))
            }
        )

        controller.load(country = "US", languageTag = "en")
        runCurrent()
        assertEquals(1, curatedCalls.get())
        assertEquals(1, videoCalls.get())

        controller.setLocalMode(enabled = true, country = "US", languageTag = "en")
        runCurrent()
        assertTrue(cancelledInFlight)

        controller.load(country = "IT", languageTag = "it")
        runCurrent()
        assertEquals(1, curatedCalls.get())
        assertEquals(1, videoCalls.get())

        controller.setLocalMode(enabled = false, country = "US", languageTag = "en")
        runCurrent()
        assertEquals(2, curatedCalls.get())
        assertEquals(2, videoCalls.get())
        assertFalse(controller.feed.value.curatedShelves.isEmpty())
    }

    @Test
    fun localModeVisibilityAndEmptyStateHelpersMatchLocalModeState() {
        assertFalse(shouldShowDesktopHomeRemoteShelves(localMode = true))
        assertTrue(shouldShowDesktopHomeRemoteShelves(localMode = false))
        assertFalse(shouldShowDesktopHomeGenreChips(localMode = true))
        assertTrue(shouldShowDesktopHomeGenreChips(localMode = false))

        val emptySpec = desktopLocalHomeEmptyState(
            localMode = true,
            content = DesktopLocalHomeContent.Empty,
            title = "No local music yet",
            subtitle = "Add a folder or turn off Local Mode.",
            addFolderLabel = "Add local folder",
            turnOffLabel = "Turn off Local Mode"
        )
        assertEquals(
            DesktopLocalHomeEmptyState(
                title = "No local music yet",
                subtitle = "Add a folder or turn off Local Mode.",
                addFolderLabel = "Add local folder",
                turnOffLabel = "Turn off Local Mode"
            ),
            emptySpec
        )

        val nonEmptyContent = DesktopLocalHomeContent(
            localTracks = listOf(
                Track(
                    id = "local:1",
                    title = "Local Song",
                    artist = "Artist",
                    videoUrl = "",
                    offlinePath = "/music/song.flac"
                )
            )
        )
        assertEquals(
            null,
            desktopLocalHomeEmptyState(
                localMode = true,
                content = nonEmptyContent,
                title = "No local music yet",
                subtitle = "Add a folder or turn off Local Mode.",
                addFolderLabel = "Add local folder",
                turnOffLabel = "Turn off Local Mode"
            )
        )
        assertEquals(
            null,
            desktopLocalHomeEmptyState(
                localMode = false,
                content = DesktopLocalHomeContent.Empty,
                title = "No local music yet",
                subtitle = "Add a folder or turn off Local Mode.",
                addFolderLabel = "Add local folder",
                turnOffLabel = "Turn off Local Mode"
            )
        )
    }

    @Test
    fun builderReturnsEmptyWhenAllTracksLackOfflinePathAndEnforcesBounds() {
        val remoteOnly = Track(
            id = "yt-remote-1",
            title = "Cloud Track",
            artist = "Cloud Artist",
            videoUrl = "https://music.youtube.com/watch?v=yt-remote-1"
        )
        val emptyContent = DesktopLocalHomeBuilder.build(
            localTracks = listOf(remoteOnly),
            downloads = listOf(remoteOnly),
            playlists = listOf(LocalPlaylist("pl-1", "Remote", createdAt = 1L, tracks = listOf(remoteOnly))),
            favorites = listOf(remoteOnly),
            recentlyPlayed = listOf(remoteOnly)
        )
        assertTrue(emptyContent.isEmpty)

        val localTracks = (1..35).map { index ->
            Track(
                id = "local:$index",
                title = "Local $index",
                artist = "Artist $index",
                videoUrl = "",
                offlinePath = "/music/local-$index.flac"
            )
        }
        val downloads = (1..35).map { index ->
            Track(
                id = "dl:$index",
                title = "Download $index",
                artist = "Artist $index",
                videoUrl = "https://music.youtube.com/watch?v=dl$index",
                offlinePath = "/downloads/dl-$index.m4a"
            )
        }
        val playlists = (1..20).map { index ->
            LocalPlaylist("pl-$index", "Playlist $index", createdAt = index.toLong(), tracks = listOf(localTracks.first()))
        }

        val bounded = DesktopLocalHomeBuilder.build(
            localTracks = localTracks,
            downloads = downloads,
            playlists = playlists,
            favorites = localTracks,
            recentlyPlayed = localTracks
        )

        assertEquals(DesktopLocalHomeBuilder.SHELF_LIMIT, bounded.localTracks.size)
        assertEquals(DesktopLocalHomeBuilder.SHELF_LIMIT, bounded.downloads.size)
        assertEquals(DesktopLocalHomeBuilder.SHELF_LIMIT, bounded.favorites.size)
        assertEquals(DesktopLocalHomeBuilder.SHELF_LIMIT, bounded.recentlyPlayed.size)
        assertEquals(DesktopLocalHomeBuilder.PLAYLIST_LIMIT, bounded.playlists.size)
    }

    @Test
    fun builderBackfillsOfflineMetadataWithoutOverwritingExistingLabel() {
        val localSource = Track(
            id = "local:1",
            title = "Midnight City",
            artist = "M83",
            videoUrl = "",
            offlinePath = "/music/midnight.flac",
            offlineMediaLabel = "FLAC"
        )
        val favoriteMissingLabel = Track(
            id = "yt-remote-fav",
            title = "midnight city",
            artist = "m83",
            videoUrl = "https://music.youtube.com/watch?v=yt-remote-fav"
        )
        val recentWithExistingLabel = Track(
            id = "yt-remote-rec",
            title = "Midnight City",
            artist = "M83",
            videoUrl = "https://music.youtube.com/watch?v=yt-remote-rec",
            offlineMediaLabel = "ALAC"
        )

        val content = DesktopLocalHomeBuilder.build(
            localTracks = listOf(localSource),
            downloads = emptyList(),
            playlists = emptyList(),
            favorites = listOf(favoriteMissingLabel),
            recentlyPlayed = listOf(recentWithExistingLabel)
        )

        assertEquals("/music/midnight.flac", content.favorites.single().offlinePath)
        assertEquals("FLAC", content.favorites.single().offlineMediaLabel)
        assertEquals("/music/midnight.flac", content.recentlyPlayed.single().offlinePath)
        assertEquals("ALAC", content.recentlyPlayed.single().offlineMediaLabel)
    }

    @Test
    fun speedDialFilterHandlesEmptyPinsAndBlankPlaylistIds() {
        assertTrue(filterSpeedDialForLocalMode(emptyList(), localMode = true, localPlaylistIds = setOf("pl-1")).isEmpty())

        val blankPlaylist = CollectionRef("   ", "Blank", url = "", kind = CollectionKind.PLAYLIST)
        val validPlaylist = CollectionRef("pl-1", "Valid", url = "", kind = CollectionKind.PLAYLIST)
        val albumPin = CollectionRef("alb-1", "Album", url = "", kind = CollectionKind.ALBUM)

        val filtered = filterSpeedDialForLocalMode(
            pins = listOf(blankPlaylist, validPlaylist, albumPin),
            localMode = true,
            localPlaylistIds = setOf("", "pl-1")
        )
        assertEquals(listOf("pl-1"), filtered.map { it.id })
    }

    @Test
    fun homeFeedControllerLocalModeIdempotencyAndBlankLocaleGuard() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val curatedCalls = AtomicInteger(0)
        val videoCalls = AtomicInteger(0)

        val controller = HomeFeedController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            moods = MoodsRepository(),
            initialLocalMode = true,
            loadCuratedShelves = { _, _ ->
                curatedCalls.incrementAndGet()
                listOf(MoodShelf("Focus", listOf(MoodPlaylist("p1", "Deep Focus", "", ""))))
            },
            loadTrendingVideos = { _ ->
                videoCalls.incrementAndGet()
                listOf(Track("v1", "Video", "Artist", videoUrl = "https://youtube.com/watch?v=v1"))
            }
        )

        controller.setLocalMode(enabled = true, country = "US", languageTag = "en")
        controller.load(country = "US", languageTag = "en")
        controller.reloadCurated()
        runCurrent()
        assertEquals(0, curatedCalls.get())
        assertEquals(0, videoCalls.get())

        controller.setLocalMode(enabled = false, country = "", languageTag = "en")
        runCurrent()
        assertEquals(0, curatedCalls.get())
        assertEquals(0, videoCalls.get())

        controller.load(country = "US", languageTag = "en")
        runCurrent()
        assertEquals(1, curatedCalls.get())
        assertEquals(1, videoCalls.get())
    }
}
