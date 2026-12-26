// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.cast

import org.json.JSONObject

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

    // This phone had it loaded there already: naming it does not say that the receiver has had this load. One that
    // the last load was for, and that never got there, was not.
    private val again: Boolean =
        own in earlier?.loaded.orEmpty() && (earlier?.own != own || earlier.again || earlier.got)

    // What the receiver names, this stream until it names anything.
    private var playing = own

    // What it named last, empty when it has not, and what that was as this stream was loaded.
    private var named: String = earlier?.named.orEmpty()
    private val before = named

    // It has named this stream at least once, had it before a load it refused, or is not to have it any more.
    private var got = had

    // The number the receiver gave what it last loaded, 0 when it has not said.
    private var session = 0

    /** The receiver names something else: what it had before, until it takes this stream, or another sender's since. */
    val foreign: Boolean get() = playing != own

    /** The receiver names what it cannot have from this phone, after something it had: another sender's programme. */
    val taken: Boolean get() = had && playing !in loaded

    /** Its load had no answer: the connection went before. */
    var unanswered = false

    /**
     * The receiver has had this stream, as far as it named what it has, or is not to have it (see [settle]). Without
     * an address to tell this load by, it may not have had one left [unanswered].
     */
    val reached: Boolean get() = if (own.isEmpty() || again) !unanswered else got

    /**
     * The receiver has not had this stream, nor another sender's as far as can be told: one it named before the load
     * is what this was to replace.
     */
    val missed: Boolean get() = !reached && (!taken || playing == before)

    /** Its load was refused, or is given up: nothing of this phone's is waited for on the receiver any more. */
    fun settle() {
        had = true
        got = true
        unanswered = false
    }

    /**
     * The number the receiver gave this stream, to tell it by for want of an address: null with one, or when it has
     * not said.
     */
    val number: Int? get() = session.takeIf { own.isEmpty() && !unanswered && it > 0 }

    /** There is something to tell this stream from another sender's by. */
    val known: Boolean get() = own.isNotEmpty() || number != null

    /**
     * What the receiver says is about this stream, or an earlier one of this phone's that it may still have, once
     * it has [named] what it plays. Without an address to tell them by, it always is.
     */
    fun ours(named: Boolean): Boolean = own.isEmpty() || (named && playing in loaded)

    /** The receiver plays, or loads, the stream at [address]; one it does not name changes nothing. */
    fun onNamed(address: String) {
        named = address.substringBefore('?').ifEmpty { return }
        if (own.isEmpty()) return
        playing = named
        if (playing in loaded) had = true
        if (foreign) return
        got = true
        loaded = setOf(own)
    }

    /** The receiver gave what it last loaded this [number]; 0, when it does not say, changes nothing. */
    fun onNumbered(number: Int) {
        if (number > 0) session = number
    }

    /**
     * As [onNamed] with what a media [status] of the receiver names; false when it names nothing. What it loads over
     * something else is named in the extended status, and nowhere else until it plays: never, should it fail to.
     */
    fun onStatus(status: JSONObject): Boolean {
        onNumbered(status.optInt("mediaSessionId"))
        val media = status.optJSONObject("extendedStatus")?.optJSONObject("media") ?: status.optJSONObject("media") ?: return false
        onNamed(media.optString("contentId"))
        return true
    }
}
