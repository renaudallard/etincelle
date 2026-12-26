// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers how a cast tells its own stream from what another sender loads over it. */
class LoadedStreamTest {

    private val film = "https://cdn.example/film/manifest.mpd?token=a"
    private val before = "https://cdn.example/before/manifest.mpd?token=b"
    private val theirs = "https://cdn.example/theirs/manifest.mpd?token=c"
    private val last = "https://cdn.example/last/manifest.mpd?token=d"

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
        val third = LoadedStream(last, stream)
        third.onNamed(before)
        assertTrue(third.foreign)
        assertFalse(third.taken)
        third.onNamed(theirs)
        assertTrue(third.taken)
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
    fun aStreamTheReceiverNeverNamedNeverGotThere() {
        // Picked as the connection dropped, and none on its way any more once there is another.
        val stream = LoadedStream(film, LoadedStream(before))
        stream.had = true
        assertTrue(stream.missed)
        stream.onNamed(before)
        assertTrue(stream.missed)
        stream.onNamed(film)
        assertFalse(stream.missed)
        // Named once, it got there, whatever became of it.
        stream.onNamed(before)
        assertFalse(stream.missed)
    }

    @Test
    fun aStreamWithoutAnAddressIsMissedOnceItsLoadIsLeftUnanswered() {
        val stream = LoadedStream("", LoadedStream(""))
        stream.had = true
        stream.onNamed(before)
        assertFalse(stream.missed)
        stream.unanswered = true
        assertTrue(stream.missed)
        // One with an address is told by what the receiver names.
        val told = LoadedStream(film, LoadedStream(before))
        told.unanswered = true
        told.onNamed(film)
        assertFalse(told.missed)
    }

    @Test
    fun aStreamThatNeverGotThereIsNotToReplaceAnotherSendersSince() {
        val earlier = LoadedStream(before)
        earlier.onNamed(before)
        val stream = LoadedStream(film, earlier)
        stream.had = true
        stream.onNamed(theirs)
        assertFalse(stream.missed)
        assertFalse(stream.reached)
        // Nor is one picked after it, the first having never got there either.
        val next = LoadedStream(last, LoadedStream(film, earlier))
        next.had = true
        next.onNamed(theirs)
        assertFalse(next.missed)
    }

    @Test
    fun aStreamThatNeverGotThereIsToReplaceWhatWasNamedBefore() {
        // Another sender's, named before anything was loaded from here.
        val nothing = LoadedStream("")
        nothing.onNamed(theirs)
        val stream = LoadedStream(film, nothing)
        stream.had = true
        stream.onNamed(theirs)
        assertTrue(stream.taken)
        assertTrue(stream.missed)
        // Nothing named before the load: it may have come since.
        val first = LoadedStream(film)
        first.had = true
        first.onNamed(theirs)
        assertTrue(first.taken)
        assertFalse(first.missed)
    }

    @Test
    fun theSameStreamLoadedAgainIsMissedOnceItsLoadIsLeftUnanswered() {
        val watched = LoadedStream(film)
        watched.onNamed(film)
        // From its beginning say: the receiver names the same address, whichever of the two loads it has.
        val again = LoadedStream(film, watched)
        assertTrue(again.reached)
        again.unanswered = true
        again.had = true
        again.onNamed(film)
        assertFalse(again.taken)
        assertFalse(again.reached)
        assertTrue(again.missed)
        // Another sender's came over it since.
        again.onNamed(theirs)
        assertFalse(again.missed)
    }

    @Test
    fun aStreamThatNeverGotThereIsKnownToBeThereOnceNamed() {
        val watched = LoadedStream(before).apply { onNamed(before) }
        // Picked while the connection was down, then loaded over the next one, lost before the answer.
        val picked = LoadedStream(film, watched).apply { unanswered = true }
        val loaded = LoadedStream(film, picked).apply { unanswered = true }
        loaded.had = true
        loaded.onNamed(film)
        assertTrue(loaded.reached)
        assertFalse(loaded.missed)
        // From its beginning, tried twice: what is named may still be what was watched.
        val restarted = LoadedStream(film, loaded).apply { unanswered = true }
        val retried = LoadedStream(film, restarted).apply { unanswered = true }
        retried.onNamed(film)
        assertFalse(retried.reached)
    }

    @Test
    fun aRefusedStreamIsNotLoadedAgainLater() {
        val stream = LoadedStream(film)
        assertTrue(stream.missed)
        stream.settle()
        assertFalse(stream.missed)
        stream.onNamed(theirs)
        assertTrue(stream.taken)
        assertFalse(stream.missed)
        val untold = LoadedStream("").apply { unanswered = true }
        untold.settle()
        assertFalse(untold.missed)
    }

    @Test
    fun aStreamPutBackHasBeenThere() {
        val stream = LoadedStream(before, LoadedStream(film), had = true)
        assertTrue(stream.reached)
        assertFalse(stream.missed)
    }

    @Test
    fun onlyAStreamWithoutAnAddressIsToldByItsNumber() {
        val stream = LoadedStream("")
        assertNull(stream.number)
        assertFalse(stream.known)
        stream.onNumbered(4)
        assertTrue(stream.known)
        assertEquals(4, stream.number)
        // A status without a number, as with nothing loaded.
        stream.onNumbered(0)
        assertEquals(4, stream.number)
        stream.onNumbered(5)
        assertEquals(5, stream.number)
        // What it had before may still be named after a load that had no answer.
        stream.unanswered = true
        assertNull(stream.number)
        assertFalse(stream.known)
        val told = LoadedStream(film)
        told.onNumbered(4)
        assertNull(told.number)
        assertTrue(told.known)
    }

    @Test
    fun aStreamWithoutAnAddressCannotBeTold() {
        val stream = LoadedStream("", had = true)
        stream.onNamed(theirs)
        assertFalse(stream.foreign)
        assertTrue(stream.ours(named = false))
        assertFalse(stream.taken)
        assertFalse(stream.missed)
    }
}
