// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.designsystem

import it.allard.etincelle.core.model.UpNext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class UpNextSlateStateTest {
    // The slate is due at 167 s and counts down 9 s; the episode lasts 200 s.
    private val upNext = UpNext(167, 9, null, null, "Commence dans %s", "À suivre", "Regarder le générique", "VOD_2")

    @Test
    fun countdownFiresOnceWhenItRunsOut() {
        val state = UpNextSlateState()
        assertFalse(state.tick(upNext, 100_000, 200_000, true))
        assertNull(state.left)
        assertFalse(state.tick(upNext, 170_000, 200_000, true))
        assertEquals(6L, state.left)
        assertTrue(state.tick(upNext, 176_000, 200_000, true))
        assertFalse(state.tick(upNext, 177_000, 200_000, true))
    }

    @Test
    fun countdownFiresAgainWhenTheNextEpisodeDidNotStart() {
        val state = UpNextSlateState()
        assertFalse(state.tick(upNext, 100_000, 200_000, true))
        assertTrue(state.tick(upNext, 176_000, 200_000, true))
        // The same episode is still playing: seeking back and reaching the end again goes on.
        assertFalse(state.tick(upNext, 100_000, 200_000, true))
        assertTrue(state.tick(upNext, 176_000, 200_000, true))
    }

    @Test
    fun previousEpisodePositionDoesNotSkipThisOne() {
        val state = UpNextSlateState()
        // Just after the switch, the player still reports the end of the previous episode.
        assertFalse(state.tick(upNext, 198_000, 200_000, true))
        assertNull(state.left)
        // Then this episode starts, and its countdown runs as usual.
        assertFalse(state.tick(upNext, 1_000, 200_000, true))
        assertFalse(state.tick(upNext, 170_000, 200_000, true))
        assertTrue(state.tick(upNext, 176_000, 200_000, true))
    }

    @Test
    fun creditsLetTheEpisodeEnd() {
        val state = UpNextSlateState()
        state.tick(upNext, 1_000, 200_000, true)
        state.tick(upNext, 172_000, 200_000, true)
        state.hidden = true
        assertFalse(state.tick(upNext, 176_000, 200_000, true))
        assertFalse(state.tick(upNext, 199_000, 200_000, true))
        // A seek back before the slate brings it back.
        state.tick(upNext, 100_000, 200_000, true)
        assertFalse(state.hidden)
    }

    @Test
    fun aSeekToTheEndWhilePausedWaitsForPlayback() {
        val state = UpNextSlateState()
        assertFalse(state.tick(upNext, 100_000, 200_000, false))
        assertFalse(state.tick(upNext, 199_000, 200_000, false))
        assertEquals(0L, state.left)
        assertTrue(state.tick(upNext, 199_000, 200_000, true))
    }

    @Test
    fun anEpisodeOverGoesOnUnlessItWasPaused() {
        val played = UpNextSlateState()
        assertFalse(played.tick(upNext, 100_000, 200_000, true))
        assertTrue(played.tick(upNext, 200_000, 200_000, null))
        // Paused, then sought to its very end, which a player takes for its end.
        val paused = UpNextSlateState()
        assertFalse(paused.tick(upNext, 100_000, 200_000, false))
        assertFalse(paused.tick(upNext, 200_000, 200_000, null))
        assertTrue(paused.tick(upNext, 200_000, 200_000, true))
    }

    @Test
    fun slatesFollowTheEpisode() {
        val slates = UpNextSlates()
        assertNull(slates.shown(upNext))
        val first = slates.of(upNext)
        assertSame(first, slates.of(upNext.copy()))
        assertSame(first, slates.shown(upNext))
        val next = upNext.copy(nextVodId = "VOD_3")
        assertNull(slates.shown(next))
        assertNotSame(first, slates.of(next))
        assertNull(slates.shown(upNext))
    }
}
