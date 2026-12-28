// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.util.Random
import java.util.TreeMap
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiredBeforeTest {
    // Frame sizes as a stream has them: a P frame of a size that wanders with the pictures, then
    // three B frames a third of it, each a little off; `seed` is the pictures, `encoding` how
    // they came out this time.
    private fun frames(seed: Long, count: Int, encoding: Long): IntArray {
        val pictures = Random(seed)
        val noise = Random(encoding)
        var level = 9.0
        return IntArray(count) { i ->
            if (i % 4 == 0) level = (level + pictures.nextGaussian() * 0.25).coerceIn(7.0, 11.0)
            val size = Math.exp(level) * (if (i % 4 == 0) 1.0 else 0.33) * (1 + noise.nextGaussian() * 0.03)
            size.toInt().coerceAtLeast(40)
        }
    }

    private fun stretch(startMs: Long, sizes: IntArray) = AiredBefore.Stretch(startMs, 40.0, AiredBefore.values(sizes.toList().chunked(96).map { it.toIntArray() }))

    // What aired before in `query` by `library`, every window of it asked about, as the reader
    // keeps it.
    private fun aired(query: AiredBefore.Stretch, library: List<AiredBefore.Stretch>): List<LongRange> {
        val windows = TreeMap<Long, List<AiredBefore.Hit>>()
        for (at in AiredBefore.starts(query)) windows[AiredBefore.timeOf(query, at)] = AiredBefore.hits(query, at, library)
        return AiredBefore.runs(windows, query.frameMs).filter { AiredBefore.same(it, listOf(query), library) }.map { it.span }
    }

    @Test
    fun `a value is the logarithm of four frames in a row, the key frame as a P frame`() {
        // 96 frames of 1000 bytes behind a key frame of 50000: every four sum to 4000.
        val segment = IntArray(96) { if (it == 0) 50_000 else 1_000 }
        val values = AiredBefore.values(listOf(segment, segment))
        assertEquals(2 * 96 - 3, values.size)
        assertTrue(values.all { (it.toInt() and 0xFF) == Math.round(Math.log(4001.0) * 16).toInt() })
        // The median of the six P frames after it, four apart: 3000 here, of 1000, 2000, 3000 (twice),
        // 4000 and 5000.
        val p = IntArray(96) { 1_000 }
        intArrayOf(1_000, 2_000, 3_000, 3_000, 4_000, 5_000).forEachIndexed { i, size -> p[4 + 4 * i] = size }
        p[0] = 90_000
        assertEquals(Math.round(Math.log(3000.0 + 3000 + 1) * 16).toInt(), AiredBefore.values(listOf(p))[0].toInt() and 0xFF)
        assertArrayEquals(ByteArray(0), AiredBefore.values(listOf(intArrayOf(1, 2, 3))))
        // A size a stream gives as under nothing counts as nothing, whatever it is.
        val odd = IntArray(96) { if (it % 7 == 0) Int.MIN_VALUE + it else Int.MAX_VALUE }
        assertEquals(93, AiredBefore.values(listOf(odd)).size)
        assertEquals(0, AiredBefore.values(listOf(IntArray(96) { -5 }))[10].toInt())
    }

    @Test
    fun `what aired before is found where it airs again, encoded anew, and nothing else`() {
        // An advert of 20 s (500 frames) inside an earlier break, then again in other pictures, 37
        // frames off the segments it had.
        val advert = frames(7, 500, 1)
        val again = frames(7, 500, 2)
        val library = stretch(1_000_000_000_000L, frames(1, 1000, 3) + advert + frames(2, 1000, 4))
        val query = stretch(1_000_003_600_000L, frames(3, 1237, 5) + again + frames(4, 1500, 6))
        val found = aired(query, listOf(library))
        assertEquals(1, found.size)
        val from = 1_000_003_600_000L + 1237 * 40
        // Within a window of its ends, and no further out than that.
        assertTrue("begins ${found[0].first - from} ms off", found[0].first in from - 4_000..from + 1_000)
        assertTrue("ends ${found[0].last - (from + 20_000)} ms off", found[0].last in from + 19_000..from + 24_000)
        // Other pictures aired nowhere before.
        assertEquals(emptyList<LongRange>(), aired(stretch(1_000_003_600_000L, frames(5, 4000, 7)), listOf(library)))
        // A stretch whose frames are not as long is not compared.
        val slower = AiredBefore.Stretch(library.startMs, 20.0, library.values)
        assertEquals(emptyList<LongRange>(), aired(query, listOf(slower)))
        // Nor one of its own time, which it is alike: kept of this very airing, it aired once.
        assertEquals(emptyList<LongRange>(), aired(query, listOf(query)))
        val itself = AiredBefore.Stretch(query.startMs + 1237 * 40, 40.0, query.values.copyOfRange(1237, 1737))
        assertEquals(emptyList<LongRange>(), aired(query, listOf(itself)))
        assertEquals(1, aired(query, listOf(itself, library)).size)
    }

    // Where `window` fits best in `stretch` and how alike the two are there, every position summed
    // whole: what the search found before it left any early.
    private fun whole(stretch: AiredBefore.Stretch, window: AiredBefore.Window): Pair<Int, Double>? {
        val length = window.values.size
        val numbers = FloatArray(stretch.values.size) { (stretch.values[it].toInt() and 0xFF).toFloat() }
        val sums = DoubleArray(numbers.size + 1).also { for (i in numbers.indices) it[i + 1] = it[i] + numbers[i] }
        val squares = DoubleArray(numbers.size + 1).also { for (i in numbers.indices) it[i + 1] = it[i] + numbers[i] * numbers[i] }
        var most = -2.0
        var where = -1
        for (at in 0..numbers.size - length) {
            val sum = sums[at + length] - sums[at]
            val own = squares[at + length] - squares[at] - sum * sum / length
            if (own < 0.5 * length) continue
            var dot = 0f
            for (i in 0 until length) dot += window.values[i] * numbers[at + i]
            val alike = dot / (window.swing * Math.sqrt(own))
            if (alike > most) {
                most = alike
                where = at
            }
        }
        return if (where < 0) null else where to most
    }

    @Test
    fun `leaving a position early finds what summing each whole does`() {
        // Earlier breaks that hold the adverts of the one asked about, encoded otherwise, between
        // other pictures, one of them twice, and a stretch that holds none of them.
        val adverts = List(4) { frames(100L + it, 500, 1) }
        val again = List(4) { frames(100L + it, 500, 2) }
        val library = listOf(
            stretch(0, frames(1, 900, 1) + again[0] + frames(2, 700, 1) + again[1] + again[0]),
            stretch(4_000_000, again[2] + frames(3, 1_500, 1) + again[3]),
            stretch(8_000_000, frames(4, 3_000, 1)),
        )
        val query = stretch(20_000_000, frames(5, 600, 1) + adverts[0] + adverts[1] + frames(6, 400, 1) + adverts[2] + adverts[3])
        var found = 0
        for (at in AiredBefore.starts(query)) {
            val window = query.window(at, AiredBefore.window(query.frameMs)) ?: continue
            for (other in library) {
                val all = whole(other, window)?.takeIf { it.second >= AiredBefore.ALIKE }
                assertEquals(all, other.best(window, AiredBefore.ALIKE))
                if (all != null) found++
            }
        }
        // Each advert is found, window after window, where it aired.
        assertTrue(found > 4 * 12)
        // Whatever is asked for: all that is alike at all, or only the same values.
        val window = query.window(600, 100)!!
        for (least in doubleArrayOf(-1.0, 0.0, 0.5, 0.999)) {
            for (other in library) assertEquals(whole(other, window)?.takeIf { it.second >= least }, other.best(window, least))
        }
        // However long the window is, a frame rate or another: not always so many times four.
        var compared = 0
        for (length in intArrayOf(5, 95, 97, 98, 101, 120, 240)) {
            for (at in 0..900 step 60) {
                val other = query.window(at, length) ?: continue
                compared++
                for (stretch in library) for (least in doubleArrayOf(-1.0, AiredBefore.ALIKE)) {
                    assertEquals(whole(stretch, other)?.takeIf { it.second >= least }, stretch.best(other, least))
                }
            }
        }
        assertTrue(compared > 7 * 14)
        // Shorter than the window: nowhere.
        assertEquals(null, stretch(0, frames(7, 60, 1)).best(window, AiredBefore.ALIKE))
    }

    // The runs of `query` by every window set against the whole library, then by one in RUN and the
    // others led by those, over the windows of it within `asked`.
    private fun both(query: AiredBefore.Stretch, library: List<AiredBefore.Stretch>, asked: LongRange): Pair<List<AiredBefore.Run>, List<AiredBefore.Run>> {
        val all = TreeMap<Long, List<AiredBefore.Hit>>()
        val led = TreeMap<Long, List<AiredBefore.Hit>>()
        val windows = AiredBefore.starts(query).filter { AiredBefore.timeOf(query, it) in asked }
        val (first, others) = windows.partition { AiredBefore.leads(query, it) == listOf(it) }
        for (at in windows) all[AiredBefore.timeOf(query, at)] = AiredBefore.hits(query, at, library)
        for (at in first) led[AiredBefore.timeOf(query, at)] = AiredBefore.hits(query, at, library)
        val known = TreeMap(led)
        for (at in others) {
            val by = AiredBefore.leads(query, at).flatMap { known[AiredBefore.timeOf(query, it)].orEmpty() }
            led[AiredBefore.timeOf(query, at)] = AiredBefore.hits(query, at, library, by)
        }
        return AiredBefore.runs(all, query.frameMs) to AiredBefore.runs(led, query.frameMs)
    }

    @Test
    fun `one window in a run set against all of the library finds what every one does`() {
        fun told(runs: List<AiredBefore.Run>) = runs.map { Triple(it.span, it.stretch, it.shiftMs) }.toSet()
        var found = 0
        for (seed in 0L until 12) {
            // Adverts of 7 to 30 s, some aired twice in the same earlier break, in other pictures.
            val random = Random(seed)
            val count = IntArray(5) { 175 + random.nextInt(575) }
            fun advert(k: Int, encoding: Long) = frames(100 * seed + k, count[k], encoding)
            fun other(k: Int) = frames(100 * seed + 50 + k, 200 + random.nextInt(700), 1)
            val library = listOf(
                stretch(0, other(0) + advert(0, 2) + advert(1, 2) + other(1) + advert(0, 3)),
                stretch(4_000_000, advert(2, 2) + other(2) + advert(3, 2) + advert(2, 3)),
                stretch(8_000_000, other(3) + other(4) + advert(1, 3)),
            )
            val query = stretch(20_000_000L + 40 * random.nextInt(500), other(5) + advert(0, 1) + advert(1, 1) + other(6) + advert(2, 1) + advert(3, 1) + advert(4, 1) + other(7))
            // Asked about whole, or from and to anywhere in it.
            val from = query.startMs + random.nextInt(40_000)
            for (asked in listOf(query.startMs..query.endMs, from..from + 20_000 + random.nextInt(60_000))) {
                val (all, led) = both(query, library, asked)
                assertEquals(told(all), told(led))
                found += all.size
            }
        }
        assertTrue("$found runs", found > 60)
    }

    @Test
    fun `the windows that lead are the same ones however far the stretch was read`() {
        val sizes = frames(9, 96 * 20, 1)
        val whole = stretch(1_000_000_003_840L, sizes)
        val later = stretch(1_000_000_003_840L + 3_840, sizes.copyOfRange(96, sizes.size))
        fun leading(s: AiredBefore.Stretch) = AiredBefore.starts(s).filter { AiredBefore.leads(s, it) == listOf(it) }.map { AiredBefore.timeOf(s, it) }
        val times = leading(whole)
        assertTrue(times.size >= 10 && times.zipWithNext().all { (a, b) -> b - a == 6_000L })
        assertEquals(times.filter { it >= later.startMs }, leading(later))
        // Every other one has one on each side of it, a run's length apart.
        for (at in AiredBefore.starts(whole)) {
            val leads = AiredBefore.leads(whole, at)
            if (leads != listOf(at)) assertTrue(leads.size == 2 && at in leads[0]..leads[1] && leads[1] - leads[0] == 150)
        }
    }

    @Test
    fun `a still picture is like nothing`() {
        val still = stretch(1_000_000_000_000L, IntArray(2000) { if (it % 4 == 0) 9_000 else 3_000 })
        assertEquals(emptyList<LongRange>(), aired(still, listOf(stretch(1_000_090_000_000L, IntArray(2000) { if (it % 4 == 0) 9_000 else 3_000 }))))
    }

    @Test
    fun `windows begin on the same frames however far the stretch was read`() {
        val sizes = frames(9, 96 * 20, 1)
        val whole = stretch(1_000_000_003_840L, sizes)
        val later = stretch(1_000_000_003_840L + 3_840, sizes.copyOfRange(96, sizes.size))
        val a = AiredBefore.starts(whole).map { AiredBefore.timeOf(whole, it) }
        val b = AiredBefore.starts(later).map { AiredBefore.timeOf(later, it) }
        assertTrue(a.all { it % 1_000 == 0L })
        assertEquals(a.filter { it >= b.first() }, b)
    }

    @Test
    fun `a run is six windows in a row at one shift`() {
        fun windows(vararg hits: Pair<Long, Long?>) = TreeMap<Long, List<AiredBefore.Hit>>().apply {
            for ((atMs, shift) in hits) this[atMs] = if (shift == null) emptyList() else listOf(AiredBefore.Hit(1, shift))
        }
        fun spans(windows: TreeMap<Long, List<AiredBefore.Hit>>) = AiredBefore.runs(windows, 40.0).map { it.span }
        val six: List<Pair<Long, Long?>> = (0L until 6).map { it * 1_000 to 500_000L }
        assertEquals(listOf(0L..9_000L), spans(windows(*six.toTypedArray())))
        assertEquals(emptyList<LongRange>(), spans(windows(*six.drop(1).toTypedArray())))
        // Two frames off the first's shift goes on, three does not; nor does a window missing, or
        // one that hit nothing.
        assertEquals(listOf(0L..9_000L), spans(windows(*six.dropLast(1).toTypedArray(), 5_000L to 500_080L)))
        assertEquals(emptyList<LongRange>(), spans(windows(*six.dropLast(1).toTypedArray(), 5_000L to 500_121L)))
        assertEquals(emptyList<LongRange>(), spans(windows(*(six.take(3) + six.drop(3).map { it.first + 1_000 to it.second }).toTypedArray())))
        assertEquals(emptyList<LongRange>(), spans(windows(*(six.take(3) + (3_000L to null) + six.drop(3).map { it.first + 1_000 to it.second }).toTypedArray())))
        // Two stretches hit by the same windows each make their own run, with the stretch and the
        // shift of its first window.
        val both = TreeMap<Long, List<AiredBefore.Hit>>()
        for (k in 0L until 8) both[k * 1_000] = listOfNotNull(AiredBefore.Hit(1, 0), AiredBefore.Hit(2, 90_000 + (k + 1) % 2 * 40).takeIf { k >= 2 })
        assertEquals(listOf(0L..11_000L, 2_000L..11_000L), spans(both))
        assertEquals(listOf(1L to 0L, 2L to 90_040L), AiredBefore.runs(both, 40.0).map { it.stretch to it.shiftMs })
    }

    @Test
    fun `alike in shape but not in frame sizes is not what aired before`() {
        // The same frames a fifth larger, as another encoding may have them, come out three steps
        // up; half again as large, six and a half: a shape alike only.
        val sizes = frames(7, 2000, 1)
        val library = stretch(1_000_000_000_000L, sizes)
        fun scaled(by: Double) = stretch(1_000_003_600_000L, IntArray(sizes.size) { (sizes[it] * by).toInt() })
        assertEquals(1, aired(scaled(1.2), listOf(library)).size)
        assertEquals(emptyList<LongRange>(), aired(scaled(1.5), listOf(library)))
        // Nor is a run whose stretch is no longer kept, or whose own pictures are not.
        val query = scaled(1.0)
        val windows = TreeMap<Long, List<AiredBefore.Hit>>()
        for (at in AiredBefore.starts(query)) windows[AiredBefore.timeOf(query, at)] = AiredBefore.hits(query, at, listOf(library))
        val run = AiredBefore.runs(windows, 40.0).single()
        assertTrue(AiredBefore.same(run, listOf(query), listOf(library)))
        assertTrue(!AiredBefore.same(run, listOf(query), emptyList()))
        assertTrue(!AiredBefore.same(run, emptyList(), listOf(library)))
        assertTrue(!AiredBefore.same(run, listOf(AiredBefore.Stretch(query.startMs + 60_000, 40.0, query.values)), listOf(library)))
    }

    @Test
    fun `a run is sure four seconds in from each end nothing sure touches`() {
        assertEquals(listOf(104_000L..116_000L), AiredBefore.sure(emptyList(), listOf(100_000L..120_000L)))
        // Under ten seconds sure is not worth a seek: 18 s of run is, 17.9 s is not.
        assertEquals(listOf(104_000L..114_000L), AiredBefore.sure(emptyList(), listOf(100_000L..118_000L)))
        assertEquals(emptyList<LongRange>(), AiredBefore.sure(emptyList(), listOf(100_000L..117_900L)))
        // Two that touch are one, or three seconds apart at the most, as are a run and a chain: the
        // chain's own ends are sure.
        assertEquals(listOf(104_000L..136_000L), AiredBefore.sure(emptyList(), listOf(100_000L..120_000L, 120_000L..140_000L)))
        assertEquals(listOf(104_000L..138_000L), AiredBefore.sure(emptyList(), listOf(100_000L..120_000L, 122_000L..142_000L)))
        assertEquals(listOf(104_000L..139_000L), AiredBefore.sure(emptyList(), listOf(100_000L..120_000L, 123_000L..143_000L)))
        assertEquals(listOf(104_000L..116_000L, 127_100L..139_100L), AiredBefore.sure(emptyList(), listOf(100_000L..120_000L, 123_100L..143_100L)))
        assertEquals(listOf(90_000L..136_000L), AiredBefore.sure(listOf(90_000L..101_000L), listOf(100_000L..140_000L)))
        assertEquals(listOf(104_000L..150_000L), AiredBefore.sure(listOf(139_000L..150_000L), listOf(100_000L..140_000L)))
        assertEquals(listOf(70_000L..136_000L), AiredBefore.sure(listOf(70_000L..98_000L), listOf(100_000L..140_000L)))
        assertEquals(listOf(70_000L..136_000L), AiredBefore.sure(listOf(70_000L..97_000L), listOf(100_000L..140_000L)))
        // Further apart, each keeps its own.
        assertEquals(listOf(70_000L..96_000L, 104_000L..136_000L), AiredBefore.sure(listOf(70_000L..96_000L), listOf(100_000L..140_000L)))
        assertEquals(listOf(10_000L..20_000L), AiredBefore.sure(listOf(10_000L..20_000L), emptyList()))
    }

    @Test
    fun `parts further apart are one where only a break's blacks lie between them`() {
        val runs = listOf(100_000L..120_000L, 124_000L..144_000L)
        assertEquals(listOf(104_000L..116_000L, 128_000L..140_000L), AiredBefore.sure(emptyList(), runs))
        assertEquals(listOf(104_000L..140_000L), AiredBefore.sure(emptyList(), runs, listOf(95_000L..150_000L)))
        assertEquals(listOf(104_000L..140_000L), AiredBefore.sure(emptyList(), runs, listOf(120_000L..124_000L)))
        // Not where what lies between them reaches out of the blacks, on either side: before the
        // second black or past the one before the last may be programme.
        assertEquals(listOf(104_000L..116_000L, 128_000L..140_000L), AiredBefore.sure(emptyList(), runs, listOf(121_000L..150_000L)))
        assertEquals(listOf(104_000L..116_000L, 128_000L..140_000L), AiredBefore.sure(emptyList(), runs, listOf(95_000L..123_000L)))
        // Thirty seconds apart at the most: a short programme may lie between two blocks of adverts.
        assertEquals(listOf(104_000L..166_000L), AiredBefore.sure(emptyList(), listOf(100_000L..120_000L, 150_000L..170_000L), listOf(95_000L..200_000L)))
        assertEquals(listOf(104_000L..116_000L, 154_100L..166_100L), AiredBefore.sure(emptyList(), listOf(100_000L..120_000L, 150_100L..170_100L), listOf(95_000L..200_000L)))
        // A chain and a run so too.
        assertEquals(listOf(90_000L..110_000L, 119_000L..136_000L), AiredBefore.sure(listOf(90_000L..110_000L), listOf(115_000L..140_000L)))
        assertEquals(listOf(90_000L..136_000L), AiredBefore.sure(listOf(90_000L..110_000L), listOf(115_000L..140_000L), listOf(80_000L..150_000L)))
    }
}
