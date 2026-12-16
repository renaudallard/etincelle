// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.io.File
import java.util.Random
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenBankTest {
    // Its own directory under the module's build one, emptied after each test: the files it made,
    // then itself.
    private val directory = File("build/screens-test-${System.nanoTime()}")

    @After
    fun clean() {
        directory.listFiles()?.forEach { if (it.isFile) it.delete() }
        directory.delete()
    }

    private val day = 24 * 3_600_000L
    private val now = System.currentTimeMillis()
    private val size = BreakGuess.GLANCE_WIDE * BreakGuess.GLANCE_HIGH

    // A glance of its own for each [seed], alike to no other.
    private fun glance(seed: Long) = ByteArray(size).also { Random(seed).nextBytes(it) }

    // The pictures about a break [k] minutes into the day, a few seconds apart.
    private fun about(k: Int, vararg glances: ByteArray) = glances.mapIndexed { i, g -> now - day + k * 60_000L + i * 4_000L to g }

    private fun bank() = ScreenBank(directory, "600058")

    @Test
    fun `a picture is a screen once alike to pictures about two other breaks`() {
        val card = glance(1)
        assertFalse(bank().screen(card, now))
        assertTrue(bank().learn(about(10, glance(2), card), now))
        assertFalse(bank().screen(card, now))
        assertTrue(bank().learn(about(30, card, glance(3)), now))
        assertTrue(bank().screen(card, now))
        // Another picture is not, nor one that is the card but about one of the two, as when that
        // break is looked at again: the other alone is about it.
        assertFalse(bank().screen(glance(4), now))
        assertFalse(bank().screen(card, now - day + 10 * 60_000L + 4_000L))
        // The same break learnt again, its pictures overlapping, takes the place of what was kept.
        bank().learn(about(30, glance(5)), now)
        assertFalse(bank().screen(card, now))
        // A break a few minutes after another is one more, as on M6.
        bank().learn(about(34, card), now)
        assertTrue(bank().screen(card, now))
    }

    @Test
    fun `a picture is told only by the breaks of the month before it`() {
        val card = glance(1)
        val old = now - 40 * day
        bank().learn(about(10, card).map { (at, g) -> at - 39 * day to g }, old)
        bank().learn(about(30, card).map { (at, g) -> at - 39 * day to g }, old)
        assertTrue(bank().screen(card, now - 39 * day))
        assertFalse(bank().screen(card, now))
    }

    @Test
    fun `black and white pictures are not kept, a card of one colour is`() {
        val black = ByteArray(size)
        val grey = ByteArray(size) { 120 }
        for (k in 0 until 3) bank().learn(about(10 * k, black, grey), now)
        assertFalse(bank().screen(black, now))
        assertTrue(bank().screen(grey, now))
        // A glance of another size is no picture of these.
        assertTrue(bank().learn(about(100, ByteArray(10)), now))
        assertFalse(bank().screen(ByteArray(10), now))
    }

    @Test
    fun `the last hundred breaks are kept, for a month`() {
        val card = glance(1)
        bank().learn(about(0, card), now)
        bank().learn(about(1, card), now)
        for (k in 2 until 100) bank().learn(about(k, glance(100L + k)), now)
        assertTrue(bank().screen(card, now))
        // Read again, as at the next viewing.
        assertTrue(ScreenBank(directory, "600058").screen(card, now))
        bank().learn(about(100, glance(500)), now)
        assertFalse(bank().screen(card, now))
        // Not learnt again for a month: gone once another break is.
        bank().learn(about(200, card), now)
        bank().learn(about(201, card), now)
        assertTrue(bank().screen(card, now))
        bank().learn(about(300, glance(600)), now + 31 * day)
        assertFalse(bank().screen(card, now))
        // Nor kept, a break dated a day or more ahead of the clock.
        directory.listFiles()?.forEach { it.delete() }
        val ahead = bank()
        ahead.learn(about(10, card).map { (at, g) -> at + 3 * day to g }, now)
        ahead.learn(about(20, card).map { (at, g) -> at + 3 * day to g }, now)
        ahead.learn(about(30, glance(7)), now)
        assertFalse(ahead.screen(card, now))
    }

    @Test
    fun `a file not written as it is read holds nothing`() {
        val card = glance(1)
        directory.mkdirs()
        val file = File(directory, "600058")
        file.writeBytes(ByteArray(40) { 7 })
        assertFalse(bank().screen(card, now))
        bank().learn(about(10, card), now)
        bank().learn(about(30, card), now)
        assertTrue(bank().screen(card, now))
        val whole = file.readBytes()
        // Cut short.
        file.writeBytes(whole.copyOf(whole.size - 9))
        assertFalse(bank().screen(card, now))
        // More glances than are ever kept, or a break whose pictures span backwards.
        fun header(count: Int, fromMs: Long, toMs: Long) = java.io.ByteArrayOutputStream().also { bytes ->
            java.io.DataOutputStream(bytes).use { data ->
                data.writeInt(0x53435231); data.writeInt(count); data.writeLong(fromMs); data.writeLong(toMs); data.write(card)
            }
        }.toByteArray()
        file.writeBytes(header(1_000_000, now, now))
        assertFalse(bank().screen(card, now))
        file.writeBytes(header(1, now, now - 1))
        assertFalse(bank().screen(card, now))
        // As written, it holds one glance.
        file.writeBytes(header(1, now - day, now - day))
        assertTrue(bank().learn(about(300, card), now))
        assertTrue(bank().screen(card, now))
    }

    @Test
    fun `telling a picture against a hundred breaks kept is quick`() {
        // Ten minutes apart, as the pictures of one span some 190 s.
        for (k in 0 until 100) bank().learn(about(10 * k, *Array(48) { glance(1_000L * k + it) }), now)
        val asked = Array(200) { glance(9_000_000L + it) }
        val all = bank()
        // All of them kept: a picture of the second and of the last is told against the others, once
        // one more break, which gives up the first, has them too.
        assertFalse(all.screen(glance(1_000), now))
        all.learn(about(2_000, glance(1_000), glance(99_000)), now)
        assertTrue(all.screen(glance(1_000), now))
        assertTrue(all.screen(glance(99_000), now))
        val started = System.nanoTime()
        for (g in asked) all.screen(g, now)
        val each = (System.nanoTime() - started) / asked.size / 1_000_000.0
        println("a picture against a hundred breaks kept: $each ms")
        assertTrue("$each ms", each < 50.0)
    }
}
