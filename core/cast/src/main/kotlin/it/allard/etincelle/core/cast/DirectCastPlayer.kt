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

    // Where the item was before the last status, or was asked to start (see place). Whether the receiver has
    // named what it has since that was noted: a status that does not may still be about what it had before.
    // And whether its last one says where that is: not while it loads it, nor once it has stopped.
    private var lastPlace = CastPlace()
    private var named = false
    private var placed = false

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
    // done from here once the TV plays and has joined.
    private var pendingRewindMs = 0L

    // The receiver has joined the live point of the item's stream since it was loaded (see
    // ReceiverTimes.joinedLive). Until then it stands at the start of the window, hours back.
    private var joined = false

    // What the viewer last asked of the receiver, until it has answered: the connection may be lost before, or
    // be so already without it showing, and it is asked again over the next one (see askAgain).
    private var askedPlaying: Boolean? = null
    private var askedPlace: CastPlace? = null
    private var commands = 0
    private var reattached = false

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
        // On a connection made again, the item stands where it was last said to be until the receiver says
        // more: something else may have been loaded over it at any time since.
        lastPlace = placeAt(updatedAt) ?: lastPlace
        named = false
        joined = false
        reattached = item != null
        tickIfLive()
        pollLater()
    }

    // The receiver plays something other than this phone's item: its position and its end are not the item's.
    private val foreign: Boolean get() = stream.foreign

    /** What the receiver says is about this phone's item, which it has named since it was loaded or joined. */
    val own: Boolean get() = named && !foreign

    /** As [own], or about an earlier item of this phone's that the receiver may still have. */
    val ours: Boolean get() = stream.ours(named)

    /** The receiver has this phone's item as last loaded, and plays it or holds it in pause. */
    val there: Boolean get() = hasItem && own && placed && !missed

    /** The receiver has had this phone's item. */
    val reached: Boolean get() = stream.reached

    /** The receiver never had this phone's item, which is still to be loaded there. */
    val missed: Boolean get() = stream.missed

    /** Another sender has loaded something over this phone's item: it is not this phone's to replace or to stop. */
    val taken: Boolean get() = stream.taken

    /** What this phone had there last is over: played to its end, or stopped. Not what was there before it. */
    val over: Boolean get() = hasItem && playerState == "IDLE" && (idleReason == "FINISHED" || idleReason == "CANCELLED")

    /** It was given an item of this phone's, which may still be on its way to the receiver. */
    val hasItem: Boolean get() = item != null

    /**
     * Where this phone's item is on the receiver or, while that loads it, has stopped or plays something
     * else, where it last was there or was asked to start.
     */
    fun place(): CastPlace = placeAt(SystemClock.elapsedRealtime()) ?: lastPlace

    /** The time of day (epoch ms) this phone's live item is at on the receiver, or null when that does not say. */
    fun liveAtMs(): Long? =
        if (live && located) advanced(SystemClock.elapsedRealtime()).liveAtMs(System.currentTimeMillis()) else null

    // The last status says where this phone's item is, a live one having joined and gone back as far as asked.
    private val located: Boolean get() = own && placed && !(live && (!joined || pendingRewindMs > 0))

    // Where the last status puts the item at [now] (elapsedRealtime ms), or null when it does not say.
    private fun placeAt(now: Long): CastPlace? {
        if (!located) return null
        val clock = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - now)
        return advanced(now).place(live, playerState != "PAUSED", clock)
    }

    /**
     * The item now loaded on the receiver (the phone's [MediaItem], with its PlaybackSource tag) as [stream],
     * to start at [place], or there already.
     */
    fun setItem(item: MediaItem, stream: LoadedStream, place: CastPlace, liveRewindMs: Long = 0L) {
        this.item = item
        this.stream = stream
        lastPlace = place
        named = false
        reattached = false
        forgetAsked()
        pendingRewindMs = liveRewindMs
        joined = false
        playerState = "BUFFERING"
        idleReason = ""
        live = false
        duration = 0.0
        // Until the receiver says: 0 would read as the viewer going back from an episode's end (see UpNextSlateState).
        times = ReceiverTimes(place.positionMs / 1000.0, 0.0, 0.0)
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
        lastPlace = CastPlace()
        named = false
        forgetAsked()
        pendingRewindMs = 0
        playerState = ""
        invalidateState()
    }

    /**
     * A MEDIA_STATUS entry from the receiver; an empty object when nothing is loaded. True for the first to say, on
     * a connection made again, where the item is there.
     */
    fun onStatus(status: JSONObject): Boolean {
        // Up to this status, which may be the first of something else.
        lastPlace = place()
        val media = status.optJSONObject("media")
        if (stream.onStatus(status)) named = true
        if (media != null) {
            live = media.optString("streamType") == "LIVE"
            duration = media.optDouble("duration", 0.0).takeIf { it.isFinite() && it > 0 } ?: 0.0
        }
        // While it loads an item the receiver says IDLE (INTERRUPTED when another was playing) and
        // gives the loading away in its extended status only (seen on a Chromecast with Google TV).
        val loading = status.optJSONObject("extendedStatus")?.optString("playerState") == "LOADING"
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
        placed = playerState in PLACED_STATES
        // Loaded again, as the receiver does by itself after an error, it is to join its live point anew.
        if (loading) joined = false else if (own && live && times.windowMs > 0 && times.joinedLive) joined = true
        // Not on what another sender loaded, which is not to be moved.
        val rewinds = pendingRewindMs > 0 && there && joined && playerState == "PLAYING"
        val found = reattached && there && (joined || !live)
        if (found) {
            reattached = false
            askAgain()
        }
        // After what is asked again, which would hold this too.
        if (rewinds) {
            val target = times.liveSeekTarget(times.windowMs - pendingRewindMs)
            pendingRewindMs = 0
            askSeek(target)
        }
        tickIfLive()
        pollLater()
        invalidateState()
        return found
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
        // Without a session, one lost over Play Services is being taken back: asked once it is.
        if (item != null) askPlaying(playWhenReady)
        return Futures.immediateVoidFuture()
    }

    private fun askPlaying(playing: Boolean) {
        // Show the change at once (the receiver confirms in its next status).
        freeze()
        askedPlaying = playing
        if (playing) session?.play(answered()) else session?.pause(answered())
        playerState = if (playing) "PLAYING" else "PAUSED"
        // Counts too while the receiver, loading the item, does not say where it is; so does a seek.
        if (!foreign) lastPlace = lastPlace.copy(playing = playing)
        pollLater()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (session == null) return Futures.immediateVoidFuture()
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
        askSeek(target)
        return Futures.immediateVoidFuture()
    }

    // [target] in the receiver's seconds.
    private fun askSeek(target: Double) {
        times = times.copy(time = target)
        // None is the start of what is on demand, or the live point.
        askedPlace = times.place(live, playing = true, System.currentTimeMillis()) ?: CastPlace()
        session?.seek(target, answered())
        if (!foreign && !live) lastPlace = lastPlace.copy(positionMs = (target * 1000).toLong())
    }

    // The answer to the last command says that the receiver had them all: they go in order. Not on a connection
    // made again before it has said what it plays: there is nothing to act on for it until then.
    private fun answered(): () -> Unit {
        val command = ++commands
        return { if (command == commands && !reattached) forgetAsked() }
    }

    private fun forgetAsked() {
        askedPlaying = null
        askedPlace = null
    }

    // Asks the receiver again, over a connection made again, for what it did not answer over the one before.
    private fun askAgain() {
        askedPlace?.let { place ->
            // A live stream by its time of day: the receiver counts its seconds anew if it had to load it again.
            val rewindMs = place.liveAtMs?.let { System.currentTimeMillis() - it } ?: 0L
            askSeek(if (live) times.liveSeekTarget(times.windowMs - rewindMs) else place.positionMs / 1000.0)
        }
        askedPlaying?.let(::askPlaying)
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

        // The states in which the receiver says where what it plays is.
        val PLACED_STATES = setOf("PLAYING", "PAUSED", "BUFFERING")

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
 * Where a programme is on a receiver: [positionMs] in it or, for a live stream watched behind its live
 * point, the time of day it is at ([liveAtMs], epoch ms). It is paused there when not [playing].
 */
internal data class CastPlace(val positionMs: Long = 0L, val liveAtMs: Long? = null, val playing: Boolean = true)

/**
 * How far behind its live point a receiver is: [ms] when last seen and, if it stood still then, in pause or
 * loading, at [stillAt] (elapsedRealtime ms), further with the clock since.
 */
internal data class ReceiverRewind(private val ms: Long = 0L, private val stillAt: Long? = null) {
    /** How far behind it is at [now] (elapsedRealtime ms). */
    fun at(now: Long): Long = if (stillAt == null) ms else ms + now - stillAt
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

    /**
     * Where a programme with these times is, by a clock at [nowMs] (epoch ms), or null when they do not say:
     * at 0, as while it loads, or on a live stream without its window.
     */
    fun place(live: Boolean, playing: Boolean, nowMs: Long): CastPlace? {
        if (!live) return if (time > 0) CastPlace((time * 1000).toLong(), playing = playing) else null
        val at = liveAtMs(nowMs) ?: return null
        return CastPlace(liveAtMs = at.takeIf { nowMs - it > LivePlayback.LIVE_REWIND_THRESHOLD_MS }, playing = playing)
    }

    /** The time of day (epoch ms) the playhead is at, by a clock at [nowMs], or null without the live window. */
    fun liveAtMs(nowMs: Long): Long? = if (windowMs == 0L) null else nowMs - (windowMs - livePositionMs)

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
