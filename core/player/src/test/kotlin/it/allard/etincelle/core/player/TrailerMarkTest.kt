// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerMarkTest {
    // A picture with nothing of the mark: each pixel from where it is.
    private fun plain(width: Int, height: Int) = ByteArray(width * height) { ((it % width * 7 + it / width * 13 + it % width * (it / width) % 31) % 256).toByte() }

    // A grey picture with the mark drawn over its box, moved right and down by so many pixels:
    // the box is 56 by 19 pixels from (10, 58) in a picture of 240 by 135, each cell of the mark 2
    // wide and 1 or 2 high.
    private fun drawn(width: Int, height: Int, right: Int = 0, down: Int = 0, mark: (Int, Int) -> Int): ByteArray {
        val luma = ByteArray(width * height) { 100 }
        val x0 = width * 20 / 480
        val y0 = height * 116 / 270
        val wide = width * 132 / 480 - x0
        val high = height * 154 / 270 - y0
        for (row in 0 until 10) for (column in 0 until 28) {
            for (y in y0 + row * high / 10 until y0 + (row + 1) * high / 10) for (x in x0 + column * wide / 28 until x0 + (column + 1) * wide / 28) {
                luma[(y + down) * width + x + right] = mark(row, column).toByte()
            }
        }
        return luma
    }

    // The shape of M6's mark, coarsely: the two legs and the middle of its "M" and its bar, bright
    // on a darker ground. The reader's own table is not the test's to know.
    private fun shape(row: Int, column: Int): Int = if (row in 3..7 && column in setOf(2, 7, 14, 19, 22)) 230 else 90

    @Test
    fun `a picture is read as the measurement read it`() {
        // The scores the reader this was taken from gave the same made-up pictures, at half the
        // size of the service's pictures and at their full size.
        assertEquals(0.078831400, TrailerMark.score(plain(240, 135), 240, 135), 1e-6)
        assertEquals(-0.024862057, TrailerMark.score(plain(480, 270), 480, 270), 1e-6)
        assertFalse(TrailerMark.shown(plain(240, 135), 240, 135))
    }

    @Test
    fun `the mark is told where it is, at any size of picture, not beside it`() {
        // Bright columns where the mark has its own, at the two sizes.
        val small = TrailerMark.score(drawn(240, 135, mark = ::shape), 240, 135)
        assertTrue("$small", small > 0.6)
        assertTrue(TrailerMark.shown(drawn(240, 135, mark = ::shape), 240, 135))
        assertEquals(small, TrailerMark.score(drawn(480, 270, mark = ::shape), 480, 270), 1e-9)
        // The same shape four pixels to the right or down, two cells of it: not the mark.
        assertFalse(TrailerMark.shown(drawn(240, 135, right = 4, mark = ::shape), 240, 135))
        assertFalse(TrailerMark.shown(drawn(240, 135, down = 4, mark = ::shape), 240, 135))
        // Bright cells of its own beside the shape take from the likeness: at 0.58 it is not the
        // mark, at 0.60 it is.
        fun beside(rows: Set<Int>, from: Int): (Int, Int) -> Int = { row, column -> if (row in rows && column >= from) 230 else shape(row, column) }
        val under = drawn(240, 135, mark = beside(setOf(8, 9), 23))
        val over = drawn(240, 135, mark = beside(setOf(0, 1, 8, 9), 25))
        assertEquals(0.5840, TrailerMark.score(under, 240, 135), 1e-3)
        assertEquals(0.6028, TrailerMark.score(over, 240, 135), 1e-3)
        assertFalse(TrailerMark.shown(under, 240, 135))
        assertTrue(TrailerMark.shown(over, 240, 135))
        // Nor its negative, dark on a bright ground.
        assertTrue(TrailerMark.score(drawn(240, 135) { row, column -> 320 - shape(row, column) }, 240, 135) < -0.6)
    }

    @Test
    fun `a flat picture, one too small or one cut short shows nothing`() {
        assertEquals(0.0, TrailerMark.score(ByteArray(240 * 135) { 80 }, 240, 135), 0.0)
        assertEquals(0.0, TrailerMark.score(plain(100, 56), 100, 56), 0.0)
        assertEquals(0.0, TrailerMark.score(plain(240, 100), 240, 135), 0.0)
    }
}
