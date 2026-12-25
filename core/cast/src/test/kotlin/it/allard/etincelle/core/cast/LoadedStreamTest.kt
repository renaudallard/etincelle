// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers how a direct cast tells its own stream from what another sender loads over it. */
class LoadedStreamTest {

    private val film = "https://cdn.example/film/manifest.mpd?token=a"
    private val before = "https://cdn.example/before/manifest.mpd?token=b"
    private val theirs = "https://cdn.example/theirs/manifest.mpd?token=c"

    @Test
    fun nothingIsForeignUntilTheReceiverNamesSomething() {
        val stream = LoadedStream(film)
        assertFalse(stream.foreign)
        assertFalse(stream.taken)
        stream.onNamed("")
        assertFalse(stream.foreign)
    }

    @Test
    fun theStreamIsKnownByItsAddressWithoutItsToken() {
        val stream = LoadedStream(film)
        stream.onNamed("https://cdn.example/film/manifest.mpd")
        assertFalse(stream.foreign)
        stream.onNamed("https://cdn.example/film/manifest.mpd?token=another")
        assertFalse(stream.foreign)
    }

    @Test
    fun anotherSendersProgrammeTakesItsPlace() {
        val stream = LoadedStream(film)
        stream.onNamed(film)
        stream.onNamed(theirs)
        assertTrue(stream.foreign)
        assertTrue(stream.taken)
        // A status that names nothing, as when the other one fails, does not give the TV back.
        stream.onNamed("")
        assertTrue(stream.taken)
    }

    @Test
    fun whatTheReceiverHadBeforeIsNoOtherSenders() {
        val stream = LoadedStream(film)
        stream.onNamed(before)
        assertTrue(stream.foreign)
        assertFalse(stream.taken)
        stream.onNamed(film)
        assertFalse(stream.foreign)
    }

    @Test
    fun aCastTakenOverIsKnownToBeThereAlready() {
        val stream = LoadedStream(film, had = true)
        assertFalse(stream.taken)
        stream.onNamed(theirs)
        assertTrue(stream.taken)
    }

    @Test
    fun whatThisPhoneLoadedEarlierIsItsOwnToo() {
        // The film was picked as the connection dropped: the receiver never got it, and kept what it had.
        val earlier = LoadedStream(before)
        val stream = LoadedStream(film, earlier, had = true)
        stream.onNamed(before)
        assertTrue(stream.foreign)
        assertFalse(stream.taken)
        // As far back as the cast goes.
        val last = LoadedStream("https://cdn.example/last/manifest.mpd?token=d", stream)
        last.onNamed(before)
        assertTrue(last.foreign)
        assertFalse(last.taken)
        last.onNamed(theirs)
        assertTrue(last.taken)
    }

    @Test
    fun withNothingOnItsWayWhatTheReceiverHadBeforeIsAnotherSenders() {
        val stream = LoadedStream(film)
        stream.onNamed(theirs)
        assertFalse(stream.taken)
        stream.had = true
        assertTrue(stream.taken)
    }

    @Test
    fun aChannelLeftEarlierIsAnotherSendersWhenItComesBack() {
        val stream = LoadedStream(film, LoadedStream(before))
        stream.onNamed(before)
        assertFalse(stream.taken)
        stream.onNamed(film)
        stream.onNamed(before)
        assertTrue(stream.taken)
    }

    @Test
    fun aFilmPickedOverAnotherSendersTakesTheReceiverBack() {
        val stream = LoadedStream(film)
        stream.onNamed(film)
        stream.onNamed(theirs)
        val picked = LoadedStream(before, stream)
        // The receiver may still name theirs until it has the new one.
        picked.onNamed(theirs)
        assertFalse(picked.taken)
        picked.onNamed(before)
        assertFalse(picked.foreign)
        // Refused by the receiver, which kept theirs.
        val back = LoadedStream(film, picked, had = true)
        back.onNamed(theirs)
        assertTrue(back.taken)
    }

    @Test
    fun theSameStreamNamedAgainIsItsOwn() {
        val stream = LoadedStream(film)
        stream.onNamed(film)
        stream.onNamed(theirs)
        stream.onNamed(film)
        assertFalse(stream.foreign)
        assertFalse(stream.taken)
    }

    @Test
    fun onlyWhatThisPhoneLoadedIsItsOwnToBringBack() {
        val stream = LoadedStream(film, LoadedStream(before))
        // Until the receiver has said what it plays, that may be another sender's.
        assertFalse(stream.ours(named = false))
        stream.onNamed(theirs)
        assertFalse(stream.ours(named = true))
        stream.onNamed(before)
        assertTrue(stream.ours(named = true))
        stream.onNamed(film)
        assertTrue(stream.ours(named = true))
        stream.onNamed(before)
        assertFalse(stream.ours(named = true))
    }

    @Test
    fun aStreamWithoutAnAddressCannotBeTold() {
        val stream = LoadedStream("", had = true)
        stream.onNamed(theirs)
        assertFalse(stream.foreign)
        assertTrue(stream.ours(named = false))
        assertFalse(stream.taken)
    }
}
