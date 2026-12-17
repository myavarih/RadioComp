package com.luc4n3x.levyra.desktop.core.mornye

import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.stream.ResolvedAudio
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopMornyeCacheEngineTest {

    @Test
    fun `caches resolved stream atomically and serves local cache hit`() {
        val dir = Files.createTempDirectory("mornye-cache-test")
        val payload = ByteArray(1024) { 7 }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody())
                    .build()
            }
            .build()
        val engine = DesktopMornyeCacheEngine(
            cacheDir = dir,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            httpClient = client
        )
        val track = Track(
            id = "track-1",
            title = "Test Song",
            artist = "Test Artist",
            videoUrl = "https://music.youtube.com/watch?v=track-1"
        )
        assertNull(engine.findCachedFile(track))

        val resolved = ResolvedAudio(
            url = "https://cdn.example.com/audio.flac",
            label = "FLAC",
            expiresAtMillis = 0L,
            durationMs = 120_000L,
            artworkUrl = "",
            title = track.title,
            artist = track.artist,
            offlineAllowed = true
        )
        val cached = engine.cacheBlocking(
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(track.id.toByteArray())
                .take(16)
                .joinToString("") { "%02x".format(it) },
            resolved
        )
        assertNotNull(cached)
        val hit = engine.findCachedFile(track)
        assertNotNull(hit)
        assertTrue(hit.toString().endsWith(".flac"))
        assertEquals(1, engine.stats().entryCount)
        assertEquals(1024L, engine.stats().totalBytes)

        engine.clearCache()
        assertEquals(0, engine.stats().entryCount)
    }
}
