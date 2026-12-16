// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.io.File

/**
 * What a live channel shows about its breaks, learnt from each its blacks and pictures place (see
 * [PlacedBreaks.screens]) and kept in a file of its own in [directory], for where the next ones
 * begin and end to be told by them (see [Picture.screen]). French channels must set their adverts
 * apart from the programme, before and after them, by screens told by how they look and sound
 * (décret n° 92-280, article 14): a card or a jingle, which a channel changes with the season
 * (Gulli's and TIJI's had snow in December 2026, Paris Première's its 40 years), and about it come
 * the adverts and the channel's own trailers, again from one break to the next. What is kept is the
 * glance of each picture without the logo just before a break's first black and after its last
 * (see [BreakGuess.glance]), 30 by 15 blocks of grey. Over a week of seven channels in December
 * 2026, the pictures that came back from two breaks before were such cards, jingles, adverts and
 * trailers in the 679 starts and ends looked at, but twice the last picture of a cartoon's end
 * credits, which comes back each day.
 */
class ScreenBank(directory: File, channel: String) {
    private val file = ChannelFile(directory, channel, MAGIC, KEPT_MS)
    private var loaded: ArrayList<Kept>? = null

    // A glance kept, of a picture about a break whose pictures kept span [fromMs] to [toMs] (ms
    // since 1970).
    private class Kept(val fromMs: Long, val toMs: Long, glance: ByteArray) {
        val seen = BreakGuess.Seen(glance)
    }

    /**
     * Whether the picture of [glance], at [atMs], is one of those the channel shows about its
     * breaks: alike to pictures kept about [SUPPORT] breaks or more, none ended more than a month
     * before it, not counting the one it is about, as when a break is looked at again.
     */
    internal fun screen(glance: ByteArray, atMs: Long): Boolean = synchronized(this) {
        val all = all() ?: return false
        val seen = BreakGuess.Seen(glance)
        val by = HashSet<Long>()
        for (kept in all) {
            if (atMs in kept.fromMs..kept.toMs || kept.toMs < atMs - KEPT_MS || kept.fromMs in by || !BreakGuess.alike(seen, kept.seen)) continue
            by += kept.fromMs
            if (by.size >= SUPPORT) return true
        }
        false
    }

    /**
     * Keeps [glances], those of the pictures about a break by their times (ms since 1970), in place
     * of those kept about a break whose times overlap theirs, as the same one looked at again,
     * learnt at [nowMs]; only those of the last [MOST] breaks are kept, for a month. None that is
     * alike to no picture, a black or white one, which any fade gives. False when they could not be
     * written: they are kept then until the app stops only.
     */
    internal fun learn(glances: List<Pair<Long, ByteArray>>, nowMs: Long): Boolean = synchronized(this) {
        val usable = glances.filter { it.second.size == SIZE }.sortedBy { it.first }.take(PER_BREAK)
        if (usable.isEmpty()) return true
        // Not over a file that could not be read for now: what it holds would be lost.
        val all = all() ?: return false
        val fromMs = usable.first().first
        val toMs = usable.last().first
        all.removeAll { it.fromMs <= toMs && it.toMs >= fromMs || it.toMs < nowMs - KEPT_MS || it.fromMs > nowMs + AHEAD_MS }
        all += usable.map { Kept(fromMs, toMs, it.second) }.filter { BreakGuess.alike(it.seen, it.seen) }
        val breaks = all.map { it.fromMs }.distinct().sortedDescending().take(MOST).toHashSet()
        all.retainAll { it.fromMs in breaks }
        all.sortBy { it.fromMs }
        write(all)
    }

    // What is kept, read once; null while the file cannot be read.
    private fun all(): ArrayList<Kept>? = loaded ?: read()?.also { loaded = it }

    // A break whose pictures span backwards is not one this wrote.
    private fun read(): ArrayList<Kept>? = file.read(ArrayList()) { data ->
        val count = data.readInt()
        if (count !in 0..MOST * PER_BREAK) return@read null
        val out = ArrayList<Kept>(count)
        repeat(count) {
            val fromMs = data.readLong()
            val toMs = data.readLong()
            if (toMs < fromMs) return@read null
            val glance = ByteArray(SIZE)
            data.readFully(glance)
            out += Kept(fromMs, toMs, glance)
        }
        out
    }

    private fun write(all: List<Kept>): Boolean = file.write { data ->
        data.writeInt(all.size)
        for (kept in all) {
            data.writeLong(kept.fromMs)
            data.writeLong(kept.toMs)
            data.write(kept.seen.blocks)
        }
    }

    private companion object {
        const val MAGIC = 0x53435231
        const val SIZE = BreakGuess.GLANCE_WIDE * BreakGuess.GLANCE_HIGH

        // A picture is one of them where it was about two other breaks.
        const val SUPPORT = 2

        // So many breaks, and so many pictures of each at the most: some 15 without the logo about
        // each on Gulli in December 2026, 24 on AB 1. A card is kept a month, as is the season's.
        const val MOST = 100
        const val PER_BREAK = 48
        const val KEPT_MS = 30 * 24 * 3_600_000L
        const val AHEAD_MS = 24 * 3_600_000L
    }
}
