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
}
