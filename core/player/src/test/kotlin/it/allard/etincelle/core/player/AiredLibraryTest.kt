// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiredLibraryTest {
    // Its own directory under the module's build one, emptied after each test: the files it made,
    // then itself.
    private val directory = File("build/aired-test-${System.nanoTime()}")

    @After
    fun clean() {
        directory.listFiles()?.forEach { if (it.isFile) it.delete() }
        directory.delete()
    }

    private val hour = 3_600_000L
    // On a frame, as what is learnt begins on one.
    private val now = System.currentTimeMillis() / 40 * 40

    private fun stretch(startMs: Long, count: Int, fill: Int = 100) = AiredBefore.Stretch(startMs, 40.0, ByteArray(count) { (fill + it % 50).toByte() })

    private fun kept() = AiredLibrary(directory, "600045").stretches()

    @Test
    fun `what is learnt is read back as it was`() {
        val library = AiredLibrary(directory, "600045")
        assertEquals(emptyList<AiredBefore.Stretch>(), library.stretches())
        assertTrue(library.learn(stretch(now - 2 * hour, 5_000)))
        assertTrue(library.learn(stretch(now - 3 * hour, 2_500, fill = 200)))
        val back = kept()
        assertEquals(listOf(now - 3 * hour, now - 2 * hour), back.map { it.startMs })
        assertEquals(listOf(40.0, 40.0), back.map { it.frameMs })
        assertArrayEquals(stretch(now - 3 * hour, 2_500, fill = 200).values, back[0].values)
        assertArrayEquals(stretch(now - 2 * hour, 5_000).values, back[1].values)
        // The file is named after the channel's letters and digits only.
        assertEquals(listOf("600045"), directory.list()!!.toList())
        AiredLibrary(directory, "../6/00.045").learn(stretch(now - hour, 300))
        assertEquals(3, kept().size)
    }

    @Test
    fun `the file of a channel that learnt nothing for three days is removed at the first read`() {
        AiredLibrary(directory, "600045").learn(stretch(now - 2 * hour, 500))
        AiredLibrary(directory, "600021").learn(stretch(now - 2 * hour, 500))
        AiredLibrary(directory, "600058").learn(stretch(now - 2 * hour, 500))
        assertTrue(File(directory, "600021").setLastModified(now - 73 * hour))
        assertTrue(File(directory, "600058").setLastModified(now - 71 * hour))
        assertEquals(1, kept().size)
        assertEquals(listOf("600045", "600058"), directory.list()!!.sorted())
        // Its own as well.
        assertTrue(File(directory, "600045").setLastModified(now - 73 * hour))
        assertEquals(0, kept().size)
        assertEquals(listOf("600058"), directory.list()!!.sorted())
    }

    @Test
    fun `the same time learnt again takes the place of what was kept of it, unless from sooner`() {
        val library = AiredLibrary(directory, "600045")
        library.learn(stretch(now - 2 * hour, 5_000))
        val version = library.version
        // As it was: nothing changes.
        library.learn(stretch(now - 2 * hour, 5_000))
        assertEquals(version, library.version)
        // Longer, from a little later: it alone is kept of that time.
        val later = now - 2 * hour + 8_000
        library.learn(stretch(later, 5_800, fill = 150))
        assertEquals(version + 1, library.version)
        assertEquals(listOf(later), kept().map { it.startMs })
        // From there, once more or less of its end is known: the same.
        library.learn(stretch(later, 5_700, fill = 150))
        library.learn(stretch(later, 6_000, fill = 150))
        assertEquals(version + 3, library.version)
        // From sooner, to its end or into it, as from within the programme before it: it stays.
        library.learn(stretch(later - 8_000, 6_200))
        library.learn(stretch(later - 39_960, 1_000))
        assertEquals(version + 3, library.version)
        assertEquals(listOf(later to 6_000), kept().map { it.startMs to it.values.size })
        // From sooner and on past its end: from there to that one.
        library.learn(stretch(later - 8_000, 6_300))
        assertEquals(version + 4, library.version)
        assertEquals(listOf(later), kept().map { it.startMs })
        assertArrayEquals(stretch(later - 8_000, 6_300).values.copyOfRange(200, 6_300), kept().single().values)
        // Up to where it begins, 25 frames a second, is another time.
        library.learn(stretch(later - 40_000, 1_000))
        assertEquals(listOf(later - 40_000, later), kept().map { it.startMs })
        // Over both, and on: from the later of the two.
        library.learn(stretch(later - 44_000, 7_500))
        assertEquals(listOf(later - 40_000 to 1_000, later to 6_400), kept().map { it.startMs to it.values.size })
        // Nothing is kept of nothing.
        library.learn(stretch(now - hour, 0))
        assertEquals(2, kept().size)
    }

    @Test
    fun `three days are kept, and no more than fits`() {
        val library = AiredLibrary(directory, "600045")
        library.learn(stretch(now - 80 * hour, 1_000))
        library.learn(stretch(now - 71 * hour, 1_000))
        assertEquals(2, library.stretches().size)
        // Read again now, the older of the two is too old.
        assertEquals(listOf(now - 71 * hour), kept().map { it.startMs })
        // One learnt 73 hours after another drops it.
        library.learn(stretch(now - 7 * hour, 1_000))
        assertEquals(listOf(now - 71 * hour, now - 7 * hour), library.stretches().map { it.startMs })
        library.learn(stretch(now + 2 * hour, 1_000))
        assertEquals(listOf(now - 7 * hour, now + 2 * hour), library.stretches().map { it.startMs })
        // 250 000 values at the most, the oldest going first.
        val full = AiredLibrary(directory, "full")
        for (k in 3 downTo 1) full.learn(stretch(now - 2 * k * hour, 100_000))
        assertEquals(listOf(now - 4 * hour, now - 2 * hour), full.stretches().map { it.startMs })
        assertEquals(2, AiredLibrary(directory, "full").stretches().size)
    }

    @Test
    fun `a file that is not what was written holds nothing`() {
        AiredLibrary(directory, "600045").learn(stretch(now - hour, 5_000))
        val file = File(directory, "600045")
        val whole = file.readBytes()
        file.writeBytes(whole.copyOf(whole.size - 100))
        assertEquals(0, kept().size)
        file.writeBytes(whole.copyOf().also { it[0] = 0 })
        assertEquals(0, kept().size)
        file.writeBytes(ByteArray(0))
        assertEquals(0, kept().size)
        // A length that is none, or more than fits.
        fun withLength(length: Int) = whole.copyOf().also { for (i in 0 until 4) it[24 + i] = (length ushr (24 - 8 * i)).toByte() }
        file.writeBytes(withLength(-1))
        assertEquals(0, kept().size)
        file.writeBytes(withLength(Int.MAX_VALUE))
        assertEquals(0, kept().size)
        file.writeBytes(whole)
        assertEquals(1, kept().size)
    }

    @Test
    fun `a break is learnt from its second black once placed, and again where it begins later or goes on`() {
        val found = SeparatedBreak(232_000L..368_000L, 216_000L, placed = 216_000L..388_000L)
        fun unlearnt(s: SeparatedBreak, atMs: Long, vararg learnt: Pair<Long, Long>, untilMs: Long = 2_000_000L) = AiredReader.unlearnt(listOf(s), mapOf(*learnt), atMs, untilMs)
        val adverts = listOf(232_000L..388_000L)
        val none = emptyList<LongRange>()
        assertEquals(adverts, unlearnt(found, 100_000L))
        assertEquals(listOf(248_000L..388_000L), unlearnt(found.copy(placed = 248_000L..388_000L), 100_000L))
        assertEquals(adverts, unlearnt(found, 100_000L, untilMs = 388_000L))
        assertEquals(none, unlearnt(found, 100_000L, untilMs = 387_999L))
        // Placed surely over none of them yet.
        assertEquals(none, unlearnt(found.copy(placed = 216_000L..232_000L), 100_000L))
        // Its blacks are read 8 minutes ahead of the playhead, away from the live point: placed closer
        // to that than they can be apart, it may go on, and is then learnt again only once it no longer can.
        assertEquals(adverts, unlearnt(found, 7_999L))
        assertEquals(none, unlearnt(found, 100_000L, 232_000L to 388_000L))
        assertEquals(adverts, unlearnt(found, 8_000L, 232_000L to 387_999L))
        assertEquals(none, unlearnt(found, 7_999L, 232_000L to 387_999L))
        // From sooner, once the break before it is not known any more: only where it goes on.
        assertEquals(none, unlearnt(found, 100_000L, 232_001L to 388_000L))
        assertEquals(adverts, unlearnt(found, 100_000L, 232_001L to 387_999L))
        // From later, once the break before it is known: again, less what is learnt from there.
        assertEquals(adverts, unlearnt(found, 100_000L, 231_999L to 400_000L))
        assertEquals(none, unlearnt(found, 100_000L, 231_999L to 400_000L, 232_000L to 388_000L))
        // Another break's, however old.
        assertEquals(adverts, unlearnt(found, 100_000L, 100_000L to 232_000L, 388_000L to 500_000L))
        assertEquals(adverts, unlearnt(found, 1_076_000L, 100_000L to 232_000L))
        // Its blacks are let go 16 minutes behind the playhead, up to 100 s apart: from then on it may
        // begin later for want of them.
        assertEquals(adverts, unlearnt(found, 1_075_999L, 231_999L to 400_000L))
        assertEquals(none, unlearnt(found, 1_076_000L, 231_999L to 400_000L))
        assertEquals(adverts, unlearnt(found, 1_075_999L, 232_000L to 387_999L))
        assertEquals(none, unlearnt(found, 1_076_000L, 232_000L to 387_999L))
        assertEquals(adverts, unlearnt(found, 1_076_000L))
        // Not so for want of those of another before it, taken for one with it at first.
        assertEquals(adverts, unlearnt(found, 1_075_999L, 1_000L to 400_000L))
    }

    @Test
    fun `a break is asked about from a minute before it, one placed surely only on either side of it`() {
        val found = SeparatedBreak(232_000L..368_000L, 216_000L)
        // Not placed: to three minutes past its blacks, or past where a faint logo placed it, and
        // never past what can be read yet.
        assertEquals(listOf(156_000L..548_000L), AiredReader.about(found, 900_000L))
        assertEquals(listOf(156_000L..568_000L), AiredReader.about(found.copy(placed = 232_000L..388_000L, weak = true), 900_000L))
        assertEquals(listOf(156_000L..400_000L), AiredReader.about(found, 400_000L))
        // Placed surely: what leads into it, to its second black or its first, and what follows on
        // from it for three minutes, none of it past what can be read yet.
        assertEquals(listOf(156_000L..232_000L, 388_000L..568_000L), AiredReader.about(found.copy(placed = 232_000L..388_000L), 900_000L))
        assertEquals(listOf(156_000L..216_000L, 388_000L..568_000L), AiredReader.about(found.copy(placed = 216_000L..388_000L), 900_000L))
        assertEquals(listOf(156_000L..232_000L, 388_000L..400_000L), AiredReader.about(found.copy(placed = 232_000L..388_000L), 400_000L))
        assertEquals(listOf(156_000L..232_000L), AiredReader.about(found.copy(placed = 232_000L..388_000L), 300_000L))
    }

    @Test
    fun `a break by the logo is asked about a minute either side of it, one given as sure only there`() {
        val unsure = Guess(100_000L..400_000L)
        assertEquals(listOf(40_000L..460_000L), AiredReader.aboutGuess(unsure, 1_000_000L))
        // None of it past where the live point allows, and nothing before any of it is there.
        assertEquals(listOf(40_000L..300_000L), AiredReader.aboutGuess(unsure, 300_000L))
        assertEquals(emptyList<LongRange>(), AiredReader.aboutGuess(unsure, 30_000L))
        // On a channel with blacks too, nothing of what a break by them placed surely holds,
        // which is known: what lies before it and after it, and between two of them.
        assertEquals(listOf(40_000L..150_000L, 380_000L..460_000L), AiredReader.aboutGuess(unsure, 1_000_000L, listOf(150_000L..380_000L)))
        assertEquals(listOf(40_000L..150_000L, 200_000L..250_000L, 380_000L..460_000L), AiredReader.aboutGuess(unsure, 1_000_000L, listOf(150_000L..200_000L, 250_000L..380_000L)))
        assertEquals(listOf(380_000L..460_000L), AiredReader.aboutGuess(unsure, 1_000_000L, listOf(0L..380_000L)))
        assertEquals(listOf(40_000L..150_000L), AiredReader.aboutGuess(unsure, 300_000L, listOf(150_000L..380_000L)))
        assertEquals(emptyList<LongRange>(), AiredReader.aboutGuess(unsure, 1_000_000L, listOf(0L..500_000L)))
        assertEquals(listOf(40_000L..460_000L), AiredReader.aboutGuess(unsure, 1_000_000L, listOf(460_000L..600_000L, 0L..40_000L)))
        // Skipped whole, so given as sure (see AdSkipper.guesses), only about where the logo went and
        // came back.
        val sure = Guess(100_000L..400_000L, sure = true)
        assertEquals(listOf(40_000L..100_000L, 340_000L..460_000L), AiredReader.aboutGuess(sure, 1_000_000L))
        assertEquals(listOf(40_000L..100_000L), AiredReader.aboutGuess(sure, 300_000L))
    }

    @Test
    fun `what the other channels kept is set against too, after this channel's own, as much as one channel keeps`() {
        AiredLibrary(directory, "600045").learn(stretch(now - 3 * hour, 1_000))
        AiredLibrary(directory, "600021").learn(stretch(now - 2 * hour, 2_000, fill = 150))
        // A file being written beside its own is not read.
        File(directory, "600058.new").writeBytes(File(directory, "600045").readBytes())
        val pp = AiredLibrary(directory, "600021")
        assertEquals(listOf(now - 2 * hour), pp.stretches().map { it.startMs })
        assertEquals(listOf(now - 3 * hour, now - 2 * hour), pp.all().map { it.startMs })
        // As much in all as one channel keeps, its own first, then the others' newest: here another's
        // newer one too big for what is left, and with it the older ones.
        AiredLibrary(directory, "600058").learn(stretch(now - hour, 248_500))
        val again = AiredLibrary(directory, "600021")
        assertEquals(listOf(now - 2 * hour), again.all().map { it.startMs })
        // What it learns since counts at once, the others as read first.
        again.learn(stretch(now - hour / 2, 500))
        assertEquals(listOf(now - 2 * hour, now - hour / 2), again.all().map { it.startMs })
        // Without its own, the others' newest, as much as fits.
        assertEquals(listOf(now - hour, now - hour / 2), AiredLibrary(directory, "600137").all().map { it.startMs })
    }
}
