// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.dash.manifest.DashManifest
import java.util.TreeMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Reads the captions of a live channel about the end of a marked break, for where its tail ends (see
 * [PlacedBreaks.tail]): a programme broadcast live, as a news programme, is captioned as it is
 * spoken, and its first lines tell it is back where its logo does not show yet. The caption track is
 * the text one whose role is caption, or else the last, of each period of the manifest; its segments,
 * TTML documents of a few seconds and a kilobyte or two, are read once each, those about the pictures
 * read there only. One instance per channel, kept with its [LiveBreaks]; calls to [around] are taken
 * one at a time.
 */
internal class LiveCaptions {
    private val http = DefaultHttpDataSource.Factory()
    private val lock = Mutex()

    // The cues of each caption segment read, by where it starts (ms since 1970).
    private val read = TreeMap<Long, List<Cue>>()

    // Those that could not be had, with how many times each was asked for.
    private val missed = HashMap<Long, Int>()

    /**
     * The caption segments from [fromMs] to [toMs] (ms since 1970), as [PlacedBreaks.tail] takes
     * them, by those [manifest] lists there. Those not read yet are read first, one that cannot be
     * had, or is too long or not the document to be one, asked for again the next times, [TRIES] of
     * them: for an IO thread.
     */
    suspend fun around(manifest: DashManifest, fromMs: Long, toMs: Long): List<CaptionSegment> = lock.withLock {
        try {
            val listed = segments(manifest, fromMs, toMs)
            val wanted = listed.filter { it.startMs !in read && (missed[it.startMs] ?: 0) < TRIES }
            val got = each(wanted, AT_ONCE) { _, segment -> http.bytes(segment.uri, MOST_BYTES)?.let { PlacedBreaks.cues(it, segment.originMs) } }
            wanted.forEachIndexed { i, segment ->
                val cues = got[i]
                if (cues == null) {
                    missed[segment.startMs] = (missed[segment.startMs] ?: 0) + 1
                } else {
                    read[segment.startMs] = cues
                    missed.remove(segment.startMs)
                }
            }
            read.headMap(fromMs - KEPT_MS).clear()
            missed.keys.removeAll { it < fromMs - KEPT_MS }
            listed.map { CaptionSegment(it.startMs, it.endMs, read[it.startMs]) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // What a stream gives may be anything: a manifest that cannot be read tells no tail, as
            // no captions do.
            emptyList()
        }
    }

    // A caption segment: from startMs to endMs (ms since 1970), with where its cues' times count from.
    private class Segment(val startMs: Long, val endMs: Long, val uri: Uri, val originMs: Long)

    // The caption segments the manifest lists between fromMs and toMs, in order: only where it lists
    // each one, with its own time, and no more than MOST of them.
    private fun segments(manifest: DashManifest, fromMs: Long, toMs: Long): List<Segment> {
        val zero = manifest.availabilityStartTimeMs
        if (zero == C.TIME_UNSET) return emptyList()
        val out = ArrayList<Segment>()
        for (p in 0 until manifest.periodCount) {
            val period = manifest.getPeriod(p)
            val startMs = zero + period.startMs
            if (startMs >= toMs) break
            val lengthUs = manifest.getPeriodDurationUs(p)
            if (lengthUs != C.TIME_UNSET && startMs + Util.usToMs(lengthUs) <= fromMs) continue
            val text = period.adaptationSets.filter { it.type == C.TRACK_TYPE_TEXT }.mapNotNull { it.representations.firstOrNull() }
            val representation = text.firstOrNull { it.format.roleFlags and C.ROLE_FLAG_CAPTION != 0 } ?: text.lastOrNull() ?: continue
            val index = representation.index?.takeIf { it.isExplicit } ?: continue
            val base = representation.baseUrls.firstOrNull()?.url ?: continue
            val count = index.getSegmentCount(lengthUs)
            if (count <= 0) continue
            val first = index.firstSegmentNum
            val last = first + count - 1
            val originMs = startMs - Util.usToMs(representation.presentationTimeOffsetUs)
            var n = index.getSegmentNum(Util.msToUs((fromMs - startMs).coerceAtLeast(0)), lengthUs).coerceIn(first, last)
            while (n <= last && out.size < MOST) {
                val atMs = startMs + Util.usToMs(index.getTimeUs(n))
                if (atMs >= toMs) break
                val endMs = atMs + Util.usToMs(index.getDurationUs(n, lengthUs))
                if (endMs > fromMs) out += Segment(atMs, endMs, index.getSegmentUrl(n).resolveUri(base), originMs)
                n++
            }
        }
        return out
    }

    private companion object {
        const val AT_ONCE = 4
        const val TRIES = 3

        // The most segments listed at a look: 25 minutes of them, longer than a tail may last.
        const val MOST = 400

        // A caption segment is a kilobyte or two: one longer than this is not one.
        const val MOST_BYTES = 20_000

        // What was read is kept this long behind what is asked for, as a break may last.
        const val KEPT_MS = BreakGuess.LOGO_MAX_MS
    }
}
