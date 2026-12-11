// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import kotlin.math.sqrt

/**
 * The mark M6 puts on its own trailers and calls for its programmes: "M6" or "M6 | M6+" in white,
 * at the left of the picture and half way down, over the title and the day. Read on a picture as
 * [LiveBreaks] reads it, its luma at half its size: the box of the mark, cut by its share of the
 * picture and averaged into [WIDE] by [HIGH] cells, its mean taken off, is set against [MARK],
 * the mean of those cells over the trailers of half of M6's breaks of 8 to 11 December 2026. Of
 * the trailer pictures of the other half, 80 of 204 score [LEAST] or more: the mark comes and
 * goes with a trailer's shots. Of 786 pictures of adverts, 390 of programmes, 172 of sponsors'
 * cards and 105 of the weather forecast, the highest scored 0.32; and of one picture in three of
 * ten days of M6 (73 563), 746 scored [LEAST] or more, trailers, calls for candidates and "tout de
 * suite" cards on those looked at, the highest seen without the mark 0.47 (M6 Boutique's prices).
 */
internal object TrailerMark {
    private const val WIDE = 28
    private const val HIGH = 10

    // The box of the mark, in 480ths of the picture's width and 270ths of its height.
    private const val LEFT = 20
    private const val RIGHT = 132
    private const val TOP = 116
    private const val BOTTOM = 154
    private const val LEAST = 0.6

    private val MARK = intArrayOf(
        -45, -44, -36, -41, -37, -34, -30, -30, -24, -22, -15, -18, -15, -8, -9, -9, -10, -8, -5, -5, 1, 0, 1, 4, 7, 11, 14, 18,
        -45, -44, -38, -36, -34, -34, -32, -32, -25, -21, -21, -21, -16, -8, -12, -13, -11, -12, -5, -7, -2, -5, -3, 0, 3, 7, 9, 14,
        -46, -47, -20, -41, -33, -28, -30, -8, -28, -24, -19, -23, -19, -15, -9, -15, 3, 4, -12, 2, 3, 17, 24, 5, 0, -1, 6, 7,
        -45, -46, 104, 7, -19, -21, 17, 110, -29, -27, -14, -23, -22, -13, 57, 6, -14, 10, 17, 44, 0, 11, 26, -1, 0, -6, 0, 2,
        -48, -29, 121, 48, -12, -12, 60, 127, -15, -29, -13, -21, -23, -2, 68, 8, -2, -7, 57, 56, -5, 26, 41, 1, -8, -9, -7, -4,
        -47, 1, 119, 29, 63, 65, 32, 124, 14, -29, -13, -21, -24, 14, 65, -13, 39, 16, 38, 71, 13, 49, 48, 37, -10, -8, -3, -4,
        -48, 23, 117, 63, -3, 0, 66, 120, 37, -28, -11, -23, -25, 27, 63, 15, -14, 2, 53, 70, -4, 9, 34, -14, -11, -11, -9, -9,
        -48, 46, 114, -2, 41, 43, -4, 116, 57, -30, -22, -26, -27, 44, 65, -22, 36, 0, 25, 69, 11, 8, 20, -10, -11, -12, -10, -14,
        -51, -46, -38, -40, -42, -39, -36, -32, -33, -32, -31, -29, -29, -26, -25, -27, -29, -25, -19, -19, -16, -13, -12, -16, -12, -12, -11, -12,
        -51, -50, -42, -31, -32, 1, -2, 7, -16, 3, 11, 5, 2, 13, 7, 0, -1, 2, 12, -2, -7, -4, 0, -4, -3, -4, 2, 1,
    )
    private val centred = MARK.average().let { mean -> DoubleArray(MARK.size) { MARK[it] - mean } }
    private val norm = sqrt(centred.sumOf { it * it })

    /** Whether the picture of [luma], [width] by [height], row by row, shows the mark. */
    fun shown(luma: ByteArray, width: Int, height: Int): Boolean = score(luma, width, height) >= LEAST

    /**
     * How like the mark the box of the picture of [luma] is, from -1 to 1; 0 for a picture too
     * small to hold a cell of it, or flat there.
     */
    fun score(luma: ByteArray, width: Int, height: Int): Double {
        val x0 = width * LEFT / 480
        val y0 = height * TOP / 270
        val wide = width * RIGHT / 480 - x0
        val high = height * BOTTOM / 270 - y0
        if (wide < WIDE || high < HIGH || luma.size < width * height) return 0.0
        val cells = DoubleArray(WIDE * HIGH) { c ->
            val xa = x0 + c % WIDE * wide / WIDE
            val xb = x0 + (c % WIDE + 1) * wide / WIDE
            val ya = y0 + c / WIDE * high / HIGH
            val yb = y0 + (c / WIDE + 1) * high / HIGH
            var sum = 0L
            for (y in ya until yb) for (x in xa until xb) sum += luma[y * width + x].toInt() and 0xFF
            sum.toDouble() / ((xb - xa) * (yb - ya))
        }
        val mean = cells.average()
        var dot = 0.0
        var square = 0.0
        for (c in cells.indices) {
            val v = cells[c] - mean
            dot += v * centred[c]
            square += v * v
        }
        return if (square > 0.0) dot / (sqrt(square) * norm) else 0.0
    }
}
