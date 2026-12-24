package com.luc4n3x.levyra.feature.jam

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import timber.log.Timber
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val DEFAULT_UNISON_WS_BASE = "wss://levyra-mornye-proxy.myavarih.workers.dev/unison/"

private fun resolvedUnisonWsBase(): String {
    val configured = com.luc4n3x.levyra.data.network.CloudflareWorkerConfig.current().normalizedBaseUrl
    return if (configured.startsWith("https://")) {
        configured.replaceFirst("https://", "wss://").trimEnd('/') + "/unison/"
    } else {
        DEFAULT_UNISON_WS_BASE
    }
}
private const val CF_JAM_CONNECT_TIMEOUT_MS = 10_000L
private const val CF_JAM_HANDSHAKE_TIMEOUT_MS = 10_000L
private const val CF_JAM_PING_INTERVAL_MS = 25_000L
private const val CF_JAM_EVENT_BUFFER = 64

object CloudflareJamMode {
    private val _remoteEnabled = MutableStateFlow(true)
    val remoteEnabled: StateFlow<Boolean> = _remoteEnabled.asStateFlow()

    fun setRemoteEnabled(enabled: Boolean) {
        _remoteEnabled.value = enabled
    }
}

private val cfJamHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()
}

/**
 * Remote Unison Host transport powered by Cloudflare Worker Durable Objects.
 * Supports 2 or more users simultaneously over the internet (no VPN needed).
 */
class CloudflareJamHostTransport : JamHostTransport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<JamHostEvent>(extraBufferCapacity = CF_JAM_EVENT_BUFFER)
    override val events: Flow<JamHostEvent> = _events.asSharedFlow()

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var activeSecret: String = ""
    private var pingJob: Job? = null

    private val connToParticipant = ConcurrentHashMap<String, String>()
    private val participantToConn = ConcurrentHashMap<String, String>()
    private val pendingChallenges = ConcurrentHashMap<String, String>() // connId -> hostNonce
    private val awaitingParticipants = ConcurrentHashMap<String, String>() // participantId -> connId

    override suspend fun start(secret: String): JamSessionCode? = withContext(Dispatchers.IO) {
        if (!JamSessionCode.isValidSecret(secret)) return@withContext null
        stop()
        activeSecret = secret
        val roomId = JamSessionCode.newRemoteRoomId()
        val wsUrl = "${resolvedUnisonWsBase()}$roomId?role=host&secret=${secret.lowercase()}"
        val opened = CompletableDeferred<Boolean>()

        val request = Request.Builder().url(wsUrl).build()
        val ws = cfJamHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                opened.complete(true)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleRelayMessage(text)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                Timber.w(t, "Cloudflare Unison host WebSocket failed")
                opened.complete(false)
                if (webSocket === ws) {
                    webSocket = null
                    _events.tryEmit(JamHostEvent.Failed(JamFailure.ConnectionFailed))
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (webSocket === ws) {
                    webSocket = null
                }
            }
        })
        webSocket = ws

        val ok = withTimeoutOrNull(CF_JAM_CONNECT_TIMEOUT_MS) { opened.await() } == true
        if (!ok) {
            stop()
            return@withContext null
        }

        pingJob = scope.launch {
            while (isActive && webSocket === ws) {
                delay(CF_JAM_PING_INTERVAL_MS)
                runCatching { ws.send(JSONObject().put("relay", "ping").toString()) }
            }
        }
        JamSessionCode(hostAddress = "0.0.0.0", port = 0, secret = secret, remoteRoomId = roomId)
    }

    private fun handleRelayMessage(raw: String) {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (json.optString("relay")) {
            "guest_open" -> {
                val connId = json.optString("connId").takeIf { it.isNotBlank() } ?: return
                val hostNonce = JamAuth.generateNonce()
                pendingChallenges[connId] = hostNonce
                sendToGuestConn(connId, JamProtocol.encode(JamMessage.Challenge(hostNonce)))
            }
            "from_guest" -> {
                val connId = json.optString("connId").takeIf { it.isNotBlank() } ?: return
                val payload = json.optString("payload")
                if (payload.isBlank()) return
                val msg = JamProtocol.decode(payload) ?: return
                val existingPid = connToParticipant[connId]
                if (existingPid == null) {
                    handleGuestAuth(connId, msg)
                } else {
                    when (msg) {
                        is JamMessage.Action -> _events.tryEmit(JamHostEvent.ActionReceived(existingPid, msg.action))
                        is JamMessage.Bye -> removeGuestConn(connId)
                        else -> Unit
                    }
                }
            }
            "guest_close" -> {
                val connId = json.optString("connId").takeIf { it.isNotBlank() } ?: return
                removeGuestConn(connId)
            }
        }
    }

    private fun handleGuestAuth(connId: String, msg: JamMessage) {
        val auth = msg as? JamMessage.Authenticate
        val hostNonce = pendingChallenges.remove(connId)
        if (auth == null || hostNonce == null) {
            sendToGuestConn(connId, JamProtocol.encode(JamMessage.Failure(JamFailure.ProtocolError)))
            closeGuestConn(connId)
            return
        }
        val expectedGuestProof = JamAuth.computeGuestProof(activeSecret, hostNonce, auth.guestNonce)
        if (!JamAuth.verifyProof(expectedGuestProof, auth.proof)) {
            sendToGuestConn(connId, JamProtocol.encode(JamMessage.Failure(JamFailure.NotAuthorized)))
            closeGuestConn(connId)
            return
        }
        val hostProof = JamAuth.computeHostProof(activeSecret, hostNonce, auth.guestNonce)
        val participantId = UUID.randomUUID().toString()
        awaitingParticipants[participantId] = connId
        _events.tryEmit(
            JamHostEvent.GuestPending(
                participantId = participantId,
                guestId = JamIdentity.sanitize(auth.guestId),
                name = JamProtocol.sanitizeName(auth.name),
                hostProof = hostProof
            )
        )
    }

    private fun removeGuestConn(connId: String) {
        pendingChallenges.remove(connId)
        val pid = connToParticipant.remove(connId)
        if (pid != null) {
            participantToConn.remove(pid)
            _events.tryEmit(JamHostEvent.GuestLeft(pid))
        }
        val awaitingPid = awaitingParticipants.entries.firstOrNull { it.value == connId }?.key
        if (awaitingPid != null) {
            awaitingParticipants.remove(awaitingPid)
            _events.tryEmit(JamHostEvent.GuestLeft(awaitingPid))
        }
    }

    override suspend fun notifyPending(participantId: String, message: JamMessage.Pending) {
        val connId = awaitingParticipants[participantId] ?: return
        sendToGuestConn(connId, JamProtocol.encode(message))
    }

    override suspend fun admit(participantId: String, welcome: JamMessage.Welcome): Boolean {
        val connId = awaitingParticipants.remove(participantId) ?: return false
        connToParticipant[connId] = participantId
        participantToConn[participantId] = connId
        return sendToGuestConn(connId, JamProtocol.encode(welcome))
    }

    override suspend fun reject(participantId: String, failure: JamFailure) {
        val connId = awaitingParticipants.remove(participantId) ?: participantToConn.remove(participantId) ?: return
        connToParticipant.remove(connId)
        sendToGuestConn(connId, JamProtocol.encode(JamMessage.Failure(failure)))
        closeGuestConn(connId)
    }

    override suspend fun broadcast(message: JamMessage) {
        val ws = webSocket ?: return
        val envelope = JSONObject()
            .put("relay", "broadcast")
            .put("payload", JamProtocol.encode(message))
            .toString()
        runCatching { ws.send(envelope) }
    }

    override suspend fun send(participantId: String, message: JamMessage) {
        val connId = participantToConn[participantId] ?: awaitingParticipants[participantId] ?: return
        sendToGuestConn(connId, JamProtocol.encode(message))
    }

    override suspend fun disconnect(participantId: String) {
        val connId = participantToConn.remove(participantId) ?: awaitingParticipants.remove(participantId) ?: return
        connToParticipant.remove(connId)
        closeGuestConn(connId)
    }

    override fun stop() {
        pingJob?.cancel()
        pingJob = null
        val ws = webSocket
        webSocket = null
        runCatching { ws?.close(1000, "Host stopped") }
        connToParticipant.clear()
        participantToConn.clear()
        pendingChallenges.clear()
        awaitingParticipants.clear()
    }

    private fun sendToGuestConn(connId: String, payload: String): Boolean {
        val ws = webSocket ?: return false
        val envelope = JSONObject()
            .put("relay", "to_guest")
            .put("connId", connId)
            .put("payload", payload)
            .toString()
        return runCatching { ws.send(envelope) }.getOrDefault(false)
    }

    private fun closeGuestConn(connId: String) {
        val ws = webSocket ?: return
        val envelope = JSONObject()
            .put("relay", "close_guest")
            .put("connId", connId)
            .toString()
        runCatching { ws.send(envelope) }
    }
}

/**
 * Remote Unison Guest transport over Cloudflare Worker Durable Object WebSockets.
 */
class CloudflareJamGuestTransport : JamGuestTransport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<JamGuestEvent>(extraBufferCapacity = CF_JAM_EVENT_BUFFER)
    override val events: Flow<JamGuestEvent> = _events.asSharedFlow()

    @Volatile private var webSocket: WebSocket? = null
    private var readJob: Job? = null
    private var pingJob: Job? = null

    override suspend fun connect(
        code: JamSessionCode,
        name: String,
        guestId: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (!code.isRemote || !JamSessionCode.isValidSecret(code.secret)) {
            _events.tryEmit(JamGuestEvent.Failed(JamFailure.InvalidCode))
            return@withContext false
        }
        stop()

        val incoming = Channel<String>(Channel.UNLIMITED)
        val opened = CompletableDeferred<Boolean>()
        val wsUrl = "${resolvedUnisonWsBase()}${code.remoteRoomId.uppercase()}?role=guest&secret=${code.secret.lowercase()}"
        val request = Request.Builder().url(wsUrl).build()

        val ws = cfJamHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                opened.complete(true)
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (text == "__pong__") return
                incoming.trySend(text)
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                Timber.w(t, "Cloudflare Unison guest WebSocket failed")
                opened.complete(false)
                incoming.close()
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                opened.complete(false)
                incoming.close()
            }
        })
        webSocket = ws

        val isOpen = withTimeoutOrNull(CF_JAM_CONNECT_TIMEOUT_MS) { opened.await() } == true
        if (!isOpen) {
            stop()
            _events.tryEmit(JamGuestEvent.Failed(JamFailure.ConnectionFailed))
            return@withContext false
        }

        val authSuccess = withTimeoutOrNull(CF_JAM_HANDSHAKE_TIMEOUT_MS) {
            val challengeLine = incoming.receiveCatching().getOrNull()
            val challenge = challengeLine?.let(JamProtocol::decode) as? JamMessage.Challenge
            if (challenge == null) {
                val failure = (challengeLine?.let(JamProtocol::decode) as? JamMessage.Failure)?.failure
                    ?: JamFailure.ConnectionFailed
                _events.tryEmit(JamGuestEvent.Failed(failure))
                return@withTimeoutOrNull false
            }

            val guestNonce = JamAuth.generateNonce()
            val guestProof = JamAuth.computeGuestProof(code.secret, challenge.hostNonce, guestNonce)
            val authMessage = JamMessage.Authenticate(
                guestNonce = guestNonce,
                name = JamProtocol.sanitizeName(name),
                proof = guestProof,
                guestId = JamIdentity.sanitize(guestId)
            )
            if (!ws.send(JamProtocol.encode(authMessage))) {
                _events.tryEmit(JamGuestEvent.Failed(JamFailure.ConnectionFailed))
                return@withTimeoutOrNull false
            }

            val replyLine = incoming.receiveCatching().getOrNull()
            val reply = replyLine?.let(JamProtocol::decode)
            val expectedHostProof = JamAuth.computeHostProof(code.secret, challenge.hostNonce, guestNonce)

            when (reply) {
                is JamMessage.Welcome -> {
                    if (!JamAuth.verifyProof(expectedHostProof, reply.hostProof)) {
                        _events.tryEmit(JamGuestEvent.Failed(JamFailure.NotAuthorized))
                        return@withTimeoutOrNull false
                    }
                    _events.tryEmit(JamGuestEvent.Connected(reply.sessionId, reply.participantId))
                    startLoops(ws, incoming, expectedHostProof)
                    true
                }
                is JamMessage.Pending -> {
                    if (!JamAuth.verifyProof(expectedHostProof, reply.hostProof)) {
                        _events.tryEmit(JamGuestEvent.Failed(JamFailure.NotAuthorized))
                        return@withTimeoutOrNull false
                    }
                    _events.tryEmit(JamGuestEvent.AwaitingApproval)
                    startLoops(ws, incoming, expectedHostProof)
                    true
                }
                else -> {
                    val failure = (reply as? JamMessage.Failure)?.failure ?: JamFailure.ConnectionFailed
                    _events.tryEmit(JamGuestEvent.Failed(failure))
                    false
                }
            }
        } ?: false

        if (!authSuccess) {
            stop()
            return@withContext false
        }
        true
    }

    private fun startLoops(ws: WebSocket, incoming: Channel<String>, expectedHostProof: String) {
        pingJob = scope.launch {
            while (isActive && webSocket === ws) {
                delay(CF_JAM_PING_INTERVAL_MS)
                runCatching { ws.send("__ping__") }
            }
        }
        readJob = scope.launch {
            var failure: JamFailure? = null
            try {
                for (line in incoming) {
                    if (line.isBlank()) continue
                    when (val message = JamProtocol.decode(line)) {
                        is JamMessage.Welcome -> {
                            if (!JamAuth.verifyProof(expectedHostProof, message.hostProof)) {
                                failure = JamFailure.NotAuthorized
                                break
                            }
                            _events.tryEmit(JamGuestEvent.Connected(message.sessionId, message.participantId))
                        }
                        is JamMessage.State -> _events.tryEmit(JamGuestEvent.StateReceived(message))
                        is JamMessage.Failure -> {
                            failure = message.failure
                            break
                        }
                        is JamMessage.Bye -> {
                            failure = JamFailure.HostEnded
                            break
                        }
                        null -> {
                            failure = JamFailure.ProtocolError
                            break
                        }
                        else -> Unit
                    }
                }
            } finally {
                if (webSocket === ws) webSocket = null
                pingJob?.cancel()
                runCatching { ws.close(1000, "Done") }
                failure?.let { _events.tryEmit(JamGuestEvent.Failed(it)) }
                _events.tryEmit(JamGuestEvent.Disconnected)
            }
        }
    }

    override suspend fun send(message: JamMessage) {
        webSocket?.send(JamProtocol.encode(message))
    }

    override fun stop() {
        readJob?.cancel()
        readJob = null
        pingJob?.cancel()
        pingJob = null
        val ws = webSocket
        webSocket = null
        runCatching { ws?.close(1000, "Guest stopped") }
    }
}

/**
 * Automatically selects Cloudflare Remote vs Local Wi-Fi transport:
 * - Host: uses [CloudflareJamMode.remoteEnabled]
 * - Guest: inspects [JamSessionCode.isRemote] so any code/link works automatically!
 */
class HybridJamGuestTransport : JamGuestTransport {
    private val cf = CloudflareJamGuestTransport()
    private val lan = LanJamGuestTransport()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<JamGuestEvent>(extraBufferCapacity = CF_JAM_EVENT_BUFFER)
    override val events: Flow<JamGuestEvent> = _events.asSharedFlow()
    @Volatile private var active: JamGuestTransport? = null

    init {
        scope.launch { cf.events.collect { if (active === cf) _events.tryEmit(it) } }
        scope.launch { lan.events.collect { if (active === lan) _events.tryEmit(it) } }
    }

    override suspend fun connect(code: JamSessionCode, name: String, guestId: String): Boolean {
        stop()
        val chosen: JamGuestTransport = if (code.isRemote) cf else lan
        active = chosen
        return chosen.connect(code, name, guestId)
    }

    override suspend fun send(message: JamMessage) {
        active?.send(message)
    }

    override fun stop() {
        cf.stop()
        lan.stop()
        active = null
    }
}

object HybridJamTransportFactory : JamTransportFactory {
    override fun host(): JamHostTransport =
        if (CloudflareJamMode.remoteEnabled.value) CloudflareJamHostTransport() else LanJamHostTransport()

    override fun guest(): JamGuestTransport = HybridJamGuestTransport()
}
