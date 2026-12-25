// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.cast

/**
 * A stream this phone loaded on a receiver, told from whatever else the receiver plays by the address its
 * statuses name. The addresses are compared without their query, the stream's access token, which a
 * receiver may leave out. Without an address nothing can be told: all it plays passes for this stream.
 *
 * @param earlier the one this phone loaded there before: the receiver may have kept it, or one before it.
 * @param had the receiver has had one of them, or none is waited for any more: whatever else it names is
 * another sender's.
 */
internal class LoadedStream(address: String, earlier: LoadedStream? = null, var had: Boolean = false) {

    private val own = address.substringBefore('?')

    // What the receiver may have of this phone's: only this stream once it has had it, as it never goes back
    // to an earlier one by itself.
    private var loaded: Set<String> = earlier?.loaded.orEmpty() + own

    // What the receiver named last, this stream until it names anything.
    private var playing = own

    /** The receiver names something else: what it had before, until it takes this stream, or another sender's since. */
    val foreign: Boolean get() = playing != own

    /** The receiver names what it cannot have from this phone, after something it had: another sender's programme. */
    val taken: Boolean get() = had && playing !in loaded

    /**
     * What the receiver says is about this stream, or an earlier one of this phone's that it may still have, once
     * it has [named] what it plays. Without an address to tell them by, it always is.
     */
    fun ours(named: Boolean): Boolean = own.isEmpty() || (named && playing in loaded)

    /** The receiver plays, or loads, the stream at [address]; one it does not name changes nothing. */
    fun onNamed(address: String) {
        val named = address.substringBefore('?')
        if (named.isEmpty() || own.isEmpty()) return
        playing = named
        if (playing in loaded) had = true
        if (!foreign) loaded = setOf(own)
    }
}
