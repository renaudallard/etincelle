// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PlacedBreaksTest {
    // Pictures 4 s apart from 0: P the programme, A an advert, L an advert with a brand in the logo's
    // corner, D a dark picture of the programme, F one where its logo is faint, U a picture not read;
    // with a show's own logo learnt beside the channel's, S its programme, N another programme
    // without it, Q one whose corner scores half of it. As the cast receiver's own tests have them.
    private fun pictures(text: String) = text.mapIndexed { i, c ->
        when (c) {
            'P' -> Picture(i * 4_000L, 1.0, null, false)
            'A' -> Picture(i * 4_000L, 0.05, null, true)
            'L' -> Picture(i * 4_000L, 0.9, null, false)
            'D' -> Picture(i * 4_000L, 0.3, null, false)
            'F' -> Picture(i * 4_000L, 0.45, null, true)
            'S' -> Picture(i * 4_000L, 1.0, 1.0, false)
            'N' -> Picture(i * 4_000L, 1.0, 0.1, false)
            'Q' -> Picture(i * 4_000L, 1.0, 0.5, false)
            else -> Picture(i * 4_000L, null, null, false)
        }
    }

    private fun blacks(second: Long, last: Long, first: Long) = SeparatedBreak(second * 1000..last * 1000, first * 1000)

    private fun placed(s: SeparatedBreak, pictures: List<Picture>, strong: Boolean = true, guesses: List<Guess> = emptyList(), place: Boolean = true) =
        PlacedBreaks.counted(listOf(s), guesses, pictures, 4_000L, strong, place).map { it.placed ?: it.range }

    private fun live(s: SeparatedBreak, pictures: List<Picture>, channel: Boolean = true) = PlacedBreaks.live(s, pictures, 4_000L, channel)

    private val plain = pictures("P".repeat(50) + "A".repeat(50) + "P".repeat(50))

    @Test
    fun `a break is placed from where the programme stops to where it comes back`() {
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 216), plain))
    }

    @Test
    fun `with a weak logo, from its second black and two pictures sooner`() {
        assertEquals(listOf(232_000L..388_000L), placed(blacks(232, 368, 216), plain, strong = false))
    }

    @Test
    fun `blacks that run on into the programme are placed where it comes back`() {
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 468, 216), plain))
        val kept = pictures("P".repeat(50) + "A".repeat(36) + "P".repeat(64))
        assertEquals(listOf(200_000L..340_000L), placed(blacks(232, 468, 216), kept))
    }

    @Test
    fun `a dark picture or two of the programme where the blacks run on does not hold back its return`() {
        val one = pictures("P".repeat(50) + "A".repeat(36) + "P".repeat(10) + "D" + "P".repeat(53))
        assertEquals(listOf(200_000L..340_000L), placed(blacks(232, 468, 216), one))
        val two = pictures("P".repeat(50) + "A".repeat(36) + "P".repeat(10) + "DD" + "P".repeat(52))
        assertEquals(listOf(200_000L..340_000L), placed(blacks(232, 468, 216), two))
        // A picture without the logo between the adverts and the programme is where the break ends.
        val after = pictures("P".repeat(50) + "A".repeat(50) + "D" + "P".repeat(49))
        assertEquals(listOf(200_000L..400_000L), placed(blacks(232, 368, 216), after))
    }

    @Test
    fun `a logo that flickers over the programme's opening does not hold back its return`() {
        // Past the blacks, the logo shows at every third picture over a busy opening and steadily
        // only 36 s into it: the break ends before the opening.
        val opening = pictures("P".repeat(50) + "A".repeat(40) + "PDD".repeat(4) + "P".repeat(48))
        assertEquals(listOf(200_000L..356_000L), placed(blacks(232, 340, 216), opening))
        assertEquals(232_000L..348_000L, live(blacks(232, 340, 216), opening)?.placed)
    }

    @Test
    fun `a faint logo over the programme's opening does not hold back its return`() {
        // Past the blacks, the logo scores under half its usual share for four pictures over a busy
        // opening, more than an advert does: the break ends before the opening.
        val opening = pictures("P".repeat(50) + "A".repeat(40) + "PP" + "FFFF" + "P".repeat(54))
        assertEquals(listOf(200_000L..356_000L), placed(blacks(232, 340, 216), opening))
        assertEquals(232_000L..348_000L, live(blacks(232, 340, 216), opening)?.placed)
    }

    @Test
    fun `a second black in the programme is not placed, and counts only within a guess`() {
        assertEquals(emptyList<LongRange>(), placed(blacks(132, 368, 116), plain))
        assertEquals(listOf(132_000L..368_000L), placed(blacks(132, 368, 116), plain, guesses = listOf(Guess(100_000L..420_000L))))
    }

    @Test
    fun `an advert with a brand in the logo's corner after the second black`() {
        val branded = pictures("P".repeat(50) + "AAAAAAAALLLL" + "A".repeat(38) + "P".repeat(50))
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 216), branded))
    }

    @Test
    fun `the programme not back before the end, within a guess and not placed`() {
        val ending = pictures("P".repeat(50) + "A".repeat(100))
        assertEquals(listOf(232_000L..560_000L), placed(blacks(232, 560, 216), ending, guesses = listOf(Guess(200_000L..600_000L))))
        assertEquals(emptyList<LongRange>(), placed(blacks(232, 560, 216), ending))
    }

    @Test
    fun `placed only where asked, and without pictures within a guess`() {
        val guess = listOf(Guess(190_000L..410_000L))
        assertEquals(listOf(232_000L..368_000L), placed(blacks(232, 368, 216), plain, guesses = guess, place = false))
        assertEquals(listOf(blacks(232, 368, 216)), PlacedBreaks.counted(listOf(blacks(232, 368, 216)), guess, null, 4_000L, true, true))
    }

    @Test
    fun `a picture not read where the programme comes back leaves it unplaced`() {
        val gap = pictures("P".repeat(50) + "A".repeat(48) + "U" + "A" + "P".repeat(50))
        assertEquals(emptyList<LongRange>(), placed(blacks(232, 368, 216), gap))
        assertNull(PlacedBreaks.placed(blacks(232, 368, 216), gap).toMs)
    }

    @Test
    fun `blacks that join two blocks of adverts around a piece of the programme are not placed`() {
        // A minute of weather forecast between two blocks, one break by the blacks from 204 to 364 s.
        val forecast = pictures("P".repeat(50) + "A".repeat(14) + "P".repeat(15) + "A".repeat(14) + "P".repeat(57))
        assertEquals(emptyList<LongRange>(), placed(blacks(204, 364, 200), forecast))
        // Nor counted within a guess around it: its pictures tell the programme is in it.
        assertEquals(emptyList<LongRange>(), placed(blacks(204, 364, 200), forecast, guesses = listOf(Guess(100_000L..500_000L))))
        // A picture not read in the forecast does not part it.
        val missed = pictures("P".repeat(50) + "A".repeat(14) + "P".repeat(7) + "U" + "P".repeat(7) + "A".repeat(14) + "P".repeat(57))
        assertEquals(emptyList<LongRange>(), placed(blacks(204, 364, 200), missed))
        assertNull(live(blacks(204, 364, 200), missed))
        // Adverts with a brand in the logo's corner show it up to 36 s in a row.
        val corner = pictures("P".repeat(50) + "A".repeat(20) + "L".repeat(9) + "A".repeat(21) + "P".repeat(50))
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 216), corner))
        val longer = pictures("P".repeat(50) + "A".repeat(20) + "L".repeat(10) + "A".repeat(20) + "P".repeat(50))
        assertEquals(emptyList<LongRange>(), placed(blacks(232, 368, 216), longer))
    }

    @Test
    fun `a programme that comes back without the show's own logo is where the break ends`() {
        // Another programme follows the adverts, with the channel's logo only, a dark picture, and
        // further on a corner that scores half the show's logo learnt before the break.
        val next = pictures("S".repeat(50) + "A".repeat(50) + "N".repeat(20) + "D" + "N".repeat(5) + "Q".repeat(24))
        assertEquals(232_000L..388_000L, live(blacks(232, 368, 216), next)?.placed)
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 216), next))
    }

    @Test
    fun `a live break by the blacks ends where its pictures show the programme back`() {
        // Blacks that run on into the programme end the break where it is back.
        val kept = pictures("P".repeat(50) + "A".repeat(36) + "P".repeat(64))
        assertEquals(232_000L..332_000L, live(blacks(232, 468, 216), kept)?.placed)
        // Two pictures before it is back, whatever the logo's strength: a programme can begin before it shows.
        assertEquals(232_000L..388_000L, live(blacks(232, 368, 216), plain)?.placed)
        // Read by a show's own logo, which may come back after its programme: not told.
        val shows = blacks(232, 368, 216)
        assertSame(shows, live(shows, plain, channel = false))
        // The programme not back in the pictures read, or the logo away from too little of it: not told.
        val ending = pictures("P".repeat(50) + "A".repeat(100))
        val open = blacks(232, 560, 216)
        assertSame(open, live(open, ending))
        val few = pictures("P".repeat(55) + "A".repeat(4) + "P".repeat(91))
        val faint = blacks(232, 388, 216)
        assertSame(faint, live(faint, few))
        // Nor blacks that join two blocks of adverts around a piece of the programme.
        val forecast = pictures("P".repeat(50) + "A".repeat(14) + "P".repeat(15) + "A".repeat(14) + "P".repeat(57))
        assertNull(live(blacks(204, 364, 200), forecast))
    }

    @Test
    fun `a live break by the blacks is placed, left as it is until its pictures tell, or none`() {
        assertEquals(232_000L..388_000L, live(blacks(232, 368, 216), plain)?.placed)
        // The programme not back yet in the pictures read: as it was.
        val ending = pictures("P".repeat(50) + "A".repeat(100))
        assertEquals(blacks(232, 560, 216), live(blacks(232, 560, 216), ending))
        // A piece of the programme between two blocks of adverts the blacks joined: no break by them.
        val forecast = pictures("P".repeat(50) + "A".repeat(14) + "P".repeat(15) + "A".repeat(14) + "P".repeat(57))
        assertNull(live(blacks(204, 364, 200), forecast))
    }

    @Test
    fun `the logo away from too little of it is no break`() {
        val few = pictures("P".repeat(55) + "A".repeat(4) + "P".repeat(91))
        assertEquals(emptyList<LongRange>(), placed(blacks(232, 388, 216), few))
    }

    @Test
    fun `blacks within a guess count, elsewhere not`() {
        // Très très bon, S16 E30: the blacks give 1443 to 1698 s and 3252 to 3464 s, the pictures
        // and captions 1388 to 1736 s and 3152 to 3716 s.
        val first = SeparatedBreak(1_443_000L..1_698_000L, 1_420_000L)
        val second = SeparatedBreak(3_252_000L..3_464_000L, 3_230_000L)
        val guesses = listOf(Guess(1_388_000L..1_736_000L), Guess(3_152_000L..3_716_000L))
        assertEquals(listOf(first, second), PlacedBreaks.counted(listOf(first, second), guesses, null, 4_000L, true, false))
        // Blacks in a programme, where the logo is on, make no break; nor do they across its return.
        val programme = SeparatedBreak(2_000_000L..2_200_000L, 1_980_000L)
        val across = SeparatedBreak(3_600_000L..3_800_000L, 3_580_000L)
        assertEquals(listOf(first), PlacedBreaks.counted(listOf(first, programme, across), guesses, null, 4_000L, true, false))
        assertEquals(emptyList<SeparatedBreak>(), PlacedBreaks.counted(listOf(first), emptyList(), null, 4_000L, true, false))
    }

    @Test
    fun `a marked break's tail ends 24 s before the programme comes back`() {
        // The mark ends at 300 s, in the adverts, the programme back at 400 s.
        assertEquals(372_000L, PlacedBreaks.tail(300_000L, plain, true))
        // Back at the mark's end, or within 24 s of it: no tail.
        assertNull(PlacedBreaks.tail(400_000L, plain, true))
        assertNull(PlacedBreaks.tail(388_000L, plain, true))
        // Read by a show's own logo, or the programme not back in the pictures read: not told.
        assertNull(PlacedBreaks.tail(300_000L, plain, false))
        assertNull(PlacedBreaks.tail(300_000L, pictures("P".repeat(50) + "A".repeat(100)), true))
        assertNull(PlacedBreaks.tail(300_000L, pictures("P".repeat(50) + "A".repeat(48) + "U" + "A" + "P".repeat(50)), true))
    }

    @Test
    fun `the stretches without the logo, two pictures or more`() {
        assertEquals(listOf(20_000L..28_000L, 40_000L..44_000L), PlacedBreaks.away(pictures("PPAPPAAAPPAAPU"), 2))
    }
}
