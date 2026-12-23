// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import it.allard.etincelle.core.model.PlaybackSource

// How long after a stream is ready to play a seek backwards is still taken for the app's own.
private const val SETTLING_MS = 5_000L

// How far into a guessed break playback must be before it is skipped unasked: where a break is
// guessed to begin, the programme can still be ending (seen: 8 s of a weather forecast). Not one
// found by the blacks between its adverts, which begins in them or in what aired before, or where a recording's pictures
// say the programme stops; nor where every break is skipped, which is asked for knowing a guess
// can cut into the programme: the button would show for these seconds, then the skip come anyway.
private const val SURE_AFTER_MS = 12_000L

/**
 * What a player screen does about the ad break playback is in (see [AdBreaks]): as the settings ask
 * ([skip]), a break is skipped to its end once there is somewhere to skip to, a guessed one only
 * once playback is some seconds into it, unless found by the blacks between its adverts or every
 * break is skipped, one not
 * sure only where every break is and to where the button would go, and a marked one past its mark's
 * end, over its tail, only where the sure ones, or all, are; otherwise, and for a break gone back
 * into, for as long as playback stays in it, it is handed to the screen to offer with a button, as
 * is, whatever the settings, the one a recording comes to (see [AdBreaks.coming]).
 *
 * Gone back into is told from a seek backwards, which this hears as a listener of the player:
 * someone who rewinds into the ads, or within them, wants to see them, or to get past them
 * backwards, and would otherwise be thrown forward to their end. It is placed as it is made, where
 * it lands, and so is the break it lands in: the screen may not look again for minutes, as the
 * phone's does not while the app is left with the sound on, and playback has gone on by then. The
 * app's own seeks are no such choice. Most take a stream just loaded back to where it was (a place
 * handed over, a programme resumed, an error got over) and are told by that; one made later says so
 * with [ownSeek]. Once in a break gone back into, playback stays in one, whatever break it is in
 * next, gone back to or come to, until it comes to one begun some seconds after the last of them
 * ended, is taken forward by a seek, or back to some seconds before the first of them began, or
 * [ownSeek] is told: the adverts about it are the same break to the viewer, whatever they are found
 * by and wherever each is taken to begin (see [GoneBack]). [clock] tells the time (ms) by one that
 * only goes forward, the device's own but in a test.
 */
class AdSkipper(private val skip: SkipAds, private val clock: () -> Long = SystemClock::elapsedRealtime) : Player.Listener {
    private val breaks = AdBreaks()
    // Where the viewer went backwards to, as a break's id says where it began: one that began there
    // or before was gone back into, whether it was known then or is found later, as a live channel's
    // guessed breaks are. A time of day on a live stream, a position in a recording: it counts only
    // in its own.
    private val back = GoneBack()
    // The player [tick] looks at, for where a seek lands, and a scratch window to read its timeline.
    private var looked: Player? = null
    private val seekWindow = Timeline.Window()
    // When the stream loaded was first seen ready to play; 0 until it is. Heard from the player, as
    // the screen may not be looking, or seen by [tick], as this may listen only once it is ready.
    private var readyAt = 0L

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_IDLE) readyAt = 0L
        if (playbackState == Player.STATE_READY && readyAt == 0L) readyAt = clock()
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) readyAt = 0L
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return
        if (newPosition.positionMs > oldPosition.positionMs) back.forward()
        if (newPosition.positionMs >= oldPosition.positionMs) return
        if (readyAt == 0L || clock() - readyAt < SETTLING_MS) return
        val player = looked ?: return
        back.to(breaks.timeOf(player, seekWindow) ?: Long.MIN_VALUE, player.isCurrentMediaItemLive)
        breaks.current(player, seekWindow)?.let { goneBack(player, seekWindow, it) }
    }

    /** The breaks of the recording being played, once found (see [RecordingBreaks]). */
    fun recorded(found: List<Guess>) {
        breaks.recorded = found
    }

    /**
     * The breaks of the recording being played that the blacks between its adverts give away (see
     * [SeparatorBreaks.recording]).
     */
    fun recordedSeparated(found: List<SeparatedBreak>) {
        breaks.recordedSeparated = found
    }

    /** The breaks of the live channel being played that its pictures give away (see [LiveBreaks]). */
    fun guessed(found: List<Guess>) {
        breaks.guessed = found
    }

    /**
     * Those breaks, as they stand, for what aired before to be looked for about them: each as one
     * skipped whole where every break is (see [SkipAds.ALL]), only its edges then mattering;
     * otherwise each as one not, looked through, as a sure one is skipped unasked only from the first
     * advert known in it (see [AdBreaks.guessedBreak]).
     */
    internal fun guesses(): List<Guess> = breaks.guessed.map { it.copy(sure = skip == SkipAds.ALL) }

    /** Whether a guessed break this skipper finds sure is skipped unasked, as what aired before is. */
    val skipsSure: Boolean
        get() = skip == SkipAds.SURE || skip == SkipAds.ALL

    /**
     * The breaks of the live channel being played that the blacks between its adverts give away (see
     * [Separators]), and where all the blacks read end, for those its pictures show besides (see
     * [PlacedBreaks.awaySeparated]) and the advertisers' marks they tell (see [PlacedBreaks.live]).
     */
    fun separated(found: List<SeparatedBreak>, ends: List<Long>) {
        breaks.separated = found
        breaks.separatorEnds = ends
    }

    /**
     * The pictures of the live channel being played read about the playhead, or about the end of a
     * marked break (see [LiveBreaks]), and the caption segments read with them there (see
     * [LiveCaptions]), none when none were.
     */
    internal fun livePictures(found: LogoTrack.Shares?, captions: List<CaptionSegment>) {
        breaks.livePictures = found
        breaks.liveCaptions = captions
    }

    /** What the live channel being played airs again about the playhead (see [AiredReader]). */
    internal fun aired(found: List<LongRange>) {
        breaks.aired = found
    }

    /** The breaks by the blacks of [source], the stream played, as they stand (see [AdBreaks.standing]). */
    internal fun standing(source: PlaybackSource?): List<SeparatedBreak> = breaks.standing(source)

    /** What the breaks of [source] placed surely are learnt by (see [AdBreaks.screensToLearn]). */
    internal fun screensToLearn(source: PlaybackSource?): List<Pair<Long, List<Long>>> = breaks.screensToLearn(source)

    /** Where the marked break whose tail is looked for ends (see [AdBreaks.markEnd]). */
    internal fun markEnd(player: Player, window: Timeline.Window): Long? = breaks.markEnd(player, window)

    /** The seek just made was the screen's own, not the viewer's. */
    fun ownSeek() {
        back.own()
    }

    /**
     * To be called as the screen looks at its player, every second: skips the break playback is in
     * when it is to be, and returns the one to offer a button for, or null.
     */
    fun tick(player: Player, window: Timeline.Window): AdBreak? {
        looked = player
        if (readyAt == 0L && player.playbackState == Player.STATE_READY) readyAt = clock()
        val ad = breaks.current(player, window) ?: return breaks.coming(player)
        val gone = goneBack(player, window, ad)
        if (!ad.skippable) return breaks.coming(player)
        // A guessed break is skipped unasked only when sure and asked for, or with all asked for: a wrong
        // guess loses programme.
        val auto = if (ad.guessed) (skip == SkipAds.SURE && ad.sure) || skip == SkipAds.ALL else skip != SkipAds.OFF
        if (!auto || gone) return ad
        if (ad.guessed && !ad.separated && skip != SkipAds.ALL && player.currentPosition < ad.startMs + SURE_AFTER_MS) return ad
        // A marked break's tail is skipped unasked only with the sure ones or all, and offered once past its
        // mark, or on its last second, as a break is. A guessed one not sure goes where the button would,
        // as does, with all asked for, a sure stretch of one the button goes further in: in one seek.
        val to = when {
            skip == SkipAds.MARKED -> ad.markedEndMs
            ad.guessed && (!ad.sure || skip == SkipAds.ALL) -> ad.askedEndMs
            else -> ad.endMs
        }
        if (player.currentPosition >= to - AdBreaks.LAST_MOMENT_MS) return ad
        player.seekTo(to)
        return null
    }

    /**
     * The button was used: to where a skip asked for in the break playback is in, or comes to, goes
     * (see [AdBreak.askedEndMs]), the further of the two where it is in one and comes to another.
     * Looked up again rather than taken from what [tick] gave, whose positions are those of a window
     * that has slid since.
     */
    fun skip(player: Player, window: Timeline.Window) {
        listOfNotNull(breaks.current(player, window)?.takeIf { it.skippable }, breaks.coming(player)).maxOfOrNull { it.askedEndMs }?.let { player.seekTo(it) }
    }

    // Whether [ad], the break [player] plays in, was gone back into, its end set in the time of its id.
    private fun goneBack(player: Player, window: Timeline.Window, ad: AdBreak): Boolean {
        val at = breaks.timeOf(player, window) ?: return false
        return back.into(ad.id, at - player.currentPosition + ad.endMs, player.isCurrentMediaItemLive)
    }
}

/**
 * Whether the break playback is in was gone back into: one that began where the viewer went back to
 * or before, as its id says (see [AdBreak.id]), in the same time, a live stream's or a recording's
 * ([to]); and, from one such on, every break playback is found in ([into]) until it is found in one
 * begun more than [LEFT_MS] after the last of them ended, is taken forward by a seek ([forward]) or
 * back to more than [LEFT_MS] before the first of them began ([to]), or the screen says the seek
 * back was its own ([own]): one run of adverts comes as several breaks, found by a logo, by the
 * blacks or as aired before, each with a beginning of its own, and one of them begun after where
 * the viewer went back to would be skipped unasked in the middle of what was left to the button.
 * Not further than [LEFT_MS]: between two of them are a few seconds where none is found, as over
 * the last ones of what aired before (see AdBreaks.guessedBreak), and, while one is held, a seek
 * back to there, or to as little before the first of them, is one within the adverts. Measured in
 * the stream's time, not the clock's: playback paused there, or played on while the screen does not
 * look, as the phone's does not while the app is left with the sound on, is still in those adverts.
 */
internal class GoneBack {
    private var backTo = Long.MIN_VALUE
    private var backToLive = false
    private var inOne = false
    // Where the first of the breaks playback was found in from there on began, and where the last
    // ended, while [inOne].
    private var from = Long.MAX_VALUE
    private var until = Long.MIN_VALUE
    // Taken forward since the viewer went back: a break begun where they went back to or before is
    // still one gone back into, but those that follow it are told by where they began.
    private var forwarded = false

    /**
     * The viewer went back to [at], in a live stream's time ([live]) or a recording's: to more
     * than [LEFT_MS] before the run of breaks playback is in, it is out of them, and the next one
     * is told by where it began.
     */
    fun to(at: Long, live: Boolean) {
        if (at < from - LEFT_MS || live != backToLive) inOne = false
        backTo = at
        backToLive = live
        forwarded = false
    }

    /** The seek back just made was the screen's own: nothing was gone back into. */
    fun own() {
        backTo = Long.MIN_VALUE
        inOne = false
    }

    /**
     * Playback was taken forward by a seek, the viewer's or a skip: what it lands in is told by
     * where it began again.
     */
    fun forward() {
        inOne = false
        forwarded = true
    }

    /**
     * Whether the break with [id] that ends at [end], in the same time, that playback is found in,
     * [live] or not, was gone back into.
     */
    fun into(id: Long, end: Long, live: Boolean): Boolean {
        if (inOne && id > until + LEFT_MS) inOne = false
        if (inOne) {
            from = minOf(from, id)
            until = maxOf(until, end)
            return true
        }
        val gone = id <= backTo && live == backToLive
        inOne = gone && !forwarded
        from = id
        until = end
        return gone
    }

    private companion object {
        const val LEFT_MS = 10_000L
    }
}
