// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * The logos a live channel has shown, each one learnt (see [LogoTrack]) kept in a file of its own
 * in [directory], for the pictures of a stretch where none stands out to be read by the one they
 * show. A channel changes its logo through the day and the year: Gulli showed six in December
 * 2026 (gulli UP in the mornings, a Christmas snowflake, MIDI, a panel for the evening's film
 * beside it, GOOD, PRIME at night) and Paris Premiere its 40 years one. Forty minutes of pictures
 * over the change from one to the next have none that stands out, nor do those of a long block of
 * adverts and trailers: over a week of Gulli then, the one logo remembered while the app runs
 * left 17 breaks of 234 with no logo at an edge and M6 10 of 282, read by the logos kept, none.
 * Only a channel's own, in an upper corner, is kept: a show's leaves with the show.
 */
class LogoBank(directory: File, channel: String) {
    private val file = File(directory, channel.filter { it.isLetterOrDigit() }.take(NAME_MOST).ifEmpty { "channel" })
    private var loaded: ArrayList<Kept>? = null

    // A logo kept: learnt on pictures [height] high (and its own width wide), last learnt at [lastMs].
    private class Kept(val logo: Logo, val height: Int, val lastMs: Long)

    /** The logos kept for pictures [width] by [height], the last learnt first. */
    internal fun logos(width: Int, height: Int): List<Logo> = synchronized(this) {
        all().orEmpty().filter { it.logo.width == width && it.height == height }.sortedByDescending { it.lastMs }.map { it.logo }
    }

    /**
     * Keeps [logo], the channel's, learnt at [nowMs] on pictures [height] high, in place of one kept
     * that is the same logo: of the same pictures, with half the points of the one with fewer or
     * more in common. False when it could not be written: it is kept then until the app stops only.
     */
    internal fun keep(logo: Logo, height: Int, nowMs: Long): Boolean = synchronized(this) {
        if (!logo.channel || !(logo.usual > 0) || !fits(logo.width, height, logo.points, logo.pattern)) return true
        // Not over a file that could not be read for now: what it holds would be lost.
        val all = all() ?: return false
        val alone = logo.alone()
        all.removeAll { it.height == height && same(it.logo, alone) }
        all += Kept(alone, height, nowMs)
        // Nor kept, one learnt under a clock set ahead since put right: it would stay first.
        all.removeAll { it.lastMs < nowMs - KEPT_MS || it.lastMs > nowMs + AHEAD_MS }
        all.sortByDescending { it.lastMs }
        while (all.size > MOST) all.removeAt(all.size - 1)
        write(all)
    }

    /**
     * Of the logos kept for pictures [width] by [height], the one seen on the largest share of
     * [pictures], when on [least] of them at least; null otherwise.
     */
    internal fun fitting(pictures: List<ByteArray>, width: Int, height: Int, least: Double): Logo? {
        if (pictures.isEmpty()) return null
        val size = width * height
        val usable = pictures.filter { it.size >= size }
        return logos(width, height).map { it to it.seen(usable) }.filter { it.second >= least }.maxByOrNull { it.second }?.first
    }

    // What is kept, read once; null while the file cannot be read.
    private fun all(): ArrayList<Kept>? = loaded ?: read()?.also { loaded = it }

    // Whether a logo's [points] and [pattern] can be those of pictures [width] by [height]: each
    // point is read with the one right of it and the one below it, an edge is at most 255.
    private fun fits(width: Int, height: Int, points: IntArray, pattern: IntArray): Boolean =
        points.isNotEmpty() && points.size == pattern.size && width > 1 && height > 1 &&
            points.all { it >= 0 && it % width < width - 1 && it / width < height - 1 } && pattern.all { it in 0..255 }

    // Two logos of the same pictures are one where half the points of the one with fewer are the
    // other's too.
    private fun same(a: Logo, b: Logo): Boolean {
        if (a.width != b.width) return false
        val theirs = a.points.toHashSet()
        return b.points.count { it in theirs } * 2 >= minOf(a.points.size, b.points.size)
    }

    // What the file holds; nothing when there is none or it is not what was written, null when it
    // could not be read. A logo whose points fall outside its pictures is not one this wrote. The
    // files of channels not watched for a month, which nothing else prunes, go first.
    private fun read(): ArrayList<Kept>? {
        val out = ArrayList<Kept>()
        val oldest = System.currentTimeMillis() - KEPT_MS
        file.parentFile?.listFiles()?.forEach { if (it.isFile && it.lastModified() < oldest) it.delete() }
        try {
            DataInputStream(file.inputStream().buffered()).use { data ->
                if (data.readInt() != MAGIC) return out
                val count = data.readInt()
                if (count !in 0..MOST) return out
                repeat(count) {
                    val width = data.readInt()
                    val height = data.readInt()
                    val n = data.readInt()
                    if (width !in 1..SIDE_MOST || height !in 1..SIDE_MOST || n !in 1..POINTS_MOST) return ArrayList()
                    val points = IntArray(n) { data.readInt() }
                    val pattern = IntArray(n) { data.readInt() }
                    val usual = data.readDouble()
                    val strength = data.readDouble()
                    val lastMs = data.readLong()
                    if (!fits(width, height, points, pattern) || !(usual > 0)) return ArrayList()
                    out += Kept(Logo(width, points, pattern, usual, null, channel = true, strength = strength), height, lastMs)
                }
            }
        } catch (e: FileNotFoundException) {
            return out
        } catch (e: EOFException) {
            return ArrayList()
        } catch (e: IOException) {
            return null
        }
        return out
    }

    // Written beside, then put in its place: a write cut short leaves what was there.
    private fun write(all: List<Kept>): Boolean = synchronized(WRITING) {
        try {
            file.parentFile?.mkdirs()
            val beside = File(file.path + BESIDE)
            DataOutputStream(beside.outputStream().buffered()).use { data ->
                data.writeInt(MAGIC)
                data.writeInt(all.size)
                for (kept in all) {
                    val logo = kept.logo
                    data.writeInt(logo.width)
                    data.writeInt(kept.height)
                    data.writeInt(logo.points.size)
                    logo.points.forEach { data.writeInt(it) }
                    logo.pattern.forEach { data.writeInt(it) }
                    data.writeDouble(logo.usual)
                    data.writeDouble(logo.strength)
                    data.writeLong(kept.lastMs)
                }
            }
            beside.renameTo(file)
        } catch (e: IOException) {
            false
        }
    }

    private companion object {
        const val MAGIC = 0x4C4F4731
        const val NAME_MOST = 40
        const val BESIDE = ".new"

        // A logo shown again within a month, as a block's is every day, is kept: Gulli's six of
        // December 2026 came back each day, in the same order.
        const val KEPT_MS = 30 * 24 * 3_600_000L
        const val AHEAD_MS = 24 * 3_600_000L

        // As many logos at the most for a channel, the oldest given up first.
        const val MOST = 16

        // No picture of the service is larger, nor has a corner more points.
        const val SIDE_MOST = 4_096
        const val POINTS_MOST = 65_536
        val WRITING = Any()
    }
}
