// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import it.allard.etincelle.core.model.ProgramWindow
import java.lang.reflect.Proxy
import java.util.TimeZone
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers the pure live-bar geometry: the bar is scaled to the current programme, not the DVR window. */
class LivePlaybackTest {

    private val hour = 3_600_000L
    private val window4h = 4 * hour

    // A 1h show currently 20 min in, on a 4h DVR window whose live edge sits at its end (epoch 0 start).
    private val programStart = window4h - 20 * 60_000L
    private val oneHourShow = ProgramWindow(programStart, programStart + hour)

    @Test
    fun `the bar's programme is the one playback is in`() {
        val before = ProgramWindow(programStart - hour, programStart + 60_000L) // ends a minute into the next
        val known = listOf(before, oneHourShow)
        // In it, and a seek to its beginning that lands a second short of it.
        assertEquals(oneHourShow, LiveProgramme.pick(known, oneHourShow, programStart + 10 * 60_000L))
        assertEquals(oneHourShow, LiveProgramme.pick(listOf(oneHourShow), oneHourShow, programStart - 1_000L))
        // Where the guide's hours overlap, the one that has just begun.
        assertEquals(oneHourShow, LiveProgramme.pick(known, before, programStart + 30_000L))
        // Rewound into the one before.
        assertEquals(before, LiveProgramme.pick(known, oneHourShow, programStart - 10 * 60_000L))
        // Past its end with the next not known yet: still shown for a moment, then none.
        assertEquals(oneHourShow, LiveProgramme.pick(listOf(oneHourShow), oneHourShow, programStart + hour + 60_000L))
        assertNull(LiveProgramme.pick(listOf(oneHourShow), oneHourShow, programStart + hour + 10 * 60_000L))
        // Rewound to before anything known.
        assertNull(LiveProgramme.pick(listOf(oneHourShow), oneHourShow, programStart - 10 * 60_000L))
    }

    @Test
    fun `scales the bar to the programme with the live edge part-way`() {
        val g = LivePlayback.liveBarGeometry(
            currentPositionMs = window4h, // playhead at the live edge
            liveEdgeMs = window4h,
            windowDurationMs = window4h,
            windowStartTimeMs = 0L,
            programWindow = oneHourShow,
        )!!
        assertTrue(g.hasProgramBand)
        assertEquals(20f / 60f, g.playedFraction, 1e-4f) // 20 of the show's 60 minutes
        assertEquals(20f / 60f, g.liveFraction, 1e-4f)
        assertEquals(0f, g.seekFloorFraction, 1e-4f) // the show began inside the buffer
    }

    @Test
    fun `rewinding moves the playhead behind the live edge`() {
        val g = LivePlayback.liveBarGeometry(
            currentPositionMs = window4h - 10 * 60_000L, // 10 min behind live
            liveEdgeMs = window4h,
            windowDurationMs = window4h,
            windowStartTimeMs = 0L,
            programWindow = oneHourShow,
        )!!
        assertEquals(10f / 60f, g.playedFraction, 1e-4f)
        assertEquals(20f / 60f, g.liveFraction, 1e-4f)
        assertTrue(g.playedFraction < g.liveFraction)
    }

    @Test
    fun `a show older than the buffer gets an un-rewindable floor`() {
        // The window opens 1h into a 6h show, so its first sixth can no longer be rewound to.
        val sixHourShow = ProgramWindow(0L, 6 * hour)
        val g = LivePlayback.liveBarGeometry(
            currentPositionMs = window4h,
            liveEdgeMs = window4h,
            windowDurationMs = window4h,
            windowStartTimeMs = hour,
            programWindow = sixHourShow,
        )!!
        assertEquals(hour.toFloat() / (6 * hour), g.seekFloorFraction, 1e-4f) // 1/6
        assertTrue(g.seekFloorFraction > 0f)
    }

    @Test
    fun `falls back to the bare window when the programme is unknown`() {
        val g = LivePlayback.liveBarGeometry(
            currentPositionMs = 3 * hour,
            liveEdgeMs = window4h,
            windowDurationMs = window4h,
            windowStartTimeMs = 0L,
            programWindow = null,
        )!!
        assertFalse(g.hasProgramBand)
        assertEquals(0.75f, g.playedFraction, 1e-4f)
        assertEquals(1f, g.liveFraction, 1e-4f)
        assertEquals(0f, g.seekFloorFraction, 1e-4f)
    }

    @Test
    fun `returns null for a zero-length window`() {
        assertNull(LivePlayback.liveBarGeometry(0L, 0L, 0L, 0L, oneHourShow))
    }

    @Test
    fun `seeking at the played fraction round-trips back to the playhead`() {
        val target = LivePlayback.seekTargetMs(
            fraction = 20f / 60f,
            windowDurationMs = window4h,
            windowStartTimeMs = 0L,
            liveEdgeMs = window4h,
            programWindow = oneHourShow,
        )
        assertEquals(window4h, target) // the live-edge playhead
    }

    @Test
    fun `seeking into the un-aired tail snaps to the live edge`() {
        val target = LivePlayback.seekTargetMs(
            fraction = 0.9f, // well past the live edge at 1/3
            windowDurationMs = window4h,
            windowStartTimeMs = 0L,
            liveEdgeMs = window4h,
            programWindow = oneHourShow,
        )
        assertEquals(window4h, target)
    }

    @Test
    fun `seeking to the programme start lands at the matching window position`() {
        val target = LivePlayback.seekTargetMs(
            fraction = 0f,
            windowDurationMs = window4h,
            windowStartTimeMs = 0L,
            liveEdgeMs = window4h,
            programWindow = oneHourShow,
        )
        assertEquals(programStart, target)
    }

    @Test
    fun `stays precise at real epoch scale`() {
        // Real Fubo windows carry ~1.7e12 epoch ms; the fraction must subtract in Long before going to
        // Float, or ~1e5 ms of precision is lost. A 1h show, 20 min in, playhead at the live edge.
        val windowStart = 1_700_000_000_000L
        val liveEdgeWall = windowStart + window4h
        val program = ProgramWindow(liveEdgeWall - 20 * 60_000L, liveEdgeWall - 20 * 60_000L + hour)
        val g = LivePlayback.liveBarGeometry(
            currentPositionMs = window4h,
            liveEdgeMs = window4h,
            windowDurationMs = window4h,
            windowStartTimeMs = windowStart,
            programWindow = program,
        )!!
        assertEquals(20f / 60f, g.playedFraction, 1e-4f)
        assertEquals(20f / 60f, g.liveFraction, 1e-4f)
        assertEquals(0f, g.seekFloorFraction, 1e-4f)
    }

    @Test
    fun `seeking before the window start clamps to the rewind floor`() {
        // Show older than the buffer: the window opens 1h in, so fraction 0 is before what can be reached.
        val sixHourShow = ProgramWindow(0L, 6 * hour)
        val target = LivePlayback.seekTargetMs(
            fraction = 0f,
            windowDurationMs = window4h,
            windowStartTimeMs = hour,
            liveEdgeMs = window4h,
            programWindow = sixHourShow,
        )
        assertEquals(0L, target) // clamped up to the window start
    }

    @Test
    fun `falls back to the bare window when the wall-clock anchor is unknown`() {
        // A known programme but an epoch-less window (C.TIME_UNSET) cannot be anchored, so both the
        // geometry and the seek use the bare-window scale.
        val g = LivePlayback.liveBarGeometry(
            currentPositionMs = 2 * hour,
            liveEdgeMs = window4h,
            windowDurationMs = window4h,
            windowStartTimeMs = C.TIME_UNSET,
            programWindow = oneHourShow,
        )!!
        assertFalse(g.hasProgramBand)
        assertEquals(0.5f, g.playedFraction, 1e-4f)

        val target = LivePlayback.seekTargetMs(
            fraction = 0.5f,
            windowDurationMs = window4h,
            windowStartTimeMs = C.TIME_UNSET,
            liveEdgeMs = window4h,
            programWindow = oneHourShow,
        )
        assertEquals(2 * hour, target)
    }

    @Test
    fun `what waits for the live window is done as it is read, once`() = runBlocking {
        val listeners = mutableListOf<Player.Listener>()
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "addListener" -> null.also { listeners += args[0] as Player.Listener }
                "removeListener" -> null.also { listeners -= args[0] as Player.Listener }
                else -> null
            }
        } as Player
        fun changed() = listeners.toList().forEach { it.onTimelineChanged(Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE) }
        var asked = 0
        var ready = false
        val waiting = launch(start = CoroutineStart.UNDISPATCHED) { LivePlayback.whenTimeline(player) { asked++; ready } }
        changed()
        assertEquals(2, asked)
        assertTrue(waiting.isActive)
        ready = true
        changed()
        yield()
        assertTrue(waiting.isCompleted)
        assertTrue(listeners.isEmpty())
        assertEquals(3, asked)

        // Read already: no wait. Given up on: nothing left behind.
        LivePlayback.whenTimeline(player) { true }
        val left = launch(start = CoroutineStart.UNDISPATCHED) { LivePlayback.whenTimeline(player) { false } }
        assertEquals(1, listeners.size)
        left.cancel()
        yield()
        assertTrue(listeners.isEmpty())
    }

    @Test
    fun `the way back to the live point does not come and go as the window moves on by steps`() {
        val window = Timeline.Window()
        fun behindLive(behindMs: Long, was: Boolean) = LivePlayback.behindLive(player(3_600_000L - behindMs, 3_600_000L, windowStartMs = 1_000L), window, was)
        // 17 s behind, which the window standing still for 5 s makes 12.
        assertTrue(behindLive(17_000, was = false))
        assertTrue(behindLive(12_000, was = true))
        // Never gone further than that, it does not show, nor does it stay at the live point.
        assertFalse(behindLive(12_000, was = false))
        assertFalse(behindLive(0, was = true))
    }

    @Test
    fun `clockLabel gives the local hour and minute`() {
        val saved = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
            // 2026-11-14T19:05:00Z is 20:05 in Paris (UTC+1 in November).
            assertEquals("20:05", LivePlayback.clockLabel(1_794_683_100_000L))
        } finally {
            TimeZone.setDefault(saved)
        }
    }

    // A player [positionMs] into something [durationMs] long, live when [windowStartMs] says when that began.
    private fun player(positionMs: Long, durationMs: Long, windowStartMs: Long? = null, sought: MutableList<Long> = mutableListOf()) =
        Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "isCurrentMediaItemLive" -> windowStartMs != null
                "getDuration" -> durationMs
                "getCurrentPosition" -> positionMs
                "getCurrentMediaItemIndex" -> 0
                "getCurrentTimeline" -> if (windowStartMs != null) LiveWindow(durationMs, windowStartMs) else Timeline.EMPTY
                "seekTo" -> null.also { sought += args[0] as Long }
                else -> null
            }
        } as Player

    private class LiveWindow(private val lengthMs: Long, private val startMs: Long) : Timeline() {
        override fun getWindowCount() = 1
        override fun getPeriodCount() = 1
        override fun getIndexOfPeriod(uid: Any) = 0
        override fun getUidOfPeriod(periodIndex: Int): Any = 0
        override fun getPeriod(periodIndex: Int, period: Period, setIds: Boolean): Period = period.set(null, 0, 0, lengthMs * 1000, 0)
        override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window = window.set(
            0, MediaItem.EMPTY, null, C.TIME_UNSET, startMs, C.TIME_UNSET, true, true, MediaItem.LiveConfiguration.UNSET, lengthMs * 1000, lengthMs * 1000, 0, 0, 0,
        )
    }

    @Test
    fun `the bar of a recording is there from end to end`() {
        val sought = mutableListOf<Long>()
        val player = player(positionMs = 600_000L, durationMs = 2_400_000L, sought = sought)
        val bar = LivePlayback.playbackBar(player, Timeline.Window(), null)!!
        assertFalse(bar.live)
        assertEquals(0.25f, bar.geometry.playedFraction, 0.0001f)
        assertEquals(600_000L, bar.atMs())
        assertEquals(2_400_000L, bar.atMs(1f))
        LivePlayback.seekToBarFraction(player, Timeline.Window(), 0.5f, null)
        assertEquals(listOf(1_200_000L), sought)
        // Of no length yet, or of none told.
        assertNull(LivePlayback.playbackBar(player(0L, C.TIME_UNSET), Timeline.Window(), null))
        LivePlayback.seekToBarFraction(player(0L, C.TIME_UNSET, sought = sought), Timeline.Window(), 0.5f, null)
        assertEquals(1, sought.size)
    }

    @Test
    fun `the bar of a live channel goes as far back as it can be rewound and to the live point`() {
        // Four hours to rewind in, the programme begun half an hour before them and on for an hour more.
        val start = 100 * hour
        val show = ProgramWindow(start - hour / 2, start + 5 * hour)
        val sought = mutableListOf<Long>()
        val player = player(positionMs = 2 * hour, durationMs = 4 * hour, windowStartMs = start, sought = sought)
        val bar = LivePlayback.playbackBar(player, Timeline.Window(), show)!!
        assertTrue(bar.live)
        assertEquals(show.startMs to show.endMs, bar.startMs to bar.endMs)
        assertEquals(start + 2 * hour, bar.atMs(), 2_000L)
        assertEquals(start, bar.atMs(0f), 2_000L)
        assertEquals(start + 4 * hour, bar.atMs(1f), 2_000L)
        LivePlayback.seekToBarFraction(player, Timeline.Window(), 0f, show)
        LivePlayback.seekToBarFraction(player, Timeline.Window(), 1f, show)
        assertEquals(listOf(0L, 4 * hour), sought)
        // A programme that is not known: all that can be rewound to.
        val whole = LivePlayback.playbackBar(player, Timeline.Window(), null)!!
        assertEquals(start to start + 4 * hour, whole.startMs to whole.endMs)
        assertEquals(start + 2 * hour, whole.atMs(), 2_000L)
    }

    @Test
    fun `the bar of a programme just over goes on to the live point`() {
        val start = 100 * hour
        val live = start + 4 * hour
        val minute = 60_000L
        val show = ProgramWindow(live - hour, live - 3 * minute)
        val sought = mutableListOf<Long>()
        val player = player(positionMs = 4 * hour - minute, durationMs = 4 * hour, windowStartMs = start, sought = sought)
        val bar = LivePlayback.playbackBar(player, Timeline.Window(), show)!!
        assertEquals(show.startMs to live, bar.startMs to bar.endMs)
        assertEquals(live - minute, bar.atMs(), 2_000L)
        LivePlayback.seekToBarFraction(player, Timeline.Window(), 1f, show)
        assertEquals(listOf(4 * hour), sought)
        // Watched to its end only: the bar ends with it.
        val behind = player(positionMs = 4 * hour - 4 * minute, durationMs = 4 * hour, windowStartMs = start)
        assertEquals(show.endMs, LivePlayback.playbackBar(behind, Timeline.Window(), show)!!.endMs)
    }

    private fun assertEquals(want: Long, got: Long, within: Long) = assertTrue("$got, not $want", got in want - within..want + within)
}
