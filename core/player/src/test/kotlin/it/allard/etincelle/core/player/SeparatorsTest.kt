// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.Timeline
import androidx.media3.exoplayer.analytics.AnalyticsListener
import it.allard.etincelle.core.model.DrmSpec
import it.allard.etincelle.core.model.PlaybackSource
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeparatorsTest {

    private fun box(type: String, vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
        return ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(type.toByteArray(Charsets.ISO_8859_1)).put(body).array()
    }

    private fun ints(vararg v: Int): ByteArray = ByteBuffer.allocate(4 * v.size).apply { v.forEach { putInt(it) } }.array()

    // The first bytes of a segment as the service's are laid out: styp, sidx, then the moof, whose trun
    // gives each frame's length and size after a data offset, and the start of the mdat.
    private fun segment(sizes: IntArray, trunFlags: Int = 0x301, tfhd: ByteArray = ints(0x020000, 1)): ByteArray {
        val each = sizes.flatMap { listOf(40, it) }.toIntArray()
        val trun = if (trunFlags and 0x200 != 0) box("trun", ints(trunFlags, sizes.size, 0), ints(*each)) else box("trun", ints(trunFlags, sizes.size, 0), ints(*IntArray(sizes.size) { 40 }))
        val moof = box("moof", box("mfhd", ints(0, 7)), box("traf", box("tfhd", tfhd), box("tfdt", ints(0, 0)), box("senc", ints(0, 0)), trun))
        return box("styp", "msdh".toByteArray()) + box("sidx", ints(0, 1, 90000)) + moof + ints(100_000) + "mdat".toByteArray()
    }

    @Test
    fun `reads the sizes of the frames from a segment's header`() {
        val sizes = intArrayOf(9869, 1336, 111, 150, 108, 1732)
        val d = segment(sizes)

        assertArrayEquals(sizes, Separators.sizes(d))
        // A header cut short is not read, but says how much more is needed.
        val cut = d.copyOf(d.size - 30)
        assertNull(Separators.sizes(cut))
        assertEquals(d.size - 8, Separators.moofEnd(cut))
        // Nor is one with no moof where it should be.
        assertNull(Separators.moofEnd(box("styp", "msdh".toByteArray())))
    }

    @Test
    fun `sizes all the same come from the fragment's header`() {
        val d = segment(IntArray(3), trunFlags = 0x101, tfhd = ints(0x020010, 1, 500))

        assertArrayEquals(intArrayOf(500, 500, 500), Separators.sizes(d))
    }

    @Test
    fun `a trun that lists more frames than it holds is not read`() {
        val d = segment(intArrayOf(1, 2, 3))
        val at = d.indexOf("trun") + 8
        ByteBuffer.wrap(d).putInt(at, 1000)

        assertNull(Separators.sizes(d))
    }

    @Test
    fun `runs that list more frames between them than a segment holds are not read`() {
        // Each run 5000 frames of the size the fragment's header gives, in twelve bytes.
        fun header(runs: Int) = box(
            "moof",
            box("mfhd", ints(0, 7)),
            box("traf", box("tfhd", ints(0x020010, 1, 500)), *Array(runs) { box("trun", ints(0x001, 5_000, 0)) }),
        )

        assertEquals(10_000, Separators.sizes(header(2))?.size)
        assertNull(Separators.sizes(header(3)))
    }

    private fun ByteArray.indexOf(text: String): Int =
        (0..size - text.length).first { String(this, it, text.length, Charsets.ISO_8859_1) == text }

    @Test
    fun `a black is a dozen tiny frames and then a key frame`() {
        val frames = IntArray(96) { if (it % 4 == 0) 2500 else 300 }
        for (i in 30 until 42) frames[i] = 32
        frames[42] = 9000
        // A picture held as long, ended by a frame that is not a key frame, is no black.
        for (i in 60 until 72) frames[i] = 32
        frames[72] = 400
        // Nor one whose frames are not all as small as black ones, as a cartoon's held picture.
        for (i in 45 until 57) frames[i] = if (i % 2 == 0) 32 else 100
        frames[57] = 9000
        // Nor is one held longer than 20 frames.
        for (i in 73 until 95) frames[i] = 20
        frames[95] = 12000
        val low = Separators.BLACKS.getValue(270)

        assertEquals(listOf(10_000L + 42 * 40), Separators.ends(frames, 10_000L, 40.0, low))
        // A key frame of a little over four kilobytes after a black, as seen on M6, ends it all the same.
        frames[42] = 4600
        assertEquals(listOf(10_000L + 42 * 40), Separators.ends(frames, 10_000L, 40.0, low))
    }

    @Test
    fun `a black can run to 20 frames, as some do on every one of these channels`() {
        val frames = IntArray(96) { if (it % 4 == 0) 2500 else 300 }
        for (i in 20 until 37) frames[i] = 32
        frames[37] = 9000
        for (i in 50 until 71) frames[i] = 32
        frames[71] = 9000

        assertEquals(listOf(10_000L + 37 * 40), Separators.ends(frames, 10_000L, 40.0, Separators.BLACKS.getValue(270)))
    }

    @Test
    fun `each rendition has its own black`() {
        // M6 on 2026-11-26 at 13:52:59: a black and the first frame of the next advert, at 270 and 1080
        // lines. At 270 its frames are a few bytes over on average; at 1080 they are all bigger.
        val low = intArrayOf(952, 673, 71, 34, 82, 32, 32, 32, 36, 32, 32, 32, 36, 32, 16689)
        val high = intArrayOf(16199, 15090, 2538, 91, 223, 91, 141, 118, 88, 93, 86, 86, 88, 86, 165207)

        assertTrue(Separators.ends(low, 0L, 40.0, Separators.BLACKS.getValue(270)).isEmpty())
        assertEquals(listOf(14 * 40L), Separators.ends(high, 0L, 40.0, Separators.BLACKS.getValue(1080)))
        assertTrue(Separators.ends(high, 0L, 40.0, Separators.BLACKS.getValue(270)).isEmpty())
        // A key frame big at 270 lines but not at 1080 does not end a black there.
        high[14] = 9000
        assertTrue(Separators.ends(high, 0L, 40.0, Separators.BLACKS.getValue(1080)).isEmpty())
    }

    // Two segments of 96 frames of 40 ms with no black in them, the first from 0 and the second
    // from 3840: the first to end on [tail] frames of [tiny] bytes, the second to open on a key
    // frame of [key] bytes, [head] frames of [tiny] bytes and the next advert's key frame of [next]
    // bytes.
    private fun edge(tail: Int, key: Int, head: Int, tiny: Int = 34, next: Int = 5600): Pair<IntArray, IntArray> {
        val before = IntArray(96) { if (it % 4 == 0) 2500 else 300 }
        for (i in 96 - tail until 96) before[i] = tiny
        val after = IntArray(96) { if (it % 4 == 0) 2500 else 300 }
        after[0] = key
        for (i in 1..head) after[i] = tiny
        after[1 + head] = next
        return before to after
    }

    private fun cut(frames: Pair<IntArray, IntArray>): Long? {
        val low = Separators.BLACKS.getValue(270)
        return Separators.cut(Separators.edges(frames.first, 40.0, low), Separators.edges(frames.second, 40.0, low), 3840L, low)
    }

    @Test
    fun `a black that a segment's edge cuts is joined across it`() {
        // A segment ends on six frames of black, the next opens on the black's own key frame, of
        // 180 bytes as on M6 in December 2026, then five more of black and the next advert's key
        // frame: neither counts it, the first part with no key frame after it in its segment and the
        // second too short, and joined it ends where that advert begins.
        val low = Separators.BLACKS.getValue(270)
        val (before, after) = edge(tail = 6, key = 180, head = 5)
        assertTrue(Separators.ends(before, 0L, 40.0, low).isEmpty())
        assertTrue(Separators.ends(after, 3840L, 40.0, low).isEmpty())
        assertEquals(3840L + 6 * 40, cut(before to after))
        // So it is among the segments read of a rendition, with their own, in order.
        val a = Separators.Read(0L, 3840L, longArrayOf(1000L), Separators.edges(before, 40.0, low))
        val b = Separators.Read(3840L, 7680L, longArrayOf(7000L), Separators.edges(after, 40.0, low))
        assertEquals(listOf(1000L, 4080L, 7000L), Separators.joined(listOf(a, b), low))
        // Within 50 ms they follow each other, one starting after the other ends or before.
        assertEquals(listOf(1000L, 4130L, 7000L), Separators.joined(listOf(a, Separators.Read(3890L, 7730L, longArrayOf(7000L), b.edges)), low))
        assertEquals(listOf(1000L, 4030L, 7000L), Separators.joined(listOf(a, Separators.Read(3790L, 7630L, longArrayOf(7000L), b.edges)), low))
        // Not where the two do not follow each other, nor where one could not be read.
        assertEquals(listOf(1000L, 7000L), Separators.joined(listOf(a, Separators.Read(3891L, 7731L, longArrayOf(7000L), b.edges)), low))
        assertEquals(listOf(1000L, 7000L), Separators.joined(listOf(a, Separators.Read(3789L, 7629L, longArrayOf(7000L), b.edges)), low))
        assertEquals(listOf(1000L, 7000L), Separators.joined(listOf(a, Separators.Read(3840L, 7680L, longArrayOf(7000L), null)), low))
        assertEquals(listOf(1000L, 7000L), Separators.joined(listOf(Separators.Read(0L, 3840L, longArrayOf(1000L), null), b), low))
    }

    @Test
    fun `a black is joined across an edge only as one counted in a segment would be`() {
        // Its own key frame under a tenth of the key limit, 400 bytes at 270 lines, and no more.
        assertEquals(3840L + 6 * 40, cut(edge(tail = 6, key = 399, head = 5)))
        assertNull(cut(edge(tail = 6, key = 400, head = 5)))
        // From 10 to 20 frames in all, the key frame among them.
        assertEquals(3840L + 6 * 40, cut(edge(tail = 4, key = 180, head = 5)))
        assertNull(cut(edge(tail = 3, key = 180, head = 5)))
        assertEquals(3840L + 6 * 40, cut(edge(tail = 14, key = 180, head = 5)))
        assertNull(cut(edge(tail = 15, key = 180, head = 5)))
        // Dark on average as a black is, 40 bytes a frame at 270 lines and no more, its own key frame
        // left out, and ended by an advert's key frame.
        assertEquals(3840L + 6 * 40, cut(edge(tail = 6, key = 180, head = 5, tiny = 40)))
        assertNull(cut(edge(tail = 6, key = 180, head = 5, tiny = 41)))
        assertNull(cut(edge(tail = 6, key = 180, head = 5, next = 3000)))
        assertNull(cut(edge(tail = 6, key = 180, head = 5, next = 4000)))
        assertEquals(3840L + 6 * 40, cut(edge(tail = 6, key = 180, head = 5, next = 4001)))
        // Up to nine frames of black past the key frame; ten are a black the next segment counts
        // itself.
        assertEquals(3840L + 10 * 40, cut(edge(tail = 6, key = 180, head = 9)))
        val low = Separators.BLACKS.getValue(270)
        val (_, after) = edge(tail = 6, key = 180, head = 10)
        assertEquals(listOf(3840L + 11 * 40), Separators.ends(after, 3840L, 40.0, low))
        assertNull(cut(edge(tail = 6, key = 180, head = 10)))
        // Only a black the edge cuts: not one that opens the segment on its own key frame, with
        // none of it before the edge.
        val (_, opens) = edge(tail = 0, key = 180, head = 9)
        assertTrue(Separators.ends(opens, 3840L, 40.0, low).isEmpty())
        assertNull(cut(edge(tail = 0, key = 180, head = 9)))
        // A frame of 120 bytes, the tiny limit at 270 lines, is no black's on either side of the edge.
        val (longer, opens5) = edge(tail = 6, key = 180, head = 5)
        longer[96 - 7] = 120
        assertEquals(3840L + 6 * 40, Separators.cut(Separators.edges(longer, 40.0, low), Separators.edges(opens5, 40.0, low), 3840L, low))
        val (ends6, heavier) = edge(tail = 6, key = 180, head = 5, tiny = 20)
        heavier[6] = 120
        heavier[7] = 5600
        assertNull(Separators.cut(Separators.edges(ends6, 40.0, low), Separators.edges(heavier, 40.0, low), 3840L, low))
        // Where it ends is counted in the next segment's frames, whatever the length of the first's.
        assertEquals(3840L + 6 * 20, Separators.cut(Separators.edges(longer, 40.0, low), Separators.edges(opens5, 20.0, low), 3840L, low))
        // Nor a black that ends right at the edge, the next segment opening on the advert's key
        // frame: a dark scene of a programme did that too.
        val (before, _) = edge(tail = 12, key = 180, head = 0)
        val opening = IntArray(96) { if (it % 4 == 0) 2500 else 300 }.also { it[0] = 5600 }
        assertNull(Separators.cut(Separators.edges(before, 40.0, low), Separators.edges(opening, 40.0, low), 3840L, low))
    }

    @Test
    fun `what each segment tells is joined by rendition, in order, and not across one not read`() {
        // A segment's frames tell where it plays from and to, its separators and its edges.
        val low = Separators.BLACKS.getValue(270)
        val mid = Separators.BLACKS.getValue(540)
        val (before, after) = edge(tail = 6, key = 180, head = 5, next = 9000)
        val a = Separators.read(before, 0L, 3840L, low)
        val b = Separators.read(after, 3840L, 3840L, low)
        assertEquals(3840L, a.endMs)
        assertEquals(7680L, b.endMs)
        assertEquals(listOf(3840L + 6 * 40), Separators.joined(listOf(a, b), low))
        // A recording's segments, given in any order: those of each rendition are joined in the
        // order they play, and not across one that could not be read.
        val read = linkedMapOf(
            (540 to 3840L) to Separators.read(after, 3840L, 3840L, mid),
            (270 to 3840L) to b,
            (270 to 0L) to a,
            (540 to 0L) to Separators.read(before, 0L, 3840L, mid),
            (270 to 7680L) to Separators.read(before, 7680L, 3840L, low),
            (270 to 11_520L) to null,
            (270 to 15_360L) to Separators.read(after, 15_360L, 3840L, low),
        )
        assertEquals(listOf(4080L, 4080L), SeparatorBreaks.recorded(read, true).sorted())
        // Live, those of each rendition are joined as they are kept, in the order they play, and
        // none with another rendition's.
        assertEquals(listOf(4080L), SeparatorBreaks.joined(mapOf(270 to listOf(a, b)), true))
        assertTrue(SeparatorBreaks.joined(mapOf(270 to listOf(a), 540 to listOf(Separators.read(after, 3840L, 3840L, mid))), true).isEmpty())
        // Each rendition with its own limits: frames of 50 bytes are dark enough for a black at 540
        // lines, not at 270.
        val (dim, dimAfter) = edge(tail = 6, key = 180, head = 5, tiny = 50, next = 9000)
        assertEquals(listOf(4080L), SeparatorBreaks.joined(mapOf(540 to listOf(Separators.read(dim, 0L, 3840L, mid), Separators.read(dimAfter, 3840L, 3840L, mid))), true))
        assertTrue(SeparatorBreaks.joined(mapOf(270 to listOf(Separators.read(dim, 0L, 3840L, low), Separators.read(dimAfter, 3840L, 3840L, low))), true).isEmpty())
        // On a channel whose blacks so joined were not looked at, only each segment's own.
        val own = mapOf(270 to listOf(Separators.Read(0L, 3840L, longArrayOf(1000L), a.edges), Separators.Read(3840L, 7680L, longArrayOf(7000L), b.edges)))
        assertEquals(listOf(1000L, 4080L, 7000L), SeparatorBreaks.joined(own, true))
        assertEquals(listOf(1000L, 7000L), SeparatorBreaks.joined(own, false))
        assertTrue(SeparatorBreaks.recorded(read, false).isEmpty())
    }

    @Test
    fun `only the playback sources of M6, Gulli and Paris Premiere ask for a black an edge cuts to be joined, live or recorded`() {
        fun live(channel: String) = PlaybackSource("https://x/m.mpd", DrmSpec.None, isLive = true, originChannelId = channel)
        fun recording(channel: String) = PlaybackSource("https://x/m.mpd", DrmSpec.None, isLive = false, originRecordingAssetId = "REC_1", recordingChannelId = channel)
        for (channel in listOf("600045", "600058", "600021")) {
            assertTrue(live(channel).edgeJoined)
            assertTrue(recording(channel).edgeJoined)
        }
        // Not yet on the other channels with blacks.
        for (channel in listOf("600137", "600138", "600027", "600052", "600006")) {
            assertTrue(live(channel).separatedBreaks)
            assertFalse(live(channel).edgeJoined)
            assertFalse(recording(channel).edgeJoined)
        }
        assertFalse(PlaybackSource("https://x/m.mpd", DrmSpec.None, isLive = false, resumeKey = "VOD_1").edgeJoined)
    }

    @Test
    fun `a header that gives its frames a length no video has gives none`() {
        // From 100 frames a second to 10: a segment of 3.84 s holds 39 to 384 of them.
        val frames = IntArray(96) { 300 }
        assertArrayEquals(frames, Separators.trusted(frames, 3840L))
        assertArrayEquals(frames, Separators.trusted(frames, 9600L))
        assertEquals(0, Separators.trusted(frames, 9601L).size)
        assertEquals(384, Separators.trusted(IntArray(384) { 300 }, 3840L).size)
        assertEquals(0, Separators.trusted(IntArray(385) { 300 }, 3840L).size)
        // So from a segment's header; and none from one cut short or that lists no frame.
        val header = segment(frames)
        assertArrayEquals(frames, Separators.frames(header, 3840L))
        assertEquals(0, Separators.frames(header, 9601L)?.size)
        assertNull(Separators.frames(header.copyOf(header.size - 30), 3840L))
        assertNull(Separators.frames(segment(IntArray(0)), 3840L))
        // A segment with none tells nothing, and joins nothing across its edges.
        val low = Separators.BLACKS.getValue(270)
        val (before, _) = edge(tail = 6, key = 180, head = 5)
        val none = Separators.read(IntArray(0), 3840L, 3840L, low)
        assertEquals(7680L, none.endMs)
        assertTrue(none.ends.isEmpty())
        assertNull(none.edges)
        assertTrue(Separators.joined(listOf(Separators.read(before, 0L, 3840L, low), none), low).isEmpty())
    }

    // Blacks from first on, each as many seconds after the one before as given, and the half second
    // of the black itself: a multiple of 5 s makes an advert's slot.
    private fun seconds(first: Long, vararg gaps: Int): List<Long> = gaps.runningFold(first) { at, gap -> at + gap * 1000L + 500 }

    @Test
    fun `a break is a series of separators, a cartoon's held frames are not`() {
        // Gulli on 2026-11-25: a break, then held frames of a cartoon, as many in under a minute.
        val ads = seconds(0, 10, 15, 15, 26, 31, 31, 30, 51, 15, 15, 16, 15, 16)
        val cartoon = seconds(800_000, 23, 5, 16, 15, 2)

        assertEquals(listOf(ads[1]..ads[ads.size - 2]), Separators.breaks(cartoon + ads))
    }

    @Test
    fun `a separator more than a minute from the others is not of their break`() {
        val ads = seconds(0, 15, 15, 30, 15, 20)
        val late = ads.last() + Separators.GAP_MS + 1

        assertEquals(listOf(ads[1]..ads[ads.size - 2]), Separators.breaks(ads + late))
        assertTrue(Separators.breaks(ads.drop(1) + late).isEmpty())
    }

    @Test
    fun `two runs of blacks are one across a black missed, a cartoon's last ones are not`() {
        // M6 on 2026-11-25: four blacks, one missed (95 s), six more.
        val m6 = seconds(0, 21, 30, 51, 95, 30, 51, 19, 15, 20)
        assertEquals(listOf(m6[1]..m6[m6.size - 2]), Separators.breaks(m6))
        // Canal J the same day: two blacks of a cartoon, 67 s before the adverts' own.
        val ads = seconds(107_000, 15, 16, 15, 16, 30, 15, 16, 15)
        assertEquals(listOf(ads[1]..ads[ads.size - 2]), Separators.breaks(listOf(0L, 40_000L) + ads))
    }

    @Test
    fun `a break is one across a card with a single black, not across one too far`() {
        // M6 on 2026-11-25 at 21:01: seven blacks, the "Publicité" card and trailers with one, more
        // adverts, and two blacks a minute on, which stay out.
        val m6 = seconds(0, 26, 20, 25, 26, 15, 21, 65, 77, 20, 41, 59, 15, 31, 45, 36, 16, 30, 26, 15, 31, 61, 20)
        assertEquals(listOf(m6[1]..m6[m6.size - 4]), Separators.breaks(m6))
        // Gulli at 23:47: five blacks, its sponsor's card with one, five more.
        val gulli = seconds(0, 31, 20, 11, 15, 63, 61, 20, 16, 25, 16)
        assertEquals(listOf(gulli[1]..gulli[gulli.size - 2]), Separators.breaks(gulli))
        // Two breaks of their own where the single black is too far from one of them.
        val first = seconds(0, 15, 15, 30, 15, 20)
        val lone = first.last() + Separators.GAP_MS + 10_000
        val second = seconds(lone + Separators.WIDE_GAP_MS + 1_000, 15, 15, 30, 15, 20)
        assertEquals(
            listOf(first[1]..first[first.size - 2], second[1]..second[second.size - 2]),
            Separators.breaks(first + lone + second),
        )
        // The same, too far from the first.
        val early = first.last() + Separators.WIDE_GAP_MS + 1_000
        val third = seconds(early + Separators.GAP_MS + 10_000, 15, 15, 30, 15, 20)
        assertEquals(
            listOf(first[1]..first[first.size - 2], third[1]..third[third.size - 2]),
            Separators.breaks(first + early + third),
        )
        // And as far as can be from both.
        val edge = first.last() + Separators.WIDE_GAP_MS
        val fourth = seconds(edge + Separators.WIDE_GAP_MS, 15, 15, 30, 15, 20)
        assertEquals(listOf(first[1]..fourth[fourth.size - 2]), Separators.breaks(first + edge + fourth))
    }

    @Test
    fun `a separator found in several renditions counts once`() {
        // Five are no break, however many renditions find them, a frame apart or not.
        val five = seconds(0, 20, 25, 30, 20)
        assertTrue(Separators.breaks(five + five + five.map { it + 40 }).isEmpty())
        // Six are one, from the second to the one before the last.
        val six = seconds(0, 15, 15, 30, 15, 20)
        assertEquals(listOf(six[1]..six[4]), Separators.breaks(six + six.map { it + 40 } + six.drop(2)))
    }

    @Test
    fun `a break keeps where its first separator ends, for where it began`() {
        val ads = seconds(100_000, 15, 15, 30, 15, 20, 30)
        assertEquals(listOf(SeparatedBreak(ads[1]..ads[ads.size - 2], ads[0])), Separators.found(ads))
        // A stray one before is its first: the break may have begun up to that much earlier.
        val before = ads.first() - 50_000
        assertEquals(listOf(SeparatedBreak(ads.first()..ads[ads.size - 2], before)), Separators.found(listOf(before) + ads))
    }

    @Test
    fun `a break begins at the first black an advert follows, not in the credits before it`() {
        // Automoto on 2 December 2026: eight blacks in 13 s of end credits on black, a jingle and
        // trailers, then the adverts, the first black a slot before the next at 189.6 s.
        val credits = listOf(0L, 1_720L, 2_600L, 4_240L, 5_920L, 9_480L, 12_040L, 12_920L, 72_640L, 129_120L, 189_600L, 210_120L, 225_560L, 246_040L, 303_600L)
        assertEquals(listOf(SeparatedBreak(189_600L..246_040L, 0L)), Separators.found(credits))
        // Canal J on 7 December: seven in 5 s of credits, then two adverts with no black found
        // between them from 92.9 s.
        val cards = listOf(0L, 560L, 1_160L, 3_600L, 4_200L, 4_760L, 5_360L, 92_920L, 128_880L, 144_360L, 159_840L, 175_320L)
        assertEquals(listOf(SeparatedBreak(92_920L..159_840L, 0L)), Separators.found(cards))
        // Canal J on 5 December: two cards of the credits a slot apart, as adverts are, which
        // nothing here tells from them.
        val apart = listOf(0L, 15_520L, 66_600L, 82_080L, 97_560L, 113_040L, 138_520L, 195_480L, 220_960L, 236_440L)
        assertEquals(listOf(SeparatedBreak(15_520L..220_960L, 0L)), Separators.found(apart))
        // Gulli on 9 December: six held pictures of a cartoon over 128 s, none a slot before the
        // next, are no break; nor are blacks with a slot before the last of them only.
        assertTrue(Separators.found(listOf(0L, 12_000L, 18_080L, 31_520L, 87_200L, 128_480L)).isEmpty())
        assertTrue(Separators.found(listOf(0L, 12_000L, 30_000L, 52_000L, 87_200L, 107_700L)).isEmpty())
        assertEquals(listOf(SeparatedBreak(52_000L..87_200L, 0L)), Separators.found(listOf(0L, 12_000L, 30_000L, 52_000L, 72_500L, 87_200L, 107_700L)))
    }

    @Test
    fun `a segment that cannot be read is asked for again a few times, then less and less often`() {
        assertFalse(SeparatorBreaks.again(null, 0))
        assertTrue(SeparatorBreaks.again(SeparatorBreaks.Miss(1, 0), 4_000))
        assertTrue(SeparatorBreaks.again(SeparatorBreaks.Miss(2, 0), 4_000))
        assertFalse(SeparatorBreaks.again(SeparatorBreaks.Miss(3, 0), 4_000))
        assertFalse(SeparatorBreaks.again(SeparatorBreaks.Miss(3, 0), 59_999))
        assertTrue(SeparatorBreaks.again(SeparatorBreaks.Miss(3, 0), 60_000))
        assertFalse(SeparatorBreaks.again(SeparatorBreaks.Miss(4, 100_000), 219_999))
        assertTrue(SeparatorBreaks.again(SeparatorBreaks.Miss(4, 100_000), 220_000))
        assertFalse(SeparatorBreaks.again(SeparatorBreaks.Miss(6, 0), 479_999))
        assertTrue(SeparatorBreaks.again(SeparatorBreaks.Miss(6, 0), 480_000))
        assertFalse(SeparatorBreaks.again(SeparatorBreaks.Miss(7, 0), 86_400_000))
    }

    @Test
    fun `a recording is read further past an edge while a black is near it`() {
        val s = 1_000L
        // A guessed break read as 900 to 1400 s, its adverts' blacks every 30.5 s from 1030 to
        // 1243.5 s, then blacks of the programme at 1290 and 1350 s, which may go on past 1400.
        val place = listOf(900 * s..1400 * s)
        val adverts = (0L..7L).map { 1030 * s + it * 30_500 }
        val ends = adverts + listOf(1290 * s, 1350 * s)
        assertEquals(listOf(900 * s..1500 * s), SeparatorBreaks.widened(place, ends, 0L..3600 * s))
        // Nothing near either edge: as read.
        assertEquals(place, SeparatorBreaks.widened(place, adverts, 0L..3600 * s))
        // Never before the start of the recording nor after its end.
        assertEquals(listOf(0L..1450 * s), SeparatorBreaks.widened(listOf(0L..1400 * s), listOf(20 * s, 1350 * s), 0L..1450 * s))
        // Read on to 1500 then 1600 s, the run is whole once none is that near: it ends at 1460 s,
        // so the break ends at 1405 s, past the guessed one, and is left out, as when the whole
        // recording is read; cut at 1400 s, it would end on the programme's 1290 s.
        val whole = ends + listOf(1405 * s, 1460 * s)
        assertEquals(listOf(900 * s..1600 * s), SeparatorBreaks.widened(listOf(900 * s..1500 * s), whole, 0L..3600 * s))
        assertEquals(listOf(900 * s..1600 * s), SeparatorBreaks.widened(listOf(900 * s..1600 * s), whole, 0L..3600 * s))
        assertEquals(1405 * s, Separators.found(whole).single().range.last)
        assertEquals(1290 * s, Separators.found(ends).single().range.last)
    }

    @Test
    fun `where the playhead comes the 8 minutes behind it are read, ahead only about the separators the player found`() {
        val s = 1_000L
        val at = 10_000 * s
        val far = 480 * s
        val wide = Separators.WIDE_GAP_MS
        // Come there, by a seek, a skip or at the start: behind it, for the break it may be in, and as
        // far ahead as a run of separators reaches.
        val first = SeparatorBreaks.planned(emptyList(), emptyList(), at, came = true, settling = true)
        assertEquals(listOf(at - far..at + wide), first)
        // Played on, nothing more is read but about a separator the player found ahead.
        val black = at + 600 * s
        assertEquals(listOf(at - far..at + wide, black - wide..black + wide), SeparatorBreaks.planned(first, listOf(black), at + 4 * s, came = false, settling = true))
        assertEquals(first, SeparatorBreaks.planned(first, emptyList(), at + 30 * s, came = false, settling = false))
        // Nor about one in what was read, and two near each other are one stretch.
        assertEquals(first, SeparatorBreaks.planned(first, listOf(at + 50 * s), at + 4 * s, came = false, settling = true))
        val next = black + 150 * s
        assertEquals(listOf(at - far..at + wide, black - wide..next + wide), SeparatorBreaks.planned(first, listOf(black, next), at + 4 * s, came = false, settling = true))
        // While the player's segments tell nothing: nothing more just after it came, as it reads on
        // in a few seconds, then all about the playhead, as it moves.
        assertEquals(first, SeparatorBreaks.planned(first, null, at + 4 * s, came = false, settling = true))
        assertEquals(listOf(at - far..at + 24 * s + far), SeparatorBreaks.planned(first, null, at + 24 * s, came = false, settling = false))
        // What is behind all that is kept is let go.
        val later = at + far + SeparatorBreaks.KEPT_MS + 10 * s
        assertEquals(listOf(later - far..later + wide), SeparatorBreaks.planned(first, emptyList(), later, came = true, settling = true))
    }

    @Test
    fun `a stretch about a separator the player found takes in its whole break, as far as can be read`() {
        val s = 1_000L
        // The player found a black at 1000 s; its break's are every 30 s from 950 to 1250 s.
        val ends = (950L..1250L step 30).map { it * s }
        fun read(bounds: LongRange): List<LongRange> {
            var places = listOf(900 * s..1100 * s)
            while (true) {
                val wider = SeparatorBreaks.widened(places, ends, bounds)
                if (wider == places) return places
                places = wider
            }
        }
        // To 100 s past its last, and from 100 s before its first, as nothing more is near.
        assertEquals(listOf(800 * s..1400 * s), read(0L..3600 * s))
        // Not past the live point, nor before what is in reach: the rest is read when they move on.
        assertEquals(listOf(850 * s..1300 * s), read(850 * s..1300 * s))
    }

    @Test
    fun `the player's own segments tell where separators are, where what it read holds the playhead`() {
        val played = PlayedSeparators()
        assertNull(played.around(0L).ends)
        // Eight segments of 96 frames of 40 ms played at 720 lines, a rendition not read for breaks, the
        // first with a black as 720 lines has them.
        val frames = IntArray(96) { if (it % 4 == 0) 2500 else 300 }
        for (i in 30 until 42) frames[i] = 40
        frames[42] = 20_000
        val plain = IntArray(96) { 300 }
        val start = 1_000_000L
        played.heard(segment(frames), 720, start, 3840)
        for (n in 1 until 8) played.heard(segment(plain), 720, start + n * 3840L, 3840)
        assertEquals(listOf(start + 42 * 40), played.around(start + 1_000).ends)
        // Nothing of a playhead out of what it read, nor without 20 s of it ahead.
        assertNull(played.around(start - 1_000).ends)
        assertNull(played.around(start + 15_000).ends)
        // Nor does a rendition with no limits of its own, nor a header cut short, fill the gap to a
        // segment read further on.
        played.heard(segment(plain), 720, start + 9 * 3840L, 3840)
        played.heard(segment(plain), 360, start + 8 * 3840L, 3840)
        assertNull(played.around(start + 15_000).ends)
        played.heard(segment(plain).copyOf(100), 720, start + 8 * 3840L, 3840)
        assertNull(played.around(start + 15_000).ends)
        // Read on from where a seek landed, and each stretch it read holds its own, as a rewind into
        // the first finds it.
        val later = start + 600_000
        for (n in 0 until 8) played.heard(segment(plain), 720, later + n * 3840L, 3840)
        assertEquals(listOf(start + 42 * 40), played.around(later + 1_000).ends)
        assertEquals(listOf(start + 42 * 40), played.around(start + 1_000).ends)
        // Another stream played: none of these.
        played.onMediaItemTransition(AnalyticsListener.EventTime(0, Timeline.EMPTY, 0, null, 0, Timeline.EMPTY, 0, null, 0, 0), null, 0)
        assertNull(played.around(later + 1_000).ends)
    }

    @Test
    fun `a seek is told against what the player had read by the look before, not what it read since`() {
        val played = PlayedSeparators()
        val plain = IntArray(96) { 300 }
        val start = 1_000_000L
        for (n in 0 until 30) played.heard(segment(plain), 720, start + n * 3840L, 3840)
        // Played on, and a rewind of 30 s: what it had read by the look before holds the playhead.
        assertFalse(played.around(start + 60_000).before)
        assertTrue(played.around(start + 64_000).before)
        assertTrue(played.around(start + 34_000).before)
        // A look with the player 30 s ahead, then a step of 30 s on after 4 s of play, the player
        // reading on from where it had read to: what it had read by the look held the stream 8 s
        // behind where the step lands.
        assertTrue(played.around(start + 85_000).before)
        for (n in 30 until 38) played.heard(segment(plain), 720, start + n * 3840L, 3840)
        assertTrue(played.around(start + 119_000).before)
        // Twenty minutes back, the player reading on from there before the next look: what it read
        // holds the playhead, but not what it had read by the look before, so the seek is a landing.
        val back = start - 1_200_000
        for (n in 0 until 8) played.heard(segment(plain), 720, back + n * 3840L, 3840)
        val seek = played.around(back + 1_000)
        assertNotNull(seek.ends)
        assertFalse(seek.before)
        assertTrue(played.around(back + 9_000).before)
    }

    @Test
    fun `what the player read further back than what is kept holds no playhead`() {
        val played = PlayedSeparators()
        val plain = IntArray(96) { 300 }
        val start = 1_000_000L
        // Thirty minutes played on: what it read is let go 16 minutes behind the segment read last,
        // with its separators.
        val segments = 1_800_000 / 3840
        for (n in 0 until segments) played.heard(segment(plain), 720, start + n * 3840L, 3840)
        val last = start + (segments - 1) * 3840L
        assertNull(played.around(last - 1_500_000).ends)
        assertNotNull(played.around(last - 900_000).ends)
    }

    @Test
    fun `the playhead comes somewhere at the first look and by a seek out of what the player read`() {
        val s = 1_000L
        val at = 10_000 * s
        assertTrue(SeparatorBreaks.came(null, at, 0, covered = true))
        // Played on, or paused.
        assertFalse(SeparatorBreaks.came(at, at + 4 * s, 4 * s, covered = false))
        assertFalse(SeparatorBreaks.came(at, at, 4 * s, covered = false))
        // A rewind of 10 s, or 30 s on, within what the player read: no landing; out of it, one.
        assertFalse(SeparatorBreaks.came(at, at - 10 * s, 4 * s, covered = true))
        assertFalse(SeparatorBreaks.came(at, at + 34 * s, 4 * s, covered = true))
        assertTrue(SeparatorBreaks.came(at, at - 10 * s, 4 * s, covered = false))
        assertTrue(SeparatorBreaks.came(at, at + 300 * s, 4 * s, covered = false))
    }

    @Test
    fun `a stray separator at either end leaves the break in the adverts`() {
        val ads = seconds(100_000, 15, 15, 30, 15, 20, 30)
        val before = ads.first() - 50_000
        val after = ads.last() + 40_000

        assertEquals(listOf(ads.first()..ads.last()), Separators.breaks(listOf(before) + ads + after))
    }
}
