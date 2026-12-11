// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.content.SharedPreferences
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks

/**
 * A subtitles or audio track as the viewer chose it: its language as the player gives it, and
 * what the stream says it is for (media3's role flags: the main audio, a dub, a description of
 * the picture, translation subtitles, those for the hard of hearing).
 */
data class TrackChoice(val language: String?, val roles: Int)

/**
 * Keeps the subtitles and the audio track chosen in the player's own menus from one stream to the
 * next, which the player does not: what it keeps is one track of one stream. The choice is stored
 * with [prefs] when the viewer makes it, and made again on each stream that has a track of the
 * same language and roles; on one that has none, nothing is chosen and the stream plays as it
 * would, the choice staying for the next. Subtitles turned off, or the audio set back to
 * automatic, on a stream where they were chosen, are forgotten the same way. A listener of
 * [player], to be added once.
 *
 * A programme aired in its original language has its translation on the subtitle track and
 * nothing on the one for the hard of hearing (TV Monaco, December 2026): a track is chosen by
 * its language and its roles, never by its language alone.
 */
class TrackChoices(private val player: Player, private val prefs: SharedPreferences) : Player.Listener {
    private val kept = Kept({ read(prefs, it) }, { type, choice -> write(prefs, type, choice) })

    override fun onTracksChanged(tracks: Tracks) {
        for (type in TYPES) {
            val groups = tracks.groups.filter { it.type == type && it.length > 0 }
            val parameters = player.trackSelectionParameters
            val playable = groups.filter { group -> (0 until group.length).any(group::isTrackSupported) }
            val pick = kept.offered(type, groups.isNotEmpty(), playable.map(::of), groups.firstOrNull { chosen(parameters, it) }?.let(::of))
            val group = playable.getOrNull(pick ?: continue) ?: continue
            val wanted = (0 until group.length).filter(group::isTrackSupported)
            player.trackSelectionParameters = parameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, if (type == C.TRACK_TYPE_TEXT) wanted.take(1) else wanted))
                .setTrackTypeDisabled(type, false)
                .build()
        }
    }

    override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
        for (type in TYPES) {
            val groups = player.currentTracks.groups.filter { it.type == type && it.length > 0 }
            kept.chosen(type, groups.isNotEmpty(), groups.firstOrNull { chosen(parameters, it) }?.let(::of))
        }
    }

    private fun chosen(parameters: TrackSelectionParameters, group: Tracks.Group): Boolean =
        parameters.overrides[group.mediaTrackGroup]?.trackIndices?.isNotEmpty() == true

    private fun of(group: Tracks.Group): TrackChoice = group.getTrackFormat(0).let { TrackChoice(it.language, it.roleFlags) }

    /**
     * What is kept of each type of track, read with [read] and stored with [write], and what is
     * chosen on the stream being played, as the player tells it: its tracks ([offered]), then
     * each change of what is chosen among them ([chosen]).
     */
    internal class Kept(private val read: (Int) -> TrackChoice?, private val write: (Int, TrackChoice?) -> Unit) {
        // What is chosen on the stream being played, by type: none before its tracks are known.
        private val shown = HashMap<Int, TrackChoice>()

        /**
         * The stream's tracks of [type] are known: [any] whether it has some, [playable] those
         * the device can play, [chosen] the one chosen among them already, as on a stream played
         * before. Returns the place in [playable] of the one to choose, the one kept, or null:
         * with one chosen already, none kept, or none of that language and those roles.
         */
        fun offered(type: Int, any: Boolean, playable: List<TrackChoice>, chosen: TrackChoice?): Int? {
            // Other tracks than before, as from one period of a stream to the next: nothing is
            // chosen among them yet, whatever was among the others.
            if (chosen != null) shown[type] = chosen else shown.remove(type)
            if (!any || chosen != null) return null
            return playable.indexOf(read(type) ?: return null).takeIf { it >= 0 }
        }

        /**
         * What is chosen of [type] changed, or may have: [now] the track chosen among the stream's,
         * null with none, [any] whether the stream has tracks of that type. A track chosen is
         * stored; none is only where one was until then, the viewer having turned it off: none on
         * a stream where nothing was chosen says nothing, as on one without the track kept, nor
         * does anything between two streams.
         */
        fun chosen(type: Int, any: Boolean, now: TrackChoice?) {
            if (!any) return
            if (now != null || type in shown) write(type, now)
            if (now != null) shown[type] = now else shown.remove(type)
        }
    }

    private companion object {
        val TYPES = listOf(C.TRACK_TYPE_TEXT, C.TRACK_TYPE_AUDIO)
        const val NONE = -1

        fun key(type: Int) = if (type == C.TRACK_TYPE_TEXT) "text_track" else "audio_track"

        // The track of a type kept in prefs, or null: its roles, never negative, tell it is there.
        fun read(prefs: SharedPreferences, type: Int): TrackChoice? {
            val roles = prefs.getInt(key(type) + "_roles", NONE)
            return if (roles == NONE) null else TrackChoice(prefs.getString(key(type) + "_language", null), roles)
        }

        fun write(prefs: SharedPreferences, type: Int, choice: TrackChoice?) {
            val edit = prefs.edit()
            if (choice == null) {
                edit.remove(key(type) + "_roles").remove(key(type) + "_language")
            } else {
                edit.putInt(key(type) + "_roles", choice.roles).putString(key(type) + "_language", choice.language)
            }
            edit.apply()
        }
    }
}
