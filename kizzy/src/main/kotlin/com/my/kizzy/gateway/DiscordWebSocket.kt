package com.my.kizzy.gateway

import com.my.kizzy.gateway.entities.Heartbeat
import com.my.kizzy.gateway.entities.Identify.Companion.toIdentifyPayload
import com.my.kizzy.gateway.entities.Payload
import com.my.kizzy.gateway.entities.Ready
import com.my.kizzy.gateway.entities.Resume
import com.my.kizzy.gateway.entities.op.OpCode
import com.my.kizzy.gateway.entities.op.OpCode.DISPATCH
import com.my.kizzy.gateway.entities.op.OpCode.HEARTBEAT
import com.my.kizzy.gateway.entities.op.OpCode.HELLO
import com.my.kizzy.gateway.entities.op.OpCode.IDENTIFY
import com.my.kizzy.gateway.entities.op.OpCode.INVALID_SESSION
import com.my.kizzy.gateway.entities.op.OpCode.PRESENCE_UPDATE
import com.my.kizzy.gateway.entities.op.OpCode.RECONNECT
import com.my.kizzy.gateway.entities.op.OpCode.RESUME
import com.my.kizzy.gateway.entities.presence.Presence
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.util.logging.Level
import java.util.logging.Level.INFO
import java.util.logging.Logger
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Modified by Zion Huang
 */
open class DiscordWebSocket(
    private val token: String,
    private val os: String = "Android",
    private val browser: String = "Discord Android",
    private val device: String = "Generic Android Device",
) : CoroutineScope {
    private val logger = Logger.getLogger(DiscordWebSocket::class.java.name)
    private val gatewayUrl = "wss://gateway.discord.gg/?v=9&encoding=json"
    private var websocket: DefaultClientWebSocketSession? = null
    private var sequence = 0
    private var sessionId: String? = null
    private var heartbeatInterval = 0L
    private var resumeGatewayUrl: String? = null
    private var heartbeatJob: Job? = null
    @Volatile
    private var connected = false
    @Volatile
    private var isReady = false
    private var client: HttpClient = HttpClient {
        install(WebSockets)
    }
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val scopeJob = SupervisorJob()
    private var connectionJob: Job? = null
    private var reconnectionJob: Job? = null
    private var currentReconnectDelay = INITIAL_RECONNECT_DELAY

    override val coroutineContext: CoroutineContext
        get() = scopeJob + Dispatchers.Default

    fun connect() {
        if (!scopeJob.isActive) return
        reconnectionJob?.cancel()
        connectInternal()
    }

    private fun connectInternal() {
        if (!scopeJob.isActive) return
        if (connected || connectionJob?.isActive == true) {
            logger.info("Gateway already connected or connecting.")
            return
        }
        isReady = false
        connectionJob?.cancel()
        connectionJob = launch {
            try {
                val url = resumeGatewayUrl ?: gatewayUrl
                logger.info("Connecting to Discord Gateway at $url")
                websocket = client.webSocketSession(url) {
                    header("User-Agent", "Discord-Android/314013;RNA")
                    header("Accept-Language", "en-US")
                    header("Cache-Control", "no-cache")
                    header("Pragma", "no-cache")
                }
                connected = true
                logger.info("Successfully connected to Discord Gateway.")
                currentReconnectDelay = INITIAL_RECONNECT_DELAY
                // start receiving messages
                websocket!!.incoming.receiveAsFlow()
                    .collect {
                        when (it) {
                            is Frame.Text -> {
                                val jsonString = it.readText()
                                onMessage(json.decodeFromString(jsonString))
                            }

                            else -> {}
                        }
                    }
                handleClose()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                connected = false
                isReady = false
                logger.severe("Gateway connection error: ${e.stackTraceToString()}")
                scheduleReconnection()
            }
        }
    }

    private fun scheduleReconnection() {
        if (!scopeJob.isActive || reconnectionJob?.isActive == true) {
            return
        }
        heartbeatJob?.cancel()
        connected = false
        isReady = false
        val delayMs = currentReconnectDelay
        currentReconnectDelay = (currentReconnectDelay * 2).coerceAtMost(MAX_RECONNECT_DELAY)
        reconnectionJob = launch {
            delay(delayMs)
            logger.info("Attempting to reconnect...")
            connectInternal()
        }
    }


    private suspend fun handleClose() {
        heartbeatJob?.cancel()
        connected = false
        isReady = false
        val close = websocket?.closeReason?.await()
        val closeCode = close?.code?.toInt()
        logger.warning("Gateway closed with code: ${close?.code}, reason: ${close?.message}, can_reconnect: ${closeCode == 4000}")
        if (closeCode in FATAL_CLOSE_CODES) {
            logger.severe("Gateway received fatal close code $closeCode; stopping reconnection loop.")
            resumeGatewayUrl = null
            sessionId = null
            sequence = 0
            return
        }
        if (closeCode == 4007 || closeCode == 4009) {
            resumeGatewayUrl = null
            sessionId = null
            sequence = 0
        }
        if (closeCode == 4000) {
            // Schedule reconnect on a sibling job so this connectionJob finishes first;
            // calling connectInternal() synchronously here sees connectionJob.isActive == true
            // and would silently abort reconnection.
            reconnectionJob?.cancel()
            reconnectionJob = launch {
                delay(200.milliseconds)
                connectInternal()
            }
        } else {
            scheduleReconnection()
        }
    }

    private suspend fun onMessage(payload: Payload) {
        logger.info("Gateway received: op=${payload.op}, seq=${payload.s}, event=${payload.t}")
        payload.s?.let {
            sequence = it
        }
        when (payload.op) {
            DISPATCH -> payload.handleDispatch()
            HEARTBEAT -> sendHeartBeat()
            RECONNECT -> reconnectWebSocket()
            INVALID_SESSION -> handleInvalidSession()
            HELLO -> payload.handleHello()
            else -> {}
        }
    }

    open fun Payload.handleDispatch() {
        when (this.t.toString()) {
            "READY" -> {
                val ready = json.decodeFromJsonElement<Ready>(this.d!!)
                sessionId = ready.sessionId
                resumeGatewayUrl = ready.resumeGatewayUrl + "/?v=9&encoding=json"
                logger.info("Gateway READY: resume_gateway_url updated to $resumeGatewayUrl, session_id updated to $sessionId")
                connected = true
                isReady = true
                return
            }

            "RESUMED" -> {
                logger.info("Gateway: Session Resumed")
                connected = true
                isReady = true
            }

            else -> {}
        }
    }

    private suspend inline fun handleInvalidSession() {
        logger.warning("Gateway: Handling Invalid Session. Sending Identify after 150ms")
        isReady = false
        sessionId = null
        resumeGatewayUrl = null
        sequence = 0
        delay(150)
        sendIdentify()
    }

    private suspend inline fun Payload.handleHello() {
        if (sequence > 0 && !sessionId.isNullOrBlank()) {
            sendResume()
        } else {
            sendIdentify()
        }
        heartbeatInterval = json.decodeFromJsonElement<Heartbeat>(this.d!!).heartbeatInterval
        logger.info("Gateway: Setting heartbeatInterval=$heartbeatInterval")
        startHeartbeatJob(heartbeatInterval)
    }

    private suspend fun sendHeartBeat() {
        logger.info("Gateway: Sending $HEARTBEAT with seq: $sequence")
        val seq: Int? = if (sequence == 0) null else sequence
        send(
            op = HEARTBEAT,
            d = seq,
        )
    }

    private suspend inline fun reconnectWebSocket() {
        websocket?.close(
            CloseReason(
                code = 4000,
                message = "Attempting to reconnect"
            )
        )
    }

    private suspend fun sendIdentify() {
        logger.info("Gateway: Sending $IDENTIFY")
        send(
            op = IDENTIFY,
            d = token.toIdentifyPayload(
                os = os,
                browser = browser,
                device = device
            )
        )
    }

    private suspend fun sendResume() {
        logger.info("Gateway: Sending $RESUME")
        send(
            op = RESUME,
            d = Resume(
                seq = sequence,
                sessionId = sessionId,
                token = token
            )
        )
    }

    private fun startHeartbeatJob(interval: Long) {
        heartbeatJob?.cancel()
        heartbeatJob = launch {
            while (isActive) {
                sendHeartBeat()
                delay(interval)
            }
        }
    }

    private fun isSocketConnectedToAccount(): Boolean {
        return connected && isReady && websocket?.isActive == true
    }

    @OptIn(DelicateCoroutinesApi::class)
    fun isWebSocketConnected(): Boolean {
        return websocket?.incoming != null && websocket?.outgoing?.isClosedForSend == false
    }

    private suspend inline fun <reified T> send(op: OpCode, d: T?) {
        if (websocket?.isActive == true) {
            val payload = json.encodeToString(
                Payload(
                    op = op,
                    d = json.encodeToJsonElement(d),
                )
            )
            if (op == IDENTIFY || op == RESUME) {
                logger.info("Gateway sending payload: [REDACTED $op PAYLOAD]")
            } else {
                logger.info("Gateway sending payload: $payload")
            }
            websocket?.send(Frame.Text(payload))
        }
    }

    /**
     * Temporarily disconnects the gateway session while keeping the HTTP client and
     * coroutine scope alive so subsequent [connect] calls can reconnect cleanly.
     */
    fun disconnect() {
        reconnectionJob?.cancel()
        reconnectionJob = null
        connectionJob?.cancel()
        connectionJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        val socket = websocket
        websocket = null
        resumeGatewayUrl = null
        sessionId = null
        sequence = 0
        connected = false
        isReady = false
        if (socket != null) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { socket.close() }
                logger.info("Gateway: Temporary disconnect completed")
            }
        }
    }

    fun close() {
        disconnect()
    }

    /**
     * Permanently tears down the gateway socket, HTTP client, and coroutine scope.
     * Call only when discarding this instance (e.g. token change or service destroy).
     */
    fun shutdown() {
        reconnectionJob?.cancel()
        reconnectionJob = null
        connectionJob?.cancel()
        connectionJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        val socket = websocket
        websocket = null
        resumeGatewayUrl = null
        sessionId = null
        sequence = 0
        connected = false
        isReady = false
        scopeJob.cancel()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { socket?.close() }
            runCatching { client.close() }
            logger.info("Gateway: Connection to gateway permanently closed")
        }
    }

    suspend fun sendActivity(presence: Presence) {
        val ready = withTimeoutOrNull(10_000L) {
            while (!isSocketConnectedToAccount()) {
                delay(50.milliseconds)
            }
            true
        } ?: false
        if (!ready) {
            logger.warning("Gateway: Timed out waiting to send $PRESENCE_UPDATE")
            return
        }
        logger.info("Gateway: Sending $PRESENCE_UPDATE")
        send(
            op = PRESENCE_UPDATE,
            d = presence
        )
    }
    companion object {
        private val INITIAL_RECONNECT_DELAY = 1.seconds
        private val MAX_RECONNECT_DELAY = 60.seconds
        private val FATAL_CLOSE_CODES = setOf(4004, 4010, 4011, 4012, 4013, 4014)
    }
}
