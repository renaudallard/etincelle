// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.dash.manifest.DashManifest
import it.allard.etincelle.core.model.PlaybackSource
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * An ad break of a live stream, as positions (ms) in the player's window: from [startMs] to [endMs].
 * The window slides and takes those along, at each reading of the manifest; [id], the time of day
 * the break began (epoch ms), stays. [skippable] when there is somewhere to skip to: it has ended
 * before the live point, and is not on its last second. [guessed] when the stream does not say it
 * is one, as in a recording (see [RecordingBreaks]) or by a live channel's pictures (see
 * [LiveBreaks]): for a button to offer, and to skip unasked when [sure] and the settings allow it,
 * or when they ask for every one (see [SkipAds]). [separated] when found by the blacks between its
 * adverts (see [Separators]): both its ends are then in the adverts, or where its pictures place
 * them (see [PlacedBreaks]), its start sooner where what aired before leads into it (see
 * [AdBreaks.guessedBreak]), and it is sure only once so placed, or over the adverts of one not
 * placed surely that its blacks alone tell (see [SeparatedBreak.sure]), to their end. A
 * skip asked for goes to [askedEndMs], which is [endMs] but where such a break lies in one by the
 * logo that is taken to end later (see [AdBreaks.askedEnd]), where it is such adverts of a break
 * that goes on, or where it is a sure break by the logo with playback in blacks not placed that end
 * later (see [AdBreaks.guessedBreak]), or where it is placed surely only that far and offered
 * further (see [SeparatedBreak.asked]). One a recording comes to (see [AdBreaks.coming]) starts, and
 * has its id, where its skip is offered from. [markedEndMs] is where the stream's mark ends: a marked
 * break's [endMs] lies further on where its pictures show its tail does (see
 * [PlacedBreaks.tail]), which is skipped unasked only where the sure ones, or all, are.
 */
data class AdBreak(
    val startMs: Long,
    val endMs: Long,
    val id: Long,
    val skippable: Boolean,
    val guessed: Boolean = false,
    val sure: Boolean = false,
    val separated: Boolean = false,
    val askedEndMs: Long = endMs,
    val markedEndMs: Long = endMs,
)

/**
 * Finds the ad breaks of the live stream a player plays, from its DASH manifest, so that one being
 * watched behind the live point can be skipped to its end.
 *
 * What a manifest says of its breaks depends on who inserts the ads, as read on the service in
 * November 2026:
 * - The TF1 and France Télévisions channels mark each break with an SCTE-35 event (a "placement
 *   opportunity" or an ad "start", with its length), mostly as a period of its own, on LCI as events
 *   timed inside one long period. These are exact.
 * - The RMC channels and BFMTV mark nothing, but cut the stream into periods at each break, which
 *   then shows as a few minutes, some five seconds of jingle, and a few minutes again. That shape is
 *   taken for a break when the manifest carries no marker at all. A break that airs while the
 *   stream is being watched shows instead as the adverts the service's ad server puts in it, each a
 *   period of its own served by that server: those periods are a break too, exact.
 * - The M6 channels, and every recording, are one unbroken period with no marker, in the manifest or
 *   in the segments. M6 and Gulli give their breaks away all the same, by the size of the frames of
 *   the blacks between two adverts (see [Separators]).
 *
 * A recording is told its breaks from outside, with [recorded]: its stream marks none, and they are
 * guessed from what it carries (see [RecordingBreaks]). So is a live stream, with [guessed], on the
 * channels that mark nothing or too little: the M6 channels' breaks, and those the RMC periods miss;
 * and on M6 and Gulli, with [separated], by the blacks between their adverts.
 * A channel that marks its breaks is told nothing more (see PlaybackSource.breakPictures), but on a
 * few the tail after each, where its pictures show the programme is not back yet at the mark's end
 * (see PlaybackSource.tailPictures), nor do its captions, read with them (see [LiveCaptions]).
 *
 * One instance per player screen: the breaks are worked out again only when the manifest changes.
 */
class AdBreaks {
    private var manifest: Any? = null
    // The breaks it marks, as times of day (ms since 1970), in order.
    private var found: List<LongRange> = emptyList()

    // What each event of the last reading says (see [opens]), by its content: each reading of a live
    // manifest, a few seconds apart, has mostly the same events, which are not decoded again.
    private var said = HashMap<String, Boolean?>()

    /** The breaks of the recording being played, as positions (ms) in it, once they are known. */
    var recorded: List<Guess> = emptyList()

    /**
     * The breaks of the recording being played that the blacks between its adverts give away and that
     * count (see [PlacedBreaks.counted]), by their place in it.
     */
    var recordedSeparated: List<SeparatedBreak> = emptyList()

    /**
     * The breaks of the live channel being played that its pictures give away (see [LiveBreaks]), as
     * times of day (ms since 1970): those the stream does not mark.
     */
    var guessed: List<Guess> = emptyList()

    /**
     * The breaks of the live channel being played that the blacks between its adverts give away
     * (see [Separators]), as times of day (ms since 1970), both ends in the adverts.
     */
    var separated: List<SeparatedBreak> = emptyList()

    /**
     * Where the blacks those were found from end, all that were read (see [Separators]), for the
     * breaks the pictures show besides (see [PlacedBreaks.awaySeparated]) and the advertisers' marks
     * they tell from a piece of the programme (see [PlacedBreaks.live]).
     */
    var separatorEnds: List<Long> = emptyList()

    /**
     * The pictures of the live channel being played, read about the playhead, or about the end of a
     * marked break on a channel whose tails are followed (see [LiveBreaks]), as [PlacedBreaks] takes
     * them; null when none were read.
     */
    internal var livePictures: LogoTrack.Shares? = null

    /**
     * What the live channel being played airs again about the playhead, by the sizes of its frames
     * (see [AiredReader]), as [AiredBefore.runs] gives it and [AiredBefore.same] keeps it: none
     * before any was found.
     */
    internal var aired: List<LongRange> = emptyList()

    /**
     * The caption segments read with those pictures about the end of a marked break (see
     * [LiveCaptions]), as [PlacedBreaks.tail] takes them: none before any were read, which tells no
     * tail.
     */
    internal var liveCaptions: List<CaptionSegment> = emptyList()

    /**
     * Where playback is, in the time of a break's [AdBreak.id]: the time of day on a live stream, the
     * position in a recording; null when not known. [window] as for [current].
     */
    fun timeOf(player: Player, window: Timeline.Window): Long? {
        if (!player.isCurrentMediaItemLive) return player.currentPosition
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return null
        timeline.getWindow(player.currentMediaItemIndex, window)
        val start = window.windowStartTimeMs
        return if (start == C.TIME_UNSET) null else start + player.currentPosition
    }

    /**
     * The break playback is in, whether or not it can be skipped yet, or null. [window] is a
     * caller-owned scratch instance to fill.
     */
    fun current(player: Player, window: Timeline.Window): AdBreak? {
        val at = player.currentPosition
        if (!player.isCurrentMediaItemLive) return recordingBreak(at, recorded, recordedSeparated)
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return null
        timeline.getWindow(player.currentMediaItemIndex, window)
        val start = window.windowStartTimeMs
        if (start == C.TIME_UNSET) return null
        val live = window.defaultPositionMs
        val source = player.currentMediaItem?.localConfiguration?.tag as? PlaybackSource
        val pictures = livePictures
        // What the stream marks is exact, and comes first, with its tail where the pictures read about
        // its end show one (see PlaybackSource.tailPictures), and its captions, read with them, do
        // not have the programme back sooner.
        val tails = pictures?.takeIf { source?.tailPictures != null }
        val captions = liveCaptions
        marked(player)?.let { marks ->
            markedBreak(at, start, live, marks) { end -> tails?.let { PlacedBreaks.tail(end, it.pictures, it.logo.channel, captions) } }?.let { return it }
        }
        return guessedBreak(at, start, live, guessed, standing(source), aired, PlacedBreaks.airedTrailers(aired, pictures?.pictures.orEmpty()))
    }

    /**
     * The break playback comes to in a recording, for a button to offer before it begins (see
     * [SeparatedBreak.offered]), or null: whether or not playback is in a [current] one already.
     */
    fun coming(player: Player): AdBreak? = if (player.isCurrentMediaItemLive) null else comingBreak(player.currentPosition, recordedSeparated)

    /**
     * The breaks by the blacks as the pictures read place them by now (see [liveSeparated]), on
     * [source], the stream played.
     */
    internal fun standing(source: PlaybackSource?): List<SeparatedBreak> {
        val pictures = livePictures
        return liveSeparated(separated, separatorEnds, pictures?.pictures, pictures?.logo?.channel == true, source?.placedBreaks == true, pictures?.logo?.clear == true, source?.lateLogo == true, source?.wholeByBlacks == true)
    }

    /**
     * For each break of [source] its pictures place surely by the channel's logo (see [standing]),
     * its first black and the times of the pictures it is learnt by (see [PlacedBreaks.screens]),
     * once they are known.
     */
    internal fun screensToLearn(source: PlaybackSource?): List<Pair<Long, List<Long>>> {
        val shares = livePictures?.takeIf { it.logo.placing } ?: return emptyList()
        return standing(source).filter { it.placed != null && !it.weak }.mapNotNull { s ->
            PlacedBreaks.screens(s, shares.pictures, PICTURE_EVERY_S * 1000L, separatorEnds)?.let { s.firstMs to it }
        }
    }

    /**
     * The end (ms since 1970) of the break the stream [player] plays marks that playback is in, comes
     * to within [TAIL_AHEAD_MS], or left less than [TAIL_AFTER_MS] ago, for the pictures about it to
     * be read (see followLive); null when there is none. [window] as for [current].
     */
    fun markEnd(player: Player, window: Timeline.Window): Long? {
        val at = timeOf(player, window) ?: return null
        val marks = marked(player) ?: return null
        return marks.lastOrNull { it.first <= at + TAIL_AHEAD_MS }?.last?.takeIf { at < it + TAIL_AFTER_MS }
    }

    // The breaks the manifest of the stream [player] plays marks, as times of day (ms since 1970), in
    // order; null when it gives no time of day.
    private fun marked(player: Player): List<LongRange>? {
        val dash = player.currentManifest as? DashManifest ?: return null
        val zero = dash.availabilityStartTimeMs
        if (zero == C.TIME_UNSET) return null
        if (dash !== manifest) {
            manifest = dash
            val now = HashMap<String, Boolean?>()
            found = breaks(
                stretches(dash) { data ->
                    val key = String(data, Charsets.ISO_8859_1)
                    val opens = if (key in said) said[key] else opens(data)
                    now[key] = opens
                    opens
                },
            ).map { zero + it.first..zero + it.last }
            said = now
        }
        return found
    }

    /**
     * One period of a manifest, as far as its ads go; times in ms from the manifest's time zero.
     * [inserted] when the ad server serves it (see [INSERTED]).
     */
    internal data class Stretch(val startMs: Long, val endMs: Long?, val marks: List<Mark>, val signalled: Boolean, val inserted: Boolean = false)

    /** An SCTE-35 event: where it stands, the length it gives if any, and whether it opens a break. */
    internal data class Mark(val atMs: Long, val durationMs: Long?, val opens: Boolean)

    internal companion object {
        // A break on its last second is left to end by itself, and one that reaches the live point,
        // or nearly, is still being broadcast: there is nowhere to skip to.
        const val LAST_MOMENT_MS = 1_000L

        // A stretch sure within a break that is not is skipped while this much of it is left: a
        // seek costs about as much, and one still being found grows by a few seconds at a time.
        private const val WORTH_MS = 5_000L
        private const val LIVE_MARGIN_MS = 2_000L

        // A guessed break is taken to end this long before the logo is back: channels put their
        // logo up again as much as half a minute after the programme, and skipping to it would cut
        // that much of the show. The last adverts are left in instead.
        private const val GUESS_EARLY_MS = 32_000L

        // A sure one, live, ends less early: on the pictures of every channel that marks nothing,
        // in November 2026, the programme itself was back at most 20 s before the logo after the
        // 210 sure breaks, its titles aside, so 24 s with the pictures 4 s apart.
        private const val SURE_EARLY_MS = 24_000L

        // How long before the first black between its adverts a break begins, at the most: the card
        // that opens it and the first advert, 8 to 45 s on M6 and Gulli in November 2026.
        private const val SEPARATED_LEAD_MS = 45_000L

        // The pictures about a marked break's end are read from this long before playback comes to
        // it, for its tail to be known by then, a learn of the logo included, and for as long after it
        // as a break may last, while playback may be in its tail.
        private const val TAIL_AHEAD_MS = 60_000L
        private const val TAIL_AFTER_MS = BreakGuess.LOGO_MAX_MS

        /**
         * The break of a recording that [at], a position in it, is in, whether or not it can be skipped
         * yet, or null. By [separated], the blacks between its adverts that count (see
         * [PlacedBreaks.counted]), first: both ends are in the adverts, and as on a live stream the
         * break may have begun up to SEPARATED_LEAD_MS before its first black; or, placed by its
         * pictures, from where the programme stops to where it comes back, and sure only so: its blacks
         * can run on into the programme. One placed short of that is offered on from there, as far as
         * a skip asked for in it goes (see [SeparatedBreak.asked]). Then by [guesses], to some seconds
         * before where they end, or to the end of such a break so placed they run into (see [reach]),
         * but not past it; one sure only from the second black of blacks in it, and from there over
         * blacks in it not placed too.
         */
        fun recordingBreak(at: Long, guesses: List<Guess>, separated: List<SeparatedBreak>): AdBreak? {
            val spans = separated.map { s -> s.placed?.let { s.copy(range = it) } ?: s }
            // As far as one is offered, one placed past where it is sure too.
            fun until(s: SeparatedBreak) = s.asked ?: s.range.last
            val placed = spans.filter { it.placed != null }.map { it.range }
            val offered = spans.filter { it.placed != null }.map { it.range.first..until(it) }
            fun capped(guess: Guess, end: Long, by: List<LongRange>) = by.filter { it.first < end && it.last > guess.range.first }.fold(end) { to, s -> minOf(to, s.last) }
            fun endOf(guess: Guess, by: List<LongRange>) = capped(guess, reach(guess.range.last - GUESS_EARLY_MS, by), by)
            // Where a skip asked for in the break by the blacks [s] goes.
            fun asked(s: SeparatedBreak) = if (s.placed != null) until(s) else askedEnd(s, guesses) { endOf(it, offered) } ?: s.range.last
            val guess = guesses.firstOrNull { at >= offeredFrom(it, spans) && at < capped(it, it.range.last - GUESS_EARLY_MS, offered) }
            // Sure by the logo, it is so only from the first advert known in it, as live (see
            // guessedBreak): here the second black of blacks in it, a recording having nothing aired
            // before set against it; from there, skipped to its end, over blacks in it not placed too,
            // a skip asked for in them going as far as in their own.
            val known = guess?.takeIf { it.sure }?.let { g -> spans.map { it.range.first }.filter { it >= offeredFrom(g, spans) }.minOrNull() }
            val sure = known != null && at >= known
            // One placed before one offered on over it.
            val span = spans.firstOrNull { it.placed != null && at in it.range.first until it.range.last } ?: spans.firstOrNull { at in it.range.first until until(it) }
            span?.takeIf { it.placed != null || !sure }?.let { s ->
                val id = if (s.placed != null) s.range.first else s.firstMs - SEPARATED_LEAD_MS
                // From the last moment of where it is sure on, as live, the same break, offered.
                val past = until(s) > s.range.last && at >= s.range.last - LAST_MOMENT_MS
                val to = if (past) until(s) else s.range.last
                return AdBreak(s.range.first, to, id, skippable = at < to - LAST_MOMENT_MS, guessed = true, sure = s.placed != null && !past, separated = true, askedEndMs = asked(s))
            }
            return guess?.let {
                val to = endOf(it, offered)
                val end = if (sure) endOf(it, placed) else to
                AdBreak(offeredFrom(it, spans), end, it.range.first, skippable = at < end - LAST_MOMENT_MS, guessed = true, sure = sure, askedEndMs = span?.let { s -> maxOf(to, asked(s)) } ?: to)
            }
        }

        /**
         * The break of a recording that [at], a position in it, comes to (see [coming]), of
         * [separated]: from where it is offered to where a skip asked for in it goes.
         */
        fun comingBreak(at: Long, separated: List<SeparatedBreak>): AdBreak? = separated.firstNotNullOfOrNull { s ->
            if (s.offered == null || s.placed == null || at !in s.offered until s.placed.first) return@firstNotNullOfOrNull null
            AdBreak(s.offered, s.asked ?: s.placed.last, s.offered, skippable = true, guessed = true, separated = true)
        }

        /**
         * The breaks of a live channel by the blacks between its adverts, [separated], as the
         * [pictures] read about the playhead place them on a channel where they are checked to
         * ([place], see PlaybackSource.placedBreaks): ending just before the programme comes back by
         * the channel's logo ([channel], see [PlacedBreaks.live]), or not placed but with the
         * stretches of adverts its blacks alone tell when the logo is a show's own, or the
         * channel's but seen long only past its blacks, weak when it was
         * learnt weaker than [PlacedBreaks.PLACING_LOGO] ([placing]), those they show hold some of it
         * none; with those the
         * blacks ending at [ends] make where that logo is away a while (see
         * [PlacedBreaks.awaySeparated]), only once placed, as the pictures alone make them breaks;
         * those blacks also tell advertisers' marks in the logo's corner from a piece of the
         * programme. Where the channel's logo is read back late ([late], see
         * PlaybackSource.lateLogo), one is placed surely only to the last advert's end its blacks
         * tell; where what lies between the stretches its blacks alone tell is adverts too
         * ([whole], see PlaybackSource.wholeByBlacks), one not placed surely is sure from where it
         * begins to that end; either goes on over the channel's own trailers where the pictures
         * show its mark on them (see PlaybackSource.trailerMark). Where the programme is not back
         * between two, the later begins where its blacks alone tell its adverts are on (see
         * [PlacedBreaks.parted]). As [separated] elsewhere, or without pictures.
         */
        fun liveSeparated(separated: List<SeparatedBreak>, ends: List<Long>, pictures: List<Picture>?, channel: Boolean, place: Boolean, placing: Boolean, late: Boolean = false, whole: Boolean = false): List<SeparatedBreak> {
            if (!place || pictures == null) return separated
            val stepMs = PICTURE_EVERY_S * 1000L
            val away = if (channel) {
                PlacedBreaks.awaySeparated(ends, pictures, stepMs, separated).mapNotNull { s -> PlacedBreaks.live(s, pictures, stepMs, true, placing, ends, late)?.takeIf { it.placed != null } }
            } else {
                emptyList()
            }
            val kept = separated.mapNotNull { PlacedBreaks.live(it, pictures, stepMs, channel, placing, ends, late, whole) } + away
            return PlacedBreaks.parted(kept, separated + away, ends, pictures)
        }

        /**
         * The break of a live stream that [at], a position in its window, is in by [separated], the
         * blacks between its adverts, or by [guessed], its logo, whether or not it can be skipped yet,
         * or null. [start] is the time of day the window begins at, [live] the live point in it. A
         * break by the blacks is sure only once its pictures place it, ending just before the
         * programme comes back, as [SeparatedBreak.placed] says: its blacks can run on into the
         * programme; and not when placed but not surely ([SeparatedBreak.weak]). Within
         * one not placed, a stretch its blacks alone tell is adverts ([SeparatedBreak.sure]) is sure
         * to its own end, the button going where it does for the break, which it is still part of:
         * gone back into, it is left to the button as the break is. So is, joined to those, what
         * [aired] before there (see [AiredBefore.sure]), in such a break, before or after it, in a
         * break by the logo that is not sure, or in none, a break not placed surely's chains joined
         * to it whatever logo its pictures were read by. A break placed surely begins with what
         * aired before and leads into it, and ends with what aired before and follows on from it
         * (see [ledInto]); one placed surely only to the last advert's end its blacks tell, on a
         * channel whose logo is read back late, is offered on from there to where its pictures have
         * the programme back ([SeparatedBreak.asked]), where a skip asked for anywhere in it goes,
         * what aired before in that stretch being sure as elsewhere. What aired before goes on,
         * where it is sure by itself, over the channel's own [trailers] that follow it (see
         * [PlacedBreaks.airedTrailers]), each sure and joined to it as a break's chain is, past
         * where a break it lies in is offered to as well. One the logo guesses surely
         * is sure only from the first advert known in
         * it, by its blacks or as aired before, offered until then, and from there skipped to its end
         * over blacks in it that its pictures do not place surely too.
         */
        fun guessedBreak(at: Long, start: Long, live: Long, guessed: List<Guess>, separated: List<SeparatedBreak>, aired: List<LongRange> = emptyList(), trailers: List<LongRange> = emptyList()): AdBreak? {
            // The blacks between the adverts, whose ends are in them, and as the break began up to
            // SEPARATED_LEAD_MS before its first black, one gone back into there was gone back into.
            // Placed, a break runs from its second black as far as a break by the logo is concerned,
            // even when it begins at its first (see from, below).
            val spans = separated.map { it.copy(range = it.adverts) }
            // A break by the logo is skipped unasked on into one by the blacks only once placed
            // surely: the blacks' own end may lie in the programme, and so may one not so placed.
            val placed = spans.filter { it.placed != null && !it.weak }.map { it.range }
            // One placed begins and ends where its pictures say, and placed surely with what aired
            // before and leads into it or follows on from it.
            fun from(s: SeparatedBreak) = s.placed?.let { if (s.weak) it.first else ledInto(s, it, aired, trailers).first } ?: s.range.first
            fun until(s: SeparatedBreak) = s.placed?.let { if (s.weak) it.last else ledInto(s, it, aired, trailers).last } ?: s.range.last
            // One placed surely only to an advert's end its blacks tell is offered on from there,
            // as far as its pictures have the programme back, with what aired before and follows
            // on from that, where a skip asked for in it goes; and a break by the logo offered, or
            // one asked in, runs into it as far.
            fun offeredTo(s: SeparatedBreak) = maxOf(until(s), s.placed?.let { p -> s.asked?.let { ledInto(s, p.first..it, aired, trailers).last } } ?: Long.MIN_VALUE)
            val landed = spans.filter { it.placed != null }.map { it.range.first..maxOf(it.range.last, it.asked ?: Long.MIN_VALUE) }
            fun holds(s: SeparatedBreak, to: Long) = at >= from(s) - start && at < to - start
            // One placed surely before one offered on over it: on M6 before the evening's programme
            // the logo stays away from one block of adverts to the next.
            val span = spans.firstOrNull { it.placed != null && !it.weak && holds(it, until(it)) } ?: spans.firstOrNull { holds(it, offeredTo(it)) }
            val asked = span?.let { s -> (if (s.placed != null) offeredTo(s) else askedEnd(s, guessed) { liveEnd(it, landed) })?.minus(start)?.takeIf { it <= live - LIVE_MARGIN_MS } }
            // Where a skip asked for in it goes.
            val pressed = span?.let { asked ?: (until(it) - start) }
            val guess = guessed.firstOrNull { at >= offeredFrom(it, spans) - start && at < liveEnd(it) - start }
            // The adverts the blacks alone tell, whatever logo the pictures were read by, and what
            // aired before, in a break by the blacks or the logo or in none, joined over what lies
            // between a break's second black and the one before its last, within where its pictures
            // place it: its blacks may go on into the programme, or begin in one after another break.
            val blacks = separated.map { it.adverts.first..minOf(it.range.last, it.adverts.last) }
            val told = AiredBefore.sure(separated.flatMap { it.sure } + trailers, aired, blacks)
            // A break the logo guesses surely is so only from the first advert known in it: what
            // aired before, what the blacks alone tell, or the second black of a break by the blacks,
            // or where its pictures place that break from when later. A second black before where the
            // logo's break is offered from tells nothing of it: the end of the programme can hold
            // such blacks. The logo can seem gone while the programme goes on, a banner shown
            // beside it and learnt with it being taken off before the break: on 6ter on 8 December
            // 2026, nine breaks so guessed were skipped from 19 to 48 s before the programme ended.
            // Before that advert it is offered; from it, skipped to its end, over blacks in it that
            // the pictures do not place surely too, a skip asked for in them going as far as in their
            // own break.
            val known = guess?.takeIf { it.sure }?.let { g ->
                val offered = offeredFrom(g, spans)
                (separated.filter { it.range.first >= offered }.map { it.adverts.first } + told.filter { it.last > offered }.map { it.first }).minOrNull()
            }
            if (guess != null && known != null && at >= known - start && (span == null || span.placed == null || span.weak)) {
                val to = liveEnd(guess, placed) - start
                return liveBreak(at, live, offeredFrom(guess, spans) - start, to, guess.range.first, guessed = true, sure = true, askedTo = pressed?.takeIf { it <= live - LIVE_MARGIN_MS }?.let { maxOf(it, to) })
            }
            if (if (span != null) span.placed == null || span.weak || at >= until(span) - start else guess?.sure != true) {
                // Those are sure where no break is surely placed or guessed, while WORTH_MS of them is
                // left, the break itself being offered after: the button stays, and goes as far as
                // that break's does. Gone back into where they began, they were gone back into,
                // and they began, whatever of them playback has come to, with the break by the
                // blacks their first advert lies in, from its first black less
                // SEPARATED_LEAD_MS to the end of its blacks, or where its pictures place its
                // end, or to that of what is sure of it when later: what aired before and
                // follows on from it is that break still, and would otherwise be skipped unasked
                // once playback has left its blacks, into the next one too, until that one,
                // when placed surely, takes over under its own id; or, their first advert past
                // that but playback still in the break, offered on from its sure end, with that
                // break. Not where a logo's break that is sure overlaps them, skipped as the
                // logo's from its first advert known whatever its blacks while playback is in
                // it: there, and in no break by the blacks, SEPARATED_LEAD_MS before themselves,
                // as more of them may be found later, or with the logo's break playback is in,
                // or the first they overlap, when that one began sooner, even past where it is
                // taken to end.
                told.firstOrNull { at >= it.first - start && at < it.last - start - WORTH_MS }?.let { adverts ->
                    val to = adverts.last - start
                    val whole = pressed ?: guess?.let { liveEnd(it, landed) - start }
                    val within = guess ?: guessed.firstOrNull { adverts.first < it.range.last && adverts.last > it.range.first }
                    val begun = spans.firstOrNull { s -> adverts.first >= s.firstMs - SEPARATED_LEAD_MS && adverts.first < maxOf(s.range.last, s.sure.maxOfOrNull { it.last } ?: Long.MIN_VALUE) }
                    // One begun before the break playback is in can begin keeps its own id.
                    val led = (begun ?: span)?.takeUnless { within?.sure == true }?.let { it.firstMs - SEPARATED_LEAD_MS }?.takeIf { adverts.first >= it }
                    val id = led ?: minOf(within?.range?.first ?: Long.MAX_VALUE, adverts.first - SEPARATED_LEAD_MS)
                    return liveBreak(at, live, adverts.first - start, to, id, guessed = true, sure = true, separated = true, askedTo = maxOf(whole?.takeIf { it <= live - LIVE_MARGIN_MS } ?: to, to))
                }
            }
            if (span != null) {
                // Past where it is placed surely, the same break, offered; from the last moment of
                // that already, where one that ends there is left to end by itself, for its button
                // to stay.
                val surely = span.placed != null && !span.weak
                val past = surely && offeredTo(span) > until(span) && at >= until(span) - start - LAST_MOMENT_MS
                val to = if (past) offeredTo(span) else until(span)
                return liveBreak(at, live, from(span) - start, to - start, span.firstMs - SEPARATED_LEAD_MS, guessed = true, sure = surely && !past, separated = true, askedTo = asked)
            }
            // A break the logo guesses, not surely, or surely but before the first advert known in it:
            // offered.
            return guess?.let { liveBreak(at, live, offeredFrom(it, spans) - start, liveEnd(it, landed) - start, it.range.first, guessed = true) }
        }

        /**
         * The break of a live stream that [at], a position in its window, is in by [marks], those its
         * stream marks (times of day, in order), whether or not it can be skipped yet, or null. [start]
         * is the time of day the window begins at, [live] the live point in it. Each goes on to where
         * [tail] has its tail end (see [PlacedBreaks.tail]), from where its mark does, and to the end of
         * another mark that holds that; to its mark's end where it has none. Within such a tail, a later
         * mark playback is in is the break, as far as that tail goes: it is skipped to its own end where
         * only marked breaks are, and by itself gone back into only from its own start (one that
         * follows a break gone back into is left to the button with it, see [AdSkipper]).
         */
        fun markedBreak(at: Long, start: Long, live: Long, marks: List<LongRange>, tail: (Long) -> Long?): AdBreak? {
            for (mark in marks) {
                if (at < mark.first - start) return null
                val end = tail(mark.last)?.let { reach(it, marks) } ?: mark.last
                if (at < end - start) {
                    val now = marks.lastOrNull { it.first - start <= at } ?: mark
                    return liveBreak(at, live, now.first - start, end - start, now.first, guessed = false, markedTo = now.last - start)
                }
            }
            return null
        }

        // The break [s], [placed] surely, with what [aired] before, the channel's own [trailers]
        // after that, and AiredBefore.sure joins to it:
        // from its first moment sure, an advert or a card of the channel aired again before its
        // first blacks (on M6 in December 2026, joined at 2 s, in 21 breaks of 41, 25 s sooner by
        // the median and up to 41 s; all of them adverts there), no sooner than SEPARATED_LEAD_MS
        // before its first black, where it began at the earliest (one gone back into after that is
        // left to the button), to its last, adverts and trailers its logo was seen back before (on
        // M6, joined at 2 s, 6 breaks of 48 went on 29 to 114 s past it, all of it adverts or the
        // channel's trailers and cards).
        private fun ledInto(s: SeparatedBreak, placed: LongRange, aired: List<LongRange>, trailers: List<LongRange>): LongRange {
            val joined = AiredBefore.sure(listOf(placed) + trailers, aired).firstOrNull { placed.first in it } ?: placed
            return maxOf(joined.first, s.firstMs - SEPARATED_LEAD_MS)..maxOf(joined.last, placed.last)
        }

        // A break of a live stream from [from] to [to], positions in its window, with playback at [at]
        // and the live point at [live].
        private fun liveBreak(at: Long, live: Long, from: Long, to: Long, id: Long, guessed: Boolean, sure: Boolean = false, separated: Boolean = false, askedTo: Long? = null, markedTo: Long = to) =
            AdBreak(from, to, id, skippable = at < to - LAST_MOMENT_MS && to <= live - LIVE_MARGIN_MS, guessed = guessed, sure = sure, separated = separated, askedEndMs = askedTo ?: to, markedEndMs = markedTo)

        /**
         * The breaks by the logo [guesses] as they count on a channel: none of them sure where its
         * logo is read back late ([late], see PlaybackSource.lateLogo), as the logo alone tells
         * where one ends.
         */
        fun byLogo(guesses: List<Guess>, late: Boolean): List<Guess> = if (late) guesses.map { it.copy(sure = false) } else guesses

        /**
         * Where the break [guess] by the logo is offered from: the first black of a break of
         * [separated] within it, once known, rather than where the logo goes, as cards and trailers
         * come between the programme and the adverts (M6, November 2026).
         */
        fun offeredFrom(guess: Guess, separated: List<SeparatedBreak>): Long =
            separated.filter { it.range.first < guess.range.last && it.range.last > guess.range.first }
                .minOfOrNull { it.firstMs }?.let { maxOf(guess.range.first, it) } ?: guess.range.first

        /**
         * Where a skip asked for in the break [s] by the blacks between its adverts goes beyond its end:
         * where one of [guesses] by the logo that it lies in is taken to end, [end], when later, as the
         * cards and trailers after the last advert go too; null when none goes further. Pressed earlier
         * in the logo's break, a skip goes there already. Only a break not placed is asked so, and one
         * is skipped unasked only where every break is (see [SkipAds.ALL]), to there.
         */
        fun askedEnd(s: SeparatedBreak, guesses: List<Guess>, end: (Guess) -> Long): Long? =
            guesses.filter { it.range.first < s.range.last }.map(end).filter { it > s.range.last }.maxOrNull()

        /** Where the live break [guess] is taken to end. */
        fun liveEnd(guess: Guess) = guess.range.last - if (guess.sure) SURE_EARLY_MS else GUESS_EARLY_MS

        /** Where the live break [guess] is taken to end when the blacks between its adverts are known. */
        fun liveEnd(guess: Guess, separated: List<LongRange>): Long = reach(liveEnd(guess), separated)

        /**
         * Where a break by the logo taken to end at [end] ends when the blacks between its adverts are
         * known: a break of [separated], placed by its pictures, begun before [end] is the same one,
         * and ends before the programme comes back, so it is skipped to when further.
         */
        fun reach(end: Long, separated: List<LongRange>): Long =
            separated.firstOrNull { it.first < end && it.last > end }?.last ?: end

        // Two breaks this close are one: the TF1 channels put three seconds of jingle between two halves.
        private const val MERGE_GAP_MS = 10_000L

        // The shape of a break on a stream that marks nothing: a jingle of a few seconds between two
        // stretches of one to seven minutes (just over six in BFMTV's long breaks at night, November
        // 2026).
        private const val JINGLE_MAX_MS = 10_000L
        private val HALF_BREAK_MS = 60_000L..420_000L

        private const val SCTE35 = "urn:scte:scte35"

        // Where the service's ad server (Broadpeak) serves the adverts, and the filler of unsold time,
        // that it puts in a break of the RMC channels and BFMTV that airs while the stream is being
        // watched, as seen in November 2026.
        private const val INSERTED = "/bpkio-jitt/"
        private val BASE64 = Regex("[A-Za-z0-9+/]{16,}={0,2}")

        fun stretches(dash: DashManifest, opensOf: (ByteArray) -> Boolean? = ::opens): List<Stretch> = (0 until dash.periodCount).map { i ->
            val period = dash.getPeriod(i)
            val length = dash.getPeriodDurationMs(i).takeIf { it != C.TIME_UNSET }
            val streams = period.eventStreams.filter { it.schemeIdUri.startsWith(SCTE35) }
            val marks = streams.flatMap { stream ->
                stream.events.mapIndexedNotNull { n, event ->
                    val opens = opensOf(event.messageData) ?: return@mapIndexedNotNull null
                    val at = period.startMs + stream.presentationTimesUs.getOrElse(n) { 0L } / 1000
                    Mark(at, event.durationMs.takeIf { it > 0 }, opens)
                }
            }
            val inserted = period.adaptationSets.any { set -> set.representations.any { rep -> rep.baseUrls.any { INSERTED in it.url } } }
            Stretch(period.startMs, length?.let { period.startMs + it }, marks, streams.isNotEmpty(), inserted)
        }

        /** The ad breaks among [stretches], in the manifest's time, in order and without overlap. */
        fun breaks(stretches: List<Stretch>): List<LongRange> {
            val raw = if (stretches.any { it.signalled }) {
                stretches.flatMap { stretch ->
                    stretch.marks.filter { it.opens }.mapNotNull { mark ->
                        // As long as it says; a mark with no length goes on to the next mark of its
                        // period, which closes it or opens another, or to the period's end.
                        val end = mark.durationMs?.let { mark.atMs + it }
                            ?: stretch.marks.filter { it.atMs > mark.atMs }.minOfOrNull { it.atMs }
                            ?: stretch.endMs ?: return@mapNotNull null
                        (mark.atMs..end).takeIf { end > mark.atMs }
                    }
                }
            } else {
                val shaped = (1 until stretches.size - 1).mapNotNull { i ->
                    val before = stretches[i - 1]
                    val jingle = stretches[i]
                    val after = stretches[i + 1]
                    val beforeEnd = before.endMs ?: return@mapNotNull null
                    val jingleEnd = jingle.endMs ?: return@mapNotNull null
                    val afterEnd = after.endMs ?: return@mapNotNull null
                    // The jingle is the channel's own, never filler that the ad server serves.
                    val shaped = !jingle.inserted && jingleEnd - jingle.startMs < JINGLE_MAX_MS &&
                        beforeEnd - before.startMs in HALF_BREAK_MS && afterEnd - after.startMs in HALF_BREAK_MS
                    (before.startMs..afterEnd).takeIf { shaped }
                }
                // A break in one piece, as RMC Story's in the morning: one to seven minutes between two
                // longer stretches, the one after it maybe still on air. Only on a stream that shows it
                // cuts itself at its breaks, by one of the shape above: one cut at its programmes would
                // lose a short one.
                val alone = if (shaped.isEmpty()) emptyList() else (1 until stretches.size - 1).mapNotNull { i ->
                    val before = stretches[i - 1]
                    val block = stretches[i]
                    val after = stretches[i + 1]
                    val beforeEnd = before.endMs ?: return@mapNotNull null
                    val blockEnd = block.endMs ?: return@mapNotNull null
                    val single = !block.inserted && blockEnd - block.startMs in HALF_BREAK_MS &&
                        beforeEnd - before.startMs > HALF_BREAK_MS.last && (after.endMs?.let { it - after.startMs > HALF_BREAK_MS.last } ?: true)
                    (block.startMs..blockEnd).takeIf { single }
                }
                // The adverts of a break that aired since the stream was asked for, each a period of
                // its own; the few seconds of jingle between its halves, left as aired, are merged in.
                shaped + alone + stretches.filter { it.inserted }.mapNotNull { stretch -> stretch.endMs?.let { stretch.startMs..it } }
            }
            val merged = mutableListOf<LongRange>()
            for (range in raw.sortedBy { it.first }) {
                val last = merged.lastOrNull()
                if (last != null && range.first - last.last <= MERGE_GAP_MS) {
                    merged[merged.size - 1] = last.first..maxOf(last.last, range.last)
                } else {
                    merged += range
                }
            }
            return merged
        }

        /**
         * Whether the SCTE-35 message in [event], an event's content as the manifest gives it (XML
         * around a base64 section), opens a break (true) or closes one (false); null when it does
         * neither, or cannot be read.
         */
        @OptIn(ExperimentalEncodingApi::class)
        fun opens(event: ByteArray): Boolean? {
            val text = String(event, Charsets.ISO_8859_1)
            // The section is the run of base64 that starts as one does (table id 0xFC): the XML around
            // it has other runs that look like base64, such as the path of its namespace.
            val section = BASE64.findAll(text)
                // Padded base64 comes in fours: any other run would only fail to decode.
                .filter { it.value.length % 4 == 0 }
                .mapNotNull { run -> runCatching { Base64.decode(run.value) }.getOrNull() }
                .firstOrNull { it.size >= 20 && it[0] == 0xFC.toByte() } ?: return null
            return try {
                opens(section, section[13].toInt() and 0xFF)
            } catch (e: IndexOutOfBoundsException) {
                null
            }
        }

        // [command] 5 is a splice_insert, which says by itself whether the network is left; otherwise
        // the answer is in a segmentation descriptor (tag 2, marked "CUEI"), by its type.
        private fun opens(section: ByteArray, command: Int): Boolean? {
            if (command == 5) {
                val cancelled = section[18].toInt() and 0x80 != 0
                if (!cancelled) return section[19].toInt() and 0x80 != 0
            }
            var i = 16
            while (i + 4 <= section.size) {
                val cuei = section[i] == 'C'.code.toByte() && section[i + 1] == 'U'.code.toByte() &&
                    section[i + 2] == 'E'.code.toByte() && section[i + 3] == 'I'.code.toByte()
                if (cuei && section[i - 2].toInt() == 2) segmentation(section, i + 8)?.let { return it }
                i++
            }
            return null
        }

        // Reads a segmentation descriptor from its cancel indicator at [from] on to its type.
        private fun segmentation(section: ByteArray, from: Int): Boolean? {
            var q = from
            if (section[q].toInt() and 0x80 != 0) return null
            q++
            val flags = section[q].toInt()
            q++
            // Components, when the segmentation is not of the whole programme.
            if (flags and 0x80 == 0) q += 1 + 6 * (section[q].toInt() and 0xFF)
            // A duration.
            if (flags and 0x40 != 0) q += 5
            // The UPID: its type, its length, and that many bytes.
            q += 2 + (section[q + 1].toInt() and 0xFF)
            return when (section[q].toInt() and 0xFF) {
                0x22, 0x30, 0x32, 0x34, 0x36 -> true
                0x23, 0x31, 0x33, 0x35, 0x37 -> false
                else -> null
            }
        }
    }
}
