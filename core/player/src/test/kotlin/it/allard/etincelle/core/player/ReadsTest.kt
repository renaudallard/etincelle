// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadsTest {
    private fun bytes(size: Int) = ByteArray(size) { (it % 251).toByte() }

    @Test
    fun `a stream is read whole to the most there may be`() {
        assertArrayEquals(ByteArray(0), ByteArrayInputStream(ByteArray(0)).bytesAtMost(0))
        assertArrayEquals(bytes(19_999), ByteArrayInputStream(bytes(19_999)).bytesAtMost(20_000))
        assertArrayEquals(bytes(20_000), ByteArrayInputStream(bytes(20_000)).bytesAtMost(20_000))
        assertArrayEquals(bytes(100_000), ByteArrayInputStream(bytes(100_000)).bytesAtMost(Int.MAX_VALUE))
    }

    @Test
    fun `one longer is not, and no more of it is read than a buffer past the most`() {
        assertNull(ByteArrayInputStream(bytes(20_001)).bytesAtMost(20_000))
        assertNull(ByteArrayInputStream(bytes(1)).bytesAtMost(0))
        // One without an end.
        var asked = 0L
        val endless = object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int = len.also { asked += it }
        }
        assertNull(endless.bytesAtMost(20_000))
        assertTrue(asked <= 20_000L + DEFAULT_BUFFER_SIZE)
    }
}
