// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.cast

import android.net.Network
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * A Cast session with a Chromecast found by [CastScanner], driven over our own [CastChannel] instead of
 * Play Services: it starts (or joins) the receiver app [appId] and talks to it on the media namespace.
 * [onMediaStatus] and [onEnded] are called on the main thread, [onEnded] only once [start] has returned.
 */
internal class DirectCastSession(
    val device: DirectCastDevice,
    private val appId: String,
    private val network: Network?,
    private val onMediaStatus: (JSONObject) -> Unit,
    private val onEnded: (Throwable?) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val senderId = "sender-etincelle-" + ByteArray(4).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val requestIds = AtomicInteger(0)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
    private val receiverStatus = MutableStateFlow<JSONObject?>(null)

    @Volatile
    private var channel: CastChannel? = null

    @Volatile
    private var transportId: String? = null

    @Volatile
    private var appSessionId: String? = null

    @Volatile
    private var mediaSessionId: Int? = null

    @Volatile
    private var ended = false

    // start() has returned: from then on the end of the session is reported through onEnded.
    @Volatile
    private var started = false

    /** The receiver can be told something: neither before [start] has returned, nor once the session is over. */
    val up: Boolean get() = started && !ended

    // The receiver app was asked to launch, and stop() came before its session id: start() stops it.
    @Volatile
    private var launchSent = false

    @Volatile
    private var stopOnLaunch = false

    // What to do when the receiver, asked to stop, does not say that it has.
    private var onStopLost: () -> Unit = {}

    /** The receiver's volume (0..1) and mute, as last reported. */
    var volumeLevel = 1.0
        private set
    var muted = false
        private set

    /**
     * Connects, authenticates the device and starts or joins the receiver; with [joinOnly], only joins
     * a receiver already running (to reconnect to a cast without restarting it). Throws on failure.
     */
    suspend fun start(joinOnly: Boolean = false) {
        // Not cancellable, or a channel opened meanwhile would be dropped without being closed. In two
        // steps: coming back from another dispatcher, a caller cancelled meanwhile is not handed the
        // result, and the channel would be dropped all the same.
        val ch = withContext(NonCancellable) { withContext(Dispatchers.IO) { CastChannel.open(device.host, device.port, network) } }
        // Closed (another device picked) or cancelled while connecting: nothing else would close it.
        if (ended || !currentCoroutineContext().isActive) {
            ch.close()
            currentCoroutineContext().ensureActive()
            throw IOException("session closed")
        }
        channel = ch
        ch.start(::onMessage) { error -> scope.launch { end(error) } }
        ch.send(CastChannel.NS_CONNECTION, """{"type":"CONNECT"}""")
        // Join the receiver if another sender already started it; otherwise launch it. Newer firmware
        // first answers a launch with a status that does not list the app yet, so wait for one that does.
        val app = try {
            withTimeoutOrNull(LAUNCH_TIMEOUT_MS) {
                requestReceiver(JSONObject().put("type", "GET_STATUS"))
                runningApp(nextReceiverStatus { true }) ?: run {
                    if (joinOnly) throw ReceiverNotRunningException()
                    launchSent = true
                    requestReceiver(JSONObject().put("type", "LAUNCH").put("appId", appId))
                    nextReceiverStatus { runningApp(it) != null || it.has(LAUNCH_ERROR_KEY) }
                        .let { runningApp(it) ?: throw IOException("the receiver did not start") }
                }
            } ?: throw IOException("the receiver did not answer")
        } catch (e: Throwable) {
            if (stopOnLaunch) close()
            throw e
        }
        transportId = app.getString("transportId")
        appSessionId = app.optString("sessionId")
        if (stopOnLaunch) {
            stop()
            throw IOException("session closed")
        }
        ch.send(CastChannel.NS_CONNECTION, """{"type":"CONNECT"}""", source = senderId, destination = app.getString("transportId"))
        if (ended) throw IOException("connection lost")
        started = true
    }

    // The first receiver status matching [accept]; throws once the connection is lost (see end()).
    private suspend fun nextReceiverStatus(accept: (JSONObject) -> Boolean): JSONObject {
        val status = receiverStatus.filterNotNull().first { ended || accept(it) }
        if (ended) throw IOException("connection lost")
        return status
    }

    /** Loads [media] (see [CastLoadData.mediaJson]); [currentTime] in seconds, or null for the default. */
    suspend fun load(media: JSONObject, currentTime: Double?) {
        val request = JSONObject().put("type", "LOAD").put("media", media).put("autoplay", true)
        currentTime?.let { request.put("currentTime", it) }
        val answer = requestMedia(request, ANSWER_TIMEOUT_MS).optString("type")
        if (answer == "MEDIA_STATUS") return
        // A status says what the receiver has instead, another load that came over this one maybe, for the
        // caller to know whose that is before it acts on the refusal.
        status()
        throw IOException("load refused: $answer")
    }

    /** Has the receiver say what it plays, which [onMediaStatus] is told before this returns; throws when it does not. */
    suspend fun status() {
        requestMedia(JSONObject().put("type", "GET_STATUS"), STATUS_TIMEOUT_MS)
    }

    // Each calls [onAnswer] once the receiver has it, or has not said so in time: never when the connection is lost before.
    fun play(onAnswer: () -> Unit) = mediaCommand(JSONObject().put("type", "PLAY"), onAnswer)

    fun pause(onAnswer: () -> Unit) = mediaCommand(JSONObject().put("type", "PAUSE"), onAnswer)

    fun seek(seconds: Double, onAnswer: () -> Unit) = mediaCommand(JSONObject().put("type", "SEEK").put("currentTime", seconds), onAnswer)

    fun setVolume(level: Double) = receiverCommand(JSONObject().put("type", "SET_VOLUME").put("volume", JSONObject().put("level", level)))

    fun setMuted(muted: Boolean) = receiverCommand(JSONObject().put("type", "SET_VOLUME").put("volume", JSONObject().put("muted", muted)))

    /** Asks the receiver for a MEDIA_STATUS (statuses otherwise only come on changes). */
    fun requestStatus() {
        val transport = transportId ?: return
        val request = JSONObject().put("type", "GET_STATUS").put("requestId", nextRequestId())
        channel?.send(CastChannel.NS_MEDIA, request.toString(), source = senderId, destination = transport)
    }

    /**
     * Stops the receiver app (the TV leaves the stream), which closes the session. [onLost] when the receiver does
     * not say that it has: its connection may be dead without it showing yet.
     */
    fun stop(onLost: () -> Unit = {}) {
        // Launched but its session id not known yet: stopping now would leave the receiver open on the
        // TV, so start() stops it once the launch answers (or closes when it never does).
        if (launchSent && appSessionId == null && !ended) {
            stopOnLaunch = true
            return
        }
        val id = appSessionId
        if (id == null || ended) {
            close()
            return onLost()
        }
        onStopLost = onLost
        requestReceiver(JSONObject().put("type", "STOP").put("sessionId", id))
        scope.launch {
            delay(STATUS_TIMEOUT_MS)
            end(IOException("no answer"))
        }
    }

    /**
     * Ends a session that was sent nothing: stops the receiver app it opened, unless another sender has loaded
     * something there since, and leaves one that it joined.
     */
    fun leave() = if (launchSent && mediaSessionId == null) stop() else close()

    /** Closes the connection; the receiver keeps playing whatever it plays. */
    fun close() {
        ended = true
        channel?.let { ch ->
            transportId?.let { ch.send(CastChannel.NS_CONNECTION, """{"type":"CLOSE"}""", source = senderId, destination = it) }
            ch.close()
        }
        failPending(IOException("session closed"))
        // Still starting: wake start() up so it fails at once instead of at its timeout.
        if (!started) receiverStatus.value = JSONObject()
        scope.cancel()
    }

    private fun mediaCommand(command: JSONObject, onAnswer: () -> Unit) {
        // Nothing is loaded there to act on: nothing to wait for either.
        val id = mediaSessionId ?: return onAnswer()
        scope.launch {
            val answer = try {
                requestMedia(command.put("mediaSessionId", id), ANSWER_TIMEOUT_MS)
            } catch (_: IOException) {
                if (ended) return@launch
                null
            }
            onAnswer()
            // Refused, and shown here as taken: a status says what the receiver does instead.
            if (answer?.optString("type") != "MEDIA_STATUS") requestStatus()
        }
    }

    private fun receiverCommand(command: JSONObject) {
        if (transportId == null) return
        requestReceiver(command)
    }

    private fun requestReceiver(request: JSONObject) {
        request.put("requestId", nextRequestId())
        channel?.send(CastChannel.NS_RECEIVER, request.toString())
    }

    private suspend fun requestMedia(request: JSONObject, timeoutMs: Long): JSONObject {
        val transport = transportId ?: throw IOException("not connected")
        val id = nextRequestId()
        val reply = CompletableDeferred<JSONObject>()
        pending[id] = reply
        try {
            request.put("requestId", id)
            if (channel?.send(CastChannel.NS_MEDIA, request.toString(), source = senderId, destination = transport) != true) {
                // Lost already, which was still to be told: before the caller takes this for a refusal.
                end(IOException("connection lost"))
                throw IOException("connection lost")
            }
            // An IOException, as for a lost connection: a timeout of its own kind would pass for the
            // caller being cancelled, and the load that got no answer for nothing to report.
            return withTimeoutOrNull(timeoutMs) { reply.await() } ?: throw IOException("no answer")
        } finally {
            pending.remove(id)
        }
    }

    // Reader thread: decode, then hand over to the main thread.
    private fun onMessage(message: CastMessage) {
        val payload = message.payload?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        scope.launch { handle(message, payload) }
    }

    private fun handle(message: CastMessage, payload: JSONObject) {
        val type = payload.optString("type")
        when (message.namespace) {
            CastChannel.NS_RECEIVER -> when (type) {
                "RECEIVER_STATUS" -> {
                    val status = payload.optJSONObject("status") ?: return
                    receiverStatus.value = status
                    status.optJSONObject("volume")?.let {
                        volumeLevel = it.optDouble("level", volumeLevel)
                        muted = it.optBoolean("muted", muted)
                    }
                    // The app was stopped from elsewhere (the TV, another phone): the session is over.
                    if (transportId != null && runningApp(status) == null) end(null)
                }
                "LAUNCH_ERROR" -> receiverStatus.value = JSONObject().put(LAUNCH_ERROR_KEY, payload.optString("reason"))
            }
            CastChannel.NS_MEDIA -> {
                if (type == "MEDIA_STATUS") {
                    // An empty list means nothing is loaded on the receiver.
                    val status = (payload.optJSONArray("status") ?: JSONArray()).optJSONObject(0) ?: JSONObject()
                    mediaSessionId = status.optInt("mediaSessionId").takeIf { it > 0 } ?: mediaSessionId
                    onMediaStatus(status)
                }
                pending[payload.optInt("requestId")]?.complete(payload)
            }
            CastChannel.NS_CONNECTION -> if (type == "CLOSE" && message.source == transportId) end(null)
        }
    }

    private fun end(error: Throwable?) {
        if (ended) return
        ended = true
        channel?.close()
        failPending(error ?: IOException("session ended"))
        // Still starting: wake start() up so it fails, its caller handles that.
        if (started) onEnded(error) else receiverStatus.value = JSONObject()
        if (error != null) onStopLost()
        scope.cancel()
    }

    private fun failPending(error: Throwable) {
        pending.values.forEach { it.completeExceptionally(error) }
        pending.clear()
    }

    private fun runningApp(status: JSONObject): JSONObject? {
        val apps = status.optJSONArray("applications") ?: return null
        return (0 until apps.length()).mapNotNull { apps.optJSONObject(it) }
            .firstOrNull { it.optString("appId") == appId && it.optString("transportId").isNotEmpty() }
    }

    private fun nextRequestId() = requestIds.incrementAndGet()

    private companion object {
        const val LAUNCH_TIMEOUT_MS = 20_000L

        // Longer than it takes a dead connection to show: what is lost with it is not to pass for unanswered.
        const val ANSWER_TIMEOUT_MS = 30_000L
        const val STATUS_TIMEOUT_MS = 5_000L
        const val LAUNCH_ERROR_KEY = "launchError"
    }
}

/** Joining a Chromecast found our receiver not running there (stopped on the TV, or never started). */
class ReceiverNotRunningException : IOException("the receiver is not running")
