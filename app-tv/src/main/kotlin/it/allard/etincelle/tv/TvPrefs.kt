// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.tv

import android.content.Context
import androidx.media3.common.Player
import it.allard.etincelle.core.player.SkipAds
import it.allard.etincelle.core.player.TrackChoices

/** Small persisted TV UI preferences (the ViewModel is Context-free, so the app layer stores these). */
object TvPrefs {
    private const val PREFS = "etincelle"
    private const val GRID_COLUMNS = "grid_columns"
    private const val ALWAYS_REACHABLE = "always_reachable"
    const val MIN_GRID_COLUMNS = 1
    const val MAX_GRID_COLUMNS = 5
    const val DEFAULT_GRID_COLUMNS = 5

    /** Which ad breaks are skipped without asking, rather than offered with a pill. */
    fun skipAds(context: Context): SkipAds = SkipAds.read(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    fun setSkipAds(context: Context, skip: SkipAds) = SkipAds.write(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE), skip)

    /** Whether a phone is to find this TV at all times, from its start on, the app in front or not. */
    fun alwaysReachable(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ALWAYS_REACHABLE, true)

    fun setAlwaysReachable(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ALWAYS_REACHABLE, on).apply()

    /** What keeps the subtitles and the audio track chosen on [player] from one stream to the next. */
    fun trackChoices(context: Context, player: Player) = TrackChoices(player, context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))

    /** Number of cards per row on the grid ("tout voir") pages, 1 to 5. */
    fun gridColumns(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(GRID_COLUMNS, DEFAULT_GRID_COLUMNS)
            .coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)

    fun setGridColumns(context: Context, columns: Int) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(GRID_COLUMNS, columns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)).apply()
}
