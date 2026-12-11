// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackChoicesTest {
    // TV Monaco's tracks in December 2026: translation subtitles and those for the hard of
    // hearing, both French; the original version, the French audio and its description.
    private val subtitles = TrackChoice("fr", C.ROLE_FLAG_SUBTITLE)
    private val captions = TrackChoice("fr", C.ROLE_FLAG_CAPTION)
    private val original = TrackChoice("mul", C.ROLE_FLAG_DUB)
    private val french = TrackChoice("fr", C.ROLE_FLAG_MAIN)
    private val described = TrackChoice("fr", C.ROLE_FLAG_DESCRIBES_VIDEO)
    private val text = C.TRACK_TYPE_TEXT
    private val audio = C.TRACK_TYPE_AUDIO

    // What is stored, and each write of it in turn.
    private val stored = HashMap<Int, TrackChoice>()
    private val writes = ArrayList<Pair<Int, TrackChoice?>>()
    private fun kept() = TrackChoices.Kept({ stored[it] }) { type, choice ->
        writes += type to choice
        if (choice != null) stored[type] = choice else stored.remove(type)
    }

    @Test
    fun `a track kept is the stream's one of the same language and roles, not of the language alone`() {
        val kept = kept()
        stored[text] = subtitles
        assertEquals(0, kept.offered(text, true, listOf(subtitles, captions), null))
        stored[text] = captions
        assertEquals(1, kept.offered(text, true, listOf(subtitles, captions), null))
        stored[audio] = described
        assertEquals(2, kept.offered(audio, true, listOf(original, french, described), null))
        // A stream with those for the hard of hearing only has none of the translation, nor one
        // whose original version goes by another language.
        stored[text] = subtitles
        assertNull(kept.offered(text, true, listOf(captions), null))
        stored[audio] = original
        assertNull(kept.offered(audio, true, listOf(TrackChoice("qaa", C.ROLE_FLAG_DUB), french), null))
        // None without tracks, none the device can play, or anything kept.
        assertNull(kept.offered(text, false, emptyList(), null))
        assertNull(kept.offered(text, true, emptyList(), null))
        stored.clear()
        assertNull(kept.offered(text, true, listOf(subtitles, captions), null))
        // One chosen already, as on a stream played before, is left as it is.
        stored[text] = captions
        assertNull(kept.offered(text, true, listOf(subtitles, captions), subtitles))
        // One the player gives no language for is itself only.
        stored[text] = TrackChoice(null, 0)
        assertEquals(1, kept.offered(text, true, listOf(subtitles, TrackChoice(null, 0)), null))
        assertEquals(emptyList<Pair<Int, TrackChoice?>>(), writes)
    }

    @Test
    fun `a choice is stored when made and forgotten when turned off, on its stream only`() {
        val kept = kept()
        // TV Monaco: nothing kept, the viewer chooses the translation, then those for the hard
        // of hearing; the audio, where nothing is chosen, says nothing.
        assertNull(kept.offered(text, true, listOf(subtitles, captions), null))
        kept.chosen(text, true, subtitles)
        kept.chosen(audio, true, null)
        kept.chosen(text, true, captions)
        assertEquals(listOf(text to subtitles, text to captions), writes)
        // Between two streams nothing is chosen, and nothing forgotten.
        assertNull(kept.offered(text, false, emptyList(), null))
        kept.chosen(text, false, null)
        // The next stream has them: chosen again, which stores the same; turned off there,
        // they are forgotten, and stay so.
        assertEquals(1, kept.offered(text, true, listOf(subtitles, captions), null))
        kept.chosen(text, true, captions)
        kept.chosen(text, true, null)
        assertEquals(listOf(text to subtitles, text to captions, text to captions, text to null), writes)
        kept.chosen(text, true, null)
        assertNull(kept.offered(text, true, listOf(subtitles, captions), null))
        assertEquals(4, writes.size)
    }

    @Test
    fun `a stream without the track kept takes nothing from it, whatever else changes`() {
        val kept = kept()
        stored[audio] = described
        // A stream with the description: chosen. Then other tracks without it, with no empty
        // moment between, as an advert's period in the same stream: nothing chosen there, and a
        // change of something else, as the picture turned off in the background, forgets nothing.
        assertEquals(2, kept.offered(audio, true, listOf(original, french, described), null))
        kept.chosen(audio, true, described)
        assertNull(kept.offered(audio, true, listOf(french), null))
        kept.chosen(audio, true, null)
        assertEquals(described, stored[audio])
        // Back on tracks that have it, with it still chosen there: left, and turned off for good
        // when the viewer sets the audio back to automatic.
        assertNull(kept.offered(audio, true, listOf(original, french, described), described))
        kept.chosen(audio, true, null)
        assertNull(stored[audio])
        assertEquals(listOf(audio to described, audio to null), writes)
    }
}
