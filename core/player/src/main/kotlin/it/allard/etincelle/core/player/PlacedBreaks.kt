// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

/**
 * A picture of a recording, as far as placing its breaks goes (see [PlacedBreaks]): at [atMs], its
 * share of the logo against the usual picture's ([logo], null when it was not read), of the show's
 * own beside it ([show], null without one), and whether it is without the logo ([gone]). [mark]
 * where it shows the mark the channel puts on its own trailers, on a live channel that has one
 * (see PlaybackSource.trailerMark). [screen] where it is one of those the live channel shows about
 * its breaks, as learnt from those before (see ScreenBank), and [still] where the next picture is
 * alike to it, as on a card held.
 */
data class Picture(val atMs: Long, val logo: Double?, val show: Double?, val gone: Boolean, val mark: Boolean = false, val screen: Boolean = false, val still: Boolean = false)

/** A caption cue: when it begins (ms since 1970) and what it says. */
internal data class Cue(val atMs: Long, val text: String)

/** A caption segment of a live channel, from [startMs] to [endMs]: its [cues], null when it was not read. */
internal class CaptionSegment(val startMs: Long, val endMs: Long, val cues: List<Cue>?)

/** The captions of a live channel read (see [PlacedBreaks.captions]): [cues] in order of time, as far as [untilMs]. */
internal class Said(val untilMs: Long, val cues: List<Cue>)

/**
 * Which of a recording's breaks by the blacks between its adverts (see [Separators]) count, and
 * where its pictures put their edges, on the channels where those were checked (see
 * PlaybackSource.placedBreaks).
 *
 * The blacks of a break run from its second to the one before its last, inside the adverts, but the
 * cards and trailers around them go too, and in 178 recordings in November 2026 the button came at
 * the first black and a skip landed 32 s before the programme came back. A break counts where the
 * pictures have the logo away from [BREAK_GONE] of those in it (the lowest had 42 %, advertisers'
 * logos in the corner), and its edges are where the programme stops and comes back: a picture is
 * the programme with [BreakGuess.GONE] of the logos the usual picture has (the mean of the
 * channel's and the show's own beside it), and the middle one of the [RUN] from it [BACK], as one
 * alone may be an advertiser's logo. Where it stops is told so only from a channel's logo learnt
 * [STRONG_LOGO] strong at least, and where it comes back [WEAK_EARLY] pictures sooner from a weaker
 * one, which flickers: on M6, 6 of 25 skips landed up to 8 s into the programme without. Every edge
 * so placed was checked on the pictures: on the cards before and after the adverts, or a picture
 * late before them and early after them, once a dark picture before them (4 s). On TFX the
 * programme comes back with no logo for 12 to 20 s, hence only the channels checked. A live
 * channel's break ends [WEAK_EARLY] pictures sooner with any logo, only by the channel's, and is sure
 * only by one learnt [PLACING_LOGO] strong at least; read by a show's own, it is not placed, and
 * only the adverts its blacks alone tell are sure (see [live]).
 */
internal object PlacedBreaks {
    const val BREAK_GONE = 0.25
    private const val BACK = 0.7
    private const val RUN = 5
    const val STRONG_LOGO = 40.0
    private const val WEAK_EARLY = 2

    // The live pictures make a break sure, by the blacks or by the logo, only by the channel's logo
    // learnt this strong at least: a weaker one can score under half its share over the programme
    // with the logo on screen. On M6 in December 2026, one learnt at 25 scored 0.21 to 0.44 over a
    // programme's opening and a break was placed 20 s into it; the 13 other breaks placed by one
    // under 30, on M6 and Gulli, landed before the programme, most in the adverts. Not a marked
    // break's tail: the 12 so ended by one under 30 on TF1 and TFX, of 256, ended in the adverts.
    // The adverts a break's blacks alone tell are sure whatever logo was learnt (see live).
    const val PLACING_LOGO = 30.0

    // A break placed by its pictures must have the logo away within this long of its second black:
    // then that black is in the adverts, not one of the programme's that the run of blacks took in.
    // Adverts with a brand in the logo's corner kept it at most 16 s in the recordings checked;
    // live, where they keep it longer, the blacks tell (see led), by LED_SLOTS adverts' slots in a
    // row or more.
    private const val AWAY_WITHIN_MS = 24_000L
    private const val LED_SLOTS = 3

    // How many pictures in a row without the logo the walk back to where the programme comes back
    // steps over when the logo shows again before them: a dark picture or two of the programme where
    // the blacks run on into it, or a logo that flickers over a busy opening (on Gulli in December
    // 2026, a break was placed to 44 s into a cartoon's opening without). Of the landings checked by
    // eye, it moved 8 of 84 in recordings and 15 of 70 live 8 to 56 s earlier in the break. One
    // more where the one before them has BACK of it, as the programme's pictures do: on Canal J in
    // December 2026, the logo scored 0.44, 0.44 and 0.29 after 0.87 over a cartoon's opening, and a
    // break was placed 12 s into it without. That moved 1 of 84 landings in recordings, 2 of 318 live
    // and 1 of 149 tails 24 to 32 s earlier, and dropped one tail of trailers and adverts.
    private const val DARK = 2

    // How much of either logo a picture must have for the walk back to where the programme comes
    // back to go over it, less than BreakGuess.GONE: over a busy opening the logo scores less (on
    // Toute l'Histoire in December 2026, 0.40 to 0.49 for 16 s over a documentary's black and white
    // opening, and a break was placed 12 s into it without). Of the landings checked by eye, it moved
    // 5 of 84 in recordings and 6 of 131 live 4 to 32 s earlier in the break.
    internal const val FAINT = 0.4

    // The walk also steps over DARK pictures or fewer where the two before them have FAINT of it, the
    // first of the two no longer than this before the picture the walk is at: a logo that stays faint
    // over a bright opening, then is lost in it (on Gulli in December 2026, 0.42 and 0.43 then 0.07
    // over a film's opening on a white wall, and a break was placed to the film's first seconds
    // without). Of the landings the scanners kept, it moved 8 of 557 live 12 to 32 s earlier, 2 of
    // 254 tails 16 s earlier, dropped one tail of 12 s and placed one break more. Pictures further
    // apart, as an older recording's, tell no such thing: three landings of 94 in recordings moved
    // 54 to 311 s earlier without the bound, one of 12 s with it.
    private const val FAINT_SPAN_MS = 16_000L

    // A still shot before the logo's return (see still): from STILL to STILL_MOST pictures in a
    // row, no further apart than STILL_STEP_MS, STILL_NEAR other pictures at the most between the
    // last and the first with the logo back, each within STILL_SAME of the one before, the first
    // with STILL_LEAST of the logo or more.
    private const val STILL = 4
    private const val STILL_MOST = 15
    private const val STILL_STEP_MS = 5_000L
    private const val STILL_NEAR = 3
    private const val STILL_SAME = 0.02
    private const val STILL_LEAST = 0.1

    // A break placed by its pictures shows the logo no longer than this in a row, from the first
    // picture to the last: adverts with a brand in the logo's corner did for up to 28 s in the
    // recordings checked, where a weather forecast between two blocks of adverts, which the blacks
    // can join into one break, shows it for a minute or more. As BreakGuess.INNER, nine pictures 4 s
    // apart.
    private const val INNER_MS = 32_000L

    // What follows the blacks of a recording's break, its last adverts and the channel's cards and
    // trailers, is skipped unasked only where the logo tells where the programme comes back, this
    // long after them at the most (see sureTo). Over the hours of 1 to 11 December 2026 cut in
    // recordings, the channel's came back within that at 358 of 370 breaks of M6 and Paris Première,
    // and skips landed 24 s into the programme at the most. At 4 of the 12 others, what lay before was
    // a weather forecast, an opening, an episode and ten minutes of a programme, shown without the
    // logo learnt.
    private const val AFTER_MOST_MS = 300_000L

    // A show's own logo tells it where that show was on before the break too, its logo on for
    // SHOW_ON_MS or more of the five minutes before it left, and then SHOW_EARLY_MS before it is
    // back, as a show can open again without it. Elsewhere it is away over what follows the adverts
    // too, the weather before the news or an opening: a skip to it ran over some of these at 16 of
    // the 127 breaks told by one on M6 over those hours, 14 of them with it on for 188 s of those
    // minutes at the most, the two others openings of the same show, some 28 s without it. The 101
    // ends told so are in adverts, trailers or cards, and it was on for 244 s or more before each of
    // the 19 breaks it told in M6's recordings of November.
    private const val SHOW_ON_MS = 225_000L
    private const val SHOW_EARLY_MS = 24_000L

    // A run of pictures with the logo inside a break by the blacks is advertisers' marks in the logo's
    // corner, not a piece of the programme, where the blacks about it are those of adverts, and after
    // it the pictures have the logo away in a row up to MARKS_AFTER_MS or more past its last, with
    // MARKS_BLACKS of the blacks or more in them, more adverts, before the break ends. An advert
    // lasts a multiple of SLOT_MS and a black of 12 or 13 frames follows it: from one black's end to
    // the next there is one advert's slot, a multiple of SLOT_MS, of INNER_MS at the most, plus
    // SLOT_BLACK_MS, or two where the black between them was not found, no more than SLOT_SHORT_MS
    // shorter or SLOT_LONG_MS longer; a fade or a held picture of the programme, which reads as a
    // black, falls anywhere. Of the 5036 gaps between the blacks of the live breaks kept in December
    // 2026, 3952 were one slot, 60 or 20 ms short or 20 ms long, and 322 two, 80 ms short to 40 ms
    // long; of the others the nearest was 100 ms long. The two bounds lie between what a gap can be,
    // a frame being 40 ms. Of 19 live breaks dropped in 53 hours of eight channels in December 2026
    // for the logo showing longer than INNER_MS, 17 were adverts with a brand in the logo's corner
    // (two in a row, or one beside a card of the channel's) and 2 the programme back while the blacks
    // ran on into it: the blacks about those were 87 and 172 s apart and the logo away 8 s at the
    // most after them, where those about the 6 this takes for marks were 15.48 to 45.96 s apart,
    // each a slot, and the logo away 64 s or more after them. On a live channel only, where those
    // were: a recording's breaks are as before.
    private const val MARKS_AFTER_MS = 60_000L
    private const val MARKS_BLACKS = 2
    private const val SLOT_MS = 5_000L
    private const val SLOT_BLACK_MS = 500L
    private const val SLOT_SHORT_MS = 90L
    private const val SLOT_LONG_MS = 50L

    // What a card of the channel's before the first advert adds to a slot, a whole number of seconds
    // up to this: as adverts last multiples of SLOT_MS, a card of any whole number of seconds (see
    // carded).
    private const val CARD_MOST_MS = 4_000L
    private const val CARD_STEP_MS = 1_000L

    // A picture shows what is on some seconds after its time, the same on a channel and other on
    // another: 1.9 to 8.3 s on the eight measured in December 2026, by the pictures that fell on a
    // black between two adverts. Between LATE_LEAST_MS and LATE_MOST_MS here.
    private const val LATE_LEAST_MS = 1_000L
    private const val LATE_MOST_MS = 10_000L

    // A live break begins where the channel's logo left before its first black when it left this
    // close to it, after this many pictures with it of the ones before (see departed), this many
    // pictures sooner.
    private const val DEPARTED_MOST_MS = 45_000L
    private const val DEPARTED_BEFORE = 6
    private const val DEPARTED_SHOWN = 4
    private const val DEPARTED_PICTURES = 3

    // A recording's break begins before its first black only where a logo was on this long before it
    // or less (see stops). Less than Separators.WIDE_GAP_MS, for a second break by the blacks in one
    // stretch without a logo to begin at its own first black.
    private const val STOPS_MOST_MS = 90_000L

    // The skip of a recording's break is offered from where the programme stops, once no OFFERED_PAIR
    // pictures in a row with a logo follow within OFFERED_GAP_MS, one without being enough where two
    // steps from one to the next are longer than that, and not where that is longer than
    // OFFERED_MOST_MS before its first black, as a programme that shows neither logo may lie between,
    // or than OFFERED_SHOW_MS by a show's own logo, which can go well before the adverts (see offers).
    // Asking for two in a row where they are further apart too, 9.4 s as on the service's sheets, kept
    // 42 buttons of 7 822 on M6 and Paris Première from coming in the programme, and made 134 good
    // ones late.
    private const val OFFERED_PAIR = 2
    private const val OFFERED_GAP_MS = 12_000L
    private const val OFFERED_MOST_MS = 360_000L
    private const val OFFERED_SHOW_MS = 90_000L

    // The pictures without the logo just before a live break's first black, and from just before
    // its last on, that a break is learnt by and that tell where the next ones begin and end (see
    // screens): no further than this from those blacks. Over a week of December 2026 on the seven
    // channels placed so, each break learnt as it ended, as from a viewing of them all, the last
    // 100 kept, 316 of 1 280 breaks began sooner by them, 8 to 27 s by the median of each channel,
    // 118 minutes in all, and 293 ended later, 68 minutes: on Gulli and M6, whose last advert is
    // left to the button otherwise (see advertEnd), 25 and 21 s by the median, elsewhere 5 s. Of
    // the 356 starts and 323 ends looked at, each a picture less far, none was in the programme
    // but two starts, on the last picture of a cartoon's end credits, which comes back each day.
    private const val SCREENS_BEFORE_MS = 50_000L
    private const val SCREENS_AFTER_MS = 130_000L

    // After a break's last advert that its blacks end, the channel's own trailers are told by its
    // mark on them where the first picture with it comes within MARK_WITHIN_MS, and go on while
    // the next comes within MARK_APART_MS: two in five of a trailer's pictures have it. On M6's 88
    // breaks of 8 to 11 December 2026 the mark first showed 7 to 49 s after that advert's end in
    // 38, and two pictures with it in one run of trailers were 16 s apart at the most, in two
    // of them, 12 s or less in the others; a run so taken ended 19 s or more before the
    // programme, and the next picture with the mark, on the trailers that follow a weather
    // forecast or a sponsor's short programme, came 92 s or more after its last. Nothing tells
    // what lies between the advert's end and the first of them: a programme that began there
    // and ended within the minute, trailers after it, would pass; the six such forecasts and
    // shorts of those days began 84 s or more after the advert's end.
    private const val MARK_WITHIN_MS = 60_000L
    private const val MARK_APART_MS = 16_000L

    // After a stretch that aired before, the first picture with the mark comes MARK_AFTER_MS
    // after its end at the most: what aired before is an advert, a card or a trailer, whatever
    // blacks lie about it, and less can come between it and the trailers than after a break's
    // last black. On M6 on 10 and 11 December 2026, two runs of trailers that began more than
    // MARK_WITHIN_MS after their break's last advert followed such a stretch, by 2 and 19 s,
    // adverts and the channel's card between them in the second, and ended 35 and 67 s before
    // the programme; over the 58 breaks of 9 to 11 December set against what aired before
    // them, the programme lay between such a stretch and the next picture with the mark once,
    // 73 s apart. Counted from the stretch's last moment sure, AiredBefore.TRIM_MS before its
    // run's, and nothing tells what lies between that and the first of them, as after a
    // break's last advert. Nor does the logo bound the run, as where a break's pictures have
    // the programme back: such a stretch is in no break, or past its end, and of the 11 runs
    // of trailers that followed one those days, the corner of an advert or of a trailer was
    // read as the logo on a picture or two of 3, the last picture with the mark among them.
    private const val MARK_AFTER_MS = 20_000L

    // A live channel's stretch without the logo for AWAY_SPAN_MS or more, and no longer than a break
    // by it (BreakGuess.LOGO_MAX_MS), over AWAY_OVER or fewer pictures in a row with it or not read,
    // is a break by its blacks too where AWAY_BLACKS of them or more are in it, none more than
    // AWAY_GAP_MS from the next, too few for Separators.found or too far apart, and none of those lies
    // over it (see [awaySeparated]); only once the pictures place it, as they alone make it one (see
    // AdBreaks.liveSeparated). Over 29 hours of M6, Gulli, Canal J, TIJI, Paris Première and AB 1 in
    // December 2026, each of the 15 so placed was a break on the pictures and landed 4 to 16 s before
    // the programme. Three blacks leave nothing to place it by, from the second to the one before the
    // last; one of the 15 had 171 s between two, adverts and two of the channel's cards with none found
    // there. Its blacks are those after the picture before it, as a programme's end credits on black
    // can have some just before its adverts (on Automoto, two 15 s before them), to AWAY_AROUND_MS past
    // it: where the programme comes back is told by the pictures.
    private const val AWAY_SPAN_MS = 90_000L
    private const val AWAY_OVER = 2
    private const val AWAY_BLACKS = 4
    private const val AWAY_GAP_MS = 180_000L
    private const val AWAY_AROUND_MS = 20_000L

    // A marked break's tail ends this long before the programme comes back by the channel's logo: on
    // the TF1 channels a programme comes back under a banner of its title that hides the logo for 12
    // to 16 s. Each of the 38 tails checked by eye in December 2026 so ended 12 s or more before it.
    private const val TAIL_EARLY_MS = 24_000L

    // Captions typed live, as a programme broadcast live has them, come a few words at a time, each
    // line growing out of the one before it within seconds, where adverts, trailers and recorded
    // programmes have whole lines: a line of TYPED_LEAST characters or more that the next begins with
    // and adds to, within TYPED_WITHIN_MS of it. On TF1 in December 2026, the 13 o'clock news opens
    // with no logo for 40 s and a tail ended 8 and 12 s into it; its first line is typed 8 s after it
    // opens. Of 214 tails on the five channels, 12 had such lines, all in a programme, and only that
    // one before its logo was back. Caption segments follow each other within TYPED_GAP_MS where none
    // is missing, and a cue begins in its own segment, within TYPED_GAP_MS too (all 243 000 of two
    // days on the five channels did).
    private const val TYPED_LEAST = 4
    private const val TYPED_WITHIN_MS = 3_000L
    private const val TYPED_GAP_MS = 500L

    // A programme back at a mark's end under a faint logo (see spoken): looked for over this long
    // after it, or to where the tail would land when sooner, this long at the least, by this many
    // caption lines a minute.
    private const val SPOKEN_MS = 60_000L
    private const val SPOKEN_LEAST_MS = 20_000L
    private const val SPOKEN_LINES = 27

    // The TTML of a caption segment, in classes that are the same on every platform and as the cast
    // receiver's: the document's end (its closing, or the opening of one with nothing in it, closed
    // at once), a paragraph's opening with its attributes, its closing, its begin.
    private const val PREFIX = "(?:[A-Za-z][A-Za-z0-9_.-]*:)?"
    private val END = Regex("(?:</${PREFIX}tt[ \\t\\r\\n]*>|<${PREFIX}tt(?:[ \\t\\r\\n][^<>]*)?/>)[ \\t\\r\\n]*\\z")
    private val OPEN = Regex("<${PREFIX}p((?:[ \\t\\r\\n][^<>]*)?)>")
    private val CLOSE = Regex("</${PREFIX}p[ \\t\\r\\n]*>")
    private val BEGIN = Regex("[ \\t\\r\\n]begin=\"([0-9]{1,9}):([0-9]{1,2}):([0-9]{1,2}(?:\\.[0-9]{1,9})?)\"")
    private val TAG = Regex("<[^<>]*>")

    // White space as the cast receiver's JavaScript has it, for the two to read the same lines.
    private val SPACE = Regex("[\\s\\u000b\\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff]+")

    /**
     * How the break [s] stands against the [pictures] of its recording (in order, none outside the
     * recording): [fromMs] the picture after the last of the programme before it, [toMs] the
     * picture before the first of the programme after it, walked back over those with [FAINT] of
     * either logo or more, and over [DARK] or fewer with less where one with [BreakGuess.GONE] of it
     * comes before them, or two with [FAINT] of it (see [FAINT_SPAN_MS]), or one more where it has
     * [BACK], then over a still shot that touches it (see [still]), but not past the first after
     * its second black, as its blacks may run on into the programme's; each null where the pictures do not tell, as at the end of a recording. [gone]
     * is the share of its [seen] pictures without the logo, and [awayMs] how long after its second
     * black the first of them without it comes, null when none.
     */
    class Place(val fromMs: Long?, val toMs: Long?, val gone: Double, val seen: Int, val awayMs: Long?)

    fun placed(s: SeparatedBreak, pictures: List<Picture>): Place {
        val second = s.range.first
        val core = pictures.filter { it.logo != null && it.atMs in s.range }
        var fromMs: Long? = null
        for (k in pictures.indexOfFirst { it.atMs >= second } - 1 downTo 0) {
            val stops = programme(pictures, k, -1) ?: break
            if (stops) {
                fromMs = pictures[k + 1].atMs
                break
            }
        }
        var toMs: Long? = null
        val floor = pictures.indexOfFirst { it.atMs > second }
        var k = pictures.indexOfFirst { it.atMs > s.range.last }
        var back = if (k > 0) programme(pictures, k, 1) else null
        while (back == false) back = programme(pictures, ++k, 1)
        if (back == true) {
            fun faint(i: Int) = i > floor && pictures[i].logo != null && either(pictures[i]) >= FAINT
            var stills = 1
            var before = -1
            while (true) {
                if (faint(k - 1)) {
                    k--
                    continue
                }
                // A dark picture or two of the programme, or of its logo flickering, does not end the
                // walk when the logo shows again before them, or faintly in the two before them, nor
                // three when it shows there as through the programme.
                val dark = (2..DARK + 2).firstOrNull { d ->
                    k - d > floor && (1..d).all { pictures[k - it].logo != null } &&
                        (
                            either(pictures[k - d]) >= (if (d > DARK + 1) BACK else BreakGuess.GONE) ||
                                d <= DARK + 1 && faint(k - d) && faint(k - d - 1) &&
                                pictures[k].atMs - pictures[k - d - 1].atMs <= FAINT_SPAN_MS
                            )
                }
                if (dark != null) {
                    k -= dark
                    continue
                }
                // Nor does a still shot that touches it, once: the walk goes on from its first
                // picture, over what of the programme shows the logo before it.
                val first = if (stills-- > 0) still(pictures, k, floor) else k
                if (first == k) break
                before = k
                k = first
            }
            // Where the walk from the still shot ends against a picture not read, it tells nothing
            // more than without that shot: as it stood before it.
            if (before >= 0 && pictures[k - 1].logo == null) k = before
            if (pictures[k - 1].logo != null) toMs = pictures[k - 1].atMs
        }
        val gone = core.count { it.gone }.toDouble() / maxOf(1, core.size)
        return Place(fromMs, toMs, gone, core.size, core.firstOrNull { it.gone }?.let { it.atMs - second })
    }

    // How long the longest run of pictures with the logo in range lasts, from its first picture to its
    // last, not counting one that is advertisers' marks by the blacks ending at ends (see marks):
    // with none of them told, no run is.
    private fun shownMs(pictures: List<Picture>, range: LongRange, ends: List<Long>): Long {
        val inside = pictures.filter { it.atMs in range }
        val blacks = once(ends)
        var most = 0L
        var first = -1
        var last = -1
        fun close() {
            if (first >= 0 && inside[last].atMs - inside[first].atMs > most && !marks(inside, first, last, blacks)) most = inside[last].atMs - inside[first].atMs
            first = -1
        }
        inside.forEachIndexed { k, p ->
            // One not read tells nothing: it neither ends a run nor begins one.
            if (p.logo == null) return@forEachIndexed
            if (p.gone) {
                close()
            } else {
                if (first < 0) first = k
                last = k
            }
        }
        close()
        return most
    }

    // Whether a show's logo read beside the channel's is on in range that is on longer than INNER_MS
    // in all, before range and after it too, no more than dark pictures in a row lacking it: the
    // programme's, where the channel's can be lost (M6's, drawn see-through, over light scenes some
    // 200 times in 178 hours of December 2026, for 36 to 204 s; the 14 looked at were all programme).
    // Over what would be skipped each picture must have it (dark 0): the legal notices of food adverts
    // lie where M6's shows draw theirs, and with one allowed without it in between, up to 3 % of what
    // is skipped would not be any more, all of it adverts. Where that would begin only, a few may
    // not, which costs nothing on M6 and Gulli: of 49 programmes of M6 that had their logo on up to
    // the adverts, 26 had pictures without it in their last 36 s.
    private fun showing(pictures: List<Picture>, range: LongRange, dark: Int = 0): Boolean {
        var from = -1L
        var dim = 0
        return pictures.any { p ->
            if (p.show == null) return@any false
            if (p.show < BreakGuess.GONE) {
                if (++dim > dark) from = -1L
                return@any false
            }
            if (from < 0) from = p.atMs
            dim = 0
            p.atMs >= range.first && from <= range.last && p.atMs - from > INNER_MS
        }
    }

    // The blacks ending at ends, in order, one that several renditions found counted once (see
    // Separators.SAME_MS).
    private fun once(ends: List<Long>): List<Long> {
        val out = ArrayList<Long>()
        for (end in ends.sorted()) if (out.isEmpty() || end - out.last() > Separators.SAME_MS) out += end
        return out
    }

    // Whether from one black's end to the next, gapMs later, there is one advert's slot, or two (see
    // SLOT_MS).
    internal fun slot(gapMs: Long): Boolean = (1..2).any { slots(gapMs, it) }

    // Whether gapMs from one black's end to the next is n adverts' slots in a row, the blacks between
    // them not found (see SLOT_MS).
    private fun slots(gapMs: Long, n: Int): Boolean {
        val length = gapMs - n * SLOT_BLACK_MS
        val k = Math.round(length.toDouble() / SLOT_MS)
        return k >= n && k * SLOT_MS <= n * INNER_MS && length - k * SLOT_MS in -SLOT_SHORT_MS..SLOT_LONG_MS
    }

    // Whether from a break's first black to its second, gapMs later, there is a card of the
    // channel's and then one advert's slot, no black between them: the card lasting a whole number
    // of seconds, the gap is a slot and 1 s to CARD_MOST_MS more (on Gulli in December 2026, its PUB
    // card and an advert made 21.48 or 22.48 s). Adverts lasting multiples of SLOT_MS, that is any
    // gap of whole seconds and a black from 6.5 to 34.5 s that is no slot: a longer card and a
    // shorter advert read the same, and so do end credits without the logo that a black cuts, which
    // begins tells apart only where a picture from LATE_MOST_MS before the first black to the
    // second shows the logo. Of the 1 280 breaks of seven channels from 1 to 11 December 2026, 171
    // had no slot between their first two blacks; 47 of them so begin sooner, 17 minutes in all,
    // every one on the channel's card or adverts, two as a cartoon's end credits ended there.
    // Placed by this code over every black of those days, 44 of those and 2 of the 189 breaks
    // placed where the logo is away (see awaySeparated) begin so, all in adverts by the pictures;
    // none before the first black (see begins).
    internal fun carded(gapMs: Long): Boolean = (1..CARD_MOST_MS / CARD_STEP_MS).any { slots(gapMs - it * CARD_STEP_MS, 1) }

    // Whether the run of pictures with the logo from the first to the last of inside, those of a
    // break, is advertisers' marks by its blacks, each once and in order (see MARKS_AFTER_MS). As a
    // picture shows what is on LATE_LEAST_MS to LATE_MOST_MS after its time, the blacks about the
    // run are those from the last at or before its first picture's, the least later, to the first
    // after its last's, the most later, and one of them at least is within what it shows however
    // late, which it cuts as adverts are: a piece with none, between two slots, could be the
    // programme's. One not read after it may have the logo: it ends what is known to be away.
    private fun marks(inside: List<Picture>, first: Int, last: Int, blacks: List<Long>): Boolean {
        val from = inside[first].atMs
        val to = inside[last].atMs
        val lo = blacks.indexOfLast { it <= from + LATE_LEAST_MS }
        val hi = blacks.indexOfFirst { it > to + LATE_MOST_MS }
        if (lo < 0 || hi < 0 || blacks.none { it > from + LATE_MOST_MS && it < to + LATE_LEAST_MS }) return false
        for (i in lo + 1..hi) if (!slot(blacks[i] - blacks[i - 1])) return false
        // The pictures without the logo after it, and the blacks within what they show however late:
        // not one of the run's own.
        var after = -1L
        var until = to
        for (i in last + 1 until inside.size) {
            if (inside[i].logo == null || !inside[i].gone) break
            if (after < 0) after = inside[i].atMs
            until = inside[i].atMs
        }
        return after >= 0 && until - to >= MARKS_AFTER_MS && blacks.count { it > after + LATE_MOST_MS && it <= until + LATE_LEAST_MS } >= MARKS_BLACKS
    }

    /**
     * The breaks of [separated] in a recording that count. Where [place], by its [pictures],
     * [stepMs] apart, the logo learnt the [channel]'s or a show's, and [strong] or not: where they
     * have it away from [BREAK_GONE] of those in it, within [AWAY_WITHIN_MS] of its second black, and
     * the programme comes back after it, placed by them (see [SeparatedBreak.placed]), as long as
     * they show the logo no longer than [INNER_MS] in a row before it does (no run is taken for
     * advertisers' marks in a recording: none was checked there, and what is placed begins where the
     * programme stops, whose own end before its adverts could pass for them): from where the
     * programme stops when the logo is strong (see stops), else from its second black, to where it
     * comes back, [WEAK_EARLY] pictures sooner when the logo is not strong. Where that is not sure
     * (see sureTo), it is placed only as far as it is, and offered on to there, or no further than its
     * blacks where that is longer than a break can be (see [SeparatedBreak.asked]). Each is offered
     * from where the logo goes too, when that is before it begins (see offers). Otherwise where it
     * lies within one of [guesses] by the captions and pictures: its blacks may run on into those of
     * the programme, and only its pictures can tell where it ends. Not where they have the programme
     * back by its start.
     */
    fun counted(separated: List<SeparatedBreak>, guesses: List<Guess>, pictures: List<Picture>?, stepMs: Long, channel: Boolean, strong: Boolean, place: Boolean): List<SeparatedBreak> =
        separated.mapNotNull { s ->
            val p = if (place && pictures != null) placed(s, pictures) else null
            val fromMs = p?.let { if (strong && pictures != null) stops(s, it, pictures, stepMs) else s.range.first }
            val toMs = p?.let { back(it, stepMs, strong) }
            if (pictures != null && p != null && agree(p) && fromMs != null && toMs != null && toMs > fromMs) {
                val askedMs = if (toMs - fromMs <= BreakGuess.LOGO_MAX_MS) toMs else minOf(toMs, s.range.last)
                // One that begins past its blacks is not sure: a logo was on over them all, as over
                // the programme's, and none tells that what follows is adverts.
                val sureMs = if (fromMs > s.range.last) fromMs else sureTo(s, p, fromMs, askedMs, pictures, stepMs, channel)
                // Offered sooner only from after the break before, known by its blacks, the last of them
                // up to GAP_MS past its range, or not: where the programme between the two stops is not
                // told by pictures from before both. M6 often has one without enough blacks a few minutes
                // before another, the weather between the two. Nor by one that begins past its own. Nor
                // over a piece of the programme, either logo on for longer than INNER_MS before the break
                // begins: its first black can be the last of the break before, or a fade. Read at BACK of
                // it or more, as several adverts in a row can read at less for that long.
                val offered = offers(s, p, fromMs, pictures, stepMs, channel)
                    ?.takeIf { from -> separated.none { it.range.last in from - Separators.GAP_MS..fromMs } && guesses.none { it.range.last in from..fromMs } }
                    ?.takeIf { from -> shownMs(pictures.map { it.copy(gone = either(it) < BACK) }, from..fromMs, emptyList()) <= INNER_MS }
                // Showing the logo too long: a piece of the programme the blacks joined to the adverts on
                // both sides, which no guess around it makes a break. Nor does one that begins past its
                // blacks and is too long to go on after them.
                s.copy(placed = fromMs..sureMs, asked = askedMs.takeIf { it > sureMs }, offered = offered)
                    .takeIf { askedMs > fromMs && shownMs(pictures, fromMs..toMs, emptyList()) <= INNER_MS }
            } else if (p != null && agree(p) && toMs != null) {
                // The programme back by its start: a skip by its blacks would only go over some of it.
                null
            } else if (confirmed(s, guesses)) {
                s
            } else {
                null
            }
        }

    // As far as a recording's break s, placed so from fromMs and offered to toMs, is sure: to there
    // by the channel's logo, and SHOW_EARLY_MS before the programme is back by a show's own where that
    // show was on before it (see SHOW_ON_MS); only to the end of its blacks where neither tells, where
    // toMs is more than AFTER_MOST_MS after them, or where a show's logo stays on over what follows
    // them (see showing): on M6 on 5 December 2026 a short programme of 48 s with its own. None of it
    // where one does before their end.
    private fun sureTo(s: SeparatedBreak, p: Place, fromMs: Long, toMs: Long, pictures: List<Picture>, stepMs: Long, channel: Boolean): Long {
        val blacksMs = minOf(toMs, s.range.last)
        val from = p.fromMs
        val back = p.toMs
        val told = when {
            toMs - s.range.last > AFTER_MOST_MS -> blacksMs
            channel -> toMs
            from == null || back == null || s.firstMs - from > AFTER_MOST_MS -> blacksMs
            pictures.count { it.atMs in from - AFTER_MOST_MS until from && (it.logo ?: 0.0) >= BreakGuess.GONE } * stepMs < SHOW_ON_MS -> blacksMs
            else -> (back - SHOW_EARLY_MS).coerceIn(blacksMs, toMs)
        }
        return listOf(told, blacksMs).firstOrNull { !showing(pictures, fromMs..it) } ?: fromMs
    }

    // Where a recording's break s begins by its pictures, the logo strong: where the programme stops
    // (see placed), but no sooner than the first of those without either logo, one after the other,
    // up to its first black. The channel's can go while the programme goes on: one learnt with a
    // banner beside it that the channel takes off, as M6 does about 50 s before its adverts, or one
    // shown part of the day, as Paris Première's for its 40 years. Of the hours of 1 to 11 December
    // 2026 cut in recordings, 64 breaks of 125 began in the programme on M6, 48 s of it by the
    // median, and 16 of 172 on Paris Première, in end credits most often, once 40 minutes sooner; by
    // this rule 6 of those 297 do, no more than its last picture. At its first black instead where the
    // last of those pictures or the first after that black has a logo, or where they may be the
    // programme's: neither logo on in DEPARTED_SHOWN of DEPARTED_BEFORE in a row, STOPS_MOST_MS before
    // it or less, as over whole programmes (26 stretches of 12 minutes or more of M6's 241 hours,
    // where the walk back would end at a picture that scores like a logo by chance, 193 s before the
    // black by the mean, against 1 s with this), or the channel's alone on for longer than INNER_MS
    // since the programme stopped by both, as over a film that follows a show with its own. An
    // advert's slot must then follow that black (see slot), as it can be a fade of the programme's,
    // with its end credits after it: else at the second, as where the pictures do not tell at all.
    // Wherever that is, not before the end of those read right after it that still have a logo: the
    // black it would begin at is then the programme's. It leaves the adverts before one with a brand
    // in either corner: by the median 40 s of them on M6 and 18 s on Paris Première.
    private fun stops(s: SeparatedBreak, p: Place, pictures: List<Picture>, stepMs: Long): Long {
        fun past(ms: Long) = pictures.filter { it.atMs >= ms && it.logo != null }.takeWhile { either(it) >= FAINT }.lastOrNull()?.let { it.atMs + stepMs } ?: ms
        val stopped = p.fromMs ?: return past(s.range.first)
        val (before, after) = pictures.partition { it.atMs <= s.firstMs }
        val again = after.isNotEmpty() && either(after[0]) >= FAINT
        val on = before.windowed(DEPARTED_BEFORE).any { some -> s.firstMs - some.last().atMs <= STOPS_MOST_MS && some.count { either(it) >= BreakGuess.GONE } >= DEPARTED_SHOWN }
        val left = left(before, s.firstMs, stepMs)?.takeIf { on && !again }?.let { before[it].atMs }?.takeIf { shownMs(before, stopped..it, emptyList()) <= INNER_MS }
        return past(maxOf(stopped, left ?: if (s.slotted) s.firstMs else s.range.first))
    }

    // Where the skip of a recording's break s is offered from, when sooner than the break begins, at
    // fromMs: that is often its first black (see stops), well into the adverts, where one of them or a
    // trailer reads as a logo, or its second, the logo not strong, and nothing is skipped here before
    // it is asked for. The programme goes on past where the logo goes for as long as OFFERED_PAIR
    // pictures in a row with FAINT of either logo or more follow within OFFERED_GAP_MS: what reads as a
    // logo further on is an advert's, unless it is on for longer than INNER_MS. Up to the first black
    // only: that can be a fade of the programme's, but past it adverts and trailers read as a logo for
    // that long far more often. Of 19 587 buttons by a strong logo in recordings of M6 and Paris
    // Première, their pictures 4 to 28 s apart, looking on made 239 later, and kept 2 from coming in
    // the programme.
    private fun offers(s: SeparatedBreak, p: Place, fromMs: Long, pictures: List<Picture>, stepMs: Long, channel: Boolean): Long? {
        var atMs = p.fromMs ?: return null
        // The picture before that is the programme's, with a logo.
        var run = 1
        for (q in pictures.filter { it.atMs in atMs..s.firstMs }) {
            run = if (either(q) >= FAINT) run + 1 else 0
            if (run >= OFFERED_PAIR && (q.atMs - atMs <= OFFERED_GAP_MS || (run - 1) * stepMs > INNER_MS)) atMs = q.atMs + stepMs
        }
        return atMs.takeIf { it < fromMs && s.firstMs - it <= if (channel) OFFERED_MOST_MS else OFFERED_SHOW_MS }
    }

    // Of [before], the pictures up to a black ending at blackMs, the first of those read, one each
    // stepMs, one after the other up to it, without FAINT of the channel's logo nor of a show's
    // beside it; null where the last of them is not so.
    private fun left(before: List<Picture>, blackMs: Long, stepMs: Long): Int? {
        var i = before.size
        var nextMs = blackMs
        while (i > 0 && before[i - 1].logo != null && either(before[i - 1]) < FAINT && nextMs - before[i - 1].atMs <= stepMs) nextMs = before[--i].atMs
        return i.takeIf { it < before.size }
    }

    /**
     * The break [s] of a live channel, by the blacks between its adverts, as the [pictures] of the
     * channel read around it place it (see [placed]), [stepMs] apart: ending [WEAK_EARLY] pictures
     * before the programme comes back, whatever the logo's strength, as a programme can begin before
     * its logo shows (its opening dark, or the logo drawn otherwise: on Gulli and TIJI in December
     * 2026, up to 4 s of it with a strong logo), where they have it away from [BREAK_GONE] of those
     * in it, within [AWAY_WITHIN_MS] of its second black or after adverts that begin it with a
     * brand in the logo's corner (see [led]), as [SeparatedBreak.placed]; null where
     * they show the logo longer than [INNER_MS] in a row up to there, advertisers' marks aside by the
     * blacks ending at [ends] (see [MARKS_AFTER_MS]; with none of them told, no run is), a piece of
     * the programme the blacks joined to the adverts on both sides, which is then no break by them,
     * or have the programme back by its second black, where a skip by its blacks would only go over
     * some of it. Where they show it that long only past its blacks, the programme was on for a
     * while with a logo too faint to land on (on M6 in December 2026 a weather forecast, the
     * landing eight minutes after the last advert): the break is real but not placed, with its
     * sure stretches as by a show's logo, below; so is it, with those of what aired of it so far,
     * where they do not tell yet, as before the programme is back; [s] itself where the logo is
     * away too late and its blacks do not tell adverts begin it. Where the logo they were read by is
     * not the channel's, learnt in an upper corner ([channel]), but a show's own, which may come back
     * long after its programme does (on M6 in December 2026, up to 156 s after the channel's) and
     * does not tell another programme from the adverts, the break is not placed: it is [s] with, as
     * [SeparatedBreak.sure], the stretches its blacks alone tell are adverts before that (see
     * [chains]), where the pictures have the logo away as for placing it, and each only where all
     * its pictures were read and they
     * do not show it longer than [INNER_MS] in a row in it or up to that long on either side: a
     * short programme between the adverts and the logo's return (on M6 at 13:28 in December 2026,
     * 70 s that pass for the logo) takes nothing from the adverts before it. By a logo learnt
     * weaker than [PLACING_LOGO] ([placing]), which scores little over some of the programme and
     * so can see it back late, the same but [SeparatedBreak.weak]: offered, skipped unasked only
     * where every break is, but for its sure stretches, which its blacks tell whatever the logo.
     * It begins at its second black, as before that the end of a programme
     * and its credits can pass for its start, or at its first where the pictures have the logo
     * away about it and from there on, or have it only as the programme up to it or as the marks of
     * advertisers (see [begins]), which one learnt weaker than [PLACING_LOGO],
     * away over some of the programme too, does not tell, or, its first two blacks an advert's
     * slot apart, sooner by the channel's screens seen just before it (see screenedStart). Placed
     * surely, it ends no sooner than by those seen after its last black (see screenedEnd). On a
     * channel whose programme can be back long before its logo is read ([late], see
     * PlaybackSource.lateLogo), it is placed surely only to the last of its blacks up to there that
     * ends an advert by its length (see [advertEnd]), offered and asked as far as there
     * ([SeparatedBreak.asked]), and placed as by a logo learnt faintly where none does; and on,
     * past that advert, over the channel's screens after it and its own trailers where
     * its pictures show its mark on them (see [trailers]), which is then where it ends surely.
     * On one where what lies between two chains is adverts too ([whole],
     * see PlaybackSource.wholeByBlacks), a break not placed surely with a chain told is sure in
     * one stretch, from where it begins to that last advert's end, or its trailers' after it,
     * where its pictures read as over a chain; before the programme is back in the pictures
     * read, nothing but the run of marked pictures itself bounds those. Nothing is sure either way
     * that holds some of what a show's logo read beside the channel's stays on over for longer than
     * [INNER_MS] (see [showing]): the break then begins at its second black, and where that logo is on
     * there or further on, is placed as by a logo learnt faintly.
     */
    fun live(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long, channel: Boolean, placing: Boolean = channel, ends: List<Long> = emptyList(), late: Boolean = false, whole: Boolean = false): SeparatedBreak? {
        val p = placed(s, pictures)
        // The logo's landing may lie past another programme, whose own pictures say nothing of the
        // adverts before it: each chain answers for itself, where every picture in it, one each
        // stepMs, was read, and no show's logo stays on over it, which can come on up to LATE_MOST_MS
        // before its end (see showing).
        fun shown(range: LongRange) = showing(pictures, range.first..range.last - LATE_MOST_MS)
        fun adverts(range: LongRange) = readOver(pictures, range, stepMs) && !shown(range) &&
            shownMs(pictures, range.first - INNER_MS..range.last + INNER_MS, ends) <= INNER_MS
        fun told(to: Long): List<LongRange> = chains(s, to, ends).filter(::adverts)
        // With a chain told, on a channel where what lies between two is adverts too (whole): one
        // stretch, from where the break begins to the last advert's end its blacks tell, as one
        // placed ends where the logo is read back late, under the same reading of its pictures.
        // That end is one slot after the black before it, not three as a chain's, and a show's
        // logo, back long after its programme, does not bound it as the channel's does: blacks
        // of the programme that follow the break's within a minute, one a slot after another by
        // chance, would pass for it; none did in the breaks looked at.
        fun sure(to: Long): List<LongRange> {
            val chains = told(to)
            if (!whole || chains.isEmpty()) return chains
            val end = advertEnd(s, s.range.first, to, ends) ?: return chains
            // On over the channel's own trailers (see trailers) where the pictures read so that
            // far too, else to the advert's end.
            return listOf(trailers(pictures, end, to), end).map { s.range.first..it }.firstOrNull(::adverts)?.let { listOf(it) } ?: chains
        }
        fun unplaced(to: Long): SeparatedBreak {
            val sure = sure(to)
            return if (sure.isEmpty()) s else s.copy(sure = sure, weak = !placing)
        }
        // The programme not back yet in the pictures read, as before it is: the break as it stands,
        // with the chains of what aired of it so far.
        val to = back(p, stepMs, strong = false) ?: return unplaced(Long.MAX_VALUE)
        if (!channel) return if (to <= s.range.first || !(agree(p) || led(s, p, pictures, to, ends))) s else unplaced(to)
        val kept = to > s.range.first && shownMs(pictures, s.range.first..to, ends) <= INNER_MS
        // By a logo learnt faintly, placed but not surely: its chains too. So is one whose logo is
        // read back late and that no black ends surely, and one a show's logo stays on over.
        val surely = if (placing) {
            // From its second black where a show's logo is still on where it would begin (see showing).
            val from = begins(s, pictures, stepMs, ends).takeUnless { showing(pictures, it..s.range.first, DARK) } ?: s.range.first
            // Past the screens after its last black, and on a channel whose logo is back late, past
            // those after the last advert its blacks end, their end its own (see screenedEnd).
            val screened = screenedEnd(s, pictures, stepMs, ends, p.toMs)
            val ended = if (late) advertEnd(s, from, to, ends)?.let { trailers(pictures, maxOf(it, screened ?: it), to) } else maxOf(to, screened ?: to)
            ended?.let { from..it }?.takeUnless(::shown)?.let { range -> s.copy(placed = range, asked = to.takeIf { it > range.last }) }
        } else {
            null
        }
        val out = surely ?: s.copy(placed = s.range.first..to, weak = true, sure = sure(to))
        if (!agree(p)) return if (led(s, p, pictures, to, ends) && kept) out else s
        if (kept) return out
        return if (to > s.range.last && shownMs(pictures, s.range, ends) <= INNER_MS) unplaced(to) else null
    }

    // Whether every picture in range, one each stepMs, was read: from one less than stepMs after its
    // start to one less than stepMs before its end, none further apart.
    private fun readOver(pictures: List<Picture>, range: LongRange, stepMs: Long): Boolean {
        val inside = pictures.filter { it.atMs in range }
        return inside.isNotEmpty() && inside.first().atMs - range.first < stepMs && range.last - inside.last().atMs < stepMs &&
            inside.all { it.logo != null } && inside.zipWithNext().all { (a, b) -> b.atMs - a.atMs <= stepMs }
    }

    // Where a live break placed by its pictures begins: at its second black, or at its first where
    // from the one to the other there is an advert's slot (see slot), or a card of the channel's
    // and one (see carded), and every picture that can show what lies between them was read without
    // FAINT of the channel's logo: those from LATE_MOST_MS before the first black, as a picture
    // shows what is on that long after its time at the most, to the second, none missing at one
    // each stepMs. End credits without the logo over all of those pictures, a black cutting them a
    // card's gap before the next, pass for a card and an advert (see carded). Of the 772 breaks
    // placed on seven channels over five days in December 2026, 340 began so by a slot, before a
    // card was allowed, 20 s sooner by the median; all those looked at were adverts there, and in
    // one with its first two blacks 2 s apart they were those of a programme's end credits. A
    // show's own logo is not looked at there, but for one still on (see live): the corner of an
    // advert scores like it now and then.
    // Nor where the break begins past its second black, one of those ending at ends lying between:
    // no advert follows its first then (see Separators.found). Where its first two blacks are a slot
    // apart, sooner by the channel's screens, which also begin one before its first black where the
    // pictures between them have the logo (see screenedStart), or where the logo left just before
    // it (see departed); past a card's slot only, at that black at the soonest. Or where some of
    // those pictures have the logo, an advertiser's mark in its corner (see brandedStart).
    private fun begins(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long, ends: List<Long>): Long {
        val gapMs = s.range.first - s.firstMs
        val slotted = slot(gapMs)
        if (!(slotted || carded(gapMs)) || ends.any { it > s.firstMs + Separators.SAME_MS && it < s.range.first - Separators.SAME_MS }) return s.range.first
        val from = s.firstMs - LATE_MOST_MS
        val shown = pictures.filter { it.atMs > from && it.atMs <= s.range.first }
        val whole = shown.isNotEmpty() && shown.first().atMs - from <= stepMs && s.range.first - shown.last().atMs < stepMs &&
            shown.zipWithNext().all { (a, b) -> b.atMs - a.atMs <= stepMs }
        // Past a card's slot only, what lies before the first black is the end of the programme as
        // likely as adverts, without the logo as end credits can be: neither where the logo left
        // nor the channel's screens move the start before that black (see carded).
        val screened = if (slotted) screenedStart(s, pictures, stepMs) else null
        if (!whole || shown.any { it.logo == null }) return screened ?: s.range.first
        if (shown.all { it.gone && it.logo!! < FAINT }) return listOfNotNull(if (slotted) departed(s, pictures, stepMs) else null, screened).filter { it < s.firstMs }.minOrNull() ?: s.firstMs
        return screened ?: brandedStart(s, shown) ?: s.range.first
    }

    // Where a live break begins at its first black or after it (see begins) though some of the
    // pictures [shown], all read, from LATE_MOST_MS before its first black to its second, have the
    // channel's logo, FAINT of it or more, or are not without it. Those leading, one after the
    // other from the first, are the programme: the break begins LATE_MOST_MS after the last of
    // them, as that one can show the programme up to then, and at its first black at the soonest.
    // Of those after them, fewer than half may have it, the marks of advertisers in its corner,
    // and the others must be without it.
    // Null where it does not, or would not before its second black. Over a week of December 2026
    // on the seven channels placed so, before a card's gap counted (see carded), the 442 breaks
    // that began at their second black for a picture with the logo were all adverts, trailers and
    // idents between their first two blacks but one, a cartoon's end credits with the channel's
    // logo on every picture; so 342 of them begin sooner, 117 minutes in all.
    private fun brandedStart(s: SeparatedBreak, shown: List<Picture>): Long? {
        fun logo(p: Picture) = !p.gone || p.logo!! >= FAINT
        val leading = shown.takeWhile { logo(it) }
        // After the programme, one with the logo is an advertiser's, before the first black too.
        val rest = shown.drop(leading.size)
        if (rest.any { !it.gone && it.logo!! < FAINT } || rest.count { logo(it) } * 2 >= rest.size) return null
        val begins = leading.lastOrNull()?.let { maxOf(s.firstMs, it.atMs + LATE_MOST_MS) } ?: s.firstMs
        return begins.takeIf { it < s.range.first }
    }

    // Sooner still, a break that begins at its first black or could, its first two blacks an
    // advert's slot apart (see begins), by the first of the pictures without the logo just before
    // it (see beforeFirst) that is one of the channel's screens (see Picture.screen), its card or
    // jingle, an advert or a trailer seen about two breaks before: whatever the pictures between
    // the first black and the second have, as an advert with a brand in the logo's corner (on Gulli
    // in December 2026, 132 of its 234 breaks of a week), the adverts are on from LATE_MOST_MS
    // after the picture after it, as a picture shows what is on that long after its time at the
    // most. Not the screen's own: one can be the last of a programme's end credits, the same each
    // day, as on TIJI twice in a week of December 2026, the channel's trailer in the picture after
    // it. Nor one the next repeats, as the credits' last card held some seconds can be: the last of
    // them only, which costs 6 of the 316 starts of that week. Null where none is.
    private fun screenedStart(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long): Long? {
        val run = beforeFirst(s, pictures, stepMs)
        val first = run.indexOfFirst { it.screen && !it.still && without(it) }
        return run.getOrNull(first + 1)?.takeIf { first >= 0 }?.let { it.atMs + LATE_MOST_MS }?.takeIf { it < s.firstMs }
    }

    // Where a live break placed surely ends at the latest by the channel's screens: LATE_LEAST_MS
    // after the picture before the last of those without the logo from its last black on (see
    // afterLast) that is one of them, as a picture shows what is on that long after its time at the
    // least, when what it shows is still on. Not after that screen's own: one can be the first of a
    // programme's opening, the same each day, as the last of its credits can (see screenedStart).
    // Nor that of one the picture before repeats, as an opening's card held some seconds: the first
    // of them only, which costs 1 of the 293 ends of that week. Never past [backMs], the last picture
    // before the programme is back in them, by the logo or as a still shot before it (see placed).
    // Null where none is.
    private fun screenedEnd(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long, ends: List<Long>, backMs: Long?): Long? {
        val run = afterLast(s, pictures, stepMs, ends, backMs ?: return null).first
        val last = run.indices.lastOrNull { it >= 1 && run[it].screen && !run[it - 1].still } ?: -1
        return run.getOrNull(last - 1)?.takeIf { last >= 1 }?.let { it.atMs + LATE_LEAST_MS }
    }

    /**
     * The times of the pictures the live break [s] is learnt by (see ScreenBank), by [pictures]
     * [stepMs] apart and the blacks ending at [ends]: those without the logo just before its first
     * black and from just before its last on, up to where they have the programme back (see placed),
     * once that run is over; null before. None that has a show's own logo, which is that show's, nor
     * any before the first black of one that begins past its second (see [parted]): that first can be
     * a programme's.
     */
    internal fun screens(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long, ends: List<Long>): List<Long>? {
        val (after, over) = afterLast(s, pictures, stepMs, ends, placed(s, pictures).toMs ?: return null)
        if (!over) return null
        val before = if (s.placed != null && s.placed.first > s.range.first) emptyList() else beforeFirst(s, pictures, stepMs)
        return (before + after).filter { either(it) < FAINT }.map { it.atMs }.distinct()
    }

    // The pictures read without FAINT of the logo, one each stepMs, up to the last at or before the
    // first black of s, within stepMs of it, and no further back than SCREENS_BEFORE_MS: what aired
    // just before its adverts, a card, a jingle, the first advert, trailers. None where that last
    // one is not so. Past one picture read with FAINT of it or more between two without it, as an
    // advert's can be, which is then in the run too: never a screen, never learnt (see screens).
    // On a week of December 2026 that let 99 of 1 280 breaks begin sooner by a screen further
    // back, 40 minutes in all, every start in adverts, on the channel's card or a trailer; and,
    // by the screens learnt further back, 12 end later, about 2 minutes in all, each before the
    // programme.
    private fun beforeFirst(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long): List<Picture> {
        val before = pictures.filter { it.atMs <= s.firstMs && it.atMs >= s.firstMs - SCREENS_BEFORE_MS }
        var i = before.lastIndex
        if (i < 0 || !without(before[i]) || s.firstMs - before[i].atMs > stepMs) return emptyList()
        var stray = true
        while (i > 0 && before[i].atMs - before[i - 1].atMs <= stepMs) {
            if (without(before[i - 1])) {
                i--
            } else if (stray && i > 1 && before[i - 1].logo != null && without(before[i - 2]) && before[i - 1].atMs - before[i - 2].atMs <= stepMs) {
                stray = false
                i -= 2
            } else {
                break
            }
        }
        return before.subList(i, before.size)
    }

    // The pictures read without FAINT of the logo, one each stepMs, from the first within stepMs
    // after LATE_MOST_MS before the last black of s (see lastBlack), as a picture shows what is on
    // up to that long after its time, to SCREENS_AFTER_MS after the black at the most, and to
    // untilMs, the last picture before the programme: its last adverts, a card, a jingle,
    // trailers; with whether that run is over, a picture after it read with the logo, not had, or
    // that far.
    private fun afterLast(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long, ends: List<Long>, untilMs: Long): Pair<List<Picture>, Boolean> {
        val black = lastBlack(s, ends)
        val from = black - LATE_MOST_MS
        val after = pictures.filter { it.atMs > from }
        if (after.isEmpty()) return emptyList<Picture>() to false
        if (after[0].atMs - from > stepMs) return emptyList<Picture>() to true
        var n = 0
        while (n < after.size && after[n].atMs <= minOf(black + SCREENS_AFTER_MS, untilMs) && without(after[n]) && (n == 0 || after[n].atMs - after[n - 1].atMs <= stepMs)) n++
        return after.subList(0, n) to (n < after.size)
    }

    // Whether the picture p was read without FAINT of the logo.
    private fun without(p: Picture): Boolean = p.logo?.let { it < FAINT } == true

    // The last black of s: the first of those ending at ends after its range, where it starts its
    // last advert, or its range's last where there is none.
    private fun lastBlack(s: SeparatedBreak, ends: List<Long>): Long =
        once(ends).firstOrNull { it > s.range.last + Separators.SAME_MS } ?: s.range.last

    // Sooner still, a break that begins at its first black, its first two blacks an advert's slot
    // apart (see begins), where the channel's logo left at most DEPARTED_MOST_MS before it: too
    // little for a programme's end credits and the channel's trailers to come between, only its
    // card or jingle before the adverts and the first of them, as in the middle of a programme.
    // Where it left is the first of the pictures without it up to the black (see left; the programme
    // can read under BreakGuess.GONE with the logo on screen, and each such picture taken in would
    // bring the break 4 s sooner), after DEPARTED_BEFORE read without a gap of which DEPARTED_SHOWN
    // at least had the channel's. One with it in between ends the walk back: passed over, a run of
    // the programme's dark and lit pictures would be taken in. The logo can be lost in the programme's
    // last seconds (M6's, drawn see-through, over a bright scene) or taken off for its credits (Canal
    // J): the break begins DEPARTED_PICTURES pictures after, LATE_MOST_MS more, as a picture shows
    // what is on that long after its time at the most. Over a week of December 2026 on the seven
    // channels placed so, 311 of 1 280 breaks began sooner so, 6 to 15 s by the median of each
    // channel; of the 430 looked at by a looser walk, the programme went on two or three pictures
    // after the logo left in 10 (M6 6, Automoto 3, Canal J's credits once), and in none past where
    // the break would begin. Null where it does not hold.
    private fun departed(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long): Long? {
        val before = pictures.filter { it.atMs <= s.firstMs }
        val i = left(before, s.firstMs, stepMs) ?: return null
        val leftMs = before[i].atMs
        if (s.firstMs - leftMs > DEPARTED_MOST_MS || i < DEPARTED_BEFORE) return null
        val prior = i - DEPARTED_BEFORE until i
        if (prior.any { before[it].logo == null || before[it + 1].atMs - before[it].atMs > stepMs }) return null
        if (prior.count { before[it].logo!! >= BreakGuess.GONE } < DEPARTED_SHOWN) return null
        return leftMs + DEPARTED_PICTURES * stepMs + LATE_MOST_MS
    }

    // Where the programme begins by the pictures before k, its first with the logo back, none at
    // floor or before: k, or the first of STILL to STILL_MOST pictures in a row, STILL_STEP_MS
    // apart at the most, with three other pictures at the most between the last of them and k,
    // that are without the logo but read the same of it, each within STILL_SAME of the one before,
    // the first STILL_LEAST or more. A corner that reads the same from picture to picture is a
    // still shot, as a programme opens with when its logo is drawn otherwise there: on M6 in
    // December 2026 a presenter's 20 s introduction in a studio, read at 0.24 five times in a row,
    // the logo back 8 s later, and a weather forecast's set. Of the 694 breaks placed on eight
    // channels over five days, 12 had such a run there, of 4 to 12 pictures, the other ten of them
    // still adverts (a packshot, a brand in the corner): their landing only comes sooner, by the
    // run's length. Only where every picture from the one before the run to k was read: one that
    // was not tells nothing, as without this. Pictures further apart, as a recording's can be,
    // make no still shot: none were looked at. A marked break's tail (see tail) lands sooner by it
    // too.
    private fun still(pictures: List<Picture>, k: Int, floor: Int): Int {
        fun same(i: Int): Boolean {
            val a = pictures[i].logo ?: return false
            val b = pictures[i + 1].logo ?: return false
            return pictures[i].gone && pictures[i + 1].gone && Math.abs(a - b) <= STILL_SAME && pictures[i + 1].atMs - pictures[i].atMs <= STILL_STEP_MS
        }
        for (last in k - 1 downTo maxOf(k - 1 - STILL_NEAR, floor + 1)) {
            if (pictures[last].logo == null) return k
            var first = last
            while (first - 1 > floor && same(first - 1)) first--
            val count = last - first + 1
            // Nor one that goes on to the floor: where it begins is not seen.
            if (count > STILL_MOST || first - 1 == floor && same(floor)) return k
            if (count >= STILL && (pictures[first].logo ?: 0.0) >= STILL_LEAST) return if (pictures[first - 1].logo != null) first else k
        }
        return k
    }

    // The stretches of the break s that its blacks alone tell are adverts, none later than to: each a
    // chain of its blacks, from its first to its last, each an advert's slot after the one before
    // (see slot), LED_SLOTS slots or more, from the chain's second black to its last. Not from its
    // first, which may be a fade of what comes before it, an advert's slot before the next by
    // chance, as the break's own first; nor to the black after the break's last, which may be the
    // programme's. What lies between two chains, longer or other than an advert's slot, may be
    // anything, as a piece of programme that a show's logo does not tell from the adverts, and is
    // not theirs, but where it lasts no longer than AiredBefore.BLACKS_JOIN_MS within the break's
    // blacks (see AiredBefore.sure). On M6 in December 2026, the 17 breaks read by a show's logo that its pictures
    // agreed with held 12 such gaps, 33 to 88 s long, all of them adverts by their pictures: the
    // chains held 57 % of what lay between each break's second black and the end of its last
    // advert. On the 559 breaks the channel's logo placed there and on the other channels read by
    // their blacks the same days, no chain ended in the programme: the 16 that ended past the
    // logo's return ended in adverts.
    private fun chains(s: SeparatedBreak, to: Long, ends: List<Long>): List<LongRange> {
        val blacks = once(ends)
        val lo = blacks.indexOfFirst { Math.abs(it - s.firstMs) <= Separators.SAME_MS }
        if (lo < 0) return emptyList()
        val out = ArrayList<LongRange>()
        var from = lo
        var i = lo + 1
        while (true) {
            val more = i < blacks.size && blacks[i] <= s.range.last && blacks[i] <= to
            if (!more || !slot(blacks[i] - blacks[i - 1])) {
                if (i - 1 - from >= LED_SLOTS) out += blacks[from + 1]..blacks[i - 1]
                if (!more) return out
                from = i
            }
            i++
        }
    }

    /**
     * Where the adverts of the break [s] are on by its blacks alone, those ending at [ends], the last
     * left out as it can be the programme's: at the first that comes one advert's slot after another
     * and is followed by one more (see [slot]); null where none is. By chance a fade of what comes
     * before them falls a slot from the next black one time in eighteen at the most: one alone takes
     * none of it so.
     */
    private fun paced(s: SeparatedBreak, ends: List<Long>): Long? =
        once(ends).filter { it >= s.firstMs - Separators.SAME_MS && it <= s.range.last }.windowed(3).firstOrNull { (a, b, c) -> slot(b - a) && slot(c - b) }?.get(1)

    /**
     * [kept], the breaks of a live channel by its blacks as [live] has them, each parted from those
     * of [all] before it, kept or not: where the [pictures] do not have the programme back between the
     * end of another and its first black, longer than [INNER_MS] in a row, fades of a programme without
     * the logo there can pass for its first blacks. What is sure of it then begins where its blacks
     * alone tell its adverts are on (see [paced]); where they do not, it is not placed surely, and what
     * they alone tell of it is dropped. Not from one that ends before the pictures read, which do not
     * tell.
     */
    fun parted(kept: List<SeparatedBreak>, all: List<SeparatedBreak>, ends: List<Long>, pictures: List<Picture>): List<SeparatedBreak> {
        val readMs = pictures.firstOrNull()?.atMs ?: return kept
        return kept.map { s ->
            if (all.none { o -> o.firstMs < s.firstMs && o.range.last >= readMs && shownMs(pictures, o.range.last..s.firstMs, ends) <= INNER_MS }) return@map s
            val from = paced(s, ends)
            val sure = s.sure.mapNotNull { r -> from?.let { maxOf(r.first, it)..r.last } }
            val placed = s.placed
            when {
                placed == null -> s.copy(sure = sure)
                from == null || from >= placed.last -> s.copy(weak = true, sure = sure)
                else -> s.copy(placed = from..placed.last, sure = sure)
            }
        }
    }

    // Where the break s of a live channel whose logo is read back late (see
    // PlaybackSource.lateLogo), placed from from, ends surely: at the last black after that and no
    // later than to, where its pictures have the programme back, nor than its own last, the first
    // after its range, that ends an advert by its length, an advert's slot or two after the black
    // before it (see slot); null when none does. The pictures cannot tell where such a channel's
    // programme begins, and a black of its opening falls anywhere: what follows that black, the
    // last advert and the channel's cards most often, is left to the button, as far as to (see
    // AdBreaks.guessedBreak), and is not kept as aired (see AiredReader.around), but for the
    // channel's own trailers that its mark tells (see trailers). Nor can they
    // tell how long a programme without the logo goes on: a black past the break's own, in that
    // programme or in the adverts after it, ends none of its adverts. On Gulli on 9 and 10
    // December 2026, the two breaks that landed 32 and 8 s into a cartoon's opening end so 74
    // and 16 s before it; of the 194 its pictures placed from 1 to 8 December, each had such a
    // black, 18 s before the landing by the median and 29 s on average, a tenth of what was
    // skipped, and a seventh over the 35 of 8 to 10 December.
    private fun advertEnd(s: SeparatedBreak, from: Long, to: Long, ends: List<Long>): Long? {
        val blacks = once(ends)
        val lo = blacks.indexOfFirst { Math.abs(it - s.firstMs) <= Separators.SAME_MS }
        if (lo < 0) return null
        val most = minOf(to, lastBlack(s, ends))
        return (lo + 1 until blacks.size).lastOrNull { blacks[it] > from && blacks[it] <= most && slot(blacks[it] - blacks[it - 1]) }?.let { blacks[it] }
    }

    // Where the channel's own trailers after a break's last advert, ended at end, are still on by
    // the pictures: at the last of a run of pictures with its mark on them (see TrailerMark), the
    // first no later than first after end, each MARK_APART_MS after the one before at the most,
    // none later than to; end where there is none, as on a channel without such a mark (see
    // PlaybackSource.trailerMark). A picture shows what is on some seconds after its time (see
    // LATE_LEAST_MS): at that time the trailer it shows, or what came before it, is on.
    private fun trailers(pictures: List<Picture>, end: Long, to: Long, first: Long = MARK_WITHIN_MS): Long {
        var last = end
        var within = first
        for (p in pictures) {
            if (!p.mark || p.atMs <= end) continue
            if (p.atMs > to || p.atMs - last > within) break
            last = p.atMs
            within = MARK_APART_MS
        }
        return last
    }

    /**
     * The channel's own trailers that follow what [aired] before on a live channel (see
     * [AiredBefore.runs]), by [pictures], those read about the playhead in order: from the end of
     * each stretch of it sure by itself (see [AiredBefore.sure]) to the last of the run of
     * pictures with the channel's mark on them (see [trailers]), the first of them
     * [MARK_AFTER_MS] after that end at the most; none where no picture has the mark, as on a
     * channel without one, nor after what aired before and is sure only with what it touches.
     * Each is sure as far as it goes, and joins what it follows: nothing but the run of marked
     * pictures itself bounds it, not where a break's pictures have the programme back.
     */
    fun airedTrailers(aired: List<LongRange>, pictures: List<Picture>): List<LongRange> {
        if (aired.isEmpty() || pictures.none { it.mark }) return emptyList()
        return AiredBefore.sure(emptyList(), aired).mapNotNull { known ->
            trailers(pictures, known.last, Long.MAX_VALUE, MARK_AFTER_MS).takeIf { it > known.last }?.let { known.last..it }
        }
    }

    // Whether the break s of a live channel, whose pictures up to to (p, as placed gives them) keep
    // the logo longer than AWAY_WITHIN_MS after its second black, begins with adverts that carry a
    // brand in the logo's corner, not with the programme still on: the blacks ending at ends, each
    // once, from its first to the first past the picture before the first without the logo, however
    // late that one shows, are each an advert's slot after the one before (see slot), LED_SLOTS of
    // them or more: the one that ends at its second black and those the pictures show. A fade or a
    // held picture of a programme that goes on past them falls anywhere; one that falls on every
    // slot, as a programme cut to the lengths of adverts would, is not told from them. Of 9 live
    // breaks left unplaced so in three days of eight channels in December 2026, 8 were such adverts
    // and one a film's credits, on for 33 s past two blacks 2.44 s apart: this takes 5 of the 8,
    // each seen on its pictures from end to end, each by three slots, and leaves the credits.
    private fun led(s: SeparatedBreak, p: Place, pictures: List<Picture>, to: Long, ends: List<Long>): Boolean {
        if (p.gone < BREAK_GONE) return false
        val inside = pictures.filter { it.atMs in s.range.first..to }
        val away = inside.indexOfFirst { it.logo != null && it.gone }
        if (away < 1) return false
        val blacks = once(ends)
        val lo = blacks.indexOfFirst { Math.abs(it - s.firstMs) <= Separators.SAME_MS }
        val hi = blacks.indexOfFirst { it > inside[away - 1].atMs + LATE_MOST_MS }
        if (lo < 0 || hi - lo < LED_SLOTS) return false
        return (lo + 1..hi).all { slot(blacks[it] - blacks[it - 1]) }
    }

    /**
     * The breaks the separators ending at [ends] make where the [pictures] of a live channel, [stepMs]
     * apart, have the logo away [AWAY_SPAN_MS] to [BreakGuess.LOGO_MAX_MS], from the first picture
     * without it to the last, over [AWAY_OVER] or fewer in a row with it or not read: [AWAY_BLACKS] or
     * more of them, each counted once, none more than [AWAY_GAP_MS] from the next, after the picture
     * before the first and up to [AWAY_AROUND_MS] after the last, as [Separators.found] gives a break;
     * none that lies over one of [separated], as it gives them, or over another so found. Only a
     * stretch that follows a picture read with the logo: one that begins the pictures read, as when
     * the playback starts in it, or follows one not read, may have begun long before, past
     * [BreakGuess.LOGO_MAX_MS]. To be kept once placed (see AdBreaks.liveSeparated).
     */
    fun awaySeparated(ends: List<Long>, pictures: List<Picture>, stepMs: Long, separated: List<SeparatedBreak>): List<SeparatedBreak> {
        val stretches = ArrayList<LongRange>()
        var from = -1L
        var to = -1L
        var showing = 0
        var after = false
        for ((i, p) in pictures.withIndex()) {
            if (p.logo != null && p.gone) {
                if (from < 0) {
                    from = p.atMs
                    after = i > 0 && pictures[i - 1].logo != null && !pictures[i - 1].gone
                }
                to = p.atMs
                showing = 0
            } else if (from >= 0 && ++showing > AWAY_OVER) {
                if (after) stretches += from..to
                from = -1L
                showing = 0
            }
        }
        if (from >= 0 && after) stretches += from..to
        val sorted = ends.sorted()
        val out = ArrayList<SeparatedBreak>()
        for (stretch in stretches) {
            if (stretch.last - stretch.first !in AWAY_SPAN_MS..BreakGuess.LOGO_MAX_MS) continue
            val inside = ArrayList<Long>()
            for (end in sorted) {
                if (end <= stretch.first - stepMs || end > stretch.last + AWAY_AROUND_MS) continue
                if (inside.isEmpty() || end - inside.last() > Separators.SAME_MS) inside += end
            }
            if (inside.size < AWAY_BLACKS || inside.zipWithNext().any { (a, b) -> b - a > AWAY_GAP_MS }) continue
            val s = SeparatedBreak(inside[1]..inside[inside.size - 2], inside[0])
            if (separated.none { overlap(s, it) } && out.none { overlap(s, it) }) out += s
        }
        return out
    }

    // Whether two breaks by the blacks lie over each other, each from its first black to the one
    // before its last.
    private fun overlap(a: SeparatedBreak, b: SeparatedBreak): Boolean = a.firstMs < b.range.last && a.range.last > b.firstMs

    /**
     * The cues of a caption [segment], a TTML document in its container: each paragraph with
     * something to read, at its begin (hours, minutes and seconds, of so many digits at most) counted
     * from [originMs], its text without its tags, in the order they come; null when it does not end
     * with such a document's end, as an error page served for one or a segment cut short, or with a
     * CDATA section, a paragraph left open, or one to read whose begin is not told so: what is not
     * understood is not read. Read in one pass. On the five channels read in December 2026, each
     * segment held one document and ended with it.
     */
    fun cues(segment: ByteArray, originMs: Long): List<Cue>? {
        val text = String(segment, Charsets.UTF_8)
        if (!END.containsMatchIn(text) || "<![CDATA[" in text) return null
        val out = ArrayList<Cue>()
        var from = 0
        while (true) {
            val open = OPEN.find(text, from) ?: break
            from = open.range.last + 1
            // One closed as it opens has nothing to read.
            if (open.groupValues[1].endsWith('/')) continue
            val close = CLOSE.find(text, from) ?: return null
            val words = SPACE.replace(TAG.replace(text.substring(from, close.range.first), " "), " ").trim(' ')
            if (words.isNotEmpty()) {
                val (hours, minutes, seconds) = (BEGIN.find(open.groupValues[1]) ?: return null).destructured
                out += Cue(originMs + hours.toLong() * 3_600_000L + minutes.toLong() * 60_000L + Math.round(seconds.toDouble() * 1000), words)
            }
            from = close.range.last + 1
        }
        return out
    }

    /**
     * The captions read over the caption [segments] listed, in order of time, from [fromMs] on: their
     * cues in order of time, a shorter one first of two at once, as far as the segments read follow
     * each other from [fromMs]: to the first not read, missing, of no length, or with a cue that is
     * not of its own time, as one counted on another clock would be.
     */
    fun captions(segments: List<CaptionSegment>, fromMs: Long): Said {
        var untilMs = fromMs
        val cues = ArrayList<Cue>()
        for (s in segments) {
            if (s.endMs <= untilMs) continue
            if (s.cues == null || s.endMs <= s.startMs || s.startMs > untilMs + TYPED_GAP_MS) break
            if (s.cues.any { it.atMs < s.startMs - TYPED_GAP_MS || it.atMs > s.endMs + TYPED_GAP_MS }) break
            cues += s.cues
            untilMs = s.endMs
        }
        return Said(untilMs, cues.sortedWith(compareBy<Cue> { it.atMs }.thenBy { it.text.length }))
    }

    /**
     * The time of the first of [cues], in order of time, that the next grows out of, as a line typed
     * live does (see [TYPED_LEAST]); null when none does.
     */
    fun typed(cues: List<Cue>): Long? =
        cues.zipWithNext().firstOrNull { (a, b) ->
            a.text.length >= TYPED_LEAST && b.text.length > a.text.length && b.text.startsWith(a.text) && b.atMs - a.atMs <= TYPED_WITHIN_MS
        }?.first?.atMs

    /**
     * Where the break the stream marks to end at [endMs] ends with its tail, by the [pictures] read
     * about there: [TAIL_EARLY_MS] before the programme comes back after it (see [placed]), where
     * that is later than [endMs]; null where they do not tell, the logo they were read by is not the
     * channel's ([channel]), or the programme is back by then. On TF1, TMC, TFX, TF1 Séries Films and
     * LCI in December 2026, the channel's own adverts, trailers and sponsors' cards followed those the
     * stream marks, which the service puts in, for 10 s to 8 minutes. With the caption segments read
     * about there ([read], as [captions] takes them), the programme is back by the first line typed
     * live after [endMs], when that comes before the pictures have it back; null where they were not
     * read from [endMs] to [TYPED_WITHIN_MS] past there, a line typed then still telling: so with
     * none of them; null too where they and the pictures have the programme back at [endMs] under
     * a logo read too faintly to tell (see [spoken]). With null for them, by the pictures alone, as
     * a test asks.
     */
    fun tail(endMs: Long, pictures: List<Picture>, channel: Boolean, read: List<CaptionSegment>?): Long? {
        if (!channel) return null
        val to = placed(SeparatedBreak(endMs..endMs, endMs), pictures).toMs ?: return null
        var back = to
        if (read != null) {
            val said = captions(read, endMs)
            if (said.untilMs < to + TYPED_WITHIN_MS) return null
            typed(said.cues.filter { it.atMs >= endMs })?.takeIf { it < to }?.let { back = it }
            if (spoken(endMs, back - TAIL_EARLY_MS, pictures, said.cues)) return null
        }
        return (back - TAIL_EARLY_MS).takeIf { it > endMs }
    }

    // Whether what follows the mark's end at endMs, up to where its tail would land or SPOKEN_MS
    // on, SPOKEN_LEAST_MS or more, is the programme back with a logo read too faintly to tell:
    // caption lines begin at the pace of a dialogue, SPOKEN_LINES a minute or more, and two
    // pictures in five or more read the logo at FAINT or more. On TF1 in December 2026 four tails
    // of an afternoon's films went 57 to 76 s into them so, the film back at the mark's end with
    // its logo at half its share over bright pictures: 34 to 38 lines in the minute, the logo at
    // FAINT or more in 8 to 14 of 15 pictures. Of the other 312 tails of five channels over five
    // days none had both: trailers and adverts with as many lines showed the logo in 3 pictures of
    // 15 at the most, and where it read so in 6 or more, 20 lines at the most began.
    private fun spoken(endMs: Long, landing: Long, pictures: List<Picture>, cues: List<Cue>): Boolean {
        val until = minOf(landing, endMs + SPOKEN_MS)
        if (until - endMs < SPOKEN_LEAST_MS) return false
        val lines = cues.filter { it.atMs >= endMs && it.atMs < until }.distinct().size
        val seen = pictures.filter { it.logo != null && it.atMs > endMs && it.atMs <= until }
        val faint = seen.count { (it.logo ?: 0.0) >= FAINT }
        return lines * 60_000L >= SPOKEN_LINES * (until - endMs) && seen.isNotEmpty() && faint * 5 >= seen.size * 2
    }

    // Whether the pictures of a break have the logo away from enough of them, the first soon enough
    // after its second black, for its blacks to be a break's.
    private fun agree(p: Place): Boolean = p.seen > 0 && p.gone >= BREAK_GONE && p.awayMs != null && p.awayMs <= AWAY_WITHIN_MS

    // Where a break placed so ends: where the programme comes back, WEAK_EARLY pictures sooner
    // without a strong logo; null where the pictures do not tell.
    private fun back(p: Place, stepMs: Long, strong: Boolean): Long? = p.toMs?.let { it - if (strong) 0 else WEAK_EARLY * stepMs }

    /**
     * Whether the break [s] lies within one of [guesses], a recording's breaks by its pictures and
     * captions: where the programme is away by those too, so that blacks in a programme, on a
     * channel that has none between its adverts, never make one.
     */
    fun confirmed(s: SeparatedBreak, guesses: List<Guess>): Boolean = guesses.any { it.range.first <= s.range.first && s.range.last <= it.range.last }

    /** The stretches of a recording where its [pictures] have the logo away [least] of them in a row or more. */
    fun away(pictures: List<Picture>, least: Int): List<LongRange> {
        val out = ArrayList<LongRange>()
        var from = -1
        for (i in 0..pictures.size) {
            val p = pictures.getOrNull(i)
            if (p != null && p.logo != null && p.gone) {
                if (from < 0) from = i
                continue
            }
            if (from >= 0 && i - from >= least) out += pictures[from].atMs..pictures[i - 1].atMs
            from = -1
        }
        return out
    }

    // Whether the RUN pictures from k on (dir 1), or up to k (dir -1), are the programme; null when
    // one of them was not read or is past either end. Looking for where it comes back, a picture
    // without the show's own logo is told by the channel's alone: the programme that follows a break
    // may be another one, without it, and was taken for the adverts as far as a corner of its own
    // scored like that logo.
    private fun programme(pictures: List<Picture>, k: Int, dir: Int): Boolean? {
        val from = if (dir > 0) k else k - RUN + 1
        if (from < 0 || from + RUN > pictures.size) return null
        val run = pictures.subList(from, from + RUN)
        if (run.any { it.logo == null }) return null
        val share = { p: Picture -> both(p, dir > 0) }
        return share(pictures[k]) >= BreakGuess.GONE && run.map(share).sorted()[RUN / 2] >= BACK
    }

    // How much of the logos a picture has: the mean of the channel's and the show's own, or the
    // channel's alone where the show's is not seen and [back]; or the more of the two.
    private fun both(p: Picture, back: Boolean): Double {
        val logo = p.logo ?: return 0.0
        return if (p.show == null || (back && p.show < BreakGuess.GONE)) logo else (logo + p.show) / 2
    }

    private fun either(p: Picture): Double {
        val logo = p.logo ?: return 0.0
        return if (p.show == null) logo else maxOf(logo, p.show)
    }
}
