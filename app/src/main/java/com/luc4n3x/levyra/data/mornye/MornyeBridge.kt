package com.luc4n3x.levyra.data.mornye

import android.content.Context
import android.content.SharedPreferences
import com.luc4n3x.levyra.domain.Track
import com.mornye.backend.CacheOnPlayEngine
import com.mornye.backend.CacheOnPlayResult
import com.mornye.backend.CacheOnPlayStats
import com.mornye.backend.ExtensionManager
import com.mornye.backend.ExtensionRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference

enum class MornyeAudioQuality(
    val id: String,
    val label: String,
    val shortLabel: String,
    val wireQuality: String,
    val approxSize: String
) {
    DATA_SAVER("LOW", "Data Saver (128 kbps)", "128k", "LOW", "~3 MB"),
    HIGH_320("HIGH", "High (320 kbps)", "320k", "HIGH", "~8 MB"),
    LOSSLESS("LOSSLESS", "Lossless (FLAC 16-bit)", "FLAC", "LOSSLESS", "~30 MB"),
    HI_RES("HI_RES", "Hi-Res (FLAC 24-bit)", "Hi-Res", "HI_RES", "~60 MB");

    val prefersLossyProviders: Boolean get() = this == DATA_SAVER || this == HIGH_320

    companion object {
        fun fromId(raw: String?): MornyeAudioQuality =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: HIGH_320
    }
}

data class MornyeSettings(
    val cacheOnPlayEnabled: Boolean = true,
    val flacDownloadsEnabled: Boolean = true,
    val streamingQuality: MornyeAudioQuality = MornyeAudioQuality.HIGH_320,
    val downloadQuality: MornyeAudioQuality = MornyeAudioQuality.HIGH_320,
    val maxCacheMb: Long = 1024L,
    val registryUrls: List<String> = listOf("https://raw.githubusercontent.com/mornyeapp/Mornye-Extension/main/registry.json")
)

data class MornyeInstalledExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean
)

data class MornyeCatalogExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val registryUrl: String,
    val installed: Boolean
)

data class MornyeDownloadOutcome(
    val file: File,
    val provider: String,
    val codec: String,
    val bitDepth: Int,
    val sampleRate: Int,
    val cacheHit: Boolean = false
)

data class MornyeVerificationRequest(
    val extensionId: String,
    val authUrl: String,
    internal val completion: CompletableDeferred<Boolean>
)

data class MornyeDownloadChoiceRequest(
    val track: Track,
    val onConfirm: (quality: MornyeAudioQuality, providerId: String?) -> Unit
)

/**
 * Kotlin bridge to Mornye's Rust backend (`libmornye_mobile.so` via UniFFI)
 * for extension management, Rust Cache-on-Play streaming, and FLAC downloads.
 */
object MornyeBridge {
    private const val PREFS_NAME = "levyra_mornye_bridge"
    private const val KEY_CACHE_ON_PLAY = "cache_on_play_enabled"
    private const val KEY_FLAC_DOWNLOADS = "flac_downloads_enabled"
    private const val KEY_STREAMING_QUALITY = "streaming_quality"
    private const val KEY_DOWNLOAD_QUALITY = "download_quality"
    private const val KEY_MAX_CACHE_MB = "max_cache_mb"
    private const val KEY_REGISTRIES = "registry_urls_json"
    private const val KEY_MASTER_KEY = "master_key_b64"

    private val settingsState = AtomicReference(MornyeSettings())
    private val initLock = Any()
    private val verificationMutex = Mutex()
    private val _pendingVerification = MutableStateFlow<MornyeVerificationRequest?>(null)
    val pendingVerification: StateFlow<MornyeVerificationRequest?> = _pendingVerification.asStateFlow()

    private val _pendingDownloadChoice = MutableStateFlow<MornyeDownloadChoiceRequest?>(null)
    val pendingDownloadChoice: StateFlow<MornyeDownloadChoiceRequest?> = _pendingDownloadChoice.asStateFlow()

    private val nextDownloadOverrides = java.util.concurrent.ConcurrentHashMap<String, Pair<MornyeAudioQuality, String?>>()

    fun requestDownloadChoice(
        track: Track,
        onConfirm: (quality: MornyeAudioQuality, providerId: String?) -> Unit
    ) {
        _pendingDownloadChoice.value = MornyeDownloadChoiceRequest(track, onConfirm)
    }

    fun dismissDownloadChoice() {
        _pendingDownloadChoice.value = null
    }

    fun setNextDownloadOverride(track: Track, quality: MornyeAudioQuality, providerId: String?) {
        val key = track.id.ifBlank { "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}" }
        nextDownloadOverrides[key] = quality to providerId?.takeIf { it.isNotBlank() }
    }

    private fun consumeDownloadOverride(track: Track): Pair<MornyeAudioQuality, String?>? {
        val key = track.id.ifBlank { "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}" }
        return nextDownloadOverrides.remove(key)
    }

    fun isReadyForFlacDownloads(): Boolean =
        settingsState.get().flacDownloadsEnabled && loadedExtensionsCount > 0

    fun cancelVerification(request: MornyeVerificationRequest) {
        if (_pendingVerification.value == request) {
            _pendingVerification.value = null
        }
        request.completion.complete(false)
    }

    fun tryCompleteVerificationFromUrl(request: MornyeVerificationRequest, rawUrl: String): Boolean {
        if (request.completion.isCompleted) return true
        val uri = runCatching { android.net.Uri.parse(rawUrl) }.getOrNull() ?: return false
        val grant = uri.getQueryParameter("grant")?.trim().orEmpty()
        val code = uri.getQueryParameter("code")?.trim().orEmpty()
        val state = uri.getQueryParameter("state")?.trim().orEmpty()
        if (grant.isBlank() && code.isBlank()) return false

        val mgr = manager ?: return false
        val targetExt = if (state.isNotBlank()) {
            runCatching { mgr.environment().consumeCallbackState(state) }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: request.extensionId
        } else {
            request.extensionId
        }

        // Run setSessionGrant + completeGrant off the main thread to avoid NetworkOnMainThread/UI jank.
        Thread {
            val ok = runCatching {
                if (grant.isNotBlank()) {
                    mgr.environment().setSessionGrant(targetExt, grant)
                    val actionResult = mgr.invokeAction(targetExt, "completeGrant")
                    Timber.i("Mornye completeGrant(%s) -> %s", targetExt, actionResult.take(200))
                } else {
                    mgr.environment().setAuthCode(targetExt, code)
                }
                true
            }.onFailure { Timber.w(it, "Mornye verification grant apply failed for %s", targetExt) }
                .getOrDefault(false)

            if (ok) {
                Timber.i("Mornye verification completed for %s", targetExt)
                if (_pendingVerification.value == request) {
                    _pendingVerification.value = null
                }
                request.completion.complete(true)
            }
        }.start()
        return true
    }

    private suspend fun promptUserVerification(mgr: ExtensionManager, extensionId: String): Boolean =
        verificationMutex.withLock {
            val authUrl = runCatching {
                val raw = mgr.getExtensionPendingAuthJson(extensionId)
                JSONObject(raw).optString("auth_url").trim()
            }.getOrDefault("")
            if (authUrl.isBlank()) return@withLock false

            val deferred = CompletableDeferred<Boolean>()
            val req = MornyeVerificationRequest(extensionId = extensionId, authUrl = authUrl, completion = deferred)
            _pendingVerification.value = req
            try {
                withTimeoutOrNull(180_000L) { deferred.await() } ?: false
            } finally {
                if (_pendingVerification.value == req) {
                    _pendingVerification.value = null
                }
            }
        }

    @Volatile
    private var prefs: SharedPreferences? = null
    @Volatile
    private var manager: ExtensionManager? = null
    @Volatile
    private var repository: ExtensionRepository? = null
    @Volatile
    private var cacheEngine: CacheOnPlayEngine? = null
    @Volatile
    private var loadedExtensionsCount: Int = -1
    private val deezerCache = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, DeezerEnrichment>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DeezerEnrichment>?): Boolean = size > 500
        }
    )

    private suspend fun fastResolveIsrc(context: Context, track: Track): DeezerEnrichment {
        if (track.isrc.isNotBlank()) return DeezerEnrichment(isrc = track.isrc)
        val cacheKey = "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
        deezerCache[cacheKey]?.let { return it }
        val resolved = withTimeoutOrNull(2_500L) { resolveIsrcViaDeezer(context, track) } ?: DeezerEnrichment()
        if (resolved.isrc.isNotBlank()) deezerCache[cacheKey] = resolved
        return resolved
    }

    fun currentSettings(): MornyeSettings = settingsState.get()

    fun ensurePrefs(context: Context): SharedPreferences {
        prefs?.let { return it }
        synchronized(initLock) {
            prefs?.let { return it }
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            val registries = runCatching {
                val arr = JSONArray(sp.getString(KEY_REGISTRIES, "[]") ?: "[]")
                (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            }.getOrDefault(emptyList())
            settingsState.set(
                MornyeSettings(
                    cacheOnPlayEnabled = sp.getBoolean(KEY_CACHE_ON_PLAY, true),
                    flacDownloadsEnabled = sp.getBoolean(KEY_FLAC_DOWNLOADS, true),
                    streamingQuality = MornyeAudioQuality.fromId(sp.getString(KEY_STREAMING_QUALITY, null)),
                    downloadQuality = MornyeAudioQuality.fromId(sp.getString(KEY_DOWNLOAD_QUALITY, null)),
                    maxCacheMb = sp.getLong(KEY_MAX_CACHE_MB, 1024L).coerceIn(128L, 16384L),
                    registryUrls = registries
                )
            )
            return sp
        }
    }

    fun updateSettings(context: Context, transform: (MornyeSettings) -> MornyeSettings): MornyeSettings {
        val sp = ensurePrefs(context)
        val updated = transform(settingsState.get())
        val regJson = JSONArray().apply { updated.registryUrls.forEach(::put) }.toString()
        sp.edit()
            .putBoolean(KEY_CACHE_ON_PLAY, updated.cacheOnPlayEnabled)
            .putBoolean(KEY_FLAC_DOWNLOADS, updated.flacDownloadsEnabled)
            .putString(KEY_STREAMING_QUALITY, updated.streamingQuality.id)
            .putString(KEY_DOWNLOAD_QUALITY, updated.downloadQuality.id)
            .putLong(KEY_MAX_CACHE_MB, updated.maxCacheMb)
            .putString(KEY_REGISTRIES, regJson)
            .apply()
        settingsState.set(updated)
        manager?.let { mgr -> runCatching { syncProvidersLocked(mgr, updated.streamingQuality) } }
        cacheEngine?.setMaxBytes((updated.maxCacheMb * 1024L * 1024L).toULong())
        repository?.let { repo ->
            runCatching { repo.setRegistryUrls(updated.registryUrls) }
        }
        return updated
    }

    private fun getOrCreateMasterKey(sp: SharedPreferences): String {
        sp.getString(KEY_MASTER_KEY, null)?.takeIf { existing ->
            runCatching {
                android.util.Base64.decode(existing, android.util.Base64.DEFAULT).size == 32
            }.getOrDefault(false)
        }?.let { return it }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        sp.edit().putString(KEY_MASTER_KEY, b64).apply()
        return b64
    }

    private fun ensureInitialized(context: Context): Triple<ExtensionManager, ExtensionRepository, CacheOnPlayEngine> {
        val m = manager
        val r = repository
        val c = cacheEngine
        if (m != null && r != null && c != null) return Triple(m, r, c)

        synchronized(initLock) {
            val m2 = manager
            val r2 = repository
            val c2 = cacheEngine
            if (m2 != null && r2 != null && c2 != null) return Triple(m2, r2, c2)

            val appCtx = context.applicationContext
            val sp = ensurePrefs(appCtx)
            val srcDir = File(appCtx.filesDir, "mornye_extensions_src").apply { mkdirs() }
            val dataDir = File(appCtx.filesDir, "mornye_extensions_data").apply { mkdirs() }
            val repoCacheDir = File(appCtx.cacheDir, "mornye_repo_cache").apply { mkdirs() }
            val streamCacheDir = File(appCtx.cacheDir, "mornye_stream_cache").apply { mkdirs() }
            val masterKey = getOrCreateMasterKey(sp)

            val newManager = ExtensionManager(
                sourceDirectory = srcDir.absolutePath,
                dataDirectory = dataDir.absolutePath,
                masterKey = masterKey,
                appVersion = "5.4.5",
                timeoutMs = 45_000UL
            )
            runCatching { newManager.loadAll() }
                .onFailure { Timber.w(it, "Mornye loadAll initial warning") }

            val newRepo = ExtensionRepository(
                manager = newManager,
                cacheDirectory = repoCacheDir.absolutePath
            )
            val current = settingsState.get()
            if (current.registryUrls.isNotEmpty()) {
                runCatching { newRepo.setRegistryUrls(current.registryUrls) }
            }

            val newCache = CacheOnPlayEngine(
                manager = newManager,
                cacheDirectory = streamCacheDir.absolutePath,
                maxBytes = (current.maxCacheMb * 1024L * 1024L).toULong()
            )

            manager = newManager
            repository = newRepo
            cacheEngine = newCache
            refreshEnabledCountLocked(newManager)
            return Triple(newManager, newRepo, newCache)
        }
    }

    private fun syncProvidersLocked(
        mgr: ExtensionManager,
        quality: MornyeAudioQuality = settingsState.get().streamingQuality
    ): List<MornyeInstalledExtension> {
        val list = runCatching { parseInstalled(mgr.installed()) }.getOrDefault(emptyList())
        val enabledIds = list.filter { it.enabled }.map { it.id }
        loadedExtensionsCount = enabledIds.size
        enabledIds.forEach { id ->
            runCatching { mgr.initialize(id, "{}") }
                .onFailure { Timber.d(it, "Mornye initialize(%s) skipped", id) }
        }
        // Prioritize unencrypted native audio providers; skip CENC-encrypted CMAF providers
        // (amazon/apple-music) that require external FFmpeg decryption.
        val cencEncryptedProviders = setOf("amazon", "apple-music")
        // Keep fast, working providers (qobuz-web, tidal-web) at the top so playback never stalls
        // for 60s timing out on dead providers before falling back.
        val preferredOrder = if (quality.prefersLossyProviders) {
            listOf("tidal-web", "qobuz-web", "deezer", "jiosaavn", "soundcloud", "ytmusic-spotiflac")
        } else {
            listOf("qobuz-web", "tidal-web", "deezer", "jiosaavn", "soundcloud", "ytmusic-spotiflac")
        }
        val ordered = enabledIds
            .filterNot { it in cencEncryptedProviders }
            .sortedWith(
                compareBy<String> { id ->
                    val idx = preferredOrder.indexOf(id)
                    if (idx >= 0) idx else preferredOrder.size
                }.thenBy { it }
            )
        runCatching { mgr.setProviderPriority("download", ordered) }
            .onFailure { Timber.w(it, "Mornye setProviderPriority(download) failed") }
        runCatching { mgr.setFallbackProviders(ordered) }
            .onFailure { Timber.w(it, "Mornye setFallbackProviders failed") }
        Timber.i("Mornye synced %d enabled extension(s): %s", ordered.size, ordered.joinToString())
        return list
    }

    private fun refreshEnabledCountLocked(mgr: ExtensionManager) {
        syncProvidersLocked(mgr)
    }

    fun hasEnabledExtensions(context: Context): Boolean {
        ensurePrefs(context)
        if (loadedExtensionsCount >= 0) return loadedExtensionsCount > 0
        return runCatching {
            val (mgr, _, _) = ensureInitialized(context)
            refreshEnabledCountLocked(mgr)
            loadedExtensionsCount > 0
        }.getOrDefault(false)
    }

    suspend fun listInstalled(context: Context): List<MornyeInstalledExtension> = withContext(Dispatchers.IO) {
        val (mgr, _, _) = ensureInitialized(context)
        val list = parseInstalled(mgr.installed())
        loadedExtensionsCount = list.count { it.enabled }
        list
    }

    suspend fun addRegistryUrl(context: Context, rawUrl: String): String = withContext(Dispatchers.IO) {
        val (_, repo, _) = ensureInitialized(context)
        val resolved = repo.resolveRegistryUrl(rawUrl.trim())
        val updated = updateSettings(context) { cur ->
            if (resolved in cur.registryUrls) cur else cur.copy(registryUrls = cur.registryUrls + resolved)
        }
        repo.setRegistryUrls(updated.registryUrls)
        resolved
    }

    suspend fun removeRegistryUrl(context: Context, url: String) = withContext(Dispatchers.IO) {
        val (_, repo, _) = ensureInitialized(context)
        val updated = updateSettings(context) { cur ->
            cur.copy(registryUrls = cur.registryUrls.filterNot { it == url })
        }
        repo.setRegistryUrls(updated.registryUrls)
    }

    suspend fun fetchCatalog(context: Context, forceRefresh: Boolean = true): List<MornyeCatalogExtension> =
        withContext(Dispatchers.IO) {
            val (mgr, repo, _) = ensureInitialized(context)
            val installedIds = parseInstalled(mgr.installed()).mapTo(hashSetOf()) { it.id }
            val raw = repo.catalog(forceRefresh)
            parseCatalog(raw, installedIds)
        }

    suspend fun installFromRegistry(
        context: Context,
        extensionId: String,
        registryUrl: String = ""
    ): List<MornyeInstalledExtension> = withContext(Dispatchers.IO) {
        val (mgr, repo, _) = ensureInitialized(context)
        val pkgDir = File(context.applicationContext.cacheDir, "mornye_pkg_downloads").apply { mkdirs() }
        val pkgPath = repo.download(extensionId, pkgDir.absolutePath, registryUrl)
        mgr.install(pkgPath)
        runCatching { mgr.setEnabled(extensionId, true) }
        runCatching { mgr.loadAll() }
        syncProvidersLocked(mgr)
    }

    suspend fun setExtensionEnabled(
        context: Context,
        extensionId: String,
        enabled: Boolean
    ): List<MornyeInstalledExtension> = withContext(Dispatchers.IO) {
        val (mgr, _, _) = ensureInitialized(context)
        mgr.setEnabled(extensionId, enabled)
        runCatching { mgr.loadAll() }
        syncProvidersLocked(mgr)
    }

    suspend fun uninstallExtension(context: Context, extensionId: String): List<MornyeInstalledExtension> =
        withContext(Dispatchers.IO) {
            val (mgr, _, _) = ensureInitialized(context)
            runCatching { mgr.cleanup(extensionId) }
            runCatching { mgr.remove(extensionId) }
            syncProvidersLocked(mgr)
        }

    suspend fun cacheStats(context: Context): CacheOnPlayStats = withContext(Dispatchers.IO) {
        val (_, _, cache) = ensureInitialized(context)
        cache.stats()
    }

    suspend fun clearCache(context: Context): Long = withContext(Dispatchers.IO) {
        val (_, _, cache) = ensureInitialized(context)
        cache.clearCache().toLong()
    }

    /**
     * Rust Cache-on-Play: resolves or downloads the track via Mornye extensions into
     * the bounded LRU cache and returns the local audio file path for immediate playback.
     */
    suspend fun resolveForPlayback(context: Context, track: Track): MornyeDownloadOutcome? =
        withContext(Dispatchers.IO) {
            val settings = ensurePrefs(context).let { currentSettings() }
            if (!settings.cacheOnPlayEnabled) return@withContext null
            if (!hasEnabledExtensions(context)) return@withContext null

            try {
                val (mgr, _, cache) = ensureInitialized(context)
                val quality = settings.streamingQuality
                val trackKey = buildTrackKey(track, quality)
                val cachedPath = cache.lookupCached(trackKey)
                if (!cachedPath.isNullOrBlank()) {
                    val cachedFile = File(cachedPath)
                    if (cachedFile.isFile && cachedFile.length() > 0L) {
                        return@withContext MornyeDownloadOutcome(
                            file = cachedFile,
                            provider = "mornye_cache",
                            codec = cachedFile.extension.uppercase(),
                            bitDepth = 0,
                            sampleRate = 0,
                            cacheHit = true
                        )
                    }
                }
                val enriched = fastResolveIsrc(context, track)

                // Fast 320k / 96k path: try JioSaavn first with its native AAC_320 / AAC_96 quality string
                // (~7 MB / ~2s, zero verification popups) before Tidal HIGH and Qobuz FLAC fallback.
                var saavnHit: CacheOnPlayResult? = null
                if (quality.prefersLossyProviders) {
                    val installed = parseInstalled(mgr.installed()).filter { it.enabled }.map { it.id }
                    if ("jiosaavn" in installed) {
                        val saavnQuality = if (quality == MornyeAudioQuality.DATA_SAVER) "AAC_96" else "AAC_320"
                        runCatching { mgr.setProviderPriority("download", listOf("jiosaavn")) }
                        runCatching { mgr.setFallbackProviders(emptyList()) }
                        val saavnJson = buildDownloadRequestJson(
                            track = track,
                            outputDir = "",
                            enriched = enriched,
                            quality = quality,
                            wireQualityOverride = saavnQuality,
                            embedMetadata = false
                        )
                        val saavnRes = cache.resolveOrDownload(trackKey, saavnJson)
                        if (saavnRes.success && saavnRes.filePath.isNotBlank()) {
                            saavnHit = saavnRes
                        } else {
                            Timber.d("Mornye jiosaavn %s miss for %s: %s", saavnQuality, track.title, saavnRes.error)
                        }
                    }
                }

                var res: CacheOnPlayResult = saavnHit ?: run {
                    syncProvidersLocked(mgr, quality)
                    val requestJson = buildDownloadRequestJson(
                        track = track,
                        outputDir = "",
                        enriched = enriched,
                        quality = quality,
                        embedMetadata = false
                    )
                    var current = cache.resolveOrDownload(trackKey, requestJson)
                    val skippedVerification = mutableSetOf<String>()
                    var retries = 0
                    while (!current.success && current.error.contains("verification_required", ignoreCase = true) && retries < 3) {
                        val offending = Regex("extension '([^']+)'").find(current.error)?.groupValues?.getOrNull(1)
                            ?: current.provider.takeIf { it.isNotBlank() }
                            ?: break
                        val verified = promptUserVerification(mgr, offending)
                        if (verified) {
                            Timber.i("Mornye verified '%s' — retrying playback", offending)
                            current = cache.resolveOrDownload(trackKey, requestJson)
                            retries++
                            continue
                        }
                        if (!skippedVerification.add(offending)) break
                        Timber.i("Mornye user skipped verification for '%s' — trying next provider", offending)
                        val remaining = parseInstalled(mgr.installed())
                            .filter { it.enabled && it.id !in skippedVerification }
                            .map { it.id }
                        if (remaining.isEmpty()) break
                        runCatching { mgr.setProviderPriority("download", remaining) }
                        runCatching { mgr.setFallbackProviders(remaining) }
                        current = cache.resolveOrDownload(trackKey, requestJson)
                        retries++
                    }
                    current
                }
                if ((!res.success || res.filePath.isBlank()) && quality != MornyeAudioQuality.LOSSLESS) {
                    Timber.i("Mornye %s miss for %s (%s) — falling back to LOSSLESS", quality.id, track.title, res.error)
                    syncProvidersLocked(mgr, MornyeAudioQuality.LOSSLESS)
                    val fallbackKey = buildTrackKey(track, MornyeAudioQuality.LOSSLESS)
                    val fallbackJson = buildDownloadRequestJson(
                        track = track,
                        outputDir = "",
                        enriched = enriched,
                        quality = MornyeAudioQuality.LOSSLESS,
                        embedMetadata = false
                    )
                    res = cache.resolveOrDownload(fallbackKey, fallbackJson)
                }
                if (!res.success || res.filePath.isBlank()) {
                    Timber.d("Mornye Cache-on-Play miss for %s: %s", track.title, res.error)
                    return@withContext null
                }
                val file = File(res.filePath)
                if (!file.isFile || file.length() <= 0L) return@withContext null
                Timber.i(
                    "Mornye Cache-on-Play %s: %s -> %s (%s)",
                    if (res.cacheHit) "HIT" else "DOWNLOADED",
                    track.title,
                    file.name,
                    res.provider
                )
                MornyeDownloadOutcome(
                    file = file,
                    provider = res.provider,
                    codec = res.audioCodec.ifBlank { file.extension.uppercase() },
                    bitDepth = res.bitDepth.toInt(),
                    sampleRate = res.sampleRate.toInt(),
                    cacheHit = res.cacheHit
                )
            } catch (error: Throwable) {
                Timber.w(error, "Mornye Cache-on-Play failed for %s", track.title)
                null
            }
        }

    /**
     * Downloads a FLAC (or best lossless) track via Mornye's Rust extension engine
     * directly into [outputDir] for Levyra's OfflineAudioExporter pipeline.
     */
    suspend fun downloadFlacToDirectory(
        context: Context,
        track: Track,
        outputDir: File
    ): MornyeDownloadOutcome? = withContext(Dispatchers.IO) {
        val settings = ensurePrefs(context).let { currentSettings() }
        if (!settings.flacDownloadsEnabled) return@withContext null
        if (!hasEnabledExtensions(context)) return@withContext null

        try {
            val (mgr, _, cache) = ensureInitialized(context)
            outputDir.mkdirs()

            // Consume any one-shot override chosen in the Mornye Download Picker sheet.
            val override = consumeDownloadOverride(track)
            val quality = override?.first ?: settings.downloadQuality
            val chosenProvider = override?.second
            if (chosenProvider != null) {
                runCatching { mgr.setProviderPriority("download", listOf(chosenProvider)) }
                runCatching { mgr.setFallbackProviders(emptyList()) }
            } else {
                syncProvidersLocked(mgr, quality)
            }
            val trackKey = buildTrackKey(track, quality)
            if (chosenProvider == null) {
                val cachedPath = cache.lookupCached(trackKey)
                if (!cachedPath.isNullOrBlank()) {
                    val cachedFile = File(cachedPath)
                    if (cachedFile.isFile && cachedFile.length() > 0L) {
                        val dest = File(outputDir, "mornye_cached.${cachedFile.extension.ifBlank { "flac" }}")
                        cachedFile.copyTo(dest, overwrite = true)
                        return@withContext MornyeDownloadOutcome(
                            file = dest,
                            provider = "mornye_cache",
                            codec = dest.extension.uppercase(),
                            bitDepth = 0,
                            sampleRate = 0,
                            cacheHit = true
                        )
                    }
                }
            }

            val scope = mgr.environment().grantDownloadDirectories(listOf(outputDir.absolutePath))
            try {
                val enriched = fastResolveIsrc(context, track)

                fun runStrategy(
                    targetQuality: MornyeAudioQuality,
                    providerOverride: String?,
                    wireQualityOverride: String? = null
                ): JSONObject {
                    if (providerOverride != null) {
                        runCatching { mgr.setProviderPriority("download", listOf(providerOverride)) }
                        runCatching { mgr.setFallbackProviders(emptyList()) }
                    } else {
                        syncProvidersLocked(mgr, targetQuality)
                    }
                    val reqJson = buildDownloadRequestJson(
                        track = track,
                        outputDir = outputDir.absolutePath,
                        enriched = enriched,
                        quality = targetQuality,
                        wireQualityOverride = wireQualityOverride,
                        embedMetadata = false
                    )
                    return JSONObject(mgr.downloadByStrategy(reqJson))
                }

                var resolved: JSONObject = if (chosenProvider != null) {
                    // 1. If user picked a specific provider in the Download Picker, try it first.
                    val wire = if (chosenProvider == "jiosaavn") {
                        if (quality == MornyeAudioQuality.DATA_SAVER) "AAC_96" else "AAC_320"
                    } else {
                        null
                    }
                    runStrategy(quality, chosenProvider, wire)
                } else {
                    // 2. Auto mode: try fast JioSaavn AAC_320 / AAC_96 first for lossy qualities.
                    var saavnHit: JSONObject? = null
                    if (quality.prefersLossyProviders) {
                        val installed = parseInstalled(mgr.installed()).filter { it.enabled }.map { it.id }
                        if ("jiosaavn" in installed) {
                            val saavnQuality = if (quality == MornyeAudioQuality.DATA_SAVER) "AAC_96" else "AAC_320"
                            val saavnParsed = runStrategy(quality, "jiosaavn", saavnQuality)
                            val saavnPath = saavnParsed.optString("file_path").ifBlank { saavnParsed.optString("filePath") }
                            if (saavnParsed.optBoolean("success", false) && saavnPath.isNotBlank()) {
                                saavnHit = saavnParsed
                            } else {
                                Timber.d("Mornye download jiosaavn %s miss for %s: %s", saavnQuality, track.title, saavnParsed.optString("error"))
                            }
                        }
                    }

                    // 3. Auto mode main strategy (Tidal / Qobuz / etc.) with verification retry + skip.
                    saavnHit ?: run {
                        var current = runStrategy(quality, null)
                        val skippedVerification = mutableSetOf<String>()
                        var retries = 0
                        while (!current.optBoolean("success", false) &&
                            current.optString("error").contains("verification_required", ignoreCase = true) &&
                            retries < 3
                        ) {
                            val err = current.optString("error")
                            val offending = Regex("extension '([^']+)'").find(err)?.groupValues?.getOrNull(1)
                                ?: current.optString("service").takeIf { it.isNotBlank() }
                                ?: break
                            if (promptUserVerification(mgr, offending)) {
                                current = runStrategy(quality, null)
                                retries++
                                continue
                            }
                            if (!skippedVerification.add(offending)) break
                            val remaining = parseInstalled(mgr.installed())
                                .filter { it.enabled && it.id !in skippedVerification }
                                .map { it.id }
                            if (remaining.isEmpty()) break
                            runCatching { mgr.setProviderPriority("download", remaining) }
                            runCatching { mgr.setFallbackProviders(remaining) }
                            val retryJson = buildDownloadRequestJson(
                                track = track,
                                outputDir = outputDir.absolutePath,
                                enriched = enriched,
                                quality = quality,
                                embedMetadata = false
                            )
                            current = JSONObject(mgr.downloadByStrategy(retryJson))
                            retries++
                        }
                        current
                    }
                }

                // 4. Automatic LOSSLESS fallback (same as Cache-on-Play streaming!) if chosen/auto quality missed.
                val initialPath = resolved.optString("file_path").ifBlank { resolved.optString("filePath") }
                if ((!resolved.optBoolean("success", false) || initialPath.isBlank()) && quality != MornyeAudioQuality.LOSSLESS) {
                    Timber.i("Mornye download %s miss for %s (%s) — falling back to LOSSLESS", quality.id, track.title, resolved.optString("error"))
                    resolved = runStrategy(MornyeAudioQuality.LOSSLESS, null)
                }

                val success = resolved.optBoolean("success", false)
                val path = resolved.optString("file_path").ifBlank { resolved.optString("filePath") }
                if (!success || path.isBlank()) {
                    Timber.w("Mornye download miss for %s: %s", track.title, resolved.optString("error"))
                    return@withContext null
                }
                val file = File(path)
                if (!file.isFile || file.length() <= 0L) return@withContext null
                MornyeDownloadOutcome(
                    file = file,
                    provider = resolved.optString("provider", "mornye"),
                    codec = resolved.optString("audio_codec").ifBlank { file.extension.uppercase() },
                    bitDepth = resolved.optInt("bit_depth", 0),
                    sampleRate = resolved.optInt("sample_rate", 0),
                    cacheHit = false
                )
            } finally {
                scope.release()
            }
        } catch (error: Throwable) {
            Timber.w(error, "Mornye FLAC download failed for %s", track.title)
            null
        }
    }

    private fun buildTrackKey(track: Track, quality: MornyeAudioQuality = MornyeAudioQuality.HIGH_320): String {
        val normTitle = track.title.trim().lowercase()
        val normArtist = track.artist.trim().lowercase()
        val q = quality.id.lowercase()
        return if (track.id.isNotBlank()) "id:${track.id}:$q:$normArtist:$normTitle" else "meta:$q:$normArtist:$normTitle:${track.durationMs}"
    }

    private data class DeezerEnrichment(
        val isrc: String = "",
        val deezerId: String = "",
        val album: String = "",
        val durationMs: Long = 0L
    )

    private val isrcCache = java.util.concurrent.ConcurrentHashMap<String, DeezerEnrichment>()

    private fun resolveIsrcViaDeezer(context: Context, track: Track): DeezerEnrichment {
        val cacheKey = "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
        isrcCache[cacheKey]?.let { return it }

        val cleanTitle = track.title.replace(Regex("\\s*[\\(\\[].*?[\\)\\]]"), "").trim().ifBlank { track.title.trim() }
        val cleanArtist = track.artist.split(",", "&", "feat.", "ft.", ignoreCase = true).firstOrNull()?.trim().orEmpty()
        val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return DeezerEnrichment()

        val result = runCatching {
            val client = com.luc4n3x.levyra.data.network.LevyraHttpClientFactory.externalIntegrations()
            val encoded = java.net.URLEncoder.encode(query, "UTF-8")
            val searchReq = okhttp3.Request.Builder()
                .url("https://api.deezer.com/search/track?q=$encoded&limit=3")
                .get()
                .build()
            val trackId = client.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val data = JSONObject(resp.body.string()).optJSONArray("data") ?: return@use ""
                if (data.length() == 0) return@use ""
                data.optJSONObject(0)?.optLong("id", 0L)?.takeIf { it > 0L }?.toString().orEmpty()
            }
            if (trackId.isBlank()) return@runCatching DeezerEnrichment()

            val detailReq = okhttp3.Request.Builder()
                .url("https://api.deezer.com/track/$trackId")
                .get()
                .build()
            client.newCall(detailReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use DeezerEnrichment(deezerId = trackId)
                val obj = JSONObject(resp.body.string())
                DeezerEnrichment(
                    isrc = obj.optString("isrc").trim(),
                    deezerId = trackId,
                    album = obj.optJSONObject("album")?.optString("title").orEmpty().trim(),
                    durationMs = obj.optLong("duration", 0L) * 1000L
                )
            }
        }.onFailure {
            Timber.d(it, "Deezer ISRC lookup skipped for %s", track.title)
        }.getOrDefault(DeezerEnrichment())

        if (result.isrc.isNotBlank() || result.deezerId.isNotBlank()) {
            Timber.i("Mornye enriched %s -> isrc=%s deezerId=%s", track.title, result.isrc, result.deezerId)
            isrcCache[cacheKey] = result
        }
        return result
    }

    private fun buildDownloadRequestJson(
        track: Track,
        outputDir: String,
        enriched: DeezerEnrichment = DeezerEnrichment(),
        quality: MornyeAudioQuality = MornyeAudioQuality.HIGH_320,
        wireQualityOverride: String? = null,
        embedMetadata: Boolean = true
    ): String {
        val effectiveAlbum = track.album.trim().ifBlank { enriched.album }
        val effectiveDuration = if (track.durationMs > 0L) track.durationMs else enriched.durationMs
        return JSONObject().apply {
            put("track_name", track.title.trim())
            put("artist_name", track.artist.trim())
            put("album_name", effectiveAlbum)
            put("album_artist", track.artist.trim())
            put("cover_url", track.thumbnailUrl)
            put("duration_ms", effectiveDuration)
            if (enriched.isrc.isNotBlank()) put("isrc", enriched.isrc)
            if (enriched.deezerId.isNotBlank()) put("deezer_id", enriched.deezerId)
            put("output_dir", outputDir)
            put("quality", wireQualityOverride ?: quality.wireQuality)
            put("embed_metadata", embedMetadata)
            put("embed_lyrics", false)
            put("use_extensions", true)
            put("use_fallback", true)
            put("item_id", track.id)
        }.toString()
    }

    private fun parseInstalled(rawJson: String): List<MornyeInstalledExtension> {
        val out = mutableListOf<MornyeInstalledExtension>()
        val trimmed = rawJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("extensions") ?: JSONArray()
            else -> JSONArray()
        }
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { continue }
            out += MornyeInstalledExtension(
                id = id,
                name = obj.optString("display_name").ifBlank { obj.optString("name", id) },
                version = obj.optString("version", ""),
                description = obj.optString("description", ""),
                enabled = obj.optBoolean("enabled", true)
            )
        }
        return out
    }

    private fun parseCatalog(rawJson: String, installedIds: Set<String>): List<MornyeCatalogExtension> {
        val out = mutableListOf<MornyeCatalogExtension>()
        val trimmed = rawJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val root = JSONObject(trimmed)
                root.optJSONArray("extensions")
                    ?: root.optJSONArray("items")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { continue }
            out += MornyeCatalogExtension(
                id = id,
                name = obj.optString("display_name").ifBlank { obj.optString("name", id) },
                version = obj.optString("version", ""),
                description = obj.optString("description", ""),
                registryUrl = obj.optString("registry_url", ""),
                installed = id in installedIds
            )
        }
        return out
    }
}
