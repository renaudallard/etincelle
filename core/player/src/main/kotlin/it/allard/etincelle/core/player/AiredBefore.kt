// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.util.SortedMap
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Tells what a live channel airs again, by the sizes of its frames: an advert, a trailer or a card
 * of the channel is the same pictures each time, and its frames, encoded again, come out with sizes
 * that rise and fall the same way, where a programme's never do twice. A stretch is [values], one a
 * frame: the logarithm of the size of four frames in a row (always one P and three B frames, the
 * key frame that opens a segment taken as a P), which follows what the pictures hold and not how
 * each frame was encoded. A window of it, [WINDOW_MS] long, is alike another by their correlation;
 * [RUN] windows in a row, [EVERY_MS] apart, each [ALIKE] alike to one earlier stretch at the same
 * shift within [SHIFT] frames, aired before with it.
 *
 * Over four hours of M6, Gulli, TIJI and Paris Première in December 2026 (24 breaks), set against
 * what the other breaks of each channel held between their first black and where the channel's
 * logo placed their end, that found 42 to 77 % of their adverts and none of 7700 s of programme;
 * with runs of four windows, 16 s of programme were found, a studio or a film scene as an advert.
 * A run's ends lay up to 4 s past where the pictures change: a window still matches with a little
 * of what follows in it, so a stretch is sure only [TRIM_MS] in from each end that nothing else
 * sure touches (see [sure]).
 */
internal object AiredBefore {
    const val WINDOW_MS = 4_000L
    const val EVERY_MS = 1_000L
    const val RUN = 6
    const val ALIKE = 0.85
    const val SHIFT = 2
    const val TRIM_MS = 4_000L
    const val JOIN_MS = 2_000L
    const val LEAST_MS = 10_000L

    // The most a gap within a break's blacks may last to be joined (see [sure]): two blocks of
    // adverts there may have a short programme between them, up to [Separators.WIDE_GAP_MS], which
    // the pictures do not tell from adverts where only a show's logo was learnt.
    const val BLACKS_JOIN_MS = 30_000L

    // A value is the logarithm times this, in a byte: sixteenths tell as much as the logarithm does.
    private const val SCALE = 16.0

    /** A value is of this many frames in a row, so a stretch has three values fewer than frames. */
    const val FRAMES = 4

    // The P frames a key frame's size is taken from: the median of these after it, four apart.
    private const val KEY_FROM = 6

    /** A stretch of a stream by the sizes of its frames: from [startMs], a value each [frameMs]. */
    class Stretch(val startMs: Long, val frameMs: Double, val values: ByteArray) {
        val endMs: Long get() = startMs + (values.size * frameMs).roundToLong()

        // The values as numbers, and the sums of them and of their squares up to each, for the mean
        // and the spread of any window of them.
        private val numbers: FloatArray by lazy { FloatArray(values.size) { (values[it].toInt() and 0xFF).toFloat() } }
        private val sums: DoubleArray by lazy { DoubleArray(values.size + 1).also { for (i in values.indices) it[i + 1] = it[i] + numbers[i] } }
        private val squares: DoubleArray by lazy { DoubleArray(values.size + 1).also { for (i in values.indices) it[i + 1] = it[i] + numbers[i] * numbers[i] } }

        /** The window of [length] values from [at], less its mean, and how much it swings; null when flat. */
        fun window(at: Int, length: Int): Pair<FloatArray, Double>? {
            val mean = (sums[at + length] - sums[at]) / length
            val swing = squares[at + length] - squares[at] - mean * mean * length
            if (swing < FLAT * length) return null
            return FloatArray(length) { (numbers[at + it] - mean).toFloat() } to sqrt(swing)
        }

        /**
         * Where [window] (see [window], [swing] how much it swings) fits best in this stretch, as an
         * index, with how alike the two are there; null when this is shorter than it.
         */
        fun best(window: FloatArray, swing: Double): Pair<Int, Double>? {
            val length = window.size
            var most = -2.0
            var where = -1
            val numbers = numbers
            for (at in 0..values.size - length) {
                val sum = sums[at + length] - sums[at]
                val own = squares[at + length] - squares[at] - sum * sum / length
                if (own < FLAT * length) continue
                var dot = 0f
                for (i in 0 until length) dot += window[i] * numbers[at + i]
                val alike = dot / (swing * sqrt(own))
                if (alike > most) {
                    most = alike
                    where = at
                }
            }
            return if (where < 0) null else where to most
        }
    }

    /** [stretch] holds a window like the one asked about, [shiftMs] after it. */
    class Hit(val stretch: Long, val shiftMs: Long)

    /**
     * The values of segments in a row, each given as the sizes of its frames (see [AiredBefore]):
     * three fewer than they have frames in all.
     */
    fun values(segments: List<IntArray>): ByteArray {
        // A size is what a stream says it is: one under nothing counts as nothing.
        val sizes = IntArray(segments.sumOf { it.size })
        var at = 0
        for (segment in segments) {
            for (i in segment.indices) sizes[at + i] = maxOf(0, segment[i])
            if (segment.size > 8) sizes[at] = asP(sizes, at, segment.size)
            at += segment.size
        }
        if (sizes.size < FRAMES) return ByteArray(0)
        val out = ByteArray(sizes.size - (FRAMES - 1))
        var sum = 0L
        for (i in 0 until FRAMES - 1) sum += sizes[i]
        for (i in out.indices) {
            sum += sizes[i + FRAMES - 1]
            out[i] = (ln(sum + 1.0) * SCALE).roundToInt().coerceIn(0, 255).toByte()
            sum -= sizes[i]
        }
        return out
    }

    // The size the first frame of the segment of length frames from at, a key frame, would have as
    // a P frame.
    private fun asP(sizes: IntArray, at: Int, length: Int): Int {
        val p = (4 until length step 4).take(KEY_FROM).map { sizes[at + it] }.sorted()
        return if (p.size % 2 == 1) p[p.size / 2] else ((p[p.size / 2 - 1].toLong() + p[p.size / 2]) / 2).toInt()
    }

    /** How many values a window holds, and how many lie between two, at a value each [frameMs]. */
    fun window(frameMs: Double) = (WINDOW_MS / frameMs).roundToInt()

    fun every(frameMs: Double) = (EVERY_MS / frameMs).roundToInt()

    /**
     * Where the windows of [stretch] begin, as indices in it: on the frames whose number since
     * 1970 is a multiple of [every], so that a window is the same one however far the stretch was
     * read around it.
     */
    fun starts(stretch: Stretch): IntProgression {
        val every = every(stretch.frameMs)
        val length = window(stretch.frameMs)
        if (every <= 0 || length <= 0) return IntProgression.fromClosedRange(0, -1, 1)
        val first = (stretch.startMs / stretch.frameMs).roundToLong()
        val from = ((every - first % every) % every).toInt()
        return from..(stretch.values.size - length) step every
    }

    /** The time the value [at] of [stretch] is at. */
    fun timeOf(stretch: Stretch, at: Int): Long = (((stretch.startMs / stretch.frameMs).roundToLong() + at) * stretch.frameMs).roundToLong()

    /**
     * The stretches of [library], each once, that hold a window [ALIKE] alike to that of [stretch]
     * from [at]: those with a frame as long as its own, as a window is counted in frames, and of
     * another time than the window's own, which is alike itself.
     */
    fun hits(stretch: Stretch, at: Int, library: List<Stretch>): List<Hit> {
        val (window, swing) = stretch.window(at, window(stretch.frameMs)) ?: return emptyList()
        val atMs = timeOf(stretch, at)
        return library.filter { abs(it.frameMs - stretch.frameMs) < SAME_FRAME_MS && (it.endMs <= atMs || it.startMs >= atMs + WINDOW_MS) }.mapNotNull { other ->
            val (where, alike) = other.best(window, swing) ?: return@mapNotNull null
            if (alike >= ALIKE) Hit(other.startMs, timeOf(other, where) - atMs) else null
        }
    }

    /**
     * What aired before by [windows], the hits of each window by where it begins (see [hits]), at a
     * value each [frameMs]: from the first window of a run to the end of its last, a run being
     * [RUN] windows or more in a row, [EVERY_MS] apart, that hit the same stretch at the same
     * shift within [SHIFT] frames of the first's.
     */
    fun runs(windows: SortedMap<Long, List<Hit>>, frameMs: Double): List<LongRange> {
        val everyMs = (every(frameMs) * frameMs).roundToLong()
        val lengthMs = (window(frameMs) * frameMs).roundToLong()
        val within = (SHIFT * frameMs).roundToLong() + 1
        // Of each stretch hit, the run going on: where it began, where its last window does, its
        // first shift and how many windows it has.
        class Run(val fromMs: Long, var lastMs: Long, val shiftMs: Long, var count: Int)
        val going = HashMap<Long, Run>()
        val out = ArrayList<LongRange>()
        fun close(run: Run) {
            if (run.count >= RUN) out += run.fromMs..run.lastMs + lengthMs
        }
        for ((atMs, hits) in windows) {
            val next = HashMap<Long, Run>()
            for (hit in hits) {
                val run = going.remove(hit.stretch)
                if (run != null && abs(atMs - run.lastMs - everyMs) <= 1 && abs(hit.shiftMs - run.shiftMs) <= within) {
                    run.lastMs = atMs
                    run.count++
                    next[hit.stretch] = run
                } else {
                    run?.let(::close)
                    next[hit.stretch] = Run(atMs, atMs, hit.shiftMs, 1)
                }
            }
            going.values.forEach(::close)
            going.clear()
            going.putAll(next)
        }
        going.values.forEach(::close)
        return out.sortedBy { it.first }
    }

    /**
     * What is sure of [chains], stretches known to the moment (see [PlacedBreaks.live]), and
     * [runs], what aired before (see [runs]): those that touch, or lie no further than [JOIN_MS]
     * apart, as two adverts aired before do about the black between them, or than [BLACKS_JOIN_MS]
     * with nothing between them but what lies within one of [blacks], a break from its second black
     * to the one before its last (see [SeparatedBreak.range]), where its blacks tell adverts (on M6
     * from the afternoon of 6 December 2026 into the night, the 22 breaks not placed went from 60
     * skips to 40 so, the 25 gaps joined all adverts or the channel's cards), joined as one, in
     * order, each from its first moment sure to its last, a run's own being [TRIM_MS] in from each
     * of its ends, and none shorter than [LEAST_MS], not worth a seek.
     */
    fun sure(chains: List<LongRange>, runs: List<LongRange>, blacks: List<LongRange> = emptyList()): List<LongRange> {
        // Each as what it spans, and what of it is sure.
        class Part(val span: LongRange, val sure: LongRange)
        val parts = (chains.map { Part(it, it) } + runs.map { Part(it, it.first + TRIM_MS..it.last - TRIM_MS) }).sortedBy { it.span.first }
        val out = ArrayList<LongRange>()
        var k = 0
        while (k < parts.size) {
            var reach = parts[k].span.last
            var from = parts[k].sure.first
            var to = parts[k].sure.last
            var n = k + 1
            while (n < parts.size && (parts[n].span.first <= reach + JOIN_MS || (parts[n].span.first <= reach + BLACKS_JOIN_MS && blacks.any { reach >= it.first && parts[n].span.first <= it.last }))) {
                reach = maxOf(reach, parts[n].span.last)
                from = minOf(from, parts[n].sure.first)
                to = maxOf(to, parts[n].sure.last)
                n++
            }
            if (to - from >= LEAST_MS) out += from..to
            k = n
        }
        return out
    }

    // A window that swings less than this a value, as over a still picture, is like any other.
    private const val FLAT = 0.5

    /** Two frames are as long as each other to this. */
    const val SAME_FRAME_MS = 0.01
}
