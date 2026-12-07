// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.data.fubo

import com.squareup.moshi.Moshi
import it.allard.etincelle.core.model.ContentCard
import it.allard.etincelle.core.model.EpisodeButton
import it.allard.etincelle.core.model.groupBySeason
import it.allard.etincelle.core.model.subline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What heads a series page and how its episodes are listed (shape captured on the live backend). */
class SeriesPageTest {
    private val adapter = Moshi.Builder().build().adapter(PageResponse::class.java)

    private fun detail(subtitle: String, ctas: String) = adapter.fromJson(
        """{"content":{"metadata":{"id":"id-metadata-100001564","title":{"text":"Très très bon"},
          "subtitle":{"text":"$subtitle"},"ctas":[$ctas]},
          "sections":[{"component_type":"about","components":[{"about_fields":[
            {"label":{"text":"Genre"},"value":{"text":"Gastronomie"}}]}]}]}}""",
    )!!.toProgramDetail(null, "100001564", false)

    private val record =
        """{"id":"id-pdp-action-item-group","action_items":[{"text":{"text":"Enregistrer la série"}}]}"""

    private fun button(id: String, url: String) =
        """{"type":"button","id":"$id","text":{"text":"Reprendre S16 E46"},"style":"branded",
          "actions":{"on_click":[{"type":"navigation","template":"program-details-single",
            "endpoint":{"method":"GET","url":"$url"}}]}}"""

    @Test
    fun theNewestSeasonComesFirstAndEpisodesOfNoSeasonLast() {
        fun card(title: String) = ContentCard(title, title, null, false, null, null, null, null)
        val seasons = listOf(card("S15 E2"), card("Bonus"), card("S16 E46"), card("S15 E1"), card("S16 E45")).groupBySeason()

        assertEquals(listOf("Saison 16", "Saison 15", "Épisodes"), seasons.map { it.first })
        // Each in the order given.
        assertEquals(listOf("S16 E46", "S16 E45"), seasons[0].second.map { it.title })
        assertEquals(listOf("S15 E2", "S15 E1"), seasons[1].second.map { it.title })
    }

    @Test
    fun aSeriesPageNamesItsGenreOnce() {
        // It is already in the line under the title.
        assertEquals("Gastronomie • 5 saisons", detail("Gastronomie • 5 saisons", record).subline)
    }

    @Test
    fun anEpisodePageNamesItsGenreAfterItsSubtitle() {
        assertEquals("S16 E46 • Gastronomie", detail("S16 E46", record).subline)
        // Only a whole part of the line names it.
        assertEquals("Gastronomies du monde • 2 saisons • Gastronomie", detail("Gastronomies du monde • 2 saisons", record).subline)
    }

    @Test
    fun aSeriesPageHasItsOwnButtonToResumeItsEpisode() {
        val page = detail("Gastronomie • 5 saisons", button("id-play-mre-button", "/papi/v1/program-details/program/VOD_735576?trkCp=x") + "," + record)

        assertEquals(EpisodeButton("Reprendre S16 E46", "VOD_735576"), page.episodeButton)
    }

    @Test
    fun aButtonOfAnotherShapeLeavesThePageWhole() {
        val odd = """{"type":"button","id":"id-play-mre-button","text":"Reprendre","actions":[{"endpoint":"x"}]}"""
        val page = detail("Gastronomie • 5 saisons", "$odd,$record")

        assertNull(page.episodeButton)
        assertEquals("Gastronomie • 5 saisons", page.subtitle)
        // Nor does a button whose id is not text.
        val boxed = """{"type":"button","id":{"name":"id-play-mre-button"},"text":"Reprendre","actions":[]}"""
        assertEquals("Gastronomie • 5 saisons", detail("Gastronomie • 5 saisons", "$boxed,$record").subtitle)
    }

    @Test
    fun noButtonWithoutOneThatOpensAnEpisode() {
        assertNull(detail("Gastronomie • 1 épisode", record).episodeButton)
        assertNull(detail("Gastronomie • 1 épisode", button("id-play-mre-button", "/papi/v1/program-details/series/100001564")).episodeButton)
        assertNull(detail("Gastronomie • 1 épisode", button("id-other", "/papi/v1/program-details/program/VOD_1")).episodeButton)
    }
}
