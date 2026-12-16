// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.dash.manifest.DashManifest
import it.allard.etincelle.core.model.LiveThumbnails
import it.allard.etincelle.core.model.PlaybackSource
import java.io.IOException
import java.util.TreeMap
import java.util.TreeSet
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Finds the ad breaks of a live channel watched behind the live point, from the pictures the service
 * keeps of it ([LiveThumbnails]), by the logo that is in a corner through the programme and gone
 * during the adverts (see [BreakGuess]). It finds the whole interruption, trailers and sponsors'
 * words included, and is for the channels whose stream marks nothing, or too little: on one that
 * marks its breaks, where what it adds around them can run into the programme, it only reads the
 * pictures about the end of a marked break, for its tail (see [PlacedBreaks.tail]), which the
 * captions about them tell too (see [LiveCaptions]).
 * An advert with something of its own in a logo's corner can pass for the programme: the break then
 * ends early, in the adverts, or is not found.
 *
 * The logo is learnt from the pictures of the forty minutes around what is being watched, a show
 * having graphics of its own, and learnt again as playback moves on. Then the pictures around the
 * playhead are read as it goes, one every few seconds of playback, and further on while a stretch
 * without the logo has not ended. One instance per channel being played, kept while the screen is
 * stopped and started again (see [of]); calls to [around] are taken one at a time.
 */
internal class LiveBreaks(private val thumbnails: LiveThumbnails, private val logos: LogoBank? = null, private val screens: ScreenBank? = null) {
    private val http = DefaultHttpDataSource.Factory()
    private val step = thumbnails.intervalSec.toLong()
    private val lock = Mutex()

    /** The reader of the channel's captions, for the tails of its marked breaks: kept as this is. */
    val captions = LiveCaptions()

    private var logo: Logo? = null
    // Whether the earlier pictures were searched for the channel's logo, which is done once (see [kept]).
    private var searchedBack = false
    private var learntAt = Long.MIN_VALUE
    // The learns in a row that found no logo.
    private var failures = 0
    private var width = 0
    private var height = 0

    // What each picture read has of the logo, by its time (s since 1970, a multiple of the step).
    private val scores = TreeMap<Long, Double>()
    // The same of the show's own logo, when one was learnt beside the channel's.
    private val lowerScores = TreeMap<Long, Double>()
    // The glance of each picture read (see [BreakGuess.glance]), by its time.
    private val glances = TreeMap<Long, ByteArray>()
    // The times of the pictures read that show the channel's mark on its own trailers (see
    // [TrailerMark]), looked for only where asked ([marking]).
    private val marks = TreeSet<Long>()
    private var marking = false
    // The times of the pictures read that are among the channel's screens kept (see [ScreenBank]),
    // and the first blacks of the breaks learnt for them.
    private val screened = TreeSet<Long>()
    private val learnt = TreeSet<Long>()

    // The pictures that could not be had, with how many times each was asked for.
    private val missed = HashMap<Long, Int>()

    // The breaks the last look found.
    private var found: List<Guess> = emptyList()

    /**
     * What a look found: the breaks around the playhead by the logo, and the pictures read about it
     * as [PlacedBreaks] takes them, null before a logo is learnt.
     */
    class Looked(val guesses: List<Guess>, val pictures: LogoTrack.Shares?)

    /**
     * The breaks around the playhead, at [atMs] with the live point at [liveMs] (ms since 1970), as
     * far as they are known, in the same time. Reads the pictures it still needs: for an IO thread.
     * Without [back], a break [atMs] is in is not followed back to where it began, as where a marked
     * break ends only what comes after matters (see followLive). With [far], the pictures are read
     * [FAR_AHEAD_S] ahead of the playhead and not [AHEAD_S], for a break to be known that long
     * before playback is there. With [mark], on a channel that puts one on its own trailers (see
     * PlaybackSource.trailerMark), each picture read from then on is looked at for it.
     */
    suspend fun around(atMs: Long, liveMs: Long, back: Boolean = true, far: Boolean = false, mark: Boolean = false): Looked =
        lock.withLock {
            marking = mark
            look(atMs, liveMs, back, far).also { found = it.guesses }
        }

    private suspend fun look(atMs: Long, liveMs: Long, back: Boolean, far: Boolean): Looked {
        val at = atMs / 1000 / step * step
        // The last pictures are not there yet.
        val last = (liveMs / 1000 - NOT_YET_S) / step * step
        if (at > last) return Looked(emptyList(), null)
        // Not learnt again in a break: all that is known of it would be read again with the new logo,
        // and the break be lost the while. Once out of it, as late as a break may last.
        val since = abs(at - learntAt)
        val held = found.any { at * 1000 in it.range } && since <= LEARN_AGAIN_S + BreakGuess.LOGO_MAX_MS / 1000
        if (since > LEARN_AGAIN_S && !held) learn(at, last)
        val logo = logo ?: return Looked(emptyList(), null)
        read(logo, at - BACK_S, minOf(last, at + if (far) FAR_AHEAD_S else AHEAD_S))
        // A stretch without the logo is followed to where the programme is back, or was before it.
        for (more in 0 until MORE_TIMES) {
            val (first, gone) = known(logo, scores, at)
            // The show's logo is followed too: adverts can keep the channel's seen through half a
            // break (see BreakGuess.logoBreaks), which the show's alone then gives.
            val lowerGone = logo.lower?.let { known(it, lowerScores, at).second }
            val runs = BreakGuess.runs(BreakGuess.solid(gone), BreakGuess.BRIDGE) +
                lowerGone?.let { BreakGuess.runs(BreakGuess.solid(it), BreakGuess.BRIDGE) }.orEmpty()
            val until = first + gone.size * step
            val open = runs.any { it.last + BreakGuess.AROUND >= gone.size && (gone.size - it.first) * step <= FAR_S }
            // Back only for the break the playhead is in: one over before it has nothing to skip.
            val here = (at - first) / step
            val begun = runs.any { it.first < BreakGuess.AROUND && it.last >= here && (it.last + 1) * step <= FAR_S }
            if (open && until <= last) {
                read(logo, until, minOf(last, until + MORE_S))
            } else if (back && begun && first > at - FAR_S) {
                // No further back than a break the playhead is in can have begun: what is read
                // beyond is of no use, and is forgotten below only to be read again.
                read(logo, first - MORE_S, first - step)
            } else {
                break
            }
        }
        val (first, gone) = known(logo, scores, at)
        // Read at the same times as the first, so over the same pictures.
        val lowerGone = logo.lower?.let { known(it, lowerScores, at).second }
        // Anchored edges only with the channel's logo: a show's own alone does not tell a weather
        // forecast between two blocks of adverts from them.
        val seen = if (logo.channel) Array(gone.size) { glances[first + it * step] } else null
        // Those that could not be had are not read, for a break's edges.
        val lower = logo.lower
        val pictures = List(gone.size) { i ->
            val time = first + i * step
            val score = scores[time]
            if (score == null || time in missed) {
                Picture(time * 1000, null, null, false)
            } else {
                Picture(time * 1000, score / logo.usual, lower?.let { show -> lowerScores[time]?.let { it / show.usual } }, gone[i], time in marks, time in screened, still(time))
            }
        }
        scores.headMap(at - KEPT_S).clear()
        lowerScores.headMap(at - KEPT_S).clear()
        glances.headMap(at - KEPT_S).clear()
        marks.headSet(at - KEPT_S).clear()
        screened.headSet(at - KEPT_S).clear()
        learnt.headSet((at - KEPT_S) * 1000).clear()
        missed.keys.removeAll { it < at - KEPT_S }
        // Sure only by the channel's logo learnt clearly enough (see Logo.placing): a fainter one can
        // read as gone over the programme with the logo on screen. Its breaks keep the edges their
        // anchors draw in, which end them sooner.
        val guesses = BreakGuess.logoBreaks(gone, first * 1000, step * 1000, lowerGone, seen, logo.channel)
        return Looked(if (logo.placing) guesses else guesses.map { it.copy(sure = false) }, LogoTrack.Shares(logo, pictures))
    }

    // Whether the picture at [time] and the next are alike, as two of a card held are, whether or not
    // the next is among the channel's screens too: alike to a card is not alike to all it is alike to.
    private fun still(time: Long): Boolean {
        val one = glances[time] ?: return false
        val next = glances[time + step] ?: return false
        return BreakGuess.alike(BreakGuess.Seen(one), BreakGuess.Seen(next))
    }

    // The pictures read, without a gap, around [at]: the time of the first, and whether each is
    // without the logo.
    private fun known(logo: Logo, scores: TreeMap<Long, Double>, at: Long): Pair<Long, BooleanArray> {
        var first = at
        while (scores.containsKey(first - step)) first -= step
        var end = at
        while (scores.containsKey(end)) end += step
        val score = DoubleArray(((end - first) / step).toInt()) { scores[first + it * step] ?: logo.usual }
        return first to BreakGuess.gone(score, logo.usual, BooleanArray(score.size) { true })
    }

    // Reads the pictures from [from] to [to] that are not known yet. One that cannot be had counts
    // as showing the logo, which ends a break rather than making one, and is asked for again the
    // next times, a few of them.
    private suspend fun read(logo: Logo, from: Long, to: Long) {
        val wanted = (from..to step step).filter { it !in scores || (missed[it] ?: TRIES) < TRIES }
        if (wanted.isEmpty()) return
        val lower = logo.lower
        val mark = marking
        val got = each(wanted) { time ->
            luma(time)?.let { Read(logo.score(it), lower?.score(it), BreakGuess.glance(it, width, height), mark && TrailerMark.shown(it, width, height)) }
        }
        wanted.forEachIndexed { i, time ->
            val picture = got[i]
            if (picture == null) missed[time] = (missed[time] ?: 0) + 1 else missed.remove(time)
            scores[time] = picture?.score ?: logo.usual
            if (lower != null) lowerScores[time] = picture?.lower ?: lower.usual
            if (picture != null) glances[time] = picture.glance else glances.remove(time)
            if (picture?.mark == true) marks += time else marks -= time
            // Told against what is kept only without the logo, as a screen is (see PlacedBreaks.screens):
            // a few milliseconds each against a hundred breaks kept.
            val away = picture?.takeIf { it.score < PlacedBreaks.FAINT * logo.usual }
            if (away != null && screens?.screen(away.glance, time * 1000) == true) screened += time else screened -= time
        }
    }

    /**
     * Keeps the glances of the pictures read at [times] (ms since 1970), those about the break whose
     * first black is at [id], as the channel's screens (see [ScreenBank]): once for each break.
     */
    suspend fun keepScreens(id: Long, times: List<Long>) {
        lock.withLock {
            val screens = screens ?: return
            if (!learnt.add(id)) return
            screens.learn(times.mapNotNull { at -> glances[at / 1000]?.let { at to it } }, System.currentTimeMillis())
        }
    }

    // What a picture read has of the logo, of the show's beside it, its glance, and whether it
    // shows the channel's mark on its trailers.
    private class Read(val score: Double, val lower: Double?, val glance: ByteArray, val mark: Boolean)

    private suspend fun learn(at: Long, last: Long) {
        val times = (at - LEARN_SPAN_S..minOf(last, at + LEARN_SPAN_S) step LEARN_EVERY_S).toList()
        // Nothing changes until the pictures are in, and the earlier ones looked at where needed: a
        // learn cut short with the screen is done again.
        val pictures = each(times) { luma(it) }.filterNotNull()
        // None could be had, as when the connection is lost for a moment: what was learnt before
        // stays, and the learn is tried again as when it finds nothing.
        if (pictures.isEmpty()) {
            again(at)
            return
        }
        val own = logoIn(pictures)
        own?.takeIf { it.channel }?.let { remember(it.alone()) }
        own?.takeIf { it.channel }?.let { logos?.keep(it, height, System.currentTimeMillis()) }
        val found = own ?: kept(at, pictures)
        learntAt = at
        logo = found
        scores.clear()
        lowerScores.clear()
        glances.clear()
        marks.clear()
        screened.clear()
        missed.clear()
        if (found == null) again(at) else failures = 0
    }

    // Nothing learnt at [at]: tried again a little further on, then less and less often, as each try
    // fetches all its pictures again.
    private fun again(at: Long) {
        learntAt = at - LEARN_AGAIN_S + minOf(LEARN_AGAIN_S, LEARN_RETRY_S shl failures)
        if (LEARN_RETRY_S shl failures < LEARN_AGAIN_S) failures++
    }

    // The logo that stands out in [pictures], or null.
    private fun logoIn(pictures: List<ByteArray>): Logo? = LogoTrack(pictures.size, width, height).run {
        pictures.forEachIndexed { i, picture -> add(i, picture) }
        logo()
    }

    // [logo], the channel's, kept for when its pictures are read again.
    private fun remember(logo: Logo) {
        remembered[rememberedAs()] = logo
    }

    // What the channel's logo is remembered by: where its pictures are, and their size, as a logo is
    // read on pictures of the size it was learnt on.
    private fun rememberedAs() = "${thumbnails.baseUrl} $width $height"

    // Where no logo stands out in [pictures], as when most of them are of adverts and trailers, the
    // channel's from before, when seen on enough of them: the last found since the app started, or
    // else one looked for in the earlier pictures, once a viewing. One learnt over another programme
    // can fit these pictures too poorly: the top left corner of M6's teleshopping holds its own logo.
    private suspend fun kept(at: Long, pictures: List<ByteArray>): Logo? {
        remembered[rememberedAs()]?.takeIf { it.seenIn(pictures, KEPT_SEEN) }?.let { return it }
        // Or another the channel showed before, kept from one viewing to the next: one changed
        // with the block of programmes, or for the season, is not the last one found.
        logos?.fitting(pictures, width, height, KEPT_SEEN)?.let { found ->
            // Seen again: kept for another month.
            logos.keep(found, height, System.currentTimeMillis())
            return found
        }
        if (searchedBack) return null
        val back = earlier(at) ?: return null
        remember(back)
        logos?.keep(back, height, System.currentTimeMillis())
        return back.takeIf { it.seenIn(pictures, KEPT_SEEN) }
    }

    // The channel's logo as the pictures before those around [at] show it, forty minutes of them at a
    // time, the nearest first, up to EARLIER_TIMES of them: for a channel opened in the middle of a
    // long block of adverts and trailers, where its logo is faint and stands out only where the
    // programme fills most of the pictures. Null when it stands out in none.
    private suspend fun earlier(at: Long): Logo? {
        var found: Logo? = null
        for (back in 0 until EARLIER_TIMES) {
            val end = at - LEARN_SPAN_S - back * 2 * LEARN_SPAN_S
            val pictures = each((end - 2 * LEARN_SPAN_S until end step LEARN_EVERY_S).toList()) { luma(it) }.filterNotNull()
            // None of the nearest could be had, as when the connection is lost: looked for again at the
            // next learn. None further on: older than the service keeps them, as are those before.
            if (pictures.isEmpty()) {
                if (back == 0) return null
                break
            }
            found = logoIn(pictures)?.takeIf { it.channel }?.alone()
            if (found != null) break
        }
        // Only once searched to the end: a search cut short with the screen is made again.
        searchedBack = true
        return found
    }

    private suspend fun <R> each(times: List<Long>, work: (Long) -> R): List<R> = coroutineScope {
        val gate = Semaphore(AT_ONCE)
        times.map { time -> async { gate.withPermit { work(time) } } }.awaitAll()
    }

    // The picture of [time], at half its size, as its luma row by row. Null when it cannot be had,
    // or is not of the size of the others.
    private fun luma(time: Long): ByteArray? {
        val bytes = try {
            DataSourceInputStream(http.createDataSource(), DataSpec(Uri.parse(thumbnails.baseUrl.trimEnd('/') + "/" + time))).use { it.readBytes() }
        } catch (e: IOException) {
            return null
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = SAMPLE
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val bitmap = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: OutOfMemoryError) {
            null
        } ?: return null
        try {
            val w = bitmap.width
            val h = bitmap.height
            synchronized(this) {
                if (width == 0) {
                    width = w
                    height = h
                }
                if (w != width || h != height || w < MIN_SIDE || h < MIN_SIDE) return null
            }
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            return ByteArray(w * h) { p ->
                val c = pixels[p]
                ((((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8).toByte()
            }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        // The last channel followed, with what was learnt and read of it: back on the screen, it goes
        // on from there instead of fetching the pictures of forty minutes again. Main thread only.
        private var followed: LiveBreaks? = null

        // The channel's logo last found, by the address and size of its pictures, for a channel
        // played again while the app runs: it stays from one programme to the next, and the hour
        // before the evening's programme often shows it too little to be found then. Any thread.
        private val remembered = ConcurrentHashMap<String, Logo>()

        /**
         * The instance of the channel whose pictures are at [thumbnails], whose logos are kept in
         * [logos] and screens in [screens] when given. On the main thread.
         */
        fun of(thumbnails: LiveThumbnails, logos: LogoBank? = null, screens: ScreenBank? = null): LiveBreaks =
            followed?.takeIf { it.thumbnails == thumbnails } ?: LiveBreaks(thumbnails, logos, screens).also { followed = it }

        private const val AT_ONCE = 6
        private const val TRIES = 3
        private const val SAMPLE = 2
        private const val MIN_SIDE = 32

        // How long after it was shown a picture can be asked for.
        private const val NOT_YET_S = 12L

        // The logo is learnt from a picture every LEARN_EVERY_S, this far on each side of the
        // playhead, and again once the playhead is LEARN_AGAIN_S from there.
        private const val LEARN_SPAN_S = 1200L
        private const val LEARN_EVERY_S = 28L
        private const val LEARN_AGAIN_S = 900L
        private const val LEARN_RETRY_S = 120L
        // The share of the pictures of a learn the channel's last logo must be seen on to be taken
        // where none stands out, and how many times forty minutes before it is looked for.
        private const val KEPT_SEEN = 0.4
        private const val EARLIER_TIMES = 3

        // Read around the playhead at all times, and more at a time, up to MORE_TIMES in a go,
        // while a stretch without the logo goes on, for as far as a break may (FAR_S).
        private const val BACK_S = 64L
        private const val AHEAD_S = 88L

        // And this far ahead where what aired before is looked for in the breaks by the logo (see
        // followLive): a break found 88 s before it begins leaves too little time to set it all
        // against what is kept (on a Chromecast with Google TV in December 2026, 54 s for a break
        // of five minutes). That is 53 pictures more at each start, seek beyond what was read and
        // learn of the logo, and none more while playback goes on.
        private const val FAR_AHEAD_S = 300L
        private const val MORE_S = 120L
        private const val MORE_TIMES = 4
        private const val FAR_S = BreakGuess.LOGO_MAX_MS / 1000 + 160

        // Pictures this far behind the playhead are forgotten: no nearer than a read back may reach,
        // as far as a break may and a read more, or they would be read again at each look.
        private const val KEPT_S = FAR_S + MORE_S
    }
}

// How far behind the live point a break is looked for: at it there is nowhere to skip to.
private const val BEHIND_MS = 60_000L
private const val LOOK_EVERY_MS = 4_000L

// How far apart the pictures the service keeps of a live channel are, which the rule counts in.
internal const val PICTURE_EVERY_S = 4

/**
 * Has this skipper follow the live channel [player] plays, whose pictures are at [thumbnails]: while
 * it is watched behind the live point, the breaks around the playhead are looked for (see
 * [LiveBreaks]) and kept up to date, for [AdSkipper.tick] to offer. With [tails], on a channel that
 * marks its breaks, only the pictures about the end of the one playback is in, nears or has just left
 * are read, with the captions about them (see [LiveCaptions]), for where its tail ends (see
 * [AdBreaks.markEnd]), and nothing is guessed. On a channel whose breaks by the logo are set
 * against what aired before (see PlaybackSource.airedByLogo), where that is skipped unasked, they
 * are looked for further ahead (see [LiveBreaks.around]), for [followAired] to be done with one
 * before playback is there. On one whose logo is read back late (see PlaybackSource.lateLogo), none
 * of them is sure. On one with a mark of its own on its trailers (see PlaybackSource.trailerMark),
 * its pictures are read for it, those of the stream played only. The channel's logos learnt are
 * kept in [logos] when given, for the pictures where none stands out (see [LogoBank]), and what it
 * shows about the breaks its pictures place in [screens], for those of the next ones to tell where
 * they begin and end (see [ScreenBank]). Never returns; to be cancelled with the screen.
 */
suspend fun AdSkipper.followLive(player: Player, thumbnails: LiveThumbnails, window: Timeline.Window, tails: Boolean = false, logos: LogoBank? = null, screens: ScreenBank? = null) {
    // The rule counts in pictures four seconds apart, as the service keeps them.
    if (thumbnails.intervalSec != PICTURE_EVERY_S) return
    val breaks = LiveBreaks.of(thumbnails, logos, screens)
    while (true) {
        val playhead = LivePlayback.playheadEpochMs(player, window)
        val behind = LivePlayback.behindLiveEdgeMs(player, window)
        val at = if (tails) markEnd(player, window) else playhead
        if (playhead != null && at != null && behind > BEHIND_MS) {
            val source = player.currentMediaItem?.localConfiguration?.tag as? PlaybackSource
            val far = !tails && source?.airedByLogo == true && skipsSure
            val looked = withContext(Dispatchers.IO) { breaks.around(at, playhead + behind, back = !tails, far = far, mark = !tails && source?.trailerMark == true && source.liveThumbnails == thumbnails) }
            // A marked break's tail is told by the captions too (see PlacedBreaks.tail): those about
            // the same pictures are read first, for the two to be taken together. Not by a show's own
            // logo, which tells no tail.
            val pictures = looked.pictures?.takeIf { tails && it.logo.channel }?.pictures
            val manifest = player.currentManifest as? DashManifest
            val captions = if (manifest != null && !pictures.isNullOrEmpty()) {
                withContext(Dispatchers.IO) { breaks.captions.around(manifest, pictures.first().atMs, pictures.last().atMs) }
            } else {
                emptyList()
            }
            if (!tails) guessed(AdBreaks.byLogo(looked.guesses, source?.lateLogo == true))
            livePictures(looked.pictures, captions)
            if (!tails && screens != null) for ((id, times) in screensToLearn(source)) withContext(Dispatchers.IO) { breaks.keepScreens(id, times) }
        }
        delay(LOOK_EVERY_MS)
    }
}
