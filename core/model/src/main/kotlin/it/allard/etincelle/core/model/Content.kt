// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.model

/** A loaded page: a title plus its rails (carousels). */
data class ContentPage(
    val title: String?,
    val rails: List<ContentRail>,
    /** A "see all" page: render its cards as a full-screen scrollable grid, not rails of carousels. */
    val isGrid: Boolean = false,
    /** The papi url this page was fetched from, so it can be reloaded (pull to refresh); null for roots. */
    val reloadUrl: String? = null,
)

/** A horizontal carousel ("rail") on a page. */
data class ContentRail(
    val id: String,
    val title: String?,
    val cards: List<ContentCard>,
    /** A "see all" page to open from the rail header (the carousel's aux button), if any. */
    val seeAllUrl: String? = null,
)

/**
 * Groups episode cards by season (parsed from their "Sx Ey ..." title), the newest season first, as
 * the official app opens a series on it, those of no season last; each in the order given.
 */
fun List<ContentCard>.groupBySeason(): List<Pair<String, List<ContentCard>>> {
    val regex = Regex("""^S(\d+)""")
    return groupBy { card -> card.title?.let { regex.find(it)?.groupValues?.get(1)?.toIntOrNull() } }
        .toList()
        .sortedByDescending { it.first ?: Int.MIN_VALUE }
        .map { (n, eps) -> (if (n != null) "Saison $n" else "Épisodes") to eps }
}

/**
 * The line under a detail's title: its subtitle and its genre, the genre once where the subtitle
 * already names it as one of its parts ("Gastronomie • 5 saisons" on a series page).
 */
val ProgramDetail.subline: String
    get() = listOfNotNull(subtitle, genre?.takeUnless { g -> subtitle?.split('•')?.any { it.trim() == g } == true }).joinToString(" • ")

/** The name of a series' airings to come among what its page lists (see [ProgramDetail.listed]). */
const val UPCOMING = "À venir"

/**
 * What a detail page lists, one group at a time: its episodes by season (see [groupBySeason]), then,
 * when it has some, its airings to come, as [UPCOMING].
 */
fun ProgramDetail.listed(): List<Pair<String, List<ContentCard>>> =
    episodes.groupBySeason() + if (upcoming.isEmpty()) emptyList() else listOf(UPCOMING to upcoming)

/** A content rail (one whose cards lead somewhere) can be opened as a full grid from its header. */
fun ContentRail.expandable(): Boolean = seeAllUrl != null || cards.any {
    it.vodId != null || it.seriesId != null || it.channelId != null ||
        it.liveChannelId != null || it.recordingAssetId != null
}

/**
 * A single card in a rail. Tap behaviour, in priority order:
 * - [recordingAssetId] non-null -> opens the show's detail ([seriesId]) or the programme detail
 *   ([vodId]) to pick an episode, or plays the recording directly when neither is set.
 * - [channelId] non-null -> opens that live channel's detail page.
 * - [vodId] non-null     -> opens that VOD/program detail page.
 * - [seriesId] non-null  -> opens that series detail page.
 * - else [actionUrl]     -> navigates to that page (sub-page or detail).
 */
data class ContentCard(
    val id: String,
    val title: String?,
    val imageUrl: String?,
    val isLocked: Boolean,
    val channelId: String?,
    val vodId: String?,
    val seriesId: String?,
    val actionUrl: String?,
    val recordingAssetId: String? = null,
    /** A live card's raw channel id ("channel_id"), used to look up its channel name. */
    val liveChannelId: String? = null,
    /** A secondary label under the title, e.g. the channel name on a live card. */
    val subtitle: String? = null,
    /** The tile's shape, as the backend lays out the card's row. */
    val shape: CardShape = CardShape.WIDE,
    /** The tag the backend puts on the image ("REC" on a recording, "DIRECT" on a live show). */
    val tag: CardTag? = null,
    /** The logo of the channel offering this card, drawn small over its image. */
    val channelLogoUrl: String? = null,
    /** A channel card's favourite toggle (add or remove, as the backend offers it), or null. */
    val favorite: RecordAction? = null,
    /** The channel is one of the user's favourites. */
    val isFavorite: Boolean = false,
    /** The line under the title, in the backend's words: the episode ("S16 E6 Agde"), the length and
     * year ("52m • 2026"), a show's recorded episodes ("14 épisodes"), or on an episode row when it
     * aired or was recorded and how long it is ("07 juin à 13h25 • 32m", "Enregistré: 30 sept."). */
    val caption: String? = null,
    /** How far its programme is, drawn under the picture; null when the backend gives none. */
    val progress: CardProgress? = null,
    /** When its programme starts (ms since 1970), on a guide card of one not begun yet. */
    val startsAtMs: Long? = null,
)

/** A card's tag: its [label] and the small icon drawn before it. */
data class CardTag(val label: String, val iconUrl: String?)

/**
 * How far a card's programme is, as the official app draws it along the bottom of the picture: a live
 * one, airing from [startMs] to [endMs] (ms since 1970), as far as the clock; one watched before, at
 * [percent]. [color] and [track] are the backend's colours (ARGB), null for the app's own.
 */
data class CardProgress(
    val startMs: Long? = null,
    val endMs: Long? = null,
    val percent: Int? = null,
    val color: Long? = null,
    val track: Long? = null,
) {
    /** Whether it moves with the clock. */
    val live: Boolean get() = startMs != null && endMs != null && endMs > startMs

    /** The part of the bar filled at [nowMs], from 0 to 1. */
    fun filledAt(nowMs: Long): Float = if (live && startMs != null && endMs != null) {
        ((nowMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
    } else {
        ((percent ?: 0) / 100f).coerceIn(0f, 1f)
    }
}

/**
 * The shape of a card's tile, from its row's layout on the backend: programme artwork is either
 * landscape or a portrait poster, and channel and app logos sit on squares. [ratio] is width over
 * height, as the official app draws each shape.
 */
enum class CardShape(val ratio: Float) {
    WIDE(16f / 9f),
    POSTER(3f / 4f),
    POSTER_THIN(2f / 3f),
    SQUARE(1f),
    /** A row of a list (a show's recorded episodes): a 16:9 thumbnail with its text beside it. */
    ROW(16f / 9f),
}

/** A favourite channel, in the user's order. */
data class FavoriteChannel(val id: String, val name: String, val logoUrl: String?)

/** The favourite channels in their current order, and the backend action that saves a new one. */
data class FavoriteOrder(
    val title: String,
    val subtitle: String?,
    val channels: List<FavoriteChannel>,
    val save: RecordAction,
)

/**
 * A DVR recording the user can play back, shown by [card] as its show's folder of recordings lists it:
 * [title] is the episode, [subtitle] the day it was recorded, with its picture. [assetId] is the dvr
 * asset passed to playback. [programId]/[seriesId] let a detail page keep only the recordings of its
 * show.
 */
data class Recording(
    val assetId: String,
    val card: ContentCard,
    val programId: String?,
    val seriesId: String?,
) {
    val title: String? get() = card.title
    val subtitle: String? get() = card.caption
    val imageUrl: String? get() = card.imageUrl
}

/**
 * A record action the backend offers on a detail page (e.g. "Enregistrer l'épisode" or "Enregistrer
 * la série"). Server-driven: [label] is the backend's own localized button text and [url]/[payload]
 * are the api_call it attached to the action, replayed verbatim to schedule the recording. The backend
 * delivers these as either a direct action-item or the items of a "record options" dropdown.
 */
data class RecordAction(
    val label: String,
    val url: String,
    val payload: Map<String, Any?>,
)

/**
 * The button a series page offers to watch its episode of the moment, as the official app does: [label]
 * in the backend's words ("Reprendre S16 E13" where it was left, "Commencez à regarder S16 E46"
 * otherwise), [vodId] that episode's own page, played from where it was left.
 */
data class EpisodeButton(val label: String, val vodId: String)

/**
 * What the lists of a detail page are asked for by: the series its show belongs to, the programme it
 * is, whose recordings it lists, and the channel it is on air on, each null when it has none.
 */
data class ListsOf(val seriesId: String?, val programId: String?, val channelId: String?)

/** What a detail page lists under its header (see the lists of [ProgramDetail]). */
data class DetailLists(val episodes: List<ContentCard>, val recordings: List<Recording>, val sections: List<ContentRail>)

/**
 * A show's detail page (Molotov-4.x style): the program metadata plus how to watch it. Shown when a
 * show card is tapped, instead of playing immediately. The play target is carried in
 * [channelId]/[vodId] (whichever the tapped card had), so watching reuses the normal resolve path.
 *
 * [isLive] marks a live-channel detail: the watch button reads "Regarder en direct" and plays via
 * [channelId] rather than [vodId]. [recordActions] are the record options the backend exposes (record
 * the episode and/or the whole series); empty hides the record button.
 */
data class ProgramDetail(
    val title: String?,
    val subtitle: String?,
    val synopsis: String?,
    val posterUrl: String?,
    val genre: String?,
    val year: String?,
    val classification: String?,
    val credits: String?,
    val tags: List<String>,
    val channelId: String?,
    val vodId: String?,
    val isLive: Boolean,
    val recordActions: List<RecordAction> = emptyList(),
    /** This program's id ("{digits}_{digits}"), used to match its DVR recordings; null on series/channel. */
    val programId: String? = null,
    /**
     * DVR recordings of this very show, shown as a "Vos enregistrements" section; none on a series
     * page, whose recordings are among its [episodes], each carrying its recordingAssetId.
     */
    val recordings: List<Recording> = emptyList(),
    /**
     * Catch-up episodes from the series' "Regarder maintenant" tab, and on a series page its recordings
     * among them (those with a recordingAssetId, played from the DVR); empty when there are none.
     */
    val episodes: List<ContentCard> = emptyList(),
    /**
     * The airings to come of a series, from its "À venir" tab, in the service's order: each opens its
     * own page, where it can be recorded. Empty on another page, or when the series has none.
     */
    val upcoming: List<ContentCard> = emptyList(),
    /** A series page (vodId is the series id, not a playable asset), so it has no direct "Regarder". */
    val isSeries: Boolean = false,
    /** Set when the programme is not yet aired: the backend's own localized reason (e.g. "… en direct
     * dans 4 jours."). Non-null means it is not playable, so no "Regarder" is offered. */
    val upcomingMessage: String? = null,
    /** The channel's own logo, shown as the header when a channel detail has no programme poster (a FAST
     * channel with no "now playing" metadata would otherwise render bare). */
    val channelLogoUrl: String? = null,
    /** A channel's catalogue carousels (replays, most-viewed, live & upcoming), shown below the live
     * header so a channel detail offers more than just "Regarder en direct". Empty for non-channels. */
    val sections: List<ContentRail> = emptyList(),
    /** The episode that follows this one, played at its end (see [UpNext]). */
    val upNext: UpNext? = null,
    /** The line above the title, in the backend's words: when it aired ("Diffusé: 12 févr.") or how long
     * it stays ("Expire dans 6j"). */
    val timeLabel: String? = null,
    /** Set when the page plays a recording (its player asks for the DVR stream): Regarder plays this
     * DVR asset, as its catch-up stream does not exist. */
    val recordingAssetId: String? = null,
    /** A series page's own button to watch its episode of the moment; null elsewhere or without one. */
    val episodeButton: EpisodeButton? = null,
    /** What the lists of the page, still to come, are asked for by; null once it has them, or has none. */
    val listsOf: ListsOf? = null,
) {
    /** This page with its [lists], those of its [listsOf]. */
    fun with(lists: DetailLists): ProgramDetail = copy(
        recordings = lists.recordings,
        episodes = lists.episodes,
        sections = lists.sections,
        // When the show has no real poster, fall back to a recording's own image (a real thumbnail).
        posterUrl = posterUrl ?: lists.recordings.firstOrNull()?.imageUrl,
        listsOf = null,
    )

    /**
     * The on-demand copy of the programme now on air, when the series it belongs to offers one: the
     * episode of [episodes] that goes by the same name as the programme, which is its episode ("S26 E16
     * Dans le coma") or, for a programme that is no episode, its title. An airing in that list (an id in
     * "LIVE_") is no copy: it is the programme on air itself, listed first. Null off a live page.
     */
    val replay: ContentCard?
        get() {
            if (!isLive) return null
            val name = subtitle?.takeIf { it.isNotBlank() } ?: title ?: return null
            return episodes.firstOrNull { it.vodId?.startsWith("LIVE_") == false && it.title == name }
        }
}

/** A programme for the Android TV home screen: the app's recommendations row, or Continue watching. */
data class HomeProgram(
    val assetId: String,
    val title: String,
    val episodeTitle: String?,
    val subtitle: String?,
    val description: String?,
    val imageUrl: String?,
    val posterUrl: String?,
    val kind: Kind,
    val durationSec: Long?,
    /** Where the user stopped watching, in seconds; null when not started. */
    val positionSec: Long?,
    val watchedAtMs: Long?,
    /** A live airing's start and end; null for a replay or VOD. */
    val liveStartMs: Long?,
    val liveEndMs: Long?,
) {
    enum class Kind { MOVIE, EPISODE, OTHER }
}

/** A channel for the system's TV guide (Google TV live tab), with its programmes to come. */
data class LiveChannel(val id: String, val name: String, val logoUrl: String?, val programs: List<LiveProgram>)

data class LiveProgram(
    val id: String,
    val title: String,
    val episodeTitle: String?,
    val description: String?,
    val imageUrl: String?,
    val startMs: Long,
    val endMs: Long,
)
