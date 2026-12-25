package com.luc4n3x.levyra.desktop.app.state

import com.luc4n3x.levyra.desktop.core.catalog.CatalogRepository
import com.luc4n3x.levyra.desktop.core.model.ArtistDetail
import com.luc4n3x.levyra.desktop.core.model.CatalogPage
import com.luc4n3x.levyra.desktop.core.model.CollectionDetail
import com.luc4n3x.levyra.desktop.core.model.CollectionKind
import com.luc4n3x.levyra.desktop.core.model.CollectionRef
import com.luc4n3x.levyra.desktop.core.model.PageCursor
import com.luc4n3x.levyra.desktop.core.model.SearchFilter
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val submittedQuery: String = "",
    val filter: SearchFilter = SearchFilter.SONGS,
    val page: CatalogPage = CatalogPage(),
    val suggestions: List<String> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String = ""
) {
    val hasResults: Boolean get() = !page.isEmpty
    val canLoadMore: Boolean get() = page.cursor != null && !loadingMore && !loading
}

data class CollectionUiState(
    val ref: CollectionRef? = null,
    val page: CatalogPage = CatalogPage(),
    val artist: ArtistDetail? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String = "",
    val description: String = "",
    val metadata: String = ""
) {
    val canLoadMore: Boolean get() = page.cursor != null && !loadingMore && !loading
}

class CatalogController(
    private val scope: CoroutineScope,
    private val catalog: CatalogRepository,
    private val libraryStore: LibraryStore,
    private val editorialPicks: EditorialPicksService? = null,
    private val artistBiography: (suspend (name: String, browseId: String) -> com.luc4n3x.levyra.domain.ArtistBiography?)? = null,
    private val isLocalMode: () -> Boolean = { false },
    private val localTracksProvider: () -> List<Track> = { emptyList() },
    private val searchCatalog: suspend (query: String, filter: SearchFilter) -> CatalogPage = catalog::search,
    private val searchMoreCatalog: suspend (query: String, filter: SearchFilter, cursor: PageCursor) -> CatalogPage = catalog::searchMore,
    private val computeDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default
) {
    private val searchState = MutableStateFlow(SearchUiState())
    private val collectionState = MutableStateFlow(CollectionUiState())
    private val collectionHistory = ArrayDeque<CollectionUiState>()

    private var suggestionJob: Job? = null
    private var searchJob: Job? = null
    private var searchMoreJob: Job? = null
    private var collectionJob: Job? = null
    private var collectionMoreJob: Job? = null

    val search: StateFlow<SearchUiState> = searchState.asStateFlow()
    val collection: StateFlow<CollectionUiState> = collectionState.asStateFlow()

    private val listenersState = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val requestedListeners = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val artistListeners: StateFlow<Map<String, Long>> = listenersState.asStateFlow()

    fun requestArtistListeners(names: List<String>) {
        names.forEach { name ->
            val key = name.lowercase()
            if (!requestedListeners.add(key)) return@forEach
            scope.launch {
                val listeners = runCatchingCancellable { catalog.artistMonthlyListeners(name) }.getOrNull()
                if (listeners == null) {
                    requestedListeners.remove(key)
                } else {
                    listenersState.update { it + (key to listeners) }
                }
            }
        }
    }

    fun onQueryChange(value: String) {
        searchState.value = searchState.value.copy(query = value)
        suggestionJob?.cancel()
        if (value.isBlank()) {
            searchState.value = searchState.value.copy(suggestions = emptyList())
            return
        }
        suggestionJob = scope.launch {
            delay(SUGGESTION_DEBOUNCE_MS)
            val suggestions = runCatchingCancellable { catalog.suggestions(value) }.getOrDefault(emptyList())
            if (searchState.value.query == value) {
                searchState.value = searchState.value.copy(suggestions = suggestions)
            }
        }
    }

    fun submit(query: String = searchState.value.query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        suggestionJob?.cancel()
        cancelSearchJobs()
        libraryStore.recordSearch(trimmed)
        val filter = searchState.value.filter
        val localFirst = isLocalMode() && filter == SearchFilter.SONGS
        searchState.value = searchState.value.copy(
            query = trimmed,
            submittedQuery = trimmed,
            suggestions = emptyList(),
            loading = true,
            error = "",
            page = CatalogPage()
        )
        searchJob = scope.launch {
            val localMatches = if (localFirst) {
                kotlinx.coroutines.withContext(computeDispatcher) {
                    matchLocalTracks(trimmed, localTracksProvider())
                }.also { matches ->
                    if (matches.isNotEmpty()) {
                        searchState.value = searchState.value.copy(page = CatalogPage(tracks = matches))
                    }
                }
            } else {
                emptyList()
            }
            try {
                val page = searchCatalog(trimmed, filter)
                val mergedPage = if (localFirst) {
                    page.copy(tracks = mergeLocalAndRemoteTracks(localMatches, page.tracks))
                } else {
                    page
                }
                searchState.value = searchState.value.copy(page = mergedPage, loading = false, error = "")
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                searchState.value = searchState.value.copy(
                    loading = false,
                    error = if (localFirst && localMatches.isNotEmpty()) "" else (error.message ?: SEARCH_ERROR)
                )
            }
        }
    }

    fun setFilter(filter: SearchFilter) {
        if (filter == searchState.value.filter) return
        searchState.value = searchState.value.copy(filter = filter)
        if (searchState.value.submittedQuery.isNotBlank()) {
            submit(searchState.value.submittedQuery)
        }
    }

    fun loadMoreSearch() {
        val current = searchState.value
        val cursor = current.page.cursor ?: return
        if (current.loadingMore || current.loading) return
        searchState.value = current.copy(loadingMore = true)
        searchMoreJob = scope.launch {
            try {
                val page = searchMoreCatalog(current.submittedQuery, current.filter, cursor)
                val existing = searchState.value.page
                val merged = if (isLocalMode() && current.filter == SearchFilter.SONGS) {
                    val knownCollections = existing.collections.mapTo(HashSet()) { it.id }
                    CatalogPage(
                        tracks = mergeLocalAndRemoteTracks(existing.tracks, page.tracks),
                        collections = existing.collections + page.collections.filterNot { it.id in knownCollections },
                        cursor = page.cursor
                    )
                } else {
                    existing.mergedWith(page)
                }
                searchState.value = searchState.value.copy(
                    page = merged,
                    loadingMore = false
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                searchState.value = searchState.value.copy(
                    loadingMore = false,
                    error = error.message ?: LOAD_ERROR
                )
            }
        }
    }

    fun clearSearch() {
        suggestionJob?.cancel()
        cancelSearchJobs()
        searchState.value = SearchUiState(filter = searchState.value.filter)
    }

    fun pushCollectionHistory() {
        if (collectionState.value.ref != null) {
            collectionHistory.addLast(collectionState.value)
        }
    }

    fun clearCollectionHistory() {
        collectionHistory.clear()
    }

    fun back(): Boolean {
        cancelCollectionJobs()
        val previous = collectionHistory.removeLastOrNull()
        if (previous != null) {
            collectionState.value = previous
            return true
        }
        return false
    }

    fun openCollection(ref: CollectionRef) {
        cancelCollectionJobs()
        collectionState.value = CollectionUiState(ref = ref, loading = true)
        collectionJob = scope.launch {
            loadCollection {
                val editorial = editorialPicks?.tracks(ref.id)
                if (editorial == null) catalog.collection(ref)
                else CollectionDetail(ref, CatalogPage(tracks = editorial.ifEmpty { error(COLLECTION_ERROR) }))
            }
        }
    }

    fun showTracks(ref: CollectionRef, tracks: List<Track>) {
        cancelCollectionJobs()
        collectionState.value = CollectionUiState(ref = ref, page = CatalogPage(tracks = tracks))
    }

    fun openArtist(name: String) {
        cancelCollectionJobs()
        collectionState.value = CollectionUiState(
            ref = CollectionRef(name, name, url = "", kind = CollectionKind.ARTIST),
            loading = true
        )
        collectionJob = scope.launch {
            loadCollection { catalog.collection(catalog.findArtist(name) ?: error(COLLECTION_ERROR)) }
        }
    }

    fun openCollectionFromUrl(url: String, onOpened: () -> Unit) {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return
        cancelCollectionJobs()
        collectionState.value = CollectionUiState(loading = true)
        onOpened()
        collectionJob = scope.launch {
            loadCollection { catalog.collectionFromUrl(trimmed) }
        }
    }

    fun loadAllCollectionTracks(onLoaded: (List<Track>) -> Unit) {
        val snapshot = collectionState.value
        val ref = snapshot.ref ?: return
        scope.launch {
            var page = snapshot.page
            try {
                var fetched = 0
                while (fetched < MAX_COLLECTION_PAGES) {
                    val cursor = page.cursor ?: break
                    page = page.mergedWith(catalog.collectionMore(ref, cursor))
                    fetched++
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (collectionState.value.ref?.url == ref.url) {
                    collectionState.value = collectionState.value.copy(error = error.message ?: LOAD_ERROR)
                }
                return@launch
            }
            if (collectionState.value.ref?.url == ref.url) {
                collectionState.value = collectionState.value.copy(page = page)
            }
            onLoaded(page.tracks)
        }
    }

    fun loadMoreCollection() {
        val current = collectionState.value
        val ref = current.ref ?: return
        val cursor = current.page.cursor ?: return
        if (current.loadingMore || current.loading) return
        collectionState.value = current.copy(loadingMore = true)
        collectionMoreJob = scope.launch {
            try {
                val page = catalog.collectionMore(ref, cursor)
                if (collectionState.value.ref?.url == ref.url) {
                    collectionState.value = collectionState.value.copy(
                        page = collectionState.value.page.mergedWith(page),
                        loadingMore = false
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (collectionState.value.ref?.url == ref.url) {
                    collectionState.value = collectionState.value.copy(
                        loadingMore = false,
                        error = error.message ?: LOAD_ERROR
                    )
                }
            }
        }
    }

    private suspend fun loadCollection(load: suspend () -> CollectionDetail) {
        try {
            val detail = load()
            currentCoroutineContext().ensureActive()
            collectionState.value = CollectionUiState(
                ref = detail.ref,
                page = detail.page,
                artist = detail.artist,
                description = detail.description,
                metadata = detail.metadata
            )
            val artist = detail.artist ?: return
            coroutineScope {
                if (artist.monthlyListeners == null) launch {
                    val listeners = catalog.artistMonthlyListeners(artist.name) ?: return@launch
                    collectionState.update { current ->
                        val shown = current.artist
                        if (current.ref?.id != detail.ref.id || shown == null) current else current.copy(artist = shown.copy(monthlyListeners = listeners))
                    }
                }
                artistBiography?.let { resolve ->
                    launch {
                        val browseId = detail.ref.id.takeIf { it.startsWith("UC") }.orEmpty()
                        val biography = runCatching { resolve(artist.name, browseId) }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrNull()?.takeIf { it.text.isNotBlank() } ?: return@launch
                        collectionState.update { current ->
                            val shown = current.artist
                            if (current.ref?.id != detail.ref.id || shown == null) current else current.copy(
                                artist = shown.copy(biography = biography.text, biographySource = biography.sourceLabel, biographySourceUrl = biography.sourceUrl)
                            )
                        }
                    }
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            collectionState.value = collectionState.value.copy(
                loading = false,
                error = error.message ?: COLLECTION_ERROR
            )
        }
    }

    private fun cancelSearchJobs() {
        searchJob?.cancel()
        searchMoreJob?.cancel()
    }

    private fun cancelCollectionJobs() {
        collectionJob?.cancel()
        collectionMoreJob?.cancel()
    }

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(error)
    }

    private fun matchLocalTracks(query: String, candidates: List<Track>): List<Track> {
        val normalizedQuery = normalizeSearchText(query)
        val tokens = normalizedQuery.split(' ').filter(String::isNotEmpty)
        if (tokens.isEmpty()) return emptyList()
        val seenIds = HashSet<String>()
        val seenIdentities = HashSet<String>()
        val scored = ArrayList<Pair<Int, Track>>()
        candidates.forEachIndexed { index, track ->
            val title = normalizeSearchText(track.title)
            if (title.isEmpty()) return@forEachIndexed
            val artist = normalizeSearchText(track.artist)
            val album = normalizeSearchText(track.album)
            val haystack = "$title $artist $album"
            if (!tokens.all { token -> haystack.contains(token) }) return@forEachIndexed
            val id = track.id.trim()
            val identity = searchTrackIdentity(track)
            if ((id.isNotEmpty() && id in seenIds) || (identity.isNotEmpty() && identity in seenIdentities)) {
                return@forEachIndexed
            }
            if (id.isNotEmpty()) seenIds.add(id)
            if (identity.isNotEmpty()) seenIdentities.add(identity)
            val score = when {
                title == normalizedQuery -> 4
                title.startsWith(normalizedQuery) -> 3
                tokens.all { token -> title.contains(token) } -> 2
                else -> 1
            }
            scored.add(score * 10_000 - index to track)
        }
        return scored.sortedByDescending { it.first }.map { it.second }
    }

    private fun mergeLocalAndRemoteTracks(localTracks: List<Track>, remoteTracks: List<Track>): List<Track> {
        if (localTracks.isEmpty()) return remoteTracks
        val seenIds = HashSet<String>()
        val seenIdentities = HashSet<String>()
        val merged = ArrayList<Track>(localTracks.size + remoteTracks.size)
        fun addIfUnique(track: Track) {
            val id = track.id.trim()
            val identity = searchTrackIdentity(track)
            if ((id.isNotEmpty() && id in seenIds) || (identity.isNotEmpty() && identity in seenIdentities)) return
            if (id.isNotEmpty()) seenIds.add(id)
            if (identity.isNotEmpty()) seenIdentities.add(identity)
            merged.add(track)
        }
        localTracks.forEach(::addIfUnique)
        remoteTracks.forEach(::addIfUnique)
        return merged
    }

    private fun searchTrackIdentity(track: Track): String {
        val title = normalizeSearchText(track.title)
        val artist = normalizeSearchText(track.artist)
        if (title.isEmpty() && artist.isEmpty()) return ""
        return "$title|$artist"
    }

    private fun normalizeSearchText(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
            .replace(COMBINING_MARKS, "")
            .replace(NON_SEARCH_CHARS, " ")
            .trim()

    private companion object {
        const val SUGGESTION_DEBOUNCE_MS = 260L
        const val SEARCH_ERROR = "Ricerca non riuscita"
        const val LOAD_ERROR = "Caricamento non riuscito"
        const val MAX_COLLECTION_PAGES = 100
        const val COLLECTION_ERROR = "Contenuto non disponibile"
        val COMBINING_MARKS = Regex("\\p{M}+")
        val NON_SEARCH_CHARS = Regex("[^\\p{L}\\p{N}]+")
    }
}
