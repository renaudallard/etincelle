// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.cast

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import it.allard.etincelle.core.player.LivePlayback
import org.json.JSONObject

/**
 * A media3 [Player] for a cast driven by [DirectCastSession], so the player screen, its controls and
 * [LivePlayback] work as with media3's CastPlayer. State comes from the receiver's MEDIA_STATUS
 * messages; commands go back as PLAY, PAUSE and SEEK. Stopping is the controller's business (it owns
 * the session), so this player offers no stop command.
 *
 * On a live stream the receiver counts time from an arbitrary origin and reports the seekable window
 * as `liveSeekableRange`, whose end is the live edge. Positions here are relative to the start of that
 * window, and the window's wall-clock start is estimated from the phone's clock, the edge being now.
 * The position moves on by itself while playing (media3 does it); a live window is moved on every
 * second while the app is on screen ([onScreen]), and with each status otherwise. Main thread only.
 */
@UnstableApi
internal class DirectCastPlayer : SimpleBasePlayer(Looper.getMainLooper()) {

    private var session: DirectCastSession? = null
    private var item: MediaItem? = null

    /** The item's stream, told from whatever else the receiver plays. */
    var stream = LoadedStream("")
        private set

    // The receiver's last reported state, and when it arrived (elapsedRealtime ms).
    private var playerState = ""
    private var idleReason = ""
    private var times = ReceiverTimes(0.0, 0.0, 0.0)
    private var movingWindow = false
    private var live = false
    private var duration = 0.0
    private var updatedAt = 0L

    // Where the live window the player last gave out started, in the receiver's seconds: the positions
    // asked for are in it.
    private var shownStart = 0.0

    // How far behind the live edge (ms) a rewound live cast should resume. The receiver is told too
    // (live_rewind_sec), but a seek made before the player has joined the live edge is lost, so it is
    // done from here once the TV plays and has joined (see ReceiverTimes.joinedLive).
    var pendingRewindMs = 0L
        private set

    private val handler = Handler(Looper.getMainLooper())

    // A live window moves with the clock: its state is refreshed every second while someone may look at
    // it. Each refresh is a new timeline, which the media notification is rebuilt for.
    private val ticker = object : Runnable {
        override fun run() {
            if (session == null || !onScreen || !live) return
            invalidateState()
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** Whether the app is on screen, where the live window is to keep moving between statuses. */
    var onScreen = false
        set(value) {
            field = value
            tickIfLive()
            pollLater()
        }

    private fun tickIfLive() {
        handler.removeCallbacks(ticker)
        if (session != null && onScreen && live) handler.postDelayed(ticker, TICK_MS)
    }

    // Statuses only come on changes: while playback moves, one is asked for some time after the last,
    // so the position does not drift, and a paused live window moves on while the app is on screen.
    private val poller = object : Runnable {
        override fun run() {
            val session = session ?: return
            session.requestStatus()
            handler.postDelayed(this, pollMs())
        }
    }

    // The playhead moves, or the window of a live stream while paused and looked at: with the app
    // away nobody does, and a TV switched off on a paused channel would be asked all night.
    private fun pollLater() {
        handler.removeCallbacks(poller)
        val moving = playerState == "PLAYING" || (live && playerState == "PAUSED" && onScreen)
        if (session != null && item != null && moving) handler.postDelayed(poller, pollMs())
    }

    // With the app away, the position is only kept and the next episode started from it, which a drift
    // of some seconds does not change; each status there is a new media notification too.
    private fun pollMs() = if (onScreen) POLL_MS else POLL_AWAY_MS

    fun attach(session: DirectCastSession) {
        this.session = session
        tickIfLive()
        pollLater()
    }

    /** The receiver plays something other than this phone's item: its position and its end are not the item's. */
    val foreign: Boolean get() = stream.foreign

    /** Another sender has loaded something over this phone's item: it is not this phone's to replace or to stop. */
    val taken: Boolean get() = stream.taken

    /** The item now loaded on the receiver (the phone's [MediaItem], with its PlaybackSource tag) as [stream]. */
    fun setItem(item: MediaItem, stream: LoadedStream, liveRewindMs: Long = 0L) {
        this.item = item
        this.stream = stream
        pendingRewindMs = liveRewindMs
        playerState = "BUFFERING"
        idleReason = ""
        live = false
        duration = 0.0
        times = ReceiverTimes(0.0, 0.0, 0.0)
        updatedAt = SystemClock.elapsedRealtime()
        tickIfLive()
        pollLater()
        invalidateState()
    }

    fun detach() {
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(poller)
        session = null
        item = null
        stream = LoadedStream("")
        pendingRewindMs = 0
        playerState = ""
        invalidateState()
    }

    /** A MEDIA_STATUS entry from the receiver; an empty object when nothing is loaded. */
    fun onStatus(status: JSONObject) {
        val media = status.optJSONObject("media")
        val extended = status.optJSONObject("extendedStatus")
        // What it loads over something else is named in the extended status, and nowhere else until it
        // plays: never, should it fail to.
        (extended?.optJSONObject("media") ?: media)?.let { stream.onNamed(it.optString("contentId")) }
        if (media != null) {
            live = media.optString("streamType") == "LIVE"
            duration = media.optDouble("duration", 0.0).takeIf { it.isFinite() && it > 0 } ?: 0.0
        }
        // While it loads an item the receiver says IDLE (INTERRUPTED when another was playing) and
        // gives the loading away in its extended status only (seen on a Chromecast with Google TV).
        val loading = extended?.optString("playerState") == "LOADING"
        playerState = status.optString("playerState").let { if (it == "IDLE" && loading) "LOADING" else it }
        idleReason = status.optString("idleReason")
        var start = times.start
        var end = times.end
        status.optJSONObject("liveSeekableRange")?.let { range ->
            live = true
            start = range.optDouble("start", 0.0)
            end = range.optDouble("end", 0.0)
            movingWindow = range.optBoolean("isMovingWindow", true)
        }
        times = ReceiverTimes(status.optDouble("currentTime", times.time), start, end)
        updatedAt = SystemClock.elapsedRealtime()
        // Not on what another sender loaded, which is not to be moved.
        if (pendingRewindMs > 0 && !foreign && live && playerState == "PLAYING" && times.windowMs > 0 && times.joinedLive) {
            val target = times.liveSeekTarget(times.windowMs - pendingRewindMs)
            pendingRewindMs = 0
            session?.seek(target)
            times = times.copy(time = target)
        }
        tickIfLive()
        pollLater()
        invalidateState()
    }

    override fun getState(): State {
        val builder = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setSeekBackIncrementMs(LivePlayback.SEEK_BACK_MS)
            .setSeekForwardIncrementMs(LivePlayback.SEEK_FORWARD_MS)
        val item = item
        if (session == null || item == null || playerState.isEmpty()) {
            return builder.setPlaybackState(STATE_IDLE).build()
        }
        val now = advanced(SystemClock.elapsedRealtime())
        shownStart = now.start
        val data = MediaItemData.Builder(item).setMediaItem(item).setIsSeekable(true)
        val positionMs: Long
        if (live && now.windowMs > 0) {
            val windowMs = now.windowMs
            data.setLiveConfiguration(MediaItem.LiveConfiguration.UNSET)
                .setIsDynamic(true)
                .setDurationUs(windowMs * 1000)
                .setDefaultPositionUs(windowMs * 1000)
                .setWindowStartTimeMs(System.currentTimeMillis() - windowMs)
            positionMs = now.livePositionMs
        } else {
            if (duration > 0) data.setDurationUs((duration * 1_000_000).toLong())
            positionMs = (now.time * 1000).toLong().coerceAtLeast(0)
        }
        builder.setPlaylist(listOf(data.build())).setContentPositionMs(positionMs)

        when (playerState) {
            "PLAYING" -> builder.setPlaybackState(STATE_READY).setPlayWhenReady(true, PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            "PAUSED" -> builder.setPlaybackState(STATE_READY).setPlayWhenReady(false, PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            "BUFFERING", "LOADING" -> builder.setPlaybackState(STATE_BUFFERING).setPlayWhenReady(true, PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            else -> when (idleReason) {
                "FINISHED" -> builder.setPlaybackState(STATE_ENDED)
                "ERROR" -> builder.setPlaybackState(STATE_IDLE)
                    .setPlayerError(PlaybackException("cast receiver error", null, PlaybackException.ERROR_CODE_REMOTE_ERROR))
                else -> builder.setPlaybackState(STATE_IDLE)
            }
        }
        return builder.build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val session = session ?: return Futures.immediateVoidFuture()
        // Show the change at once (the receiver confirms in its next status).
        freeze()
        if (playWhenReady) {
            session.play()
            playerState = "PLAYING"
        } else {
            session.pause()
            playerState = "PAUSED"
        }
        pollLater()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val session = session ?: return Futures.immediateVoidFuture()
        freeze()
        // Where the viewer chose to go, not back to the rewind the cast was started with, should that
        // still wait for the receiver to play.
        pendingRewindMs = 0
        // An unset position is the default one: the live edge, or the start of on-demand content. A live
        // position is in the window last given out, which a moving window has left since.
        val target = when {
            live && positionMs != C.TIME_UNSET -> times.liveSeekTarget(positionMs - ((times.start - shownStart) * 1000).toLong())
            live -> times.liveSeekTarget(positionMs)
            positionMs == C.TIME_UNSET -> 0.0
            else -> positionMs / 1000.0
        }
        session.seek(target)
        times = times.copy(time = target)
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(poller)
        session = null
        return Futures.immediateVoidFuture()
    }

    // The receiver's times at [now] (elapsedRealtime ms), from the last status.
    private fun advanced(now: Long) =
        times.advance((now - updatedAt) / 1000.0, playing = playerState == "PLAYING", moving = live && movingWindow)

    // Fold the time elapsed since the last status into the model, before changing it locally.
    private fun freeze() {
        val now = SystemClock.elapsedRealtime()
        times = advanced(now)
        updatedAt = now
    }

    private companion object {
        const val TICK_MS = 1_000L
        const val POLL_MS = 5_000L
        const val POLL_AWAY_MS = 30_000L

        val COMMANDS: Player.Commands = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE,
            COMMAND_SEEK_TO_DEFAULT_POSITION,
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            COMMAND_SEEK_BACK,
            COMMAND_SEEK_FORWARD,
            COMMAND_GET_CURRENT_MEDIA_ITEM,
            COMMAND_GET_TIMELINE,
            COMMAND_GET_METADATA,
        ).build()
    }
}

/**
 * The receiver's playhead [time] and live window [[start], [end]], in its own seconds (the end is the
 * live edge), with the arithmetic the player needs on them.
 */
internal data class ReceiverTimes(val time: Double, val start: Double, val end: Double) {
    /** The window length in ms. */
    val windowMs: Long get() = ((end - start) * 1000).toLong().coerceAtLeast(0)

    /** The playhead as a position (ms) in the live window. */
    val livePositionMs: Long get() = ((time - start) * 1000).toLong().coerceIn(0, windowMs)

    /**
     * The player has joined the live stream. Replacing a playing stream, the receiver reports PLAYING
     * while still parked at the start of the window, then jumps to the live edge, undoing any seek made
     * before that jump. Our receiver waits for the same sign before applying live_rewind_sec.
     */
    val joinedLive: Boolean get() = time > start + JOIN_MARGIN_S

    /** These times [elapsed] seconds later: the playhead moves when [playing], the window when [moving]. */
    fun advance(elapsed: Double, playing: Boolean, moving: Boolean) = ReceiverTimes(
        time + if (playing) elapsed else 0.0,
        start + if (moving) elapsed else 0.0,
        end + if (moving) elapsed else 0.0,
    )

    /** The receiver time to seek to for [positionMs] in the live window; unset means the live edge. */
    fun liveSeekTarget(positionMs: Long): Double =
        // A range the receiver gave the wrong way round, or only one end of, has no inside to seek in.
        if (positionMs == C.TIME_UNSET || end <= start) end else (start + positionMs / 1000.0).coerceIn(start, end)

    internal companion object {
        // As REWIND_JOIN_MARGIN in the receiver.
        const val JOIN_MARGIN_S = 5.0
    }
}
