// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import it.allard.etincelle.core.player.AdBreaks.Mark
import it.allard.etincelle.core.player.AdBreaks.Stretch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBreaksTest {

    // Two events as TF1's manifest carried them on 2026-11-19: the start of a placement opportunity
    // of 197 s, and the end of it.
    private fun event(binary: String) =
        """<Signal xmlns="http://www.scte.org/schemas/35/2016"><Binary>$binary</Binary></Signal>""".toByteArray()

    private val start = event("/DBEAAAAAAAAAP/wBQb+EqRYAAAuAixDVUVJAPYi03//AAEOe8AMFlRWU1Q6dGYxXzIwMjYxMTE4XzIxMTE0AQEAAFWbAFg=")
    private val end = event("/DAnAAAAAAAAAP/wBQb+E7LTwAARAg9DVUVJAPYi03+/AAA1AQGZ+f30")

    @Test
    fun `tells the start of a break from its end`() {
        assertEquals(true, AdBreaks.opens(start))
        assertEquals(false, AdBreaks.opens(end))
        assertNull(AdBreaks.opens("<Signal><Binary>not a section at all</Binary></Signal>".toByteArray()))
        assertNull(AdBreaks.opens(ByteArray(0)))
    }

    private val minute = 60_000L

    @Test
    fun `a marked period is a break for as long as it says`() {
        val programme = Stretch(0, 30 * minute, listOf(Mark(0, null, opens = false)), signalled = true)
        val ads = Stretch(30 * minute, 36 * minute, listOf(Mark(30 * minute, 6 * minute, opens = true)), signalled = true)
        val after = Stretch(36 * minute, null, listOf(Mark(36 * minute, null, opens = false)), signalled = true)

        assertEquals(listOf(30 * minute..36 * minute), AdBreaks.breaks(listOf(programme, ads, after)))
    }

    @Test
    fun `two halves with a jingle between them are one break`() {
        val first = Stretch(0, 3 * minute, listOf(Mark(0, 3 * minute, true)), true)
        val jingle = Stretch(3 * minute, 3 * minute + 3_000, listOf(Mark(3 * minute, null, false)), true)
        val second = Stretch(3 * minute + 3_000, 6 * minute, listOf(Mark(3 * minute + 3_000, null, true)), true)
        val programme = Stretch(6 * minute, null, listOf(Mark(6 * minute, null, false)), true)

        assertEquals(listOf(0L..6 * minute), AdBreaks.breaks(listOf(first, jingle, second, programme)))
    }

    @Test
    fun `breaks timed inside one period are found, one still on air is not`() {
        val marks = listOf(Mark(10 * minute, 197_000, true), Mark(40 * minute, null, true))
        val period = Stretch(0, null, marks, signalled = true)

        assertEquals(listOf(10 * minute..10 * minute + 197_000), AdBreaks.breaks(listOf(period)))
    }

    @Test
    fun `a break with no length ends at the mark that closes it`() {
        val marks = listOf(Mark(10 * minute, null, true), Mark(13 * minute, null, false))
        val period = Stretch(0, 60 * minute, marks, signalled = true)

        assertEquals(listOf(10 * minute..13 * minute), AdBreaks.breaks(listOf(period)))
    }

    @Test
    fun `a stream that marks nothing gives its breaks away by their shape`() {
        fun plain(from: Long, to: Long?) = Stretch(from, to, emptyList(), signalled = false)
        // 10 min of programme, 3 min, 5 s, 3 min, then programme: as on RMC Story.
        val shaped = listOf(
            plain(0, 10 * minute),
            plain(10 * minute, 13 * minute),
            plain(13 * minute, 13 * minute + 4_900),
            plain(13 * minute + 4_900, 16 * minute),
            plain(16 * minute, null),
        )
        assertEquals(listOf(10 * minute..16 * minute), AdBreaks.breaks(shaped))

        // A long break of BFMTV at night, 26 November 2026: 362 s, 5 s, 369 s. Halves of eight
        // minutes are too long for one.
        fun halves(first: Long, second: Long) = listOf(
            plain(0, 10 * minute),
            plain(10 * minute, 10 * minute + first),
            plain(10 * minute + first, 10 * minute + first + 5_000),
            plain(10 * minute + first + 5_000, 10 * minute + first + 5_000 + second),
            plain(10 * minute + first + 5_000 + second, null),
        )
        assertEquals(listOf(10 * minute..10 * minute + 736_000), AdBreaks.breaks(halves(362_000, 369_000)))
        assertEquals(emptyList<LongRange>(), AdBreaks.breaks(halves(480_000, 369_000)))

        // Short periods alone are no break: a 90 s one every ten minutes, as on RMC Mécanic.
        val unshaped = listOf(plain(0, 10 * minute), plain(10 * minute, 11 * minute + 30_000), plain(11 * minute + 30_000, null))
        assertEquals(emptyList<LongRange>(), AdBreaks.breaks(unshaped))

        // One unbroken period, as on the M6 channels and in every recording.
        assertEquals(emptyList<LongRange>(), AdBreaks.breaks(listOf(plain(0, null))))
    }

    @Test
    fun `a break in one piece counts on a stream that shows it cuts itself at its breaks`() {
        fun plain(from: Long, to: Long?) = Stretch(from, to, emptyList(), signalled = false)
        val s = 1_000L
        // RMC Story, 26 November 2026 from 08:01:38: a break of 76 s, 5 s and 95 s, then breaks of
        // one period of 183 s and 272 s between programme of 719 s and 1320 s, the last on air.
        val morning = listOf(
            plain(0, 600 * s),
            plain(600 * s, 676 * s),
            plain(676 * s, 681 * s),
            plain(681 * s, 776 * s),
            plain(776 * s, 1495 * s),
            plain(1495 * s, 1678 * s),
            plain(1678 * s, 2998 * s),
            plain(2998 * s, 3270 * s),
            plain(3270 * s, null),
        )
        assertEquals(listOf(600 * s..776 * s, 1495 * s..1678 * s, 2998 * s..3270 * s), AdBreaks.breaks(morning))
        // Without a break with a jingle, nothing says the stream is cut at its breaks.
        assertEquals(emptyList<LongRange>(), AdBreaks.breaks(morning.drop(4)))
        // Seven minutes or more is programme, and so is a short stretch beside another short one.
        val long = morning.take(5) + listOf(plain(1495 * s, 1925 * s), plain(1925 * s, 3000 * s), plain(3000 * s, null))
        assertEquals(listOf(600 * s..776 * s), AdBreaks.breaks(long))
        val beside = morning.take(5) + listOf(plain(1495 * s, 1700 * s), plain(1700 * s, 2000 * s), plain(2000 * s, null))
        assertEquals(listOf(600 * s..776 * s), AdBreaks.breaks(beside))
    }

    @Test
    fun `the adverts the ad server puts in a break while it airs are a break`() {
        fun plain(from: Long, to: Long?) = Stretch(from, to, emptyList(), signalled = false)
        fun ad(from: Long, to: Long?) = Stretch(from, to, emptyList(), signalled = false, inserted = true)
        val second = 1_000L
        // BFMTV on 26 November 2026 at 05:15, watched while it aired: six adverts of 30 s and 6 s of
        // filler, the 4 s of jingle as aired, seven adverts more, then the programme.
        val first = (0 until 6).map { ad((600 + 30 * it) * second, (630 + 30 * it) * second) }
        val then = (0 until 7).map { ad((790 + 30 * it) * second, (820 + 30 * it) * second) }
        val aired = listOf(plain(0, 600 * second)) + first + listOf(ad(780 * second, 786 * second), plain(786 * second, 790 * second)) +
            then + listOf(plain(1000 * second, null))
        assertEquals(listOf(600 * second..1000 * second), AdBreaks.breaks(aired))

        // One still on air, the manifest's last period with no length yet, is not one yet.
        assertEquals(emptyList<LongRange>(), AdBreaks.breaks(listOf(plain(0, 600 * second), ad(600 * second, null))))

        // Its filler is no jingle: a long advert, filler, then a few minutes of programme are not
        // taken for the two halves of a break.
        val filler = listOf(plain(0, 600 * second), ad(600 * second, 690 * second), ad(690 * second, 696 * second), plain(696 * second, 896 * second), plain(896 * second, null))
        assertEquals(listOf(600 * second..696 * second), AdBreaks.breaks(filler))
    }

    @Test
    fun `a live guess ends before the logo is back, a sure one less early`() {
        assertEquals(268_000L, AdBreaks.liveEnd(Guess(0L..300_000L)))
        assertEquals(276_000L, AdBreaks.liveEnd(Guess(0L..300_000L, sure = true)))
    }

    @Test
    fun `a live guess ends with the blacks of its break when they go further`() {
        val guess = Guess(100_000L..400_000L)
        // Begun before the guess ends and ending after it: the same break.
        assertEquals(500_000L, AdBreaks.liveEnd(guess, listOf(200_000L..500_000L)))
        // Begun before the guess even began.
        assertEquals(500_000L, AdBreaks.liveEnd(guess, listOf(50_000L..500_000L)))
        // Ending before the guess does: no further.
        assertEquals(368_000L, AdBreaks.liveEnd(guess, listOf(200_000L..300_000L)))
        // Begun after the guess ends, where the programme may already be back: another break.
        assertEquals(368_000L, AdBreaks.liveEnd(guess, listOf(380_000L..600_000L)))
        // Before the guess, and none at all.
        assertEquals(368_000L, AdBreaks.liveEnd(guess, listOf(0L..90_000L)))
        assertEquals(368_000L, AdBreaks.liveEnd(guess, emptyList()))
        // A sure guess ends 24 s before the logo is back, not 32 s.
        val sure = Guess(100_000L..400_000L, sure = true)
        assertEquals(376_000L, AdBreaks.liveEnd(sure, listOf(200_000L..370_000L)))
        assertEquals(500_000L, AdBreaks.liveEnd(sure, listOf(370_000L..500_000L)))
    }

    // M6, 27 November 2026, 19:01:52: the logo goes at a sponsor's card after the programme, then come
    // trailers, adverts from 19:02:43, their first black at 19:02:58, a break by the blacks from
    // 19:03:14 to 19:06:36, the channel's card, trailers, and the logo is back at 19:07:52.
    private fun t(h: Int, m: Int, s: Int) = ((h * 60 + m) * 60 + s) * 1_000L
    private val logo = Guess(t(19, 1, 52)..t(19, 7, 52))
    private val blacks = SeparatedBreak(t(19, 3, 14)..t(19, 6, 36), t(19, 2, 58))

    @Test
    fun `a skip asked for in a break by the blacks goes on as far as the logo's break it lies in`() {
        // As pressed before the blacks' break: 32 s before the logo is back.
        assertEquals(t(19, 7, 20), AdBreaks.askedEnd(blacks, listOf(logo)) { AdBreaks.liveEnd(it, listOf(blacks.range)) })
        // A logo's break taken to end before the blacks do takes the skip no further.
        assertEquals(null, AdBreaks.askedEnd(blacks, listOf(Guess(t(19, 1, 52)..t(19, 7, 0)))) { AdBreaks.liveEnd(it) })
        // Nor one that begins after the blacks' break.
        assertEquals(null, AdBreaks.askedEnd(blacks, listOf(Guess(t(19, 6, 40)..t(19, 9, 0)))) { AdBreaks.liveEnd(it) })
    }

    @Test
    fun `a break by the logo is offered from the first black within it`() {
        assertEquals(t(19, 2, 58), AdBreaks.offeredFrom(logo, listOf(blacks)))
        assertEquals(t(19, 1, 52), AdBreaks.offeredFrom(logo, emptyList()))
        // Blacks begun before the logo goes leave it as it is.
        assertEquals(t(19, 1, 52), AdBreaks.offeredFrom(logo, listOf(SeparatedBreak(t(19, 2, 10)..t(19, 6, 36), t(19, 1, 40)))))
    }

    @Test
    fun `live, what aired before is joined over the blacks no further than where the pictures end the break`() {
        val start = t(18, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(19, 30, 0)
        // Placed surely to 19:05:00, its blacks going on to 19:06:36: two runs aired before past that
        // end, 20 s apart, each its own.
        val placed = blacks.copy(placed = t(19, 3, 14)..t(19, 5, 0))
        val runs = listOf(t(19, 5, 10)..t(19, 5, 30), t(19, 5, 50)..t(19, 6, 10))
        val first = AdBreaks.guessedBreak(at(19, 5, 20), start, live, listOf(logo), listOf(placed), runs)!!
        assertTrue(first.sure)
        assertEquals(at(19, 5, 14) to at(19, 5, 26), first.startMs to first.endMs)
        // Not placed, the same runs are one over its blacks.
        val joined = AdBreaks.guessedBreak(at(19, 5, 20), start, live, listOf(logo), listOf(blacks), runs)!!
        assertTrue(joined.sure)
        assertEquals(at(19, 5, 14) to at(19, 6, 6), joined.startMs to joined.endMs)
        // Placed from a later black after another break (see PlacedBreaks.parted), two before that
        // black are each their own too: what lies between them can be the programme's.
        val parted = blacks.copy(placed = t(19, 4, 40)..t(19, 6, 40))
        val before = listOf(t(19, 3, 20)..t(19, 3, 40), t(19, 4, 0)..t(19, 4, 20))
        val alone = AdBreaks.guessedBreak(at(19, 3, 30), start, live, listOf(logo), listOf(parted), before)!!
        assertTrue(alone.sure)
        assertEquals(at(19, 3, 24) to at(19, 3, 36), alone.startMs to alone.endMs)
        // Placed, not surely, from its first black to past its last ones: joined neither before its
        // second nor past the one before its last.
        val weakly = blacks.copy(placed = t(19, 2, 58)..t(19, 7, 30), weak = true)
        val sides = listOf(t(19, 2, 36)..t(19, 3, 0), t(19, 3, 20)..t(19, 3, 44), t(19, 6, 16)..t(19, 6, 40), t(19, 7, 0)..t(19, 7, 24))
        for (side in sides) {
            val own = AdBreaks.guessedBreak(side.first - start + 6_000, start, live, listOf(logo), listOf(weakly), sides)!!
            assertTrue(own.sure)
            assertEquals(side.first + 4_000 - start to side.last - 4_000 - start, own.startMs to own.endMs)
        }
    }

    @Test
    fun `live, a break by the blacks not placed is offered to their end, asked as far as the logo's once reached`() {
        // That break in a window begun at 18:00, its live point at 19:30.
        val start = t(18, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(19, 30, 0)
        assertNull(AdBreaks.guessedBreak(at(19, 2, 30), start, live, listOf(logo), listOf(blacks)))
        val byLogo = AdBreaks.guessedBreak(at(19, 3, 0), start, live, listOf(logo), listOf(blacks))!!
        assertEquals(at(19, 2, 58), byLogo.startMs)
        assertEquals(at(19, 7, 20), byLogo.endMs)
        val byBlacks = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), listOf(blacks))!!
        assertTrue(byBlacks.separated && byBlacks.skippable)
        // Not placed by its pictures: offered, never skipped unasked.
        assertFalse(byBlacks.sure)
        assertEquals(at(19, 6, 36), byBlacks.endMs)
        assertEquals(at(19, 7, 20), byBlacks.askedEndMs)
        // The logo's end not yet two seconds behind the live point: no further than the blacks.
        val near = AdBreaks.guessedBreak(at(19, 4, 0), start, at(19, 7, 21), listOf(logo), listOf(blacks))!!
        assertEquals(at(19, 6, 36), near.askedEndMs)
        // With adverts its blacks alone tell, 19:03:20 to 19:04:30 and 19:05:10 to 19:06:36: in them,
        // sure to their end, the button going as far as for the break, which it is still part of,
        // by its id; between them, and in the last five seconds of one, the break as it is.
        val told = blacks.copy(sure = listOf(t(19, 3, 20)..t(19, 4, 30), t(19, 5, 10)..t(19, 6, 36)))
        val inAdverts = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), listOf(told))!!
        assertTrue(inAdverts.sure && inAdverts.separated && inAdverts.skippable)
        assertEquals(at(19, 3, 20) to at(19, 4, 30), inAdverts.startMs to inAdverts.endMs)
        assertEquals(byBlacks.askedEndMs, inAdverts.askedEndMs)
        assertEquals(byBlacks.id, inAdverts.id)
        assertEquals(at(19, 6, 36), AdBreaks.guessedBreak(at(19, 4, 0), start, live, emptyList(), listOf(told))!!.askedEndMs)
        val between = AdBreaks.guessedBreak(at(19, 4, 50), start, live, listOf(logo), listOf(told))!!
        assertFalse(between.sure)
        assertEquals(byBlacks.startMs to byBlacks.endMs, between.startMs to between.endMs)
        val lastSeconds = AdBreaks.guessedBreak(at(19, 4, 30) - 5_000, start, live, listOf(logo), listOf(told))!!
        assertFalse(lastSeconds.sure)
        assertTrue(lastSeconds.skippable)
        assertTrue(AdBreaks.guessedBreak(at(19, 4, 30) - 5_001, start, live, listOf(logo), listOf(told))!!.sure)
        val second = AdBreaks.guessedBreak(at(19, 5, 30), start, live, listOf(logo), listOf(told))!!
        assertTrue(second.sure)
        assertEquals(at(19, 5, 10) to at(19, 6, 36), second.startMs to second.endMs)
        assertEquals(byBlacks.askedEndMs, second.askedEndMs)
        // One that runs on an advert past the break's blacks, to 19:06:52 (see PlacedBreaks.live):
        // the same break there too, by its id, with a break by the logo about it or none.
        val runOn = blacks.copy(sure = listOf(t(19, 3, 20)..t(19, 6, 52)))
        val onPast = AdBreaks.guessedBreak(at(19, 6, 40), start, live, listOf(logo), listOf(runOn))!!
        assertTrue(onPast.sure)
        assertEquals(at(19, 6, 52), onPast.endMs)
        assertEquals(byBlacks.id, onPast.id)
        assertEquals(byBlacks.id, AdBreaks.guessedBreak(at(19, 6, 40), start, live, emptyList(), listOf(runOn))!!.id)
        // So they are whatever logo its pictures were read by, the blacks telling them alone.
        assertTrue(AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), listOf(told.copy(weak = true)))!!.sure)
        // Twenty seconds apart within its blacks, and nothing else between them: one.
        val close = blacks.copy(sure = listOf(t(19, 3, 20)..t(19, 4, 30), t(19, 4, 50)..t(19, 6, 36)))
        val both = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), listOf(close))!!
        assertTrue(both.sure)
        assertEquals(at(19, 3, 20) to at(19, 6, 36), both.startMs to both.endMs)
        // Past its last black, over the channel's trailers, the logo's own break is offered still, to
        // 32 s before the logo is back: never skipped unasked.
        val trailers = AdBreaks.guessedBreak(at(19, 7, 0), start, live, listOf(logo), listOf(told))!!
        assertTrue(trailers.skippable && !trailers.sure && !trailers.separated)
        assertEquals(at(19, 7, 20), trailers.endMs)
        // What aired before is sure too, four seconds in from each of its ends: alone in a break by
        // the blacks, part of it by its id, the button going as far as for it.
        val again = AdBreaks.guessedBreak(at(19, 4, 10), start, live, listOf(logo), listOf(blacks), listOf(t(19, 4, 0)..t(19, 4, 40)))!!
        assertTrue(again.sure && again.separated && again.skippable)
        assertEquals(at(19, 4, 4) to at(19, 4, 36), again.startMs to again.endMs)
        assertEquals(byBlacks.askedEndMs to byBlacks.id, again.askedEndMs to again.id)
        assertFalse(AdBreaks.guessedBreak(at(19, 4, 2), start, live, listOf(logo), listOf(blacks), listOf(t(19, 4, 0)..t(19, 4, 40)))!!.sure)
        // Touching the adverts the blacks tell on both sides, it joins them, to the moment.
        val joined = AdBreaks.guessedBreak(at(19, 4, 50), start, live, listOf(logo), listOf(told), listOf(t(19, 4, 28)..t(19, 5, 12)))!!
        assertTrue(joined.sure)
        assertEquals(at(19, 3, 20) to at(19, 6, 36), joined.startMs to joined.endMs)
        // Past the last black, over the trailers, in the logo's own break: part of that one.
        val after = AdBreaks.guessedBreak(at(19, 6, 50), start, live, listOf(logo), listOf(told), listOf(t(19, 6, 40)..t(19, 7, 10)))!!
        assertTrue(after.sure && after.skippable)
        assertEquals(at(19, 6, 44) to at(19, 7, 6), after.startMs to after.endMs)
        assertEquals(trailers.askedEndMs to trailers.id, after.askedEndMs to after.id)
        // In a break by the logo alone, as on W9 and 6ter, which have no blacks: part of that one,
        // the button going as far as for it.
        val logoOnly = AdBreaks.guessedBreak(at(19, 3, 10), start, live, listOf(logo), emptyList())!!
        val inLogo = AdBreaks.guessedBreak(at(19, 3, 10), start, live, listOf(logo), emptyList(), listOf(t(19, 3, 0)..t(19, 3, 40)))!!
        assertTrue(inLogo.sure && inLogo.skippable && !logoOnly.sure)
        assertEquals(at(19, 3, 4) to at(19, 3, 36), inLogo.startMs to inLogo.endMs)
        assertEquals(logoOnly.askedEndMs to logoOnly.id, inLogo.askedEndMs to inLogo.id)
        // Still part of it past where it is taken to end (19:07:20), so that gone back into it, it
        // is left to the button there too.
        val pastItsEnd = AdBreaks.guessedBreak(at(19, 7, 25), start, live, listOf(logo), emptyList(), listOf(t(19, 7, 0)..t(19, 7, 40)))!!
        assertTrue(pastItsEnd.sure)
        assertEquals(at(19, 7, 4) to at(19, 7, 36), pastItsEnd.startMs to pastItsEnd.endMs)
        assertEquals(logoOnly.id, pastItsEnd.id)
        // In no break at all, it is one of its own.
        val alone = AdBreaks.guessedBreak(at(19, 10, 10), start, live, emptyList(), emptyList(), listOf(t(19, 10, 0)..t(19, 10, 30)))!!
        assertTrue(alone.sure && alone.skippable)
        assertEquals(at(19, 10, 4) to at(19, 10, 26), alone.startMs to alone.endMs)
        // It began 45 s before what is known of it, as more may be found: gone back into there, it
        // was gone back into. Before a break's first black, it began when that break did.
        assertEquals(at(19, 10, 26) to t(19, 10, 4) - 45_000, alone.askedEndMs to alone.id)
        val lead = AdBreaks.guessedBreak(at(19, 2, 50), start, live, emptyList(), listOf(blacks), listOf(t(19, 2, 40)..t(19, 3, 10)))!!
        assertTrue(lead.sure)
        assertEquals(at(19, 2, 44) to at(19, 3, 6), lead.startMs to lead.endMs)
        assertEquals(byBlacks.id, lead.id)
        // Begun further before the break than it can begin, it keeps its own id as the playhead
        // nears the break: gone back into, it stays gone back into.
        val early = listOf(t(19, 1, 58)..t(19, 2, 30))
        val farther = AdBreaks.guessedBreak(at(19, 2, 5), start, live, emptyList(), listOf(blacks), early)!!
        val nearer = AdBreaks.guessedBreak(at(19, 2, 15), start, live, emptyList(), listOf(blacks), early)!!
        assertEquals(t(19, 2, 2) - 45_000, farther.id)
        assertEquals(farther.id, nearer.id)
        // In a break the logo guesses surely, that one is skipped whole.
        val guessedSure = Guess(logo.range, sure = true)
        val inSure = AdBreaks.guessedBreak(at(19, 6, 50), start, live, listOf(guessedSure), listOf(told), listOf(t(19, 6, 40)..t(19, 7, 10)))!!
        assertFalse(inSure.separated)
        // A break the pictures placed surely is skipped whole, whatever aired before in it; one
        // placed by a logo learnt faintly only where it did.
        val whole = told.copy(placed = t(19, 3, 20)..t(19, 7, 12), sure = emptyList())
        val placedOne = AdBreaks.guessedBreak(at(19, 4, 10), start, live, listOf(logo), listOf(whole), listOf(t(19, 4, 0)..t(19, 4, 40)))!!
        assertEquals(at(19, 3, 20) to at(19, 7, 12), placedOne.startMs to placedOne.endMs)
        // It ends with what aired before and follows on from it, no further than 3 s from it, four
        // seconds in, as where its logo was seen back too soon: there too, and asked as far.
        val on = listOf(t(19, 7, 14)..t(19, 8, 0))
        val going = AdBreaks.guessedBreak(at(19, 4, 10), start, live, listOf(logo), listOf(whole), on)!!
        assertEquals(at(19, 3, 20) to at(19, 7, 56), going.startMs to going.endMs)
        assertEquals(at(19, 7, 56), going.askedEndMs)
        val past = AdBreaks.guessedBreak(at(19, 7, 30), start, live, listOf(logo), listOf(whole), on)!!
        assertTrue(past.sure && past.separated)
        assertEquals(at(19, 3, 20) to at(19, 7, 56), past.startMs to past.endMs)
        assertEquals(at(19, 7, 56), AdBreaks.guessedBreak(at(19, 4, 10), start, live, listOf(logo), listOf(whole), listOf(t(19, 7, 15)..t(19, 8, 0)))!!.endMs)
        assertEquals(at(19, 7, 12), AdBreaks.guessedBreak(at(19, 4, 10), start, live, listOf(logo), listOf(whole), listOf(t(19, 7, 15) + 1..t(19, 8, 0)))!!.endMs)
        // Not by a logo learnt faintly.
        assertEquals(at(19, 7, 12), AdBreaks.guessedBreak(at(19, 4, 10), start, live, listOf(logo), listOf(whole.copy(weak = true)), on)!!.askedEndMs)
        // It begins with what aired before and leads into it, no further than 3 s from it, four
        // seconds in: an advert before its first blacks. Its id stays, as the break began no later.
        val into = AdBreaks.guessedBreak(at(19, 2, 50), start, live, emptyList(), listOf(whole), listOf(t(19, 2, 40)..t(19, 3, 19)))!!
        assertTrue(into.sure && into.separated && into.skippable)
        assertEquals(at(19, 2, 44) to at(19, 7, 12), into.startMs to into.endMs)
        assertEquals(byBlacks.id, into.id)
        assertNull(AdBreaks.guessedBreak(at(19, 2, 43), start, live, emptyList(), listOf(whole), listOf(t(19, 2, 40)..t(19, 3, 19))))
        // No sooner than 45 s before its first black, where it began at the earliest.
        assertEquals(t(19, 2, 58) - 45_000 - start, AdBreaks.guessedBreak(at(19, 2, 30), start, live, emptyList(), listOf(whole), listOf(t(19, 2, 0)..t(19, 3, 19)))!!.startMs)
        // One placed from its first black, as where the logo is away about it, leaves a break by the
        // logo that ends before its second black as it was, and is itself from that first black on.
        val fromFirst = blacks.copy(placed = t(19, 2, 58)..t(19, 7, 12))
        val before = Guess(t(19, 0, 0)..t(19, 3, 10))
        assertEquals(at(19, 0, 0), AdBreaks.guessedBreak(at(19, 1, 0), start, live, listOf(before), listOf(fromFirst))!!.startMs)
        val atFirst = AdBreaks.guessedBreak(at(19, 3, 0), start, live, listOf(before), listOf(fromFirst))!!
        assertTrue(atFirst.sure)
        assertEquals(at(19, 2, 58) to at(19, 7, 12), atFirst.startMs to atFirst.endMs)
        // A break by the logo that ends within what leads into it is offered as without that.
        val offered = AdBreaks.guessedBreak(at(19, 1, 0), start, live, listOf(before), listOf(whole), listOf(t(19, 2, 20)..t(19, 3, 19)))!!
        assertFalse(offered.separated)
        assertEquals(offered.startMs to offered.endMs, AdBreaks.guessedBreak(at(19, 1, 0), start, live, listOf(before), listOf(whole))!!.let { it.startMs to it.endMs })
        // What aired before 3 s from it is part of it; further from it, not, nor is any of one
        // placed by a logo learnt faintly.
        assertEquals(at(19, 2, 34), AdBreaks.guessedBreak(at(19, 3, 25), start, live, emptyList(), listOf(whole), listOf(t(19, 2, 30)..t(19, 3, 17)))!!.startMs)
        assertEquals(at(19, 3, 20), AdBreaks.guessedBreak(at(19, 3, 25), start, live, emptyList(), listOf(whole), listOf(t(19, 2, 30)..t(19, 3, 17) - 1))!!.startMs)
        assertEquals(at(19, 3, 20), AdBreaks.guessedBreak(at(19, 3, 25), start, live, emptyList(), listOf(whole.copy(weak = true)), listOf(t(19, 2, 40)..t(19, 3, 19)))!!.startMs)
        val faint = AdBreaks.guessedBreak(at(19, 4, 10), start, live, listOf(logo), listOf(whole.copy(weak = true)), listOf(t(19, 4, 0)..t(19, 4, 40)))!!
        assertTrue(faint.sure)
        assertEquals(at(19, 4, 4) to at(19, 4, 36), faint.startMs to faint.endMs)
        assertEquals(at(19, 7, 12), faint.askedEndMs)
        assertFalse(AdBreaks.guessedBreak(at(19, 5, 0), start, live, listOf(logo), listOf(whole.copy(weak = true)), listOf(t(19, 4, 0)..t(19, 4, 40)))!!.sure)
        // With the live point 1 s past the break's last black, there is nowhere further to ask for.
        assertEquals(at(19, 4, 30), AdBreaks.guessedBreak(at(19, 4, 0), start, at(19, 6, 37), emptyList(), listOf(told))!!.askedEndMs)
    }

    @Test
    fun `live, blacks where the channel's logo is away a while are a break too, placed as one by more blacks`() {
        // Pictures 4 s apart from 0, the logo away from 200 to 396 s, four blacks there.
        val pictures = List(150) { i -> if (i in 50 until 100) Picture(i * 4_000L, 0.05, null, true) else Picture(i * 4_000L, 1.0, null, false) }
        val ends = listOf(216_000L, 250_000L, 300_000L, 350_000L)
        val found = AdBreaks.liveSeparated(emptyList(), ends, pictures, channel = true, place = true, placing = true)
        assertEquals(listOf(SeparatedBreak(250_000L..300_000L, 216_000L, placed = 250_000L..388_000L)), found)
        val within = AdBreaks.guessedBreak(260_000L, 0L, 10_000_000L, emptyList(), found)!!
        assertTrue(within.separated && within.sure)
        assertEquals(388_000L, within.endMs)
        // A break by six blacks is placed as before, and none is found over it.
        val six = SeparatedBreak(232_000L..368_000L, 216_000L)
        val more = listOf(216_000L, 232_000L, 260_000L, 300_000L, 368_000L, 380_000L)
        assertEquals(listOf(six.copy(placed = 216_000L..388_000L)), AdBreaks.liveSeparated(listOf(six), more, pictures, channel = true, place = true, placing = true))
        // Not before the programme is back in the pictures read, while one by more blacks is kept as it is.
        val ending = pictures.take(100)
        assertEquals(emptyList<SeparatedBreak>(), AdBreaks.liveSeparated(emptyList(), ends, ending, channel = true, place = true, placing = true))
        val open = SeparatedBreak(500_000L..560_000L, 480_000L)
        assertEquals(listOf(open), AdBreaks.liveSeparated(listOf(open), ends, ending, channel = true, place = true, placing = true))
        // Adverts with a brand in the logo's corner for 40 s, from 256 s, in a break by the blacks: told
        // from a piece of the programme by the blacks about them, those of adverts, which go on after.
        val marked = List(150) { i -> if (i in 50 until 93 && i !in 64 until 75) Picture(i * 4_000L, 0.05, null, true) else Picture(i * 4_000L, if (i in 64 until 75) 0.9 else 1.0, null, false) }
        val brand = SeparatedBreak(215_500L..364_000L, 200_000L)
        val cut = listOf(200_000L, 215_500L, 236_000L, 256_500L, 277_000L, 307_500L, 328_000L, 343_500L, 364_000L)
        // From 10 s after the last picture of the programme, as the adverts begin at its first black.
        assertEquals(listOf(brand.copy(placed = 206_000L..360_000L)), AdBreaks.liveSeparated(listOf(brand), cut, marked, channel = true, place = true, placing = true))
        assertEquals(emptyList<SeparatedBreak>(), AdBreaks.liveSeparated(listOf(brand), cut - 277_000L + 270_000L, marked, channel = true, place = true, placing = true))
        // Read by a show's own logo: not placed, with the adverts its blacks alone tell, weak when
        // that logo was learnt faintly.
        val showCut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val shown = SeparatedBreak(231_500L..364_500L, 216_000L)
        val told = shown.copy(sure = listOf(231_500L..364_500L))
        assertEquals(listOf(told), AdBreaks.liveSeparated(listOf(shown), showCut, pictures, channel = false, place = true, placing = true))
        assertEquals(listOf(told.copy(weak = true)), AdBreaks.liveSeparated(listOf(shown), showCut, pictures, channel = false, place = true, placing = false))
        // On a channel where what lies between such stretches is adverts too: one, to the last
        // advert's end its blacks tell.
        assertEquals(listOf(shown.copy(sure = listOf(231_500L..380_000L))), AdBreaks.liveSeparated(listOf(shown), showCut, pictures, channel = false, place = true, placing = true, whole = true))
        // A brand in the corner from the second black for 36 s: placed by its blacks, those of adverts
        // from its first.
        val lead = List(150) { i -> if (i in 50 until 100 && i !in 54 until 63) Picture(i * 4_000L, 0.05, null, true) else Picture(i * 4_000L, if (i in 54 until 63) 0.9 else 1.0, null, false) }
        val led = SeparatedBreak(215_500L..364_000L, 200_000L)
        val leadCut = listOf(200_000L, 215_500L, 246_000L, 261_500L, 282_000L, 302_500L, 333_000L, 364_000L)
        assertEquals(listOf(led.copy(placed = 206_000L..388_000L)), AdBreaks.liveSeparated(listOf(led), leadCut, lead, channel = true, place = true, placing = true))
        assertEquals(listOf(led), AdBreaks.liveSeparated(listOf(led), leadCut - 246_000L + 245_000L, lead, channel = true, place = true, placing = true))
        // A break the blacks make only where the logo is away, 200 to 296 s, then a brand in the corner
        // for 40 s that scores less than the programme does, and adverts for 72 s more: placed to
        // where the programme comes back by its blacks, told there too.
        val awayMarked = List(154) { i ->
            when (i) {
                in 50 until 75, in 86 until 104 -> Picture(i * 4_000L, 0.05, null, true)
                in 75 until 86 -> Picture(i * 4_000L, 0.6, null, false)
                else -> Picture(i * 4_000L, 1.0, null, false)
            }
        }
        val awayCut = listOf(208_500L, 229_000L, 249_500L, 270_000L, 300_500L, 321_000L, 351_500L, 372_000L, 392_500L)
        assertEquals(
            listOf(SeparatedBreak(229_000L..270_000L, 208_500L, placed = 208_500L..404_000L)),
            AdBreaks.liveSeparated(emptyList(), awayCut, awayMarked, channel = true, place = true, placing = true),
        )
        assertEquals(emptyList<SeparatedBreak>(), AdBreaks.liveSeparated(emptyList(), awayCut - 321_000L + 318_000L, awayMarked, channel = true, place = true, placing = true))
        // None by a show's own logo, nor where breaks are not placed, nor without pictures.
        assertEquals(emptyList<SeparatedBreak>(), AdBreaks.liveSeparated(emptyList(), ends, pictures, channel = false, place = true, placing = false))
        assertEquals(emptyList<SeparatedBreak>(), AdBreaks.liveSeparated(emptyList(), ends, pictures, channel = true, place = false, placing = true))
        assertEquals(emptyList<SeparatedBreak>(), AdBreaks.liveSeparated(emptyList(), ends, null, channel = true, place = true, placing = true))
        // By the channel's logo learnt too weakly: placed as by a stronger one, but weak, offered and not sure.
        assertEquals(listOf(SeparatedBreak(250_000L..300_000L, 216_000L, placed = 250_000L..388_000L, weak = true)), AdBreaks.liveSeparated(emptyList(), ends, pictures, channel = true, place = true, placing = false))
        val weak = AdBreaks.liveSeparated(listOf(six), more, pictures, channel = true, place = true, placing = false)
        assertEquals(listOf(six.copy(placed = 232_000L..388_000L, weak = true)), weak)
        val offered = AdBreaks.guessedBreak(260_000L, 0L, 10_000_000L, emptyList(), weak)!!
        assertTrue(offered.separated && !offered.sure)
        assertEquals(388_000L, offered.endMs)
    }

    @Test
    fun `live, where the pictures place a break by the blacks, it ends where the programme comes back, sure only then`() {
        val start = t(18, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(19, 30, 0)
        // Its blacks run on into the programme, back at 19:06:10 by the pictures.
        val placed = blacks.copy(placed = blacks.range.first..t(19, 6, 10))
        val within = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), listOf(placed))!!
        assertTrue(within.separated && within.sure && within.skippable)
        assertEquals(at(19, 3, 14), within.startMs)
        assertEquals(at(19, 6, 10), within.endMs)
        assertEquals(at(19, 6, 10), within.askedEndMs)
        assertNull(AdBreaks.guessedBreak(at(19, 6, 20), start, live, emptyList(), listOf(placed)))
        // Not placed yet: offered, not skipped unasked.
        val waiting = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), listOf(blacks))!!
        assertFalse(waiting.sure)
        assertEquals(at(19, 6, 36), waiting.endMs)
    }

    @Test
    fun `live, a marked break goes on over its tail where its pictures show one`() {
        val start = t(18, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(19, 30, 0)
        // Marked from 19:00:00 to 19:03:00, its tail ending at 19:05:00 by the pictures.
        val marks = listOf(t(19, 0, 0)..t(19, 3, 0))
        val tail = { end: Long -> if (end == t(19, 3, 0)) t(19, 5, 0) else null }
        val inMark = AdBreaks.markedBreak(at(19, 1, 0), start, live, marks, tail)!!
        assertFalse(inMark.guessed)
        assertTrue(inMark.skippable)
        assertEquals(t(19, 0, 0), inMark.id)
        assertEquals(at(19, 0, 0), inMark.startMs)
        assertEquals(at(19, 5, 0), inMark.endMs)
        assertEquals(at(19, 5, 0), inMark.askedEndMs)
        assertEquals(at(19, 3, 0), inMark.markedEndMs)
        // Past the mark, in its tail: the same break.
        val inTail = AdBreaks.markedBreak(at(19, 4, 0), start, live, marks, tail)!!
        assertEquals(at(19, 5, 0), inTail.endMs)
        assertEquals(at(19, 3, 0), inTail.markedEndMs)
        assertNull(AdBreaks.markedBreak(at(19, 5, 10), start, live, marks, tail))
        // None shown: to the mark's end.
        val none = AdBreaks.markedBreak(at(19, 1, 0), start, live, marks) { null }!!
        assertEquals(at(19, 3, 0), none.endMs)
        assertEquals(at(19, 3, 0), none.markedEndMs)
        assertNull(AdBreaks.markedBreak(at(19, 4, 0), start, live, marks) { null })
        assertNull(AdBreaks.markedBreak(at(18, 59, 0), start, live, marks, tail))
        // A tail that ends in the next mark goes on to that one's end.
        val two = listOf(t(19, 0, 0)..t(19, 3, 0), t(19, 4, 0)..t(19, 6, 0))
        val into = AdBreaks.markedBreak(at(19, 1, 0), start, live, two, tail)!!
        assertEquals(at(19, 6, 0), into.endMs)
        assertEquals(at(19, 3, 0), into.markedEndMs)
        // Between the two, the first mark's tail; in the second, that one, skipped to its own end where
        // only marked breaks are, and gone back into only from its own start.
        val between = AdBreaks.markedBreak(at(19, 3, 30), start, live, two, tail)!!
        assertEquals(t(19, 0, 0), between.id)
        assertEquals(at(19, 3, 0), between.markedEndMs)
        val second = AdBreaks.markedBreak(at(19, 4, 30), start, live, two, tail)!!
        assertEquals(t(19, 4, 0), second.id)
        assertEquals(at(19, 4, 0), second.startMs)
        assertEquals(at(19, 6, 0), second.endMs)
        assertEquals(at(19, 6, 0), second.markedEndMs)
    }

    @Test
    fun `live, a sure break by the logo reaches into blacks only once they are placed`() {
        val start = t(18, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(19, 30, 0)
        // Sure by the logo, back at 19:06:50, the blacks in it not placed yet: just before their
        // second black, as far as 24 s before the logo is back.
        val sure = Guess(t(19, 1, 52)..t(19, 6, 50), sure = true)
        assertEquals(at(19, 6, 26), AdBreaks.guessedBreak(at(19, 3, 11), start, live, listOf(sure), listOf(blacks))!!.endMs)
        // Placed, to their end where the programme comes back.
        val placed = blacks.copy(placed = blacks.range.first..t(19, 6, 40))
        assertEquals(at(19, 6, 40), AdBreaks.guessedBreak(at(19, 3, 11), start, live, listOf(sure), listOf(placed))!!.endMs)
        // Placed by a logo learnt faintly, or a show's logo on over some of it: offered as far before
        // its second black, and skipped unasked from there as where it is not placed.
        val weak = listOf(placed.copy(weak = true))
        val offered = AdBreaks.guessedBreak(at(19, 3, 11), start, live, listOf(sure), weak)!!
        assertFalse(offered.sure)
        assertEquals(at(19, 6, 40), offered.endMs)
        val skipped = AdBreaks.guessedBreak(at(19, 3, 14), start, live, listOf(sure), weak)!!
        assertTrue(skipped.sure)
        assertEquals(at(19, 6, 26) to at(19, 6, 40), skipped.endMs to skipped.askedEndMs)
        // Asked in blacks not placed, as far as the logo's break but not into other blacks not placed:
        // two in a logo break from 80 to 420 s, asked in the first.
        val two = listOf(SeparatedBreak(100_000L..200_000L, 90_000L), SeparatedBreak(260_000L..400_000L, 250_000L))
        assertEquals(388_000L, AdBreaks.guessedBreak(150_000L, 0L, 10_000_000L, listOf(Guess(80_000L..420_000L)), two)!!.askedEndMs)
    }

    @Test
    fun `live, a break placed surely only to its last advert's end is offered on to where its pictures end it`() {
        // A channel whose logo is read back late (see PlaybackSource.lateLogo): blacks from
        // 19:02:00, placed from their second at 19:02:30 to the last advert's end they tell at
        // 19:06:00, the pictures' landing at 19:06:30, the logo back at 19:06:42.
        val start = t(18, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(19, 30, 0)
        val placed = listOf(SeparatedBreak(t(19, 2, 30)..t(19, 5, 40), t(19, 2, 0), placed = t(19, 2, 30)..t(19, 6, 0), asked = t(19, 6, 30)))
        val logo = Guess(t(19, 1, 52)..t(19, 6, 42))
        // In what is placed surely: sure to its end, a skip asked for going to the landing.
        val inIt = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), placed)!!
        assertTrue(inIt.sure && inIt.separated)
        assertEquals(at(19, 6, 0) to at(19, 6, 30), inIt.endMs to inIt.askedEndMs)
        // Past it, the same break, offered to the landing, whatever the logo's own break is taken
        // to end at, sure or not, and nothing after.
        for (guess in listOf(logo, logo.copy(sure = true))) {
            val after = AdBreaks.guessedBreak(at(19, 6, 5), start, live, listOf(guess), placed)!!
            assertFalse(after.sure)
            assertTrue(after.separated)
            assertEquals(inIt.id, after.id)
            assertEquals(at(19, 2, 30) to at(19, 6, 30), after.startMs to after.endMs)
            assertEquals(at(19, 6, 30), after.askedEndMs)
            assertNull(AdBreaks.guessedBreak(at(19, 6, 31), start, live, listOf(guess), placed))
        }
        // An advert aired before that follows on from the sure end, sure 4 s in from its own, goes
        // with it.
        val follows = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), placed, listOf(t(19, 6, 1)..t(19, 6, 21)))!!
        assertTrue(follows.sure)
        assertEquals(at(19, 6, 17) to at(19, 6, 30), follows.endMs to follows.askedEndMs)
        // One further on is sure by itself, as in a break not placed, the button going to the landing.
        val later = AdBreaks.guessedBreak(at(19, 6, 15), start, live, listOf(logo), placed, listOf(t(19, 6, 10)..t(19, 6, 28)))!!
        assertTrue(later.sure)
        assertEquals(inIt.id, later.id)
        assertEquals(at(19, 6, 14) to at(19, 6, 24), later.startMs to later.endMs)
        assertEquals(at(19, 6, 30), later.askedEndMs)
        // The landing not 2 s behind the live point yet: asked no further than the sure end.
        assertEquals(at(19, 6, 0), AdBreaks.guessedBreak(at(19, 4, 0), start, at(19, 6, 31), listOf(logo), placed)!!.askedEndMs)
        // On the last second of what is placed surely, offered already: the button stays.
        assertTrue(AdBreaks.guessedBreak(at(19, 5, 58), start, live, listOf(logo), placed)!!.sure)
        val last = AdBreaks.guessedBreak(at(19, 6, 0) - 500, start, live, listOf(logo), placed)!!
        assertTrue(last.skippable)
        assertFalse(last.sure)
        assertEquals(at(19, 6, 30), last.endMs)
        // Before its second black, in the logo's break, offered from its first: as far as the
        // landing too, which the logo's own end, 32 s before it is back, lies before.
        val before = AdBreaks.guessedBreak(at(19, 2, 5), start, live, listOf(logo), placed)!!
        assertFalse(before.sure || before.separated)
        assertEquals(at(19, 2, 0) to at(19, 6, 30), before.startMs to before.endMs)
        // What aired before and follows on from the landing goes with a skip asked for, in it and
        // before it, and is sure by itself.
        val on = listOf(t(19, 6, 31)..t(19, 7, 10))
        val asked = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(logo), placed, on)!!
        assertEquals(at(19, 6, 0) to at(19, 7, 6), asked.endMs to asked.askedEndMs)
        val rest = AdBreaks.guessedBreak(at(19, 6, 5), start, live, listOf(logo), placed, on)!!
        assertFalse(rest.sure)
        assertEquals(at(19, 7, 6), rest.endMs)
        val alone = AdBreaks.guessedBreak(at(19, 6, 40), start, live, listOf(logo), placed, on)!!
        assertTrue(alone.sure)
        assertEquals(at(19, 6, 35) to at(19, 7, 6), alone.startMs to alone.endMs)
    }

    @Test
    fun `live, what the show's logo beside the channel's stays on over is not adverts`() {
        // Both logos away from 200 to 396 s, but the show's on for a while where the channel's is
        // lost, as M6's is over a bright studio between two blocks of adverts.
        fun pictures(on: IntRange) = List(150) { i ->
            val away = i in 50 until 100
            Picture(i * 4_000L, if (away) 0.05 else 1.0, if (away && i !in on) 0.05 else 1.0, away)
        }
        fun live(of: List<Picture>, ends: List<Long>, placing: Boolean, whole: Boolean) =
            AdBreaks.liveSeparated(listOf(SeparatedBreak(ends[1]..ends[ends.size - 2], ends[0])), ends, of, channel = true, place = true, placing = placing, late = true, whole = whole).single()
        fun alone(of: List<Picture>) = of.map { it.copy(show = null) }
        fun unasked(s: SeparatedBreak) = s.placed?.takeUnless { s.weak }?.let { listOf(it) } ?: s.sure
        fun gone(s: SeparatedBreak) = unasked(s).any { 310_000L in it }
        val between = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 340_300L, 360_800L, 381_300L)
        // Two adverts' slots long, it is in the stretch the blacks alone tell.
        val within = listOf(216_000L, 231_500L, 252_000L, 272_500L, 333_500L, 349_000L, 369_500L)
        for (placing in listOf(true, false)) for (whole in listOf(true, false)) {
            // By the channel's alone it is skipped unasked where the logo or the blacks place it so.
            assertEquals(placing || whole, gone(live(alone(pictures(75..84)), between, placing, whole)))
            // With the show's, only what the blacks tell on either side of it, the button as before.
            val aside = live(pictures(75..84), between, placing, whole)
            assertEquals(listOf(231_500L..293_000L), unasked(aside))
            assertEquals(231_500L..388_000L, aside.placed)
            // Nothing is where they do not tell it from the adverts, the programme back or not yet.
            for (read in listOf(150, 90)) {
                assertTrue(gone(live(alone(pictures(69..82)).take(read), within, placing, whole)))
                assertEquals(emptyList<LongRange>(), unasked(live(pictures(69..82).take(read), within, placing, whole)))
            }
            // On into them from before, their first black is the programme's: nothing from there is.
            assertEquals(emptyList<LongRange>(), unasked(live(pictures(50..58), between, placing, whole)))
            // On from an advert's last 10 s it can be what follows that one, as a picture shows what is
            // on that long after its time at the most; from before, the black it ends at is its own.
            assertEquals(listOf(231_500L..293_000L), unasked(live(pictures(71..84), between, placing, whole)))
            assertEquals(emptyList<LongRange>(), unasked(live(pictures(70..84), between, placing, whole)))
            // Back after the last advert, the channel's still lost, it takes nothing from them.
            val after = List(150) { i ->
                val away = i in 50 until 125
                Picture(i * 4_000L, if (away) 0.05 else 1.0, if (i in 50 until 99 || i in 110..113) 0.05 else 1.0, away)
            }
            assertEquals(unasked(live(alone(after), between, placing, whole)), unasked(live(after, between, placing, whole)))
            // On for 32 s at the most, it can be an advert's corner.
            assertEquals(live(alone(pictures(75..83)), between, placing, whole), live(pictures(75..83), between, placing, whole))
        }
    }

    @Test
    fun `live, a break placed surely is skipped though the one before it is offered on over it`() {
        // M6 before the evening's programme: two blocks of adverts with trailers and shorts between
        // them, the logo away from the first to the end of the second's trailers.
        val start = t(20, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(21, 30, 0)
        val end = t(20, 38, 52)
        val first = SeparatedBreak(t(20, 22, 31)..t(20, 24, 21), t(20, 22, 0), placed = t(20, 22, 0)..t(20, 24, 41), asked = end)
        val second = SeparatedBreak(t(20, 33, 58)..t(20, 36, 30), t(20, 33, 37), placed = t(20, 33, 58)..t(20, 36, 51), asked = end)
        fun seen(ms: Long) = AdBreaks.guessedBreak(ms, start, live, listOf(Guess(t(20, 22, 20)..t(20, 39, 24))), listOf(first, second))!!
        // Between the two, the first offered on, to the end.
        val between = seen(at(20, 30, 0))
        assertFalse(between.sure)
        assertEquals(first.firstMs - 45_000, between.id)
        assertEquals(end - start, between.askedEndMs)
        // In the second: its own, sure to its end, a skip asked for going as far as before.
        val inIt = seen(at(20, 33, 58))
        assertTrue(inIt.sure && inIt.separated)
        assertEquals(second.firstMs - 45_000, inIt.id)
        assertEquals(listOf(at(20, 33, 58), at(20, 36, 51), end - start), listOf(inIt.startMs, inIt.endMs, inIt.askedEndMs))
        // Past it, offered on as before.
        val after = seen(at(20, 37, 0))
        assertFalse(after.sure)
        assertEquals(end - start, after.askedEndMs)
        // Placed by a logo learnt faintly, it is offered as the first is: with that one, further.
        val faint = second.copy(weak = true, asked = null)
        val offered = AdBreaks.guessedBreak(at(20, 34, 30), start, live, emptyList(), listOf(first, faint))!!
        assertFalse(offered.sure)
        assertEquals(first.firstMs - 45_000 to end - start, offered.id to offered.askedEndMs)
    }

    @Test
    fun `live, a break that another one is offered on over begins where two adverts in a row tell it`() {
        // The logo away from 200 to 756 s over two blocks of adverts and a short programme between
        // them without it.
        fun live(pictures: List<Picture>, vararg second: Double): List<SeparatedBreak> {
            val ends = (listOf(216.5, 232.0, 252.5, 273.0, 293.5, 314.0) + second.toList()).map { (it * 1000).toLong() }
            return AdBreaks.liveSeparated(Separators.found(ends), ends, pictures, channel = true, place = true, placing = true, late = true)
        }
        fun away(on: IntRange, show: IntRange? = null) = List(250) { i ->
            val away = i in 50 until 189 && i !in on
            Picture(i * 4_000L, if (away) 0.05 else 1.0, show?.let { if (away && i !in it) 0.05 else 1.0 }, away)
        }
        // The short programme's fade at 591 s, a card's gap before the block's first black.
        val card = doubleArrayOf(591.0, 625.5, 646.0, 666.5, 687.0, 707.5, 728.0)
        val both = live(away(IntRange.EMPTY), *card)
        assertEquals(listOf(216_500L..314_000L to 744_000L, 646_000L..728_000L to 744_000L), both.map { it.placed to it.asked })
        // So too where nothing of the first one is sure, a show's logo on over some of it.
        val faint = live(away(IntRange.EMPTY, show = 60..69), *card)
        assertEquals(listOf(232_000L..744_000L, 646_000L..728_000L), faint.map { it.placed })
        assertEquals(listOf(true, false), faint.map { it.weak })
        // At that black where the logo is seen between the two, for longer than 32 s.
        assertEquals(listOf(216_500L..314_000L, 591_000L..728_000L), live(away(100..109), *card).map { it.placed })
        assertEquals(646_000L..728_000L, live(away(100..108), *card)[1].placed)
        // Nor where that is a brand in the logo's corner of adverts, by the blacks about it.
        assertEquals(646_000L..728_000L, live(away(104..113), 415.0, 435.5, 456.0, 466.5, 477.0, *card)[1].placed)
        // So too where the pictures read begin after the first one.
        assertEquals(591_000L..728_000L, live(away(IntRange.EMPTY).drop(75), *card)[1].placed)
        assertEquals(646_000L..728_000L, live(away(IntRange.EMPTY).drop(73), *card)[1].placed)
        // Two fades of its, an advert's slot apart by chance, and one a slot before the block.
        assertEquals(655_500L..728_000L, live(away(IntRange.EMPTY), 560.0, 590.5, 640.0, 655.5, 676.0, 691.5, 712.0, 728.0, 748.5)[1].placed)
        assertEquals(640_000L..728_000L, live(away(IntRange.EMPTY), 609.5, 640.0, 655.5, 676.0, 691.5, 712.0, 728.0)[1].placed)
        // None in a row: offered only, as over what lies between the two.
        val apart = live(away(IntRange.EMPTY), 560.0, 572.0, 590.0, 605.5, 630.0, 651.0, 668.0)[1]
        assertTrue(apart.weak)
        assertEquals(590_000L..651_000L to 744_000L, apart.placed to apart.asked)
        // To there past its blacks too, its button not gone before.
        for (at in listOf(590_000L, 649_000L, 650_500L, 700_000L, 742_000L)) {
            val button = AdBreaks.guessedBreak(at, 0L, 900_000L, emptyList(), listOf(apart))!!
            assertTrue(button.skippable)
            assertFalse(button.sure)
            assertEquals(744_000L, button.askedEndMs)
        }
        // Nor by the last of its blacks, which can be the programme's, nor by those past where the logo
        // is back.
        val last = live(away(IntRange.EMPTY), 591.0, 625.5, 651.0, 681.0, 701.5, 722.0)[1]
        assertTrue(last.weak)
        assertEquals(591_000L..722_000L, last.placed)
        val back = live(away(167..188), 591.0, 625.5, 646.0, 676.0, 696.5, 717.0, 737.5)[1]
        assertTrue(back.weak)
        assertEquals(591_000L..646_000L, back.placed)
        // One that two renditions found counts once.
        assertEquals(646_000L..728_000L, live(away(IntRange.EMPTY), 591.0, 625.5, 646.0, 646.2, 666.5, 687.0, 707.5, 728.0)[1].placed)
        // One of too few blacks but for the logo away about them, seen for 16 s before that.
        assertEquals(646_000L, live(away(135..139), 591.0, 625.5, 646.0, 666.5, 687.0)[1].placed?.first)
    }

    @Test
    fun `live, a break begins where two adverts in a row tell it after one the pictures drop or of few blacks too`() {
        // The logo away from 200 to 756 s, but on the pictures of [on], over two blocks of adverts and a
        // short programme between them without it, a fade of its at 591 s before the second.
        fun live(on: IntRange, vararg first: Double): List<Long?> {
            val ends = (first.toList() + listOf(591.0, 625.5, 646.0, 666.5, 687.0, 707.5, 728.0)).map { (it * 1000).toLong() }
            val pictures = List(250) { i ->
                val away = i in 50 until 189 && i !in on
                Picture(i * 4_000L, if (away) 0.05 else 1.0, null, away)
            }
            return AdBreaks.liveSeparated(Separators.found(ends), ends, pictures, channel = true, place = true, placing = true, late = true).map { it.placed?.first }
        }
        val block = doubleArrayOf(216.5, 232.0, 252.5, 273.0, 293.5, 354.0, 374.5, 395.0, 415.5)
        assertEquals(listOf(216_500L, 646_000L), live(IntRange.EMPTY, *block))
        // A weather forecast with it for 44 s in the first one: that one is dropped.
        assertEquals(listOf<Long?>(646_000L), live(74..85, *block))
        // One of too few blacks but for the logo away about them, seen for 16 s after it.
        assertEquals(listOf(646_000L, 216_500L), live(80..84, 216.5, 232.0, 252.5, 273.0, 293.5))
    }

    @Test
    fun `live, what the blacks alone tell of a second break begins there too`() {
        // No logo from 200 to 756 s, over two blocks of adverts and a short programme between them,
        // two fades of its at 560 and 590.5 s an advert's slot apart by chance, the block from 640 s.
        val ends = listOf(216.5, 232.0, 252.5, 273.0, 293.5, 314.0, 560.0, 590.5, 640.0, 655.5, 676.0, 691.5, 712.0, 728.0, 748.5).map { (it * 1000).toLong() }
        fun second(on: IntRange = IntRange.EMPTY, count: Int = 250, channel: Boolean = true, placing: Boolean = channel, of: List<Long> = ends, whole: Boolean = true): SeparatedBreak {
            val pictures = List(count) { i ->
                val away = i in 50 until 189 && i !in on
                Picture(i * 4_000L, if (away) 0.05 else 1.0, null, away)
            }
            return AdBreaks.liveSeparated(Separators.found(of), of, pictures, channel, place = true, placing, late = true, whole = whole)[1]
        }
        // By a logo learnt faintly, a show's own, or before the programme is back in the pictures read.
        val each = listOf(second(placing = false), second(channel = false), second(count = 188))
        for (s in each) assertEquals(setOf(655_500L), s.sure.map { it.first }.toSet())
        // From its second black where the logo is seen between the two.
        for (channel in listOf(false, true)) assertEquals(listOf(590_500L), second(on = 100..109, channel = channel, placing = false).sure.map { it.first })
        // Each run of adverts from its own, where the blacks do not tell what is between them.
        val two = ends.take(6) + listOf(500_000L, 515_500L, 536_000L, 551_500L, 572_000L, 612_000L, 627_500L, 648_000L, 663_500L, 684_000L)
        assertEquals(listOf(515_500L..572_000L, 627_500L..663_500L), second(placing = false, of = two, whole = false).sure)
    }

    @Test
    fun `live, what aired before and follows on from a break not placed keeps that break's id`() {
        // Blacks from 18:05:10, not placed, a chain sure from 18:06:08 to 18:09:35, and an advert
        // aired before following on from it to 18:11:46: one stretch, the break's from its
        // first black less 45 s whatever of it playback is in, and whenever a logo that is not
        // sure went, so that one gone back into at 18:04:30 keeps the one id past its blacks.
        val start = t(17, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(18, 40, 0)
        val chain = listOf(SeparatedBreak(t(18, 6, 8)..t(18, 9, 4), t(18, 5, 10), sure = listOf(t(18, 6, 8)..t(18, 9, 35))))
        val on = listOf(t(18, 9, 36)..t(18, 11, 46))
        for (guesses in listOf(listOf(Guess(t(18, 5, 16)..t(18, 12, 24))), listOf(Guess(t(18, 4, 0)..t(18, 12, 24))), emptyList())) {
            for (now in listOf(at(18, 8, 0), at(18, 9, 30), at(18, 9, 40), at(18, 11, 0))) {
                val ad = AdBreaks.guessedBreak(now, start, live, guesses, chain, on)!!
                assertTrue(ad.sure)
                assertEquals(at(18, 6, 8) to at(18, 11, 42), ad.startMs to ad.endMs)
                assertEquals(t(18, 5, 10) - 45_000, ad.id)
            }
        }
        // What aired before by itself past the break keeps its own, from the logo's break it
        // lies in or 45 s before itself.
        val later = listOf(t(18, 10, 0)..t(18, 11, 46))
        assertEquals(t(18, 5, 16), AdBreaks.guessedBreak(at(18, 10, 30), start, live, listOf(Guess(t(18, 5, 16)..t(18, 12, 24))), chain, later)!!.id)
        assertEquals(t(18, 10, 4) - 45_000, AdBreaks.guessedBreak(at(18, 10, 30), start, live, emptyList(), chain, later)!!.id)
        // And what leads into the break from before its first black less 45 s, 18:04:25.
        val early = listOf(t(18, 4, 0)..t(18, 6, 7))
        for (now in listOf(at(18, 4, 10), at(18, 5, 0), at(18, 8, 0), at(18, 9, 20))) {
            assertEquals(t(18, 4, 4) - 45_000, AdBreaks.guessedBreak(now, start, live, emptyList(), chain, early)!!.id)
        }
        // Running on into the next break by the blacks, from 18:11:40, it is the first one's
        // there too.
        val two = chain + SeparatedBreak(t(18, 12, 0)..t(18, 14, 30), t(18, 11, 40), sure = listOf(t(18, 12, 0)..t(18, 14, 30)))
        val through = listOf(t(18, 9, 36)..t(18, 11, 58))
        for (now in listOf(at(18, 8, 0), at(18, 10, 30), at(18, 11, 50), at(18, 12, 30), at(18, 14, 0))) {
            val ad = AdBreaks.guessedBreak(now, start, live, emptyList(), two, through)!!
            assertEquals(at(18, 6, 8) to at(18, 14, 30), ad.startMs to ad.endMs)
            assertEquals(t(18, 5, 10) - 45_000, ad.id)
        }
        // In a logo's break that is sure, skipped as the logo's from its first advert known:
        // what of them goes on past where that one is taken to end keeps the logo's id
        // where the logo went 45 s or more before their first advert, before the first black
        // less 45 s or after it.
        for (gone in listOf(t(18, 4, 0), t(18, 5, 16))) {
            val sure = listOf(Guess(gone..t(18, 11, 0), sure = true))
            val inLogo = AdBreaks.guessedBreak(at(18, 8, 0), start, live, sure, chain, on)!!
            assertFalse(inLogo.separated)
            assertEquals(gone to at(18, 10, 36), inLogo.id to inLogo.endMs)
            val tail = AdBreaks.guessedBreak(at(18, 10, 40), start, live, sure, chain, on)!!
            assertTrue(tail.separated)
            assertEquals(gone to at(18, 11, 42), tail.id to tail.endMs)
        }
    }

    @Test
    fun `live, the channel's own trailers that follow what aired before go with it`() {
        // M6 on 11 December 2026: blacks from 18:05:10, placed from their second at 18:06:08 to
        // the last advert's end they tell at 18:09:35, the pictures' landing at 18:12:00; an
        // advert aired before from 18:10:14 to 18:11:46, and after it the channel's trailers,
        // their mark on the pictures up to 18:12:12 (see PlacedBreaks.airedTrailers).
        val start = t(17, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(18, 40, 0)
        val placed = listOf(SeparatedBreak(t(18, 6, 8)..t(18, 9, 4), t(18, 5, 10), placed = t(18, 6, 8)..t(18, 9, 35), asked = t(18, 12, 0)))
        val logo = Guess(t(18, 5, 16)..t(18, 12, 24))
        val aired = listOf(t(18, 10, 14)..t(18, 11, 46))
        val trailers = listOf(t(18, 11, 42)..t(18, 12, 12))
        // Without them, what aired before is sure 4 s in from its end.
        val before = AdBreaks.guessedBreak(at(18, 10, 30), start, live, listOf(logo), placed, aired)!!
        assertEquals(at(18, 10, 18) to at(18, 11, 42), before.startMs to before.endMs)
        // With them, to their end, where a skip asked for in the break goes too.
        val further = AdBreaks.guessedBreak(at(18, 10, 30), start, live, listOf(logo), placed, aired, trailers)!!
        assertTrue(further.sure)
        assertEquals(before.id, further.id)
        assertEquals(at(18, 10, 18) to at(18, 12, 12), further.startMs to further.endMs)
        assertEquals(at(18, 12, 12), further.askedEndMs)
        assertEquals(at(18, 12, 12), AdBreaks.guessedBreak(at(18, 8, 0), start, live, listOf(logo), placed, aired, trailers)!!.askedEndMs)
        // Playback come to the end of what aired before with the trailers not read yet, the
        // break offered to its landing: sure on from there once they are.
        val unread = AdBreaks.guessedBreak(at(18, 11, 43), start, live, listOf(logo), placed, aired)!!
        assertFalse(unread.sure)
        assertEquals(at(18, 12, 0), unread.endMs)
        val read = AdBreaks.guessedBreak(at(18, 11, 43), start, live, listOf(logo), placed, aired, trailers)!!
        assertTrue(read.sure)
        assertEquals(at(18, 12, 12), read.endMs)
        // The break's own sure end stays where its blacks have it, the rest in between offered.
        val inIt = AdBreaks.guessedBreak(at(18, 8, 0), start, live, listOf(logo), placed, aired, trailers)!!
        assertTrue(inIt.sure)
        assertEquals(at(18, 9, 35), inIt.endMs)
        assertNull(AdBreaks.guessedBreak(at(18, 12, 13), start, live, emptyList(), placed, aired, trailers))
        // What aired before following on from the break's sure end, the break goes on with it
        // and its trailers.
        val on = listOf(t(18, 9, 36)..t(18, 11, 46))
        assertEquals(at(18, 12, 12), AdBreaks.guessedBreak(at(18, 8, 0), start, live, listOf(logo), placed, on, trailers)!!.endMs)
        // So after a break not placed: its chain, what aired before and the trailers, as one.
        val chain = listOf(SeparatedBreak(t(18, 6, 8)..t(18, 9, 4), t(18, 5, 10), sure = listOf(t(18, 6, 8)..t(18, 9, 35))))
        val joined = AdBreaks.guessedBreak(at(18, 8, 0), start, live, listOf(logo), chain, on, trailers)!!
        assertTrue(joined.sure)
        assertEquals(at(18, 6, 8) to at(18, 12, 12), joined.startMs to joined.endMs)
        // A break placed by a logo learnt faintly ends where it is placed, what aired before
        // and its trailers sure past that by themselves.
        val weak = listOf(placed[0].copy(weak = true, asked = null))
        val faint = AdBreaks.guessedBreak(at(18, 8, 0), start, live, listOf(logo), weak, on, trailers)!!
        assertFalse(faint.sure)
        assertEquals(at(18, 9, 35), faint.endMs)
        val past = AdBreaks.guessedBreak(at(18, 9, 45), start, live, emptyList(), weak, on, trailers)!!
        assertTrue(past.sure)
        assertEquals(at(18, 9, 40) to at(18, 12, 12), past.startMs to past.endMs)
        // And in no break at all.
        val alone = AdBreaks.guessedBreak(at(18, 10, 30), start, live, emptyList(), emptyList(), aired, trailers)!!
        assertTrue(alone.sure)
        assertEquals(at(18, 10, 18) to at(18, 12, 12), alone.startMs to alone.endMs)
        assertNull(AdBreaks.guessedBreak(at(18, 12, 8), start, live, emptyList(), emptyList(), aired, trailers))
    }

    @Test
    fun `live, where the logo is read back late no break by the logo is sure`() {
        val start = t(18, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(19, 30, 0)
        val sure = Guess(t(19, 1, 52)..t(19, 6, 42), sure = true)
        assertEquals(listOf(sure), AdBreaks.byLogo(listOf(sure), late = false))
        assertEquals(listOf(sure.copy(sure = false)), AdBreaks.byLogo(listOf(sure), late = true))
        // Blacks no black of which ends an advert, placed as by a logo learnt faintly to 19:06:30:
        // a sure break by the logo would be skipped unasked from their second black to its own end,
        // 24 s before the logo is back, which it alone tells; as it counts there, they are offered.
        val weak = listOf(SeparatedBreak(t(19, 2, 30)..t(19, 5, 40), t(19, 2, 0), placed = t(19, 2, 30)..t(19, 6, 30), weak = true))
        val skipped = AdBreaks.guessedBreak(at(19, 4, 0), start, live, listOf(sure), weak)!!
        assertTrue(skipped.sure)
        assertEquals(at(19, 6, 18), skipped.endMs)
        val offered = AdBreaks.guessedBreak(at(19, 4, 0), start, live, AdBreaks.byLogo(listOf(sure), late = true), weak)!!
        assertFalse(offered.sure)
        assertEquals(at(19, 6, 30), offered.askedEndMs)
    }

    @Test
    fun `live, where the logo is read back late the blacks are placed surely to an advert's end only`() {
        // Pictures 4 s apart from 0, the logo away from 200 to 396 s; blacks each an advert's slot
        // after the one before, the last at 380 s.
        val pictures = List(150) { i -> if (i in 50 until 100) Picture(i * 4_000L, 0.05, null, true) else Picture(i * 4_000L, 1.0, null, false) }
        val cut = listOf(216_000L, 231_500L, 252_000L, 272_500L, 293_000L, 323_500L, 344_000L, 364_500L, 380_000L)
        val found = SeparatedBreak(231_500L..364_500L, 216_000L)
        assertEquals(listOf(found.copy(placed = 216_000L..388_000L)), AdBreaks.liveSeparated(listOf(found), cut, pictures, channel = true, place = true, placing = true))
        assertEquals(listOf(found.copy(placed = 216_000L..380_000L, asked = 388_000L)), AdBreaks.liveSeparated(listOf(found), cut, pictures, channel = true, place = true, placing = true, late = true))
        // So are those four blacks make where the logo is away a while.
        val four = cut.take(4)
        val away = SeparatedBreak(231_500L..252_000L, 216_000L)
        assertEquals(listOf(away.copy(placed = 216_000L..388_000L)), AdBreaks.liveSeparated(emptyList(), four, pictures, channel = true, place = true, placing = true))
        assertEquals(listOf(away.copy(placed = 216_000L..272_500L, asked = 388_000L)), AdBreaks.liveSeparated(emptyList(), four, pictures, channel = true, place = true, placing = true, late = true))
    }

    @Test
    fun `live, a break the logo guesses surely is skipped unasked only from the first advert known in it`() {
        // 6ter, 8 December 2026: a banner beside the logo, learnt with it, taken off at 13:40:44, the
        // programme going on to 13:41:40, the adverts from 13:41:48, the logo back at 13:48:40.
        val start = t(13, 0, 0)
        fun at(h: Int, m: Int, s: Int) = t(h, m, s) - start
        val live = at(14, 30, 0)
        val sure = Guess(t(13, 40, 44)..t(13, 48, 40), sure = true)
        // Nothing known in it: offered all through, from where the logo went to 24 s before it is back.
        val alone = AdBreaks.guessedBreak(at(13, 41, 10), start, live, listOf(sure), emptyList())!!
        assertFalse(alone.sure)
        assertEquals(at(13, 40, 44) to at(13, 48, 16), alone.startMs to alone.endMs)
        assertEquals(t(13, 40, 44), alone.id)
        assertFalse(AdBreaks.guessedBreak(at(13, 46, 0), start, live, listOf(sure), emptyList())!!.sure)
        // An advert aired before from 13:42:10 to 13:42:40, sure 4 s in from either end: offered
        // before it, sure from it on, to the same end, as the same break.
        val aired = listOf(t(13, 42, 10)..t(13, 42, 40))
        assertFalse(AdBreaks.guessedBreak(at(13, 42, 12), start, live, listOf(sure), emptyList(), aired)!!.sure)
        val known = AdBreaks.guessedBreak(at(13, 42, 14), start, live, listOf(sure), emptyList(), aired)!!
        assertTrue(known.sure)
        assertEquals(at(13, 40, 44) to at(13, 48, 16), known.startMs to known.endMs)
        assertEquals(t(13, 40, 44), known.id)
        assertTrue(AdBreaks.guessedBreak(at(13, 46, 0), start, live, listOf(sure), emptyList(), aired)!!.sure)
        // Aired before only before the logo went: nothing known in it. Running on past where it went,
        // as adverts the logo was seen through: known from its start.
        assertFalse(AdBreaks.guessedBreak(at(13, 46, 0), start, live, listOf(sure), emptyList(), listOf(t(13, 39, 30)..t(13, 40, 30)))!!.sure)
        assertTrue(AdBreaks.guessedBreak(at(13, 40, 50), start, live, listOf(sure), emptyList(), listOf(t(13, 40, 20)..t(13, 41, 0)))!!.sure)
        // Blacks in it not placed, from their second black at 13:42:30, the first at 13:42:00: offered
        // from that first black, sure from their second, in them and after them, to the same end.
        val inBlacks = listOf(SeparatedBreak(t(13, 42, 30)..t(13, 47, 30), t(13, 42, 0)))
        val beforeBlacks = AdBreaks.guessedBreak(at(13, 42, 10), start, live, listOf(sure), inBlacks)!!
        assertFalse(beforeBlacks.sure)
        assertEquals(at(13, 42, 0), beforeBlacks.startMs)
        val inThem = AdBreaks.guessedBreak(at(13, 45, 0), start, live, listOf(sure), inBlacks)!!
        assertTrue(inThem.sure)
        assertEquals(at(13, 48, 16), inThem.endMs)
        assertTrue(AdBreaks.guessedBreak(at(13, 47, 40), start, live, listOf(sure), inBlacks)!!.sure)
        // Their first black before the logo went, their second after: from the second.
        val astride = listOf(SeparatedBreak(t(13, 41, 0)..t(13, 47, 30), t(13, 40, 30)))
        assertTrue(AdBreaks.guessedBreak(at(13, 41, 10), start, live, listOf(sure), astride)!!.sure)
        // Placed surely, they are their own break.
        val placedBlacks = listOf(SeparatedBreak(t(13, 42, 30)..t(13, 47, 30), t(13, 42, 0), placed = t(13, 42, 30)..t(13, 48, 0)))
        assertTrue(AdBreaks.guessedBreak(at(13, 45, 0), start, live, listOf(sure), placedBlacks)!!.separated)
        // Placed to end sooner than the logo tells, as where an advert's corner passes for it: from
        // there on to the logo's end (in the 38 places on five channels from 1 to 7 December 2026
        // adverts, or the channel's cards).
        val sooner = listOf(SeparatedBreak(t(13, 42, 30)..t(13, 45, 30), t(13, 42, 0), placed = t(13, 42, 30)..t(13, 46, 0)))
        val pastSooner = AdBreaks.guessedBreak(at(13, 46, 10), start, live, listOf(sure), sooner)!!
        assertTrue(pastSooner.sure)
        assertEquals(at(13, 48, 16), pastSooner.endMs)
        // Placed from its first black, not surely: from the second all the same.
        val weakly = listOf(SeparatedBreak(t(13, 42, 30)..t(13, 47, 30), t(13, 42, 0), placed = t(13, 42, 0)..t(13, 48, 0), weak = true))
        assertFalse(AdBreaks.guessedBreak(at(13, 42, 10), start, live, listOf(sure), weakly)!!.sure)
        assertTrue(AdBreaks.guessedBreak(at(13, 42, 30), start, live, listOf(sure), weakly)!!.sure)
        // From a later black after another break (see PlacedBreaks.parted), surely or not: offered
        // until there.
        for (weak in listOf(false, true)) {
            val later = listOf(SeparatedBreak(t(13, 42, 30)..t(13, 47, 30), t(13, 42, 0), placed = t(13, 43, 20)..t(13, 48, 0), weak = weak))
            val beforeLater = AdBreaks.guessedBreak(at(13, 43, 0), start, live, listOf(sure), later)!!
            assertFalse(beforeLater.sure)
            assertEquals(at(13, 42, 0), beforeLater.startMs)
            assertTrue(AdBreaks.guessedBreak(at(13, 43, 20), start, live, listOf(sure), later)!!.sure)
        }
        // So placed, but its second black before the logo went: it tells nothing of the logo's break,
        // which is offered past where it ends.
        val across = listOf(SeparatedBreak(t(13, 40, 30)..t(13, 45, 30), t(13, 40, 10), placed = t(13, 43, 20)..t(13, 46, 0)))
        assertTrue(AdBreaks.guessedBreak(at(13, 45, 0), start, live, listOf(sure), across)!!.sure)
        assertFalse(AdBreaks.guessedBreak(at(13, 46, 10), start, live, listOf(sure), across)!!.sure)
        // Their second black at 13:40:30, before the logo went, as in end credits on black: nothing
        // known by them, they are their own break, offered, and the logo's is after them.
        val early = listOf(SeparatedBreak(t(13, 40, 30)..t(13, 47, 30), t(13, 40, 10)))
        val inEarly = AdBreaks.guessedBreak(at(13, 41, 10), start, live, listOf(sure), early)!!
        assertTrue(inEarly.separated)
        assertFalse(inEarly.sure)
        assertFalse(AdBreaks.guessedBreak(at(13, 47, 40), start, live, listOf(sure), early)!!.sure)
        // Running on to 13:48:30, past where it is taken to end: skipped unasked no further, a skip
        // asked for in them going to their end as in their own break; before them, to where it is
        // taken to end. Their end not 2 s behind the live point yet, no further either.
        val longBlacks = listOf(SeparatedBreak(t(13, 42, 30)..t(13, 48, 30), t(13, 42, 0)))
        val inLong = AdBreaks.guessedBreak(at(13, 45, 0), start, live, listOf(sure), longBlacks)!!
        assertTrue(inLong.sure)
        assertEquals(at(13, 48, 16) to at(13, 48, 30), inLong.endMs to inLong.askedEndMs)
        assertEquals(at(13, 48, 16), AdBreaks.guessedBreak(at(13, 42, 10), start, live, listOf(sure), longBlacks)!!.askedEndMs)
        assertEquals(at(13, 48, 16), AdBreaks.guessedBreak(at(13, 45, 0), start, at(13, 48, 31), listOf(sure), longBlacks)!!.askedEndMs)
    }

    @Test
    fun `in a recording, a break the logo guesses surely is skipped unasked only from blacks in it`() {
        // Sure by the logo from 600 to 900 s, nothing else known: offered all through, to 32 s before
        // its end, never sure.
        val sure = Guess(600_000L..900_000L, sure = true)
        val alone = AdBreaks.recordingBreak(650_000L, listOf(sure), emptyList())!!
        assertFalse(alone.sure)
        assertEquals(600_000L to 868_000L, alone.startMs to alone.endMs)
        // Blacks in it from a first black at 640 s, the second at 660 s, to 840 s: offered from the
        // first, not sure before the second, sure past them to the same end.
        val blacks = listOf(SeparatedBreak(660_000L..840_000L, 640_000L))
        val before = AdBreaks.recordingBreak(650_000L, listOf(sure), blacks)!!
        assertFalse(before.sure)
        assertEquals(640_000L, before.startMs)
        val after = AdBreaks.recordingBreak(850_000L, listOf(sure), blacks)!!
        assertTrue(after.sure)
        assertEquals(868_000L, after.endMs)
        // In them, past their second black: the same, skipped to its end over them.
        val inThem = AdBreaks.recordingBreak(750_000L, listOf(sure), blacks)!!
        assertTrue(inThem.sure)
        assertEquals(868_000L to 868_000L, inThem.endMs to inThem.askedEndMs)
    }

    @Test
    fun `in a recording, a break by the blacks not placed is offered to their end, asked as far as the logo's`() {
        // Très très bon, S16 E30, as phone B found it on 27 November: the pictures and captions give
        // 1388.3 to 1736.3 s (sure) and 3152.3 to 3716.3 s, the blacks 1443.1 to 1706.9 s from a
        // first black at 1412.6 s and 3251.6 to 3679.5 s from one at 3231.1 s.
        val guesses = listOf(Guess(1_388_300L..1_736_300L, sure = true), Guess(3_152_300L..3_716_300L))
        val separated = listOf(SeparatedBreak(1_443_100L..1_706_900L, 1_412_600L), SeparatedBreak(3_251_600L..3_679_500L, 3_231_100L))
        assertNull(AdBreaks.recordingBreak(3_200_000L, guesses, separated))
        val byLogo = AdBreaks.recordingBreak(3_240_000L, guesses, separated)!!
        assertEquals(3_231_100L, byLogo.startMs)
        assertEquals(3_684_300L, byLogo.endMs)
        val byBlacks = AdBreaks.recordingBreak(3_300_000L, guesses, separated)!!
        assertTrue(byBlacks.separated)
        // Not placed by its pictures: offered, never skipped unasked.
        assertFalse(byBlacks.sure)
        assertEquals(3_679_500L, byBlacks.endMs)
        assertEquals(3_684_300L, byBlacks.askedEndMs)
        // In blacks not placed within the sure logo break, past their second black, that break is
        // sure and skipped unasked to where the logo's is taken to end, before the blacks do; a press
        // in them stops at their end, one before them where the logo's is taken to end: blacks not
        // placed are not run into.
        val first = AdBreaks.recordingBreak(1_500_000L, guesses, separated)!!
        assertTrue(first.sure)
        assertEquals(1_704_300L, first.endMs)
        assertEquals(1_706_900L, first.askedEndMs)
        val beforeFirst = AdBreaks.recordingBreak(1_420_000L, guesses, separated)!!
        assertFalse(beforeFirst.sure)
        assertEquals(1_704_300L, beforeFirst.endMs)
        assertEquals(1_704_300L, beforeFirst.askedEndMs)
        // A logo break with two by the blacks, the second running past where the logo's is taken to
        // end: asked in the first, as far as where the logo's is taken to end; the break itself ends
        // with the first.
        val two = listOf(SeparatedBreak(1_100_000L..1_250_000L, 1_080_000L), SeparatedBreak(1_400_000L..1_590_000L, 1_380_000L))
        val inFirst = AdBreaks.recordingBreak(1_200_000L, listOf(Guess(1_000_000L..1_600_000L)), two)!!
        assertEquals(1_250_000L, inFirst.endMs)
        assertEquals(1_568_000L, inFirst.askedEndMs)
    }

    @Test
    fun `in a recording, a break placed by its pictures runs from where the programme stops to where it comes back`() {
        // Côte Vermeille, S16 E28: the pictures and captions give 1240 to 1532 s, the blacks 1209 to
        // 1489 s from a first black at 1185.6 s, placed by the pictures from 1160 to 1528 s.
        val guesses = listOf(Guess(1_240_000L..1_532_000L))
        val placed = listOf(SeparatedBreak(1_209_000L..1_489_000L, 1_185_600L, placed = 1_160_000L..1_528_000L))
        assertNull(AdBreaks.recordingBreak(1_150_000L, guesses, placed))
        val card = AdBreaks.recordingBreak(1_161_000L, guesses, placed)!!
        assertTrue(card.separated && card.sure)
        assertEquals(1_160_000L, card.startMs)
        assertEquals(1_528_000L, card.endMs)
        assertEquals(1_528_000L, card.askedEndMs)
        assertEquals(1_160_000L, card.id)
        // Once the programme is back, the guess around it offers nothing more, though it was taken to
        // end later.
        val late = listOf(Guess(1_240_000L..1_600_000L))
        assertNull(AdBreaks.recordingBreak(1_529_000L, late, placed))
        assertEquals(1_528_000L, AdBreaks.recordingBreak(1_500_000L, late, placed)!!.askedEndMs)
    }

    @Test
    fun `in a recording, a break sure only to its blacks' end is offered on to where the programme comes back`() {
        val first = SeparatedBreak(1_200_000L..1_400_000L, 1_180_000L, placed = 1_190_000L..1_400_000L, asked = 1_900_000L)
        val guesses = listOf(Guess(1_190_000L..2_000_000L, sure = true))
        fun at(ms: Long, separated: List<SeparatedBreak> = listOf(first)) = AdBreaks.recordingBreak(ms, guesses, separated)
        val sure = at(1_300_000L)!!
        assertTrue(sure.sure && sure.skippable)
        assertEquals(1_400_000L to 1_900_000L, sure.endMs to sure.askedEndMs)
        // From its last moment on, the same break offered, though the logo guesses one there surely.
        for (ms in listOf(1_399_000L, 1_400_000L, 1_800_000L)) {
            val past = at(ms)!!
            assertTrue(past.skippable)
            assertFalse(past.sure)
            assertEquals(sure.id, past.id)
            assertEquals(1_900_000L to 1_900_000L, past.endMs to past.askedEndMs)
        }
        assertNull(at(1_900_000L))
        // Nothing of it sure, as where a show's logo stays on over some of it: offered all the same,
        // whole, what the logo guesses surely about it going no further than its start.
        val none = first.copy(placed = 1_190_000L..1_190_000L)
        for (ms in listOf(1_190_000L, 1_300_000L, 1_800_000L)) {
            val offered = at(ms, listOf(none))!!
            assertTrue(offered.skippable && offered.separated)
            assertFalse(offered.sure)
            assertEquals(1_190_000L to 1_900_000L, offered.startMs to offered.endMs)
        }
        assertNull(at(1_900_000L, listOf(none)))
        val lead = AdBreaks.recordingBreak(1_100_000L, listOf(Guess(1_000_000L..2_000_000L, sure = true)), listOf(SeparatedBreak(1_050_000L..1_110_000L, 1_030_000L), none))!!
        assertTrue(lead.sure)
        assertEquals(1_190_000L to 1_900_000L, lead.endMs to lead.askedEndMs)
        // Another placed in what is offered so is sure in its turn.
        val second = SeparatedBreak(1_620_000L..1_850_000L, 1_600_000L, placed = 1_610_000L..1_900_000L)
        assertEquals(sure.id, at(1_500_000L, listOf(first, second))!!.id)
        val next = at(1_700_000L, listOf(first, second))!!
        assertTrue(next.sure)
        assertEquals(1_610_000L to 1_900_000L, next.id to next.endMs)
        // Run into by what the logo guesses surely, it is sure no further.
        val unplaced = SeparatedBreak(1_050_000L..1_100_000L, 1_030_000L)
        val before = AdBreaks.recordingBreak(1_150_000L, listOf(Guess(1_000_000L..1_800_000L, sure = true)), listOf(unplaced, first))!!
        assertTrue(before.sure)
        assertEquals(1_400_000L to 1_900_000L, before.endMs to before.askedEndMs)
        // By what it guesses, not surely, offered as far as it is.
        assertEquals(1_900_000L, AdBreaks.recordingBreak(1_150_000L, listOf(Guess(1_000_000L..1_800_000L)), listOf(unplaced, first))!!.endMs)
        // A skip asked for in blacks not placed before it goes as far as one asked for in it.
        assertEquals(1_900_000L, AdBreaks.recordingBreak(1_070_000L, listOf(Guess(1_000_000L..1_800_000L)), listOf(unplaced, first))!!.askedEndMs)
    }

    @Test
    fun `a recording's break is offered before it begins, to where a skip asked for in it goes`() {
        val placed = SeparatedBreak(1_209_000L..1_489_000L, 1_185_600L, placed = 1_185_600L..1_489_000L, asked = 1_528_000L, offered = 1_140_000L)
        // The one before it, not offered sooner than it begins, hides nothing.
        fun coming(at: Long, s: SeparatedBreak = placed) = AdBreaks.comingBreak(at, listOf(SeparatedBreak(60_000L..200_000L, 50_000L, placed = 50_000L..200_000L), s))
        assertNull(coming(1_139_999L))
        for (at in listOf(1_140_000L, 1_185_599L)) assertEquals(AdBreak(1_140_000L, 1_528_000L, 1_140_000L, skippable = true, guessed = true, separated = true), coming(at))
        assertNull(coming(1_185_600L))
        // Sure to its end, and not offered sooner.
        assertEquals(1_489_000L, coming(1_140_000L, placed.copy(asked = null))!!.askedEndMs)
        assertNull(coming(1_185_599L, placed.copy(offered = null)))
        // The break playback is in is none the sooner for it.
        assertNull(AdBreaks.recordingBreak(1_185_599L, emptyList(), listOf(placed)))
        assertEquals(1_185_600L, AdBreaks.recordingBreak(1_185_600L, emptyList(), listOf(placed))!!.id)
    }

    @Test
    fun `in a recording, a skip asked in a break its pictures could not place stops where one they placed ends`() {
        // A guess across two breaks by the blacks, the pictures placing only the second: asked in the
        // first, the skip goes as far as where the programme comes back after the second, not to some
        // seconds before the end of the guess.
        val guesses = listOf(Guess(1_000_000L..2_000_000L))
        val separated = listOf(
            SeparatedBreak(1_100_000L..1_250_000L, 1_080_000L),
            SeparatedBreak(1_420_000L..1_580_000L, 1_400_000L, placed = 1_390_000L..1_600_000L),
        )
        val first = AdBreaks.recordingBreak(1_200_000L, guesses, separated)!!
        assertEquals(1_250_000L, first.endMs)
        assertEquals(1_600_000L, first.askedEndMs)
    }
}
