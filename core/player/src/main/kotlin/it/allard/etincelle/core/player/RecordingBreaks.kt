// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.Representation
import it.allard.etincelle.core.model.PictureSheets
import it.allard.etincelle.core.model.PlaybackSource
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Finds the ad breaks of a recording, so that one being watched can be skipped: a recording is one
 * unbroken stream with no marker, but its captions and its thumbnails come in the clear, and
 * [BreakGuess] reads the breaks from them. It means fetching every caption segment (about a megabyte
 * for an hour) and two strips of thumbnails in three (some fifteen megabytes, a hundredth of what
 * playing the hour takes), once per recording for as long as the app lives. Some ten seconds on a
 * home network. An older recording has no thumbnails in its stream, but the service has sheets of
 * them (see [PictureSheets]), a few megabytes an hour, all read. The blacks between its adverts (see
 * [SeparatorBreaks.recording]) are read once per recording too, from the first bytes of the segments
 * of two renditions about the breaks found that way: a few megabytes an hour. Where its pictures
 * place its breaks (see [PlacedBreaks]), every strip is read, a third more, and the blacks are read
 * too where the logo is away, as a break may have no guess.
 */
object RecordingBreaks {
    private const val CAPTIONS_AT_ONCE = 6
    private const val STRIPS_AT_ONCE = 3

    // A caption segment is a kilobyte or two live, and a recording's were not measured: one longer
    // than this is not one, and is given up as it comes.
    private const val CAPTION_MOST = 1_000_000

    // No recording has more segments: one that says so is not read.
    private const val MAX_SEGMENTS = 10_000L

    // Nor more strips of thumbnails: eleven hours of them, and what is kept of each is memory.
    private const val MAX_STRIPS = 400

    // A strip of thumbnails is decoded at half its size, which the logo survives, and a sheet's
    // pictures drawn as large: the size the logo rules were made at, as the cast receiver has them.
    private const val SAMPLE = 2
    private const val PICTURE_WIDTH = 240
    private const val PICTURE_HEIGHT = 135
    private const val KNOWN = 20

    // What guesses leave of the adverts was made for the strips' pictures, one every 4 s; the logo is
    // seen back up to a picture after it is, so a guess from pictures further apart ends that much
    // sooner, and is never sure.
    private const val STRIP_STEP_MS = 4_000L

    // The blacks are read too where this many pictures in a row have the logo away: one alone is a
    // bright scene more often than a break, and every break of 178 recordings in November 2026 had
    // more.
    private const val AWAY_LEAST = 2

    // A recording that could not be read is not searched again before this.
    internal const val RETRY_MS = 5 * 60_000L

    private val http = DefaultHttpDataSource.Factory()

    // Not the screen's: a search cut short by leaving it would download it all again on return.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * What a recording's playback answer says of it that its search needs: its [sheets] of pictures
     * when its stream has none, whether its pictures [place] its breaks (see
     * PlaybackSource.placedBreaks), whether a black its segments' edges cut is joined across them,
     * [edges] (see PlaybackSource.edgeJoined), and whether its adverts can have captions,
     * [captioned] (see PlaybackSource.captionedAdverts).
     */
    class Asked(val sheets: PictureSheets?, val place: Boolean, val edges: Boolean, val captioned: Boolean = false)

    // What its pictures and captions give: its guessed breaks, its pictures within it (see
    // [PlacedBreaks]), stepMs apart, whether its logo is the channel's, and strong, and those breaks
    // from where they are skipped (see BreakGuess.begun).
    private data class Found(
        val guesses: List<Guess>,
        val pictures: List<Picture>?,
        val stepMs: Long,
        val channel: Boolean = false,
        val strong: Boolean = false,
        val begun: List<Guess> = guesses,
    )

    // By the captions and pictures, and by the blacks between the adverts about what those give, and
    // where its pictures place its breaks, where they have the logo away.
    private val guesses = Searches<Found> { _, manifest, asked -> read(manifest, asked) }
    private val blacks = Searches<List<SeparatedBreak>> { key, manifest, asked ->
        val found = guesses.find(key, manifest, asked) ?: return@Searches null
        val pictures = found.pictures
        val places = found.guesses.map { it.range } + if (asked.place && pictures != null) PlacedBreaks.away(pictures, AWAY_LEAST) else emptyList()
        if (places.isEmpty()) {
            emptyList()
        } else {
            SeparatorBreaks(asked.edges).recording(manifest, places)?.let { PlacedBreaks.counted(it, found.guesses, pictures, found.stepMs, found.channel, found.strong, asked.place) }
        }
    }

    /**
     * The breaks of the recording [key], whose [manifest] the player holds, as positions (ms) in it.
     * Empty when none is found; null when it could not be read, and is not to be asked again before
     * [RETRY_MS].
     */
    suspend fun find(key: String, manifest: DashManifest, asked: Asked): List<Guess>? = guesses.find(key, manifest, asked)?.begun

    /**
     * The breaks that the blacks between the adverts of the recording [key] give and that count, as
     * [find] does (see [PlacedBreaks.counted]).
     */
    suspend fun separated(key: String, manifest: DashManifest, asked: Asked): List<SeparatedBreak>? = blacks.find(key, manifest, asked)

    // What a search found in each of the last KNOWN recordings, so that coming back to one, or to the
    // phone's player after a cast, does not download it again.
    private class Searches<T : Any>(private val look: suspend (String, DashManifest, Asked) -> T?) {
        // Nor cancelled with the screen, so recordings opened one after the other would be searched
        // all at once, each with its downloads, and its pictures in memory: one at a time.
        private val oneAtATime = Mutex()

        // All three under the lock of [known].
        private val known = LinkedHashMap<String, T>()
        private val running = HashMap<String, Deferred<T?>>()
        private val failedAt = LinkedHashMap<String, Long>()

        suspend fun find(key: String, manifest: DashManifest, asked: Asked): T? {
            val search = synchronized(known) {
                known[key]?.let { return it }
                // What could not be read is not remembered as nothing found: asked again a while later.
                failedAt[key]?.let { if (SystemClock.elapsedRealtime() - it < RETRY_MS) return null }
                // The search cannot finish before it is listed: it takes the lock to say so.
                running.getOrPut(key) { scope.async { search(key, manifest, asked) } }
            }
            return search.await()
        }

        private suspend fun search(key: String, manifest: DashManifest, asked: Asked): T? {
            var found: T? = null
            try {
                found = try {
                    oneAtATime.withLock { look(key, manifest, asked) }
                } catch (e: IOException) {
                    null
                }
            } finally {
                synchronized(known) {
                    running.remove(key)
                    failedAt.remove(key)
                    val result = found
                    if (result == null) {
                        failedAt[key] = SystemClock.elapsedRealtime()
                        if (failedAt.size > KNOWN) failedAt.remove(failedAt.keys.first())
                    } else {
                        known[key] = result
                        if (known.size > KNOWN) known.remove(known.keys.first())
                    }
                }
            }
            return found
        }
    }

    private suspend fun read(manifest: DashManifest, asked: Asked): Found = coroutineScope {
        // One still being made, of no length yet, is read once it is whole: what is found is kept.
        if (manifest.dynamic) throw IOException("not whole yet")
        if (manifest.periodCount != 1) return@coroutineScope Found(emptyList(), null, 0L)
        val lengthMs = manifest.getPeriodDurationMs(0)
        if (lengthMs == C.TIME_UNSET) throw IOException("of no length yet")
        val sets = manifest.getPeriod(0).adaptationSets
        val text = sets.filter { it.type == C.TRACK_TYPE_TEXT }.mapNotNull { it.representations.firstOrNull() }
        val image = sets.firstOrNull { it.type == C.TRACK_TYPE_IMAGE }?.representations?.firstOrNull()
        val video = sets.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.representations?.firstOrNull()
        val captions = async { text.firstNotNullOfOrNull { captionBreaks(it, lengthMs) } }
        val seen = async {
            when {
                // All of them where its breaks are placed, which takes the pictures on both sides of each.
                image != null -> stripPictures(image, lengthMs, asked.place)
                // An older recording's, from the start of its video, before what the recording keeps of it.
                asked.sheets != null && video != null -> sheetPictures(asked.sheets, Util.usToMs(video.presentationTimeOffsetUs), lengthMs)
                else -> null
            }
        }
        val found = seen.await()
        val said = captions.await()
        val pictures = found?.pictures.orEmpty()
        val guesses = BreakGuess.combine(said?.breaks, found?.guesses, said?.untilMs ?: Long.MAX_VALUE) { still ->
            // A show's own logo leaves with the show: what follows without it can be another.
            asked.captioned && found != null && found.channel && BreakGuess.bare(pictures.filter { it.atMs in still }, found.stepMs)
        }.filter { it.range.first > 0 && it.range.last < lengthMs }
        found?.copy(guesses = guesses, begun = if (found.stepMs > STRIP_STEP_MS) BreakGuess.begun(guesses, said?.breaks) else guesses) ?: Found(guesses, null, 0L)
    }

    // Counted: within what the player library counts, which reads no endNumber. Read: its bytes, when
    // already fetched.
    private class Segment(val timeMs: Long, val durationMs: Long, val uri: Uri, val counted: Boolean = true, val read: ByteArray? = null)

    private fun segments(representation: Representation, lengthMs: Long): List<Segment> {
        val index = representation.index ?: return emptyList()
        val base = representation.baseUrls.firstOrNull()?.url ?: return emptyList()
        val lengthUs = Util.msToUs(lengthMs)
        val first = index.firstSegmentNum
        // Segments that are numbered rather than timed, as older recordings have them, are timed by
        // the player library from the start of the recording, though the first may begin before it:
        // a recording's strips of thumbnails do, by a minute and a half. Where the first begins is in
        // its number and the track's offset, as the manifest's own eptDelta has it. Never a whole
        // segment before, nor after: that would be numbers that do not count from the same start.
        val length = index.getDurationUs(first, lengthUs)
        val early = if (index.isExplicit) 0L else ((first - 1) * length - representation.presentationTimeOffsetUs).takeIf { it < 0 && -it < length } ?: 0L
        // As many as reach the end of the recording from where the first begins: counted from its
        // start, as the library does (it reads no endNumber), the last strip of thumbnails is left
        // out, and with it the logo coming back after a break in the last minutes.
        val spanUs = lengthUs - early
        val count = index.getSegmentCount(spanUs)
        if (count !in 1..MAX_SEGMENTS) return emptyList()
        val counted = index.getSegmentCount(lengthUs)
        return (first until first + count).map { n ->
            Segment(Util.usToMs(index.getTimeUs(n) + early), Util.usToMs(index.getDurationUs(n, spanUs)), index.getSegmentUrl(n).resolveUri(base), n < first + counted)
        }
    }

    // Asked twice: one that fails for a moment would otherwise have the whole search made again, and
    // all of it downloaded again.
    private fun fetch(uri: Uri, most: Int = Int.MAX_VALUE): ByteArray? = http.bytes(uri, most) ?: http.bytes(uri, most)

    // A recording's breaks by its captions, which tell nothing past untilMs.
    private class Captions(val breaks: List<LongRange>, val untilMs: Long)

    private suspend fun captionBreaks(representation: Representation, lengthMs: Long): Captions? {
        val segments = segments(representation, lengthMs)
        if (segments.isEmpty()) return null
        val asked = each(segments, CAPTIONS_AT_ONCE) { _, segment -> fetch(segment.uri, CAPTION_MOST)?.let(BreakGuess::speaks) }
        // An older recording's captions can end before it does, as their endNumber says, which the
        // library does not read: those past the last one that could be read are past their end.
        val spoken = asked.subList(0, asked.indexOfLast { it != null } + 1)
        // Too many that could not be read say nothing of the recording.
        if (spoken.isEmpty() || spoken.count { it == null } * 20 > spoken.size) throw IOException("captions unread")
        // One that could not be read counts as spoken: it can hide a break, not make one.
        val breaks = BreakGuess.captionBreaks(BooleanArray(spoken.size) { spoken[it] != false }, segments[0].timeMs, segments[0].durationMs) ?: return null
        val last = segments[spoken.size - 1]
        return Captions(breaks, last.timeMs + last.durationMs)
    }

    // What the strips of thumbnails of representation, a recording lengthMs long, give (see
    // picturesOf).
    private suspend fun stripPictures(representation: Representation, lengthMs: Long, whole: Boolean): Found? {
        val across = representation.format.tileCountHorizontal
        val down = representation.format.tileCountVertical
        if (across == Format.NO_VALUE || down == Format.NO_VALUE || across <= 0 || down <= 0) return null
        val listed = segments(representation, lengthMs)
        if (listed.isEmpty() || listed.size > MAX_STRIPS) return null
        // One past what the library counts is used only once read: a track can end short of the
        // recording, and a strip missing where it was wanted would pass for a break.
        val counted = listed.count { it.counted }
        val ahead = ArrayList<Segment>()
        for (strip in listed.drop(counted)) ahead += Segment(strip.timeMs, strip.durationMs, strip.uri, read = fetch(strip.uri) ?: break)
        return picturesOf(listed.take(counted) + ahead, across, down, lengthMs, { true }, whole)
    }

    // What the service's sheets of pictures of a recording lengthMs long give, its video starting
    // startMs before it (see picturesOf).
    private suspend fun sheetPictures(sheets: PictureSheets, startMs: Long, lengthMs: Long): Found? {
        val spanMs = sheets.across * sheets.intervalMs
        val strips = sheets.urls.mapIndexed { k, url -> Segment(k * spanMs - startMs, spanMs, Uri.parse(url)) }
        return picturesOf(strips, sheets.across, 1, lengthMs, { it in sheets.first..sheets.last }, true)
    }

    // What the pictures of a recording lengthMs long give, from its strips of across by down
    // thumbnails, of which only those listed are its own: the breaks its logo gives away, and each
    // picture within it, with how far apart they are and whether the logo is the channel's, and
    // strong. Null when it has none, no logo stands out, or a device short of memory does without.
    // Throws when a strip wanted could not be read. Every other strip is read first, a break being
    // longer than the one between two of them, so that it shows in at least one, then those next to
    // one with the logo gone, for the break's edges; all of them where whole.
    private suspend fun picturesOf(strips: List<Segment>, across: Int, down: Int, lengthMs: Long, listed: (Int) -> Boolean, whole: Boolean): Found? {
        if (strips.isEmpty() || strips.size > MAX_STRIPS) return null
        val perStrip = across * down
        var track: LogoTrack? = null
        var tooBig = false
        val lock = Any()
        // Gives the track the pictures of the strips [wanted]; false when one could not be had.
        suspend fun give(wanted: List<Int>): Boolean = each(wanted, STRIPS_AT_ONCE) { _, i ->
            val bitmap = (strips[i].read ?: fetch(strips[i].uri))?.let { decode(it, across, down) } ?: return@each false
            try {
                val logo = synchronized(lock) {
                    if (track == null && !tooBig) {
                        // Some megabytes for an hour: a device short of them does without the logo.
                        track = try {
                            LogoTrack(strips.size * perStrip, PICTURE_WIDTH, PICTURE_HEIGHT)
                        } catch (e: OutOfMemoryError) {
                            tooBig = true
                            null
                        }
                    }
                    track
                } ?: return@each false
                val pixels = IntArray(PICTURE_WIDTH * PICTURE_HEIGHT)
                val luma = ByteArray(PICTURE_WIDTH * PICTURE_HEIGHT)
                for (k in 0 until perStrip) {
                    if (!listed(i * perStrip + k)) continue
                    bitmap.getPixels(pixels, 0, PICTURE_WIDTH, (k % across) * PICTURE_WIDTH, (k / across) * PICTURE_HEIGHT, PICTURE_WIDTH, PICTURE_HEIGHT)
                    for (p in pixels.indices) {
                        val c = pixels[p]
                        luma[p] = ((((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29) shr 8).toByte()
                    }
                    logo.add(i * perStrip + k, luma)
                }
                true
            } finally {
                bitmap.recycle()
            }
        }.all { it }
        // A strip missing where it was wanted would pass for a break, or hide one: nothing then.
        fun unread(): Nothing? = if (tooBig) null else throw IOException("thumbnails unread")
        // Only the strips that hold some of its own pictures.
        val own = strips.indices.filter { s -> (0 until perStrip).any { listed(s * perStrip + it) } }
        if (!give(if (whole) own else own.filter { it % 2 == 0 })) return unread()
        val logo = track ?: return null
        val gone = logo.gone() ?: return null
        fun suspect(strip: Int) = strip in strips.indices && (strip * perStrip until (strip + 1) * perStrip).any { gone[it] }
        if (!whole && !give(own.filter { it % 2 == 1 && (suspect(it - 1) || suspect(it + 1)) })) return unread()
        val stepMs = strips[0].durationMs / perStrip
        val seen = logo.pictures(strips[0].timeMs, stepMs) ?: return null
        val lateMs = maxOf(0L, stepMs - STRIP_STEP_MS)
        val guesses = logo.breaks(strips[0].timeMs, stepMs).orEmpty().mapNotNull { g ->
            (g.range.first..g.range.last - lateMs).takeIf { it.last > it.first }?.let { Guess(it, g.sure && lateMs == 0L) }
        }
        return Found(guesses, seen.pictures.filter { it.atMs in 0..lengthMs }, stepMs, seen.logo.channel, seen.logo.strong)
    }

    // A strip of [across] by [down] pictures, each PICTURE_WIDTH by PICTURE_HEIGHT.
    private fun decode(strip: ByteArray, across: Int, down: Int): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inSampleSize = SAMPLE
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return try {
            val decoded = BitmapFactory.decodeByteArray(strip, 0, strip.size, options) ?: return null
            if (decoded.width == across * PICTURE_WIDTH && decoded.height == down * PICTURE_HEIGHT) return decoded
            Bitmap.createScaledBitmap(decoded, across * PICTURE_WIDTH, down * PICTURE_HEIGHT, true).also { if (it !== decoded) decoded.recycle() }
        } catch (e: OutOfMemoryError) {
            null
        }
    }
}

/**
 * Has this skipper follow the recording [key] that [player] plays: its breaks are looked for once the
 * player has its manifest (see [RecordingBreaks]), and again later, less and less often, as long as
 * they could not be read, then [onBreak] is told every second which one playback is in, or comes to,
 * to be offered with a button, when [AdSkipper.tick] has not skipped it. Nothing is done while the
 * player plays something else, as when a screen comes back to a recording that the next episode
 * followed in the background. Never returns; to be cancelled with the screen.
 */
suspend fun AdSkipper.followRecording(
    player: Player,
    key: String,
    window: Timeline.Window,
    onBreak: (AdBreak?) -> Unit,
): Unit = coroutineScope {
    val manifest = manifestOf(player, key)
    fun <T : Any> follow(find: suspend (DashManifest) -> T?, found: (T) -> Unit) = launch {
        var dash = manifest
        var wait = RecordingBreaks.RETRY_MS
        while (true) {
            find(dash)?.let {
                found(it)
                return@launch
            }
            delay(wait)
            // Less and less often: one that can never be read would be downloaded again and again.
            wait *= 2
            // The player's own by then: a recording still being made has become whole.
            dash = manifestOf(player, key)
        }
    }
    // The blacks between its adverts, where its channel has them, read about its guessed breaks,
    // and where its pictures place its breaks, where the logo is away.
    val asked = askedOf(player)
    follow({ RecordingBreaks.separated(key, it, asked) }) { recordedSeparated(it) }
    follow({ RecordingBreaks.find(key, it, asked) }) { recorded(it) }
    while (true) {
        onBreak(if (recordingOf(player) == key) tick(player, window) else null)
        delay(1000)
    }
}

// The recording [player] plays, from the source its item was made of.
private fun recordingOf(player: Player): String? =
    (player.currentMediaItem?.localConfiguration?.tag as? PlaybackSource)?.originRecordingAssetId

// What the source of the recording [player] plays asks of its search.
private fun askedOf(player: Player): RecordingBreaks.Asked {
    val source = player.currentMediaItem?.localConfiguration?.tag as? PlaybackSource
    return RecordingBreaks.Asked(source?.recordingSheets, source?.placedBreaks == true, source?.edgeJoined == true, source?.captionedAdverts == true)
}

// The manifest of the recording [key], once [player] has it. A cast player has none, and never will:
// there is nothing to look in.
private suspend fun manifestOf(player: Player, key: String): DashManifest {
    while (true) {
        if (recordingOf(player) == key) (player.currentManifest as? DashManifest)?.let { return it }
        delay(1000)
    }
}
