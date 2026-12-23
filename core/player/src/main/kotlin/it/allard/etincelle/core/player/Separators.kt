// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.dash.DashSegmentIndex
import androidx.media3.exoplayer.dash.manifest.DashManifest
import java.io.IOException
import java.nio.ByteBuffer
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * A break the separators between its adverts make (see [Separators.found]): [range] from its second
 * separator, or a later one where no advert follows its first, which is its second wherever one
 * is spoken of, to the one before its last, and [firstMs] where its first one ends (ms since 1970,
 * or the position in a recording), for where the break began. [placed] where its pictures place it (see
 * [PlacedBreaks]): in a recording from where the programme stops, live from its second separator,
 * its first where the pictures have the logo away between the two, or a later one after another
 * break (see PlacedBreaks.parted), to where the programme comes back, two pictures sooner live or
 * with a faint logo. [weak] where they place it but not surely enough to be skipped unasked: by a
 * logo learnt too faintly, where a show's logo stays on over it (see PlacedBreaks.live), or where
 * its blacks do not tell where it begins after another.
 * [sure], of one not placed surely, live (not placed yet, read by a show's own logo or by the
 * channel's where it is seen long only past its blacks, or by a logo learnt faintly): the
 * stretches of it that its blacks alone tell are adverts (see PlacedBreaks.live), skipped unasked
 * as a sure break's are, while the break itself is offered as any not placed. On a live channel
 * whose logo is read back late (see PlaybackSource.lateLogo), [placed] ends sooner, at the last
 * advert's end its blacks tell, or past it at the last picture of the channel's own trailers
 * that shows its mark (see PlaybackSource.trailerMark), and [asked] is where its pictures have the programme back, two
 * pictures sooner, as far as it is offered and a skip asked for in it goes; where no black tells
 * such an end, it is [weak] as by a logo learnt faintly. In a recording too, where [placed] goes on
 * as far as is sure (see PlacedBreaks.counted), [asked] is where its pictures have the programme
 * back, or the end of its blacks where that is too long after, when past it, and [offered] where a
 * skip of it is offered from, when before it begins. [slotted] when its next separator comes an
 * advert's slot after its first (see [PlacedBreaks.slot]).
 */
data class SeparatedBreak(
    val range: LongRange,
    val firstMs: Long,
    val placed: LongRange? = null,
    val weak: Boolean = false,
    val sure: List<LongRange> = emptyList(),
    val asked: Long? = null,
    val offered: Long? = null,
    val slotted: Boolean = PlacedBreaks.slot(range.first - firstMs),
) {
    /** Of one placed, from its second separator, or from where it begins when that is later, to its end; else [range]. */
    val adverts: LongRange get() = placed?.let { maxOf(it.first, range.first)..it.last } ?: range
}

/**
 * The ad breaks of M6, Gulli and a few others (see PlaybackSource.separatedBreaks) as their streams
 * give them away: these channels put 0.48 s of black between two adverts. The pictures are
 * encrypted, but not the size of each frame, in the header of each segment, and a black is a dozen
 * frames of a few bytes, ended by a key frame of several kilobytes where the next advert starts. A
 * break is a series of these, one every 10 to 55 s, or twice that where one was missed.
 *
 * Seen on the service in November 2026, at the lowest rendition (270 lines, 25 frames a second), over
 * four hours of each: on M6, nearly every separator of a break and a few elsewhere; on Gulli the same
 * in its breaks, but cartoons hold still frames that look alike, which made seven in under two
 * minutes. A black's frames are the smallest a frame can be, 32 to 36 bytes, a held picture's
 * mostly more: so they must be 40 at most on average, which left at most three of a cartoon's
 * within a minute, and a break is at least [LEAST] of them over [SPAN_MS] or more, none more than
 * [GAP_MS] from the next. A black now and then is a few bytes over and missed (seen: 41 on
 * average), which leaves two adverts between two others, 95 s on M6: two runs of [PART] or more are
 * one across up to [WIDE_GAP_MS], and so across a run of one or two between them, each side as far:
 * a card in the break, M6's "Publicité" among trailers or Gulli's sponsor, has no black. But not a
 * run of one or two at an end, as a cartoon's last blacks just before a break on Canal J. W9 and
 * 6ter have none.
 * The same blacks are in the higher renditions, in bigger frames, and each rendition misses some
 * that another finds: a black a few bytes over in one, an advert that opens on a dark picture. So
 * three are read, each with its own limits (see [BLACKS]), and a black any of them finds counts,
 * once. Over two hours of M6, Gulli and Paris Première, and four of Canal J, TIJI, Automoto, Toute
 * l'Histoire and AB 1, that skipped 45 % more of their adverts than 270 lines alone, and every
 * stretch it added was adverts or trailers on the pictures. The few blacks it found in programmes
 * were alone, far from a break. 432 lines found more in Canal J's cartoons, one of which took a break
 * into a cartoon's opening, so it is not read; 720 added little.
 * The first advert has no separator before it and the last none after it, so the separators of a
 * break are all in its adverts. A stray one, in the programme less than a minute from a break, would
 * be counted in it: a break runs from the second to the one before the last, which one stray at
 * either end leaves in the adverts, and it can be skipped from the one to the other; from a later
 * one where no advert follows its first, as a programme's end credits on black read as several
 * (see [found]). A black that a segment's edge cuts is counted in neither segment, the next one
 * opening on a key frame, the black's own: the two parts are joined (see [cut]) on the channels
 * where those so joined were looked at (see PlaybackSource.edgeJoined).
 * All times in ms.
 */
internal object Separators {
    /**
     * What a black is in one rendition: [BLACK] frames under [tiny] bytes, [mean] at most on
     * average, then a key frame over [key] bytes.
     */
    class Black(val tiny: Int, val mean: Int, val key: Int)

    // The renditions read, by their height. A frame of black, or of a picture held, is a few bytes;
    // the key frame after a black is several kilobytes, as a picture held ends with no new one.
    // Higher up, both are bigger, and a black has the odd bigger frame: its frames are 32 bytes at
    // the least at 270 lines, 43 at 540 and 86 at 1080, the next frame some 10, 28 and 83 kilobytes.
    // The limits of the higher two are those that found most of the blacks 270 lines finds on two
    // hours of M6, Gulli and Paris Première, and none in their programmes.
    val BLACKS = mapOf(270 to Black(120, 40, 4000), 540 to Black(172, 86, 8000), 1080 to Black(430, 172, 12000))

    // The renditions the player may play, by their height, for where to read only (see
    // PlayedSeparators): those read, and 432 and 720 lines, whose limits found most of the blacks 270
    // lines finds on the same two hours. 432 also found some in cartoons, which costs reads, never a
    // break: only the renditions read make one.
    val PLAYED = BLACKS + mapOf(432 to Black(190, 76, 6000), 720 to Black(270, 135, 12000))

    // At 25 frames a second, 0.48 s is 12 frames, of which those around the segment's own key frames
    // can be counted in or out; now and then a black runs longer, mostly 15 to 19 frames, on every one
    // of these channels. Over a fresh 3.5 hours of five of them in November 2026, each break that
    // made start earlier, end later or appear was in the adverts on the pictures; past 20 frames
    // nothing more was found.
    private val BLACK = 10..20

    // A black's own key frame opening a segment is under the key limit over this (see cut): over 20
    // hours of M6 and Gulli in December 2026, at 270 lines 163 to 207 bytes of 400, at 540 220 to 434
    // of 800, and at 1080 581 to 683 on M6 and 518 to 1198 on Gulli of 1200 but for five of 1222 to
    // 1334, which 270 and 540 lines found all the same, the black cut the same in each rendition. Two
    // segments follow each other where one starts within EDGE_JOIN_MS of the other's end.
    private const val EDGE_SHARE = 10
    private const val EDGE_JOIN_MS = 50L

    // Two separators this close are the same one, found in two renditions.
    const val SAME_MS = 200L

    // The separators of a break, at the least, how long they span at the least, and the most apart
    // two of them are: the longest advert seen between two was 55 s. Two runs of PART or more are one
    // across up to WIDE_GAP_MS, where a black was missed: two adverts, 95 s seen.
    const val LEAST = 6
    const val SPAN_MS = 90_000L
    const val GAP_MS = 60_000L
    const val WIDE_GAP_MS = 100_000L
    const val PART = 3

    // The most bytes a segment's header is read to, and the most frames it may list: a few
    // kilobytes for its hundred frames.
    private const val MOOF_MAX = 65_536
    private const val MOST_FRAMES = 10_000

    /**
     * Where the separators in a segment end, the next advert starting: [sizes] are its frames', the
     * first at [startMs], each [frameMs] long, in a rendition where a black is [black].
     */
    fun ends(sizes: IntArray, startMs: Long, frameMs: Double, black: Black): List<Long> {
        val out = ArrayList<Long>()
        var tiny = 0
        var bytes = 0
        for ((i, size) in sizes.withIndex()) {
            if (size in 0 until black.tiny) {
                tiny++
                bytes += size
                continue
            }
            if (tiny in BLACK && bytes <= black.mean * tiny && size > black.key) out += startMs + (i * frameMs).roundToLong()
            tiny = 0
            bytes = 0
        }
        return out
    }

    /**
     * How a segment, its frames [frameMs] long, ends and opens, as far as a black its edge cuts
     * goes (see [cut]): the tiny frames it ends with, [tail], and their [tailBytes]; and, where it
     * opens on a frame small enough to be a black's own key frame, under a tenth of the key limit,
     * then fewer tiny frames than a black and a key frame over the limit, those tiny frames,
     * [head], and their [headBytes]; [head] is -1 where it does not open so.
     */
    class Edges(val tail: Int, val tailBytes: Int, val head: Int, val headBytes: Int, val frameMs: Double)

    /**
     * The [Edges] of a segment whose frames are [sizes], each [frameMs] long, in a rendition where
     * a black is [black].
     */
    fun edges(sizes: IntArray, frameMs: Double, black: Black): Edges {
        var tail = 0
        var tailBytes = 0
        for (i in sizes.indices.reversed()) {
            if (sizes[i] !in 0 until black.tiny) break
            tail++
            tailBytes += sizes[i]
        }
        var head = 0
        var headBytes = 0
        for (i in 1 until sizes.size) {
            if (sizes[i] !in 0 until black.tiny) break
            head++
            headBytes += sizes[i]
        }
        val opens = sizes.isNotEmpty() && sizes[0] in 0 until black.key / EDGE_SHARE && head < BLACK.first && (sizes.getOrNull(1 + head) ?: 0) > black.key
        return Edges(tail, tailBytes, if (opens) head else -1, headBytes, frameMs)
    }

    /**
     * Where a black that the edge between two segments of a rendition cuts ends: the tiny frames
     * [before] ends with, the next segment's own key frame, the tiny frames [after] opens with past
     * it, then the next advert's key frame, as long and as dark on average as a black counted in
     * one segment (see [ends]), with the segment's own key frame in its length but not in its
     * average, [after] starting at [startMs] where [before] ends; null where they make none. A
     * segment opens on a key frame, which a black's own is: 162 to 213 bytes at 270 lines on M6 and
     * Gulli in December 2026, over the tiny limit, so that neither part counted, the first with no
     * key frame after it in its segment and the second too short, and it is the same in each
     * rendition. Over 20 hours of M6 and Gulli 41 blacks were so missed by every rendition, 9.6 %;
     * of those and 14 that 270 lines missed in the 8 hours before, 54 lay in a break on the
     * pictures, one between a programme's end credits and the channel's card. At 270 lines alone,
     * placed live by their pictures over 190 hours of M6, Gulli and Paris Première from 4 to 11
     * December, one black in nine more changed what 110 breaks skip unasked: 2.8 hours more over
     * most of them, every new edge and each run of pictures with the logo in what was added being
     * adverts or the channel's cards, and 4.3 minutes less over 4. Not where the black ends right
     * at the edge, the next segment opening on the advert's key frame: a dark scene of a programme
     * did that too.
     */
    fun cut(before: Edges, after: Edges, startMs: Long, black: Black): Long? {
        if (before.tail < 1 || after.head < 0 || before.tail + 1 + after.head !in BLACK) return null
        if (before.tailBytes + after.headBytes > black.mean * (before.tail + after.head)) return null
        return startMs + ((1 + after.head) * after.frameMs).roundToLong()
    }

    /**
     * What a segment of a rendition, from [startMs] to [endMs], tells: where its separators [ends],
     * and its [edges], null when it could not be read or gave no frames; nothing by default.
     */
    class Read(val startMs: Long, val endMs: Long, val ends: LongArray = LongArray(0), val edges: Edges? = null)

    /**
     * What a segment of a rendition where a black is [black] tells, from [startMs] for
     * [durationMs], by the sizes of its frames, [sizes]: nothing where there are none.
     */
    fun read(sizes: IntArray, startMs: Long, durationMs: Long, black: Black): Read {
        if (sizes.isEmpty()) return Read(startMs, startMs + durationMs)
        val frameMs = durationMs.toDouble() / sizes.size
        return Read(startMs, startMs + durationMs, ends(sizes, startMs, frameMs, black).toLongArray(), edges(sizes, frameMs, black))
    }

    /**
     * The separators of the segments [read] of a rendition where a black is [black], in order of
     * their start, with those cut by the edge between two of them that follow each other, within
     * [EDGE_JOIN_MS] (see [cut]).
     */
    fun joined(read: List<Read>, black: Black): List<Long> {
        val out = ArrayList<Long>()
        for ((i, r) in read.withIndex()) {
            out.addAll(r.ends.asList())
            val next = read.getOrNull(i + 1) ?: continue
            if (abs(next.startMs - r.endMs) > EDGE_JOIN_MS) continue
            val before = r.edges ?: continue
            val after = next.edges ?: continue
            cut(before, after, next.startMs, black)?.let { out += it }
        }
        return out
    }

    /**
     * The breaks the separators ending at [ends] make, in order: each from its second, or a later
     * one where an advert does not follow its first (see [begun]), to the one before its last. One
     * found in several renditions counts once.
     */
    fun breaks(ends: List<Long>): List<LongRange> = found(ends).map { it.range }

    /** The breaks the separators ending at [ends] make, as [breaks] gives them, with their first. */
    fun found(ends: List<Long>): List<SeparatedBreak> {
        val runs = ArrayList<MutableList<Long>>()
        for (end in ends.sorted()) {
            val last = runs.lastOrNull()
            if (last != null && end - last.last() <= SAME_MS) continue
            if (last != null && end - last.last() <= GAP_MS) last += end else runs += mutableListOf(end)
        }
        val joined = ArrayList<MutableList<Long>>()
        var i = 0
        while (i < runs.size) {
            val run = runs[i]
            val next = runs.getOrNull(i + 1)
            val last = joined.lastOrNull()?.takeIf { it.size >= PART && run.first() - it.last() <= WIDE_GAP_MS }
            when {
                last != null && run.size >= PART -> last += run
                last != null && next != null && next.size >= PART && next.first() - run.last() <= WIDE_GAP_MS -> {
                    last += run
                    last += next
                    i++
                }
                else -> joined += run
            }
            i++
        }
        return joined.filter { it.size >= LEAST && it.last() - it.first() >= SPAN_MS }.mapNotNull { run -> begun(run)?.let { SeparatedBreak(run[it]..run[run.size - 2], run[0], slotted = PlacedBreaks.slot(run[1] - run[0])) } }
    }

    // Which of a break's blacks it begins at: its second, or, where from its first to that one
    // there is no advert's slot (see PlacedBreaks.slot), the first from there on that one follows,
    // before the one before its last; null where none does, which is no break by its blacks
    // alone (the logo away over some of them can make one, see PlacedBreaks.awaySeparated, from
    // its second as before, those lying after the logo went). A programme's end
    // credits on a black background read as blacks: of 1412 breaks of eight channels from 1 to 11
    // December 2026, 197 had no slot between their first two blacks, and 26 began in the credits
    // at the second, 5 to 42 s before their end (Canal J 11, Automoto 8, TIJI 4, AB 1 2, Gulli 1).
    // So 45 begin later, by 45 s by the median, a channel's jingle and trailers after the credits
    // most often; two still begin in credits whose cards are a slot apart, 15.5 s on Canal J.
    private fun begun(run: List<Long>): Int? =
        if (PlacedBreaks.slot(run[1] - run[0])) 1 else (1..run.size - 3).firstOrNull { PlacedBreaks.slot(run[it + 1] - run[it]) }

    /**
     * Where the first moof of a segment whose first bytes are [d] ends, which may be past them; null
     * when they do not reach its header, or it is not where a segment has it.
     */
    fun moofEnd(d: ByteArray): Int? {
        val b = ByteBuffer.wrap(d)
        var a = 0
        while (d.size - a >= 8) {
            val size = b.getInt(a).toLong() and 0xFFFFFFFFL
            if (size < 8 || a + size > MOOF_MAX) return null
            if (type(d, a) == "moof") return a + size.toInt()
            a += size.toInt()
        }
        return null
    }

    /**
     * The sizes of the frames of a segment whose first bytes are [d], from its first moof; null when
     * [d] does not hold all of it, or it cannot be read.
     */
    fun sizes(d: ByteArray): IntArray? {
        val end = moofEnd(d) ?: return null
        if (end > d.size) return null
        val b = ByteBuffer.wrap(d)
        val moof = boxes(b, 0, end).lastOrNull()?.takeIf { it.type == "moof" } ?: return null
        val traf = boxes(b, moof.from, moof.to).firstOrNull { it.type == "traf" } ?: return null
        val out = ArrayList<Int>()
        var fallback = -1
        for (box in boxes(b, traf.from, traf.to)) {
            val a = box.from
            if (box.type != "tfhd" && box.type != "trun") continue
            if (box.to - a < 8) return null
            val flags = b.getInt(a) and 0xFFFFFF
            when (box.type) {
                "tfhd" -> {
                    // After the track: a base offset, a description index, a frame length, then the size.
                    var p = a + 8
                    if (flags and 0x01 != 0) p += 8
                    if (flags and 0x02 != 0) p += 4
                    if (flags and 0x08 != 0) p += 4
                    if (flags and 0x10 != 0) {
                        if (p + 4 > box.to) return null
                        fallback = b.getInt(p)
                    }
                }
                "trun" -> {
                    val count = b.getInt(a + 4)
                    // Each frame has a length, a size, flags and an offset, each when the flags say so.
                    val each = Integer.bitCount(flags and 0xF00) * 4
                    var p = a + 8 + (if (flags and 0x01 != 0) 4 else 0) + (if (flags and 0x04 != 0) 4 else 0)
                    // No more in all than a segment can hold, however many runs say so.
                    if (count !in 0..MOST_FRAMES - out.size || p + count * each > box.to) return null
                    if (flags and 0x200 == 0 && fallback < 0) return null
                    repeat(count) {
                        val at = p + (if (flags and 0x100 != 0) 4 else 0)
                        out += if (flags and 0x200 != 0) b.getInt(at) else fallback
                        p += each
                    }
                }
            }
        }
        return out.toIntArray()
    }

    /**
     * The sizes of a segment's frames, [sizes], as its header gives them, over [durationMs]: none
     * where that gives them a length no video has, as a stream is not trusted to say how many there
     * are. A segment in two fragments would pass, its frames taken for 80 ms at 25 a second: on M6
     * and Gulli in December 2026 each header gave all of them, 40 ms each in every rendition.
     */
    fun trusted(sizes: IntArray, durationMs: Long): IntArray =
        if (sizes.isNotEmpty() && durationMs.toDouble() / sizes.size in FRAME_MS) sizes else IntArray(0)

    /**
     * The sizes of the frames of a segment [durationMs] long whose first bytes are [d] (see [sizes]),
     * none where they are not to be trusted (see [trusted]); null when [d] does not hold all of its
     * first moof, it cannot be read or it lists no frame.
     */
    fun frames(d: ByteArray, durationMs: Long): IntArray? = sizes(d)?.takeIf { it.isNotEmpty() }?.let { trusted(it, durationMs) }

    // How long a frame of video lasts, in ms: from 100 a second to 10.
    private val FRAME_MS = 10.0..100.0

    private class Box(val type: String, val from: Int, val to: Int)

    // The whole boxes from [from] to [to], in order: their type and where their content is.
    private fun boxes(b: ByteBuffer, from: Int, to: Int): List<Box> {
        val out = ArrayList<Box>()
        var a = from
        while (to - a >= 8) {
            val size = b.getInt(a).toLong() and 0xFFFFFFFFL
            if (size < 8 || size > to - a) break
            out += Box(type(b.array(), a), a + 8, a + size.toInt())
            a += size.toInt()
        }
        return out
    }

    private fun type(d: ByteArray, at: Int) = String(d, at + 4, 4, Charsets.ISO_8859_1)
}

/**
 * A segment of a stream's video: when it starts (ms since 1970), how long it is, where it is, from
 * [offset] in what [uri] gives, and the height of its rendition.
 */
internal class Segment(val startMs: Long, val durationMs: Long, val uri: Uri, val offset: Long, val height: Int)

/**
 * Reads the separators of the live stream around the playhead (see [Separators]), from the first
 * bytes of each segment of the video renditions [Separators.BLACKS] lists, and gives the breaks they
 * make: behind the playhead where it comes, then about those the player finds in what it downloads
 * itself (see [planned]), with the blacks a segment's edge cuts where [edgeJoined] (see
 * Separators.cut). One instance per stream watched; calls to [around] are taken one at a time.
 */
internal class SeparatorBreaks(private val edgeJoined: Boolean) {
    private val http = DefaultHttpDataSource.Factory()
    private val lock = Mutex()

    // What was read of each rendition, by its height.
    private val renditions = Separators.BLACKS.keys.associateWith { Rendition() }

    // The stretches read, in order (ms since 1970), where the playhead was at the last look and when,
    // and when it last came somewhere (elapsed ms).
    private var places: List<LongRange> = emptyList()
    private var lastAtMs: Long? = null
    private var lastLookMs = 0L
    private var cameMs = 0L

    private class Rendition {
        // What each segment read tells (see Separators.Read), by its start (ms since 1970).
        val read = TreeMap<Long, Separators.Read>()

        // The segments that could not be read, with how many times each was asked for and when last.
        val missed = HashMap<Long, Miss>()
    }

    /** A segment that could not be read: asked for [times] times, the last at [atMs] (elapsed ms). */
    internal class Miss(val times: Int, val atMs: Long)

    /** The [breaks] around the playhead, and where each separator read there [ends], all renditions. */
    class Known(val breaks: List<SeparatedBreak>, val ends: List<Long>)

    /**
     * The breaks around the playhead of the stream [dash] describes, at [atMs] with the live point
     * at [liveMs] and its newest media ending at [newestMs] by now (ms since 1970, null when unknown),
     * as far as they are known, in the same time, with the separators they were found by. Reads the
     * segments it still needs, behind the playhead where it comes and about the separators the
     * player found in what it downloaded, [played], or all about the playhead while what it read does
     * not hold it (see [planned]): for an IO thread.
     */
    suspend fun around(dash: DashManifest, atMs: Long, liveMs: Long, newestMs: Long?, played: PlayedSeparators.Heard?): Known = lock.withLock {
        val untilMs = minOf(liveMs - NOT_YET_MS, atMs + FAR_MS, if (newestMs != null) newestMs - FRESH_MS else Long.MAX_VALUE)
        val reach = (atMs - FAR_MS)..untilMs
        val now = SystemClock.elapsedRealtime()
        val came = came(lastAtMs, atMs, now - lastLookMs, covered = played?.before == true)
        if (came) cameMs = now
        lastAtMs = atMs
        lastLookMs = now
        places = planned(places, played?.ends, atMs, came, settling = now - cameMs < SETTLE_MS)
        // Then further while a run of separators goes on past an edge, within reach; one that cannot
        // be read is asked for again at the next looks, not now.
        val tried = HashSet<Pair<Int, Long>>()
        while (true) {
            val wanted = places.flatMap { segments(dash, maxOf(it.first, reach.first), minOf(it.last, reach.last)) }
                .distinctBy { it.height to it.startMs }
                .filter {
                    val of = renditions.getValue(it.height)
                    (it.height to it.startMs) !in tried && (it.startMs !in of.read || again(of.missed[it.startMs], now))
                }
            wanted.forEach { tried += it.height to it.startMs }
            read(wanted, now)
            val wider = widened(places, ends(), reach)
            if (wider == places) break
            places = wider
        }
        for (of in renditions.values) {
            of.read.headMap(atMs - KEPT_MS).clear()
            of.missed.keys.removeAll { it < atMs - KEPT_MS }
        }
        val ends = ends()
        Known(Separators.found(ends), ends)
    }

    // The separators of every rendition read, with those a segment's edge cuts.
    private fun ends(): List<Long> = joined(renditions.mapValues { (_, of) -> of.read.values.toList() }, edgeJoined)

    // Reads the separators of [wanted] and keeps them. One that cannot be read has none, which ends a
    // break rather than making one, and is asked for again (see [again]).
    private suspend fun read(wanted: List<Segment>, now: Long) {
        if (wanted.isEmpty()) return
        val got = coroutineScope {
            val gate = Semaphore(AT_ONCE)
            wanted.map { segment -> async { gate.withPermit { ensureActive(); separators(segment) } } }.awaitAll()
        }
        wanted.forEachIndexed { i, segment ->
            val of = renditions.getValue(segment.height)
            val read = got[i]
            if (read == null) of.missed[segment.startMs] = Miss((of.missed[segment.startMs]?.times ?: 0) + 1, now) else of.missed.remove(segment.startMs)
            of.read[segment.startMs] = read ?: Separators.Read(segment.startMs, segment.startMs + segment.durationMs)
        }
    }

    /**
     * The breaks of the recording [dash] describes about the places [around] (ms in it), by their
     * place in it, from the segments of the renditions [Separators.BLACKS] lists, or null when too
     * many could not be read to tell. For an IO thread.
     */
    suspend fun recording(dash: DashManifest, around: List<LongRange>): List<SeparatedBreak>? = lock.withLock {
        val lengthMs = dash.durationMs
        if (dash.dynamic || lengthMs == C.TIME_UNSET || lengthMs <= 0) return@withLock null
        if (around.isEmpty()) return@withLock emptyList()
        // What was read of each segment, by its height and start (see Separators.Read), or null.
        val read = HashMap<Pair<Int, Long>, Separators.Read?>()
        // As far beyond each place as a run of blacks reaches, so that one across its edge is read
        // whole, then further while one is found near an edge (see [widened]).
        val reach = Separators.WIDE_GAP_MS
        var places = around.map { maxOf(0L, it.first - reach)..minOf(lengthMs, it.last + reach) }
        while (true) {
            // In slices, as a rendition gives at most MOST segments at a time.
            val todo = places.flatMap { place ->
                (place.first until place.last step SLICE_MS).flatMap { segments(dash, it, minOf(it + SLICE_MS, place.last)) }
            }.distinctBy { it.height to it.startMs }.filter { (it.height to it.startMs) !in read }
            val got = arrayOfNulls<Separators.Read>(todo.size)
            repeat(TRIES) {
                val missing = todo.indices.filter { got[it] == null }
                if (missing.isNotEmpty()) {
                    coroutineScope {
                        val gate = Semaphore(AT_ONCE)
                        missing.map { i -> async { gate.withPermit { ensureActive(); got[i] = separators(todo[i]) } } }.awaitAll()
                    }
                }
            }
            todo.forEachIndexed { i, segment -> read[segment.height to segment.startMs] = got[i] }
            val wider = widened(places, recorded(read, edgeJoined), 0L..lengthMs)
            if (wider == places) break
            places = wider
        }
        if (read.isEmpty()) return@withLock null
        if (read.values.count { it == null } * MISSED_IN > read.size) return@withLock null
        Separators.found(recorded(read, edgeJoined))
    }

    // What [segment] tells (see Separators.read); null when it cannot be read.
    private fun separators(segment: Segment): Separators.Read? =
        http.frames(segment)?.let { Separators.read(it, segment.startMs, segment.durationMs, Separators.BLACKS.getValue(segment.height)) }

    companion object {
        private const val AT_ONCE = 6

        /**
         * The separators of a recording's segments [read], by height and start, null where one
         * could not be read, with those an edge cuts where [edges].
         */
        internal fun recorded(read: Map<Pair<Int, Long>, Separators.Read?>, edges: Boolean): List<Long> =
            joined(read.entries.filter { it.value != null }.groupBy({ it.key.first }, { it.value!! }).mapValues { (_, segments) -> segments.sortedBy { it.startMs } }, edges)

        /**
         * The separators of the segments [read] of each rendition, by its height, in the order they
         * play, with those an edge cuts where [edges] (see Separators.joined).
         */
        internal fun joined(read: Map<Int, List<Separators.Read>>, edges: Boolean): List<Long> =
            read.flatMap { (height, segments) -> if (edges) Separators.joined(segments, Separators.BLACKS.getValue(height)) else segments.flatMap { it.ends.asList() } }

        // A segment that cannot be read is asked for again at the next looks, TRIES times in all,
        // then AGAIN_MS later, and twice as long after each of the LATER tries that fail: the service
        // refuses one rendition of a small channel now and then for some minutes (Toute l'Histoire,
        // Automoto and AB 1 in November 2026), and answers again after. What it goes on refusing is
        // let be, rather than asked for every minute while in reach.
        private const val TRIES = 3
        private const val AGAIN_MS = 60_000L
        private const val LATER = 4

        /**
         * The stretches read for their blacks, [places], once those [ends] are known: each edge with
         * a black nearer than a run of blacks reaches (WIDE_GAP_MS) goes that much further, as the run
         * may go on past it, but not past [bounds]. A run cut short by an edge could end a break on a
         * black of the programme after it, where reading on finds it ends outside, and leaves it out;
         * a stretch about a black the player found takes in the whole of its break.
         */
        internal fun widened(places: List<LongRange>, ends: List<Long>, bounds: LongRange): List<LongRange> {
            val reach = Separators.WIDE_GAP_MS
            fun near(edge: Long) = ends.any { it > edge - reach && it < edge + reach }
            return places.map { place ->
                val from = if (place.first > bounds.first && near(place.first)) maxOf(bounds.first, place.first - reach) else place.first
                val to = if (place.last < bounds.last && near(place.last)) minOf(bounds.last, place.last + reach) else place.last
                from..to
            }
        }

        /**
         * Whether the playhead at [atMs] came there, for [planned]: at the first look ([lastAtMs]
         * null), or by a seek, not where it was a look ago nor as far on as it could have played in
         * [elapsedMs] since, out of what the player had read by the look before ([covered] false, see
         * PlayedSeparators.Heard). Within that, it plays what the player told of as it read it: a
         * rewind of a few seconds is no landing.
         */
        internal fun came(lastAtMs: Long?, atMs: Long, elapsedMs: Long, covered: Boolean): Boolean =
            lastAtMs == null || (!covered && (atMs < lastAtMs - JUMP_MS || atMs > lastAtMs + elapsedMs + JUMP_MS))

        /**
         * Where to read about the playhead at [atMs], from the stretches read so far, [places] (ms
         * since 1970). Where it [came], by a seek, a skip or at the start, FAR_MS behind it for the
         * break it may be in, and as far ahead as a run of separators reaches: further on, what the
         * player downloads from there tells, a minute or two ahead, and each separator it found
         * outside what was read is read about (see PlayedSeparators). [widened] takes each stretch on
         * while a run goes on. While nothing tells ([played] null) once the player has had SETTLE_MS
         * to read on from where it came ([settling] false), all of FAR_MS on each side, as when
         * nothing ever comes from it. In order, joined where they meet, none ending further back than
         * what is kept.
         */
        internal fun planned(places: List<LongRange>, played: List<Long>?, atMs: Long, came: Boolean, settling: Boolean): List<LongRange> {
            val more = ArrayList(places)
            if (came) {
                more += (atMs - FAR_MS)..(atMs + Separators.WIDE_GAP_MS)
            } else if (played == null && !settling) {
                more += (atMs - FAR_MS)..(atMs + FAR_MS)
            }
            for (end in played.orEmpty()) {
                if (more.none { end in it }) more += (end - Separators.WIDE_GAP_MS)..(end + Separators.WIDE_GAP_MS)
            }
            val out = ArrayList<LongRange>()
            for (place in more.sortedBy { it.first }) {
                val last = out.lastOrNull()
                if (last != null && place.first <= last.last) out[out.size - 1] = last.first..maxOf(last.last, place.last) else out += place
            }
            return out.filter { it.last >= atMs - KEPT_MS }
        }

        /** Whether a segment that could not be read, as [miss] says, is to be asked for again at [nowMs]. */
        internal fun again(miss: Miss?, nowMs: Long): Boolean {
            if (miss == null) return false
            val later = miss.times - TRIES
            return later < 0 || (later < LATER && nowMs - miss.atMs >= AGAIN_MS shl later)
        }

        // Read this far behind the playhead where it comes, and on each side while nothing comes from
        // the player: further than a break lasts, so that one the playhead is in is known from its
        // first separator to its last.
        private const val FAR_MS = 480_000L

        // What was read is kept this far behind the playhead: a break longer than FAR_MS keeps its
        // start, and with it the time it began (see AdBreaks.current).
        internal const val KEPT_MS = 2 * FAR_MS

        // A playhead further than this from where it could be a look later came there by a seek.
        private const val JUMP_MS = 5_000L

        // The player reads on from where the playhead came within a few seconds: only when what it
        // read still does not reach past the playhead this long after is all read.
        private const val SETTLE_MS = 20_000L

        // Segments are read up to this close to the live point. The player keeps it 30 s behind the
        // newest segment, as none of these channels sets a latency of its own (November 2026), and
        // every segment there could be read: reading on to it shows a break's last blacks sooner.
        private const val NOT_YET_MS = 1_000L

        // Nor any that starts closer than this to where the newest one ends by now, should a channel
        // set a latency that brings the live point near it: a segment is not always readable the
        // moment it is listed. The receiver reads the same way.
        private const val FRESH_MS = 8_000L

        // The most segments of a rendition listed at once, for a manifest that would give them too
        // short.
        private const val MOST = 1000

        // A recording's segments are listed this much at a time, under MOST; its breaks are told when
        // all but one in MISSED_IN of them could be read.
        private const val SLICE_MS = 1_800_000L
        private const val MISSED_IN = 10

        /**
         * The segments of the video renditions of [dash] that [Separators.BLACKS] lists, the lowest
         * of each height there, that play between [fromMs] and [toMs] (ms since 1970 on a live stream,
         * from its start in a recording), in order for each.
         */
        fun segments(dash: DashManifest, fromMs: Long, toMs: Long): List<Segment> {
            val out = ArrayList<Segment>()
            // A live stream's times are of day, a recording's from its start.
            val zeroMs = if (dash.dynamic) dash.availabilityStartTimeMs else 0L
            if (zeroMs == C.TIME_UNSET || toMs <= fromMs) return out
            for (i in 0 until dash.periodCount) {
                val period = dash.getPeriod(i)
                val periodMs = zeroMs + period.startMs
                val lengthUs = dash.getPeriodDurationUs(i)
                val reps = period.adaptationSets.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { it.representations }
                    .filter { it.format.bitrate > 0 && it.format.height in Separators.BLACKS }
                    .groupBy { it.format.height }.values.map { same -> same.minBy { it.format.bitrate } }
                for (rep in reps) {
                    val index = rep.index ?: continue
                    val base = rep.baseUrls.firstOrNull()?.url ?: continue
                    val count = index.getSegmentCount(lengthUs)
                    val last = if (count == DashSegmentIndex.INDEX_UNBOUNDED.toLong()) Long.MAX_VALUE else index.firstSegmentNum + count - 1
                    var n = maxOf(index.firstSegmentNum, index.getSegmentNum(Util.msToUs(maxOf(0L, fromMs - periodMs)), lengthUs))
                    var listed = 0
                    while (n <= last && listed < MOST) {
                        val start = periodMs + Util.usToMs(index.getTimeUs(n))
                        if (start >= toMs) break
                        val duration = Util.usToMs(index.getDurationUs(n, lengthUs))
                        if (duration <= 0) break
                        if (start + duration > fromMs) {
                            val where = index.getSegmentUrl(n)
                            out += Segment(start, duration, where.resolveUri(base), where.start, rep.format.height)
                            listed++
                        }
                        n++
                    }
                }
            }
            return out
        }
    }
}

// A segment's header, to the end of its first moof, was 2609 bytes in every rendition of these
// channels in November 2026; more is read when it is longer.
private const val HEAD_BYTES = 4096

/**
 * The sizes of the frames of [segment], from its header alone, none where it gives them a length no
 * video has (see Separators.trusted); null when it cannot be read.
 */
internal fun DataSource.Factory.frames(segment: Segment): IntArray? {
    fun fetch(length: Int): ByteArray? = try {
        val spec = DataSpec.Builder().setUri(segment.uri).setPosition(segment.offset).setLength(length.toLong()).build()
        DataSourceInputStream(createDataSource(), spec).use { it.readBytes() }
    } catch (e: IOException) {
        null
    } catch (e: RuntimeException) {
        // What a manifest gives for an address or a range may be anything, as a negative offset.
        null
    }
    var bytes = fetch(HEAD_BYTES) ?: return null
    val end = Separators.moofEnd(bytes) ?: return null
    if (end > bytes.size) bytes = fetch(end) ?: return null
    return Separators.frames(bytes, segment.durationMs)
}

// Nothing is looked for this close to the live point: a break goes on for minutes, and there would
// be nowhere to skip to.
private const val BEHIND_MS = 30_000L
private const val LOOK_EVERY_MS = 4_000L

/**
 * Has this skipper follow the separators of the live stream [player] plays (see [SeparatorBreaks]):
 * while it is watched behind the live point, the breaks around the playhead are kept up to date, for
 * [AdSkipper.tick] to skip or offer, read about those [played] finds in what the player downloads
 * itself when given, with the blacks a segment's edge cuts where [edgeJoined] (see
 * PlaybackSource.edgeJoined). Only for a channel that has them: see PlaybackSource.separatedBreaks.
 * Never returns; to be cancelled with the screen.
 */
suspend fun AdSkipper.followSeparators(player: Player, window: Timeline.Window, played: PlayedSeparators?, edgeJoined: Boolean) {
    val breaks = SeparatorBreaks(edgeJoined)
    // The manifest last seen and when it came: its newest segment ends that much further on by now.
    var seen: DashManifest? = null
    var cameMs = 0L
    while (true) {
        val dash = player.currentManifest as? DashManifest
        if (dash !== seen) {
            seen = dash
            cameMs = System.currentTimeMillis()
        }
        val at = LivePlayback.playheadEpochMs(player, window)
        val behind = LivePlayback.behindLiveEdgeMs(player, window)
        // Where the newest media ends by now: where the window, as behindLiveEdgeMs has just read it,
        // ends, plus the time since its manifest came.
        val newest = if (window.windowStartTimeMs != C.TIME_UNSET && window.durationUs != C.TIME_UNSET) {
            window.windowStartTimeMs + window.durationMs + (System.currentTimeMillis() - cameMs)
        } else {
            null
        }
        // What the player read is taken at the live point too, for a rewind from there.
        val heard = at?.let { played?.around(it) }
        if (dash != null && at != null && behind > BEHIND_MS) {
            val known = withContext(Dispatchers.IO) { breaks.around(dash, at, at + behind, newest, heard) }
            separated(known.breaks, known.ends)
        }
        delay(LOOK_EVERY_MS)
    }
}
