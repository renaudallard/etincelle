// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import it.allard.etincelle.core.model.PlaybackSource
import it.allard.etincelle.core.model.WATCHED_TO_END

/** Decides which playback position is worth remembering as a resume point. */
object PlaybackProgress {
    private const val MIN_MS = 10_000L
    private const val END_MS = 15_000L

    /**
     * The position to persist for [positionMs] in a stream of [durationMs]: itself, 0 to keep none
     * when barely started or the duration is unknown (durationMs <= 0), or [WATCHED_TO_END] near the
     * end, so it starts over next time. Live playback is filtered out upstream by a null resume key,
     * not here.
     */
    fun positionToSave(positionMs: Long, durationMs: Long): Long = when {
        positionMs < MIN_MS || durationMs <= 0 -> 0L
        positionMs >= durationMs - END_MS -> WATCHED_TO_END
        else -> positionMs
    }

    /**
     * As above for [source], where an episode is watched to its end once its next-episode slate is
     * due: the credits are rolling, so it starts over next time instead of jumping straight to the
     * next one.
     */
    fun positionToSave(source: PlaybackSource, positionMs: Long, durationMs: Long): Long =
        if (source.upNext?.let { positionMs >= it.atSec * 1000 } == true) WATCHED_TO_END else positionToSave(positionMs, durationMs)

    /**
     * As above for a player being closed, or null to keep the saved point: closed before its stream has
     * loaded, it has no duration to judge the position by, and that is no reason to start fresh.
     */
    fun closingToSave(source: PlaybackSource, positionMs: Long, durationMs: Long): Long? =
        if (durationMs <= 0) null else positionToSave(source, positionMs, durationMs)

    /**
     * As above for a position sampled while playback goes on elsewhere (a cast), or null to keep the
     * saved one: a position this close to the start, or without a duration yet, is a load still getting
     * under way, which must not wipe the resume point it is about to seek to.
     */
    fun sampledToSave(source: PlaybackSource, positionMs: Long, durationMs: Long): Long? =
        if (positionMs < MIN_MS || durationMs <= 0) null else positionToSave(source, positionMs, durationMs)
}
