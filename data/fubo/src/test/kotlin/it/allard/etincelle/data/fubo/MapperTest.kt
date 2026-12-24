// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.data.fubo

import it.allard.etincelle.core.model.CardShape
import it.allard.etincelle.core.model.DrmSpec
import it.allard.etincelle.core.model.LiveThumbnails
import it.allard.etincelle.core.model.PictureSheets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapperTest {

    @Test
    fun `drm_v2 maps to widevine with license url and headers`() {
        val response = PlaybackResponse(
            stream = StreamDto("https://cdn/manifest.mpd", "dash", drmProtected = true, live = true),
            drmV2 = DrmV2Dto("widevine", LicenseDto("https://lic", mapOf("x-dt-auth-token" to "tok"))),
            drm = null, heartbeat = null, concurrency = null, playhead = null, type = "live", program = ProgramDto("Title"),
        )
        val source = response.toPlaybackSource()
        assertEquals("https://cdn/manifest.mpd", source.manifestUrl)
        assertTrue(source.isLive)
        val drm = source.drm as DrmSpec.Widevine
        assertEquals("https://lic", drm.licenseUrl)
        assertEquals("tok", drm.licenseHeaders["x-dt-auth-token"])
    }

    private fun liveSource(thumbnails: Any?, type: String = "live") = PlaybackResponse(
        stream = StreamDto("https://cdn/manifest.mpd", "dash", drmProtected = false, live = true),
        drmV2 = null, drm = null, heartbeat = null, concurrency = null, playhead = null, type = type, program = null,
        thumbnails = thumbnails,
    ).toPlaybackSource()

    private fun live(thumbnails: Any?, type: String = "live") = liveSource(thumbnails, type).liveThumbnails

    @Test
    fun `breaks are guessed from the pictures only where the stream marks none`() {
        val source = liveSource(mapOf("type" to "timestamp", "base_url" to "https://thumbs.example/thumbnail/m6/", "interval" to 4.0))
        // M6 marks nothing; TF1 and France 2 mark their breaks; Arte has none.
        assertEquals(source.liveThumbnails, source.copy(originChannelId = "600045").breakPictures)
        assertNull(source.copy(originChannelId = "600046").breakPictures)
        assertNull(source.copy(originChannelId = "600019").breakPictures)
        assertNull(source.copy(originChannelId = "600034").breakPictures)
        // Nor on OCS and the CINE+ channels, whose films have no adverts, and no logo to tell them by.
        for (id in listOf("602326", "602327", "602328", "602329", "602330", "602331")) assertNull(id, source.copy(originChannelId = id).breakPictures)
        // A channel not known by its id is guessed, as before.
        assertEquals(source.liveThumbnails, source.breakPictures)
    }

    @Test
    fun `a live channel's pictures are taken from the answer, whatever else it holds there`() {
        // As the JSON comes out of the parser: numbers are doubles.
        val asServed = mapOf("type" to "timestamp", "base_url" to "https://thumbs.example/thumbnail/m6/", "interval" to 4.0)
        assertEquals(LiveThumbnails("https://thumbs.example/thumbnail/m6/", 4), live(asServed))
        // Not for a recording, nor over plain http, nor of another kind or shape.
        assertNull(live(asServed, type = "dvr"))
        assertNull(live(asServed + ("base_url" to "http://thumbs.example/thumbnail/m6/")))
        assertNull(live(asServed + ("type" to "sprite")))
        assertNull(live(asServed + ("interval" to 2.5)))
        assertNull(live(asServed - "interval"))
        assertNull(live("https://thumbs.example/"))
        assertNull(live(listOf(asServed)))
        assertNull(live(null))
    }

    private fun recording(thumbnails: Any?, channel: Any? = null, type: String = "dvr") = PlaybackResponse(
        stream = StreamDto("https://cdn/dvr.mpd", "dash", drmProtected = false, live = false),
        drmV2 = null, drm = null, heartbeat = null, concurrency = null, playhead = null, type = type, program = null,
        thumbnails = thumbnails, channel = channel,
    ).toPlaybackSource()

    @Test
    fun `a recording's sheets of pictures and channel are taken from its answer`() {
        // As served for an older Très très bon in November 2026, numbers as the parser gives them.
        val sheet = mapOf("url" to "https://img.example/s0.jpg", "column_count" to 25.0, "row_count" to 1.0, "width" to 12000.0, "height" to 270.0)
        val asServed = mapOf("type" to "spritesheet", "interval" to 9.4, "start_index" to 32.0, "end_index" to 366.0, "sprite_sheets" to listOf(sheet, sheet + ("url" to "https://img.example/s1.jpg")))
        val source = recording(asServed, mapOf("id" to "600021", "displayName" to "Paris Première"))
        assertEquals(PictureSheets(9_400L, 32, 366, 25, listOf("https://img.example/s0.jpg", "https://img.example/s1.jpg")), source.recordingSheets)
        assertEquals("600021", source.recordingChannelId)
        assertNull(source.liveThumbnails)
        // Its breaks are placed by its pictures on Paris Première, M6 and T18 only, once it is played
        // as a recording.
        assertTrue(source.copy(originRecordingAssetId = "LIVE_1").placedBreaks)
        assertFalse(source.placedBreaks)
        assertFalse(recording(asServed, mapOf("id" to "600040")).copy(originRecordingAssetId = "LIVE_1").placedBreaks)
        // Breaks are looked for in any recording but those of OCS and the CINE+ channels, and in one
        // whose channel is not known; never in a replay. In TF1's too, whose marks a recording loses.
        assertEquals("LIVE_1", source.copy(originRecordingAssetId = "LIVE_1").breakRecordingId)
        assertEquals("LIVE_1", recording(asServed, mapOf("id" to "600046")).copy(originRecordingAssetId = "LIVE_1").breakRecordingId)
        assertEquals("LIVE_1", recording(asServed).copy(originRecordingAssetId = "LIVE_1").breakRecordingId)
        for (id in listOf("602326", "602327", "602328", "602329", "602330", "602331")) assertNull(id, recording(asServed, mapOf("id" to id)).copy(originRecordingAssetId = "LIVE_1").breakRecordingId)
        assertNull(source.breakRecordingId)
        // Live, on the channels with blacks between their adverts checked live: Paris Première, M6,
        // Gulli, Canal J, TIJI, AB 1 and Automoto; not Toute l'Histoire, nor T18, which has none.
        val live = source.copy(isLive = true, recordingChannelId = null)
        for (id in listOf("600021", "600045", "600058", "600137", "600138", "600006", "600027")) assertTrue(id, live.copy(originChannelId = id).placedBreaks)
        for (id in listOf("600052", "602425")) assertFalse(id, live.copy(originChannelId = id).placedBreaks)
        // What aired before is looked for in the breaks by the logo of the channels measured, live:
        // W9, 6ter, CSTAR, L'Equipe, T18, and Paris Premiere, M6 and Gulli, whose blacks make no
        // break of some of theirs; not RMC Story, whose stream's shape marks its breaks, nor the other
        // channels with blacks (Toute l'Histoire, Canal J) or where the stream marks them (TF1).
        for (id in listOf("600051", "600044", "600038", "600056", "602425", "600021", "600045", "600058")) assertTrue(id, live.copy(originChannelId = id).airedByLogo)
        for (id in listOf("600048", "600052", "600137", "600046")) assertFalse(id, live.copy(originChannelId = id).airedByLogo)
        assertFalse(source.copy(originChannelId = "600051").airedByLogo)
        // The programme can be back before its logo is read, or without it, live: on Gulli and M6;
        // not on Paris Première, nor in a recording of one of them.
        for (id in listOf("600058", "600045")) assertTrue(id, live.copy(originChannelId = id).lateLogo)
        assertFalse(live.copy(originChannelId = "600021").lateLogo)
        assertFalse(source.copy(originChannelId = "600045").lateLogo)
        // A break its pictures do not place is adverts between the runs its blacks tell, live:
        // on M6; not on Gulli, nor in a recording of M6.
        assertTrue(live.copy(originChannelId = "600045").wholeByBlacks)
        assertFalse(live.copy(originChannelId = "600058").wholeByBlacks)
        assertFalse(source.copy(originChannelId = "600045").wholeByBlacks)
        // Its own trailers carry a mark its pictures are read for, live: on M6 only.
        assertTrue(live.copy(originChannelId = "600045").trailerMark)
        assertFalse(live.copy(originChannelId = "600058").trailerMark)
        assertFalse(source.copy(originChannelId = "600045").trailerMark)
        assertEquals("600045", recording(asServed, mapOf("id" to 600045.0)).recordingChannelId)
        // Not for a live channel, nor over plain http, nor of another layout or shape.
        assertNull(recording(asServed, type = "live").recordingSheets)
        assertNull(recording(asServed, mapOf("id" to "600021"), type = "live").recordingChannelId)
        assertNull(recording(asServed + ("sprite_sheets" to listOf(sheet + ("url" to "http://img.example/s0.jpg")))).recordingSheets)
        assertNull(recording(asServed + ("sprite_sheets" to listOf(sheet + ("row_count" to 2.0)))).recordingSheets)
        assertNull(recording(asServed + ("sprite_sheets" to listOf(sheet, sheet + ("column_count" to 20.0)))).recordingSheets)
        assertNull(recording(asServed + ("sprite_sheets" to emptyList<Any>())).recordingSheets)
        assertNull(recording(asServed + ("end_index" to 10.0)).recordingSheets)
        assertNull(recording(asServed - "interval").recordingSheets)
        assertNull(recording(asServed + ("type" to "timestamp")).recordingSheets)
        assertNull(recording("https://img.example/").recordingSheets)
        assertNull(recording(asServed, "600021").recordingChannelId)
    }

    @Test
    fun `a dvr recording is not live even when its manifest reports live`() {
        val response = PlaybackResponse(
            stream = StreamDto("https://cdn/dvr.mpd", "dash", drmProtected = false, live = true),
            drmV2 = null, drm = null, heartbeat = null, concurrency = null, playhead = null, type = "dvr", program = null,
        )
        assertFalse(response.toPlaybackSource().isLive)
    }

    @Test
    fun `unprotected stream maps to no drm`() {
        val response = PlaybackResponse(
            stream = StreamDto("https://cdn/m.mpd", "dash", drmProtected = false, live = false),
            drmV2 = null, drm = null, heartbeat = null, concurrency = null, playhead = null, type = "vod", program = null,
        )
        assertEquals(DrmSpec.None, response.toPlaybackSource().drm)
    }

    @Test
    fun `falls back to v1 drm when drm_v2 absent`() {
        val response = PlaybackResponse(
            stream = StreamDto("https://cdn/m.mpd", "dash", drmProtected = true, live = false),
            drmV2 = null,
            drm = DrmV1Dto("widevine", "https://lic-v1", mapOf("h" to "v"), "token"),
            heartbeat = null, concurrency = null, playhead = null, type = "vod", program = null,
        )
        val drm = response.toPlaybackSource().drm as DrmSpec.Widevine
        assertEquals("https://lic-v1", drm.licenseUrl)
        assertEquals("v", drm.licenseHeaders["h"])
    }

    @Test
    fun `program window parses rfc3339 utc bounds`() {
        val window = AccessRightsV2WindowDto(startTime = "2026-06-23T19:50:00Z", endTime = "2026-06-23T20:15:00Z")
            .toProgramWindow()!!
        assertEquals(1_782_244_200_000L, window.startMs)
        assertEquals(1_782_245_700_000L, window.endMs)
    }

    @Test
    fun `program window prefers the epoch-ms bounds over the string form`() {
        val window = AccessRightsV2WindowDto(
            startTime = "2026-06-23T19:50:00Z", endTime = "2026-06-23T20:15:00Z",
            startTimeMs = 1_000L, endTimeMs = 2_000L,
        ).toProgramWindow()!!
        assertEquals(1_000L, window.startMs)
        assertEquals(2_000L, window.endMs)
    }

    @Test
    fun `program window is null when bounds are missing or not ordered`() {
        assertNull(AccessRightsV2WindowDto().toProgramWindow())
        assertNull(AccessRightsV2WindowDto(startTimeMs = 5_000L, endTimeMs = 5_000L).toProgramWindow())
        assertNull(AccessRightsV2WindowDto(startTime = "not-a-date", endTime = "2026-06-23T20:15:00Z").toProgramWindow())
    }

    @Test
    fun `playhead maps to the progress url and payload`() {
        val response = PlaybackResponse(
            stream = StreamDto("https://cdn/m.mpd", "dash", drmProtected = false, live = false),
            drmV2 = null, drm = null, heartbeat = null, concurrency = null,
            playhead = PlayHeadDto("POST", "https://api-eu.fubo.tv/playhead/v2", mapOf("assetId" to "175982", "lastOffset" to "@")),
            type = "vod", program = null,
        )
        val source = response.toPlaybackSource()
        assertEquals("https://api-eu.fubo.tv/playhead/v2", source.progressUrl)
        assertEquals("175982", source.progressPayload?.get("assetId"))
    }

    @Test
    fun `a playhead on another host is not kept`() {
        val response = PlaybackResponse(
            stream = StreamDto("https://cdn/m.mpd", "dash", drmProtected = false, live = false),
            drmV2 = null, drm = null, heartbeat = null, concurrency = null,
            playhead = PlayHeadDto("POST", "https://fubo.tv.example.net/playhead/v2", mapOf("assetId" to "175982")),
            type = "vod", program = null,
        )
        assertNull(response.toPlaybackSource().progressUrl)
    }

    @Test
    fun `a channel card parses its channel id`() {
        val card = page(
            componentType = "square",
            title = "France 2",
            locked = false,
            actionUrl = "https://api-eu.fubo.tv/papi/v1/program-details/channel/600019",
        ).toRails()[0].cards[0]
        assertEquals("600019", card.channelId)
        assertNull(card.vodId)
        assertEquals("France 2", card.title)
        assertFalse(card.isLocked)
    }

    @Test
    fun `a card takes its tile shape from its row`() {
        val url = "https://api-eu.fubo.tv/papi/v1/program-details/program/VOD_1"
        fun shape(type: String) = page(componentType = type, title = "X", locked = false, actionUrl = url).toRails()[0].cards[0].shape
        assertEquals(CardShape.SQUARE, shape("square"))
        assertEquals(CardShape.POSTER, shape("card-poster"))
        assertEquals(CardShape.POSTER_THIN, shape("card-poster-thin"))
        assertEquals(CardShape.WIDE, shape("card-wide"))
        assertEquals(CardShape.ROW, shape("list-item-wide"))
    }

    @Test
    fun `a channels-grid card parses its channel-details id`() {
        val card = page(
            componentType = "square",
            title = "KITCHEN MANIA",
            locked = false,
            actionUrl = "https://api-eu.fubo.tv/papi/v1/channel-details/700123",
        ).toRails()[0].cards[0]
        assertEquals("700123", card.channelId)
    }

    @Test
    fun `a program card parses its vod id and lock`() {
        val card = page(
            componentType = "card",
            title = "Un film",
            locked = true,
            actionUrl = "https://api-eu.fubo.tv/papi/v1/program-details/program/VOD_42",
        ).toRails()[0].cards[0]
        assertEquals("VOD_42", card.vodId)
        assertNull(card.channelId)
        assertTrue(card.isLocked)
    }

    private fun page(componentType: String, title: String, locked: Boolean, actionUrl: String) = PageResponse(
        title = TextDto("Accueil"),
        content = PageContentDto(
            template = "catalog",
            sections = listOf(
                SectionDto(
                    title = TextDto("Rail"),
                    componentType = componentType,
                    components = listOf(
                        ComponentDto(
                            id = "card-1", type = componentType, title = TextDto(title), heading = null,
                            picture = PictureDto("https://logo"), body = null, image = null, imageCompact = null,
                            isLocked = locked, state = null,
                            actions = ActionsDto(listOf(ActionItemDto(EndpointDto(actionUrl, "GET")))),
                        ),
                    ),
                ),
            ),
        ),
    )
}
