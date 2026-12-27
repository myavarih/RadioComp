package com.luc4n3x.levyra.desktop.app.di

import com.luc4n3x.levyra.desktop.core.account.BrowserCookieImport
import com.luc4n3x.levyra.desktop.core.account.DesktopPlaylistSync
import com.luc4n3x.levyra.desktop.core.account.DesktopYoutubeMusicAccounts
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.luc4n3x.levyra.desktop.app.state.CatalogController
import com.luc4n3x.levyra.desktop.app.state.DesktopUpdateController
import com.luc4n3x.levyra.desktop.app.state.DiscoverController
import com.luc4n3x.levyra.desktop.app.state.EditorialPicksService
import com.luc4n3x.levyra.desktop.core.extractor.ExtractorHttp
import com.luc4n3x.levyra.desktop.app.state.DiscoveryDeckController
import com.luc4n3x.levyra.desktop.core.storage.JsonFileStore
import kotlinx.serialization.builtins.serializer
import com.luc4n3x.levyra.desktop.app.state.LevyraAppModel
import com.luc4n3x.levyra.desktop.app.state.LocalMusicController
import com.luc4n3x.levyra.desktop.app.state.LyricsController
import com.luc4n3x.levyra.desktop.app.state.OfflineDownloadController
import com.luc4n3x.levyra.desktop.app.state.PlaybackController
import com.luc4n3x.levyra.desktop.app.state.RelayController
import com.luc4n3x.levyra.desktop.app.state.SoundtrackController
import com.luc4n3x.levyra.desktop.app.state.MoodsController
import com.luc4n3x.levyra.desktop.app.state.HomeFeedController
import com.luc4n3x.levyra.desktop.app.state.RadioController
import com.luc4n3x.levyra.desktop.app.state.ExploreController
import com.luc4n3x.levyra.desktop.app.state.PodcastController
import com.luc4n3x.levyra.desktop.core.moods.MoodsRepository
import com.luc4n3x.levyra.desktop.core.podcast.PodcastRepository
import com.luc4n3x.levyra.desktop.core.podcast.PodcastLibraryStore
import com.luc4n3x.levyra.desktop.core.catalog.CatalogRepository
import com.luc4n3x.levyra.desktop.core.stream.DirectStreamResolver
import com.luc4n3x.levyra.desktop.core.charts.ChartsRepository
import com.luc4n3x.levyra.desktop.core.charts.EditorialCatalog
import com.luc4n3x.levyra.desktop.core.extractor.ExtractorRuntime
import com.luc4n3x.levyra.desktop.core.localmusic.LocalLibraryStore
import com.luc4n3x.levyra.desktop.core.lyrics.LyricsRepository
import com.luc4n3x.levyra.desktop.core.sponsorblock.SponsorBlockRepository
import com.luc4n3x.levyra.desktop.core.storage.AppPaths
import com.luc4n3x.levyra.desktop.core.storage.DownloadStore
import com.luc4n3x.levyra.desktop.core.storage.LibraryStore
import com.luc4n3x.levyra.desktop.core.storage.SessionStore
import com.luc4n3x.levyra.desktop.core.storage.SettingsStore
import com.luc4n3x.levyra.desktop.core.storage.WindowPlacementStore
import com.luc4n3x.levyra.desktop.core.stream.YoutubeStreamResolver
import com.luc4n3x.levyra.desktop.core.stream.DesktopHighQualityResolver
import com.luc4n3x.levyra.domain.HighQualityAudioMode
import com.luc4n3x.levyra.desktop.player.AudioPlayer
import com.luc4n3x.levyra.desktop.player.VlcAudioPlayer
import com.luc4n3x.levyra.desktop.player.VlcMp3Transcoder
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AppContainer {
    val paths: AppPaths = AppPaths.default()
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settingsStore: SettingsStore = SettingsStore.create(paths)
    val libraryStore: LibraryStore = LibraryStore.create(paths)
    val sessionStore: SessionStore = SessionStore.create(paths)
    val downloadStore: DownloadStore = DownloadStore.create(paths)
    val windowPlacementStore: WindowPlacementStore = WindowPlacementStore.create(paths)
    val localLibraryStore: LocalLibraryStore = LocalLibraryStore.create(paths)

    private val initialSettings = settingsStore.current.also { settings ->
        com.luc4n3x.levyra.data.network.CloudflareWorkerConfig.configure(
            com.luc4n3x.levyra.data.network.CloudflareWorkerSettings(
                enabled = settings.cloudflareWorkerEnabled,
                baseUrl = settings.cloudflareWorkerUrl,
                token = settings.cloudflareWorkerToken
            )
        )
        ExtractorRuntime.ensureInitialized(settings.language, settings.contentCountry)
    }

    init {
        scope.launch {
            settingsStore.settings.collectLatest { settings ->
                com.luc4n3x.levyra.data.network.CloudflareWorkerConfig.configure(
                    com.luc4n3x.levyra.data.network.CloudflareWorkerSettings(
                        enabled = settings.cloudflareWorkerEnabled,
                        baseUrl = settings.cloudflareWorkerUrl,
                        token = settings.cloudflareWorkerToken
                    )
                )
            }
        }
    }
    val youtubeMusicAccounts = DesktopYoutubeMusicAccounts(paths.root) {
        MoodsRepository.innerTubeLanguage(settingsStore.current.language.tag)
    }
    val browserCookieImport = BrowserCookieImport()
    private val playlistSync = DesktopPlaylistSync(youtubeMusicAccounts, libraryStore, {
        MoodsRepository.innerTubeLanguage(settingsStore.current.language.tag)
    })
    private val catalogRepository = CatalogRepository(
        personalBrowse = youtubeMusicAccounts::browse,
        personalAccount = { youtubeMusicAccounts.activeAccountId }
    )
    val mornyeCache = com.luc4n3x.levyra.desktop.core.mornye.DesktopMornyeCacheEngine(
        cacheDir = paths.root.resolve("mornye-cache"),
        scope = scope,
        maxCacheBytesProvider = { settingsStore.current.mornyeMaxCacheMb * 1024L * 1024L }
    )
    val mornyeRustBridge = com.luc4n3x.levyra.desktop.core.mornye.DesktopMornyeRustBridge(
        dataRoot = paths.root,
        registryUrlProvider = { settingsStore.current.mornyeRegistryUrl },
        maxCacheMbProvider = { settingsStore.current.mornyeMaxCacheMb }
    )
    private val youtubeResolver = YoutubeStreamResolver()
    private val streamResolver = com.luc4n3x.levyra.desktop.core.mornye.MornyeCachingStreamResolver(
        delegate = DirectStreamResolver(DesktopHighQualityResolver.create(scope, youtubeResolver, paths.root.resolve("cache"),
            { HighQualityAudioMode.fromStorage(settingsStore.current.highQualityAudioMode) })),
        cache = mornyeCache,
        isEnabled = { settingsStore.current.mornyeCacheOnPlayEnabled },
        rustBridge = mornyeRustBridge
    )
    private val downloadResolver = com.luc4n3x.levyra.desktop.core.mornye.MornyeCachingStreamResolver(
        delegate = DirectStreamResolver(DesktopHighQualityResolver.create(scope, YoutubeStreamResolver(), paths.root.resolve("cache"),
            { HighQualityAudioMode.fromStorage(settingsStore.current.highQualityAudioMode) }, forDownload = true)),
        cache = mornyeCache,
        isEnabled = { settingsStore.current.mornyeCacheOnPlayEnabled },
        rustBridge = mornyeRustBridge
    )
    private val chartsRepository = ChartsRepository(editorial = EditorialCatalog(paths.root.resolve("cache/editorial.json")))
    private val lyricsRepository = LyricsRepository()
    private val sponsorBlockRepository = SponsorBlockRepository()

    internal val updateController: DesktopUpdateController = DesktopUpdateController(
        scope = scope,
        paths = paths
    )

    val playbackController: PlaybackController = PlaybackController(
        scope = scope,
        resolver = streamResolver,
        catalog = catalogRepository,
        settingsStore = settingsStore,
        libraryStore = libraryStore,
        sessionStore = sessionStore,
        sponsorBlock = sponsorBlockRepository,
        playerFactory = ::createAudioPlayer,
        findLibraryFile = { track ->
            withContext(Dispatchers.IO) {
                val downloaded = downloadStore.current.records.firstOrNull { rec ->
                    if (!rec.isPlayable || rec.filePath.isBlank()) return@firstOrNull false
                    val idMatch = rec.id == track.id || rec.track.id == track.id
                    val metaMatch = !idMatch &&
                        track.title.isNotBlank() &&
                        rec.track.title.trim().equals(track.title.trim(), ignoreCase = true) &&
                        (track.artist.isBlank() ||
                            rec.track.artist.trim().equals(track.artist.trim(), ignoreCase = true))
                    (idMatch || metaMatch) && java.nio.file.Files.isRegularFile(java.nio.file.Path.of(rec.filePath))
                }
                if (downloaded != null) {
                    com.luc4n3x.levyra.desktop.core.localmusic.LocalMediaSource(
                        url = java.nio.file.Path.of(downloaded.filePath).toUri().toASCIIString(),
                        label = downloaded.mediaLabel.ifBlank { "Offline" }
                    )
                } else if (!settingsStore.current.preferLocalAudio) {
                    null
                } else {
                    localLibraryStore.current.index.playableMatch(track)
                }
            }
        }
    )

    val downloadController: OfflineDownloadController = OfflineDownloadController(
        scope = scope,
        paths = paths,
        resolver = downloadResolver,
        catalog = catalogRepository,
        settingsStore = settingsStore,
        store = downloadStore,
        sponsorBlock = sponsorBlockRepository,
        transcodeToMp3 = { source, target ->
            VlcMp3Transcoder.transcode(
                source = source,
                target = target,
                preferredDirectory = settingsStore.current.vlcDirectory,
                bundledDirectory = bundledVlcDirectory()
            )
        }
    )

    private val localMusicController = LocalMusicController(
        scope = scope,
        store = localLibraryStore,
        paths = paths
    )

    private val editorialPicks = EditorialPicksService(ExtractorHttp.client, paths.root.resolve("editorial-covers"))

    private val desktopUserAgent = "Levyra/${com.luc4n3x.levyra.desktop.app.AppInfo.version()} Desktop"
    private val appleTokenProvider = com.luc4n3x.levyra.data.apple.AppleDeveloperTokenProvider(ExtractorHttp.client)
    val appleCatalog = com.luc4n3x.levyra.data.apple.AppleMusicEditorialRepository(
        baseClient = ExtractorHttp.client,
        cacheRoot = paths.artworkCache.parent.toFile(),
        tokenProvider = appleTokenProvider,
        userAgent = desktopUserAgent
    )
    private val artistBiographies = com.luc4n3x.levyra.desktop.app.state.ArtistBiographyService(
        lore = com.luc4n3x.levyra.data.lore.ArtistLoreRepository(null, ExtractorHttp.client, desktopUserAgent),
        apple = appleCatalog
    )

    private val catalogController = CatalogController(
        scope = scope,
        catalog = catalogRepository,
        libraryStore = libraryStore,
        editorialPicks = editorialPicks,
        artistBiography = { name, browseId -> artistBiographies.biography(name, browseId, settingsStore.current.language.tag) },
        isLocalMode = { settingsStore.current.localMode },
        localTracksProvider = {
            val localTracks = localMusicController.state.value.index.tracks
                .ifEmpty { localLibraryStore.current.index.tracks }
                .map { it.toTrack() }
            val downloadedTracks = downloadStore.current.records
                .filter { it.isPlayable }
                .map { it.playableTrack() }
            localTracks + downloadedTracks
        }
    )

    private val discoverController = DiscoverController(
        scope = scope,
        charts = chartsRepository
    )

    private val soundtrackController = SoundtrackController(
        scope = scope,
        catalog = catalogRepository
    )

    private val lyricsController = LyricsController(
        scope = scope,
        repository = lyricsRepository
    )

    private val moodsRepository = MoodsRepository(personalBrowse = { browseId, language -> youtubeMusicAccounts.browse(browseId, language) })

    private val moodsController = MoodsController(scope, moodsRepository)

    private val discoverySources = com.luc4n3x.levyra.desktop.app.state.DesktopDiscoverySources(
        catalog = catalogRepository,
        charts = chartsRepository,
        moods = moodsRepository,
        apple = appleCatalog,
        client = ExtractorHttp.client,
        userAgent = desktopUserAgent,
        language = { MoodsRepository.innerTubeLanguage(settingsStore.current.language.tag) },
        contentCountry = { settingsStore.current.contentCountry }
    )

    private val homeFeedController = HomeFeedController(
        scope = scope,
        catalog = catalogRepository,
        libraryStore = libraryStore,
        moods = moodsRepository,
        editorialPicks = editorialPicks,
        initialLocalMode = initialSettings.localMode
    )

    private val radioController = RadioController(scope, paths)

    private val exploreController = ExploreController(scope, chartsRepository)

    private val relayController = RelayController(
        scope = scope,
        paths = paths,
        settingsStore = settingsStore,
        playback = playbackController,
        localLibrary = localLibraryStore,
        library = libraryStore
    )

    private val podcastController = PodcastController(scope, PodcastRepository(), PodcastLibraryStore.create(paths), playbackController)

    val unisonClient = com.luc4n3x.levyra.desktop.core.unison.DesktopRemoteUnisonClient(scope)

    private val cloudSyncMutex = kotlinx.coroutines.sync.Mutex()
    private val cloudSyncDirty = java.util.concurrent.atomic.AtomicBoolean(false)
    private val applyingRemoteSync = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun isCloudSyncConfigured(): Boolean {
        val s = settingsStore.current
        return s.cloudSyncEnabled &&
            s.cloudflareWorkerUrl.trim().startsWith("https://") &&
            com.luc4n3x.levyra.desktop.core.sync.CloudflareStatsSyncEngine.isValidSyncId(s.cloudSyncId)
    }

    suspend fun syncCloudStatsNow(): com.luc4n3x.levyra.desktop.core.sync.CloudSyncResult =
        cloudSyncMutex.withLock {
            val current = settingsStore.current
            val result = com.luc4n3x.levyra.desktop.core.sync.CloudflareStatsSyncEngine.syncNow(
                current.cloudflareWorkerUrl,
                current.cloudflareWorkerToken,
                current.cloudSyncId,
                libraryStore.current
            )
            val remoteSnapshot = result.remoteSnapshot
            val merged = result.mergedLibrary
            if (result.ok && remoteSnapshot != null) {
                applyingRemoteSync.set(true)
                try {
                    libraryStore.applyMergedLibraryTransform { latest ->
                        com.luc4n3x.levyra.desktop.core.sync.CloudflareStatsSyncEngine.mergeSnapshotIntoLibrary(latest, remoteSnapshot)
                    }
                } finally {
                    applyingRemoteSync.set(false)
                }
                settingsStore.update { it.copy(cloudSyncLastSyncedAt = result.syncedAt) }
                cloudSyncDirty.set(false)
            } else if (result.ok && merged != null) {
                applyingRemoteSync.set(true)
                try {
                    libraryStore.applyMergedLibrary(merged)
                } finally {
                    applyingRemoteSync.set(false)
                }
                settingsStore.update { it.copy(cloudSyncLastSyncedAt = result.syncedAt) }
                cloudSyncDirty.set(false)
            }
            result
        }

    val appModel: LevyraAppModel = LevyraAppModel(
        scope = scope,
        paths = paths,
        settingsStore = settingsStore,
        libraryStore = libraryStore,
        catalogController = catalogController,
        discoverController = discoverController,
        soundtrackController = soundtrackController,
        moodsController = moodsController,
        homeFeedController = homeFeedController,
        radioController = radioController,
        exploreController = exploreController,
        podcastController = podcastController,
        lyricsController = lyricsController,
        playbackController = playbackController,
        downloadController = downloadController,
        localMusicController = localMusicController,
        discoveryDeckController = DiscoveryDeckController(
            scope = scope,
            libraryStore = libraryStore,
            engine = com.luc4n3x.levyra.feature.discovery.DiscoveryEngine(discoverySources.sources()),
            interactionStore = JsonFileStore(
                file = paths.root.resolve("discovery-interactions.json"),
                serializer = String.serializer(),
                defaultValue = { "" }
            ),
            levelStore = JsonFileStore(
                file = paths.root.resolve("discovery-level.json"),
                serializer = String.serializer(),
                defaultValue = { "" }
            ),
            legacyDismissed = JsonFileStore(
                file = paths.root.resolve("discovery-dismissed.json"),
                serializer = kotlinx.serialization.builtins.ListSerializer(String.serializer()),
                defaultValue = { emptyList() }
            )::read,
            loadScenes = discoverySources::scenes,
            previewUrl = { track ->
                val settings = settingsStore.current
                val playable = if (track.videoUrl.isBlank()) catalogRepository.findPlayable(track) ?: track else track
                streamResolver.resolve(playable, settings.audioQuality, settings.preferredCodec).url
            },
            playerFactory = ::createAudioPlayer,
            pauseMain = {
                if (playbackController.state.value.isPlaying) {
                    playbackController.togglePlayPause()
                    true
                } else {
                    false
                }
            },
            resumeMain = { if (!playbackController.state.value.isPlaying) playbackController.togglePlayPause() },
            playTracks = { tracks, start -> playbackController.playTracks(tracks.map { downloadController.completedTrack(it) ?: it }, start) },
            language = { settingsStore.current.language.tag }
        ),
        youtubeMusicAccounts = youtubeMusicAccounts,
        browserCookieImport = browserCookieImport,
        playlistSync = playlistSync,
        relayController = relayController,
        unisonClient = unisonClient,
        mornyeCache = mornyeCache,
        mornyeRustBridge = mornyeRustBridge,
        onSyncCloudStats = ::syncCloudStatsNow,
        donationGoal = com.luc4n3x.levyra.data.donation.DonationGoalRepository(
            client = ExtractorHttp.client,
            url = com.luc4n3x.levyra.data.donation.DONATION_GOAL_URL,
            userAgent = desktopUserAgent,
            scope = scope
        )
    )

    init {
        scope.launch { youtubeMusicAccounts.load() }
        relayController.start()
        val playlistSyncRequests = Channel<Unit>(Channel.CONFLATED)
        scope.launch {
            for (request in playlistSyncRequests) {
                try {
                    playlistSync.syncDue()
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (_: Exception) {
                }
            }
        }
        scope.launch {
            libraryStore.library
                .map { data -> data.playlistSyncs.map { it.playlistId to it.autoSync } to data.playlists.associate { it.id to it.updatedAt } }
                .distinctUntilChanged()
                .collectLatest { (links, _) ->
                    if (links.none { it.second }) return@collectLatest
                    delay(PLAYLIST_SYNC_DEBOUNCE_MS)
                    playlistSyncRequests.trySend(Unit)
                }
        }
        scope.launch {
            while (true) {
                delay(PLAYLIST_SYNC_REFRESH_MS)
                playlistSyncRequests.trySend(Unit)
            }
        }
        scope.launch {
            youtubeMusicAccounts.accounts
                .map { accounts -> accounts.firstOrNull { it.active }?.id }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    catalogRepository.forgetGeneratedMixes()
                    homeFeedController.reloadCurated()
                }
        }
        if (initialSettings.resumeOnStartup) {
            playbackController.restoreSession()
        }
        scope.launch {
            playbackController.state
                .map { Triple(it.current?.id, it.isPlaying, it.positionMs / 2_000L) }
                .distinctUntilChanged()
                .collect {
                    val state = playbackController.state.value
                    val current = state.current ?: return@collect
                    unisonClient.broadcastPlayback(current, state.positionMs, state.isPlaying)
                }
        }
        scope.launch {
            unisonClient.incomingSync.collect { sync ->
                val state = playbackController.state.value
                val current = state.current
                if (current?.id != sync.trackId) {
                    val track = com.luc4n3x.levyra.desktop.core.model.Track(
                        id = sync.trackId,
                        title = sync.title.ifBlank { sync.trackId },
                        artist = sync.artist,
                        artworkUrl = sync.artworkUrl,
                        durationMs = sync.durationMs,
                        videoUrl = "https://music.youtube.com/watch?v=${sync.trackId}"
                    )
                    playbackController.playTracks(listOf(track), 0)
                    if (sync.positionMs > 2_000L) {
                        delay(800L)
                        playbackController.seekTo(sync.positionMs)
                    }
                    if (!sync.isPlaying) {
                        playbackController.pauseLocalPlayback()
                    }
                } else {
                    if (kotlin.math.abs(state.positionMs - sync.positionMs) > 2_500L) {
                        playbackController.seekTo(sync.positionMs)
                    }
                    if (sync.isPlaying && !state.isPlaying) {
                        playbackController.togglePlayPause()
                    } else if (!sync.isPlaying && state.isPlaying) {
                        playbackController.pauseLocalPlayback()
                    }
                }
            }
        }
        scope.launch {
            libraryStore.library
                .map { lib ->
                    listOf(
                        lib.history.map { it.track.id to it.playCount },
                        lib.ratings,
                        lib.ratingUpdatedAt,
                        lib.favorites.map { it.id },
                        lib.favoriteUpdatedAt,
                        lib.playlists.map { Triple(it.id, it.name, it.updatedAt) },
                        lib.deletedPlaylists,
                        lib.followedArtists.map { it.id },
                        lib.followedArtistUpdatedAt,
                        lib.excludedArtists,
                        lib.excludedArtistUpdatedAt
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest {
                    if (applyingRemoteSync.get()) return@collectLatest
                    cloudSyncDirty.set(true)
                    if (!isCloudSyncConfigured()) return@collectLatest
                    delay(CLOUD_SYNC_DEBOUNCE_MS)
                    runCatching { syncCloudStatsNow() }
                }
        }
        scope.launch {
            delay(500L)
            if (isCloudSyncConfigured()) {
                runCatching { syncCloudStatsNow() }
            }
            while (isActive) {
                val interval = if (cloudSyncDirty.get()) CLOUD_SYNC_RETRY_MS else CLOUD_SYNC_PERIODIC_MS
                delay(interval)
                if (isCloudSyncConfigured()) {
                    runCatching { syncCloudStatsNow() }
                }
            }
        }
    }

    fun shutdown() {
        if (cloudSyncDirty.get() && isCloudSyncConfigured()) {
            runCatching {
                runBlocking {
                    withTimeoutOrNull(CLOUD_SYNC_SHUTDOWN_FLUSH_MS) {
                        syncCloudStatsNow()
                    }
                }
            }
        }
        unisonClient.disconnect()
        relayController.shutdown()
        localMusicController.shutdown()
        updateController.shutdown()
        downloadController.shutdown()
        playbackController.shutdown()
        com.luc4n3x.levyra.desktop.core.stream.DesktopJumoStream.shared.close()
        scope.cancel()
    }

    private fun createAudioPlayer(): AudioPlayer = VlcAudioPlayer.create(
        preferredDirectory = settingsStore.current.vlcDirectory,
        bundledDirectory = bundledVlcDirectory()
    )

    companion object {
        private const val PLAYLIST_SYNC_DEBOUNCE_MS = 2_000L
        private const val PLAYLIST_SYNC_REFRESH_MS = 15 * 60_000L
        private const val CLOUD_SYNC_DEBOUNCE_MS = 3_000L
        private const val CLOUD_SYNC_RETRY_MS = 15_000L
        private const val CLOUD_SYNC_PERIODIC_MS = 60_000L
        private const val CLOUD_SYNC_SHUTDOWN_FLUSH_MS = 2_500L
        fun bundledVlcDirectory(): Path? {
            val resources = System.getProperty("compose.application.resources.dir").orEmpty()
            if (resources.isBlank()) return null
            return Paths.get(resources, "vlc")
        }
    }
}
