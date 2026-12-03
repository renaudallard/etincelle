// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.net.Uri
import androidx.media3.datasource.DataSourceInputStream
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The bytes at [uri], whole; null when they cannot be had. */
internal fun DefaultHttpDataSource.Factory.bytes(uri: Uri): ByteArray? = try {
    DataSourceInputStream(createDataSource(), DataSpec(uri)).use { it.readBytes() }
} catch (e: IOException) {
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
