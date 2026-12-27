// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.model

/** DRM requirement for a stream, expressed in player-agnostic terms. */
sealed interface DrmSpec {
    data object None : DrmSpec

    /**
     * Widevine with an HTTP license server. [licenseHeaders] are sent verbatim on the license
     * request (Fubo/DRMtoday puts the auth token in the `x-dt-auth-token` header here).
     */
    data class Widevine(
        val licenseUrl: String,
        val licenseHeaders: Map<String, String> = emptyMap(),
    ) : DrmSpec
}

/** The air-window (epoch ms, UTC) of a live channel's currently-on-screen programme, used to scope
 * the live seek bar to the show. [startMs] is its scheduled start, [endMs] its scheduled end, and
 * [title] the show's name, where known. */
data class ProgramWindow(val startMs: Long, val endMs: Long, val title: String? = null) {
    /** Playback at [atMs] (epoch ms) is in this programme. */
    fun holds(atMs: Long): Boolean = atMs >= startMs - START_SLACK_MS && atMs < endMs

    private companion object {
        // A couple of seconds short of its start still counts as in it: a seek to the programme's
        // beginning may land there.
        const val START_SLACK_MS = 2_000L
    }
}

/** What a phone asks the TV app to play when it controls it: a live channel, a catch-up programme or a
 * recording, each named by its id. */
enum class PlayKind { LIVE, VOD, RECORDING }

/** Everything the player needs to start a stream, mapped from the backend playback response. */
data class PlaybackSource(
    val manifestUrl: String,
    val drm: DrmSpec,
    val isLive: Boolean,
    val title: String? = null,
    /** Live only: the on-screen programme's air-window, so the seek bar can mark the show within the
     * ~4h DVR window. Null when the backend gives no programme times; the bar then spans the window. */
    val programWindow: ProgramWindow? = null,
    /** Non-null for VOD/replay: the key under which to remember the resume position. */
    val resumeKey: String? = null,
    /** Where to start playback (ms); 0 starts at the beginning / live edge. */
    val startPositionMs: Long = 0L,
    /** Asked for from its beginning, which [startPositionMs] at 0 alone does not say: it is also what a
     * programme never watched here has. Another device playing it then leaves its own resume point be. */
    val fromStart: Boolean = false,
    /** Live only: how far behind the live edge (ms) playback should begin instead of at the edge.
     * Carries a manual rewind across a cast hand-off, and starts the current show from its beginning
     * ("depuis le début"). The cast receiver gets it as live_rewind_sec; the phone's own player seeks to
     * the programme start, and the TV app that far back, once the live window is known. 0 = live edge. */
    val liveRewindOffsetMs: Long = 0L,
    /** The originating ids, so a stream can be re-resolved (e.g. when a Cast transfer hits an
     * expired token). At most one is set: [originChannelId] for live, [originVodId] for VOD/replay,
     * [originRecordingAssetId] for a DVR recording. */
    val originChannelId: String? = null,
    val originVodId: String? = null,
    val originRecordingAssetId: String? = null,
    /** The page of the episode a recording was played from, which knows the episode that follows it
     * when the recording itself does not. Null for a recording played by itself, and for anything else. */
    val originPageVodId: String? = null,
    /** Server session keep-alive endpoints to ping while playing (may be null). */
    val heartbeatUrl: String? = null,
    val concurrencyHeartbeatUrl: String? = null,
    /** Server playhead (continue-watching) progress write: POST [progressPayload] to [progressUrl]
     * with its "lastOffset" entry set to the position in seconds. Null for live, which has no resume. */
    val progressUrl: String? = null,
    val progressPayload: Map<String, Any?>? = null,
    /** The episode that follows, offered at the end of this one; null when nothing follows. */
    val upNext: UpNext? = null,
    /** Live only: where the service keeps pictures of what the channel showed; null when it has none. */
    val liveThumbnails: LiveThumbnails? = null,
    /** A recording's channel, as its playback answer gives it; null for anything else. */
    val recordingChannelId: String? = null,
    /** A recording's pictures where its stream has none (see [PictureSheets]); null otherwise. */
    val recordingSheets: PictureSheets? = null,
) {
    /**
     * The pictures to guess this live channel's ad breaks from. None on a channel whose stream marks
     * its breaks, exact as marked, nor on one without adverts: a guess could only add what surrounds
     * them, trailers and short programmes, and run into the show.
     */
    val breakPictures: LiveThumbnails?
        get() = liveThumbnails?.takeIf { isLive && originChannelId !in NO_GUESS_CHANNELS }

    /**
     * The recording to look for ad breaks in. None for anything else, nor for one of a cinema channel,
     * which puts no adverts in its films.
     */
    val breakRecordingId: String?
        get() = originRecordingAssetId?.takeIf { recordingChannelId !in CINEMA_CHANNELS }

    /**
     * The pictures to follow the tail of this live channel's marked breaks in, where its marks miss
     * the channel's own adverts, trailers and sponsors' cards after those the service puts in, and
     * every such tail was checked; null elsewhere. Read only about each mark's end.
     */
    val tailPictures: LiveThumbnails?
        get() = liveThumbnails?.takeIf { isLive && originChannelId in TAIL_CHANNELS }

    /** Whether this live channel puts the blacks between its adverts that give its breaks away. */
    val separatedBreaks: Boolean
        get() = isLive && originChannelId in SEPARATED_CHANNELS

    /**
     * Whether a black between two adverts that the edge between two segments cuts in two is joined
     * across it, live or in a recording, only on the channels where the blacks so joined were looked
     * at on the pictures.
     */
    val edgeJoined: Boolean
        get() = (if (isLive) originChannelId else recordingChannelId) in EDGE_JOINED_CHANNELS

    /**
     * Whether the breaks by the blacks between the adverts are placed by the pictures, only on the
     * channels where every edge so placed was checked: a recording's from where the programme stops
     * to where it comes back, or surely only to the end of its blacks where the logo does not tell
     * that (see PlacedBreaks.counted), a live channel's to two pictures before it comes back, by the
     * channel's logo only (surely no further than an advert's end its blacks tell where [lateLogo],
     * or the channel's screens after it); read by a show's own logo, a live break is not placed, and
     * only the runs of adverts its blacks alone tell are sure, or all of it up to the last where
     * [wholeByBlacks].
     */
    val placedBreaks: Boolean
        get() = if (isLive) separatedBreaks && originChannelId in LIVE_PLACED_CHANNELS else originRecordingAssetId != null && recordingChannelId in PLACED_CHANNELS

    /**
     * Whether the adverts in this recording can have captions, on the channels that caption many of
     * theirs: where its captions are back tells little there of where a break ends.
     */
    val captionedAdverts: Boolean
        get() = originRecordingAssetId != null && recordingChannelId in CAPTIONED_CHANNELS

    /**
     * Whether what this live channel airs again is looked for in and about its breaks by the logo,
     * set against what the channels whose breaks the pictures place ([placedBreaks]) kept of theirs:
     * many of the same adverts air on it, which has no blacks between its own, or too few in
     * some of its breaks to make them breaks by their blacks.
     */
    val airedByLogo: Boolean
        get() = isLive && originChannelId in LOGO_AIRED_CHANNELS

    /**
     * Whether this live channel's programme can be back long before its logo is read, or without
     * it: a break is then skipped unasked only to the end of an advert that its blacks tell (see
     * PlacedBreaks.live), or of the channel's screens after it, cards, jingles, adverts and
     * trailers learnt from its breaks before (see ScreenBank), or of its own trailers after them
     * ([trailerMark]), offered on
     * from there to where its pictures have the programme back,
     * as far as a skip asked for goes, and none by the logo alone is sure.
     */
    val lateLogo: Boolean
        get() = isLive && originChannelId in LATE_LOGO_CHANNELS

    /**
     * Whether a break of this live channel that its pictures do not place is adverts from where
     * its blacks have it begin to the last advert's end they tell, and skipped unasked so, where
     * they tell three adverts in a row in it (see PlacedBreaks.live), not only over those; and on
     * over the channel's own trailers after that advert where [trailerMark].
     */
    val wholeByBlacks: Boolean
        get() = isLive && originChannelId in WHOLE_BY_BLACKS_CHANNELS

    /**
     * Whether this live channel puts a mark of its own on its trailers that its pictures are read
     * for (see TrailerMark): a break ended surely at an advert's end its blacks tell ([lateLogo])
     * then goes on over the trailers that follow it, as far as the last picture with the mark;
     * so does what aired before on it (see PlacedBreaks.airedTrailers).
     */
    val trailerMark: Boolean
        get() = isLive && originChannelId in TRAILER_MARK_CHANNELS
}

// OCS, CINE+ Frisson, Emotion, Family, Festival and Classic: cinema channels, with no adverts in a
// film (none was seen in about four hours of each on 24 December 2026) and no logo over it. The edge
// of its black bars was learnt as one, and a dark scene or the end credits, where that edge is lost,
// passed for a break: Les Saveurs du palais, replayed 194 times that day, had one 178 times, 156 of
// them in the film itself, over up to five minutes of it. Its pictures searched as a recording's give
// them too when the captions do not count, as in a film whose subtitles are in the picture.
private val CINEMA_CHANNELS = setOf("602326", "602327", "602328", "602329", "602330", "602331")

// TF1, TMC, TFX, TF1 Séries Films, LCI, France 2, 3 and 5: their streams mark their breaks.
// France 4, franceinfo and Arte: no advert break was ever seen on them, and what a guess offered
// there was trailers, the weather or a short programme. The cinema channels.
private val NO_GUESS_CHANNELS = CINEMA_CHANNELS + setOf("600046", "600036", "600040", "600067", "600005", "600019", "600049", "600018", "600042", "600136", "600034")

// TF1, TMC, TFX, TF1 Séries Films and LCI: the tails of 38 marked breaks over 1 and 2 December 2026,
// 10 s to 8 minutes long, all ended in the adverts by the channel's logo, by eye. Not France 2, 3 and
// 5, which show their number after a break, sometimes for minutes, before the logo that was learnt.
private val TAIL_CHANNELS = setOf("600046", "600036", "600040", "600067", "600005")

// M6, Gulli, Canal J, TIJI, Paris Première, Automoto, Toute l'Histoire and AB 1: 0.48 s of black
// between two adverts, every break of two samples of each found by them and skipped within the
// adverts in November 2026. Not W9 or 6ter, whose breaks have none.
private val SEPARATED_CHANNELS = setOf("600045", "600058", "600137", "600138", "600021", "600027", "600052", "600006")

// M6, Gulli and Paris Première: a black that a segment's edge cuts is joined across it, as every
// break edge it moved on their pictures in December 2026, 138 of them, was in the adverts or the
// channel's cards. AB 1, Automoto and Toute l'Histoire: so were the 73 blacks joined over 26 hours of
// each on 22 and 23 December, every one at an advert's edge, and the 25 breaks they changed, 9 of them
// found by them alone; 540 and 1080 lines, read over four hours of each, found one more, alone.
// Such a black's own key frame was 190 bytes at most at 270 lines there, once 324, under the limit of
// 400. Not Canal J or TIJI: 7 such blacks in that time, which changed no break.
private val EDGE_JOINED_CHANNELS = setOf("600045", "600058", "600021", "600006", "600027", "600052")

// Paris Première, M6 and T18: every break of their recordings in November 2026 placed by the pictures
// was right, by eye, on the cards before and after the adverts. Not TFX, whose programme comes back
// without its logo for 12 to 20 s, nor the channels with too few recordings to tell.
private val PLACED_CHANNELS = setOf("600021", "600045", "602425")

// TF1, TMC, TFX and TF1 Séries Films: one break in twelve there has captions back, over adverts, a minute
// and a half or more before its end (first week of December 2026).
private val CAPTIONED_CHANNELS = setOf("600046", "600036", "600040", "600067")

// Live, Paris Première, M6, Gulli, Canal J, TIJI, AB 1 and Automoto: every break of theirs the
// pictures placed landed before the programme, by eye: over a morning on 1 December 2026 (6 and 5 on
// the first two, 51 on the next four), and the 68 of Automoto from 1 to 3 December, 8 to 30 s before
// it. Not Toute l'Histoire, whose documentaries can open with the logo hidden for 20 s or more under
// an animation or their credits (one of 27 placed from 1 to 3 December landed 8 s into the opening).
private val LIVE_PLACED_CHANNELS = setOf("600021", "600045", "600058", "600137", "600138", "600006", "600027")

// Gulli: its logo is not read over a cartoon's bright opening. Of the 32 breaks its pictures placed
// on 9 and 10 December 2026 that were looked at, two landed 32 and 8 s into one, the logo reading
// under half of its usual there for 40 and 20 s, on all but one picture of each, as over the
// adverts before it. M6: its weather forecast airs without the logo, which is back with the news
// five minutes later. On 10 December 2026 the break before it, placed by the pictures, landed 13 s
// into the forecast, 70 s after its last advert's black, a label of the forecast's taken for the
// logo; the evenings of 8 and 9 December read again, 20 s into it and further.
private val LATE_LOGO_CHANNELS = setOf("600058", "600045")

// M6, whose own logo is lost over a bright set, a show's being learnt instead: 37 of its 88
// breaks from 8 to 11 December 2026 were not placed so. In the 99 of 1 to 11 December, what lay
// between the runs of adverts their blacks told, from the second black to the last advert's, was
// adverts and the channel's jingles on the pictures, once 48 s of its trailers, never the
// programme; and of the 181 its logo placed those days, taken so with the logo left aside, none
// began before its adverts and one ended on the black before the programme's first picture.
private val WHOLE_BY_BLACKS_CHANNELS = setOf("600045")

// M6: what follows the last advert its blacks end, 84 s by the median over its 88 breaks of 8 to
// 11 December 2026, is more adverts, its card, its trailers and sponsors' cards. Its own trailers
// carry its mark: in 38 of those breaks a run of pictures with it began within a minute of that
// advert's end, and ended 19 s or more before the programme, 22 % of that time; the trailers
// that follow its weather forecast and the short programmes its sponsors pay for came 92 s or
// more after such a run.
private val TRAILER_MARK_CHANNELS = setOf("600045")

// W9 and 6ter: over a day of December 2026 set against the adverts of the channels above, 36 to 77 %
// of their break time aired before, 59 to 77 % in the afternoon and evening. CSTAR and L'Equipe: on an
// evening of December 2026 set against three days of them, 52 and 46 %. In their programmes, nothing
// longer than 9 s that the frame sizes did not rule out (see AiredBefore.LEVEL). Not RMC Story, 12 %
// and nothing in its programme the same evening: its stream's shape marks its breaks already.
// Paris Première, M6 and Gulli, whose blacks make no break of some of theirs: over 49 hours of each
// from 9 to 11 December 2026, 10, 13 and 8 advert breaks by the logo, 43, 54 and 37 minutes, that
// nothing was looked for in; 37, 29 and 56 % of their time aired before by what the channel
// alone had kept, and nothing in a programme, what was told outside a break being adverts and the
// channel's trailers. T18, without blacks live: over 45 hours those days, 50 advert breaks by
// the logo, 188 minutes; 13 to 20 % of their time aired before by what those three channels had
// kept, in 38 to 47 of them, which a sure guess is then skipped from, and nothing in a programme.
private val LOGO_AIRED_CHANNELS = setOf("600051", "600044", "600038", "600056", "600021", "600045", "600058", "602425")

/**
 * The service's sheets of pictures of a recording, one every [intervalMs], for one whose stream has
 * none: picture i, counted from the first of the first sheet, is at i times [intervalMs] from the
 * start of its video, which comes before what the recording keeps of it by the manifest's
 * presentationTimeOffset. Pictures [first] to [last] are the recording's own; each sheet, at one of
 * [urls] in order, is a single row of [across].
 */
data class PictureSheets(val intervalMs: Long, val first: Int, val last: Int, val across: Int, val urls: List<String>)

/**
 * The service's pictures of a live channel: one every [intervalSec], kept for as long as the channel
 * can be rewound, each at [baseUrl] followed by its time in seconds since 1970.
 */
data class LiveThumbnails(val baseUrl: String, val intervalSec: Int)

/**
 * This episode with the one that follows it. A resume point past the slate means the episode was
 * watched to its credits, so it starts over rather than going straight on to the next one.
 */
fun PlaybackSource.withUpNext(next: UpNext?): PlaybackSource = copy(
    upNext = next,
    // A resume point at the slate, or so little before it that the credits are as good as reached,
    // starts afresh: the service's last word on an episode left from its slate on a cast can be ten
    // seconds before it, the receiver telling it where it is only every ten.
    startPositionMs = if (next != null && startPositionMs >= next.atSec * 1000 - UP_NEXT_LEAD_MS) 0L else startPositionMs,
)

private const val UP_NEXT_LEAD_MS = 15_000L

/**
 * The resume point kept for a programme watched to its end on this device: it starts over next time,
 * whatever point the service keeps, as one a cast's receiver stopped updating once its token ran out,
 * or a newer one of another device: the mark carries no time.
 */
const val WATCHED_TO_END = -1L

/**
 * The next episode, as the backend's "up next" slate offers it: shown once playback reaches [atSec]
 * (from the start of the content), counting down [showSec] seconds before [nextVodId] plays.
 */
data class UpNext(
    val atSec: Long,
    val showSec: Long,
    val title: String?,
    val subtitle: String?,
    /** The countdown line, with %s standing for the seconds left (e.g. "Commence dans %s"). */
    val countdown: String,
    val playLabel: String,
    val creditsLabel: String,
    val nextVodId: String,
) {
    /**
     * Seconds left before the next episode starts at [positionMs], or null while the slate is not due.
     * The countdown follows the position, so a pause holds it and a seek back before [atSec] cancels it.
     * It also ends a little before the content does (the official app keeps 2.5 s), so the next episode
     * is chosen before playback stops.
     */
    fun secondsLeft(positionMs: Long, durationMs: Long): Long? {
        val at = atSec * 1000
        if (positionMs < at) return null
        var deadline = at + showSec * 1000
        if (durationMs > 0) deadline = minOf(deadline, durationMs - END_MARGIN_MS).coerceAtLeast(at)
        return ((deadline - positionMs + 999) / 1000).coerceAtLeast(0)
    }

    private companion object {
        const val END_MARGIN_MS = 2_500L
    }
}

/**
 * [other] is the same programme, whatever stream each was resolved to: one asked for again after an
 * error still is. Never true of a source that does not say what it is.
 */
fun PlaybackSource.isSameProgramme(other: PlaybackSource): Boolean {
    if (originChannelId == null && originVodId == null && originRecordingAssetId == null) return false
    return originChannelId == other.originChannelId &&
        originVodId == other.originVodId &&
        originRecordingAssetId == other.originRecordingAssetId
}
