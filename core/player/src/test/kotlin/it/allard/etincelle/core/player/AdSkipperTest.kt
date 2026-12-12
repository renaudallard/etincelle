// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdSkipperTest {
    @Test
    fun `what aired before is looked for about breaks as they are skipped`() {
        val guess = Guess(100_000L..400_000L)
        val sureGuess = Guess(500_000L..800_000L, sure = true)
        // Where every break is skipped whole, each is looked into about its edges, as one skipped whole.
        val all = AdSkipper(SkipAds.ALL).apply { guessed(listOf(guess, sureGuess)) }
        assertEquals(listOf(Guess(guess.range, sure = true), sureGuess), all.guesses())
        // Otherwise each is looked through, a sure one too: it is skipped unasked only from the first
        // advert known in it.
        val sure = AdSkipper(SkipAds.SURE).apply { guessed(listOf(guess, sureGuess)) }
        assertEquals(listOf(guess, Guess(sureGuess.range)), sure.guesses())
        // And only where what is found is skipped unasked.
        assertTrue(all.skipsSure && sure.skipsSure)
        assertFalse(AdSkipper(SkipAds.MARKED).skipsSure || AdSkipper(SkipAds.OFF).skipsSure)
    }

    @Test
    fun `a break gone back into stays so until playback has been in none for more than ten seconds`() {
        val back = GoneBack()
        // Nothing gone back into before the viewer goes back, whenever a break began, in a
        // recording or live.
        assertFalse(back.into(100L, live = false, now = 1_000L))
        assertFalse(back.into(100L, live = true, now = 2_000L))
        // Back to 150: a break begun there or before was gone back into, one begun after was not.
        back.to(150L, live = true)
        assertFalse(back.into(200L, live = true, now = 3_000L))
        assertTrue(back.into(150L, live = true, now = 4_000L))
        // From there on, so is the one that follows it, though begun after, playback found in
        // none for up to 10 s between the two.
        assertTrue(back.into(200L, live = true, now = 5_000L))
        assertTrue(back.into(900L, live = true, now = 15_000L))
        // And when the viewer goes back again, within it or to a break before it.
        back.to(170L, live = true)
        assertTrue(back.into(200L, live = true, now = 16_000L))
        // Not once playback was found in none for longer, as in the programme, or while nothing
        // looked: the next is told by where it began again.
        assertFalse(back.into(200L, live = true, now = 26_001L))
        assertTrue(back.into(160L, live = true, now = 27_000L))
        // Nor once a seek took playback forward, the viewer's or the button's.
        back.forward()
        assertFalse(back.into(200L, live = true, now = 28_000L))
        assertTrue(back.into(160L, live = true, now = 29_000L))
        // A time of day and a position in a recording are not set against each other.
        back.forward()
        assertFalse(back.into(100L, live = false, now = 30_000L))
        back.to(150L, live = false)
        assertTrue(back.into(100L, live = false, now = 31_000L))
        back.forward()
        assertFalse(back.into(100L, live = true, now = 32_000L))
        // The screen's own seek back is no choice of the viewer's.
        back.to(150L, live = true)
        assertTrue(back.into(100L, live = true, now = 33_000L))
        back.own()
        assertFalse(back.into(100L, live = true, now = 34_000L))
        assertFalse(back.into(200L, live = true, now = 35_000L))
    }
}
