// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.dash.manifest.DashManifest
import it.allard.etincelle.core.model.PlaybackSource
import java.io.DataInputStream
import java.io.File
import java.util.TreeMap
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * What a channel aired in its breaks, by the sizes of its frames (see [AiredBefore]), kept in a
 * file of [directory] named after [channel] from one viewing to the next: what aired in the last
 * [KEPT_MS], [MOST_VALUES] at the most, the newest kept. [directory] is the libraries' own: a file
 * of it not written for that long, as that of a channel that learnt nothing since, is removed when
 * any is first read. What the other channels' files hold is set against too (see [all]): the same
 * adverts air on many channels, and come out the same in their frames. For one thread at a time,
 * not the main one: it reads and writes its file.
 */
class AiredLibrary(directory: File, channel: String) {
    private val file = ChannelFile(directory, channel, MAGIC, KEPT_MS)
    private var loaded: ArrayList<AiredBefore.Stretch>? = null

    // What the other channels' files held when first asked for, and all that is set against, as
    // it stood at version.
    private var others: List<AiredBefore.Stretch>? = null
    private var every: List<AiredBefore.Stretch>? = null
    private var everyOf = -1

    /** Raised each time what is kept changes. */
    internal var version = 0
        private set

    /** The stretches kept, in order: none while the file cannot be read. */
    internal fun stretches(): List<AiredBefore.Stretch> = own().orEmpty()

    // What is kept, read once; null while the file cannot be read.
    private fun own(): ArrayList<AiredBefore.Stretch>? = loaded ?: file.read(ArrayList(), ::parse)?.also { loaded = it }

    /**
     * The stretches kept and those the other channels' files of the directory hold, in order:
     * [MOST_VALUES] at the most in all, as a window is set against each value, this channel's own
     * first, newest first, as its trailers and cards air on it alone, then the others' newest. Those
     * of the other channels are read once: none is learnt while this one is watched.
     */
    internal fun all(): List<AiredBefore.Stretch> {
        every?.takeIf { everyOf == version }?.let { return it }
        val theirs = others ?: file.others(ArrayList(), ::parse).flatten().also { others = it }
        val out = ArrayList<AiredBefore.Stretch>()
        var left = MOST_VALUES
        for (stretch in stretches().sortedByDescending { it.startMs } + theirs.sortedByDescending { it.startMs }) {
            if (stretch.values.size > left) break
            left -= stretch.values.size
            out += stretch
        }
        out.sortBy { it.startMs }
        every = out
        everyOf = version
        return out
    }

    /**
     * Keeps [stretch], in place of what was kept of the same time. Where some of that begins later,
     * it keeps that beginning, and goes on to the end of [stretch] when that is further: watched on
     * or again, a break can be placed from sooner, from within the programme, once the one before
     * it is not known any more (see [PlacedBreaks.parted]). False when it could not be written, and
     * is then kept until the app stops only, or when the file could not be read, and is then not
     * kept at all.
     */
    internal fun learn(stretch: AiredBefore.Stretch): Boolean {
        if (stretch.values.isEmpty()) return true
        // Not over a file that could not be read for now: what it holds would be lost.
        val all = own() ?: return false
        val later = all.filter { it.startMs > stretch.startMs && it.startMs < stretch.endMs }.maxByOrNull { it.startMs }
        if (later != null && later.endMs >= stretch.endMs) return true
        val new = if (later != null) AiredBefore.cut(stretch, later.startMs..stretch.endMs) else stretch
        // Learnt again as it was, as when the screen comes back: nothing changes.
        if (all.any { it.startMs == new.startMs && it.values.size == new.values.size }) return true
        all.removeAll { it.startMs < new.endMs && it.endMs > new.startMs }
        all += new
        all.sortBy { it.startMs }
        val newest = all.last().startMs
        all.removeAll { it.startMs < newest - KEPT_MS }
        while (all.size > 1 && all.sumOf { it.values.size } > MOST_VALUES) all.removeAt(0)
        version++
        return write(all)
    }

    // What a file holds after its magic, the stretches of the last KEPT_MS; null where it is not what
    // was written. What was kept before a long pause is too old by now, whatever was the newest
    // then: a file not written since holds nothing else, this channel's or another's (see
    // ChannelFile).
    private fun parse(data: DataInputStream): ArrayList<AiredBefore.Stretch>? {
        val oldest = System.currentTimeMillis() - KEPT_MS
        val out = ArrayList<AiredBefore.Stretch>()
        val count = data.readInt()
        var left = MOST_VALUES
        repeat(count.coerceIn(0, MOST_STRETCHES)) {
            val startMs = data.readLong()
            val frameMs = data.readDouble()
            val length = data.readInt()
            if (length !in 1..left || !(frameMs > 0)) return null
            left -= length
            out += AiredBefore.Stretch(startMs, frameMs, ByteArray(length).also { data.readFully(it) })
        }
        out.removeAll { it.startMs < oldest }
        return out
    }

    private fun write(all: List<AiredBefore.Stretch>): Boolean = file.write { data ->
        data.writeInt(all.size)
        for (stretch in all) {
            data.writeLong(stretch.startMs)
            data.writeDouble(stretch.frameMs)
            data.writeInt(stretch.values.size)
            data.write(stretch.values)
        }
    }

    private companion object {
        const val MAGIC = 0x41495231

        // Three days: a channel's trailers and cards air again for days, its adverts for weeks.
        const val KEPT_MS = 72 * 3_600_000L

        // 250 000 values are 2 h 45 of breaks, about 35 of them: a window is set against each one
        // of them, 14 ms of a Raspberry Pi 4 for 59 000.
        const val MOST_VALUES = 250_000
        const val MOST_STRETCHES = 2_000
    }
}

/**
 * Reads the sizes of the frames of a live stream about its breaks by the blacks, from the header
 * of each segment of the lowest of its renditions that [Separators.BLACKS] lists: learns into
 * [library] those the pictures placed surely, as far as they placed them, from the second black, or
 * from where they begin after it (before it, the end of a programme can pass for the break's start,
 * which is not to be kept and found again, even where the pictures begin the break at its first) to where the programme was
 * seen back, or to the last advert's end its blacks tell where the logo is read back late (see
 * [SeparatedBreak.asked]) and on to the end of the channel's own trailers its mark tells, and tells what aired before in and about the others, and before and
 * after those (see
 * [AiredBefore]); on a channel without blacks that airs the same adverts, in and about its breaks
 * by the logo only, and on one with them in and about those too, outside what its blacks place
 * surely (see PlaybackSource.airedByLogo). The headers
 * are read again where [SeparatorBreaks] read them for their blacks, of which it keeps only those.
 * One instance per stream watched; calls to [around] are taken one at a time.
 */
internal class AiredReader(private val library: AiredLibrary) {
    private val http = DefaultHttpDataSource.Factory()
    private val lock = Mutex()

    private class Frames(val durationMs: Long, val sizes: IntArray)

    // The frames of each segment read, by its start (ms since 1970), and those that could not be,
    // with how many times each was asked for and when last.
    private val read = TreeMap<Long, Frames>()
    private val missed = HashMap<Long, SeparatorBreaks.Miss>()

    // What a window asked about hit, with the stretches of the library it was not set against, by
    // their start (see around), and what led to it, null when set against all the others (see
    // AiredBefore.hits).
    private class Told(val hits: List<AiredBefore.Hit>, val apart: List<Long>, val led: List<AiredBefore.Hit>?)

    // That of each window, by where it begins, as [library] stood at [toldOf].
    private val told = TreeMap<Long, Told>()
    private var toldOf = -1

    // Where what was learnt of each break ends, by where it begins.
    private val learnt = HashMap<Long, Long>()

    /**
     * Whether the last call to [around] left windows from the playhead on not asked about: what a
     * skip can still use, where the call is worth making again without waiting.
     */
    var ahead = false
        private set

    /**
     * What aired before in and about the [breaks] of the stream [dash] describes that are near
     * [atMs], the playhead, and not placed surely, from [BEFORE_MS] before the first black of each
     * to [AFTER_MS] past where its blacks end it, as [AiredBefore.runs] gives it and
     * [AiredBefore.same] keeps it, with the live point at [liveMs] (ms since 1970); of one placed
     * surely, only what lies before where it is placed from and after where it is placed to (see
     * [about]), set against what this channel or another kept (see [AiredLibrary.all]); in and
     * about the breaks by the logo given, [guesses], near the playhead too, outside what the
     * breaks placed surely hold (see [aboutGuess]). Reads the segments it still needs, one that cannot be read asked
     * for again as [SeparatorBreaks.again] has it, and asks about the windows not asked about yet
     * for [BUDGET_MS] at the most, the rest at the next calls (see [ahead]): for an IO thread.
     */
    suspend fun around(dash: DashManifest, atMs: Long, liveMs: Long, breaks: List<SeparatedBreak>, guesses: List<Guess> = emptyList()): List<LongRange> = lock.withLock {
        ahead = false
        val untilMs = liveMs - NOT_YET_MS
        val now = SystemClock.elapsedRealtime()
        val near = breaks.filter { maxOf(it.range.last, it.placed?.last ?: 0L) > atMs - FAR_MS && it.firstMs < atMs + FAR_MS }
        val sure = near.filter { it.placed != null && !it.weak }
        val toLearn = unlearnt(sure, learnt, atMs, untilMs)
        // Nothing is asked about while nothing is kept to set it against: only what is to be learnt is read.
        val asked = if (library.all().isEmpty()) {
            emptyList()
        } else {
            val held = sure.mapNotNull { it.placed }
            near.flatMap { about(it, untilMs) } + guesses.filter { it.range.last > atMs - FAR_MS && it.range.first < atMs + FAR_MS }.flatMap { aboutGuess(it, untilMs, held) }
        }
        val listed = (toLearn + asked).flatMap { SeparatorBreaks.segments(dash, it.first, it.last) }
        val lowest = listed.minOfOrNull { it.height }
        // None older than what is kept: it would be dropped below, and read again at each call.
        val wanted = listed.filter { it.height == lowest && it.startMs >= atMs - KEPT_MS && it.startMs !in read && missed[it.startMs].let { miss -> miss == null || now - miss.atMs >= AGAIN_MS && SeparatorBreaks.again(miss, now) } }
            .distinctBy { it.startMs }
        val got = each(wanted, AT_ONCE) { _, segment -> http.frames(segment) }
        wanted.forEachIndexed { i, segment ->
            val sizes = got[i]
            if (sizes == null) {
                missed[segment.startMs] = SeparatorBreaks.Miss((missed[segment.startMs]?.times ?: 0) + 1, now)
            } else {
                missed.remove(segment.startMs)
                // One whose header gives its frames a length no video has comes with none (see
                // frames) and is kept as read, with nothing in it: a stream is not trusted to say how
                // many values a second are compared.
                read[segment.startMs] = Frames(segment.durationMs, sizes)
            }
        }
        read.headMap(atMs - KEPT_MS).clear()
        missed.keys.removeAll { it < atMs - KEPT_MS }
        told.headMap(atMs - KEPT_MS).clear()
        val pieces = pieces()
        for (range in toLearn) {
            // Only once read whole: a piece that holds it all, to the last frames of its last
            // segment, which have no value of their own.
            val piece = pieces.firstOrNull { it.startMs <= range.first && it.endMs + (AiredBefore.FRAMES - 1) * it.frameMs >= range.last } ?: continue
            library.learn(AiredBefore.cut(piece, range))
            learnt[range.first] = range.last
        }
        if (library.version != toldOf) {
            told.clear()
            toldOf = library.version
        }
        val known = library.all()
        if (known.isEmpty() || asked.isEmpty()) return@withLock emptyList()
        // Only what is asked about now counts: what was found in a break since placed surely is
        // that break's.
        told.keys.removeAll { whenMs -> asked.none { whenMs in it } }
        // What is asked about a break is not set against what is kept of that break itself,
        // whatever the pictures make of it by now, placed or not: only against what aired at
        // another time. A window's hits are kept with the stretches it was not set against, and it
        // is asked about again only when those change, not each time its break gains a black.
        val own = near.flatMap { s -> about(s, untilMs).map { it to s.firstMs..maxOf(s.range.last, s.placed?.last ?: 0L) } }
        val leftOutBy = HashMap<List<LongRange>, List<Long>>()
        fun leftOut(whenMs: Long): List<Long> {
            val itself = own.filter { whenMs in it.first }.map { it.second }
            return leftOutBy.getOrPut(itself) { known.filter { k -> itself.any { k.startMs < it.last && k.endMs > it.first } }.map { it.startMs } }
        }
        class Window(val piece: AiredBefore.Stretch, val at: Int, val whenMs: Long)
        val windows = pieces.filter { piece -> asked.any { it.first < piece.endMs && it.last > piece.startMs } }.flatMap { piece ->
            AiredBefore.starts(piece).map { Window(piece, it, AiredBefore.timeOf(piece, it)) }.filter { w -> asked.any { w.whenMs in it } }
        }
        // The windows set against the whole library on either side of each of the others, one that
        // is not asked about being in no run; none for those themselves (see AiredBefore.leads).
        val byTime = windows.associateBy { it.whenMs }
        fun leads(w: Window): List<Window>? = AiredBefore.leads(w.piece, w.at).takeIf { it.singleOrNull() != w.at }
            ?.mapNotNull { byTime[AiredBefore.timeOf(w.piece, it)] }
        fun settled(w: Window): Boolean {
            val it = told[w.whenMs] ?: return false
            val leads = leads(w)
            return it.apart == leftOut(w.whenMs) && (leads == null || leads.all(::settled) && it.led == leads.flatMap { lead -> told.getValue(lead.whenMs).hits })
        }
        fun tell(w: Window) {
            val leads = leads(w)
            leads?.filterNot(::settled)?.forEach(::tell)
            if (settled(w)) return
            val out = leftOut(w.whenMs)
            val led = leads?.flatMap { told.getValue(it.whenMs).hits }
            told[w.whenMs] = Told(AiredBefore.hits(w.piece, w.at, if (out.isEmpty()) known else known.filter { it.startMs !in out }, led), out, led)
        }
        // Those not asked about yet, from the playhead on first: what is behind it is of use only
        // once gone back to.
        val todo = windows.filterNot(::settled).sortedWith(compareBy({ it.whenMs < atMs - AiredBefore.WINDOW_MS }, { it.whenMs }))
        var done = 0
        val began = SystemClock.elapsedRealtime()
        for (window in todo) {
            coroutineContext.ensureActive()
            tell(window)
            done++
            if (SystemClock.elapsedRealtime() - began > BUDGET_MS) break
        }
        ahead = todo.getOrNull(done)?.let { it.whenMs >= atMs - AiredBefore.WINDOW_MS } == true
        val frameMs = pieces.firstOrNull()?.frameMs ?: return@withLock emptyList()
        AiredBefore.runs(told.mapValuesTo(TreeMap()) { it.value.hits }, frameMs).filter { AiredBefore.same(it, pieces, known) }.map { it.span }
    }

    // The segments read, those in a row joined as one stretch each.
    private fun pieces(): List<AiredBefore.Stretch> {
        val out = ArrayList<AiredBefore.Stretch>()
        val row = ArrayList<IntArray>()
        var startMs = 0L
        var endMs = 0L
        var frameMs = 0.0
        fun close() {
            if (row.isNotEmpty()) out += AiredBefore.Stretch(startMs, frameMs, AiredBefore.values(row))
            row.clear()
        }
        for ((at, frames) in read) {
            if (frames.sizes.isEmpty()) {
                close()
                continue
            }
            val each = frames.durationMs.toDouble() / frames.sizes.size
            if (row.isEmpty() || abs(at - endMs) > 1 || abs(each - frameMs) > AiredBefore.SAME_FRAME_MS) {
                close()
                startMs = at
                frameMs = each
            }
            row += frames.sizes
            endMs = at + frames.durationMs
        }
        close()
        return out
    }

    companion object {
        /**
         * What is to be learnt of the breaks placed surely, [sure], with the playhead at [atMs]: the
         * adverts of each, none past [untilMs], as soon as it is placed, as the break before it, which
         * tells where it begins (see [PlacedBreaks.parted]), may not be known later. [learnt] is what
         * was, where each stretch of it ends by where it begins. A break is learnt again where it
         * begins later than that, or goes on past it, once no more of its blacks can follow: they are
         * read FAR_MS ahead of the playhead, and are WIDE_GAP_MS apart at the most, those of one found
         * where the logo is away aside. Nearer the live point than that, more of them can still air: it
         * is learnt again each time it goes on. Not once its first black can be let go (see KEPT_MS):
         * it would be learnt from further in each time one more is.
         */
        fun unlearnt(sure: List<SeparatedBreak>, learnt: Map<Long, Long>, atMs: Long, untilMs: Long): List<LongRange> = sure.filter { s ->
            val a = s.adverts
            a.first < a.last && a.last <= untilMs && learnt.filter { (from, to) -> from < a.last && to > a.first }.all { (from, to) ->
                s.firstMs > atMs - KEPT_MS + Separators.WIDE_GAP_MS && (a.first > from || a.last > to && a.last <= atMs + FAR_MS - Separators.WIDE_GAP_MS)
            }
        }.map { it.adverts }

        /**
         * What is asked about of the break [s], none of it past [untilMs]: from [BEFORE_MS] before
         * its first black to [AFTER_MS] past where its blacks end it, or where a logo learnt
         * faintly placed it; of one placed surely, to where it is placed from, and from where it is
         * placed to for [AFTER_MS]: what aired before there and touches it leads into it or follows
         * on from it, as where its logo was seen back too soon (see [AdBreaks.guessedBreak]), what
         * does not is skipped on its own as elsewhere, and the rest of it is known.
         */
        fun about(s: SeparatedBreak, untilMs: Long): List<LongRange> {
            val placed = s.placed?.takeIf { !s.weak }
            val asked = if (placed != null) {
                listOf(s.firstMs - BEFORE_MS..placed.first, placed.last..placed.last + AFTER_MS)
            } else {
                listOf(s.firstMs - BEFORE_MS..maxOf(s.range.last, s.placed?.last ?: 0L) + AFTER_MS)
            }
            return asked.map { it.first..minOf(it.last, untilMs) }.filter { it.first <= it.last }
        }

        /**
         * What is asked about of the break by the logo [guess], none of it past [untilMs]: from
         * [BEFORE_MS] before the logo went, as adverts may begin before the pictures tell it gone,
         * to as long after it came back; of one given as sure, skipped whole as every one is where
         * every break is (see AdSkipper.guesses), only that much before where the logo went and on
         * either side of where it came back, where the skip lands short of it (see
         * AdBreaks.guessedBreak). Nothing of what lies in one of [held], where breaks by the
         * blacks are placed surely on a channel that has both: that is known (see [about]).
         */
        fun aboutGuess(guess: Guess, untilMs: Long, held: List<LongRange> = emptyList()): List<LongRange> {
            val r = guess.range
            val asked = if (guess.sure) {
                listOf(r.first - BEFORE_MS..r.first, r.last - BEFORE_MS..r.last + BEFORE_MS)
            } else {
                listOf(r.first - BEFORE_MS..r.last + BEFORE_MS)
            }
            val outside = held.fold(asked) { left, h ->
                left.flatMap { if (h.last <= it.first || h.first >= it.last) listOf(it) else listOf(it.first..h.first, h.last..it.last).filter { piece -> piece.first < piece.last } }
            }
            return outside.map { it.first..minOf(it.last, untilMs) }.filter { it.first <= it.last }
        }

        private const val AT_ONCE = 6

        // Kept as long as the blacks are (see SeparatorBreaks), and read half as far from the
        // playhead, as they are.
        private const val KEPT_MS = SeparatorBreaks.KEPT_MS
        private const val FAR_MS = KEPT_MS / 2

        // Nothing is read this close to the live point: its segments are not all there yet.
        private const val NOT_YET_MS = 10_000L

        // What is asked about of a break: from a minute before its first black, as adverts begin
        // before it, to three minutes past where its blacks end it, over the channel's trailers;
        // of one placed surely, the same on either side of it (see about).
        const val BEFORE_MS = 60_000L
        const val AFTER_MS = 180_000L

        // The windows are asked about this long at a call, the rest at the next: a quarter of a
        // second on while some are left from the playhead on, most of one processor then, as a
        // skip, unasked or by the button, needs them before playback is there (on a Chromecast
        // with Google TV in December 2026, a quarter of one processor went through 0.7 s of a
        // break a second, and the break was played before it was known), four seconds on for
        // those behind it.
        private const val BUDGET_MS = 1_000L

        // A segment that could not be read is not asked for again sooner than this, however soon
        // the next call comes.
        private const val AGAIN_MS = 4_000L
    }
}

private const val AIRED_BEHIND_MS = 30_000L
private const val AIRED_EVERY_MS = 4_000L

// The pause before the reader is called again where it left windows from the playhead on.
private const val AIRED_AHEAD_MS = 250L

/**
 * Has this skipper learn into [library] what the channel [player] plays airs in its breaks, and
 * tell what of it airs again (see [AiredReader]), while it is watched behind the live point, for
 * [AdSkipper.tick] to skip. Only for a channel whose breaks by the blacks are placed (see
 * PlaybackSource.placedBreaks), or one whose breaks by the logo air the same adverts (see
 * PlaybackSource.airedByLogo), which learns nothing of its own where it has no blacks; those
 * breaks are looked through only where what aired before is skipped unasked
 * ([AdSkipper.skipsSure]). Never returns; to be cancelled with the screen.
 */
suspend fun AdSkipper.followAired(player: Player, window: Timeline.Window, library: AiredLibrary) {
    val reader = AiredReader(library)
    while (true) {
        val dash = player.currentManifest as? DashManifest
        val at = LivePlayback.playheadEpochMs(player, window)
        val behind = LivePlayback.behindLiveEdgeMs(player, window)
        var ahead = false
        if (dash != null && at != null && behind > AIRED_BEHIND_MS) {
            val source = player.currentMediaItem?.localConfiguration?.tag as? PlaybackSource
            val standing = standing(source)
            val guesses = if (source?.airedByLogo == true && skipsSure) guesses() else emptyList()
            aired(withContext(Dispatchers.IO) { reader.around(dash, at, at + behind, standing, guesses) })
            ahead = reader.ahead
        }
        delay(if (ahead) AIRED_AHEAD_MS else AIRED_EVERY_MS)
    }
}
