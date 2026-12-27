// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.data.fubo

import com.squareup.moshi.JsonClass
import it.allard.etincelle.core.model.ContentCard
import it.allard.etincelle.core.model.ContentPage
import it.allard.etincelle.core.model.ContentRail
import it.allard.etincelle.core.model.HomeProgram
import it.allard.etincelle.core.model.LiveChannel
import it.allard.etincelle.core.model.LiveProgram
import it.allard.etincelle.core.model.ProgramWindow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// --- /epg live guide ---

@JsonClass(generateAdapter = true)
data class EpgResponse(val response: List<EpgEntryDto>?, val metadata: List<EpgMetadataDto>? = null) {
    /** Where the next page of channels starts, or null on the last page. */
    val nextOffset: Int? get() = metadata?.firstOrNull { it.type == "paginationState" }?.data?.nextOffset
}

@JsonClass(generateAdapter = true)
data class EpgMetadataDto(val type: String?, val data: EpgPaginationDto?)
@JsonClass(generateAdapter = true)
data class EpgPaginationDto(val nextOffset: Int?)

@JsonClass(generateAdapter = true)
data class EpgEntryDto(val data: EpgChannelDataDto?)

@JsonClass(generateAdapter = true)
data class EpgChannelDataDto(
    val channel: EpgChannelDto?,
    val programsWithAssets: List<EpgProgramWithAssetsDto>?,
)

@JsonClass(generateAdapter = true)
data class EpgChannelDto(
    val id: String?,
    val name: String?,
    val displayName: String?,
    val logoOnDarkUrl: String?,
)

@JsonClass(generateAdapter = true)
data class EpgProgramWithAssetsDto(
    val program: EpgProgramDto?,
    val assets: List<EpgAssetDto>?,
)

@JsonClass(generateAdapter = true)
data class EpgProgramDto(
    val title: String?,
    val heading: String?,
    val horizontalImage: String?,
    val subheading: String? = null,
    val verticalImage: String? = null,
    val programId: String? = null,
    val metadata: EpgProgramMetadataDto? = null,
    val shortDescription: String? = null,
    // "movie", "episode", "match"…
    val type: String? = null,
)

@JsonClass(generateAdapter = true)
data class EpgProgramMetadataDto(val seriesId: String?)

@JsonClass(generateAdapter = true)
data class EpgAssetDto(
    val accessRights: EpgAccessRightsDto?,
    val assetId: String? = null,
    val type: String? = null,
    val channel: EpgChannelDto? = null,
    val playbackDurationSec: Long? = null,
    // Where the user stopped watching (continue watching), in seconds.
    val userProperties: EpgUserPropertiesDto? = null,
)

@JsonClass(generateAdapter = true)
data class EpgUserPropertiesDto(val lastOffset: Long?, val lastOffsetTimeStamp: String?)

// The Android TV home feeds (/recommendations/topshelf/v1, /continue-watching/topshelf/v1): the
// same programme-with-assets entries as the guide, one per programme.
@JsonClass(generateAdapter = true)
data class TopshelfResponse(val response: List<TopshelfEntryDto>?)
@JsonClass(generateAdapter = true)
data class TopshelfEntryDto(val type: String?, val data: EpgProgramWithAssetsDto?)

@JsonClass(generateAdapter = true)
data class EpgAccessRightsDto(val startTime: String?, val endTime: String?)

// --- time helpers (SimpleDateFormat is not thread-safe, so build one per call) ---

private const val RFC3339 = "yyyy-MM-dd'T'HH:mm:ss'Z'"

private fun utcFormatter() =
    SimpleDateFormat(RFC3339, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

/** Formats an epoch instant as an RFC3339 UTC timestamp, the format /epg expects. */
internal fun rfc3339Utc(epochMillis: Long): String = utcFormatter().format(Date(epochMillis))

private val FRACTION_OF_SECOND = Regex("\\.\\d+")

// The backend writes "2026-06-13T19:10:00Z". A fraction of a second, or an offset in place of the Z,
// would be as valid a timestamp, and must not read as no time at all: every programme would lose its.
private fun parseRfc3339(rfc3339: String?, parser: SimpleDateFormat = rfc3339Parser()): Date? = rfc3339?.let {
    runCatching { parser.parse(if ('.' in it) it.replace(FRACTION_OF_SECOND, "") else it) }.getOrNull()
}

private fun rfc3339Parser() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)

/**
 * Parses an RFC3339 timestamp to epoch millis, or null if absent/unparseable. The thousands of a feed
 * share one [parser], on the one thread that maps it.
 */
internal fun rfc3339UtcToEpochMillis(rfc3339: String?, parser: SimpleDateFormat = rfc3339Parser()): Long? =
    parseRfc3339(rfc3339, parser)?.time

/**
 * Renders RFC3339 timestamps as device-local "HH:mm", or null when unparseable. One for the thousands
 * of programmes of a guide, on the one thread that maps it.
 */
private class LocalHourMinute {
    private val parser = rfc3339Parser()
    private val format = SimpleDateFormat("HH:mm", Locale.getDefault())

    fun of(rfc3339: String?): String? = parseRfc3339(rfc3339, parser)?.let { format.format(it) }

    /** The same timestamp in ms since 1970, or null. */
    fun millis(rfc3339: String?): Long? = parseRfc3339(rfc3339, parser)?.time
}

// --- mapping to domain ---

/**
 * Maps the /epg guide into a page: one rail per channel, one card per program, the one on air at
 * [nowMs] opening its channel to watch it live, the others their own page.
 */
fun EpgResponse.toGuidePage(nowMs: Long = System.currentTimeMillis()): ContentPage {
    val seen = HashSet<String>()
    val hours = LocalHourMinute()
    val rails = response.orEmpty().mapNotNull { entry ->
        val data = entry.data ?: return@mapNotNull null
        val channel = data.channel ?: return@mapNotNull null
        val channelId = channel.id ?: return@mapNotNull null
        // A repeated channel id would make two rails with the same "guide-<id>" key (a LazyColumn crash).
        if (!seen.add(channelId)) return@mapNotNull null
        val ids = HashSet<String>()
        val cards = data.programsWithAssets.orEmpty()
            .mapIndexedNotNull { index, p -> p.toCard(channelId, channel.logoOnDarkUrl, index, hours, ids, nowMs) }
        if (cards.isEmpty()) null else ContentRail("guide-$channelId", channel.displayName ?: channel.name, cards)
    }
    return ContentPage("Guide", rails)
}

private fun EpgProgramWithAssetsDto.toCard(
    channelId: String,
    channelLogo: String?,
    index: Int,
    hours: LocalHourMinute,
    ids: MutableSet<String>,
    nowMs: Long,
): ContentCard? {
    // The show's name: on an episode the title is the episode's own ("Episode 38").
    val name = program?.heading ?: program?.title ?: return null
    val asset = assets?.firstOrNull()
    val start = asset?.accessRights?.startTime
    val time = hours.of(start)
    // One not on air opens its own page, by its airing (an id in LIVE_), to read what it is or have
    // it recorded: its channel's would show the programme on air instead. The one on air, or one
    // with no airing, opens the channel.
    val from = hours.millis(start)
    val to = hours.millis(asset?.accessRights?.endTime)
    val airing = asset?.assetId?.takeIf { it.isNotBlank() && ((from != null && nowMs < from) || (to != null && nowMs >= to)) }
    return ContentCard(
        // By its start, so that a programme keeps its id as those before it end and leave the guide
        // loaded again; by its place when it has none, or shares it, as no two may have one id.
        id = start?.let { "$channelId@$it" }?.takeIf { ids.add(it) } ?: "$channelId-$index",
        title = if (time != null) "$time · $name" else name,
        imageUrl = program?.horizontalImage ?: channelLogo,
        isLocked = false,
        channelId = if (airing == null) channelId else null,
        vodId = airing,
        seriesId = null,
        actionUrl = null,
        recordingAssetId = null,
        caption = program?.title?.takeIf { it != name },
        // Its page cannot always tell it has not begun: the blocks that fill the guide of a channel with
        // none of its own, as FightBox's, are not airings the backend says are to come.
        startsAtMs = from?.takeIf { airing != null && it > nowMs },
    )
}

/**
 * The air-window of the programme the guide has on [channelId] at [nowMs], or null when it has none.
 * It starts when the programme really did, to the second, where a live stream's own window
 * ([AccessRightsV2Dto]) starts with the planned slot.
 */
internal fun EpgResponse.onAirWindow(channelId: String, nowMs: Long): ProgramWindow? =
    response.orEmpty().firstOrNull { it.data?.channel?.id == channelId }?.data?.programsWithAssets.orEmpty()
        .mapNotNull { on ->
            on.assets?.firstOrNull()?.accessRights
                ?.let { AccessRightsV2WindowDto(it.startTime, it.endTime).toProgramWindow() }
                ?.copy(title = on.program?.heading ?: on.program?.title)
        }
        .firstOrNull { nowMs >= it.startMs && nowMs < it.endMs }

/** The programmes of a home feed, each with its first playable asset. */
fun TopshelfResponse.toHomePrograms(): List<HomeProgram> = rfc3339Parser().let { parser ->
    response.orEmpty().mapNotNull { entry ->
        val program = entry.data?.program ?: return@mapNotNull null
        val asset = entry.data.assets.orEmpty().firstOrNull { !it.assetId.isNullOrBlank() } ?: return@mapNotNull null
        val start = rfc3339UtcToEpochMillis(asset.accessRights?.startTime, parser)
        val end = rfc3339UtcToEpochMillis(asset.accessRights?.endTime, parser)
        HomeProgram(
            assetId = asset.assetId ?: return@mapNotNull null,
            title = program.heading ?: program.title ?: return@mapNotNull null,
            episodeTitle = program.title?.takeIf { program.heading != null && it != program.heading },
            subtitle = program.subheading,
            description = program.shortDescription,
            imageUrl = program.horizontalImage,
            posterUrl = program.verticalImage,
            kind = when (program.type) {
                "movie" -> HomeProgram.Kind.MOVIE
                "episode" -> HomeProgram.Kind.EPISODE
                else -> HomeProgram.Kind.OTHER
            },
            durationSec = asset.playbackDurationSec,
            positionSec = asset.userProperties?.lastOffset?.takeIf { it > 0 },
            watchedAtMs = rfc3339UtcToEpochMillis(asset.userProperties?.lastOffsetTimeStamp, parser),
            // A live airing carries its air times; a replay or VOD carries its availability window.
            liveStartMs = start.takeIf { asset.assetId.startsWith("LIVE_") },
            liveEndMs = end.takeIf { asset.assetId.startsWith("LIVE_") },
        )
    }
}

/** The channels of a device guide feed (/device-integrations/epg), each with its timed programmes. */
fun EpgResponse.toLiveChannels(): List<LiveChannel> = rfc3339Parser().let { parser ->
    response.orEmpty().mapNotNull { entry ->
        val channel = entry.data?.channel ?: return@mapNotNull null
        val programs = entry.data.programsWithAssets.orEmpty().mapNotNull { pwa ->
            val program = pwa.program ?: return@mapNotNull null
            val asset = pwa.assets.orEmpty().firstOrNull() ?: return@mapNotNull null
            val start = rfc3339UtcToEpochMillis(asset.accessRights?.startTime, parser) ?: return@mapNotNull null
            val end = rfc3339UtcToEpochMillis(asset.accessRights?.endTime, parser)?.takeIf { it > start } ?: return@mapNotNull null
            LiveProgram(
                id = asset.assetId ?: program.programId ?: "$start",
                title = program.heading ?: program.title ?: return@mapNotNull null,
                episodeTitle = program.title?.takeIf { program.heading != null && it != program.heading },
                description = program.shortDescription,
                imageUrl = program.horizontalImage,
                startMs = start,
                endMs = end,
            )
        }
        LiveChannel(
            id = channel.id ?: return@mapNotNull null,
            name = channel.displayName ?: channel.name ?: return@mapNotNull null,
            logoUrl = channel.logoOnDarkUrl,
            programs = programs,
        )
    }
}
