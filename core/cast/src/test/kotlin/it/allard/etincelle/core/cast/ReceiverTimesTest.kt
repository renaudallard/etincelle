// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.cast

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers the receiver time arithmetic behind the direct cast player's position and live window. */
class ReceiverTimesTest {

    // A live stream like France 2 on a Chromecast: a 4 h window, the playhead 1.5 s behind the edge.
    private val live = ReceiverTimes(time = 14385.0, start = 1.5, end = 14386.5)

    @Test
    fun theWindowAndThePositionAreInMilliseconds() {
        assertEquals(14_385_000L, live.windowMs)
        assertEquals(14_383_500L, live.livePositionMs)
    }

    @Test
    fun playingMovesThePlayheadAndTheWindowTogether() {
        val later = live.advance(10.0, playing = true, moving = true)
        assertEquals(ReceiverTimes(14395.0, 11.5, 14396.5), later)
        assertEquals(live.livePositionMs, later.livePositionMs)
    }

    @Test
    fun pausedTheWindowMovesOnAndThePositionFallsBehind() {
        val later = live.advance(10.0, playing = false, moving = true)
        assertEquals(14385.0, later.time, 0.0)
        assertEquals(live.livePositionMs - 10_000, later.livePositionMs)
    }

    @Test
    fun aFixedWindowStaysPut() {
        assertEquals(ReceiverTimes(14395.0, 1.5, 14386.5), live.advance(10.0, playing = true, moving = false))
    }

    @Test
    fun thePositionStaysInsideTheWindow() {
        assertEquals(0L, live.copy(time = 0.0).livePositionMs)
        assertEquals(live.windowMs, live.copy(time = 20_000.0).livePositionMs)
    }

    @Test
    fun theLiveStreamIsJoinedOnlyOnceThePlayheadLeavesTheWindowStart() {
        // Replacing a stream, the receiver first parks at the start of the window, then jumps to the edge.
        assertFalse(live.copy(time = live.start).joinedLive)
        assertFalse(live.copy(time = live.start + 4.0).joinedLive)
        assertTrue(live.joinedLive)
        assertTrue(live.copy(time = live.end - 1042.0).joinedLive)
    }

    @Test
    fun aSeekTargetIsMappedIntoTheWindow() {
        assertEquals(1.5 + 600.0, live.liveSeekTarget(600_000), 1e-9)
        // The default position is the live edge; past either end is clamped.
        assertEquals(live.end, live.liveSeekTarget(C.TIME_UNSET), 0.0)
        assertEquals(live.end, live.liveSeekTarget(live.windowMs + 30_000), 0.0)
        assertEquals(live.start, live.liveSeekTarget(-10_000), 0.0)
    }

    @Test
    fun aProgrammeOnDemandIsAtItsPosition() {
        val film = ReceiverTimes(754.3, 0.0, 0.0)
        assertEquals(CastPlace(754_300, null, true), film.place(live = false, playing = true, nowMs = NOW))
        assertEquals(CastPlace(754_300, null, false), film.place(live = false, playing = false, nowMs = NOW))
    }

    @Test
    fun aProgrammeStillLoadingSaysNothingOfWhereItIs() {
        assertNull(ReceiverTimes(0.0, 0.0, 0.0).place(live = false, playing = true, nowMs = NOW))
        // A live stream whose window has not come yet.
        assertNull(ReceiverTimes(14385.0, 0.0, 0.0).place(live = true, playing = true, nowMs = NOW))
    }

    @Test
    fun aLiveStreamBehindItsLivePointIsAtATimeOfDay() {
        val behind = live.copy(time = live.end - 2400.0)
        assertEquals(CastPlace(0, NOW - 2_400_000, true), behind.place(live = true, playing = true, nowMs = NOW))
        // Paused, it stays at that time of day while the window moves on.
        val later = behind.advance(60.0, playing = false, moving = true)
        assertEquals(CastPlace(0, NOW - 2_400_000, false), later.place(live = true, playing = false, nowMs = NOW + 60_000))
        // As far back as the window goes, too.
        assertEquals(NOW - live.windowMs, live.copy(time = live.start).place(live = true, playing = true, nowMs = NOW)?.liveAtMs)
    }

    @Test
    fun closeToTheLivePointIsTheLivePoint() {
        assertEquals(CastPlace(0, null, true), live.place(live = true, playing = true, nowMs = NOW))
        assertNull(live.copy(time = live.end - 15.0).place(live = true, playing = true, nowMs = NOW)?.liveAtMs)
        assertEquals(NOW - 16_000, live.copy(time = live.end - 16.0).place(live = true, playing = true, nowMs = NOW)?.liveAtMs)
    }

    @Test
    fun aLiveStreamIsAtATimeOfDayAtItsLivePointToo() {
        assertEquals(NOW, live.copy(time = live.end).liveAtMs(NOW))
        assertEquals(NOW - 5_000, live.copy(time = live.end - 5.0).liveAtMs(NOW))
        // Without the live window nothing says so.
        assertNull(ReceiverTimes(14385.0, 0.0, 0.0).liveAtMs(NOW))
    }

    @Test
    fun aRangeGivenTheWrongWayRoundSeeksToItsEnd() {
        // Only its start given, the end read as 0: nothing to clamp into.
        val odd = ReceiverTimes(0.0, 30.0, 0.0)
        assertEquals(0.0, odd.liveSeekTarget(10_000), 0.0)
        assertNull(odd.place(live = true, playing = true, nowMs = NOW))
    }

    @Test
    fun aReceiverFallsFurtherBehindWhileItStandsStill() {
        assertEquals(2_000L, ReceiverRewind(2_000).at(90_000))
        assertEquals(62_000L, ReceiverRewind(2_000, stillAt = 30_000).at(90_000))
    }

    private companion object {
        // A time of day (epoch ms).
        const val NOW = 1_800_000_000_000L
    }
}
