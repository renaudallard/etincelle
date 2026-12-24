// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacedBreaksTest {
    // Pictures 4 s apart from 0: P the programme, A an advert, L an advert with a brand in the logo's
    // corner, D a dark picture of the programme, F one where its logo is faint, H one where it has
    // more than half of it but less than the programme's, U a picture not read; with a show's own
    // logo learnt beside the channel's, S its programme, B its programme without the banner the
    // channel's was learnt with, N another programme without it, Q one whose corner scores half of
    // it, E one of B's where it scores less, and A without it. As the cast receiver's own tests have
    // them.
    private fun pictures(text: String) = text.mapIndexed { i, c ->
        when (c) {
            'P' -> Picture(i * 4_000L, 1.0, null, false)
            'A' -> Picture(i * 4_000L, 0.05, if (text.any { it in "SBNQE" }) 0.05 else null, true)
            'L' -> Picture(i * 4_000L, 0.9, null, false)
            'D' -> Picture(i * 4_000L, 0.3, null, false)
            'F' -> Picture(i * 4_000L, 0.45, null, true)
            'H' -> Picture(i * 4_000L, 0.6, null, false)
            'T' -> Picture(i * 4_000L, 0.24, null, true)
            'V' -> Picture(i * 4_000L, 0.17, null, true)
            'W' -> Picture(i * 4_000L, 0.06, null, true)
            'M' -> Picture(i * 4_000L, 0.05, null, true, mark = true)
            'S' -> Picture(i * 4_000L, 1.0, 1.0, false)
            'B' -> Picture(i * 4_000L, 0.2, 1.0, true)
            'N' -> Picture(i * 4_000L, 1.0, 0.1, false)
            'Q' -> Picture(i * 4_000L, 1.0, 0.5, false)
            'E' -> Picture(i * 4_000L, 0.2, 0.45, true)
            else -> Picture(i * 4_000L, null, null, false)
        }
    }

    private fun blacks(second: Long, last: Long, first: Long) = SeparatedBreak(second * 1000..last * 1000, first * 1000)

    private fun placed(s: SeparatedBreak, pictures: List<Picture>, strong: Boolean = true, guesses: List<Guess> = emptyList(), place: Boolean = true) =
        PlacedBreaks.counted(listOf(s), guesses, pictures, 4_000L, channel = true, strong, place).map { it.placed ?: it.range }

    private fun live(s: SeparatedBreak, pictures: List<Picture>, channel: Boolean = true) = PlacedBreaks.live(s, pictures, 4_000L, channel)

    private val plain = pictures("P".repeat(50) + "A".repeat(50) + "P".repeat(50))

    // [base], [plain] unless said, with the pictures at [at] of the kind [c] (see pictures).
    private fun put(c: Char, vararg at: Int, base: List<Picture> = plain) = base.mapIndexed { i, p -> if (i in at) pictures(c.toString())[0].copy(atMs = p.atMs) else p }

    // [base], [plain] unless said, with the pictures at [at] screens, as learnt from the breaks before.
    private fun screens(vararg at: Int, base: List<Picture> = plain) = base.mapIndexed { i, p -> if (i in at) p.copy(screen = true) else p }

    // As [plain], the logo leaving at 180 s.
    private val early = pictures("P".repeat(45) + "A".repeat(55) + "P".repeat(50))

    @Test
    fun `a break is placed from where the programme stops to where it comes back`() {
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 216), plain))
    }

    @Test
    fun `a recording's break begins where neither logo is left up to its first black`() {
        // The channel takes the banner beside its logo off 48 s before the adverts, and the show's
        // logo stays on up to them.
        val banner = pictures("S".repeat(38) + "B".repeat(12) + "A".repeat(50) + "S".repeat(50))
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 216), banner))
        // Nor in its last picture, the show's logo going but still seen in it.
        assertEquals(listOf(204_000L..396_000L), placed(blacks(232, 368, 216), banner.map { if (it.atMs == 200_000L) it.copy(show = 0.42) else it }))
        // A brand in the logo's corner before the first black, or up to it: after it, and at the black,
        // or at the second where no advert's slot follows that one.
        assertEquals(listOf(208_000L..396_000L), placed(blacks(232, 368, 216), put('L', 51)))
        assertEquals(listOf(218_000L..396_000L), placed(blacks(234, 368, 218), put('L', 54)))
        assertEquals(listOf(232_000L..396_000L), placed(blacks(232, 368, 218), put('L', 54)))
        // At that one too where one follows the first.
        assertEquals(listOf(232_000L..396_000L), placed(blacks(232, 368, 218), put('L', 54, 55)))
        // Past one right after the second, but not one further on.
        assertEquals(listOf(240_000L..396_000L), placed(blacks(232, 368, 218), put('L', 54, 58, 59)))
        assertEquals(listOf(232_000L..396_000L), placed(blacks(232, 368, 218), put('L', 54, 59)))
        // With one there not read, nothing tells where the programme stops: at the second black.
        assertEquals(listOf(232_000L..396_000L), placed(blacks(232, 368, 216), put('U', 51)))
        // The first black in the programme: where that stops if an advert's slot follows the black by
        // chance, else at the second, as what is without a logo before it can be its end credits.
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 191), plain))
        assertEquals(listOf(232_000L..396_000L), placed(blacks(232, 368, 190), plain))
        // Past the last picture with a logo too where it is dark about that black.
        assertEquals(listOf(208_000L..396_000L), placed(blacks(232, 368, 191), pictures("S".repeat(49) + "D" + "SS" + "A".repeat(48) + "S".repeat(50))))
        assertEquals(listOf(228_000L..396_000L), placed(blacks(232, 368, 196), pictures("S".repeat(45) + "DDDDD" + "SSS" + "BBBB" + "A".repeat(43) + "S".repeat(50))))
        // So too where the show's alone goes on after it, the banner off, or at the second where no
        // advert's slot follows the first; and past a brand in the logo's corner, which reads the same.
        val again = pictures("S".repeat(38) + "B".repeat(11) + "DD" + "B".repeat(6) + "A".repeat(43) + "S".repeat(50))
        assertEquals(listOf(228_000L..396_000L), placed(blacks(233, 368, 202), again))
        assertEquals(listOf(240_000L..396_000L), placed(blacks(240, 368, 202), again))
        // On for one picture and faintly, too.
        assertEquals(listOf(208_000L..396_000L), placed(blacks(233, 368, 202), pictures("S".repeat(38) + "B".repeat(11) + "DDE" + "A".repeat(48) + "S".repeat(50))))
        assertEquals(listOf(224_000L..396_000L), placed(blacks(234, 368, 218), put('L', 55)))
        // One of the logos still on after it, the other gone 40 s before: past the last picture with it,
        // after its second black too, with one between not read, and where that last one has it faintly.
        for (one in listOf("N", "B")) {
            val stays = pictures("S".repeat(40) + one.repeat(17) + "A".repeat(50) + "S".repeat(50))
            val faint = stays.map { if (it.atMs == 224_000L) it.copy(logo = 0.42, show = 0.1, gone = true) else it }
            for (read in listOf(stays, put('U', 51, base = stays), put('U', 54, base = stays), faint)) {
                for (second in listOf(212L, 228L)) assertEquals(listOf(228_000L..424_000L), placed(blacks(second, 400, 200), read))
            }
        }
        // The show's on over all of it: no break.
        assertEquals(emptyList<LongRange>(), placed(blacks(232, 340, 216), pictures("S".repeat(50) + "B".repeat(50) + "S".repeat(50))))
    }

    @Test
    fun `a recording's break begins at its first black where no logo was on just before`() {
        // The logo last seen at 196 s, and on in four of six pictures up to 204 s: 90 s before the
        // first black at the most, or a programme without it may lie between them.
        fun from(first: Long, pictures: List<Picture> = plain) = placed(blacks(first + 16, 372, first), pictures).single().first
        assertEquals(200_000L, from(294))
        assertEquals(295_000L, from(295))
        // Where no advert's slot follows that black, it can be a fade in one: at the second.
        assertEquals(listOf(330_000L..396_000L), placed(blacks(330, 372, 295), plain))
        // Nor where the slot from it to where the adverts begin has another black in it, by chance.
        val ends = listOf(295_000L, 308_000L, 325_500L, 341_000L, 361_500L, 377_000L, 392_500L, 413_000L)
        val long = pictures("P".repeat(50) + "A".repeat(70) + "P".repeat(50))
        assertEquals(listOf(325_500L..476_000L), PlacedBreaks.counted(Separators.found(ends), emptyList(), long, 4_000L, channel = true, strong = true, place = true).map { it.placed })
        // On for four pictures nearer to it, but not for three, as in an advert's corner.
        fun corner(n: Int) = pictures("P".repeat(50) + "A".repeat(25) + "L".repeat(n) + "A".repeat(25 - n) + "P".repeat(50))
        assertEquals(316_000L, from(330, corner(4)))
        assertEquals(330_000L, from(330, corner(3)))
        // Nor for four that have less than half of it.
        assertEquals(330_000L, from(330, corner(4).map { if (it.logo == 0.9) it.copy(logo = 0.45, gone = true) else it }))
        // The show's logo counts alone, the channel's gone with its banner two minutes before.
        assertEquals(200_000L, from(216, pictures("S".repeat(20) + "B".repeat(30) + "A".repeat(50) + "S".repeat(50))))
        // Two breaks in one stretch without it, a short programme between them: the second begins at
        // its own first black, and the first, whose logo is back long after it, ends with its own.
        val stretch = pictures("P".repeat(250) + "A".repeat(175) + "P".repeat(100))
        val two = PlacedBreaks.counted(listOf(blacks(1041, 1180, 1020), blacks(1461, 1620, 1440)), emptyList(), stretch, 4_000L, channel = true, strong = true, place = true)
        assertEquals(listOf(1_000_000L..1_180_000L, 1_440_000L..1_696_000L), two.map { it.placed })
        assertEquals(listOf(1_696_000L, null), two.map { it.asked })
    }

    @Test
    fun `the skip of a recording's break is offered from where the channel's logo goes for good`() {
        // Where it is offered from, when sooner than it begins, and where it begins. The logo goes at 200 s.
        fun offered(s: SeparatedBreak, pictures: List<Picture>, strong: Boolean = true, channel: Boolean = true) =
            PlacedBreaks.counted(listOf(s), emptyList(), pictures, 4_000L, channel, strong, place = true).single().let { it.offered to it.placed?.first }
        // A brand in the logo's corner holds the break back to its first black, not the button.
        assertEquals(200_000L to 218_000L, offered(blacks(234, 368, 218), put('L', 54)))
        // Nor does a trailer that reads as the show's logo for 32 s, but what does for longer is the show.
        fun lit(n: Int) = offered(blacks(300, 400, 284), pictures("S".repeat(50) + "A".repeat(12) + "B".repeat(n) + "A".repeat(48 - n) + "S".repeat(50)))
        assertEquals(200_000L to 284_000L, lit(9))
        assertEquals(null to 288_000L, lit(10))
        // A logo back faintly on two pictures in a row, the second 12 s on at the most: from after
        // them. So on the one after the programme's last. Not on one, nor on two apart, nor later.
        fun back(vararg at: Int) = offered(blacks(238, 368, 222), put('L', 55, base = put('F', *at)))
        assertEquals(204_000L to 222_000L, back(50))
        assertEquals(212_000L to 222_000L, back(51, 52))
        assertEquals(216_000L to 222_000L, back(52, 53))
        assertEquals(200_000L to 222_000L, back(52))
        assertEquals(200_000L to 222_000L, back(51, 53))
        assertEquals(200_000L to 222_000L, back(53, 54))
        // The break begins there itself: no sooner. By a logo learnt faintly, it begins at its second black.
        assertEquals(null to 200_000L, offered(blacks(232, 368, 216), plain))
        assertEquals(200_000L to 234_000L, offered(blacks(234, 368, 218), put('L', 54), strong = false))
        // Six minutes before the first black at the most: a programme without a logo may lie between.
        // By a show's own logo, a minute and a half: it can go well before the adverts.
        fun away(first: Long, strong: Boolean = true, channel: Boolean = true) =
            offered(blacks(first + 16, 700, first), pictures("P".repeat(50) + "A".repeat(140) + "P".repeat(50)), strong, channel)
        assertEquals(200_000L to 560_000L, away(560))
        assertEquals(null to 561_000L, away(561))
        assertEquals(200_000L to 576_000L, away(560, strong = false))
        assertEquals(null to 577_000L, away(561, strong = false))
        assertEquals(200_000L to 306_000L, away(290, strong = false, channel = false))
        assertEquals(null to 307_000L, away(291, strong = false, channel = false))
        // A brand in the corner past the first black holds nothing back, for as long as it may be on.
        assertEquals(200_000L to 222_000L, offered(blacks(222, 368, 202), put('F', 51, 52)))
        assertEquals(200_000L to 262_000L, offered(blacks(262, 400, 222), put('F', *IntArray(10) { 54 + it })))
    }

    @Test
    fun `the skip of a recording's break is not offered from before another one`() {
        // Between two breaks, a programme with the channel's logo alone, but for a picture in eight.
        fun two(between: String, first: SeparatedBreak? = blacks(232, 360, 216), vararg guesses: LongRange): List<Pair<Long?, Long?>> {
            val read = pictures("S".repeat(50) + "A".repeat(45) + between + "A".repeat(4) + "L" + "A".repeat(40) + "S".repeat(50))
            val black = 380L + between.length * 4 + 18
            val separated = listOfNotNull(first, blacks(black + 16, black + 130, black))
            return PlacedBreaks.counted(separated, guesses.map { Guess(it) }, read, 4_000L, channel = true, strong = true, place = true).map { it.offered to it.placed?.first }
        }
        val dim = "NNNNNNNA".repeat(3)
        assertEquals(listOf(null to 200_000L, null to 494_000L), two(dim))
        // On all along, it tells where that programme stops.
        assertEquals(listOf(null to 200_000L, 476_000L to 494_000L), two("N".repeat(24)))
        // Nor from before one the logo or the captions alone tell: that is no other one where it goes
        // on past the first black.
        assertEquals(listOf(200_000L to 494_000L), two(dim, first = null))
        assertEquals(listOf(null to 494_000L), two(dim, first = null, 200_000L..380_000L))
        assertEquals(listOf(200_000L to 494_000L), two(dim, first = null, 200_000L..500_000L))
        // Nor from within that one, after a brand on for longer than 32 s in its adverts.
        val branded = pictures("P".repeat(50) + "A".repeat(30) + "F".repeat(10) + "A".repeat(110) + "P".repeat(50))
        assertEquals(listOf(null, null), PlacedBreaks.counted(listOf(blacks(232, 500, 216), blacks(637, 780, 621)), emptyList(), branded, 4_000L, channel = true, strong = true, place = true).map { it.offered })
        // Nor from after a brand in its last advert, up to a minute past the last but one of its blacks.
        fun late(last: Long): List<Long?> {
            val read = pictures("P".repeat(50) + "A".repeat(39) + "L".repeat(3) + "A".repeat(78) + "P".repeat(50))
            return PlacedBreaks.counted(listOf(blacks(232, last, 216), blacks(516, 660, 500)), emptyList(), read, 4_000L, channel = true, strong = true, place = true).map { it.offered }
        }
        assertEquals(listOf(null, null), late(308))
        assertEquals(listOf(null, 368_000L), late(307))
    }

    @Test
    fun `the skip of a recording's break is not offered from before a piece of the programme`() {
        fun offered(s: SeparatedBreak, text: String, vararg guesses: LongRange, own: Double = 1.0) =
            PlacedBreaks.counted(listOf(s), guesses.map { Guess(it) }, pictures(text).map { if (it.gone && it.show == 1.0) it.copy(show = own) else it }, 4_000L, channel = true, strong = true, place = true)
                .single().let { it.offered to it.placed?.first }
        // The last black of one break, at 378 s, joined to those of the next, and between the two a
        // programme with the channel's logo alone: longer than 32 s, not offered over it.
        fun joined(n: Int, vararg guesses: LongRange, logo: String = "N", own: Double = 1.0) =
            offered(blacks(440, 600, 378), "S".repeat(50) + "A".repeat(45) + logo.repeat(n) + "A".repeat(65 - n) + "S".repeat(50), *guesses, own = own)
        assertEquals(null to 440_000L, joined(10))
        assertEquals(200_000L to 440_000L, joined(9))
        // So with its own alone. Not where less than seven tenths of either is read, as over adverts.
        assertEquals(200_000L to 440_000L, joined(10, logo = "H"))
        assertEquals(null to 440_000L, joined(10, logo = "B", own = 0.7))
        assertEquals(200_000L to 440_000L, joined(10, logo = "B", own = 0.69))
        assertEquals(200_000L to 440_000L, joined(9, logo = "B"))
        // Nor over a shorter one, where the logo tells the break before it.
        assertEquals(null to 440_000L, joined(9, 200_000L..380_000L))
        // A fade 160 s before the end of a film with the channel's logo alone, or 44 s before the end
        // of a show that has its own alone by then.
        assertEquals(null to 620_000L, offered(blacks(620, 780, 440), "S".repeat(50) + "N".repeat(100) + "A".repeat(50) + "S".repeat(50)))
        assertEquals(null to 626_000L, offered(blacks(626, 780, 556), "S".repeat(138) + "B".repeat(12) + "A".repeat(50) + "S".repeat(50)))
        // Nor by one that begins past its blacks, a logo on faintly over them all.
        assertEquals(null to 400_000L, offered(blacks(238, 368, 222), "P".repeat(50) + "A".repeat(5) + "F".repeat(45) + "A".repeat(20) + "P".repeat(50)))
    }

    @Test
    fun `a recording's break after a film without the show's logo learnt begins at its blacks`() {
        // A show with both logos, then [film] with the channel's alone, lost over its last scene from
        // [film] pictures after 280 s: the adverts begin at the first black, 80 s later.
        fun from(film: Int): Long {
            val read = pictures("S".repeat(50) + "A".repeat(20) + "N".repeat(film) + "A".repeat(60) + "S".repeat(50))
            val black = 280L + film * 4 + 80
            return placed(blacks(black + 16, black + 120, black), read).single().first - black * 1000
        }
        assertEquals(0L, from(100))
        assertEquals(0L, from(10))
        // Not where the channel's was on for 32 s at the most since the show's went, as an advert's
        // corner can have it.
        assertEquals(-80_000L, from(9))
        // On up to them at 520 s, a fade of it before them, a dark picture after that one: at the
        // second black; past its end where an advert's slot follows the fade by chance.
        val on = pictures("S".repeat(50) + "A".repeat(20) + "N".repeat(60) + "A".repeat(60) + "S".repeat(50))
        assertEquals(540_500L, placed(SeparatedBreak(540_500L..663_500L, 485_000L), put('D', 124, base = on)).single().first)
        assertEquals(520_000L, placed(SeparatedBreak(540_500L..663_500L, 499_500L), on).single().first)
    }

    @Test
    fun `a recording's break that shows the logo for long before its second black is none`() {
        // Two adverts' slots between its first two blacks, the logo on [n] pictures between them, less
        // than over the programme.
        fun counted(n: Int) = placed(blacks(277, 372, 216), pictures("P".repeat(50) + "A".repeat(7) + "H".repeat(n) + "A".repeat(43 - n) + "P".repeat(50)))
        assertEquals(listOf(200_000L..396_000L), counted(9))
        assertEquals(emptyList<LongRange>(), counted(10))
    }

    @Test
    fun `nothing of a recording's break that a show's logo stays on over is sure`() {
        // Neither logo in [adverts] pictures from 200 s, but the show's in [piece], [before] pictures
        // into them.
        fun counted(before: Int, piece: String, adverts: Int = 50): Pair<LongRange?, Long?> {
            val read = pictures("S".repeat(50) + "A".repeat(before) + piece + "A".repeat(adverts - before - piece.length) + "S".repeat(50))
            return PlacedBreaks.counted(listOf(blacks(232, 340, 216)), emptyList(), read, 4_000L, channel = true, strong = true, place = true).single().let { it.placed to it.asked }
        }
        // After its blacks: for 32 s, as over an advert's legal notice, it is sure all the same, for
        // longer to its blacks' end only.
        assertEquals((200_000L..396_000L) to null, counted(36, "B".repeat(9)))
        assertEquals((200_000L..340_000L) to 396_000L, counted(36, "B".repeat(10)))
        // Between two of them, a picture not read there or not: none of it, offered only.
        assertEquals((200_000L..396_000L) to null, counted(15, "B".repeat(9)))
        assertEquals((200_000L..200_000L) to 396_000L, counted(15, "B".repeat(10)))
        assertEquals((200_000L..200_000L) to 396_000L, counted(15, "BBBBBUBBBB"))
        // On with half of it, but not with less, nor over a picture without it.
        assertEquals((200_000L..200_000L) to 396_000L, counted(15, "BBBBBQBBBB"))
        assertEquals((200_000L..396_000L) to null, counted(15, "BBBBBEBBBB"))
        assertEquals((200_000L..396_000L) to null, counted(15, "BBBBBABBBB"))
        // So too over the last of them, however short before it.
        for (before in listOf(28, 35)) assertEquals((200_000L..200_000L) to 396_000L, counted(before, "B".repeat(10)))
        // To its blacks' end where the whole would be longer than twenty minutes.
        assertEquals((200_000L..200_000L) to 1_400_000L, counted(15, "B".repeat(10), adverts = 301))
        assertEquals((200_000L..200_000L) to 340_000L, counted(15, "B".repeat(10), adverts = 302))
    }

    @Test
    fun `a recording's break is sure past its blacks by the channel's logo and not for long`() {
        fun counted(s: SeparatedBreak, pictures: List<Picture>, channel: Boolean = true, strong: Boolean = channel) =
            PlacedBreaks.counted(listOf(s), emptyList(), pictures, 4_000L, channel, strong, place = true).single().let { it.placed to it.asked }
        // Adverts from 200 s to the picture before the one at [until], the last of the blacks at 368 s.
        fun adverts(until: Int) = pictures("P".repeat(50) + "A".repeat(until - 50) + "P".repeat(50))
        val s = blacks(232, 368, 216)
        assertEquals((200_000L..396_000L) to null, counted(s, plain))
        // The programme back before the last of the blacks: no further by any logo.
        val early = pictures("P".repeat(50) + "A".repeat(39) + "P".repeat(61))
        assertEquals((200_000L..352_000L) to null, counted(s, early))
        assertEquals((232_000L..344_000L) to null, counted(s, early, channel = false))
        // By the channel's, for five minutes after its blacks, and offered past them for longer.
        assertEquals((200_000L..668_000L) to null, counted(s, adverts(168)))
        assertEquals((200_000L..368_000L) to 672_000L, counted(s, adverts(169)))
        assertEquals((232_000L..368_000L) to 672_000L, counted(s, adverts(171), strong = false))
        // Not once it would be longer than twenty minutes.
        assertEquals((200_000L..368_000L) to 1_400_000L, counted(s, adverts(351)))
        assertEquals((200_000L..368_000L) to null, counted(s, adverts(352)))
        // Nor where the logo is back within five minutes of them.
        assertEquals((200_000L..1_112_000L) to null, counted(blacks(232, 1_112, 216), adverts(352)))
        // Nor past the programme's return, its blacks running on into it.
        assertEquals((200_000L..1_404_000L) to null, counted(blacks(232, 1_420, 216), adverts(352)))
        // None where a show's logo stays on past its blacks, and the rest is longer than that.
        assertEquals(emptyList<LongRange>(), placed(s, pictures("S".repeat(50) + "E".repeat(45) + "A".repeat(305) + "S".repeat(50))))
        // Beginning only where a logo that stays on faintly over all its blacks is gone, whenever it is back.
        fun faint(n: Int) = counted(blacks(238, 368, 222), pictures("P".repeat(50) + "A".repeat(5) + "F".repeat(45) + "A".repeat(n) + "P".repeat(50)))
        assertEquals((400_000L..400_000L) to 476_000L, faint(20))
        assertEquals((400_000L..400_000L) to 716_000L, faint(80))
    }

    @Test
    fun `a show's own logo tells a recording's break past its blacks where that show was on before it`() {
        // [before], then 50 adverts unless said, the first black 16 s into them and the last but one
        // 168 s unless said, the pictures 4 s apart unless said: what is sure of the break and as far
        // as it is offered, from the adverts.
        fun counted(before: String, adverts: Int = 50, first: Long = 16, step: Long = 4): Pair<LongRange?, Long?> {
            val at = before.length * step
            val s = blacks(at + first + 16, at + first + 152, at + first)
            val read = pictures(before + "A".repeat(adverts) + "P".repeat(50)).map { it.copy(atMs = it.atMs / 4 * step) }
            val b = PlacedBreaks.counted(listOf(s), emptyList(), read, step * 1000, channel = false, strong = false, place = true).single()
            return b.placed?.let { it.first - at * 1000..it.last - at * 1000 } to b.asked?.let { it - at * 1000 }
        }
        // To 24 s before the last picture without it, 196 s, offered on to two pictures before that.
        assertEquals((32_000L..172_000L) to 188_000L, counted("P".repeat(100)))
        // On in 57 of the 75 pictures of the five minutes before it left, but not in one less, as
        // where another show was on: past its blacks, offered only.
        assertEquals((32_000L..172_000L) to 188_000L, counted("P".repeat(25) + "A".repeat(18) + "P".repeat(57)))
        assertEquals((32_000L..168_000L) to 188_000L, counted("P".repeat(25) + "A".repeat(19) + "P".repeat(56)))
        // With half of it, but not with less.
        assertEquals((32_000L..172_000L) to 188_000L, counted("P".repeat(25) + "A".repeat(18) + "H" + "P".repeat(56)))
        assertEquals((32_000L..168_000L) to 188_000L, counted("P".repeat(25) + "A".repeat(18) + "F" + "P".repeat(56)))
        // In 23 of the 30 where they are 10 s apart.
        assertEquals((32_000L..266_000L) to 270_000L, counted("P".repeat(10) + "A".repeat(7) + "P".repeat(23), adverts = 30, step = 10))
        assertEquals((32_000L..168_000L) to 270_000L, counted("P".repeat(10) + "A".repeat(8) + "P".repeat(22), adverts = 30, step = 10))
        // Nor where the recording began less than that before the break, or it was not read.
        assertEquals((32_000L..172_000L) to 188_000L, counted("P".repeat(57)))
        assertEquals((32_000L..168_000L) to 188_000L, counted("P".repeat(56)))
        assertEquals((32_000L..168_000L) to 188_000L, counted("P".repeat(25) + "U".repeat(19) + "P".repeat(56)))
        // No sooner than its blacks, nor past where it is offered.
        assertEquals((32_000L..168_000L) to 172_000L, counted("P".repeat(100), adverts = 46))
        assertEquals((32_000L..164_000L) to null, counted("P".repeat(100), adverts = 44))
        // Its first black five minutes after the logo left at the most.
        assertEquals((316_000L..472_000L) to 488_000L, counted("P".repeat(100), adverts = 125, first = 300))
        assertEquals((317_000L..453_000L) to 488_000L, counted("P".repeat(100), adverts = 125, first = 301))
        // The logo back five minutes after its blacks at the most.
        assertEquals((32_000L..452_000L) to 468_000L, counted("P".repeat(100), adverts = 120))
        assertEquals((32_000L..168_000L) to 472_000L, counted("P".repeat(100), adverts = 121))
        // Longer than twenty minutes to there: to the end of its blacks, sure or offered.
        assertEquals((32_000L..168_000L) to 1_232_000L, counted("P".repeat(100), adverts = 311))
        assertEquals((32_000L..168_000L) to null, counted("P".repeat(100), adverts = 312))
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
        assertEquals(216_000L..348_000L, live(blacks(232, 340, 216), opening)?.placed)
    }

    @Test
    fun `a faint logo over the programme's opening does not hold back its return`() {
        // Past the blacks, the logo scores under half its usual share for four pictures over a busy
        // opening, more than an advert does: the break ends before the opening.
        val opening = pictures("P".repeat(50) + "A".repeat(40) + "PP" + "FFFF" + "P".repeat(54))
        assertEquals(listOf(200_000L..356_000L), placed(blacks(232, 340, 216), opening))
        assertEquals(216_000L..348_000L, live(blacks(232, 340, 216), opening)?.placed)
    }

    @Test
    fun `three dark pictures of an opening do not hold back its return after the logo as through the programme`() {
        // Past the blacks, the logo is lost for three pictures of a busy opening after a picture
        // that has it as the programme does: the break ends before the opening.
        val opening = pictures("P".repeat(50) + "A".repeat(40) + "PFP" + "DDD" + "FF" + "P".repeat(52))
        assertEquals(listOf(200_000L..356_000L), placed(blacks(232, 340, 216), opening))
        assertEquals(216_000L..348_000L, live(blacks(232, 340, 216), opening)?.placed)
        // After one with only more than half of it they do, and four always do.
        val half = pictures("P".repeat(50) + "A".repeat(40) + "PFH" + "DDD" + "FF" + "P".repeat(52))
        assertEquals(listOf(200_000L..380_000L), placed(blacks(232, 340, 216), half))
        val four = pictures("P".repeat(50) + "A".repeat(40) + "PFP" + "DDDD" + "FF" + "P".repeat(51))
        assertEquals(listOf(200_000L..384_000L), placed(blacks(232, 340, 216), four))
    }

    @Test
    fun `a dark picture or two after two with a faint logo do not hold back the programme's return`() {
        // Past the blacks, the logo is faint for two pictures of an opening on a bright wall, then
        // lost for one or two: the break ends before the opening.
        fun bright(dark: String) = pictures("P".repeat(50) + "A".repeat(40) + dark + "P".repeat(60 - dark.length))

        // The same pictures and blacks, step s apart.
        fun ends(dark: String, step: Long = 4): List<LongRange> {
            val spaced = bright(dark).map { Picture(it.atMs / 4 * step, it.logo, it.show, it.gone) }
            val s = blacks(58 * step, 85 * step, 54 * step)
            return PlacedBreaks.counted(listOf(s), emptyList(), spaced, step * 1000, channel = true, strong = true, place = true).map { it.placed ?: it.range }
        }
        assertEquals(listOf(200_000L..356_000L), ends("FFD"))
        assertEquals(216_000L..348_000L, live(blacks(232, 340, 216), bright("FFD"))?.placed)
        assertEquals(listOf(200_000L..356_000L), ends("FFDD"))
        // Three do, and one after a single faint picture, or after a faint one then one without
        // the logo.
        assertEquals(listOf(200_000L..376_000L), ends("FFDDD"))
        assertEquals(listOf(200_000L..364_000L), ends("FD"))
        assertEquals(listOf(200_000L..368_000L), ends("FAD"))
        // In pictures further apart, only while the first faint one is within 16 s of where the
        // walk is; and three never, however close.
        assertEquals(listOf(250_000L..445_000L), ends("FFD", 5))
        assertEquals(listOf(250_000L..465_000L), ends("FFDD", 5))
        assertEquals(listOf(600_000L..1_104_000L), ends("FFD", 12))
        assertEquals(listOf(150_000L..282_000L), ends("FFDDD", 3))
        // A picture not read before the two faint ones, the blacks running on past them: the walk
        // stops against it and the break is not placed; where it is not reached, it is.
        assertEquals(emptyList<LongRange>(), placed(blacks(232, 380, 216), bright("UFFD")))
        assertEquals(listOf(200_000L..372_000L), placed(blacks(232, 380, 216), bright("UAFD")))
    }

    @Test
    fun `a still shot that touches the logo's return is where the programme begins`() {
        // Adverts from 200 s, then what tail holds, then the programme with its logo.
        fun to(adverts: Int, tail: String) = placed(blacks(232, 368, 216), pictures("P".repeat(50) + "A".repeat(adverts) + tail + "P".repeat(50))).single().last
        // A presenter's introduction in a studio, the logo drawn otherwise: five pictures from
        // 380 s that read the same 0.24 of it, one that reads less, the logo back at 404 s. The
        // break ends on the picture before the first of the five, and live two pictures sooner.
        assertEquals(376_000L, to(45, "TTTTTV"))
        assertEquals(216_000L..368_000L, live(blacks(232, 368, 216), pictures("P".repeat(50) + "A".repeat(45) + "TTTTTV" + "P".repeat(50)))?.placed)
        // Four in a row are one, three are not; nor are four that read otherwise from one to the
        // next, or with too little of the logo to tell (adverts read 0.05 here).
        assertEquals(380_000L, to(46, "TTTT"))
        assertEquals(396_000L, to(47, "TTT"))
        assertEquals(396_000L, to(46, "TVTV"))
        assertEquals(396_000L, to(45, "VWWWW"))
        // With three other pictures before the logo's return it still touches it, with four it is
        // an advert's.
        assertEquals(364_000L, to(42, "TTTTTAAA"))
        assertEquals(396_000L, to(41, "TTTTTAAAA"))
        // One that goes back to the picture after the second black is not seen from its start: none.
        assertEquals(listOf(200_000L..252_000L), placed(blacks(232, 240, 216), pictures("P".repeat(50) + "A".repeat(9) + "TTTTT" + "P".repeat(50))))
        // The walk goes on from the still shot: a piece with the logo before it is the programme's
        // too, and the break ends before that piece, not in it. Without the still shot the logo on
        // for 40 s in the break makes it none.
        val piece = "P".repeat(50) + "A".repeat(35) + "P".repeat(11)
        assertEquals(216_000L..328_000L, live(blacks(232, 376, 216), pictures(piece + "TTTT" + "P".repeat(50)))?.placed)
        assertNull(live(blacks(232, 376, 216), pictures(piece + "AAAA" + "P".repeat(50))))
        // A picture not read before the still shot, or between it and the logo's return, tells
        // nothing, as without one: the first is placed by the logo's return, the second is not.
        val run = blacks(232, 468, 216)
        assertEquals(216_000L..352_000L, live(run, pictures("P".repeat(50) + "A".repeat(36) + "U" + "TTTT" + "P".repeat(59)))?.placed)
        assertSame(run, live(run, pictures("P".repeat(50) + "A".repeat(40) + "TTTT" + "U" + "P".repeat(55))))
        // Nor does one not read before a piece with the logo that the walk reaches from the still
        // shot: the break ends where it did without that shot, before the logo's return.
        assertEquals(216_000L..348_000L, live(blacks(232, 372, 216), pictures("P".repeat(50) + "A".repeat(30) + "U" + "P".repeat(5) + "TTTT" + "P".repeat(50)))?.placed)
        // More than fifteen pictures that read the same are no shot of a programme's opening.
        assertEquals(396_000L, to(34, "T".repeat(16)))
        assertEquals(336_000L, to(35, "T".repeat(15)))
        // Nor are pictures further apart than a live channel's, as a recording's can be.
        val apart = pictures("P".repeat(50) + "A".repeat(46) + "TTTT" + "P".repeat(50)).map { it.copy(atMs = it.atMs * 2) }
        assertEquals(792_000L, PlacedBreaks.placed(SeparatedBreak(464_000L..736_000L, 432_000L), apart).toMs)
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
        assertEquals(listOf(blacks(232, 368, 216)), PlacedBreaks.counted(listOf(blacks(232, 368, 216)), guess, null, 4_000L, channel = true, strong = true, place = true))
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
        assertEquals(216_000L..388_000L, live(blacks(232, 368, 216), next)?.placed)
        assertEquals(listOf(200_000L..396_000L), placed(blacks(232, 368, 216), next))
    }

    @Test
    fun `a live break by the blacks ends where its pictures show the programme back`() {
        // Blacks that run on into the programme end the break where it is back.
        val kept = pictures("P".repeat(50) + "A".repeat(36) + "P".repeat(64))
        assertEquals(216_000L..332_000L, live(blacks(232, 468, 216), kept)?.placed)
        // Two pictures before it is back, whatever the logo's strength: a programme can begin before it shows.
        assertEquals(216_000L..388_000L, live(blacks(232, 368, 216), plain)?.placed)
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
    fun `where the logo is read back late, a live break is placed surely only to the last advert's end its blacks tell`() {
        // Gulli, 10 December 2026: the pictures had the programme back 20 s after it began, its
        // logo not read over a cartoon's opening. Here adverts to 396 s by the pictures, the
        // landing at 388 s, and blacks each an advert's slot after the one before, the last of
        // them, the break's own last, at 380 s.
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        fun late(ends: List<Long>, s: SeparatedBreak = shown, placing: Boolean = true) = PlacedBreaks.live(s, plain, 4_000L, channel = true, placing = placing, ends = ends, late = true)
        // Placed surely to there, offered and asked as far as the landing.
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(cut))
        // Elsewhere, to where the pictures have the programme back.
        assertEquals(shown.copy(placed = 216_000L..388_000L), PlacedBreaks.live(shown, plain, 4_000L, channel = true, ends = cut))
        // A black 12.5 s after the one before it ends no advert, as one of the programme's opening
        // would fall: to the one before it.
        assertEquals(shown.copy(placed = 216_000L..364_500L, asked = 388_000L), late(cut.dropLast(1) + 377_000L))
        // One past the landing is not looked at, an advert's slot after the last as it may be.
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(cut + 395_500L))
        // Found in two renditions, a black counts once: the last is an advert's slot after the
        // one before it, not 15.4 s after that one found again.
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(cut + 364_600L))
        // One past the break's own last is not looked at either, two adverts' slots after it and
        // before the landing as it may be: with the programme back without its logo, a black of
        // it or of the adverts that follow it.
        val far = pictures("P".repeat(50) + "A".repeat(70) + "P".repeat(30))
        assertEquals(shown.copy(placed = 216_000L..468_000L), PlacedBreaks.live(shown, far, 4_000L, channel = true, ends = cut + 441_000L))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 468_000L), PlacedBreaks.live(shown, far, 4_000L, channel = true, ends = cut + 441_000L, late = true))
        // No black ends an advert, each 17.5 s after the one before: placed as by a logo learnt
        // faintly, not surely, with no chain to be sure of.
        val odd = listOf(214_000L, 231_500L, 249_000L, 266_500L, 284_000L, 301_500L, 319_000L, 336_500L, 354_000L)
        val uneven = SeparatedBreak(231_500L..336_500L, 214_000L)
        assertEquals(uneven.copy(placed = 231_500L..388_000L, weak = true), late(odd, uneven))
        // By a logo learnt faintly, as on any channel.
        assertEquals(shown.copy(placed = 231_500L..388_000L, weak = true, sure = listOf(231_500L..364_500L)), late(cut, placing = false))
        // The programme not back in the pictures read yet: the chains of what aired so far, as elsewhere.
        val going = pictures("P".repeat(50) + "A".repeat(100))
        assertEquals(shown.copy(sure = listOf(231_500L..364_500L)), PlacedBreaks.live(shown, going, 4_000L, channel = true, ends = cut, late = true))
    }

    @Test
    fun `on Gulli on 10 December 2026, the break that landed in a cartoon's opening ends at its last advert's black`() {
        // The pictures from 09:22:28, one every 4 s, read again with the logo learnt where a
        // Chromecast had learnt it that morning: the share of the logo on each, starred where the
        // rule has it away. Trailers, then the adverts to 09:25:36 (188 s), a jingle, and from
        // 09:25:40 (192 s) a cartoon's opening, its logo not read before 09:26:00 (212 s).
        val read = "0.00* 0.09* 0.02* 0.24* 0.25* 0.05* 0.09* 0.07* 0.21* 0.30* 0.04* 0.05* 0.10* 0.51* " +
            "0.88* 0.05* 0.10* 0.03* 0.38* 0.91* 0.23* 0.34* 0.17* 0.74* 0.09* 0.18* 0.39* 0.17* " +
            "0.19* 0.16* 0.09* 0.06* 0.29* 0.04* 0.31* 0.07* 0.43* 0.03* 0.31* 0.00* 0.06* 0.07* " +
            "0.07* 0.30* 0.02* 0.26* 0.21* 0.18* 0.30* 0.57* 0.30* 0.32* 0.31* 0.93* 0.30 0.90 " +
            "0.85 0.94 0.78 0.51 0.59 0.43* 0.29* 0.30* 0.29* 0.50* 0.51* 0.55* 0.32 0.29* 0.55* " +
            "0.28 0.55"
        val seen = read.split(' ').mapIndexed { i, v -> Picture(i * 4_000L, v.trimEnd('*').toDouble(), null, v.endsWith('*')) }
        // Its blacks, from 09:23:31.04 to 09:25:23.92, each an advert's slot after the one before.
        val ends = listOf(63_040L, 83_520L, 99_000L, 119_480L, 139_960L, 160_440L, 175_920L)
        val found = SeparatedBreak(83_520L..160_440L, 63_040L)
        // By its pictures it ended at 09:25:48 (200 s), 8 s into the opening, as it was skipped;
        // it begins 10 s after the picture with the logo before its first black, in the trailers.
        assertEquals(66_000L..200_000L, PlacedBreaks.live(found, seen, 4_000L, channel = true, ends = ends)?.placed)
        // By its last black, 16 s before the opening: the last advert and the jingle are left,
        // offered as far as that landing.
        assertEquals(found.copy(placed = 66_000L..175_920L, asked = 200_000L), PlacedBreaks.live(found, seen, 4_000L, channel = true, ends = ends, late = true))
    }

    @Test
    fun `on M6 on 10 December 2026, the break that landed in the weather forecast ends at its last advert's black`() {
        // The pictures from 19:39:44, one every 4 s, as a Chromecast read them that evening: the
        // ninths of the logo's share on each, whether the rule had it away under it. Adverts, a
        // jingle and trailers, and on the picture of 19:44:12 (268 s) and after, the forecast,
        // which airs without the logo: a label of its maps is taken for it from 312 s.
        val share = "04015361100000040020335510000566604554400000000200001310002520121650310003143199899999999"
        val there = "L............................LLLLLLLLLL.......................................LLLLLLLLLLL"
        val seen = share.mapIndexed { i, v -> Picture(i * 4_000L, (v - '0') / 9.0, null, there[i] == '.') }
        // Its blacks, from 19:41:10.20 to 19:43:22.56: all but the second one or two adverts'
        // slots after the one before.
        val ends = listOf(86_200L, 105_680L, 141_640L, 182_600L, 203_080L, 218_560L)
        val found = SeparatedBreak(105_680L..203_080L, 86_200L)
        // By its pictures it ends in the forecast: at 300 s by these shares, at 19:44:32 (288 s)
        // by the finer ones it was skipped by. It begins at its first black, the second 19.48 s
        // after it, a slot and 4 s as a card and an advert make (see carded): adverts of Google and
        // Président there.
        assertEquals(86_200L..300_000L, PlacedBreaks.live(found, seen, 4_000L, channel = true, ends = ends)?.placed)
        // By its last black, 50 s before the forecast's first picture: the last advert, the
        // jingle and the trailers are left, offered as far as that landing.
        assertEquals(found.copy(placed = 86_200L..218_560L, asked = 300_000L), PlacedBreaks.live(found, seen, 4_000L, channel = true, ends = ends, late = true))
    }

    @Test
    fun `a live break begins at its first black where the logo is away about it and up to its second`() {
        // An advert of 15 s and its black between the first two blacks, after 16 s of another:
        // the break begins with it.
        val found = SeparatedBreak(232_000L..368_000L, 216_500L)
        assertEquals(216_500L..388_000L, live(found, plain)?.placed)
        // So it does with two adverts there, the black between them not found, or one of 5 s; not
        // where the two blacks are no advert's length apart, as about the end of a programme, nor
        // by a logo learnt faintly, away over some of the programme too.
        assertEquals(232_000L..388_000L, PlacedBreaks.live(found, plain, 4_000L, channel = true, placing = false)?.placed)
        assertEquals(211_000L..388_000L, live(found.copy(firstMs = 211_000L), plain)?.placed)
        // The logo left 26.5 s before that first black: the break begins after it (see the test below).
        assertEquals(222_000L..388_000L, live(found.copy(firstMs = 226_500L), plain)?.placed)
        for (first in listOf(216_300L, 216_600L, 222_000L, 230_000L)) assertEquals("$first", 232_000L..388_000L, live(found.copy(firstMs = first), plain)?.placed)
        // A picture between them with the logo, FAINT of it or more, after the programme: the mark
        // of an advertiser in its corner, the break begins at its first black still; not with one
        // not read, nor one darker than the logo but not without it.
        for (c in "PHF") assertEquals("$c", 216_500L..388_000L, live(found, put(c, 56))?.placed)
        for (c in "DU") assertEquals("$c", 232_000L..388_000L, live(found, put(c, 56))?.placed)
        for (c in "TVW") assertEquals("$c", 216_500L..388_000L, live(found, put(c, 56))?.placed)
        // Not where half of the pictures from the programme to the second black have it, or more:
        // the end credits of a cartoon have the channel's logo all through.
        assertEquals(216_500L..388_000L, live(found, put('P', 55, 56, 57))?.placed)
        assertEquals(232_000L..388_000L, live(found, put('P', 55, 56, 57, 58))?.placed)
        // A show's own logo there, as the corner of an advert can score, changes nothing.
        assertEquals(216_500L..388_000L, live(found, plain.map { if (it.atMs == 224_000L) it.copy(show = 0.9) else it })?.placed)
        // A picture shows what is on up to 10 s after its time: those with the logo up to the first
        // black, the programme, may show what follows it, and the break begins 10 s after the last
        // of them, before the second black or not at all; one 10 s before or earlier shows what came
        // before. One after a picture without the logo is an advertiser's mark.
        assertEquals(218_000L..388_000L, live(found, put('P', 52))?.placed)
        assertEquals(222_000L..388_000L, live(found, put('P', 52, 53))?.placed)
        assertEquals(232_000L..388_000L, live(found, put('P', 52, 53, 54, 55, 56))?.placed)
        assertEquals(216_500L..388_000L, live(found, put('P', 54))?.placed)
        // The programme leading, then an advertiser's mark; half of those after the programme with
        // the logo is too many; a dark picture of the programme is the programme still; one past the
        // first black too, the break beginning 10 s after it.
        assertEquals(218_000L..388_000L, live(found, put('P', 52, 55))?.placed)
        assertEquals(218_000L..388_000L, live(found, put('P', 52, 55, 56))?.placed)
        assertEquals(232_000L..388_000L, live(found, put('P', 52, 55, 56, 57))?.placed)
        assertEquals(218_000L..388_000L, live(found, put('D', 52))?.placed)
        assertEquals(230_000L..388_000L, live(found, put('P', 52, 53, 54, 55))?.placed)
        assertEquals(216_500L..388_000L, live(found, put('P', 58))?.placed)
        assertEquals(216_500L..388_000L, live(found, put('P', 51))?.placed)
        assertEquals(218_000L..388_000L, live(SeparatedBreak(233_500L..368_000L, 218_000L), put('P', 52))?.placed)
        // Not with one of them missing, wherever the blacks lie against the pictures, nor with
        // those before the first black, or all of them, not there.
        assertEquals(232_000L..388_000L, live(found, plain.filter { it.atMs != 224_000L })?.placed)
        assertEquals(226_500L..388_000L, live(found.copy(firstMs = 226_500L), plain.filter { it.atMs != 216_000L })?.placed)
        assertEquals(232_000L..388_000L, live(found.copy(firstMs = 226_500L), plain.filter { it.atMs != 220_000L })?.placed)
        assertEquals(232_000L..388_000L, live(found, plain.filter { it.atMs != 232_000L })?.placed)
        assertEquals(232_000L..388_000L, live(found, plain.filter { it.atMs !in 208_000L..212_000L })?.placed)
        assertEquals(232_000L..388_000L, live(found, plain.filter { it.atMs >= 240_000L })?.placed)
        // Nor where the break begins past its second black, one lying between its first and
        // where it begins: no advert follows its first then (see Separators.found).
        assertEquals(216_500L..388_000L, PlacedBreaks.live(found, plain, 4_000L, true, ends = listOf(216_500L, 232_000L, 368_000L))?.placed)
        assertEquals(232_000L..388_000L, PlacedBreaks.live(found, plain, 4_000L, true, ends = listOf(216_500L, 221_000L, 232_000L, 368_000L))?.placed)
        // A recording's break, by a logo learnt faintly, begins at its second black, as before.
        assertEquals(listOf(232_000L..388_000L), placed(found, plain, strong = false))
    }

    @Test
    fun `a live break begins after the logo left where it left just before the first black`() {
        // The logo leaves at 200 s, the first black comes 36.5 s later, an advert's slot before the
        // second: the break begins three pictures after the logo left, and 10 s more, as a picture
        // shows what is on up to that long after its time.
        val found = SeparatedBreak(252_000L..368_000L, 236_500L)
        assertEquals(222_000L..388_000L, live(found, plain)?.placed)
        // A picture with the logo between two without it ends the walk back, as an advertiser's in
        // the corner: where the logo left is then among the adverts, and tells nothing.
        assertEquals(236_500L..388_000L, live(found, put('L', 54))?.placed)
        // A dark picture of the programme just before, read without it, is where it left: the break
        // begins 4 s sooner, the margin after it still the same.
        assertEquals(218_000L..388_000L, live(found, put('D', 49))?.placed)
        // Left more than 45 s before it: the end credits and trailers may lie between, as between
        // two programmes, and the break begins at its first black.
        assertEquals(248_500L..388_000L, live(SeparatedBreak(264_000L..368_000L, 248_500L), plain)?.placed)
        // The logo seen on fewer than four of the six pictures before where it left, or one of them
        // or of those after it not read: where it left tells nothing.
        assertEquals(236_500L..388_000L, live(found, put('D', 45, 46, 47))?.placed)
        assertEquals(222_000L..388_000L, live(found, put('D', 45, 47))?.placed)
        // Faint pictures of the programme just before, the logo on screen, are not where it left;
        // three of them leave too few of the six before with it.
        assertEquals(222_000L..388_000L, live(found, put('F', 48, 49))?.placed)
        assertEquals(236_500L..388_000L, live(found, put('F', 47, 48, 49))?.placed)
        assertEquals(236_500L..388_000L, live(found, put('U', 46))?.placed)
        assertEquals(236_500L..388_000L, live(found, plain.filter { it.atMs != 212_000L })?.placed)
        // Nor where no advert's slot follows the first black, nor by a logo learnt faintly.
        assertEquals(252_000L..388_000L, live(SeparatedBreak(252_000L..368_000L, 240_000L), plain)?.placed)
        assertEquals(252_000L..388_000L, PlacedBreaks.live(found, plain, 4_000L, channel = true, placing = false)?.placed)
        // Never later than its first black: the logo left 16.5 s before it.
        assertEquals(216_500L..388_000L, live(SeparatedBreak(232_000L..368_000L, 216_500L), plain)?.placed)
        // Read with a show's logo beside it, as over a bright last scene that hides the channel's: at
        // its first black where the show's is still on just before it, or after that one left. A corner
        // that has too little of the show's changes nothing.
        fun show(on: IntRange, much: Double = 0.9) = plain.mapIndexed { i, p -> p.copy(show = if (i < 50 || i in on) much else 0.05) }
        assertEquals(236_500L..388_000L, live(found, show(50..58))?.placed)
        assertEquals(230_000L..388_000L, live(found, show(50..51))?.placed)
        assertEquals(236_500L..388_000L, live(found, show(50..58, 0.4))?.placed)
        assertEquals(222_000L..388_000L, live(found, show(50..58, 0.39))?.placed)
        // Still on after it, that black is the programme's: at its second, and nothing of the break
        // is sure where it is on past that one too.
        assertEquals(252_000L..388_000L, live(found, show(50..60))?.placed)
        assertEquals(found.copy(placed = 252_000L..388_000L, weak = true), live(found, show(50..63)))
        // Dim on one or two pictures in a row, as on some of a programme's, it is still on where the
        // break would begin, but not after three; past the second black, only where none is.
        fun dim(on: IntRange, vararg at: Int) = show(on).mapIndexed { i, p -> if (i in at) p.copy(show = 0.3) else p }
        assertEquals(252_000L..388_000L, live(found, dim(50..60, 52, 53, 57))?.placed)
        assertEquals(236_500L..388_000L, live(found, dim(50..60, 52, 53, 54))?.placed)
        assertEquals(found.copy(placed = 252_000L..388_000L), live(found, dim(50..63, 56)))
        // Nor from its first where the show's logo only comes on after that one, for 36 s: a piece of
        // the programme lies between the two.
        val late = SeparatedBreak(252_000L..368_000L, 211_000L)
        assertEquals(211_000L..388_000L, live(late, dim(53..61, 57))?.placed)
        assertEquals(252_000L..388_000L, live(late, dim(53..62, 57))?.placed)
    }

    @Test
    fun `a card of the channel's and an advert from the first black are as an advert's slot`() {
        // Gulli on 20 December 2026: a film fades to black, then its PUB card and an advert, 21.48 s
        // to the next black; 22.48 s on other days. A slot and 1 to 4 s, a card lasting whole seconds.
        for (gap in listOf(21_480L, 22_480L, 23_480L, 24_480L, 19_480L, 29_480L, 34_480L, 6_480L)) assertTrue("$gap", PlacedBreaks.carded(gap))
        // As far off as a slot may be, 90 ms short to 50 ms long, and no further.
        assertTrue(PlacedBreaks.carded(21_410L))
        assertFalse(PlacedBreaks.carded(21_409L))
        assertTrue(PlacedBreaks.carded(21_550L))
        assertFalse(PlacedBreaks.carded(21_551L))
        // Not a gap off a whole second, nor a card alone, nor more than a card and an advert, nor
        // the end credits of a programme between two blacks 2 s apart.
        for (gap in listOf(21_200L, 4_480L, 35_480L, 2_000L)) assertFalse("$gap", PlacedBreaks.carded(gap))
        // Nor a slot and a second and a half, no slot either: a card lasts whole seconds.
        assertFalse(PlacedBreaks.slot(21_980L))
        assertFalse(PlacedBreaks.carded(21_980L))
        // A live break so begins at its first black, the pictures from 10 s before it to its second
        // without the logo; not where half of them have it, as the end credits of a cartoon do, nor
        // with a black between, nor with a gap off a whole second.
        val card = SeparatedBreak(232_000L..368_000L, 210_520L)
        assertEquals(210_520L..388_000L, live(card, plain)?.placed)
        assertEquals(232_000L..388_000L, live(card, put('P', 52, 53, 54, 55, 56))?.placed)
        assertEquals(232_000L..388_000L, PlacedBreaks.live(card, plain, 4_000L, true, ends = listOf(210_520L, 221_000L, 232_000L, 368_000L))?.placed)
        assertEquals(232_000L..388_000L, live(card.copy(firstMs = 210_800L), plain)?.placed)
        // Never before that black: neither where the logo left, 30.5 s before it here, nor a screen
        // of the channel's before it, as end credits without the logo can lie there; with an
        // advert's slot from it, both begin it sooner (see the tests above and below).
        assertEquals(230_500L..388_000L, live(SeparatedBreak(252_980L..368_000L, 230_500L), plain)?.placed)
        assertEquals(209_020L..388_000L, live(SeparatedBreak(231_500L..368_000L, 209_020L), screens(45, 46, 47, base = early))?.placed)
    }

    @Test
    fun `a live break begins and ends by the channel's screens learnt`() {
        // As on Gulli, its logo read back late: the logo leaves at 200 s, the first black at 216 s,
        // the last at 380 s starts the last advert, the programme back at 400 s.
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        fun late(pictures: List<Picture>) = PlacedBreaks.live(shown, pictures, 4_000L, channel = true, ends = cut, late = true)
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(plain))
        // Begun 10 s after the picture after the first screen before its first black, as that
        // screen can be the last of a programme's credits.
        assertEquals(shown.copy(placed = 214_000L..380_000L, asked = 388_000L), late(screens(50)))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(screens(52)))
        // Nor on a card the next picture repeats, as credits held: from the last of it only.
        val held = screens(50, 51, 52)
        assertEquals(shown.copy(placed = 214_000L..380_000L, asked = 388_000L), late(held))
        val still = held.mapIndexed { i, p -> if (i in 50..51) p.copy(still = true) else p }
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(still))
        // From the last picture of the card: here the logo left at 180 s.
        val card = screens(45, 46, 47, base = early)
        assertEquals(shown.copy(placed = 194_000L..380_000L, asked = 388_000L), late(card))
        assertEquals(shown.copy(placed = 198_000L..380_000L, asked = 388_000L), late(card.mapIndexed { i, p -> if (i == 45) p.copy(still = true) else p }))
        // Past one picture with the logo between the screen and the first black, as an advert's
        // read like it: not two, nor two in a row, nor one not read.
        assertEquals(shown.copy(placed = 194_000L..380_000L, asked = 388_000L), late(put('H', 49, base = card)))
        assertEquals(shown.copy(placed = 194_000L..380_000L, asked = 388_000L), late(put('L', 52, base = card)))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(put('H', 49, 51, base = card)))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(put('H', 48, 49, base = card)))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(put('U', 49, base = card)))
        // Nor one more than a picture's step from the one before it.
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(put('H', 49, base = card).filter { it.atMs != 192_000L }))
        // Where that picture follows the screen, the start 10 s after it, as after any.
        assertEquals(shown.copy(placed = 202_000L..380_000L, asked = 388_000L), late(put('H', 48, base = screens(47, base = early))))
        // A card held later on does not hold back the first screen.
        assertEquals(shown.copy(placed = 214_000L..380_000L, asked = 388_000L), late(still.mapIndexed { i, p -> if (i == 50) p.copy(still = false) else p }))
        // Also where a picture between its first two blacks has the logo, an advertiser's; without
        // the screens, at the first black then (see marked).
        val branded = put('L', 56, base = screens(50))
        assertEquals(shown.copy(placed = 214_000L..380_000L, asked = 388_000L), late(branded))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(branded.map { it.copy(screen = false) }))
        // Nor one a show's logo is still on after.
        fun shows(on: IntRange) = screens(50).mapIndexed { i, p -> p.copy(show = if (i < 50 || i in on) 1.0 else 0.05) }
        assertEquals(shown.copy(placed = 214_000L..380_000L, asked = 388_000L), late(shows(50..53)))
        assertEquals(shown.copy(placed = 231_500L..380_000L, asked = 388_000L), late(shows(50..54)))
        // A screen in the programme before, the logo on, tells nothing.
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(screens(45)))
        // Ended 1 s after the picture before the last screen after its last black, as that one can
        // be the first of a programme's opening: past the last advert, past the landing.
        assertEquals(shown.copy(placed = 216_000L..385_000L, asked = 388_000L), late(screens(97)))
        assertEquals(shown.copy(placed = 216_000L..393_000L), late(screens(97, 99)))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(screens(93)))
        // Not on an opening's card held, the picture before alike to it: from the first of it only.
        val opening = screens(97, 98, 99).mapIndexed { i, p -> if (i in 97..98) p.copy(still = true) else p }
        assertEquals(shown.copy(placed = 216_000L..393_000L), late(screens(97, 98, 99)))
        assertEquals(shown.copy(placed = 216_000L..385_000L, asked = 388_000L), late(opening))
        // Nor past a still shot of the programme before its logo is back, which the screens of the
        // breaks before can have learnt where they end the same way.
        val intro = pictures("P".repeat(50) + "A".repeat(45) + "TTTTT" + "P".repeat(50))
        assertNotNull(late(intro))
        assertEquals(late(intro), late(screens(96, 97, 98, 99, base = intro)))
        assertEquals(
            PlacedBreaks.live(shown, intro, 4_000L, channel = true, ends = cut),
            PlacedBreaks.live(shown, screens(96, 97, 98, 99, base = intro), 4_000L, channel = true, ends = cut),
        )
        // Not past a picture with the logo, nor one not read, between the black and the screen.
        val broken = put('L', 95, base = screens(99))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(broken))
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 388_000L), late(screens(99).filter { it.atMs != 384_000L }))
        // Elsewhere, past where the logo is back too.
        assertEquals(shown.copy(placed = 216_000L..393_000L), PlacedBreaks.live(shown, screens(99), 4_000L, channel = true, ends = cut))
        assertEquals(shown.copy(placed = 216_000L..388_000L), PlacedBreaks.live(shown, screens(93), 4_000L, channel = true, ends = cut))
    }

    @Test
    fun `a live break is learnt by the pictures without the logo about its blacks, once those after are over`() {
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        val before = (200_000L..216_000L step 4_000L).toList()
        assertEquals(before + (372_000L..396_000L step 4_000L), PlacedBreaks.screens(shown, plain, 4_000L, cut))
        // Not before a first black it does not begin at, as that can be a fade of the programme's.
        assertEquals((372_000L..396_000L step 4_000L).toList(), PlacedBreaks.screens(shown.copy(placed = 252_000L..388_000L), plain, 4_000L, cut))
        for (from in listOf(216_000L, 231_500L)) assertEquals(before + (372_000L..396_000L step 4_000L), PlacedBreaks.screens(shown.copy(placed = from..388_000L), plain, 4_000L, cut))
        // Past one picture with the logo before its first black, that one not learnt.
        val stray = put('H', 49, base = early)
        assertEquals((180_000L..216_000L step 4_000L).filter { it != 196_000L } + (372_000L..396_000L step 4_000L), PlacedBreaks.screens(shown, stray, 4_000L, cut))
        // None with a show's logo on them, the channel's lost: those are that show's.
        fun show(on: IntRange) = plain.mapIndexed { i, p -> p.copy(show = if (i !in 50 until 100 || i in on) 1.0 else 0.05) }
        assertEquals((372_000L..396_000L step 4_000L).toList(), PlacedBreaks.screens(shown, show(50..54), 4_000L, cut))
        assertEquals(listOf(212_000L, 216_000L) + (372_000L..396_000L step 4_000L), PlacedBreaks.screens(shown, show(50..52), 4_000L, cut))
        assertEquals((200_000L..216_000L step 4_000L) + (372_000L..396_000L step 4_000L).filter { it != 376_000L }, PlacedBreaks.screens(shown, show(94..94), 4_000L, cut))
        // The programme not back yet in the pictures read: not yet.
        assertNull(PlacedBreaks.screens(shown, pictures("P".repeat(50) + "A".repeat(50)), 4_000L, cut))
        // Two minutes after its last black at the most, once the programme is back.
        val long = pictures("P".repeat(50) + "A".repeat(100) + "P".repeat(10))
        assertEquals(before + (372_000L..508_000L step 4_000L), PlacedBreaks.screens(shown, long, 4_000L, cut))
        assertNull(PlacedBreaks.screens(shown, pictures("P".repeat(50) + "A".repeat(100)), 4_000L, cut))
        // Without a black after its range, from the last of it.
        assertEquals(before + (356_000L..396_000L step 4_000L), PlacedBreaks.screens(shown, plain, 4_000L, cut.dropLast(1)))
        // Not over a still shot of the programme before its logo is back.
        val intro = pictures("P".repeat(50) + "A".repeat(45) + "TTTTT" + "P".repeat(50))
        assertEquals(before + listOf(372_000L, 376_000L), PlacedBreaks.screens(shown, intro, 4_000L, cut))
    }

    @Test
    fun `a live break by the blacks is placed, left as it is until its pictures tell, or none`() {
        assertEquals(216_000L..388_000L, live(blacks(232, 368, 216), plain)?.placed)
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
        assertEquals(listOf(first, second), PlacedBreaks.counted(listOf(first, second), guesses, null, 4_000L, channel = true, strong = true, place = false))
        // Blacks in a programme, where the logo is on, make no break; nor do they across its return.
        val programme = SeparatedBreak(2_000_000L..2_200_000L, 1_980_000L)
        val across = SeparatedBreak(3_600_000L..3_800_000L, 3_580_000L)
        assertEquals(listOf(first), PlacedBreaks.counted(listOf(first, programme, across), guesses, null, 4_000L, channel = true, strong = true, place = false))
        assertEquals(emptyList<SeparatedBreak>(), PlacedBreaks.counted(listOf(first), emptyList(), null, 4_000L, channel = true, strong = true, place = false))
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
    fun `adverts with a brand in the logo's corner are told from a piece of the programme by the blacks`() {
        // Adverts with a brand in the logo's corner for 40 s, from 256 to 296 s, in a break by the blacks
        // from 215.5 to 364 s: advertisers' marks where the blacks about them are those of adverts,
        // each a multiple of 5 s plus the black after the one before, and more adverts follow for a
        // minute, the logo away and two blacks or more in them.
        val marked = pictures("P".repeat(50) + "A".repeat(14) + "L".repeat(11) + "A".repeat(18) + "P".repeat(57))
        val cut = listOf(200_000L, 215_500L, 236_000L, 256_500L, 277_000L, 307_500L, 328_000L, 343_500L, 364_000L)
        val branded = SeparatedBreak(215_500L..364_000L, 200_000L)
        fun live(pictures: List<Picture>, ends: List<Long>, s: SeparatedBreak = branded) = PlacedBreaks.live(s, pictures, 4_000L, channel = true, ends = ends)
        // No break without its blacks told, nor in a recording, where none was checked.
        assertNull(PlacedBreaks.live(branded, marked, 4_000L, channel = true))
        assertEquals(emptyList<SeparatedBreak>(), PlacedBreaks.counted(listOf(branded), emptyList(), marked, 4_000L, channel = true, strong = true, place = true))
        // Advertisers' marks by them: placed, from 10 s after the last picture of the programme.
        assertEquals(206_000L..360_000L, live(marked, cut)?.placed)
        // A black not found between two adverts leaves their two slots in one, 41 s here before the
        // brand's own; but with none within what the run shows, a piece between two slots could be
        // the programme's.
        assertEquals(206_000L..360_000L, live(marked, cut - 256_500L)?.placed)
        assertNull(live(marked, cut - 277_000L))
        // Their pictures, of 256 to 296 s, show what is on 1 to 10 s later: from 266 to 297 s however
        // late. A black at 265 s, or at 297.5 s, may be the brand's own first or last, not one within;
        // one at 266.5 s, or at 296.5 s, is within it however late.
        assertNull(live(marked, listOf(200_000L, 215_500L, 244_500L, 265_000L, 306_000L, 326_500L, 347_000L), SeparatedBreak(215_500L..347_000L, 200_000L)))
        assertNull(live(marked, listOf(200_000L, 215_500L, 236_000L, 256_500L, 297_500L, 318_000L, 338_500L, 359_000L), SeparatedBreak(215_500L..359_000L, 200_000L)))
        assertEquals(206_000L..360_000L, live(marked, listOf(200_000L, 215_500L, 246_000L, 266_500L, 307_500L, 328_000L, 348_500L), SeparatedBreak(215_500L..348_500L, 200_000L))?.placed)
        assertEquals(206_000L..360_000L, live(marked, listOf(200_000L, 215_500L, 236_000L, 255_500L, 296_500L, 317_000L, 337_500L, 358_000L), SeparatedBreak(215_500L..358_000L, 200_000L))?.placed)
        // Nor are the blacks about them fewer: a black at 257.5 s, 1.5 s after their first picture,
        // may come after what it shows begins, and the one before it, 21.5 s sooner, is no advert's;
        // one at 305.5 s, 9.5 s after their last, may come before what that shows, and the next,
        // 24 s later, is no advert's.
        assertNull(live(marked, listOf(200_000L, 215_500L, 236_000L, 257_500L, 278_000L, 308_500L, 329_000L, 349_500L), SeparatedBreak(215_500L..349_500L, 200_000L)))
        assertNull(live(marked, listOf(198_000L, 213_500L, 234_000L, 254_500L, 275_000L, 305_500L, 329_500L, 350_000L), SeparatedBreak(213_500L..350_000L, 198_000L)))
        // The gaps measured on air: 15.48, 30.48 and 40.96 s.
        assertEquals(206_000L..360_000L, live(marked, listOf(200_000L, 215_500L, 236_000L, 256_480L, 271_960L, 302_440L, 343_400L, 358_880L), SeparatedBreak(215_500L..358_880L, 200_000L))?.placed)
        // How far from a slot a gap may be, the blacks from 277 s on moved together so that one gap
        // only changes: one advert's is 60 ms short to 20 ms long, as on air, not 100 ms short or
        // 60 ms long; two adverts', with the black at 256.5 s not found, 80 ms short to 40 ms long,
        // not 120 ms short or 80 ms long.
        fun moved(list: List<Long>, by: Long) = list.map { if (it >= 277_000L) it + by else it }
        assertEquals(206_000L..360_000L, live(marked, moved(cut, -60))?.placed)
        assertEquals(206_000L..360_000L, live(marked, moved(cut, 20))?.placed)
        assertNull(live(marked, moved(cut, -100)))
        assertNull(live(marked, moved(cut, 60)))
        assertEquals(206_000L..360_000L, live(marked, moved(cut - 256_500L, -80))?.placed)
        assertEquals(206_000L..360_000L, live(marked, moved(cut - 256_500L, 40))?.placed)
        assertNull(live(marked, moved(cut - 256_500L, -120)))
        assertNull(live(marked, moved(cut - 256_500L, 80)))
        // To the second: a black 1 s after their first picture is the one before what they show,
        // where the one before it, 22 s sooner, is no advert's; one 10 s after their last is not yet
        // the one after, and the next, 22 s later, is no advert's; one 10 s after their first, or
        // 1 s after their last, is not within them; and of those that follow, one 10 s after the
        // first picture without the logo does not count, one 1 s after the last of the break's, at
        // 360 s, does.
        assertEquals(
            206_000L..360_000L,
            live(marked, listOf(200_000L, 215_500L, 235_000L, 257_000L, 277_500L, 308_000L, 328_500L, 344_000L, 364_500L), SeparatedBreak(215_500L..364_500L, 200_000L))?.placed,
        )
        assertNull(live(marked, listOf(200_000L, 214_000L, 234_500L, 255_000L, 275_500L, 306_000L, 328_000L, 343_500L, 364_000L), SeparatedBreak(214_000L..364_000L, 200_000L)))
        assertNull(live(marked, listOf(200_000L, 215_500L, 245_500L, 266_000L, 307_000L, 327_500L, 348_000L), SeparatedBreak(215_500L..348_000L, 200_000L)))
        assertNull(live(marked, listOf(200_000L, 215_000L, 235_500L, 256_000L, 297_000L, 317_500L, 338_000L, 358_500L), SeparatedBreak(215_000L..358_500L, 200_000L)))
        assertNull(live(marked, listOf(200_000L, 215_500L, 228_500L, 249_000L, 279_500L, 310_000L, 330_500L), SeparatedBreak(215_500L..330_500L, 200_000L)))
        assertEquals(
            206_000L..360_000L,
            live(marked, listOf(200_000L, 215_500L, 236_000L, 256_500L, 277_000L, 307_500L, 328_000L, 361_000L), SeparatedBreak(215_500L..361_000L, 200_000L))?.placed,
        )
        // Two adverts last 10 s at the least and 60 s at the most: 6 s is not two of none, nor 66 s two.
        assertNull(live(marked, listOf(200_000L, 215_500L, 236_000L, 256_500L, 277_000L, 283_000L, 303_500L, 324_000L, 344_500L), SeparatedBreak(215_500L..344_500L, 200_000L)))
        assertNull(live(marked, listOf(195_500L, 211_000L, 277_000L, 307_500L, 328_000L, 343_500L, 364_000L), SeparatedBreak(211_000L..364_000L, 195_500L)))
        assertEquals(206_000L..360_000L, live(marked, listOf(200_500L, 216_000L, 277_000L, 307_500L, 328_000L, 343_500L, 364_000L), SeparatedBreak(216_000L..364_000L, 200_500L))?.placed)
        // A fade or a held picture of the programme falls anywhere: 13.5 and 37.5 s from its
        // neighbours, or 43.5 s between two, is no advert's slot, nor is one of 35.5 s, longer than 32 s.
        assertNull(live(marked, cut - 277_000L + 270_000L))
        assertNull(live(marked, cut - listOf(277_000L, 307_500L) + 300_000L))
        assertNull(live(marked, cut - listOf(277_000L, 307_500L) + 292_000L))
        // Nor with no black before them, or after.
        assertNull(live(marked, cut.filter { it > 260_000L }))
        assertNull(live(marked, cut.filter { it < 300_000L }))
        // Nor with one black only in what follows, however many renditions found it: a black counts once.
        assertNull(live(marked, cut - 343_500L))
        assertNull(live(marked, cut - 343_500L + listOf(328_100L, 328_150L)))
        assertEquals(206_000L..360_000L, live(marked, cut + listOf(256_600L, 277_100L, 328_100L))?.placed)
        // Nor are those of the run's own counted for them: the pictures without the logo, from 300 s,
        // show what is on from 310 s at the latest, and blacks at 297.5 and 303 s may come before.
        assertNull(live(marked, listOf(200_000L, 215_500L, 236_000L, 256_500L, 277_000L, 297_500L, 303_000L, 364_000L), SeparatedBreak(215_500L..303_000L, 200_000L)))
        // Nor with the logo away 56 s after them, where 60 s do.
        val shorter = SeparatedBreak(215_500L..343_500L, 200_000L)
        assertNull(live(pictures("P".repeat(50) + "A".repeat(14) + "L".repeat(11) + "A".repeat(16) + "P".repeat(59)), cut - 364_000L, shorter))
        assertEquals(206_000L..356_000L, live(pictures("P".repeat(50) + "A".repeat(14) + "L".repeat(11) + "A".repeat(17) + "P".repeat(58)), cut - 364_000L, shorter)?.placed)
        // Nor past a picture not read after them: it may have the logo.
        assertNull(live(pictures("P".repeat(50) + "A".repeat(14) + "L".repeat(11) + "U" + "A".repeat(17) + "P".repeat(57)), cut))
        assertNull(live(pictures("P".repeat(50) + "A".repeat(14) + "L".repeat(11) + "A".repeat(8) + "U" + "A".repeat(9) + "P".repeat(57)), cut))
        // The programme still on 40 s past the second black, its end cut by blacks that fall anywhere,
        // the first 17.5 s before the second: not placed, with its blacks told or not (the logo is
        // not away within 24 s of that black, and they are not those of adverts from the first).
        val ending = pictures("P".repeat(65) + "A".repeat(27) + "P".repeat(58))
        val ended = SeparatedBreak(215_500L..364_000L, 198_000L)
        assertEquals(ended, live(ending, listOf(198_000L) + cut.drop(1), ended))
        assertEquals(ended, live(ending, emptyList(), ended))
        // What the blacks cannot tell: the same 40 s with the logo, cut by blacks that each fall an
        // advert's slot after the one before from the first, are taken for adverts with a brand.
        assertEquals(215_500L..356_000L, live(ending, cut)?.placed)
        // Nor the programme back with its logo from 320 s while the blacks run on into it, then five
        // pictures without it that the walk back does not go over: no more adverts follow it.
        val back = pictures("P".repeat(50) + "A".repeat(30) + "P".repeat(11) + "A".repeat(5) + "P".repeat(54))
        assertNull(live(back, cut + 384_500L, SeparatedBreak(215_500L..384_500L, 200_000L)))
    }

    @Test
    fun `in a live break read by a show's logo, the adverts its blacks alone tell are sure`() {
        // Read by a show's own logo, which may come back long after its programme does: the break
        // is not placed, but for the chains of its blacks, each an advert's slot after the one
        // before, three slots or more, from a chain's second black to its last: here one, from the
        // break's second black to its last, the black after that left out as the break's own is.
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        fun show(pictures: List<Picture>, ends: List<Long>, s: SeparatedBreak = shown) = PlacedBreaks.live(s, pictures, 4_000L, channel = false, placing = true, ends = ends)
        assertEquals(shown, PlacedBreaks.live(shown, plain, 4_000L, channel = false, placing = true))
        assertEquals(shown.copy(sure = listOf(231_500L..364_500L)), show(plain, cut))
        // By the channel's, placed to where the pictures have the programme back; by a show's
        // learnt faintly, the same chains but weak.
        assertEquals(shown.copy(placed = 216_000L..388_000L), PlacedBreaks.live(shown, plain, 4_000L, channel = true, ends = cut))
        assertEquals(shown.copy(sure = listOf(231_500L..364_500L), weak = true), PlacedBreaks.live(shown, plain, 4_000L, channel = false, placing = false, ends = cut))
        // By the channel's learnt faintly, placed but not surely, with those chains too.
        assertEquals(shown.copy(placed = 231_500L..388_000L, weak = true, sure = listOf(231_500L..364_500L)), PlacedBreaks.live(shown, plain, 4_000L, channel = true, placing = false, ends = cut))
        // Before the logo is back in the pictures read, by a show's or the channel's, the chains of
        // what aired of it so far, where every picture over them was read.
        val going = pictures("P".repeat(50) + "A".repeat(100))
        assertEquals(shown.copy(sure = listOf(231_500L..364_500L)), show(going, cut))
        assertEquals(shown.copy(sure = listOf(231_500L..364_500L)), PlacedBreaks.live(shown, going, 4_000L, channel = true, ends = cut))
        assertEquals(shown, show(pictures("P".repeat(50) + "A".repeat(30)), cut))
        assertEquals(shown, show(going.filter { it.atMs != 300_000L }, cut))
        // A gap that is no advert's slot, 53.5 s here, as a piece of another programme would leave,
        // parts two chains: what lies between them is not sure, and the second begins at its own
        // second black, its first being where that piece ends, or a fade in it.
        val later = pictures("P".repeat(50) + "A".repeat(60) + "P".repeat(40))
        val long = SeparatedBreak(231_500L..403_000L, 216_000L)
        val parted = listOf(216_000L, 231_500L, 252_000L, 272_500L, 326_000L, 341_500L, 362_000L, 382_500L, 403_000L, 418_500L)
        assertEquals(listOf(231_500L..272_500L, 341_500L..403_000L), show(later, parted, long)?.sure)
        // A chain of two slots only is none: with the blacks at 382.5 and 403 s away, the second is.
        assertEquals(listOf(231_500L..272_500L), show(later, parted - listOf(382_500L, 403_000L), long)?.sure)
        // The first black 17.5 s before the second is no advert's: the chain begins at the second,
        // and is sure from the third.
        val late = SeparatedBreak(231_500L..364_500L, 214_000L)
        assertEquals(listOf(252_000L..364_500L), show(plain, listOf(214_000L) + cut.drop(1), late)?.sure)
        // No later than the logo's landing: with the programme back by 380 s it is 368 s, and a
        // black at 368 s ends the chain, one at 383.5 s, the break's last, does not.
        val sooner = pictures("P".repeat(50) + "A".repeat(45) + "P".repeat(55))
        val upTo = SeparatedBreak(229_500L..383_500L, 214_000L)
        assertEquals(listOf(229_500L..368_000L), show(sooner, listOf(214_000L, 229_500L, 245_000L, 265_500L, 286_000L, 306_500L, 327_000L, 347_500L, 368_000L, 383_500L, 399_000L), upTo)?.sure)
        // Nor past the break's own last black: with the logo back later, the black after it, at
        // 380 s, an advert's slot later, may be the programme's.
        assertEquals(listOf(231_500L..364_500L), show(later, cut)?.sure)
        // None with its first black not among them.
        assertEquals(shown, show(plain, cut.drop(1)))
        // The show's logo on for 48 s in it, a black about them no advert's, is a piece of its
        // programme: the channel's drops the break, and by the show's only the chain after that
        // piece, which the logo is not shown in, is sure.
        val piece = pictures("P".repeat(50) + "A".repeat(10) + "P".repeat(13) + "A".repeat(27) + "P".repeat(50))
        val pieceCut = cut - 272_500L + 270_000L
        assertEquals(listOf(323_500L..364_500L), show(piece, pieceCut)?.sure)
        assertNull(PlacedBreaks.live(shown, piece, 4_000L, channel = true, ends = pieceCut))
        // No chain the logo runs into: on from 244 to 340 s, 16.5 s of it in that chain and the
        // rest within 32 s before it, it is the programme still, whatever the blacks.
        val into = pictures("P".repeat(50) + "A".repeat(11) + "P".repeat(25) + "A".repeat(14) + "P".repeat(50))
        assertEquals(shown, show(into, pieceCut))
        // Nor one with a picture not read in it: the logo may have been on there.
        assertEquals(shown, show(pictures("P".repeat(50) + "A".repeat(40) + "U" + "A".repeat(9) + "P".repeat(50)), pieceCut))
        assertEquals(listOf(323_500L..364_500L), show(pictures("P".repeat(50) + "A".repeat(30) + "U" + "A".repeat(19) + "P".repeat(50)), pieceCut)?.sure)
        // None where the pictures do not have the logo away soon enough, as for placing it: here
        // only 60 s after the second black, with no adverts to begin it by its blacks.
        val lateCut = listOf(214_000L, 231_500L, 252_000L, 280_000L, 330_000L, 345_500L, 366_000L, 386_500L, 407_000L, 422_500L)
        val lateAway = SeparatedBreak(231_500L..407_000L, 214_000L)
        assertEquals(lateAway, show(pictures("P".repeat(73) + "A".repeat(47) + "P".repeat(30)), lateCut, lateAway))
        // Another programme between the adverts and the show's return, 72 s that half pass for the
        // logo from 60 s after the break's last black, takes nothing from the chain before it: the
        // logo lands past it.
        val between = pictures("P".repeat(50) + "A".repeat(57) + "H".repeat(19) + "A".repeat(14) + "P".repeat(40))
        assertEquals(listOf(231_500L..364_500L), show(between, cut)?.sure)
        // Nor with the show's logo still on 40 s past its second black, the first black off the slots.
        val on = SeparatedBreak(231_500L..364_500L, 214_000L)
        assertEquals(on, show(pictures("P".repeat(68) + "A".repeat(32) + "P".repeat(50)), listOf(214_000L) + cut.drop(1), on))
        // But with the logo on 36 s past it and adverts' slots from its first black, as adverts
        // that begin it with a brand in the corner: its chain.
        val lead = pictures("P".repeat(50) + "A".repeat(4) + "L".repeat(9) + "A".repeat(37) + "P".repeat(50))
        val led = SeparatedBreak(215_500L..364_000L, 200_000L)
        assertEquals(listOf(215_500L..364_000L), show(lead, listOf(200_000L, 215_500L, 246_000L, 261_500L, 282_000L, 302_500L, 333_000L, 364_000L, 379_500L), led)?.sure)
    }

    @Test
    fun `past its last advert, a break goes on over the channel's own trailers that carry its mark`() {
        // Adverts to 380 s by the blacks, then the channel's card and its trailers, the pictures
        // of 400, 408 and 420 s with its mark on them, and the programme back at 440 s.
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        fun tail(after: String, back: Int = 40) = pictures("P".repeat(50) + "A".repeat(45) + after + "P".repeat(back))
        fun late(pictures: List<Picture>) = PlacedBreaks.live(shown, pictures, 4_000L, channel = true, ends = cut, late = true)
        val trailers = tail("AAAAAMAMAAMAAAA")
        assertEquals(shown.copy(placed = 216_000L..420_000L, asked = 428_000L), late(trailers))
        // Not where the logo is not read back late: to the landing, as without them.
        assertEquals(shown.copy(placed = 216_000L..428_000L), PlacedBreaks.live(shown, trailers, 4_000L, channel = true, ends = cut))
        // The first picture with the mark a minute after the advert's end is theirs, one 64 s
        // after is not: trailers that follow something else.
        assertEquals(440_000L, late(tail("A".repeat(15) + "M" + "A".repeat(14)))?.placed?.last)
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 488_000L), late(tail("A".repeat(16) + "MAM" + "A".repeat(11))))
        // Two pictures with it 16 s apart are one run, 20 s apart two: it ends at the first.
        assertEquals(416_000L, late(tail("AAAAAMAAAMAAAAA"))?.placed?.last)
        assertEquals(400_000L, late(tail("AAAAAMAAAAMAAAA"))?.placed?.last)
        // No further than the landing, 408 s with the programme back at 420 s.
        assertEquals(shown.copy(placed = 216_000L..408_000L), late(tail("AAAAAMAMAM")))
        // A picture with the mark before the advert's end, in the break, is not looked at.
        assertEquals(shown.copy(placed = 216_000L..380_000L, asked = 428_000L), late(pictures("P".repeat(50) + "A".repeat(40) + "MAMAA" + "A".repeat(15) + "P".repeat(40))))
        // One at the advert's end itself is not after it.
        assertEquals(380_000L, late(tail("M" + "A".repeat(14)))?.placed?.last)
        // So the one stretch of a break not placed, where what lies between its chains is
        // adverts too, and before the programme is back in the pictures read.
        fun whole(pictures: List<Picture>) = PlacedBreaks.live(shown, pictures, 4_000L, channel = false, placing = true, ends = cut, whole = true)?.sure
        assertEquals(listOf(231_500L..420_000L), whole(trailers))
        assertEquals(listOf(231_500L..364_500L), PlacedBreaks.live(shown, trailers, 4_000L, channel = false, placing = true, ends = cut)?.sure)
        assertEquals(listOf(231_500L..420_000L), whole(pictures("P".repeat(50) + "A".repeat(45) + "AAAAAMAMAAMAAAA")))
        // A picture not read among the trailers takes nothing from what is sure without them:
        // to the advert's end.
        assertEquals(listOf(231_500L..380_000L), whole(tail("AAAAAMUMAAMAAAA")))
    }

    @Test
    fun `the channel's own trailers that follow what aired before are told by its mark`() {
        // M6 on 11 December 2026, the break of 18:05, times from 18:00:00: its last advert ended
        // by its blacks at 575 s, an advert aired before from 614 to 706 s, sure to 702 s, and the
        // channel's trailers after it, the pictures of 704 to 720 s and of 728 and 732 s with its
        // mark on them; the programme was back at 767 s.
        val aired = listOf(614_000L..629_000L, 615_000L..695_000L, 649_000L..706_000L, 693_000L..705_000L)
        fun marked(vararg at: Int) = pictures("A".repeat(220)).map { it.copy(mark = (it.atMs / 1_000).toInt() in at) }
        val seen = marked(704, 708, 712, 716, 720, 728, 732)
        assertEquals(listOf(702_000L..732_000L), PlacedBreaks.airedTrailers(aired, seen))
        // None without what aired before, nor without the mark.
        assertEquals(emptyList<LongRange>(), PlacedBreaks.airedTrailers(emptyList(), seen))
        assertEquals(emptyList<LongRange>(), PlacedBreaks.airedTrailers(aired, marked()))
        // The first picture with the mark 18 s after the end is theirs, one 22 s after is not.
        assertEquals(listOf(702_000L..724_000L), PlacedBreaks.airedTrailers(aired, marked(720, 724)))
        assertEquals(emptyList<LongRange>(), PlacedBreaks.airedTrailers(aired, marked(724, 728)))
        // Two pictures with it 16 s apart are one run, 20 s apart two: it ends at the first.
        assertEquals(listOf(702_000L..720_000L), PlacedBreaks.airedTrailers(aired, marked(704, 720)))
        assertEquals(listOf(702_000L..704_000L), PlacedBreaks.airedTrailers(aired, marked(704, 724)))
        // Those in what aired before, a trailer seen again, are not after it.
        assertEquals(emptyList<LongRange>(), PlacedBreaks.airedTrailers(aired, marked(620, 640, 660, 680, 700)))
        // Nor after what is too short to be sure by itself, 9 s once 4 s in from each end.
        assertEquals(emptyList<LongRange>(), PlacedBreaks.airedTrailers(listOf(689_000L..706_000L), seen))
        // Each stretch has its own: a second one from 800 to 830 s, the mark at 836 s.
        assertEquals(
            listOf(702_000L..732_000L, 826_000L..836_000L),
            PlacedBreaks.airedTrailers(aired + listOf(800_000L..830_000L), marked(704, 708, 712, 716, 720, 728, 732, 836)),
        )
    }

    @Test
    fun `where what lies between its chains is adverts too, a live break not placed surely is sure in one stretch`() {
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        fun whole(pictures: List<Picture>, ends: List<Long>, s: SeparatedBreak = shown, channel: Boolean = false, placing: Boolean = true) =
            PlacedBreaks.live(s, pictures, 4_000L, channel, placing, ends, whole = true)
        // Read by a show's own logo, one chain: on to the break's own last black, an advert's slot
        // after the one before, as a break placed where the logo is read back late ends; so
        // before the logo is back in the pictures read, and by a logo learnt faintly.
        assertEquals(shown.copy(sure = listOf(231_500L..380_000L)), whole(plain, cut))
        assertEquals(shown.copy(sure = listOf(231_500L..380_000L)), whole(pictures("P".repeat(50) + "A".repeat(100)), cut))
        assertEquals(shown.copy(sure = listOf(231_500L..380_000L), weak = true), whole(plain, cut, placing = false))
        assertEquals(shown.copy(placed = 231_500L..388_000L, weak = true, sure = listOf(231_500L..380_000L)), whole(plain, cut, channel = true, placing = false))
        // Placed surely by the channel's, as without it.
        assertEquals(shown.copy(placed = 216_000L..388_000L), whole(plain, cut, channel = true))
        // Two chains 53.5 s apart, which is no advert's slot: across what lies between them.
        val later = pictures("P".repeat(50) + "A".repeat(60) + "P".repeat(40))
        val long = SeparatedBreak(231_500L..403_000L, 216_000L)
        val parted = listOf(216_000L, 231_500L, 252_000L, 272_500L, 326_000L, 341_500L, 362_000L, 382_500L, 403_000L, 418_500L)
        assertEquals(listOf(231_500L..418_500L), whole(later, parted, long)?.sure)
        // No later than the logo's landing, 368 s with the programme back by 380 s.
        val sooner = pictures("P".repeat(50) + "A".repeat(45) + "P".repeat(55))
        val upTo = SeparatedBreak(229_500L..383_500L, 214_000L)
        assertEquals(listOf(229_500L..368_000L), whole(sooner, listOf(214_000L, 229_500L, 245_000L, 265_500L, 286_000L, 306_500L, 327_000L, 347_500L, 368_000L, 383_500L, 399_000L), upTo)?.sure)
        // From where the break begins, before a chain that begins later in it: two blacks no
        // slot apart, 18 and 23 s, then the chain from 293 s.
        val pieceCut = cut - 272_500L + 270_000L
        assertEquals(listOf(323_500L..364_500L), PlacedBreaks.live(shown, plain, 4_000L, channel = false, placing = true, ends = pieceCut)?.sure)
        assertEquals(listOf(231_500L..380_000L), whole(plain, pieceCut)?.sure)
        // Its chains only where the logo is on for 48 s in the stretch, a piece of the programme,
        // or a picture in it was not read; and nothing without a chain.
        val piece = pictures("P".repeat(50) + "A".repeat(10) + "P".repeat(13) + "A".repeat(27) + "P".repeat(50))
        assertEquals(listOf(323_500L..364_500L), whole(piece, pieceCut)?.sure)
        assertEquals(listOf(323_500L..364_500L), whole(pictures("P".repeat(50) + "A".repeat(30) + "U" + "A".repeat(19) + "P".repeat(50)), pieceCut)?.sure)
        assertEquals(shown, whole(plain, cut.drop(1)))
        assertEquals(shown, whole(plain, cut.take(3) + 300_000L + cut.takeLast(3)))
    }

    @Test
    fun `a live break the channel's logo is seen long in only past its blacks is not placed, its chains sure`() {
        // A programme the logo is too faint on to land there, 72 s from 60 s after the break's last
        // black: the landing lies past it, the logo shown longer than a break's pictures can up to
        // there but not within the blacks, so the break is kept, not placed, with the chain of its
        // blacks, which answers for itself as by a show's logo.
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        fun channel(pictures: List<Picture>, ends: List<Long> = cut, placing: Boolean = true) = PlacedBreaks.live(shown, pictures, 4_000L, channel = true, placing = placing, ends = ends)
        val between = pictures("P".repeat(50) + "A".repeat(57) + "H".repeat(19) + "A".repeat(14) + "P".repeat(40))
        assertEquals(shown.copy(sure = listOf(231_500L..364_500L)), channel(between))
        // By a logo learnt faintly, weak; without its blacks told, the break alone.
        assertEquals(shown.copy(sure = listOf(231_500L..364_500L), weak = true), channel(between, placing = false))
        assertSame(shown, channel(between, ends = emptyList()))
        // That programme from 16 s before the last black: on too little within the blacks to be a
        // piece of programme there, but the chain runs into it, so none is sure.
        val into = pictures("P".repeat(50) + "A".repeat(37) + "H".repeat(19) + "A".repeat(34) + "P".repeat(40))
        assertSame(shown, channel(into))
        // The logo on that long within the blacks, a black about it no advert's, is a piece of the
        // programme they joined to the adverts: no break, wherever the landing.
        val piece = pictures("P".repeat(50) + "A".repeat(10) + "H".repeat(13) + "A".repeat(34) + "H".repeat(19) + "A".repeat(14) + "P".repeat(40))
        assertNull(channel(piece, cut - 272_500L + 270_000L))
    }

    @Test
    fun `adverts that begin a live break with a brand in the logo's corner are told by its blacks`() {
        // Adverts with a brand in the logo's corner from the second black, at 215.5 s, for 36 s: the
        // logo is away too late for the break to be placed, but for its blacks, each an advert's
        // slot after the one before from its first, at 200 s, to the first past the last picture
        // with the logo however late, at 261.5 s.
        val lead = pictures("P".repeat(50) + "A".repeat(4) + "L".repeat(9) + "A".repeat(37) + "P".repeat(50))
        val cut = listOf(200_000L, 215_500L, 246_000L, 261_500L, 282_000L, 302_500L, 333_000L, 364_000L)
        val led = SeparatedBreak(215_500L..364_000L, 200_000L)
        fun live(pictures: List<Picture>, ends: List<Long>, s: SeparatedBreak = led) = PlacedBreaks.live(s, pictures, 4_000L, channel = true, ends = ends)
        assertEquals(led, PlacedBreaks.live(led, lead, 4_000L, channel = true))
        assertEquals(206_000L..388_000L, live(lead, cut)?.placed)
        // Each found by three renditions too, the break's first as another of them found it.
        val thrice = cut.flatMap { listOf(it, it + 40, it + 80) }
        assertEquals(206_000L..388_000L, live(lead, thrice)?.placed)
        assertEquals(206_000L..388_000L, live(lead, thrice, SeparatedBreak(215_500L..364_000L, 200_080L))?.placed)
        // Not in a recording.
        assertEquals(emptyList<SeparatedBreak>(), PlacedBreaks.counted(listOf(led), emptyList(), lead, 4_000L, channel = true, strong = true, place = true))
        // Not where the logo is away from none of its own pictures, to its last black.
        val short = SeparatedBreak(215_500L..246_000L, 200_000L)
        assertEquals(short, live(lead, cut, short))
        // Not where a black from the first to the one past them is no advert's: 16.5 s before the
        // second, 29.5 s after it, or 17 s after the one that ends them.
        val early = SeparatedBreak(215_500L..364_000L, 199_000L)
        assertEquals(early, live(lead, listOf(199_000L) + cut.drop(1), early))
        assertEquals(led, live(lead, cut - 246_000L + 245_000L))
        assertEquals(led, live(lead, cut - 261_500L + 263_000L))
        // Three slots in a row at the least: with the black at 246 s not found, the two adverts
        // before 261.5 s are one gap, and two gaps are too few.
        assertEquals(led, live(lead, cut - 246_000L))
        // The programme back by the first picture after the second black's, the walk going over
        // three without the logo to there: nothing of the break is left to tell by.
        val back = pictures("P".repeat(50) + "A".repeat(4) + "L".repeat(7) + "AAA" + "P".repeat(86))
        val brief = SeparatedBreak(215_500L..256_000L, 200_000L)
        assertEquals(brief, live(back, listOf(200_000L, 215_500L, 246_000L, 256_000L), brief))
        // Nor with no black past them, or its first one not among them.
        assertEquals(led, live(lead, listOf(200_000L, 215_500L, 246_000L)))
        assertEquals(led, live(lead, cut.drop(1)))
        // A black 10 s after the last picture with the logo, at 248 s, is not yet the one past them,
        // and the next, 22 s later, is no advert's; one later is.
        val lead8 = pictures("P".repeat(50) + "A".repeat(5) + "L".repeat(8) + "A".repeat(37) + "P".repeat(50))
        val later = SeparatedBreak(217_000L..362_000L, 201_500L)
        assertEquals(later, live(lead8, listOf(201_500L, 217_000L, 237_500L, 258_000L, 280_000L, 300_500L, 331_000L, 362_000L), later))
        assertEquals(206_000L..388_000L, live(lead8, listOf(201_500L, 217_000L, 237_500L, 258_500L, 280_000L, 300_500L, 331_000L, 362_000L), later)?.placed)
        // The logo for 40 s from the second black, longer than a break may show it, and no adverts
        // told after it: not placed, and kept as it is, not dropped.
        val lead10 = pictures("P".repeat(50) + "A".repeat(4) + "L".repeat(10) + "A".repeat(36) + "P".repeat(50))
        assertEquals(led, live(lead10, listOf(200_000L, 215_500L, 246_000L, 276_500L)))
        assertEquals(206_000L..388_000L, live(lead, listOf(200_000L, 215_500L, 246_000L, 276_500L))?.placed)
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
    fun `a film back at the mark's end under a faint logo, its dialogue in the captions, leaves no tail`() {
        // The mark ends at 300 s. The film is back at once, its logo read faintly in every other
        // picture for a minute, clearly from 360 s: by the pictures alone the tail would land at
        // 328 s, 28 s into the film.
        val film = pictures("P".repeat(50) + "A".repeat(25) + "FA".repeat(7) + "F" + "P".repeat(50))
        assertEquals(328_000L, PlacedBreaks.tail(300_000L, film, true, null))
        // Its captions are a dialogue, a line every two seconds: no tail.
        val dialogue = (0 until 30).map { 300_500L + it * 2_000L to "Réplique $it" }.toTypedArray()
        assertNull(PlacedBreaks.tail(300_000L, film, true, read(*dialogue)))
        // A few lines only, as an advert's: the tail as the pictures have it.
        assertEquals(328_000L, PlacedBreaks.tail(300_000L, film, true, read(*dialogue.take(5).toTypedArray())))
        // As many lines over pictures without the logo, as a trailer's: its tail too.
        val trailer = pictures("P".repeat(50) + "A".repeat(40) + "P".repeat(50))
        assertEquals(332_000L, PlacedBreaks.tail(300_000L, trailer, true, read(*dialogue)))
    }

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
        // The document ends the segment: not an error page that holds a tt element, a segment cut
        // short after a first document, or anything after its end; white space after it is read.
        assertNull(cuesOf("<html><body><tt>code</tt><p>Not here</p></body></html>"))
        assertNull(cuesOf("<tt><p begin=\"0:00:01\">a</p></tt><tt><p begin=\"0:00:02\">b</p>"))
        assertNull(cuesOf("<tt><p begin=\"0:00:01\">a</p></tt>free"))
        assertNull(cuesOf("<tt xmlns=\"http://www.w3.org/ns/ttml\" /><p>"))
        assertNull(cuesOf("<tt><p begin=\"0:00:01\">a</p></tt>\u2028"))
        assertEquals(listOf(Cue(1_000L, "a")), cuesOf("<tt><p begin=\"0:00:01\">a</p></tt>\r\n \t"))
        assertEquals(emptyList<Cue>(), cuesOf("<tt xmlns=\"http://www.w3.org/ns/ttml\" />\n"))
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
        assertEquals(216_000L..388_000L, live(found.single(), plain)?.placed)
    }
}
