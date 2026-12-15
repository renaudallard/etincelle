// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.io.File
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoBankTest {
    // Its own directory under the module's build one, emptied after each test: the files it made,
    // then itself.
    private val directory = File("build/logos-test-${System.nanoTime()}")

    @After
    fun clean() {
        directory.listFiles()?.forEach { if (it.isFile) it.delete() }
        directory.delete()
    }

    private val day = 24 * 3_600_000L
    private val now = System.currentTimeMillis()
    private val width = 20
    private val height = 10

    // A logo along row [row] of pictures 20 by 10, from x 1 to 8.
    private fun logo(row: Int, strength: Int = 100, channel: Boolean = true, from: Int = 1) =
        Logo(width, IntArray(8) { row * width + from + it }, IntArray(8) { strength }, 1.0, null, channel = channel, strength = 50.0)

    // A picture, as luma row by row, with an edge under each point of the logos along [rows].
    private fun showing(vararg rows: Int) = ByteArray(width * height).also { luma ->
        for (row in rows) for (x in 1..8) luma[(row + 1) * width + x] = 100
    }

    private fun bank() = LogoBank(directory, "600058")

    @Test
    fun `the logos kept are read back as they were, the last learnt first`() {
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        assertTrue(bank().keep(logo(1), height, now - day))
        assertTrue(bank().keep(logo(5), height, now))
        val back = bank().logos(width, height)
        assertEquals(2, back.size)
        assertArrayEquals(logo(5).points, back[0].points)
        assertArrayEquals(logo(1).points, back[1].points)
        assertArrayEquals(logo(1).pattern, back[1].pattern)
        assertEquals(1.0, back[1].usual, 0.0)
        assertEquals(50.0, back[1].strength, 0.0)
        assertTrue(back.all { it.channel && it.lower == null && it.width == width })
        // A picture shows each as it did before.
        assertEquals(1.0, back[0].score(showing(5)), 1e-9)
        assertEquals(0.0, back[0].score(showing(1)), 1e-9)
    }

    @Test
    fun `the same logo learnt again takes the place of the one kept`() {
        bank().keep(logo(1), height, now - day)
        bank().keep(logo(1, strength = 60, from = 3), height, now)
        val back = bank().logos(width, height)
        assertEquals(1, back.size)
        assertEquals(60, back[0].pattern[0])
        // One with fewer than half of its points in common is another.
        bank().keep(logo(1, from = 8), height, now)
        assertEquals(2, bank().logos(width, height).size)
    }

    @Test
    fun `the one kept that the pictures show most is taken`() {
        bank().keep(logo(1), height, now)
        bank().keep(logo(5), height, now)
        val pictures = listOf(showing(5), showing(5), showing(5), showing(), showing(1))
        assertArrayEquals(logo(5).points, bank().fitting(pictures, width, height, 0.4)?.points)
        // Seen on too few of them, none; nor where none is kept for pictures of that size.
        assertNull(bank().fitting(pictures, width, height, 0.8))
        assertNull(bank().fitting(pictures, 30, height, 0.1))
        assertNull(bank().fitting(emptyList(), width, height, 0.0))
    }

    @Test
    fun `only the channel's own logo is kept, and not for ever`() {
        assertTrue(bank().keep(logo(1, channel = false), height, now))
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        // One learnt alone, a show's beside it, is kept without it.
        val both = Logo(width, logo(1).points, logo(1).pattern, 1.0, logo(5, channel = false), channel = true, strength = 50.0)
        bank().keep(both, height, now)
        assertNull(bank().logos(width, height).single().lower)
        // Not learnt again for a month: gone once another is.
        bank().keep(logo(3), height, now + 31 * day)
        assertArrayEquals(logo(3).points, bank().logos(width, height).single().points)
        // Sixteen at the most, the oldest given up.
        for (k in 0 until 20) {
            val at = (k / 6) * 2 * width + 1 + (k % 6) * 3
            bank().keep(Logo(width, intArrayOf(at, at + 1), intArrayOf(100, 100), 1.0, null, channel = true, strength = 50.0), height, now + 32 * day + k)
        }
        val left = bank().logos(width, height)
        assertEquals(16, left.size)
        // The newest, the twentieth, first; the fifth the oldest left.
        assertEquals(6 * width + 4, left.first().points[0])
        assertEquals(13, left.last().points[0])
    }

    @Test
    fun `a file not written as it is read holds nothing`() {
        directory.mkdirs()
        File(directory, "600058").writeBytes(ByteArray(40) { 7 })
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        // A point the pictures cannot hold, with its neighbours, is no logo of theirs.
        bank().keep(Logo(width, IntArray(8) { width * height - 1 - it }, IntArray(8) { 100 }, 1.0, null, true, 50.0), height, now)
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        // One cut short, or with a logo whose points or counts are not those of its pictures.
        bank().keep(logo(1), height, now)
        bank().keep(logo(5), height, now)
        val whole = File(directory, "600058").readBytes()
        File(directory, "600058").writeBytes(whole.copyOf(whole.size - 9))
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        fun header(width: Int, height: Int, n: Int) = java.io.ByteArrayOutputStream().also { bytes ->
            java.io.DataOutputStream(bytes).use { data ->
                data.writeInt(0x4C4F4731); data.writeInt(1); data.writeInt(width); data.writeInt(height); data.writeInt(n)
                repeat(n) { data.writeInt(9 * width) }
                repeat(n) { data.writeInt(100) }
                data.writeDouble(1.0); data.writeDouble(50.0); data.writeLong(now)
            }
        }.toByteArray()
        // Points on the last row, which have none below them.
        File(directory, "600058").writeBytes(header(width, height, 2))
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        File(directory, "600058").writeBytes(header(width, height, 0))
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        File(directory, "600058").writeBytes(header(0, height, 2))
        assertEquals(emptyList<Logo>(), bank().logos(width, height))
        // A logo kept a day or more ahead of the clock goes once another is kept.
        directory.listFiles()?.forEach { it.delete() }
        bank().keep(logo(1), height, now + 3 * day)
        bank().keep(logo(5), height, now)
        assertArrayEquals(logo(5).points, bank().logos(width, height).single().points)
    }
}
