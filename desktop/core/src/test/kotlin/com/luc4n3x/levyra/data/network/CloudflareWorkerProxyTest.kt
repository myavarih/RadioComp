package com.luc4n3x.levyra.data.network

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareWorkerProxyTest {

    @After
    fun tearDown() {
        CloudflareWorkerConfig.configure(CloudflareWorkerSettings())
    }

    @Test
    fun `rewrites allowlisted hosts and attaches token when enabled`() {
        CloudflareWorkerConfig.configure(
            CloudflareWorkerSettings(
                enabled = true,
                baseUrl = "https://worker.example.workers.dev/",
                token = "secret-token"
            )
        )
        var captured: Request? = null
        val client = OkHttpClient.Builder()
            .addInterceptor(CloudflareWorkerProxyInterceptor)
            .addInterceptor { chain ->
                captured = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            }
            .build()

        client.newCall(Request.Builder().url("https://music.youtube.com/youtubei/v1/browse").build()).execute().close()

        val req = requireNotNull(captured)
        assertEquals("worker.example.workers.dev", req.url.host)
        assertEquals("/proxy", req.url.encodedPath)
        assertEquals("https://music.youtube.com/youtubei/v1/browse", req.url.queryParameter("url"))
        assertEquals("secret-token", req.header("X-Levyra-Token"))
        assertTrue(CloudflareWorkerConfig.isWorkerUrl(req.url))
    }

    @Test
    fun `bypasses direct media streams and worker host`() {
        CloudflareWorkerConfig.configure(
            CloudflareWorkerSettings(
                enabled = true,
                baseUrl = "https://worker.example.workers.dev",
                token = "secret-token"
            )
        )
        val captured = mutableListOf<Request>()
        val client = OkHttpClient.Builder()
            .addInterceptor(CloudflareWorkerProxyInterceptor)
            .addInterceptor { chain ->
                captured += chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody())
                    .build()
            }
            .build()

        client.newCall(Request.Builder().url("https://rr1---sn.googlevideo.com/videoplayback").build()).execute().close()
        client.newCall(Request.Builder().url("https://worker.example.workers.dev/health").build()).execute().close()

        assertEquals("rr1---sn.googlevideo.com", captured[0].url.host)
        assertNull(captured[0].header("X-Levyra-Token"))
        assertEquals("worker.example.workers.dev", captured[1].url.host)
        assertEquals("/health", captured[1].url.encodedPath)
        assertFalse(CloudflareWorkerConfig.isWorkerUrl("https://worker.example.workers.dev/health".toHttpUrl()))
    }
}
