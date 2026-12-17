package com.luc4n3x.levyra.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class CloudflareWorkerSettings(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val token: String = ""
) {
    val normalizedBaseUrl: String
        get() = baseUrl.trim().trimEnd('/')

    val isActive: Boolean
        get() = enabled && normalizedBaseUrl.startsWith("https://")
}

data class CloudflareWorkerTestResult(
    val ok: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)

object CloudflareWorkerConfig {
    private val state = AtomicReference(CloudflareWorkerSettings())

    fun configure(settings: CloudflareWorkerSettings) {
        state.set(
            settings.copy(
                baseUrl = settings.normalizedBaseUrl,
                token = settings.token.trim()
            )
        )
    }

    fun current(): CloudflareWorkerSettings = state.get()

    fun isWorkerUrl(url: HttpUrl): Boolean {
        val cur = state.get()
        if (!cur.isActive) return false
        val workerHost = cur.normalizedBaseUrl.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return url.isHttps && url.host.lowercase() == workerHost && url.encodedPath == "/proxy"
    }

    suspend fun testConnection(settings: CloudflareWorkerSettings): CloudflareWorkerTestResult =
        withContext(Dispatchers.IO) {
            val base = settings.normalizedBaseUrl
            if (!base.startsWith("https://")) {
                return@withContext CloudflareWorkerTestResult(
                    ok = false,
                    message = "Worker URL must start with https://"
                )
            }
            val start = System.currentTimeMillis()
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .build()
                val reqBuilder = Request.Builder().url("$base/health").get()
                if (settings.token.isNotBlank()) {
                    reqBuilder.header("X-Levyra-Token", settings.token.trim())
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val latency = System.currentTimeMillis() - start
                    val body = resp.body.string()
                    if (!resp.isSuccessful) {
                        return@withContext CloudflareWorkerTestResult(
                            ok = false,
                            message = "HTTP ${resp.code}: ${body.take(120)}",
                            latencyMs = latency
                        )
                    }
                    val ok = runCatching { JSONObject(body).optBoolean("ok", false) }.getOrDefault(false)
                    if (ok) {
                        CloudflareWorkerTestResult(
                            ok = true,
                            message = "Connected (${latency} ms)",
                            latencyMs = latency
                        )
                    } else {
                        CloudflareWorkerTestResult(
                            ok = false,
                            message = "Unexpected response from /health",
                            latencyMs = latency
                        )
                    }
                }
            } catch (error: Throwable) {
                CloudflareWorkerTestResult(
                    ok = false,
                    message = error.message ?: error.javaClass.simpleName,
                    latencyMs = System.currentTimeMillis() - start
                )
            }
        }
}

object CloudflareWorkerProxyInterceptor : Interceptor {
    private val exactAllowedHosts = setOf(
        "music.youtube.com",
        "www.youtube.com",
        "youtubei.googleapis.com",
        "i.ytimg.com",
        "lh3.googleusercontent.com",
        "yt3.ggpht.com",
        "suggestqueries.google.com",
        "translate.googleapis.com",
        "lrclib.net",
        "lyrics-api.binimum.org",
        "lyricsplus.atomix.one",
        "lyricsplus.binimum.org",
        "lyricsplus.prjktla.my.id",
        "lyricsplus-seven.vercel.app",
        "lyrics.kugou.com",
        "music.163.com",
        "api.lyrics.ovh",
        "music.apple.com",
        "amp-api.music.apple.com",
        "itunes.apple.com",
        "rss.marketingtools.apple.com",
        "is1-ssl.mzstatic.com",
        "open.spotify.com",
        "api.spotify.com",
        "api-partner.spotify.com",
        "clienttoken.spotify.com",
        "spclient.wg.spotify.com",
        "i.scdn.co",
        "p.scdn.co",
        "canvaz.scdn.co",
        "canvas.levyra.org",
        "api.deezer.com",
        "www.deezer.com",
        "www.qobuz.com",
        "play.qobuz.com",
        "static.qobuz.com",
        "www.jiosaavn.com",
        "ws.audioscrobbler.com",
        "www.last.fm",
        "api.listenbrainz.org",
        "listenbrainz.org",
        "musicbrainz.org",
        "www.wikidata.org",
        "upload.wikimedia.org",
        "assets.fanart.tv",
        "amp.shazam.com",
        "api.audd.io",
        "sponsor.ajay.app",
        "dearrow-thumb.ajay.app",
        "pitchfork.com",
        "stereogum.com",
        "www.nme.com",
        "consequence.net",
        "www.rollingstone.it",
        "www.rockol.it",
        "www.allmusicitalia.it",
        "www.lesinrocks.com",
        "www.mondosonoro.com",
        "www.musikexpress.de",
        "www.intermedia.ru",
        "api.github.com",
        "raw.githubusercontent.com",
        "github.com"
    )

    private val suffixAllowedHosts = listOf(
        ".api.radio-browser.info",
        ".mzstatic.com",
        ".ytimg.com"
    )

    internal fun shouldProxyHost(host: String): Boolean {
        val lower = host.lowercase()
        if (lower in exactAllowedHosts) return true
        return suffixAllowedHosts.any { lower.endsWith(it) }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val settings = CloudflareWorkerConfig.current()
        if (!settings.isActive) return chain.proceed(original)

        val workerBase = settings.normalizedBaseUrl
        val workerHost = workerBase.toHttpUrlOrNull()?.host?.lowercase() ?: return chain.proceed(original)
        val targetHost = original.url.host.lowercase()

        if (targetHost == workerHost || !shouldProxyHost(targetHost)) {
            return chain.proceed(original)
        }

        val encodedTarget = URLEncoder.encode(original.url.toString(), StandardCharsets.UTF_8.name())
        val proxiedUrl = "$workerBase/proxy?url=$encodedTarget".toHttpUrlOrNull()
            ?: return chain.proceed(original)

        val builder = original.newBuilder().url(proxiedUrl)
        if (settings.token.isNotBlank()) {
            builder.header("X-Levyra-Token", settings.token)
        }
        return chain.proceed(builder.build())
    }
}
