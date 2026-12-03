// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.net.Uri
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The bytes of the stream to its end; null when they are more than [most]: no more of them is read than a buffer past it. */
internal fun InputStream.bytesAtMost(most: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (out.size() <= most) {
        val read = read(buffer)
        if (read < 0) return out.toByteArray()
        out.write(buffer, 0, read)
    }
    return null
}

/**
 * The bytes at [uri], whole; null when they cannot be had, as from an address that is not one to
 * ask, or are more than [most].
 */
internal fun DefaultHttpDataSource.Factory.bytes(uri: Uri, most: Int = Int.MAX_VALUE): ByteArray? = try {
    DataSourceInputStream(createDataSource(), DataSpec(uri)).use { it.bytesAtMost(most) }
} catch (e: IOException) {
    null
} catch (e: RuntimeException) {
    // What a manifest gives for an address may be anything, as a file's.
    null
}

/** Runs [work] on each of [items], [atOnce] at a time, on the caller's (IO) threads: what each gave, in order. */
internal suspend fun <T, R> each(items: List<T>, atOnce: Int, work: (Int, T) -> R): List<R> = coroutineScope {
    val gate = Semaphore(atOnce)
    items.mapIndexed { i, item ->
        async {
            gate.withPermit {
                ensureActive()
                work(i, item)
            }
        }
    }.awaitAll()
}
