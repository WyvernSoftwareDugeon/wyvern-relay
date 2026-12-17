package com.wyvernsystems.relay

import android.util.Log
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.TimeUnit

enum class LinkStatus { CONNECTING, CONNECTED, DISCONNECTED }

/** Everything the screens need from the live connection. */
data class LiveState(
    val link: LinkStatus = LinkStatus.CONNECTING,
    val frequencies: List<Frequency>? = null,
    val tuned: String? = null,
    val listeners: List<KeepUser> = emptyList(),
    val talker: KeepUser? = null,
    /** True while this device holds the floor. */
    val transmitting: Boolean = false,
) {
    /** Applies a message from The Keep. Pure, so it can be unit tested. */
    fun reduce(msg: LiveMessage, me: KeepUser?): LiveState = when (msg) {
        is LiveMessage.Frequencies -> copy(frequencies = msg.list)
        is LiveMessage.State -> copy(
            tuned = msg.frequency,
            listeners = msg.listeners,
            talker = msg.talker,
            // Someone else talking (or nobody) means we are not transmitting.
            transmitting = transmitting && msg.talker != null && msg.talker.id == me?.id,
        )
        is LiveMessage.FloorGranted -> copy(transmitting = true)
        is LiveMessage.FloorRevoked -> copy(transmitting = false)
        else -> this
    }
}

/** One-off things that happen on the live connection, for sounds and notices. */
sealed interface LiveEvent {
    data object FloorGranted : LiveEvent
    data class FloorDenied(val talker: KeepUser?) : LiveEvent
    data class FloorRevoked(val reason: String) : LiveEvent
    data class Error(val message: String) : LiveEvent
    data object Unauthorized : LiveEvent
}

/**
 * The live WebSocket to The Keep (backend package firelink). Audio frames
 * from the current talker are handed to [onAudio] on OkHttp's thread.
 */
class LiveClient(
    private val token: String,
    private val baseUrl: String = BuildConfig.KEEP_URL,
    private val onAudio: (ByteArray) -> Unit,
) {
    private companion object {
        const val TAG = "LiveClient"
    }

    private val http = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(LiveState())
    val state: StateFlow<LiveState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<LiveEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<LiveEvent> = _events.asSharedFlow()

    @Volatile private var socket: WebSocket? = null
    @Volatile private var me: KeepUser? = null
    private var framesIn = 0L // Only touched on OkHttp's reader thread.

    fun connect() {
        val wsUrl = baseUrl.replaceFirst("http", "ws") + "/v1/live"
        val request = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Bearer $token")
            .build()
        _state.update { it.copy(link = LinkStatus.CONNECTING) }
        socket = http.newWebSocket(request, listener)
    }

    fun close() {
        socket?.close(1000, "bye")
        socket = null
        http.dispatcher.executorService.shutdown()
    }

    fun tune(frequencyId: String?) = sendText(KeepJson.tuneMessage(frequencyId))
    fun requestFloor() = sendText(KeepJson.typeMessage("floor_request"))
    fun releaseFloor() {
        _state.update { it.copy(transmitting = false) }
        sendText(KeepJson.typeMessage("floor_release"))
    }

    /** Sends one audio frame. The Keep drops it unless we hold the floor. */
    fun sendAudio(frame: ByteArray, length: Int = frame.size) {
        socket?.send(frame.toByteString(0, length))
    }

    private fun sendText(text: String) {
        if (socket?.send(text) != true) Log.w(TAG, "Not connected; dropped $text")
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            _state.update { it.copy(link = LinkStatus.CONNECTED) }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val msg = try {
                KeepJson.parseLive(text)
            } catch (e: Exception) {
                Log.w(TAG, "Bad live message: $e")
                return
            }
            if (msg is LiveMessage.Hello) me = msg.user
            _state.update { it.reduce(msg, me) }
            when (msg) {
                is LiveMessage.FloorGranted -> _events.tryEmit(LiveEvent.FloorGranted)
                is LiveMessage.FloorDenied -> _events.tryEmit(LiveEvent.FloorDenied(msg.talker))
                is LiveMessage.FloorRevoked -> _events.tryEmit(LiveEvent.FloorRevoked(msg.reason))
                is LiveMessage.Error -> _events.tryEmit(LiveEvent.Error(msg.message))
                else -> Unit
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            framesIn++
            if (framesIn % 50 == 1L) Log.d(TAG, "Received audio frame $framesIn (${bytes.size} bytes)")
            onAudio(bytes.toByteArray())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            disconnected()
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            Log.w(TAG, "Live connection failed: $t (HTTP ${response?.code})")
            if (response?.code == 401) _events.tryEmit(LiveEvent.Unauthorized)
            disconnected()
        }
    }

    private fun disconnected() {
        _state.update { it.copy(link = LinkStatus.DISCONNECTED, transmitting = false, talker = null) }
    }
}
