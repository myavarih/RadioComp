package com.luc4n3x.levyra.desktop.core.mornye

import com.luc4n3x.levyra.desktop.core.extractor.ExtractorHttp
import com.luc4n3x.levyra.desktop.core.model.DesktopSettings
import com.luc4n3x.levyra.desktop.core.model.Track
import com.mornye.backend.CacheOnPlayEngine
import com.mornye.backend.CacheOnPlayResult
import com.mornye.backend.ExtensionManager
import com.mornye.backend.ExtensionRepository
import java.io.File
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class DesktopMornyeInstalledExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean
)

data class DesktopMornyeCatalogExtension(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val registryUrl: String,
    val installed: Boolean
)

data class DesktopMornyeOutcome(
    val file: File,
    val provider: String,
    val codec: String,
    val cacheHit: Boolean
)

class DesktopMornyeRustBridge(
    private val dataRoot: Path,
    private val registryUrlProvider: () -> String = { DesktopSettings.DEFAULT_MORNYE_REGISTRY_URL },
    private val maxCacheMbProvider: () -> Long = { 1024L }
) {
    private val initLock = Any()
    private val isrcCache = ConcurrentHashMap<String, DeezerEnrichment>()

    @Volatile private var manager: ExtensionManager? = null
    @Volatile private var repository: ExtensionRepository? = null
    @Volatile private var cacheEngine: CacheOnPlayEngine? = null
    @Volatile private var loadedEnabledCount: Int = -1
    @Volatile private var unavailableReason: String? = null

    val isAvailable: Boolean get() = unavailableReason == null

    fun statusSummary(): String = unavailableReason ?: "Mornye Rust engine ready"

    private fun ensureInitialized(): Triple<ExtensionManager, ExtensionRepository, CacheOnPlayEngine>? {
        if (unavailableReason != null) return null
        val m = manager
        val r = repository
        val c = cacheEngine
        if (m != null && r != null && c != null) return Triple(m, r, c)

        return synchronized(initLock) {
            if (unavailableReason != null) return@synchronized null
            val m2 = manager
            val r2 = repository
            val c2 = cacheEngine
            if (m2 != null && r2 != null && c2 != null) return@synchronized Triple(m2, r2, c2)

            try {
                val baseDir = dataRoot.resolve("mornye").toFile().apply { mkdirs() }
                val srcDir = File(baseDir, "extensions_src").apply { mkdirs() }
                val dataDir = File(baseDir, "extensions_data").apply { mkdirs() }
                val repoCacheDir = File(baseDir, "repo_cache").apply { mkdirs() }
                val streamCacheDir = File(baseDir, "stream_cache").apply { mkdirs() }
                val masterKey = loadOrCreateMasterKey(File(baseDir, "master.key"))

                val newManager = ExtensionManager(
                    sourceDirectory = srcDir.absolutePath,
                    dataDirectory = dataDir.absolutePath,
                    masterKey = masterKey,
                    appVersion = "5.4.5",
                    timeoutMs = 45_000UL
                )
                runCatching { newManager.loadAll() }

                val newRepo = ExtensionRepository(
                    manager = newManager,
                    cacheDirectory = repoCacheDir.absolutePath
                )
                val regUrl = registryUrlProvider().trim()
                if (regUrl.startsWith("https://")) {
                    runCatching { newRepo.setRegistryUrls(listOf(regUrl)) }
                }

                val newCache = CacheOnPlayEngine(
                    manager = newManager,
                    cacheDirectory = streamCacheDir.absolutePath,
                    maxBytes = (maxCacheMbProvider().coerceIn(128L, 16_384L) * 1024L * 1024L).toULong()
                )

                manager = newManager
                repository = newRepo
                cacheEngine = newCache
                syncProvidersLocked(newManager)
                Triple(newManager, newRepo, newCache)
            } catch (error: Throwable) {
                unavailableReason = error.message ?: error.javaClass.simpleName
                null
            }
        }
    }

    fun updateRegistryUrl(url: String) {
        val clean = url.trim()
        if (!clean.startsWith("https://")) return
        val (_, repo, _) = ensureInitialized() ?: return
        runCatching { repo.setRegistryUrls(listOf(clean)) }
    }

    fun hasEnabledExtensions(): Boolean {
        if (loadedEnabledCount >= 0) return loadedEnabledCount > 0
        val (mgr, _, _) = ensureInitialized() ?: return false
        syncProvidersLocked(mgr)
        return loadedEnabledCount > 0
    }

    suspend fun listInstalled(): List<DesktopMornyeInstalledExtension> = withContext(Dispatchers.IO) {
        val (mgr, _, _) = ensureInitialized() ?: return@withContext emptyList()
        val list = parseInstalled(mgr.installed())
        loadedEnabledCount = list.count { it.enabled }
        list
    }

    suspend fun fetchCatalog(forceRefresh: Boolean = true): List<DesktopMornyeCatalogExtension> = withContext(Dispatchers.IO) {
        val (mgr, repo, _) = ensureInitialized() ?: return@withContext emptyList()
        val regUrl = registryUrlProvider().trim()
        if (regUrl.startsWith("https://")) {
            runCatching { repo.setRegistryUrls(listOf(regUrl)) }
        }
        val installedIds = parseInstalled(mgr.installed()).mapTo(hashSetOf()) { it.id }
        val raw = repo.catalog(forceRefresh)
        parseCatalog(raw, installedIds)
    }

    suspend fun installExtension(extensionId: String, registryUrl: String = ""): List<DesktopMornyeInstalledExtension> =
        withContext(Dispatchers.IO) {
            val (mgr, repo, _) = ensureInitialized() ?: return@withContext emptyList()
            val pkgDir = dataRoot.resolve("mornye/pkg_downloads").toFile().apply { mkdirs() }
            val pkgPath = repo.download(extensionId, pkgDir.absolutePath, registryUrl)
            mgr.install(pkgPath)
            runCatching { mgr.setEnabled(extensionId, true) }
            runCatching { mgr.loadAll() }
            syncProvidersLocked(mgr)
        }

    suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean): List<DesktopMornyeInstalledExtension> =
        withContext(Dispatchers.IO) {
            val (mgr, _, _) = ensureInitialized() ?: return@withContext emptyList()
            mgr.setEnabled(extensionId, enabled)
            runCatching { mgr.loadAll() }
            syncProvidersLocked(mgr)
        }

    suspend fun uninstallExtension(extensionId: String): List<DesktopMornyeInstalledExtension> =
        withContext(Dispatchers.IO) {
            val (mgr, _, _) = ensureInitialized() ?: return@withContext emptyList()
            runCatching { mgr.cleanup(extensionId) }
            runCatching { mgr.remove(extensionId) }
            syncProvidersLocked(mgr)
        }

    suspend fun rustCacheStats(): MornyeCacheStats = withContext(Dispatchers.IO) {
        val maxBytes = maxCacheMbProvider().coerceIn(128L, 16_384L) * 1024L * 1024L
        val (_, _, cache) = ensureInitialized() ?: return@withContext MornyeCacheStats(0, 0L, maxBytes)
        val s = runCatching { cache.stats() }.getOrNull() ?: return@withContext MornyeCacheStats(0, 0L, maxBytes)
        MornyeCacheStats(s.fileCount.toInt(), s.totalBytes.toLong(), maxBytes)
    }

    suspend fun clearRustCache() = withContext(Dispatchers.IO) {
        val (_, _, cache) = ensureInitialized() ?: return@withContext
        runCatching { cache.clearCache() }
    }

    private val deezerCache = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, DeezerEnrichment>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DeezerEnrichment>?): Boolean = size > 500
        }
    )

    private suspend fun fastResolveIsrc(track: Track): DeezerEnrichment {
        val cacheKey = "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
        deezerCache[cacheKey]?.let { return it }
        val resolved = withTimeoutOrNull(2_500L) { resolveIsrcViaDeezer(track) } ?: DeezerEnrichment()
        if (resolved.isrc.isNotBlank()) deezerCache[cacheKey] = resolved
        return resolved
    }

    suspend fun resolveForPlayback(track: Track): DesktopMornyeOutcome? = withContext(Dispatchers.IO) {
        if (!hasEnabledExtensions()) return@withContext null
        val (mgr, _, cache) = ensureInitialized() ?: return@withContext null

        try {
            val trackKey = buildTrackKey(track, "high")
            val losslessKey = buildTrackKey(track, "lossless")
            for (key in listOf(trackKey, losslessKey)) {
                val cachedPath = runCatching { cache.lookupCached(key) }.getOrNull()
                if (!cachedPath.isNullOrBlank()) {
                    val cachedFile = File(cachedPath)
                    if (cachedFile.isFile && cachedFile.length() > 0L) {
                        return@withContext DesktopMornyeOutcome(
                            file = cachedFile,
                            provider = "mornye_cache",
                            codec = cachedFile.extension.uppercase(),
                            cacheHit = true
                        )
                    }
                }
            }
            val enriched = fastResolveIsrc(track)

            var hit: CacheOnPlayResult? = null
            val installedIds = parseInstalled(mgr.installed()).filter { it.enabled }.map { it.id }
            if ("jiosaavn" in installedIds) {
                runCatching { mgr.setProviderPriority("download", listOf("jiosaavn")) }
                runCatching { mgr.setFallbackProviders(emptyList()) }
                val saavnJson = buildDownloadRequestJson(track, enriched, "AAC_320")
                val saavnRes = runCatching { cache.resolveOrDownload(trackKey, saavnJson) }.getOrNull()
                if (saavnRes != null && saavnRes.success && saavnRes.filePath.isNotBlank()) {
                    hit = saavnRes
                }
            }

            if (hit == null) {
                syncProvidersLocked(mgr)
                val reqJson = buildDownloadRequestJson(track, enriched, "HIGH")
                val mainRes = runCatching { cache.resolveOrDownload(trackKey, reqJson) }.getOrNull()
                if (mainRes != null && mainRes.success && mainRes.filePath.isNotBlank()) {
                    hit = mainRes
                }
            }

            if (hit == null) {
                syncProvidersLocked(mgr)
                val losslessJson = buildDownloadRequestJson(track, enriched, "LOSSLESS")
                val fallbackRes = runCatching { cache.resolveOrDownload(losslessKey, losslessJson) }.getOrNull()
                if (fallbackRes != null && fallbackRes.success && fallbackRes.filePath.isNotBlank()) {
                    hit = fallbackRes
                }
            }

            val finalRes = hit ?: return@withContext null
            val file = File(finalRes.filePath)
            if (!file.isFile || file.length() <= 0L) return@withContext null
            DesktopMornyeOutcome(
                file = file,
                provider = finalRes.provider.ifBlank { "mornye" },
                codec = finalRes.audioCodec.ifBlank { file.extension.uppercase() },
                cacheHit = finalRes.cacheHit
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun syncProvidersLocked(mgr: ExtensionManager): List<DesktopMornyeInstalledExtension> {
        val list = runCatching { parseInstalled(mgr.installed()) }.getOrDefault(emptyList())
        val enabledIds = list.filter { it.enabled }.map { it.id }
        loadedEnabledCount = enabledIds.size
        enabledIds.forEach { id -> runCatching { mgr.initialize(id, "{}") } }
        val cencExcluded = setOf("amazon", "apple-music")
        val preferred = listOf("tidal-web", "qobuz-web", "deezer", "jiosaavn", "soundcloud", "ytmusic-spotiflac")
        val ordered = enabledIds.filterNot { it in cencExcluded }.sortedWith(
            compareBy<String> { id -> preferred.indexOf(id).let { if (it >= 0) it else preferred.size } }.thenBy { it }
        )
        runCatching { mgr.setProviderPriority("download", ordered) }
        runCatching { mgr.setFallbackProviders(ordered) }
        return list
    }

    private fun loadOrCreateMasterKey(file: File): String {
        if (file.isFile) {
            val existing = file.readText().trim()
            val ok = runCatching { Base64.getDecoder().decode(existing).size == 32 }.getOrDefault(false)
            if (ok) return existing
        }
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        val encoded = Base64.getEncoder().encodeToString(bytes)
        file.parentFile?.mkdirs()
        file.writeText(encoded)
        return encoded
    }

    private data class DeezerEnrichment(
        val isrc: String = "",
        val deezerId: String = "",
        val album: String = "",
        val durationMs: Long = 0L
    )

    private fun resolveIsrcViaDeezer(track: Track): DeezerEnrichment {
        val cacheKey = "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
        isrcCache[cacheKey]?.let { return it }
        val cleanTitle = track.title.replace(Regex("\\s*[\\(\\[].*?[\\)\\]]"), "").trim().ifBlank { track.title.trim() }
        val cleanArtist = track.artist.split(",", "&", "feat.", "ft.", ignoreCase = true).firstOrNull()?.trim().orEmpty()
        val query = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return DeezerEnrichment()

        val result = runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val searchReq = Request.Builder().url("https://api.deezer.com/search/track?q=$encoded&limit=3").get().build()
            val trackId = ExtractorHttp.client.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use ""
                val data = JSONObject(resp.body.string()).optJSONArray("data") ?: return@use ""
                if (data.length() == 0) return@use ""
                data.optJSONObject(0)?.optLong("id", 0L)?.takeIf { it > 0L }?.toString().orEmpty()
            }
            if (trackId.isBlank()) return@runCatching DeezerEnrichment()
            val detailReq = Request.Builder().url("https://api.deezer.com/track/$trackId").get().build()
            ExtractorHttp.client.newCall(detailReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use DeezerEnrichment(deezerId = trackId)
                val obj = JSONObject(resp.body.string())
                DeezerEnrichment(
                    isrc = obj.optString("isrc").trim(),
                    deezerId = trackId,
                    album = obj.optJSONObject("album")?.optString("title").orEmpty().trim(),
                    durationMs = obj.optLong("duration", 0L) * 1000L
                )
            }
        }.getOrDefault(DeezerEnrichment())

        if (result.isrc.isNotBlank() || result.deezerId.isNotBlank()) {
            isrcCache[cacheKey] = result
        }
        return result
    }

    private fun buildTrackKey(track: Track, quality: String): String {
        val normTitle = track.title.trim().lowercase()
        val normArtist = track.artist.trim().lowercase()
        return if (track.id.isNotBlank()) "id:${track.id}:$quality:$normArtist:$normTitle" else "meta:$quality:$normArtist:$normTitle:${track.durationMs}"
    }

    private fun buildDownloadRequestJson(track: Track, enriched: DeezerEnrichment, wireQuality: String): String {
        val effectiveAlbum = track.album.trim().ifBlank { enriched.album }
        val effectiveDuration = if (track.durationMs > 0L) track.durationMs else enriched.durationMs
        return JSONObject().apply {
            put("track_name", track.title.trim())
            put("artist_name", track.artist.trim())
            put("album_name", effectiveAlbum)
            put("album_artist", track.artist.trim())
            put("cover_url", track.artworkUrl)
            put("duration_ms", effectiveDuration)
            if (enriched.isrc.isNotBlank()) put("isrc", enriched.isrc)
            if (enriched.deezerId.isNotBlank()) put("deezer_id", enriched.deezerId)
            put("output_dir", "")
            put("quality", wireQuality)
            put("embed_metadata", false)
            put("embed_lyrics", false)
            put("use_extensions", true)
            put("use_fallback", true)
            put("item_id", track.id)
        }.toString()
    }

    private fun parseInstalled(rawJson: String): List<DesktopMornyeInstalledExtension> {
        val out = mutableListOf<DesktopMornyeInstalledExtension>()
        val trimmed = rawJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> JSONObject(trimmed).optJSONArray("extensions") ?: JSONArray()
            else -> JSONArray()
        }
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { continue }
            out += DesktopMornyeInstalledExtension(
                id = id,
                name = obj.optString("display_name").ifBlank { obj.optString("name", id) },
                version = obj.optString("version", ""),
                description = obj.optString("description", ""),
                enabled = obj.optBoolean("enabled", true)
            )
        }
        return out
    }

    private fun parseCatalog(rawJson: String, installedIds: Set<String>): List<DesktopMornyeCatalogExtension> {
        val out = mutableListOf<DesktopMornyeCatalogExtension>()
        val trimmed = rawJson.trim()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val root = JSONObject(trimmed)
                root.optJSONArray("extensions") ?: root.optJSONArray("items") ?: JSONArray()
            }
            else -> JSONArray()
        }
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { continue }
            out += DesktopMornyeCatalogExtension(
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
