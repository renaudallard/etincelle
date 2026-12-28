// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.view.View
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.ui.PlayerView
import it.allard.etincelle.core.model.ProgramWindow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Where the live seek bar's marks sit on a bar whose full width is the current programme:
 * [playedFraction] is the playhead and [liveFraction] the live edge, both as fractions [0,1] of the
 * programme's air-window, so the live edge sits part-way along and the not-yet-aired remainder is the
 * tail past it. [seekFloorFraction] is the earliest rewindable point within the programme (the DVR
 * buffer only reaches so far back), 0 when the whole show is still buffered. When [hasProgramBand] is
 * false the programme window is unknown and the fractions fall back to the bare seekable-window scale.
 */
data class LiveBarGeometry(
    val playedFraction: Float,
    val liveFraction: Float,
    val seekFloorFraction: Float,
    val hasProgramBand: Boolean,
)

/**
 * A bar over all there is of what plays: a recording from its start to its end, or a live channel's
 * programme, or as much of the channel as can be rewound to when that is not known. [startMs] and
 * [endMs] are its ends, times of day (epoch ms) when [live].
 */
data class PlaybackBar(val geometry: LiveBarGeometry, val startMs: Long, val endMs: Long, val live: Boolean) {
    /** The time at [fraction] of it, or as near as a seek there goes: what can be rewound to, or the live point. */
    fun atMs(fraction: Float = geometry.playedFraction): Long {
        val there = if (live) fraction.coerceIn(geometry.seekFloorFraction, maxOf(geometry.seekFloorFraction, geometry.liveFraction)) else fraction
        return startMs + ((endMs - startMs) * there.toDouble()).toLong()
    }
}

/** Live DVR helpers and tuning shared by the phone player, the TV player, and the cast controller. */
object LivePlayback {

    /** Rewind / forward skip steps for the player's transport controls. */
    const val SEEK_BACK_MS = 10_000L
    const val SEEK_FORWARD_MS = 30_000L

    /** How far behind the live-play position (ms) counts as "watching the past": past this the
     * back-to-live affordance shows and a cast hand-off carries the rewind. A small margin past the
     * manifest refresh jitter so it does not trigger while playing live. */
    const val LIVE_REWIND_THRESHOLD_MS = 15_000L

    // A live window moves on by steps, at each manifest or status, the playhead all the time: how far
    // behind it is reads up to this much less just before one.
    private const val WINDOW_STEP_MS = 6_000L

    /**
     * How far (ms) playback sits behind the live-play position of the current live window, i.e. how
     * much has been rewound into the DVR window. Returns 0 at (or ahead of) the live edge, when the
     * stream is not live, or before the timeline is known.
     *
     * Measured against the window's default position (where a live join lands), not the absolute live
     * edge, so it is independent of the stream's steady-state edge delay - an SSAI live stream sits
     * tens of seconds behind the true edge even while "at the live edge", which an absolute-offset
     * check would mistake for a rewind. [window] is a caller-owned scratch instance to fill.
     */
    fun behindLiveEdgeMs(player: Player, window: Timeline.Window): Long {
        if (!player.isCurrentMediaItemLive) return 0L
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return 0L
        timeline.getWindow(player.currentMediaItemIndex, window)
        if (!window.isLive()) return 0L
        val behind = window.defaultPositionMs - player.currentPosition
        return if (behind > 0) behind else 0L
    }

    /** Whether [player] is behind the live point, for the way back there to be shown, [was] being what this
     * said last: it does not come and go between two steps of the window. [window] is as above. */
    fun behindLive(player: Player, window: Timeline.Window, was: Boolean): Boolean =
        behindLiveEdgeMs(player, window) > LIVE_REWIND_THRESHOLD_MS - if (was) WINDOW_STEP_MS else 0L

    /**
     * The time of day (epoch ms) a live programme watched behind the live point is at, for a reload to
     * come back to, or null at the live point. A player between two streams, its reload not loaded yet,
     * says nothing of it: what was [known] stands. [window] is a caller-owned scratch instance to fill.
     */
    fun rewoundAt(player: Player, window: Timeline.Window, known: Long?): Long? {
        if (!player.isCurrentMediaItemLive || player.currentTimeline.isEmpty) return known
        val behind = behindLiveEdgeMs(player, window)
        if (!window.isLive() || window.windowStartTimeMs == C.TIME_UNSET) return known
        return (window.windowStartTimeMs + player.currentPosition).takeIf { behind > LIVE_REWIND_THRESHOLD_MS }
    }

    /**
     * The offset (ms) to hand a Chromecast so it resumes at [player]'s content position, or 0 when the
     * viewer is effectively at the live edge (rewound less than [LIVE_REWIND_THRESHOLD_MS]).
     *
     * The rewind is GATED on [behindLiveEdgeMs] (measured from the live-play position, so the stream's
     * steady-state edge delay does not look like a rewind), but the returned VALUE is the offset from
     * the true live edge ([Player.getCurrentLiveOffset]) because the receiver seeks relative to the
     * end of its seekable range (the true edge). Using the same edge reference on both sides makes the
     * receiver land where the phone was rather than the edge-delay closer to live.
     */
    fun castRewindOffsetMs(player: Player, window: Timeline.Window): Long {
        val behind = behindLiveEdgeMs(player, window)
        if (behind <= LIVE_REWIND_THRESHOLD_MS) return 0L
        val offset = player.currentLiveOffset
        // A CastPlayer commonly reports no live offset (C.TIME_UNSET), so a cast-to-cast transfer (or a
        // cast recovery) would otherwise drop the rewind and snap to the live edge. Fall back to the
        // behind-edge measure, which keeps the viewer's position (to within the stream's edge delay).
        return if (offset != C.TIME_UNSET && offset > 0) offset else behind
    }

    /**
     * The marks for a live seek bar scaled to the current programme, or null when the stream is not a
     * live seekable window yet. The bar spans the programme's air-window [[ProgramWindow.startMs],
     * [ProgramWindow.endMs]], so the live edge sits part-way along it and the not-yet-aired remainder
     * is the tail past it. The window maps to wall-clock via [Timeline.Window.windowStartTimeMs] (the
     * Fubo live manifest is epoch-normalised); without it (C.TIME_UNSET) or without a [programWindow]
     * the bar falls back to the bare seekable window. [window] is a caller-owned scratch instance to fill.
     * The mark is at [positionMs] in the window, where playback is unless a seek is being chosen.
     */
    fun liveBarGeometry(
        player: Player,
        window: Timeline.Window,
        programWindow: ProgramWindow?,
        positionMs: Long = player.currentPosition,
    ): LiveBarGeometry? {
        if (!player.isCurrentMediaItemLive) return null
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return null
        timeline.getWindow(player.currentMediaItemIndex, window)
        if (!window.isLive()) return null
        return liveBarGeometry(
            positionMs, window.defaultPositionMs, window.durationMs, window.windowStartTimeMs, programWindow,
        )
    }

    /**
     * The [PlaybackBar] of what [player] plays, in [programWindow] when live, or null while the player
     * cannot tell how long that is. [window] is a caller-owned scratch instance to fill.
     */
    fun playbackBar(player: Player, window: Timeline.Window, programWindow: ProgramWindow?): PlaybackBar? {
        if (!player.isCurrentMediaItemLive) {
            val lengthMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
            val played = (player.currentPosition.toFloat() / lengthMs).coerceIn(0f, 1f)
            return PlaybackBar(LiveBarGeometry(played, 1f, 0f, hasProgramBand = false), 0L, lengthMs, live = false)
        }
        val programme = lasting(player, window, programWindow)
        val geometry = liveBarGeometry(player, window, programme) ?: return null
        if (geometry.hasProgramBand && programme != null) return PlaybackBar(geometry, programme.startMs, programme.endMs, live = true)
        val fromMs = window.windowStartTimeMs.takeIf { it != C.TIME_UNSET } ?: return null
        return PlaybackBar(geometry, fromMs, fromMs + window.durationMs, live = true)
    }

    /** Seeks [player] to [fraction] of its [playbackBar]. */
    fun seekToBarFraction(player: Player, window: Timeline.Window, fraction: Float, programWindow: ProgramWindow?) {
        if (player.isCurrentMediaItemLive) {
            seekToFraction(player, window, fraction, lasting(player, window, programWindow))
        } else if (player.duration != C.TIME_UNSET) {
            player.seekTo((player.duration * fraction.toDouble()).toLong())
        }
    }

    // [programWindow], going on to the live point once playback is past its end: what follows it is not known
    // yet (see LiveProgramme), and a bar that ended with it would tell the wrong time and stop short of live.
    private fun lasting(player: Player, window: Timeline.Window, programWindow: ProgramWindow?): ProgramWindow? {
        val at = playheadEpochMs(player, window) ?: return programWindow
        if (programWindow == null || at < programWindow.endMs) return programWindow
        return programWindow.copy(endMs = maxOf(at, window.windowStartTimeMs + window.defaultPositionMs))
    }

    /** The pure geometry behind [liveBarGeometry], split out so it can be unit-tested without a player. */
    internal fun liveBarGeometry(
        currentPositionMs: Long,
        liveEdgeMs: Long,
        windowDurationMs: Long,
        windowStartTimeMs: Long,
        programWindow: ProgramWindow?,
    ): LiveBarGeometry? {
        if (windowDurationMs <= 0L) return null
        if (programWindow == null || windowStartTimeMs == C.TIME_UNSET) {
            // No programme to scale to: span the bare seekable window instead.
            val played = (currentPositionMs.toFloat() / windowDurationMs).coerceIn(0f, 1f)
            val live = (liveEdgeMs.toFloat() / windowDurationMs).coerceIn(0f, 1f)
            return LiveBarGeometry(played, live, 0f, hasProgramBand = false)
        }
        val programStart = programWindow.startMs
        val programDurationMs = (programWindow.endMs - programStart).toFloat()
        if (programDurationMs <= 0f) return null
        // Anchor each window position to wall-clock, then express it as a fraction of the programme's
        // air-window so the show fills the whole bar.
        fun fraction(positionMs: Long): Float =
            ((windowStartTimeMs + positionMs - programStart).toFloat() / programDurationMs).coerceIn(0f, 1f)
        // The DVR buffer only reaches back to the window start, so earlier parts of the show can no
        // longer be rewound to; mark that floor (0 when the show began inside the buffer).
        val seekFloor = ((maxOf(programStart, windowStartTimeMs) - programStart).toFloat() / programDurationMs).coerceIn(0f, 1f)
        return LiveBarGeometry(fraction(currentPositionMs), fraction(liveEdgeMs), seekFloor, hasProgramBand = true)
    }

    /**
     * Seeks to [fraction] of the current programme's air-window (or of the bare seekable window when
     * [programWindow] is null), never before the window start nor past the live edge.
     */
    fun seekToFraction(player: Player, window: Timeline.Window, fraction: Float, programWindow: ProgramWindow?) {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        timeline.getWindow(player.currentMediaItemIndex, window)
        if (window.durationMs <= 0L) return
        player.seekTo(seekTargetMs(fraction, window.durationMs, window.windowStartTimeMs, window.defaultPositionMs, programWindow))
    }

    /**
     * Seeks live playback to the start of [programWindow] (the current show's beginning) once the live
     * window carries a usable epoch anchor, returning true when it has seeked. Returns false while the
     * timeline is not a ready live window yet (so a poller can retry) or when there is no [programWindow].
     * Used to start a show "depuis le début" on the local player, which joins at the live edge first.
     * [window] is a caller-owned scratch instance to fill.
     */
    fun seekToProgramStartIfReady(player: Player, window: Timeline.Window, programWindow: ProgramWindow?): Boolean =
        programWindow != null && seekToTimeIfReady(player, window, programWindow.startMs)

    /**
     * Seeks live playback to what aired at [epochMs], or to the nearest point the live window still holds,
     * once that window carries a usable epoch anchor, returning true when it has seeked. Returns false
     * while the timeline is not a ready live window yet, so a poller can retry. [window] is a caller-owned
     * scratch instance to fill. With [liveIfGone], what aired then having left the window sends playback
     * to the live point instead: for a programme come back to hours later, the oldest point the stream
     * still holds is no place to resume.
     */
    fun seekToTimeIfReady(player: Player, window: Timeline.Window, epochMs: Long, liveIfGone: Boolean = false): Boolean {
        if (!player.isCurrentMediaItemLive) return false
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return false
        timeline.getWindow(player.currentMediaItemIndex, window)
        if (!window.isLive() || window.windowStartTimeMs == C.TIME_UNSET || window.durationMs <= 0L) return false
        if (liveIfGone && epochMs < window.windowStartTimeMs) {
            player.seekToDefaultPosition()
        } else {
            player.seekTo((epochMs - window.windowStartTimeMs).coerceIn(0L, window.defaultPositionMs))
        }
        return true
    }

    /**
     * Returns once [done] says so, asked now and then at each change of [player]'s timeline: a seek that
     * waits for the live window to be read is made as it is, before much is loaded at the live point.
     * Main thread only.
     */
    suspend fun whenTimeline(player: Player, done: () -> Boolean) {
        if (done()) return
        suspendCancellableCoroutine { waiting ->
            val listener = object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    if (!waiting.isActive || !done()) return
                    player.removeListener(this)
                    waiting.resume(Unit)
                }
            }
            player.addListener(listener)
            waiting.invokeOnCancellation { player.removeListener(listener) }
        }
    }

    /** The pure seek-target math behind [seekToFraction], split out for unit testing. */
    internal fun seekTargetMs(
        fraction: Float,
        windowDurationMs: Long,
        windowStartTimeMs: Long,
        liveEdgeMs: Long,
        programWindow: ProgramWindow?,
    ): Long {
        val f = fraction.coerceIn(0f, 1f)
        val target = if (programWindow != null && windowStartTimeMs != C.TIME_UNSET) {
            // Map the programme fraction back to wall-clock, then to a position in the seekable window.
            val wallClockMs = programWindow.startMs + (f * (programWindow.endMs - programWindow.startMs)).toLong()
            wallClockMs - windowStartTimeMs
        } else {
            (f * windowDurationMs).toLong()
        }
        return target.coerceIn(0L, liveEdgeMs)
    }

    /**
     * Shows the controller's own time bar and position/duration text only when [programBar] is false.
     * For live playback the LiveProgramBar replaces them: they span the bare 4h rewind window, so their
     * times ("3:59:30 · 3:59:55") would contradict the programme-scaled bar.
     */
    fun useProgramBar(view: PlayerView, programBar: Boolean) {
        val visibility = if (programBar) View.GONE else View.VISIBLE
        view.findViewById<View?>(androidx.media3.ui.R.id.exo_progress)?.visibility = visibility
        view.findViewById<View?>(androidx.media3.ui.R.id.exo_time)?.visibility = visibility
    }

    /** [epochMs] as a local wall-clock "HH:mm", for the programme's start and end on the live bar. */
    fun clockLabel(epochMs: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))

    /** The time of day (epoch ms) live playback is at, or null when the window carries no epoch anchor. */
    fun playheadEpochMs(player: Player, window: Timeline.Window): Long? {
        if (!player.isCurrentMediaItemLive) return null
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return null
        timeline.getWindow(player.currentMediaItemIndex, window)
        if (!window.isLive() || window.windowStartTimeMs == C.TIME_UNSET) return null
        return window.windowStartTimeMs + player.currentPosition
    }
}
