// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacedBreaksTest {
    // Pictures 4 s apart from 0: P the programme, A an advert, L an advert with a brand in the logo's
    // corner, D a dark picture of the programme, F one where its logo is faint, H one where it has
    // more than half of it but less than the programme's, U a picture not read; with a show's own
    // logo learnt beside the channel's, S its programme, N another programme without it, Q one whose
    // corner scores half of it. As the cast receiver's own tests have them.
    private fun pictures(text: String) = text.mapIndexed { i, c ->
        when (c) {
            'P' -> Picture(i * 4_000L, 1.0, null, false)
            'A' -> Picture(i * 4_000L, 0.05, null, true)
            'L' -> Picture(i * 4_000L, 0.9, null, false)
            'D' -> Picture(i * 4_000L, 0.3, null, false)
            'F' -> Picture(i * 4_000L, 0.45, null, true)
            'H' -> Picture(i * 4_000L, 0.6, null, false)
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
    fun `three dark pictures of an opening do not hold back its return after the logo as through the programme`() {
        // Past the blacks, the logo scores 0.44, 0.44 and 0.29 over a busy opening after a picture
        // that has it as the programme does: the break ends before the opening.
        val opening = pictures("P".repeat(50) + "A".repeat(40) + "PFP" + "FFD" + "FF" + "P".repeat(52))
        assertEquals(listOf(200_000L..356_000L), placed(blacks(232, 340, 216), opening))
        assertEquals(232_000L..348_000L, live(blacks(232, 340, 216), opening)?.placed)
        // After one with only more than half of it they do, and four always do.
        val half = pictures("P".repeat(50) + "A".repeat(40) + "PFH" + "FFD" + "FF" + "P".repeat(52))
        assertEquals(listOf(200_000L..380_000L), placed(blacks(232, 340, 216), half))
        val four = pictures("P".repeat(50) + "A".repeat(40) + "PFP" + "DDDD" + "FF" + "P".repeat(51))
        assertEquals(listOf(200_000L..384_000L), placed(blacks(232, 340, 216), four))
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
    fun `a break whose pictures have the programme back by its second black is no break`() {
        // A 40 s piece with the logo between two blocks of adverts, three pictures without it after it:
        // the walk back from the programme's return goes over them and over the piece to the break's
        // second black.
        val piece = pictures("P".repeat(25) + "A".repeat(26) + "FFF" + "L".repeat(10) + "AAA" + "P".repeat(24))
        assertEquals(204_000L, PlacedBreaks.placed(blacks(202, 259, 150), piece).toMs)
        assertNull(live(blacks(202, 259, 150), piece))
        assertEquals(emptyList<LongRange>(), placed(blacks(202, 259, 150), piece, strong = false, guesses = listOf(Guess(96_000L..270_000L))))
        // Nor with the logo shown no longer than a break's pictures can.
        val shorter = pictures("P".repeat(25) + "A".repeat(26) + "FFF" + "L".repeat(9) + "AAA" + "P".repeat(25))
        assertNull(live(blacks(202, 259, 150), shorter))
        assertEquals(emptyList<LongRange>(), placed(blacks(202, 259, 150), shorter, strong = false, guesses = listOf(Guess(96_000L..270_000L))))
        // Blacks in the programme, its logo faint over three pictures after the second.
        val inside = pictures("P".repeat(90) + "FFF" + "P".repeat(57))
        assertNull(live(blacks(358, 396, 340), inside))
        assertEquals(emptyList<LongRange>(), placed(blacks(358, 396, 340), inside, strong = false, guesses = listOf(Guess(300_000L..450_000L))))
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
    fun `the live pictures make breaks sure only by the channel's logo learnt strongly enough`() {
        fun logo(channel: Boolean, strength: Double) = Logo(1, IntArray(0), IntArray(0), 1.0, null, channel, strength)
        assertFalse(logo(true, 29.9).placing)
        assertTrue(logo(true, PlacedBreaks.PLACING_LOGO).placing)
        assertFalse(logo(false, 80.0).placing)
        // By one learnt weaker, a break is placed as by a stronger one, but weak; one the pictures drop is
        // dropped still.
        assertEquals(blacks(232, 368, 216).copy(placed = 232_000L..388_000L, weak = true), PlacedBreaks.live(blacks(232, 368, 216), plain, 4_000L, channel = true, placing = false))
        val kept = pictures("P".repeat(50) + "A".repeat(36) + "P".repeat(64))
        assertEquals(blacks(232, 468, 216).copy(placed = 232_000L..332_000L, weak = true), PlacedBreaks.live(blacks(232, 468, 216), kept, 4_000L, channel = true, placing = false))
        val forecast = pictures("P".repeat(50) + "A".repeat(14) + "P".repeat(15) + "A".repeat(14) + "P".repeat(57))
        assertNull(PlacedBreaks.live(blacks(204, 364, 200), forecast, 4_000L, channel = true, placing = false))
    }

    @Test
    fun `a marked break's tail ends 24 s before the programme comes back`() {
        // The mark ends at 300 s, in the adverts, the programme back at 400 s.
        assertEquals(372_000L, PlacedBreaks.tail(300_000L, plain, true, null))
        // Back at the mark's end, or within 24 s of it: no tail.
        assertNull(PlacedBreaks.tail(400_000L, plain, true, null))
        assertNull(PlacedBreaks.tail(388_000L, plain, true, null))
        // Read by a show's own logo, or the programme not back in the pictures read: not told.
        assertNull(PlacedBreaks.tail(300_000L, plain, false, null))
        assertNull(PlacedBreaks.tail(300_000L, pictures("P".repeat(50) + "A".repeat(100)), true, null))
        assertNull(PlacedBreaks.tail(300_000L, pictures("P".repeat(50) + "A".repeat(48) + "U" + "A" + "P".repeat(50)), true, null))
    }

    // The caption segments about a mark's end: of 4 s, read from fromMs to untilMs, with these cues.
    private fun read(vararg cues: Pair<Long, String>, fromMs: Long = 0L, untilMs: Long = 600_000L) =
        (fromMs until untilMs step 4_000L).map { t -> CaptionSegment(t, t + 4_000L, cues.filter { it.first in t until t + 4_000L }.map { Cue(it.first, it.second) }) }

    @Test
    fun `a marked break's tail ends 24 s before the first line typed live`() {
        // The mark ends at 300 s and the pictures have the programme back at 396 s. Whole lines, as
        // adverts and trailers have: by the pictures.
        assertEquals(372_000L, PlacedBreaks.tail(300_000L, plain, true, read(310_000L to "Une réclame", 330_000L to "Une autre réclame")))
        // A news programme opens without its logo, its first line typed from 360 s on.
        val live = read(310_000L to "Une réclame", 360_200L to "Bonsoir à", 361_200L to "Bonsoir à tous,", 362_200L to "Bonsoir à tous, voici")
        assertEquals(336_200L, PlacedBreaks.tail(300_000L, plain, true, live))
        // Typed from the mark's end on: the programme is back there, and there is no tail.
        assertNull(PlacedBreaks.tail(300_000L, plain, true, read(302_000L to "Bonsoir à", 303_000L to "Bonsoir à tous,")))
        // Typed once the pictures have the programme back, or before the mark's end: by the pictures.
        assertEquals(372_000L, PlacedBreaks.tail(300_000L, plain, true, read(396_000L to "Bonsoir à", 397_000L to "Bonsoir à tous,")))
        assertEquals(372_000L, PlacedBreaks.tail(300_000L, plain, true, read(298_000L to "Bonsoir à", 299_000L to "Bonsoir à tous,")))
    }

    @Test
    fun `a marked break has no tail where its captions were not read`() {
        // Not from the mark's end, at 300 s, or not to 3 s past where the pictures have the programme
        // back, at 396 s.
        assertNull(PlacedBreaks.tail(300_000L, plain, true, read(fromMs = 304_000L)))
        assertNull(PlacedBreaks.tail(300_000L, plain, true, read(untilMs = 396_000L)))
        assertEquals(372_000L, PlacedBreaks.tail(300_000L, plain, true, read(fromMs = 300_000L, untilMs = 400_000L)))
        // One not read on the way; one before the mark's end does not matter.
        fun holed(atMs: Long) = read().map { if (it.startMs == atMs) CaptionSegment(it.startMs, it.endMs, null) else it }
        assertNull(PlacedBreaks.tail(300_000L, plain, true, holed(340_000L)))
        assertEquals(372_000L, PlacedBreaks.tail(300_000L, plain, true, holed(292_000L)))
        // None of them at all.
        assertNull(PlacedBreaks.tail(300_000L, plain, true, emptyList()))
    }

    @Test
    fun `a line typed live grows out of the one before it`() {
        fun cues(vararg lines: Pair<Long, String>) = lines.map { Cue(it.first, it.second) }
        assertEquals(1_000L, PlacedBreaks.typed(cues(1_000L to "Générique du", 1_700L to "Générique du 13H.", 2_000L to "x")))
        // Too short a start, too long after it, another line, or the same again: not typed.
        assertNull(PlacedBreaks.typed(cues(1_000L to "Gén", 1_500L to "Géné")))
        assertNull(PlacedBreaks.typed(cues(1_000L to "Bonjour.", 4_001L to "Bonjour. Oui.")))
        assertEquals(1_000L, PlacedBreaks.typed(cues(1_000L to "Bonjour.", 4_000L to "Bonjour. Oui.")))
        assertNull(PlacedBreaks.typed(cues(1_000L to "Bonjour.", 2_000L to "Au revoir.")))
        assertNull(PlacedBreaks.typed(cues(1_000L to "Bonjour.", 2_000L to "Bonjour.")))
        assertNull(PlacedBreaks.typed(emptyList()))
    }

    private fun cuesOf(ttml: String, originMs: Long = 0L) = PlacedBreaks.cues(ttml.toByteArray(), originMs)

    @Test
    fun `the cues of a caption segment are its paragraphs with something to read`() {
        val ttml = "\u0000\u0001junk<tt xmlns=\"x\"><body><div>" +
            "<p begin=\"498973:46:28.520\" end=\"498973:46:29.760\" region=\"r\">  <span style=\"s\">Je lui trouvais quoi ?</span> </p>" +
            "<tt:p begin=\"498973:46:30.120\" end=\"x\"><span>*-Faites des<br/>recherches,</span></tt:p>" +
            "<ttml:p begin=\"498973:46:31\"> </ttml:p><p end=\"1\"> </p></div></body></tt>"
        assertEquals(listOf(Cue(1_796_305_588_520L, "Je lui trouvais quoi ?"), Cue(1_796_305_590_120L, "*-Faites des recherches,")), cuesOf(ttml))
        // From where the segment's times count, and a no-break space as any other.
        assertEquals(listOf(Cue(6_500L, "à côté")), cuesOf("<tt><p begin=\"0:00:01.5\">à\u00a0côté</p></tt>", 5_000L))
        // A document with nothing in it, as the service has them where nothing is said.
        assertEquals(emptyList<Cue>(), cuesOf("mdat<?xml version=\"1.0\" encoding=\"utf-8\"?><tt xmlns=\"http://www.w3.org/ns/ttml\" />"))
        assertEquals(emptyList<Cue>(), cuesOf("<tt/>"))
        // One closed as it opens has nothing to read; another name, or a closing with a space, is read.
        assertEquals(listOf(Cue(2_000L, "b")), cuesOf("<tt><p begin=\"0:00:01\"/><px begin=\"0:00:09\">x</px><p\nbegin=\"0:00:02\">b</p ></tt>"))
        assertEquals(listOf(Cue(3_000L, "c")), cuesOf("<ttml:tt><ttml:p begin=\"0:00:03\">c</ttml:p></ttml:tt>"))
    }

    @Test
    fun `what is not understood of a caption segment is not read`() {
        // No TTML document, as an error page served for one.
        assertNull(cuesOf("<html><p begin=\"0:00:01\">x</p></html>"))
        assertNull(cuesOf(""))
        // A document not whole, or a paragraph left open.
        assertNull(cuesOf("<tt><p begin=\"0:00:01\">a</p>"))
        assertNull(cuesOf("<tt><p begin=\"0:00:01\">a</p><p begin=\"0:00:02\">b</tt>"))
        // A paragraph to read whose begin is not told in hours, minutes and seconds, of the digits 0 to 9.
        assertNull(cuesOf("<tt><p begin=\"0:00:01\">a</p><p end=\"1\">sans début</p></tt>"))
        assertNull(cuesOf("<tt><p begin=\"12.5s\">a</p></tt>"))
        assertNull(cuesOf("<tt><p begin=\"0:00:\u0663\">a</p></tt>"))
        assertNull(cuesOf("<tt><p begin=\"1234567890:00:01\">a</p></tt>"))
        // A CDATA section.
        assertNull(cuesOf("<tt><p begin=\"0:00:01\"><![CDATA[Bonsoir à]]></p></tt>"))
    }

    @Test
    fun `captions are read as far as their segments follow each other`() {
        fun segment(startMs: Long, vararg lines: Pair<Long, String>) = CaptionSegment(startMs, startMs + 4_000L, lines.map { Cue(it.first, it.second) })
        val unread = CaptionSegment(108_000L, 112_000L, null)
        val all = PlacedBreaks.captions(listOf(segment(96_000L), segment(100_000L, 101_000L to "b", 100_500L to "a"), segment(104_000L, 104_000L to "cd", 104_000L to "c")), 98_000L)
        assertEquals(108_000L, all.untilMs)
        // In order of time, a shorter one first of two at once.
        assertEquals(listOf(Cue(100_500L, "a"), Cue(101_000L, "b"), Cue(104_000L, "c"), Cue(104_000L, "cd")), all.cues)
        // To the first not read, or missing.
        assertEquals(108_000L, PlacedBreaks.captions(listOf(segment(96_000L), segment(100_000L), segment(104_000L), unread, segment(112_000L)), 98_000L).untilMs)
        assertEquals(104_000L, PlacedBreaks.captions(listOf(segment(96_000L), segment(100_000L), segment(108_000L)), 98_000L).untilMs)
        // Nor past one with a cue that is not of its own time, as one counted on another clock.
        assertEquals(100_000L, PlacedBreaks.captions(listOf(segment(96_000L), segment(100_000L, 1_000L to "a"), segment(104_000L)), 98_000L).untilMs)
        assertEquals(100_000L, PlacedBreaks.captions(listOf(segment(96_000L), segment(100_000L, 104_501L to "a"), segment(104_000L)), 98_000L).untilMs)
        assertEquals(108_000L, PlacedBreaks.captions(listOf(segment(96_000L), segment(100_000L, 99_500L to "a", 104_500L to "b"), segment(104_000L)), 98_000L).untilMs)
        // Nor past one of no length.
        assertEquals(100_000L, PlacedBreaks.captions(listOf(segment(96_000L), CaptionSegment(100_200L, 100_200L, emptyList()), segment(100_200L)), 98_000L).untilMs)
        // None about where they are asked from: nothing read.
        assertEquals(98_000L, PlacedBreaks.captions(listOf(segment(100_000L)), 98_000L).untilMs)
        assertEquals(98_000L, PlacedBreaks.captions(emptyList(), 98_000L).untilMs)
    }

    @Test
    fun `the stretches without the logo, two pictures or more`() {
        assertEquals(listOf(20_000L..28_000L, 40_000L..44_000L), PlacedBreaks.away(pictures("PPAPPAAAPPAAPU"), 2))
    }

    // Live, blacks too few or too far apart for a break by them alone, at these seconds.
    private fun away(ends: List<Double>, pictures: List<Picture>, separated: List<SeparatedBreak> = emptyList()) =
        PlacedBreaks.awaySeparated(ends.map { (it * 1000).toLong() }, pictures, 4_000L, separated)

    private val four = listOf(216.0, 250.0, 300.0, 350.0)

    @Test
    fun `blacks where the logo is away a while are a break, from the second to the one before the last`() {
        // The logo away from 200 to 396 s in plain.
        assertEquals(listOf(blacks(250, 300, 216)), away(four, plain))
        // Three leave nothing between the second and the one before the last.
        assertEquals(emptyList<SeparatedBreak>(), away(listOf(216.0, 250.0, 300.0), plain))
    }

    @Test
    fun `not where the logo is away less than 90 s, nor longer than a break by it may last`() {
        val ends = listOf(216.0, 250.0, 270.0, 286.0)
        assertEquals(emptyList<SeparatedBreak>(), away(ends, pictures("P".repeat(50) + "A".repeat(23) + "P".repeat(77))))
        assertEquals(listOf(blacks(250, 270, 216)), away(ends, pictures("P".repeat(50) + "A".repeat(24) + "P".repeat(76))))
        val spread = listOf(216.0, 380.0, 540.0, 700.0)
        assertEquals(emptyList<SeparatedBreak>(), away(spread, pictures("P".repeat(50) + "A".repeat(302) + "P".repeat(50))))
        assertEquals(listOf(blacks(380, 540, 216)), away(spread, pictures("P".repeat(50) + "A".repeat(301) + "P".repeat(50))))
    }

    @Test
    fun `not with more than 180 s between two blacks`() {
        val longer = pictures("P".repeat(50) + "A".repeat(100) + "P".repeat(50))
        assertEquals(emptyList<SeparatedBreak>(), away(listOf(216.0, 230.0, 420.0, 440.0), longer))
        assertEquals(listOf(blacks(230, 410, 216)), away(listOf(216.0, 230.0, 410.0, 440.0), longer))
    }

    @Test
    fun `two pictures in a row with the logo or not read do not end the stretch, three do`() {
        assertEquals(listOf(blacks(250, 300, 216)), away(four, pictures("P".repeat(50) + "A".repeat(20) + "LL" + "A".repeat(20) + "P".repeat(58))))
        assertEquals(listOf(blacks(250, 300, 216)), away(four, pictures("P".repeat(50) + "A".repeat(20) + "LU" + "A".repeat(20) + "P".repeat(58))))
        assertEquals(emptyList<SeparatedBreak>(), away(four, pictures("P".repeat(50) + "A".repeat(20) + "LLL" + "A".repeat(20) + "P".repeat(57))))
        assertEquals(emptyList<SeparatedBreak>(), away(four, pictures("P".repeat(50) + "A".repeat(20) + "UUU" + "A".repeat(20) + "P".repeat(57))))
    }

    @Test
    fun `not a stretch that begins the pictures read or follows one not read`() {
        // The playback started in it: how long the logo was away before is not known.
        assertEquals(emptyList<SeparatedBreak>(), away(four, pictures("A".repeat(100) + "P".repeat(50))))
        assertEquals(emptyList<SeparatedBreak>(), away(four, pictures("P".repeat(49) + "U" + "A".repeat(50) + "P".repeat(50))))
        // After the first picture read, with the logo.
        assertEquals(listOf(blacks(250, 300, 216)), away(four, pictures("P" + "A".repeat(99) + "P".repeat(50))))
    }

    @Test
    fun `its blacks are those after the picture before it to 20 s past it, each once`() {
        assertEquals(listOf(blacks(250, 300, 198)), away(listOf(196.0, 198.0, 250.0, 300.0, 416.0, 417.0), plain))
        // One found in two renditions.
        assertEquals(emptyList<SeparatedBreak>(), away(listOf(216.0, 216.1, 250.0, 300.0), plain))
        assertEquals(listOf(blacks(250, 300, 216)), away(listOf(216.0, 216.1, 250.0, 300.0, 350.0), plain))
    }

    @Test
    fun `none over a break the blacks make alone, and placed as one`() {
        val ends = listOf(216.0, 232.0, 300.0, 368.0, 380.0)
        assertEquals(emptyList<SeparatedBreak>(), away(ends, plain, listOf(blacks(232, 368, 216))))
        val found = away(ends, plain, listOf(blacks(500, 560, 480)))
        assertEquals(listOf(blacks(232, 368, 216)), found)
        assertEquals(232_000L..388_000L, live(found.single(), plain)?.placed)
    }
}
