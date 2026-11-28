// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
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
 * loaded its separators are found with the limits of its rendition ([Separators.PLAYED]). One per
 * player, on its application thread but for the data source.
 */
class PlayedSeparators : AnalyticsListener {
    // The first bytes of the segments being loaded, by where they are read from: the loading threads
    // put them, the application thread takes them.
    private val heads = object : LinkedHashMap<String, ByteArray>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > MOST
    }

    // The separators found (ms since 1970), and where the newest video segment read ends.
    private val found = ArrayList<Long>()
    private var untilMs = Long.MIN_VALUE

    private val window = Timeline.Window()
    private val period = Timeline.Period()

    /** The player's data source, made of [upstream]: what the player reads goes through here too. */
    fun dataSource(upstream: DataSource.Factory): DataSource.Factory = DataSource.Factory { TeeDataSource(upstream.createDataSource(), Head()) }

    /**
     * The separators found so far, or null when what the player read does not reach far enough past
     * the playhead at [atMs] (ms since 1970) to tell what is about to play: after a seek, or when its
     * segments cannot be read here.
     */
    fun around(atMs: Long): List<Long>? = if (untilMs >= atMs + AHEAD_MS) found.toList() else null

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

    // What was found is of the stream played before.
    override fun onMediaItemTransition(eventTime: AnalyticsListener.EventTime, mediaItem: MediaItem?, reason: Int) {
        found.clear()
        untilMs = Long.MIN_VALUE
    }

    // What was read reaches past the playhead no more after a seek, until the player reads on from
    // where it lands; what was found stays.
    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) untilMs = Long.MIN_VALUE
    }

    /**
     * Takes in the separators of a video segment [lengthMs] long from [startMs] (ms since 1970), of
     * [height] lines, whose first bytes are [head]; what is further back than the search keeps is let
     * go.
     */
    internal fun heard(head: ByteArray, height: Int, startMs: Long, lengthMs: Long) {
        val black = Separators.PLAYED[height] ?: return
        val sizes = Separators.sizes(head)?.takeIf { it.isNotEmpty() } ?: return
        found += Separators.ends(sizes, startMs, lengthMs.toDouble() / sizes.size, black)
        untilMs = maxOf(untilMs, startMs + lengthMs)
        found.removeAll { it < untilMs - SeparatorBreaks.KEPT_MS }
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

        fun keyOf(spec: DataSpec) = "${spec.uri}@${spec.position}"
    }
}
