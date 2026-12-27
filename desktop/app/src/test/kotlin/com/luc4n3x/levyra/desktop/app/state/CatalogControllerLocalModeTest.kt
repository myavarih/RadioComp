package com.luc4n3x.levyra.desktop.app.state

import com.luc4n3x.levyra.desktop.core.catalog.CatalogRepository
import com.luc4n3x.levyra.desktop.core.model.CatalogPage
import com.luc4n3x.levyra.desktop.core.model.CollectionKind
import com.luc4n3x.levyra.desktop.core.model.CollectionRef
import com.luc4n3x.levyra.desktop.core.model.SearchFilter
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.AppPaths
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogControllerLocalModeTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun localModeSongsEmitsLocalMatchesFirstAndDeduplicatesRemoteResults() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val localMatch = Track(
            id = "local:daft",
            title = "Get Lucky",
            artist = "Daft Punk",
            videoUrl = "",
            offlinePath = "/music/get-lucky.flac"
        )
        val downloadMatch = Track(
            id = "yt-dl",
            title = "Lucky Star",
            artist = "Madonna",
            videoUrl = "https://music.youtube.com/watch?v=yt-dl",
            offlinePath = "/downloads/yt-dl.m4a"
        )
        val remoteDuplicateByMeta = Track(
            id = "yt-remote-dup",
            title = "get lucky",
            artist = "Daft Punk",
            videoUrl = "https://music.youtube.com/watch?v=yt-remote-dup"
        )
        val remoteDuplicateById = Track(
            id = "yt-dl",
            title = "Lucky Star (Remaster)",
            artist = "Madonna",
            videoUrl = "https://music.youtube.com/watch?v=yt-dl"
        )
        val remoteUnique = Track(
            id = "yt-remote-only",
            title = "Lucky",
            artist = "Radiohead",
            videoUrl = "https://music.youtube.com/watch?v=yt-remote-only"
        )
        val remoteGate = CompletableDeferred<CatalogPage>()

        val controller = CatalogController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            isLocalMode = { true },
            localTracksProvider = { listOf(localMatch, downloadMatch) },
            searchCatalog = { _, _ -> remoteGate.await() },
            computeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        )

        controller.submit("lucky")
        runCurrent()
        assertEquals(listOf("yt-dl", "local:daft"), controller.search.value.page.tracks.map { it.id })
        assertTrue(controller.search.value.loading)

        remoteGate.complete(CatalogPage(tracks = listOf(remoteDuplicateByMeta, remoteDuplicateById, remoteUnique)))
        runCurrent()

        assertEquals(
            listOf("yt-dl", "local:daft", "yt-remote-only"),
            controller.search.value.page.tracks.map { it.id }
        )
        assertEquals(false, controller.search.value.loading)
    }

    @Test
    fun localModeSongsKeepsLocalMatchesWhenRemoteSearchFails() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val localMatch = Track(
            id = "local:daft",
            title = "Get Lucky",
            artist = "Daft Punk",
            videoUrl = "",
            offlinePath = "/music/get-lucky.flac"
        )

        val controller = CatalogController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            isLocalMode = { true },
            localTracksProvider = { listOf(localMatch) },
            searchCatalog = { _, _ -> throw java.io.IOException("Offline") },
            computeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        )

        controller.submit("get lucky")
        runCurrent()

        assertEquals(listOf("local:daft"), controller.search.value.page.tracks.map { it.id })
        assertEquals(false, controller.search.value.loading)
        assertEquals("", controller.search.value.error)
    }

    @Test
    fun localModeLeavesNonSongFiltersUntouched() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val localMatch = Track(
            id = "local:1",
            title = "Discovery",
            artist = "Daft Punk",
            videoUrl = "",
            offlinePath = "/music/discovery.flac"
        )
        val albumRef = CollectionRef("alb-1", "Discovery", "Daft Punk", url = "https://music.youtube.com/browse/MPRE1", kind = CollectionKind.ALBUM)
        val videoTrack = Track("vid-1", "Discovery Live", "Daft Punk", videoUrl = "https://youtube.com/watch?v=vid-1")

        val controller = CatalogController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            isLocalMode = { true },
            localTracksProvider = { listOf(localMatch) },
            searchCatalog = { _, filter ->
                when (filter) {
                    SearchFilter.VIDEOS -> CatalogPage(tracks = listOf(videoTrack))
                    else -> CatalogPage(collections = listOf(albumRef))
                }
            }
        )

        for (filter in listOf(SearchFilter.ALBUMS, SearchFilter.ARTISTS, SearchFilter.PLAYLISTS, SearchFilter.VIDEOS)) {
            controller.setFilter(filter)
            controller.submit("discovery")
            runCurrent()
            if (filter == SearchFilter.VIDEOS) {
                assertEquals(listOf("vid-1"), controller.search.value.page.tracks.map { it.id })
            } else {
                assertTrue(controller.search.value.page.tracks.isEmpty())
                assertEquals(listOf("alb-1"), controller.search.value.page.collections.map { it.id })
            }
        }
    }

    @Test
    fun localModeOffPreservesExistingRemoteSearchBehavior() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val localMatch = Track(
            id = "local:1",
            title = "Get Lucky",
            artist = "Daft Punk",
            videoUrl = "",
            offlinePath = "/music/get-lucky.flac"
        )
        val remoteTrack = Track(
            id = "yt-1",
            title = "Get Lucky",
            artist = "Daft Punk",
            videoUrl = "https://music.youtube.com/watch?v=yt-1"
        )

        val controller = CatalogController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            isLocalMode = { false },
            localTracksProvider = { listOf(localMatch) },
            searchCatalog = { _, _ -> CatalogPage(tracks = listOf(remoteTrack)) }
        )

        controller.submit("get lucky")
        runCurrent()

        assertEquals(listOf("yt-1"), controller.search.value.page.tracks.map { it.id })
    }

    @Test
    fun localModeSongsSurfacesErrorWhenRemoteFailsAndNoLocalMatchesExist() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val unrelatedLocal = Track(
            id = "local:1",
            title = "Midnight City",
            artist = "M83",
            videoUrl = "",
            offlinePath = "/music/midnight.flac"
        )

        val controller = CatalogController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            isLocalMode = { true },
            localTracksProvider = { listOf(unrelatedLocal) },
            searchCatalog = { _, _ -> throw java.io.IOException("Offline") },
            computeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        )

        controller.submit("nonexistent song")
        runCurrent()

        assertTrue(controller.search.value.page.tracks.isEmpty())
        assertEquals(false, controller.search.value.loading)
        assertEquals("Offline", controller.search.value.error)
    }

    @Test
    fun localModeSongsNormalizesDiacriticsRanksMatchesAndDeduplicatesLocalEntries() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        val blankTitle = Track(
            id = "local:blank",
            title = "   ",
            artist = "Cafe Artist",
            videoUrl = "",
            offlinePath = "/music/blank.flac"
        )
        val artistOnlyMatch = Track(
            id = "local:artist",
            title = "Morning Brew",
            artist = "Café Tacvba",
            videoUrl = "",
            offlinePath = "/music/morning.flac"
        )
        val prefixMatch = Track(
            id = "local:prefix",
            title = "Café del Mar",
            artist = "Energy 52",
            videoUrl = "",
            offlinePath = "/music/prefix.flac"
        )
        val exactMatch = Track(
            id = "local:exact",
            title = "Café",
            artist = "Artist",
            videoUrl = "",
            offlinePath = "/music/exact.flac"
        )
        val duplicateExactByMeta = Track(
            id = "local:exact-dup",
            title = "cafe!",
            artist = "artist",
            videoUrl = "",
            offlinePath = "/music/exact-dup.flac"
        )

        val controller = CatalogController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            isLocalMode = { true },
            localTracksProvider = { listOf(blankTitle, artistOnlyMatch, prefixMatch, exactMatch, duplicateExactByMeta) },
            searchCatalog = { _, _ -> CatalogPage() },
            computeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        )

        controller.submit("cafe")
        runCurrent()

        assertEquals(
            listOf("local:exact", "local:prefix", "local:artist"),
            controller.search.value.page.tracks.map { it.id }
        )
    }

    @Test
    fun localModeDynamicToggleSwitchesSearchBehaviorBetweenQueries() = runTest {
        val paths = AppPaths(temporary.newFolder().toPath()).prepare()
        val libraryStore = LibraryStore.create(paths)
        var localModeEnabled = true
        val localTrack = Track(
            id = "local:1",
            title = "Get Lucky",
            artist = "Daft Punk",
            videoUrl = "",
            offlinePath = "/music/get-lucky.flac"
        )
        val remoteTrack = Track(
            id = "yt-1",
            title = "Get Lucky (Radio Edit)",
            artist = "Daft Punk",
            videoUrl = "https://music.youtube.com/watch?v=yt-1"
        )

        val controller = CatalogController(
            scope = backgroundScope,
            catalog = CatalogRepository(),
            libraryStore = libraryStore,
            isLocalMode = { localModeEnabled },
            localTracksProvider = { listOf(localTrack) },
            searchCatalog = { _, _ -> CatalogPage(tracks = listOf(remoteTrack)) },
            computeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        )

        controller.submit("get lucky")
        runCurrent()
        assertEquals(listOf("local:1", "yt-1"), controller.search.value.page.tracks.map { it.id })

        localModeEnabled = false
        controller.submit("get lucky")
        runCurrent()
        assertEquals(listOf("yt-1"), controller.search.value.page.tracks.map { it.id })

        localModeEnabled = true
        controller.submit("get lucky")
        runCurrent()
        assertEquals(listOf("local:1", "yt-1"), controller.search.value.page.tracks.map { it.id })
    }
}
