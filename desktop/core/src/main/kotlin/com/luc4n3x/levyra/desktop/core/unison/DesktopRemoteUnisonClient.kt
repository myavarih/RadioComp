package com.luc4n3x.levyra.desktop.core.unison

import com.luc4n3x.levyra.data.network.CloudflareWorkerConfig
import com.luc4n3x.levyra.desktop.core.model.Track
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

enum class UnisonRole { NONE, HOST, GUEST }

data class UnisonRemoteState(
    val role: UnisonRole = UnisonRole.NONE,
    val roomCode: String = "",
    val connected: Boolean = false,
    val participantCount: Int = 0,
    val statusMessage: String = ""
)

data class UnisonPlaybackSync(
    val trackId: String,
    val title: String,
    val artist: String,
    val artworkUrl: String,
    val durationMs: Long,
    val positionMs: Long,
    val isPlaying: Boolean
)

class DesktopRemoteUnisonClient(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    private val _state = MutableStateFlow(UnisonRemoteState())
    val state: StateFlow<UnisonRemoteState> = _state.asStateFlow()

    private val _incomingSync = MutableSharedFlow<UnisonPlaybackSync>(extraBufferCapacity = 32)
    val incomingSync: SharedFlow<UnisonPlaybackSync> = _incomingSync.asSharedFlow()

    @Volatile
    private var socket: WebSocket? = null
    private var pingJob: Job? = null

    fun createRoom(): String {
        disconnect()
        val roomId = randomToken(6).uppercase()
        val secret = randomToken(16)
        val code = "$roomId-$secret"
        connect(UnisonRole.HOST, roomId, secret, code)
        return code
    }

    fun joinRoom(rawCode: String): Boolean {
        val parts = rawCode.trim().split("-", ":", " ").filter { it.isNotBlank() }
        if (parts.size < 2) {
            _state.value = UnisonRemoteState(statusMessage = "Enter room code as ROOM-SECRET")
            return false
        }
        disconnect()
        val roomId = parts[0].lowercase()
        val secret = parts[1].lowercase()
        connect(UnisonRole.GUEST, roomId, secret, "$roomId-$secret")
        return true
    }

    fun broadcastPlayback(track: Track, positionMs: Long, isPlaying: Boolean) {
        val ws = socket ?: return
        if (_state.value.role != UnisonRole.HOST || !_state.value.connected) return
        val payload = JSONObject()
            .put("type", "sync")
            .put("trackId", track.id)
            .put("title", track.title)
            .put("artist", track.artist)
            .put("artworkUrl", track.artworkUrl)
            .put("durationMs", track.durationMs)
            .put("positionMs", positionMs)
            .put("isPlaying", isPlaying)
        ws.send(JSONObject().put("relay", "broadcast").put("payload", payload).toString())
    }

    fun disconnect() {
        pingJob?.cancel()
        pingJob = null
        socket?.close(1000, "Disconnected")
        socket = null
        _state.value = UnisonRemoteState()
    }

    private fun connect(role: UnisonRole, roomId: String, secret: String, displayCode: String) {
        val base = workerWsBase()
        val roleQuery = if (role == UnisonRole.HOST) "host" else "guest"
        val url = "$base/unison/$roomId?role=$roleQuery&secret=$secret"
        _state.value = UnisonRemoteState(
            role = role,
            roomCode = displayCode,
            connected = false,
            statusMessage = "Connecting..."
        )
        val reqBuilder = Request.Builder().url(url)
        val token = CloudflareWorkerConfig.current().token
        if (token.isNotBlank()) {
            reqBuilder.header("X-Levyra-Token", token)
        }
        val ws = httpClient.newWebSocket(reqBuilder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (socket !== webSocket) return
                _state.value = _state.value.copy(
                    connected = true,
                    participantCount = 1,
                    statusMessage = if (role == UnisonRole.HOST) "Hosting room $displayCode" else "Joined room $displayCode"
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (socket !== webSocket) return
                runCatching { handleMessage(text) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (socket !== webSocket) return
                socket = null
                _state.value = _state.value.copy(
                    connected = false,
                    statusMessage = "Disconnected: ${t.message ?: t.javaClass.simpleName}"
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket !== webSocket) return
                socket = null
                _state.value = UnisonRemoteState(statusMessage = reason.ifBlank { "Closed" })
            }
        })
        socket = ws
        pingJob = scope.launch {
            while (isActive && socket === ws) {
                delay(25_000L)
                runCatching { ws.send(JSONObject().put("relay", "ping").toString()) }
            }
        }
    }

    private fun handleMessage(text: String) {
        val json = JSONObject(text)
        when (json.optString("relay")) {
            "peer_joined" -> _state.value = _state.value.copy(participantCount = _state.value.participantCount + 1)
            "peer_left" -> _state.value = _state.value.copy(participantCount = (_state.value.participantCount - 1).coerceAtLeast(1))
            "message", "broadcast" -> {
                val payload = json.optJSONObject("payload") ?: return
                if (payload.optString("type") == "sync") {
                    val trackId = payload.optString("trackId")
                    if (trackId.isNotBlank()) {
                        _incomingSync.tryEmit(
                            UnisonPlaybackSync(
                                trackId = trackId,
                                title = payload.optString("title"),
                                artist = payload.optString("artist"),
                                artworkUrl = payload.optString("artworkUrl"),
                                durationMs = payload.optLong("durationMs", 0L),
                                positionMs = payload.optLong("positionMs", 0L),
                                isPlaying = payload.optBoolean("isPlaying", true)
                            )
                        )
                    }
                }
            }
        }
    }

    private fun workerWsBase(): String {
        val configured = CloudflareWorkerConfig.current().normalizedBaseUrl
        val httpBase = if (configured.startsWith("https://")) configured else DEFAULT_WORKER_HTTP_BASE
        return httpBase.replaceFirst("https://", "wss://")
    }

    companion object {
        private const val DEFAULT_WORKER_HTTP_BASE = "https://levyra-mornye-proxy.myavarih.workers.dev"
        private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
        private val random = SecureRandom()

        private fun randomToken(length: Int): String =
            (1..length).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")
    }
}
