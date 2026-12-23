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
 * shift within [SHIFT] frames, and of frames as large on average (see [same]), aired before with it.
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

    // How far apart two parts may lie and be one (see [sure]). Replayed on eight runs of M6 and Gulli
    // in December 2026 (110 breaks), 3 s rather than 2 s skipped 55 s more of adverts and 8 s of the
    // channel's trailers in 7 breaks, and none of the programme: the nearest piece of it aired
    // before lay 63 s from what a break held.
    const val JOIN_MS = 3_000L
    const val LEAST_MS = 10_000L

    // The most a gap within a break's blacks may last to be joined (see [sure]): two blocks of
    // adverts there may have a short programme between them, up to [Separators.WIDE_GAP_MS], which
    // the pictures do not tell from adverts where only a show's logo was learnt.
    const val BLACKS_JOIN_MS = 30_000L

    // How far apart on average the values of a run and those of what it aired as may lie (see
    // [same]): over a day of W9, 6ter and TF1 in December 2026 set against the adverts of seven
    // channels found by their blacks, the 24 runs in programme lay 5.6 to 19.5 apart, those of
    // adverts 1.1 to 4.4 but a few up to 9.8; 5 or less took a point at most of the break time
    // recognised there, and on the seven set against each other, but for AB 1, five over three
    // breaks.
    const val LEVEL = 5.0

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

        /** The window of [length] values from [at]; null when flat. */
        fun window(at: Int, length: Int): Window? {
            val mean = (sums[at + length] - sums[at]) / length
            val swing = squares[at + length] - squares[at] - mean * mean * length
            if (swing < FLAT * length) return null
            return Window(FloatArray(length) { (numbers[at + it] - mean).toFloat() }, sqrt(swing))
        }

        /**
         * Where [window] fits best in this stretch among the positions [least] alike it or more,
         * as an index, with how alike the two are there; null when there is none, as when this is
         * shorter than it. A position is left as soon as it cannot be that alike: the largest
         * values of the window, taken first, give part of the sum, and those left can add no
         * more than their norm times the swing of the position. One not left is summed whole in
         * order, so what is found is what summing every position whole finds, for an eighth of
         * the products (over a library of 243000 values of Gulli or M6 in December 2026: 24
         * million a window whole, 3.0 to 3.4 million so).
         */
        fun best(window: Window, least: Double): Pair<Int, Double>? {
            val wanted = window.values
            val length = wanted.size
            val order = window.order
            var most = -2.0
            var where = -1
            val numbers = numbers
            positions@ for (at in 0..values.size - length) {
                val sum = sums[at + length] - sums[at]
                val swing = squares[at + length] - squares[at] - sum * sum / length
                if (swing < FLAT * length) continue
                val spread = sqrt(swing)
                val mean = sum / length
                // What the sum must come to, less more than the rounding of either sum can be.
                val needed = (least - ROUNDING) * window.swing * spread - ROUNDING_MOST
                var part = 0.0
                var k = 0
                for (p in window.ends.indices) {
                    while (k < window.ends[p]) {
                        val i = order[k++]
                        part += wanted[i] * numbers[at + i]
                    }
                    if (part - mean * window.taken[p] + window.left[p] * spread < needed) continue@positions
                }
                var dot = 0f
                for (i in 0 until length) dot += wanted[i] * numbers[at + i]
                val alike = dot / (window.swing * spread)
                if (alike >= least && alike > most) {
                    most = alike
                    where = at
                }
            }
            return if (where < 0) null else where to most
        }
    }

    /**
     * A window of a stretch: its [values] less their mean, and how much they [swing] (see
     * [Stretch.window]). For a search to leave early where it cannot fit (see [Stretch.best]),
     * their [order] from the largest to the smallest, in [PARTS] parts: where each of the first
     * ones [ends], with the sum of the values [taken] up to there and the norm of those [left].
     */
    class Window(val values: FloatArray, val swing: Double) {
        val order: IntArray = values.indices.sortedByDescending { abs(values[it]) }.toIntArray()
        val ends = IntArray(PARTS - 1) { (it + 1) * values.size / PARTS }
        val taken = DoubleArray(ends.size)
        val left = DoubleArray(ends.size)

        init {
            var sum = 0.0
            var squares = 0.0
            var k = 0
            for (p in ends.indices) {
                while (k < ends[p]) {
                    val value = values[order[k++]].toDouble()
                    sum += value
                    squares += value * value
                }
                taken[p] = sum
                left[p] = sqrt(maxOf(0.0, swing * swing - squares))
            }
        }
    }

    /** [stretch] holds a window like the one asked about, [shiftMs] after it. */
    class Hit(val stretch: Long, val shiftMs: Long)

    /** What aired before over [span], as [stretch] holds it [shiftMs] later (see [runs]). */
    class Run(val span: LongRange, val stretch: Long, val shiftMs: Long)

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

    /** The part of [stretch] within [range]. */
    fun cut(stretch: Stretch, range: LongRange): Stretch {
        val from = ((range.first - stretch.startMs) / stretch.frameMs).toInt().coerceIn(0, stretch.values.size)
        val to = ((range.last - stretch.startMs) / stretch.frameMs).toInt().coerceIn(from, stretch.values.size)
        return Stretch(timeOf(stretch, from), stretch.frameMs, stretch.values.copyOfRange(from, to))
    }

    /**
     * The stretches of [library], each once, that hold a window [ALIKE] alike to that of [stretch]
     * from [at]: those with a frame as long as its own, as a window is counted in frames, and of
     * another time than the window's own, which is alike itself.
     */
    fun hits(stretch: Stretch, at: Int, library: List<Stretch>): List<Hit> {
        val window = stretch.window(at, window(stretch.frameMs)) ?: return emptyList()
        val atMs = timeOf(stretch, at)
        return library.filter { abs(it.frameMs - stretch.frameMs) < SAME_FRAME_MS && (it.endMs <= atMs || it.startMs >= atMs + WINDOW_MS) }.mapNotNull { other ->
            other.best(window, ALIKE)?.let { (where, _) -> Hit(other.startMs, timeOf(other, where) - atMs) }
        }
    }

    /**
     * What aired before by [windows], the hits of each window by where it begins (see [hits]), at a
     * value each [frameMs]: from the first window of a run to the end of its last, a run being
     * [RUN] windows or more in a row, [EVERY_MS] apart, that hit the same stretch at the same
     * shift within [SHIFT] frames of the first's, with that stretch and its first shift.
     */
    fun runs(windows: SortedMap<Long, List<Hit>>, frameMs: Double): List<Run> {
        val everyMs = (every(frameMs) * frameMs).roundToLong()
        val lengthMs = (window(frameMs) * frameMs).roundToLong()
        val within = (SHIFT * frameMs).roundToLong() + 1
        // Of each stretch hit, the run going on: where it began, where its last window does, its
        // first shift and how many windows it has.
        class Going(val fromMs: Long, var lastMs: Long, val shiftMs: Long, var count: Int)
        val going = HashMap<Long, Going>()
        val out = ArrayList<Run>()
        fun close(stretch: Long, run: Going) {
            if (run.count >= RUN) out += Run(run.fromMs..run.lastMs + lengthMs, stretch, run.shiftMs)
        }
        for ((atMs, hits) in windows) {
            val next = HashMap<Long, Going>()
            for (hit in hits) {
                val run = going.remove(hit.stretch)
                if (run != null && abs(atMs - run.lastMs - everyMs) <= 1 && abs(hit.shiftMs - run.shiftMs) <= within) {
                    run.lastMs = atMs
                    run.count++
                    next[hit.stretch] = run
                } else {
                    run?.let { close(hit.stretch, it) }
                    next[hit.stretch] = Going(atMs, atMs, hit.shiftMs, 1)
                }
            }
            for ((stretch, run) in going) close(stretch, run)
            going.clear()
            going.putAll(next)
        }
        for ((stretch, run) in going) close(stretch, run)
        return out.sortedBy { it.span.first }
    }

    /**
     * Whether [run] (see [runs]), found in the stretches read [here], is the same pictures aired
     * again and not a shape alike by chance: its values no further on average than [LEVEL] from
     * those of the stretch of [library] it hit, at the shift of its first window. Encoded again,
     * the same pictures come out with frames of much the same sizes; a scene of a programme alike
     * an advert in shape seldom is in size too. False where either does not hold a window of it,
     * as one no longer kept.
     */
    fun same(run: Run, here: List<Stretch>, library: List<Stretch>): Boolean {
        val there = library.firstOrNull { it.startMs == run.stretch } ?: return false
        val piece = here.firstOrNull { run.span.first >= it.startMs && run.span.first < it.endMs } ?: return false
        val i = index(piece, run.span.first)
        val j = index(there, run.span.first + run.shiftMs)
        if (i < 0 || j < 0) return false
        val count = minOf(index(piece, run.span.last) - i, piece.values.size - i, there.values.size - j)
        if (count < window(piece.frameMs)) return false
        var apart = 0L
        for (k in 0 until count) apart += abs((piece.values[i + k].toInt() and 0xFF) - (there.values[j + k].toInt() and 0xFF))
        return apart <= LEVEL * count
    }

    // The value of [stretch] at [whenMs], as [timeOf] has it.
    private fun index(stretch: Stretch, whenMs: Long): Int = ((whenMs / stretch.frameMs).roundToLong() - (stretch.startMs / stretch.frameMs).roundToLong()).toInt()

    /**
     * What is sure of [chains], stretches known to the moment (see [PlacedBreaks.live]), and
     * [runs], what aired before (see [runs]): those that touch, or lie no further than [JOIN_MS]
     * apart, as two adverts aired before do about the black between them, or than [BLACKS_JOIN_MS]
     * with nothing between them but what lies within one of [blacks], a break from its second black
     * to the one before its last (see [SeparatedBreak.range]), or from where its pictures place it
     * when later and to where they do when sooner, where its blacks tell adverts (on M6, joined at
     * 2 s, from the afternoon of 6 December 2026 into the night, the 22 breaks not placed went from
     * 60 skips to 40 so, the 25 gaps joined all adverts or the channel's cards), joined as one, in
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

    // The parts a window is taken in by a search that leaves early (see Stretch.best), and what
    // it allows for rounding: a share of the most the sum can be, and that much besides. The
    // products are of floats and the whole sum is one of floats: over the 400 values of a byte
    // each a window has at the most, the two are off by less than this together.
    private const val PARTS = 10
    private const val ROUNDING = 0.02
    private const val ROUNDING_MOST = 2.0

    /** Two frames are as long as each other to this. */
    const val SAME_FRAME_MS = 0.01
}
