// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdSkipperTest {
    // A recording with three breaks placed by its pictures, each sure, the second 5 s after the
    // first as two runs of the same adverts are, in a player ready to play that goes where it is
    // sought to and tells its listener so, as a real one does; and the screen that looks at it. The
    // first is offered from [offered], when given.
    private class Screen(skip: SkipAds, offered: Long? = null, live: Boolean = false) {
        var at = 0L
        var now = 1_000_000L
        val skipper = AdSkipper(skip) { now }.apply {
            recordedSeparated(listOf(FIRST, SECOND, THIRD).map { SeparatedBreak(it, it.first, placed = it, offered = offered.takeIf { _ -> it == FIRST }) })
        }
        val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getPlaybackState" -> Player.STATE_READY
                "isCurrentMediaItemLive" -> live
                "getCurrentTimeline" -> Timeline.EMPTY
                "getCurrentPosition" -> at
                "seekTo" -> seek(args[0] as Long)
                else -> null
            }
        } as Player
        private val window = Timeline.Window()

        fun seek(to: Long) {
            val from = at
            at = to
            skipper.onPositionDiscontinuity(info(from), info(to), Player.DISCONTINUITY_REASON_SEEK)
        }

        // Playback is at [to], [after] ms later, and the screen looks.
        fun look(to: Long, after: Long = 1_000L): AdBreak? {
            at = to
            now += after
            return skipper.tick(player, window)
        }

        fun ask() = skipper.skip(player, window)

        private fun info(ms: Long) = Player.PositionInfo(null, 0, null, null, 0, ms, ms, C.INDEX_UNSET, C.INDEX_UNSET)
    }

    @Test
    fun `a sure break played into is skipped, one gone back into left to the button with what follows it`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(99_000L))
        assertNull(screen.look(FIRST.first + 500L))
        assertEquals(FIRST.last, screen.at)
        // Gone back into, it is offered and playback left where it is, as is the one that follows
        // it though begun after where the viewer went back to.
        screen.now += 60_000L
        screen.seek(150_000L)
        assertEquals(FIRST.first, screen.look(150_000L)?.id)
        assertEquals(FIRST.first, screen.look(151_000L)?.id)
        assertNull(screen.look(FIRST.last - 500L))
        assertEquals(SECOND.first, screen.look(SECOND.first + 1_000L, after = 6_500L)?.id)
        assertEquals(SECOND.first + 1_000L, screen.at)
        // Taken forward by the viewer, what began after where they went back to is skipped again.
        screen.seek(SECOND.first + 2_000L)
        assertNull(screen.look(SECOND.first + 3_000L))
        assertEquals(SECOND.last, screen.at)
        // And a break come to later by playing.
        assertNull(screen.look(THIRD.first + 500L, after = 300_000L))
        assertEquals(THIRD.last, screen.at)
    }

    @Test
    fun `a rewind counts from where it lands, though the screen looks again only later`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(300_000L))
        screen.now += 60_000L
        // Back into the programme before the first break, then played on into it with the screen
        // not looking, as the phone's while the app is left: played into, it is skipped.
        screen.seek(50_000L)
        assertNull(screen.look(FIRST.first + 500L, after = 51_000L))
        assertEquals(FIRST.last, screen.at)
        // Back into it, it is offered when the screen looks, wherever playback is by then.
        screen.seek(300_000L)
        screen.seek(150_000L)
        assertEquals(FIRST.first, screen.look(180_000L, after = 30_000L)?.id)
        assertEquals(180_000L, screen.at)
        // As is the run that follows it, the screen looking only once playback is there.
        screen.seek(300_000L)
        screen.seek(150_000L)
        assertEquals(SECOND.first, screen.look(SECOND.first + 25_000L, after = 80_000L)?.id)
        assertEquals(SECOND.first + 25_000L, screen.at)
        // But not a break begun long after them.
        screen.seek(300_000L)
        screen.seek(150_000L)
        assertNull(screen.look(THIRD.first + 500L, after = 450_000L))
        assertEquals(THIRD.last, screen.at)
    }

    @Test
    fun `the adverts that follow a break gone back into are told by the stream's time, not the clock's`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(300_000L))
        screen.now += 60_000L
        screen.seek(150_000L)
        assertEquals(FIRST.first, screen.look(150_500L)?.id)
        // The screen not looking for 80 s, as the phone's while the app is left, or playback
        // paused between the two runs.
        assertEquals(SECOND.first, screen.look(SECOND.first + 25_000L, after = 80_000L)?.id)
        // Back between the two runs after some time in the programme.
        assertNull(screen.look(290_000L, after = 30_000L))
        screen.seek(202_000L)
        assertNull(screen.look(203_000L))
        assertEquals(SECOND.first, screen.look(SECOND.first + 500L, after = 2_500L)?.id)
        assertEquals(SECOND.first + 500L, screen.at)
        // But a break begun long after them is skipped.
        assertNull(screen.look(THIRD.first + 500L, after = 400_000L))
        assertEquals(THIRD.last, screen.at)
    }

    @Test
    fun `a rewind out of the adverts gives the break played into next back to the setting`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(300_000L))
        screen.now += 60_000L
        screen.seek(150_000L)
        assertEquals(FIRST.first, screen.look(150_500L)?.id)
        // Back within the adverts, to where nothing is found between two runs of them, the hold
        // stays for the next run.
        assertEquals(SECOND.first, screen.look(SECOND.first + 500L, after = 2_000L)?.id)
        screen.seek(202_000L)
        assertNull(screen.look(203_000L))
        assertEquals(SECOND.first, screen.look(SECOND.first + 500L, after = 2_000L)?.id)
        assertEquals(SECOND.first + 500L, screen.at)
        // Back to the programme well before them, then played into them: skipped.
        screen.seek(85_000L)
        assertNull(screen.look(86_000L))
        assertNull(screen.look(FIRST.first + 500L, after = 14_500L))
        assertEquals(FIRST.last, screen.at)
        // Gone back into the second run only, and back again to between the two: still offered.
        assertNull(screen.look(300_000L, after = 60_000L))
        screen.seek(SECOND.first + 500L)
        assertEquals(SECOND.first, screen.look(SECOND.first + 500L)?.id)
        screen.seek(202_000L)
        assertNull(screen.look(203_000L))
        assertEquals(SECOND.first, screen.look(SECOND.first + 500L, after = 2_000L)?.id)
        assertEquals(SECOND.first + 500L, screen.at)
    }

    @Test
    fun `a seek forward within a break gone back into gives the next back to the setting`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(300_000L))
        screen.now += 60_000L
        screen.seek(150_000L)
        assertEquals(FIRST.first, screen.look(150_500L)?.id)
        screen.seek(180_000L)
        assertEquals(FIRST.first, screen.look(180_500L)?.id)
        assertEquals(180_500L, screen.at)
        assertNull(screen.look(SECOND.first + 500L, after = 25_000L))
        assertEquals(SECOND.last, screen.at)
    }

    @Test
    fun `the button takes playback past a break gone back into and gives the next back to the setting`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(300_000L))
        screen.now += 60_000L
        screen.seek(150_000L)
        assertEquals(FIRST.first, screen.look(150_500L)?.id)
        screen.ask()
        assertEquals(FIRST.last, screen.at)
        assertNull(screen.look(SECOND.first + 500L, after = 5_500L))
        assertEquals(SECOND.last, screen.at)
    }

    @Test
    fun `a seek back as the stream loads, or the screen's own, is not the viewer's`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(300_000L))
        // Less than 5 s after the stream was first seen ready.
        screen.seek(150_000L)
        assertNull(screen.look(150_500L))
        assertEquals(FIRST.last, screen.at)
        // Later, when the screen says the seek was its own.
        screen.now += 60_000L
        screen.seek(150_000L)
        screen.skipper.ownSeek()
        assertNull(screen.look(150_500L))
        assertEquals(FIRST.last, screen.at)
        // And as the stream is loaded again, after an error.
        screen.now += 60_000L
        screen.skipper.onPlaybackStateChanged(Player.STATE_IDLE)
        assertNull(screen.look(300_000L))
        screen.seek(150_000L)
        assertNull(screen.look(150_500L))
        assertEquals(FIRST.last, screen.at)
    }

    @Test
    fun `a stream loaded again while the screen does not look still tells the viewer's rewinds`() {
        val screen = Screen(SkipAds.SURE)
        assertNull(screen.look(300_000L))
        screen.skipper.onPlaybackStateChanged(Player.STATE_IDLE)
        screen.now += 1_000L
        screen.skipper.onPlaybackStateChanged(Player.STATE_READY)
        screen.now += 60_000L
        screen.seek(150_000L)
        assertEquals(FIRST.first, screen.look(180_000L, after = 30_000L)?.id)
        assertEquals(180_000L, screen.at)
    }

    @Test
    fun `with nothing skipped unasked a break is offered and the button skips it`() {
        val screen = Screen(SkipAds.OFF)
        assertEquals(FIRST.first, screen.look(FIRST.first + 500L)?.id)
        assertEquals(FIRST.first + 500L, screen.at)
        screen.ask()
        assertEquals(FIRST.last, screen.at)
    }

    @Test
    fun `a break a recording comes to is offered, and skipped unasked only from where it begins`() {
        for (skip in listOf(SkipAds.SURE, SkipAds.ALL)) {
            val screen = Screen(skip, offered = 60_000L)
            assertNull(screen.look(59_999L))
            for (at in listOf(60_000L, FIRST.first - 1L)) {
                assertEquals(60_000L, screen.look(at)?.id)
                assertEquals(at, screen.at)
            }
            assertNull(screen.look(FIRST.first))
            assertEquals(FIRST.last, screen.at)
            // Gone back to there is not gone back into it: it is skipped again.
            screen.now += 60_000L
            screen.seek(70_000L)
            assertEquals(60_000L, screen.look(70_000L)?.id)
            assertNull(screen.look(FIRST.first))
            assertEquals(FIRST.last, screen.at)
        }
        // The button skips it from there, whatever the settings.
        for (skip in SkipAds.entries) {
            val screen = Screen(skip, offered = 60_000L)
            assertEquals(60_000L, screen.look(60_000L)?.id)
            screen.ask()
            assertEquals(FIRST.last, screen.at)
        }
        // A live stream comes to none of a recording's.
        assertNull(Screen(SkipAds.OFF, offered = 60_000L, live = true).look(60_000L))
        // In one the logo guesses, up to 98 s, before the one by the blacks begins: the button stays,
        // and goes as far as in that one throughout.
        for (at in listOf(60_000L, 80_000L, 96_999L, 97_000L, 98_000L, 99_999L)) {
            val screen = Screen(SkipAds.OFF)
            screen.skipper.recorded(listOf(Guess(70_000L..130_000L)))
            screen.skipper.recordedSeparated(listOf(SeparatedBreak(110_000L..200_000L, 75_000L, placed = 100_000L..200_000L, offered = 60_000L)))
            assertNotNull(screen.look(at))
            screen.ask()
            assertEquals(200_000L, screen.at)
        }
        // So in one by the blacks, left to the button on past them.
        val screen = Screen(SkipAds.OFF)
        screen.skipper.recordedSeparated(
            listOf(
                SeparatedBreak(110_000L..150_000L, 100_000L, placed = 100_000L..150_000L, asked = 240_000L),
                SeparatedBreak(265_000L..300_000L, 250_000L, placed = 250_000L..300_000L, offered = 200_000L),
            ),
        )
        assertNotNull(screen.look(210_000L))
        screen.ask()
        assertEquals(300_000L, screen.at)
    }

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
    fun `a break gone back into stays so with those begun within ten seconds of its end`() {
        val back = GoneBack()
        // Nothing gone back into before the viewer goes back, in a recording or live.
        assertFalse(back.into(100L, 1_000L, live = false))
        assertFalse(back.into(100L, 1_000L, live = true))
        // Back to 150: a break begun there or before was gone back into, one begun after was not.
        back.to(150L, live = true)
        assertFalse(back.into(200L, 1_000L, live = true))
        assertTrue(back.into(150L, 1_000L, live = true))
        // From there on, so is one begun up to 10 s after it ended, though begun after where the
        // viewer went back to, and one begun as little after that, however long playback took to
        // get there, paused or played on with nothing looking.
        assertTrue(back.into(11_000L, 20_000L, live = true))
        assertTrue(back.into(30_000L, 40_000L, live = true))
        // Not one begun later: it is told by where it began, as the next one is.
        assertFalse(back.into(50_001L, 60_000L, live = true))
        assertTrue(back.into(100L, 1_000L, live = true))
        // Nor once a seek took playback forward, the viewer's or the button's.
        back.forward()
        assertFalse(back.into(11_000L, 20_000L, live = true))
        assertTrue(back.into(100L, 1_000L, live = true))
        // Taken forward within one begun before where the viewer went back to, it still is one
        // gone back into, but not one that follows it.
        assertFalse(back.into(1_500L, 2_000L, live = true))
        // Nor once the viewer went back to more than 10 s before the first of the breaks it was
        // found in since, into the programme: the next is told by where it began. As little
        // before it is within the adverts, as between two of them.
        back.forward()
        back.to(30_000L, live = true)
        assertTrue(back.into(20_000L, 21_000L, live = true))
        back.to(10_000L, live = true)
        assertTrue(back.into(25_000L, 26_000L, live = true))
        back.to(9_999L, live = true)
        assertFalse(back.into(25_000L, 26_000L, live = true))
        assertTrue(back.into(150L, 1_000L, live = true))
        // A time of day and a position in a recording are not set against each other.
        back.forward()
        assertFalse(back.into(100L, 1_000L, live = false))
        back.to(150L, live = false)
        assertTrue(back.into(100L, 1_000L, live = false))
        back.forward()
        assertFalse(back.into(100L, 1_000L, live = true))
        // The screen's own seek back is no choice of the viewer's.
        back.to(150L, live = true)
        assertTrue(back.into(100L, 1_000L, live = true))
        back.own()
        assertFalse(back.into(100L, 1_000L, live = true))
        assertFalse(back.into(5_000L, 6_000L, live = true))
    }

    private companion object {
        val FIRST = 100_000L..200_000L
        val SECOND = 205_000L..260_000L
        val THIRD = 600_000L..700_000L
    }
}
