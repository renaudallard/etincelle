// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TeeDataSource
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.io.IOException

/**
 * The separators (see [Separators]) in the video the player downloads itself, which tell
 * [SeparatorBreaks] where to read: a break's show there a minute or two before the playhead gets to
 * it. Over 35 hours of the channels that have them, in November 2026, each of 62 breaks showed some
 * in whichever rendition was played, in time at 1080 lines, one of them 6 s late at 720 and 270, and
 * the rest of the stream, three quarters of it, went unread.
 * [dataSource] keeps the first bytes of each segment the player loads, and once a video segment is
 * loaded its separators are found with the limits of its rendition ([Separators.PLAYED]), and the
 * stretch it covers is kept as read: where the playhead goes within what the player read, its
 * separators are known already, however it got there. One per player, on its application thread
 * but for the data source.
 */
class PlayedSeparators : AnalyticsListener {
    // The first bytes of the segments being loaded, by where they are read from: the loading threads
    // put them, the application thread takes them.
    private val heads = object : LinkedHashMap<String, ByteArray>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > MOST
    }

    // The separators found and the stretches of video read, in order, joined where they meet (ms since
    // 1970), and where the segment read last starts: what is further back than the search keeps is let
    // go, what is ahead of it stays, for a rewind played on. The stretches as the last look saw them.
    private val found = ArrayList<Long>()
    private val read = ArrayList<LongRange>()
    private var seen: List<LongRange> = emptyList()
    private var lastMs = Long.MIN_VALUE

    private val window = Timeline.Window()
    private val period = Timeline.Period()

    /** The player's data source, made of [upstream]: what the player reads goes through here too. */
    fun dataSource(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory { TeeDataSource(upstream.createDataSource(), Head()) }

    /**
     * What the player's own segments tell at a look at the playhead at [atMs] (ms since 1970), had at
     * every look, at the live point too: the next tells a seek against what it had read by then.
     */
    fun around(atMs: Long): Heard {
        val held = read.any { it.first <= atMs && it.last >= atMs + AHEAD_MS }
        val heard = Heard(if (held) found.toList() else null, held && seen.any { atMs - BACK_MS in it })
        seen = read.toList()
        return heard
    }

    /**
     * The separators found so far, [ends], or null when what the player read does not hold the
     * playhead and far enough past it to tell what is about to play: after a seek out of it, until the
     * player reads on from there, or when its segments cannot be read here. And whether what it had
     * read by the look before held BACK_MS behind the playhead already, [before]: a seek within that is
     * no landing, while what it read since may be what the seek had it read.
     */
    class Heard(val ends: List<Long>?, val before: Boolean)

    override fun onLoadCompleted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
        val head = synchronized(heads) { heads.remove(keyOf(loadEventInfo.dataSpec)) } ?: return
        if (mediaLoadData.dataType != C.DATA_TYPE_MEDIA || mediaLoadData.trackType != C.TRACK_TYPE_VIDEO) return
        val height = mediaLoadData.trackFormat?.height ?: return
        val fromMs = mediaLoadData.mediaStartTimeMs
        val toMs = mediaLoadData.mediaEndTimeMs
        val id = eventTime.mediaPeriodId
        val timeline = eventTime.timeline
        if (fromMs == C.TIME_UNSET || toMs == C.TIME_UNSET || toMs <= fromMs || id == null || timeline.isEmpty) return
        val index = timeline.getIndexOfPeriod(id.periodUid)
        if (index == C.INDEX_UNSET) return
        timeline.getPeriod(index, period)
        timeline.getWindow(period.windowIndex, window)
        // A live stream's times are of day: its window's start, where the period is in it, and where
        // the segment is in that, as for the playhead (see LivePlayback.playheadEpochMs).
        if (!window.isLive() || window.windowStartTimeMs == C.TIME_UNSET) return
        heard(head, height, window.windowStartTimeMs + period.positionInWindowMs + fromMs, toMs - fromMs)
    }

    override fun onLoadCanceled(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
        synchronized(heads) { heads.remove(keyOf(loadEventInfo.dataSpec)) }
    }

    override fun onLoadError(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean,
    ) {
        synchronized(heads) { heads.remove(keyOf(loadEventInfo.dataSpec)) }
    }

    // What was found and read is of the stream played before.
    override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
        found.clear()
        read.clear()
        seen = emptyList()
        lastMs = Long.MIN_VALUE
    }

    /**
     * Takes in the separators of a video segment [lengthMs] long from [startMs] (ms since 1970), of
     * [height] lines, whose first bytes are [head], and the stretch it covers; what is further back
     * than the search keeps is let go.
     */
    internal fun heard(head: ByteArray, height: Int, startMs: Long, lengthMs: Long) {
        val black = Separators.PLAYED[height] ?: return
        // The header is taken as it is, even where it gives its frames a length no video has (see
        // Separators.trusted): its blacks only tell where to read, and placed by such a length they
        // are still within their segment, near the break that the renditions read then find.
        val sizes = Separators.sizes(head)?.takeIf { it.isNotEmpty() } ?: return
        found += Separators.ends(sizes, startMs, lengthMs.toDouble() / sizes.size, black)
        val joined = ArrayList<LongRange>()
        for (stretch in (read + listOf(startMs..(startMs + lengthMs))).sortedBy { it.first }) {
            val last = joined.lastOrNull()
            if (last != null && stretch.first <= last.last + JOIN_MS) joined[joined.size - 1] = last.first..maxOf(last.last, stretch.last) else joined += stretch
        }
        lastMs = startMs
        val keep = lastMs - SeparatorBreaks.KEPT_MS
        found.removeAll { it < keep }
        // The stretches are cut there too: none is to hold a playhead whose separators are let go.
        read.clear()
        for (stretch in joined) if (stretch.last >= keep) read += maxOf(stretch.first, keep)..stretch.last
    }

    // Keeps the first HEAD_BYTES of what the player reads from one place.
    private inner class Head : DataSink {
        private var key: String? = null
        private var bytes = ByteArray(0)
        private var size = 0

        override fun open(dataSpec: DataSpec) {
            key = keyOf(dataSpec)
            bytes = ByteArray(HEAD_BYTES)
            size = 0
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            val n = minOf(length, bytes.size - size)
            if (n <= 0) return
            System.arraycopy(buffer, offset, bytes, size, n)
            size += n
        }

        override fun close() {
            val k = key ?: return
            key = null
            val head = bytes.copyOf(size)
            synchronized(heads) { heads[k] = head }
        }
    }

    private companion object {
        // A segment's header, to the end of its first moof, was 2609 bytes in every rendition of
        // these channels in November 2026: one longer is not read.
        const val HEAD_BYTES = 4096

        // The most segments being loaded at once, for what is never told loaded.
        const val MOST = 32

        // What the player read tells what is about to play once it reaches this far past the
        // playhead. It keeps 50 s at the least once started.
        const val AHEAD_MS = 20_000L

        // A step on to the end of what the player had read by the look before lands up to this much
        // past it, the time of two looks.
        const val BACK_MS = 8_000L

        // Two segments read one after the other meet, give or take the rounding of their times.
        const val JOIN_MS = 100L

        fun keyOf(spec: DataSpec) = "${spec.uri}@${spec.position}"
    }
}
