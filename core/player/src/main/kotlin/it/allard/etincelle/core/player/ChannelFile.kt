// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/**
 * What is learnt of a live channel and kept from one viewing to the next: a file of its own in
 * [directory], one for each kind, that begins with [magic]. The files of channels not watched for
 * [keptMs], which nothing else prunes, are deleted.
 */
internal class ChannelFile(private val directory: File, channel: String, private val magic: Int, private val keptMs: Long) {
    private val file = File(directory, channel.filter { it.isLetterOrDigit() }.take(NAME_MOST).ifEmpty { "channel" })

    /**
     * What the file holds, as [parse] reads it after [magic]: [empty] when there is none, or it is
     * not what was written, as when [parse] gives null or it ends short; null when it could not be
     * read, as what it holds would be lost if written over.
     */
    fun <T : Any> read(empty: T, parse: (DataInputStream) -> T?): T? = read(file, empty, parse)

    /** What the files of the other channels of [directory] hold, as [read] gives it: none of one that could not be read. */
    fun <T : Any> others(empty: T, parse: (DataInputStream) -> T?): List<T> =
        directory.listFiles()?.filter { it.isFile && it.name != file.name && !it.name.endsWith(BESIDE) }.orEmpty().mapNotNull { read(it, empty, parse) }

    private fun <T : Any> read(from: File, empty: T, parse: (DataInputStream) -> T?): T? {
        val oldest = System.currentTimeMillis() - keptMs
        directory.listFiles()?.forEach { if (it.isFile && it.lastModified() < oldest) it.delete() }
        return try {
            DataInputStream(from.inputStream().buffered()).use { data -> if (data.readInt() != magic) empty else parse(data) ?: empty }
        } catch (e: FileNotFoundException) {
            empty
        } catch (e: EOFException) {
            empty
        } catch (e: IOException) {
            null
        }
    }

    /**
     * Writes [magic], then what [put] writes, beside the file, then in its place: a write cut short,
     * or the power with it, leaves what was there. One at a time: the instance of a channel just
     * left may still be writing the same file.
     */
    fun write(put: (DataOutputStream) -> Unit): Boolean = synchronized(WRITING) {
        try {
            directory.mkdirs()
            val beside = File(file.path + BESIDE)
            FileOutputStream(beside).use { out ->
                val data = DataOutputStream(out.buffered())
                data.writeInt(magic)
                put(data)
                data.flush()
                out.fd.sync()
            }
            beside.renameTo(file)
        } catch (e: IOException) {
            false
        }
    }

    private companion object {
        const val NAME_MOST = 40
        const val BESIDE = ".new"
        val WRITING = Any()
    }
}
