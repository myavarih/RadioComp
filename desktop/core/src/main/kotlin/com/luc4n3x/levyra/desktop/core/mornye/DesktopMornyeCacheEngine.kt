package com.luc4n3x.levyra.desktop.core.mornye

import com.luc4n3x.levyra.desktop.core.extractor.ExtractorHttp
import com.luc4n3x.levyra.desktop.core.model.AudioQuality
import com.luc4n3x.levyra.desktop.core.model.PreferredCodec
import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.stream.ResolvedAudio
import com.luc4n3x.levyra.desktop.core.stream.StreamResolver
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request

data class MornyeCacheStats(
    val entryCount: Int,
    val totalBytes: Long,
    val maxBytes: Long
)

class DesktopMornyeCacheEngine(
    private val cacheDir: Path,
    private val scope: CoroutineScope,
    private val maxCacheBytesProvider: () -> Long = { 1024L * 1024L * 1024L },
    private val httpClient: OkHttpClient = ExtractorHttp.client
) {
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val semaphore = Semaphore(2)

    fun findCachedFile(track: Track): Path? {
        if (!Files.isDirectory(cacheDir)) return null
        val prefix = keyFor(track)
        val match = Files.list(cacheDir).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .filter {
                    val name = it.fileName.toString()
                    name.startsWith("$prefix.") && !name.endsWith(".part")
                }
                .findFirst()
                .orElse(null)
        } ?: return null
        if (Files.size(match) <= 0L) return null
        runCatching { Files.setLastModifiedTime(match, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())) }
        return match
    }

    fun cacheInBackground(track: Track, resolved: ResolvedAudio) {
        if (!resolved.offlineAllowed || resolved.url.startsWith("file:")) return
        if (resolved.url.isBlank()) return
        val key = keyFor(track)
        if (!inFlight.add(key)) return
        scope.launch(Dispatchers.IO) {
            try {
                semaphore.withPermit {
                    if (findCachedFile(track) != null) return@withPermit
                    cacheBlocking(key, resolved)
                }
            } catch (_: Throwable) {
            } finally {
                inFlight.remove(key)
            }
        }
    }

    internal fun cacheBlocking(key: String, resolved: ResolvedAudio): Path? {
        Files.createDirectories(cacheDir)
        val ext = guessExtension(resolved.url, "${resolved.container} ${resolved.codec} ${resolved.label}")
        val partFile = cacheDir.resolve("$key.$ext.part")
        val targetFile = cacheDir.resolve("$key.$ext")
        val request = Request.Builder()
            .url(resolved.url)
            .header("User-Agent", ExtractorHttp.DESKTOP_USER_AGENT)
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body
            body.byteStream().use { input ->
                Files.newOutputStream(partFile).use { output ->
                    input.copyTo(output, 64 * 1024)
                }
            }
        }
        if (Files.size(partFile) <= 0L) {
            Files.deleteIfExists(partFile)
            return null
        }
        Files.move(partFile, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        evictIfNeeded()
        return targetFile
    }

    fun stats(): MornyeCacheStats {
        val maxBytes = maxCacheBytesProvider().coerceAtLeast(64L * 1024L * 1024L)
        if (!Files.isDirectory(cacheDir)) return MornyeCacheStats(0, 0L, maxBytes)
        var count = 0
        var total = 0L
        Files.list(cacheDir).use { stream ->
            stream.filter { Files.isRegularFile(it) && !it.fileName.toString().endsWith(".part") }
                .forEach { file ->
                    count++
                    total += runCatching { Files.size(file) }.getOrDefault(0L)
                }
        }
        return MornyeCacheStats(count, total, maxBytes)
    }

    fun clearCache() {
        if (!Files.isDirectory(cacheDir)) return
        Files.list(cacheDir).use { stream ->
            stream.forEach { runCatching { Files.deleteIfExists(it) } }
        }
    }

    fun evictIfNeeded() {
        val maxBytes = maxCacheBytesProvider().coerceAtLeast(64L * 1024L * 1024L)
        if (!Files.isDirectory(cacheDir)) return
        val files = Files.list(cacheDir).use { stream ->
            stream.filter { Files.isRegularFile(it) && !it.fileName.toString().endsWith(".part") }
                .toList()
        }.sortedBy { runCatching { Files.getLastModifiedTime(it).toMillis() }.getOrDefault(0L) }
        var total = files.sumOf { runCatching { Files.size(it) }.getOrDefault(0L) }
        for (file in files) {
            if (total <= maxBytes) break
            val size = runCatching { Files.size(file) }.getOrDefault(0L)
            if (runCatching { Files.deleteIfExists(file) }.getOrDefault(false)) {
                total -= size
            }
        }
    }

    private fun keyFor(track: Track): String {
        val raw = track.id.trim().ifBlank { "${track.artist}|${track.title}" }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    private fun guessExtension(url: String, label: String): String {
        val lower = "$url $label".lowercase()
        return when {
            "flac" in lower -> "flac"
            "opus" in lower || "webm" in lower -> "webm"
            "mp3" in lower -> "mp3"
            else -> "m4a"
        }
    }
}

class MornyeCachingStreamResolver(
    private val delegate: StreamResolver,
    private val cache: DesktopMornyeCacheEngine,
    private val isEnabled: () -> Boolean,
    private val rustBridge: DesktopMornyeRustBridge? = null
) : StreamResolver {
    override suspend fun resolve(track: Track, quality: AudioQuality, codec: PreferredCodec): ResolvedAudio {
        if (isEnabled()) {
            val cached = cache.findCachedFile(track)
            if (cached != null) {
                return ResolvedAudio(
                    url = cached.toUri().toASCIIString(),
                    label = "Mornye Cache",
                    expiresAtMillis = 0L,
                    durationMs = track.durationMs,
                    artworkUrl = track.artworkUrl,
                    title = track.title,
                    artist = track.artist,
                    offlineAllowed = true
                )
            }
            val rustHit = rustBridge?.resolveForPlayback(track)
            if (rustHit != null) {
                return ResolvedAudio(
                    url = rustHit.file.toURI().toASCIIString(),
                    label = "Mornye · ${rustHit.provider} ${rustHit.codec}".trim(),
                    expiresAtMillis = 0L,
                    durationMs = track.durationMs,
                    artworkUrl = track.artworkUrl,
                    title = track.title,
                    artist = track.artist,
                    container = rustHit.file.extension,
                    codec = rustHit.codec,
                    offlineAllowed = true
                )
            }
        }
        val resolved = delegate.resolve(track, quality, codec)
        if (isEnabled()) {
            cache.cacheInBackground(track, resolved)
        }
        return resolved
    }

    override fun invalidate(track: Track) {
        delegate.invalidate(track)
    }
}
