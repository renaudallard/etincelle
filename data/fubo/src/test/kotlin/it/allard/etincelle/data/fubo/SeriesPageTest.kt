// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.data.fubo

import it.allard.etincelle.core.model.ContentCard
import it.allard.etincelle.core.model.groupBySeason
import org.junit.Assert.assertEquals
import org.junit.Test

/** How a series page lists its episodes. */
class SeriesPageTest {
    @Test
    fun theNewestSeasonComesFirstAndEpisodesOfNoSeasonLast() {
        fun card(title: String) = ContentCard(title, title, null, false, null, null, null, null)
        val seasons = listOf(card("S15 E2"), card("Bonus"), card("S16 E46"), card("S15 E1"), card("S16 E45")).groupBySeason()

        assertEquals(listOf("Saison 16", "Saison 15", "Épisodes"), seasons.map { it.first })
        // Each in the order given.
        assertEquals(listOf("S16 E46", "S16 E45"), seasons[0].second.map { it.title })
        assertEquals(listOf("S15 E2", "S15 E1"), seasons[1].second.map { it.title })
    }
}
