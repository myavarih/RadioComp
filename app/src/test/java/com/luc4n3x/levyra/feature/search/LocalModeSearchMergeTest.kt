package com.luc4n3x.levyra.feature.search

import com.luc4n3x.levyra.domain.ArtistHit
import com.luc4n3x.levyra.domain.PlaylistHit
import com.luc4n3x.levyra.domain.SearchArtistDiscography
import com.luc4n3x.levyra.domain.SearchFilter
import com.luc4n3x.levyra.domain.SearchResults
import com.luc4n3x.levyra.domain.SearchSuggestionBundle
import com.luc4n3x.levyra.domain.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.Executors

class LocalModeSearchMergeTest {
    @Test
    fun `prioritizeLocalSongsInSearchResults places local tracks ahead of remote songs`() {
        val localTrack = searchTestTrack("local:1", "Midnight City", "M83").copy(
            streamUrl = "content://media/external/audio/media/1",
            source = "Offline"
        )
        val downloadedTrack = searchTestTrack("dl123456789", "Midnight Drive", "Kavinsky").copy(
            streamUrl = "file:///storage/emulated/0/Music/midnight.m4a",
            source = "Offline"
        )
        val remoteSong = searchTestTrack("rem12345678", "Midnight Sky", "Miley Cyrus")

        val merged = prioritizeLocalSongsInSearchResults(
            localMatches = listOf(
                LocalSearchMatch(localTrack, score = 784, strong = false),
                LocalSearchMatch(downloadedTrack, score = 780, strong = false)
            ),
            results = SearchResults(
                topTrack = remoteSong,
                songs = listOf(remoteSong)
            )
        )

        assertEquals(
            listOf("local:1", "dl123456789", "rem12345678"),
            merged.songs.map { it.id }
        )
        assertEquals("rem12345678", merged.topTrack?.id)
    }

    @Test
    fun `prioritizeLocalSongsInSearchResults deduplicates remote song matching local identity`() {
        val downloadedTrack = searchTestTrack("abc12345678", "Hello", "Adele").copy(
            streamUrl = "content://downloads/hello.m4a",
            source = "Offline"
        )
        val remoteSameId = searchTestTrack("ABC12345678", "Hello", "Adele").copy(
            streamUrl = "",
            source = "YouTube Music"
        )
        val otherRemote = searchTestTrack("xyz98765432", "Hello World", "Other Artist")

        val merged = prioritizeLocalSongsInSearchResults(
            localMatches = listOf(
                LocalSearchMatch(downloadedTrack, score = 1_084, strong = true)
            ),
            results = SearchResults(
                topTrack = remoteSameId,
                songs = listOf(remoteSameId, otherRemote)
            )
        )

        assertEquals(listOf("abc12345678", "xyz98765432"), merged.songs.map { it.id })
        assertEquals("Offline", merged.songs.first().source)
        assertEquals("content://downloads/hello.m4a", merged.songs.first().streamUrl)
    }

    @Test
    fun `strong local match becomes topTrack ahead of remote topTrack`() {
        val localStrong = searchTestTrack("local:42", "Sirio", "Geolier").copy(
            streamUrl = "content://media/external/audio/media/42",
            source = "Offline"
        )
        val remoteTop = searchTestTrack("rem00000001", "Sirio", "Geolier")
        val remoteOther = searchTestTrack("rem00000002", "Sirio Remix", "Geolier")

        val merged = prioritizeLocalSongsInSearchResults(
            localMatches = listOf(
                LocalSearchMatch(localStrong, score = 1_084, strong = true)
            ),
            results = SearchResults(
                topTrack = remoteTop,
                songs = listOf(remoteTop, remoteOther)
            )
        )

        assertEquals("local:42", merged.topTrack?.id)
        assertEquals("Offline", merged.topTrack?.source)
        assertEquals(listOf("local:42", "rem00000001", "rem00000002"), merged.songs.map { it.id })
    }

    @Test
    fun `albums artists playlists videos failedSections and discography are preserved unchanged`() {
        val localMatch = LocalSearchMatch(
            track = searchTestTrack("local:9", "Starboy", "The Weeknd").copy(
                streamUrl = "content://media/external/audio/media/9",
                source = "Offline"
            ),
            score = 1_084,
            strong = true
        )
        val video = searchTestTrack("vid12345678", "Starboy Official Video", "The Weeknd")
        val artist = searchTestArtist("The Weeknd", "UC_weeknd", officialArtwork = true)
        val album = searchTestAlbum("Starboy", "The Weeknd", "MPREb_starboy")
        val playlist = PlaylistHit(
            title = "The Weeknd Essentials",
            author = "Levyra",
            thumbnailUrl = "https://example.com/pl.jpg",
            playlistId = "PL123",
            browseId = "VLPL123",
            trackCountLabel = "30 songs"
        )
        val discography = SearchArtistDiscography(
            artist = artist,
            albums = listOf(album)
        )
        val failed = setOf(SearchFilter.Videos)

        val merged = prioritizeLocalSongsInSearchResults(
            localMatches = listOf(localMatch),
            results = SearchResults(
                topTrack = searchTestTrack("rem12345678", "Starboy", "The Weeknd"),
                songs = listOf(searchTestTrack("rem12345678", "Starboy", "The Weeknd")),
                videos = listOf(video),
                artists = listOf(artist),
                albums = listOf(album),
                playlists = listOf(playlist),
                failedSections = failed,
                discography = discography
            )
        )

        assertEquals(listOf(video), merged.videos)
        assertEquals(listOf(artist), merged.artists)
        assertEquals(listOf(album), merged.albums)
        assertEquals(listOf(playlist), merged.playlists)
        assertEquals(failed, merged.failedSections)
        assertEquals(discography, merged.discography)
    }

    @Test
    fun `search engine keeps playable local tracks first in local mode while preserving remote sections`() = runBlocking {
        val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val localTrack = searchTestTrack("local:100", "Hello", "Adele").copy(
                streamUrl = "content://media/external/audio/media/100",
                videoUrl = "",
                source = "Offline"
            )
            val remoteTrack = searchTestTrack("rem11111111", "Hello", "Lionel Richie")
            val remoteAlbum = searchTestAlbum("25", "Adele", "MPREb_25")
            val remoteArtist = searchTestArtist("Adele", "UC_adele")
            val overviewDeferred = CompletableDeferred(
                SearchResults(
                    topTrack = remoteTrack,
                    songs = listOf(remoteTrack),
                    albums = listOf(remoteAlbum),
                    artists = listOf(remoteArtist)
                )
            )
            val backend = object : SearchBackend {
                override fun isLocalMode(): Boolean = true
                override fun localCandidates(): List<LocalSearchCandidate> = emptyList()
                override fun playableLocalCandidates(): List<LocalSearchCandidate> =
                    listOf(LocalSearchCandidate(localTrack, LocalSearchAffinity.LOCAL_MEDIA))
                override fun acceptsLocalTrack(track: Track): Boolean = false
                override suspend fun suggestions(query: String, languageCode: String) = SearchSuggestionBundle()
                override suspend fun overview(query: String, languageCode: String): SearchResults = overviewDeferred.await()
                override suspend fun section(
                    filter: SearchFilter,
                    query: String,
                    languageCode: String,
                    continuation: String
                ) = SearchSectionPage()
                override suspend fun exactArtist(query: String): ArtistHit? = null
                override suspend fun officialArtists(candidates: List<ArtistHit>): List<ArtistHit> = candidates
                override suspend fun officialDiscography(artist: ArtistHit): SearchArtistDiscography? = null
                override fun overviewHedgeDelayMs(): Long = 60_000L
            }
            val engine = LevyraSearchEngine(
                scope = scope,
                backend = backend,
                computeDispatcher = dispatcher,
                timing = SearchTiming(typingDebounceMs = 0L, suggestionWaitCapMs = 5_000L, prefetchDelayMs = 0L)
            )

            engine.submit("hello", "en")
            val settled = withTimeout(5_000L) { engine.state.first { it.queryKey == "hello" && it.settled } }

            assertEquals("local:100", settled.results.topTrack?.id)
            assertEquals(listOf("local:100", "rem11111111"), settled.results.songs.map { it.id })
            assertEquals(listOf(remoteAlbum), settled.results.albums)
            assertEquals(listOf(remoteArtist), settled.results.artists)
        } finally {
            scope.cancel()
            dispatcher.close()
        }
    }

    @Test
    fun `search engine preserves standard behavior when local mode is disabled`() = runBlocking {
        val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val localOnlyTrack = searchTestTrack("local:200", "Hello", "Adele").copy(
                streamUrl = "content://media/external/audio/media/200",
                videoUrl = "",
                source = "Offline"
            )
            val remoteTrack = searchTestTrack("rem11111111", "Hello", "Lionel Richie")
            val overviewDeferred = CompletableDeferred(
                SearchResults(
                    topTrack = remoteTrack,
                    songs = listOf(remoteTrack)
                )
            )
            val backend = object : SearchBackend {
                override fun isLocalMode(): Boolean = false
                override fun localCandidates(): List<LocalSearchCandidate> = emptyList()
                override fun playableLocalCandidates(): List<LocalSearchCandidate> =
                    listOf(LocalSearchCandidate(localOnlyTrack, LocalSearchAffinity.LOCAL_MEDIA))
                override fun acceptsLocalTrack(track: Track): Boolean = false
                override suspend fun suggestions(query: String, languageCode: String) = SearchSuggestionBundle()
                override suspend fun overview(query: String, languageCode: String): SearchResults = overviewDeferred.await()
                override suspend fun section(
                    filter: SearchFilter,
                    query: String,
                    languageCode: String,
                    continuation: String
                ) = SearchSectionPage()
                override suspend fun exactArtist(query: String): ArtistHit? = null
                override suspend fun officialArtists(candidates: List<ArtistHit>): List<ArtistHit> = candidates
                override suspend fun officialDiscography(artist: ArtistHit): SearchArtistDiscography? = null
                override fun overviewHedgeDelayMs(): Long = 60_000L
            }
            val engine = LevyraSearchEngine(
                scope = scope,
                backend = backend,
                computeDispatcher = dispatcher,
                timing = SearchTiming(typingDebounceMs = 0L, suggestionWaitCapMs = 5_000L, prefetchDelayMs = 0L)
            )

            engine.submit("hello", "en")
            val settled = withTimeout(5_000L) { engine.state.first { it.queryKey == "hello" && it.settled } }

            assertEquals("rem11111111", settled.results.topTrack?.id)
            assertEquals(listOf("rem11111111"), settled.results.songs.map { it.id })
        } finally {
            scope.cancel()
            dispatcher.close()
        }
    }
}
