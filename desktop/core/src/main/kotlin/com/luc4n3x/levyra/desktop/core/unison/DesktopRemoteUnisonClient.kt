package com.luc4n3x.levyra.desktop.core.unison

import com.luc4n3x.levyra.data.network.CloudflareWorkerConfig
import com.luc4n3x.levyra.desktop.core.model.Track
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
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
import org.json.JSONArray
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
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val displayName: String = "Desktop"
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

    @Volatile private var socket: WebSocket? = null
    @Volatile private var activeSecret: String = ""
    @Volatile private var sessionId: String = ""
    @Volatile private var hostId: String = "desktop-host"
    @Volatile private var sessionCreatedAt: Long = 0L
    @Volatile private var guestHostNonce: String = ""
    @Volatile private var guestLocalNonce: String = ""
    @Volatile private var lastBroadcastTrack: Track? = null
    @Volatile private var lastBroadcastPosMs: Long = 0L
    @Volatile private var lastBroadcastPlaying: Boolean = false
    private val revisionCounter = AtomicLong(0L)
    private val pendingHostChallenges = ConcurrentHashMap<String, String>()
    private val connectedGuests = ConcurrentHashMap<String, Pair<String, String>>()
    private var pingJob: Job? = null

    fun createRoom(): String {
        disconnect()
        val roomId = randomToken(6).uppercase()
        val secret = randomHex(16)
        val code = "$roomId-$secret"
        activeSecret = secret
        sessionId = UUID.randomUUID().toString()
        hostId = "desktop-${randomToken(8)}"
        sessionCreatedAt = System.currentTimeMillis()
        revisionCounter.set(0L)
        connect(UnisonRole.HOST, roomId, secret, code)
        return code
    }

    fun joinRoom(rawCode: String): Boolean {
        val parsed = parseRoomCode(rawCode)
        if (parsed == null) {
            _state.value = UnisonRemoteState(statusMessage = "Enter ROOM-SECRET or /jam/ROOM/SECRET link")
            return false
        }
        disconnect()
        val (roomId, secret) = parsed
        activeSecret = secret
        guestHostNonce = ""
        guestLocalNonce = ""
        connect(UnisonRole.GUEST, roomId, secret, "$roomId-$secret")
        return true
    }

    fun broadcastPlayback(track: Track, positionMs: Long, isPlaying: Boolean) {
        lastBroadcastTrack = track
        lastBroadcastPosMs = positionMs
        lastBroadcastPlaying = isPlaying
        val ws = socket ?: return
        if (_state.value.role != UnisonRole.HOST || !_state.value.connected) return
        val payloadStr = buildJamStateMessage(track, positionMs, isPlaying)
        ws.send(JSONObject().put("relay", "broadcast").put("payload", payloadStr).toString())
    }

    fun disconnect() {
        pingJob?.cancel()
        pingJob = null
        pendingHostChallenges.clear()
        connectedGuests.clear()
        socket?.close(1000, "Disconnected")
        socket = null
        activeSecret = ""
        _state.value = UnisonRemoteState()
    }

    private fun connect(role: UnisonRole, roomId: String, secret: String, displayCode: String) {
        val base = workerWsBase()
        val roleQuery = if (role == UnisonRole.HOST) "host" else "guest"
        val url = "$base/unison/${roomId.uppercase()}?role=$roleQuery&secret=${secret.lowercase()}"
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
                    statusMessage = if (role == UnisonRole.HOST) "Hosting room $displayCode" else "Authenticating with host..."
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (socket !== webSocket) return
                runCatching { handleIncomingText(webSocket, text) }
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

    internal fun handleIncomingText(ws: WebSocket?, text: String) {
        val json = JSONObject(text)
        val relay = json.optString("relay")
        if (relay.isNotEmpty()) {
            when (relay) {
                "guest_open", "peer_joined" -> {
                    val connId = json.optString("connId")
                    if (_state.value.role == UnisonRole.HOST && connId.isNotBlank()) {
                        val hostNonce = randomHex(16)
                        pendingHostChallenges[connId] = hostNonce
                        val challenge = JSONObject()
                            .put("v", JAM_PROTOCOL_VERSION)
                            .put("t", "challenge")
                            .put("hostNonce", hostNonce)
                            .toString()
                        ws?.send(JSONObject().put("relay", "to_guest").put("connId", connId).put("payload", challenge).toString())
                    } else {
                        _state.value = _state.value.copy(participantCount = _state.value.participantCount + 1)
                    }
                }
                "guest_close", "peer_left" -> {
                    val connId = json.optString("connId")
                    if (connId.isNotBlank()) {
                        pendingHostChallenges.remove(connId)
                        connectedGuests.remove(connId)
                        _state.value = _state.value.copy(participantCount = 1 + connectedGuests.size)
                    } else {
                        _state.value = _state.value.copy(participantCount = (_state.value.participantCount - 1).coerceAtLeast(1))
                    }
                }
                "host_closed" -> {
                    _state.value = UnisonRemoteState(statusMessage = "Host ended the session")
                }
                "from_guest" -> {
                    val connId = json.optString("connId")
                    val payloadStr = json.optString("payload")
                    if (connId.isNotBlank() && payloadStr.isNotBlank()) {
                        handleHostFromGuest(ws, connId, payloadStr)
                    }
                }
                "message", "broadcast" -> {
                    val payloadObj = json.optJSONObject("payload")
                        ?: json.optString("payload").takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
                        ?: return
                    handleProtocolObject(ws, payloadObj)
                }
                "pong" -> Unit
            }
        } else {
            handleProtocolObject(ws, json)
        }
    }

    private fun handleHostFromGuest(ws: WebSocket?, connId: String, payloadStr: String) {
        val msg = runCatching { JSONObject(payloadStr) }.getOrNull() ?: return
        if (msg.optInt("v", -1) != JAM_PROTOCOL_VERSION) return
        when (msg.optString("t")) {
            "auth" -> {
                val hostNonce = pendingHostChallenges.remove(connId) ?: return
                val guestNonce = msg.optString("guestNonce").trim()
                val proof = msg.optString("proof").trim()
                val guestName = msg.optString("name").ifBlank { "Guest" }
                val expected = computeGuestProof(activeSecret, hostNonce, guestNonce)
                if (!verifyProof(expected, proof)) {
                    val fail = JSONObject().put("v", JAM_PROTOCOL_VERSION).put("t", "error").put("code", "NotAuthorized").toString()
                    ws?.send(JSONObject().put("relay", "to_guest").put("connId", connId).put("payload", fail).toString())
                    ws?.send(JSONObject().put("relay", "close_guest").put("connId", connId).toString())
                    return
                }
                val hostProof = computeHostProof(activeSecret, hostNonce, guestNonce)
                val pid = UUID.randomUUID().toString()
                connectedGuests[connId] = pid to guestName
                _state.value = _state.value.copy(participantCount = 1 + connectedGuests.size)
                val welcome = JSONObject()
                    .put("v", JAM_PROTOCOL_VERSION)
                    .put("t", "welcome")
                    .put("sessionId", sessionId)
                    .put("participantId", pid)
                    .put("hostProof", hostProof)
                    .toString()
                ws?.send(JSONObject().put("relay", "to_guest").put("connId", connId).put("payload", welcome).toString())
                lastBroadcastTrack?.let { currentTrack ->
                    val statePayload = buildJamStateMessage(currentTrack, lastBroadcastPosMs, lastBroadcastPlaying)
                    ws?.send(JSONObject().put("relay", "to_guest").put("connId", connId).put("payload", statePayload).toString())
                }
            }
            "bye" -> {
                connectedGuests.remove(connId)
                _state.value = _state.value.copy(participantCount = 1 + connectedGuests.size)
            }
        }
    }

    private fun handleProtocolObject(ws: WebSocket?, obj: JSONObject) {
        if (obj.optInt("v", -1) == JAM_PROTOCOL_VERSION) {
            when (obj.optString("t")) {
                "challenge" -> {
                    val hostNonce = obj.optString("hostNonce").trim()
                    if (hostNonce.isBlank()) return
                    val localNonce = randomHex(16)
                    guestHostNonce = hostNonce
                    guestLocalNonce = localNonce
                    val proof = computeGuestProof(activeSecret, hostNonce, localNonce)
                    val auth = JSONObject()
                        .put("v", JAM_PROTOCOL_VERSION)
                        .put("t", "auth")
                        .put("guestNonce", localNonce)
                        .put("name", displayName)
                        .put("proof", proof)
                        .put("guestId", "desktop-guest")
                        .toString()
                    ws?.send(auth)
                }
                "pending" -> {
                    _state.value = _state.value.copy(statusMessage = "Waiting for host approval...")
                }
                "welcome" -> {
                    val hostProof = obj.optString("hostProof").trim()
                    val expected = computeHostProof(activeSecret, guestHostNonce, guestLocalNonce)
                    if (verifyProof(expected, hostProof)) {
                        _state.value = _state.value.copy(
                            connected = true,
                            statusMessage = "Joined room ${_state.value.roomCode}"
                        )
                    } else {
                        disconnect()
                        _state.value = UnisonRemoteState(statusMessage = "Host verification failed")
                    }
                }
                "state" -> {
                    val sync = decodeJamStateToSync(obj) ?: return
                    val participants = obj.optJSONObject("payload")?.optJSONArray("participants")?.length() ?: _state.value.participantCount
                    _state.value = _state.value.copy(participantCount = participants.coerceAtLeast(1))
                    _incomingSync.tryEmit(sync)
                }
                "bye" -> {
                    _state.value = UnisonRemoteState(statusMessage = obj.optString("reason").ifBlank { "Session ended" })
                }
                "error" -> {
                    _state.value = UnisonRemoteState(statusMessage = "Unison error: ${obj.optString("code")}")
                }
            }
            return
        }
        if (obj.optString("type") == "sync") {
            val trackId = obj.optString("trackId")
            if (trackId.isNotBlank()) {
                _incomingSync.tryEmit(
                    UnisonPlaybackSync(
                        trackId = trackId,
                        title = obj.optString("title"),
                        artist = obj.optString("artist"),
                        artworkUrl = obj.optString("artworkUrl"),
                        durationMs = obj.optLong("durationMs", 0L),
                        positionMs = obj.optLong("positionMs", 0L),
                        isPlaying = obj.optBoolean("isPlaying", true)
                    )
                )
            }
        }
    }

    internal fun buildJamStateMessage(track: Track, positionMs: Long, isPlaying: Boolean): String {
        val participants = JSONArray().apply {
            put(JSONObject().put("id", hostId).put("name", displayName).put("isHost", true))
            connectedGuests.values.forEach { (pid, name) ->
                put(JSONObject().put("id", pid).put("name", name).put("isHost", false))
            }
        }
        val queue = JSONArray().apply {
            put(
                JSONObject()
                    .put("id", track.id)
                    .put("title", track.title)
                    .put("artist", track.artist)
                    .put("durationMs", track.durationMs.coerceAtLeast(0L))
                    .put("thumbnailUrl", track.artworkUrl)
                    .put("addedBy", displayName)
            )
        }
        val payload = JSONObject()
            .put("hostId", hostId)
            .put("createdAt", sessionCreatedAt)
            .put("currentIndex", 0)
            .put("currentMediaId", track.id)
            .put("positionMs", positionMs.coerceAtLeast(0L))
            .put("playWhenReady", isPlaying)
            .put("shuffle", false)
            .put("repeatMode", 0)
            .put("permission", "listen_only")
            .put("locked", false)
            .put("requireApproval", false)
            .put("capabilities", JSONArray())
            .put("participants", participants)
            .put("queue", queue)

        return JSONObject()
            .put("v", JAM_PROTOCOL_VERSION)
            .put("t", "state")
            .put("sessionId", sessionId.ifBlank { "desktop-session" })
            .put("revision", revisionCounter.incrementAndGet())
            .put("source", hostId)
            .put("timestamp", System.currentTimeMillis())
            .put("payload", payload)
            .toString()
    }

    private fun workerWsBase(): String {
        val configured = CloudflareWorkerConfig.current().normalizedBaseUrl
        val httpBase = if (configured.startsWith("https://")) configured else DEFAULT_WORKER_HTTP_BASE
        return httpBase.replaceFirst("https://", "wss://")
    }

    companion object {
        const val JAM_PROTOCOL_VERSION = 2
        private const val GUEST_AUTH_CONTEXT = "levyra-jam-guest-auth-v1"
        private const val HOST_WELCOME_CONTEXT = "levyra-jam-host-welcome-v1"
        private const val DEFAULT_WORKER_HTTP_BASE = "https://levyra-mornye-proxy.myavarih.workers.dev"
        private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
        private val random = SecureRandom()

        fun parseRoomCode(rawCode: String): Pair<String, String>? {
            val trimmed = rawCode.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.contains("/jam/", ignoreCase = true)) {
                val tail = trimmed.substringAfter("/jam/").substringBefore('?')
                val segs = tail.split('/').filter { it.isNotBlank() }
                if (segs.size >= 2) return segs[0].uppercase() to segs[1].lowercase()
            }
            val parts = trimmed.split("-", ":", " ").filter { it.isNotBlank() }
            if (parts.size < 2) return null
            return parts[0].uppercase() to parts[1].lowercase()
        }

        fun decodeJamStateToSync(root: JSONObject): UnisonPlaybackSync? {
            val payload = root.optJSONObject("payload") ?: return null
            val queue = payload.optJSONArray("queue") ?: return null
            val idx = payload.optInt("currentIndex", -1)
            if (idx !in 0 until queue.length()) return null
            val item = queue.optJSONObject(idx) ?: return null
            val id = item.optString("id").trim()
            if (id.isEmpty()) return null
            return UnisonPlaybackSync(
                trackId = id,
                title = item.optString("title"),
                artist = item.optString("artist"),
                artworkUrl = item.optString("thumbnailUrl"),
                durationMs = item.optLong("durationMs", 0L).coerceAtLeast(0L),
                positionMs = payload.optLong("positionMs", 0L).coerceAtLeast(0L),
                isPlaying = payload.optBoolean("playWhenReady", false)
            )
        }

        fun computeGuestProof(secret: String, hostNonce: String, guestNonce: String): String =
            hmacSha256(secret, "$GUEST_AUTH_CONTEXT:$hostNonce:$guestNonce")

        fun computeHostProof(secret: String, hostNonce: String, guestNonce: String): String =
            hmacSha256(secret, "$HOST_WELCOME_CONTEXT:$hostNonce:$guestNonce")

        fun verifyProof(expected: String, actual: String): Boolean {
            if (expected.isEmpty() || actual.isEmpty()) return false
            return MessageDigest.isEqual(expected.toByteArray(Charsets.UTF_8), actual.toByteArray(Charsets.UTF_8))
        }

        private fun hmacSha256(key: String, message: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(message.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }

        private fun randomToken(length: Int): String =
            (1..length).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

        private fun randomHex(byteCount: Int): String {
            val bytes = ByteArray(byteCount)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
