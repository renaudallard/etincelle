// Copyright (c) 2026 Renaud Allard <renaud@allard.it>
// SPDX-License-Identifier: BSD-2-Clause

package it.allard.etincelle.core.player

/**
 * A picture of a recording, as far as placing its breaks goes (see [PlacedBreaks]): at [atMs], its
 * share of the logo against the usual picture's ([logo], null when it was not read), of the show's
 * own beside it ([show], null without one), and whether it is without the logo ([gone]).
 */
data class Picture(val atMs: Long, val logo: Double?, val show: Double?, val gone: Boolean)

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
 * only by one learnt [PLACING_LOGO] strong at least (see [live]).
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
    const val PLACING_LOGO = 30.0

    // A break placed by its pictures must have the logo away within this long of its second black:
    // then that black is in the adverts, not one of the programme's that the run of blacks took in.
    // Adverts with a brand in the logo's corner kept it at most 16 s.
    private const val AWAY_WITHIN_MS = 24_000L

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
    private const val FAINT = 0.4

    // A break placed by its pictures shows the logo no longer than this in a row, from the first
    // picture to the last: adverts with a brand in the logo's corner did for up to 28 s in the
    // recordings checked, where a weather forecast between two blocks of adverts, which the blacks
    // can join into one break, shows it for a minute or more. As BreakGuess.INNER, nine pictures 4 s
    // apart.
    private const val INNER_MS = 32_000L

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

    // The TTML of a caption segment, in classes that are the same on every platform and as the cast
    // receiver's: the document's end (its closing, or the opening of one with nothing in it, closed
    // at once), a paragraph's opening with its attributes, its closing, its begin.
    private const val PREFIX = "(?:[A-Za-z][A-Za-z0-9_.-]*:)?"
    private val END = Regex("</${PREFIX}tt[ \\t\\r\\n]*>|<${PREFIX}tt(?:[ \\t\\r\\n][^<>]*)?/>")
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
     * comes before them, or one more where it has [BACK], but not past the first after its second
     * black, as its blacks may run on into the programme's; each null where the pictures do not
     * tell, as at the end of a recording. [gone] is the share of its [seen] pictures without the
     * logo, and [awayMs] how long after its second black the first of them without it comes, null
     * when none.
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
            while (true) {
                if (k - 1 > floor && pictures[k - 1].logo != null && either(pictures[k - 1]) >= FAINT) {
                    k--
                    continue
                }
                // A dark picture or two of the programme, or of its logo flickering, does not end the
                // walk when the logo shows again before them, nor three when it shows there as
                // through the programme.
                k -= (2..DARK + 2).firstOrNull { d ->
                    k - d > floor && (1..d).all { pictures[k - it].logo != null } &&
                        either(pictures[k - d]) >= if (d > DARK + 1) BACK else BreakGuess.GONE
                } ?: break
            }
            if (pictures[k - 1].logo != null) toMs = pictures[k - 1].atMs
        }
        val gone = core.count { it.gone }.toDouble() / maxOf(1, core.size)
        return Place(fromMs, toMs, gone, core.size, core.firstOrNull { it.gone }?.let { it.atMs - second })
    }

    // How long the longest run of pictures with the logo in range lasts, from its first picture to its
    // last.
    private fun shownMs(pictures: List<Picture>, range: LongRange): Long {
        var first = -1L
        var most = 0L
        for (p in pictures) {
            // One not read tells nothing: it neither ends a run nor begins one.
            if (p.atMs !in range || p.logo == null) continue
            if (!p.gone) {
                if (first < 0) first = p.atMs
                most = maxOf(most, p.atMs - first)
            } else {
                first = -1L
            }
        }
        return most
    }

    /**
     * The breaks of [separated] in a recording that count. Where [place], by its [pictures],
     * [stepMs] apart, the logo learnt [strong] or not: where they have it away from [BREAK_GONE] of
     * those in it, within [AWAY_WITHIN_MS] of its second black, and the programme comes back after
     * it, placed by them (see [SeparatedBreak.placed]), as long as they show the logo no longer than
     * [INNER_MS] in a row where it is placed: from where the programme stops when the logo
     * is strong, else from its second black, to where it comes back, [WEAK_EARLY] pictures sooner
     * when the logo is not strong. Otherwise where it lies within one of [guesses] by the captions
     * and pictures: its blacks may run on into those of the programme, and only its pictures can
     * tell where it ends. Not where they have the programme back by its start.
     */
    fun counted(separated: List<SeparatedBreak>, guesses: List<Guess>, pictures: List<Picture>?, stepMs: Long, strong: Boolean, place: Boolean): List<SeparatedBreak> =
        separated.mapNotNull { s ->
            val p = if (place && pictures != null) placed(s, pictures) else null
            val fromMs = p?.let { if (strong) it.fromMs ?: s.range.first else s.range.first }
            val toMs = p?.let { back(it, stepMs, strong) }
            if (pictures != null && p != null && agree(p) && fromMs != null && toMs != null && toMs > fromMs) {
                // Showing the logo too long: a piece of the programme the blacks joined to the adverts on
                // both sides, which no guess around it makes a break.
                if (shownMs(pictures, fromMs..toMs) <= INNER_MS) s.copy(placed = fromMs..toMs) else null
            } else if (p != null && agree(p) && toMs != null) {
                // The programme back by its start: a skip by its blacks would only go over some of it.
                null
            } else if (confirmed(s, guesses)) {
                s
            } else {
                null
            }
        }

    /**
     * The break [s] of a live channel, by the blacks between its adverts, as the [pictures] of the
     * channel read around it place it (see [placed]), [stepMs] apart: ending [WEAK_EARLY] pictures
     * before the programme comes back, whatever the logo's strength, as a programme can begin before
     * its logo shows (its opening dark, or the logo drawn otherwise: on Gulli and TIJI in December
     * 2026, up to 4 s of it with a strong logo), where they have it away from [BREAK_GONE] of those
     * in it, within [AWAY_WITHIN_MS] of its second black (see [SeparatedBreak.placed]); null where
     * they show the logo longer than [INNER_MS] in a row up to there, a piece of the programme the
     * blacks joined to the adverts on both sides, which is then no break by them, or have the
     * programme back by its second black, where a skip by its blacks would only go over some of it;
     * [s] itself where they do not tell yet, as before the programme is back, or where the logo they
     * were read by is not the channel's, learnt in an upper corner ([channel]), but a show's own: that
     * may come back after its programme does (on M6 in December 2026, 12 s after it). By the
     * channel's learnt weaker than [PLACING_LOGO] ([placing]), which scores little over some of the
     * programme and so can see it back late, placed as by a stronger one but [SeparatedBreak.weak]:
     * offered, skipped unasked only where every break is. Not where it begins: before its second
     * black, the end of a programme and its credits can pass for its start.
     */
    fun live(s: SeparatedBreak, pictures: List<Picture>, stepMs: Long, channel: Boolean, placing: Boolean = channel): SeparatedBreak? {
        if (!channel) return s
        val p = placed(s, pictures)
        val to = back(p, stepMs, strong = false)
        if (to == null || !agree(p)) return s
        if (to <= s.range.first || shownMs(pictures, s.range.first..to) > INNER_MS) return null
        return s.copy(placed = s.range.first..to, weak = !placing)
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
     * from [originMs], its text without its tags, in the order they come; null when it does not hold
     * such a document to its end, as an error page served for one, or with a CDATA section, a
     * paragraph left open, or one to read whose begin is not told so: what is not understood is not
     * read. Read in one pass.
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
     * none of them. With null for them, by the pictures alone, as a test asks.
     */
    fun tail(endMs: Long, pictures: List<Picture>, channel: Boolean, read: List<CaptionSegment>?): Long? {
        if (!channel) return null
        val to = placed(SeparatedBreak(endMs..endMs, endMs), pictures).toMs ?: return null
        var back = to
        if (read != null) {
            val said = captions(read, endMs)
            if (said.untilMs < to + TYPED_WITHIN_MS) return null
            typed(said.cues.filter { it.atMs >= endMs })?.takeIf { it < to }?.let { back = it }
        }
        return (back - TAIL_EARLY_MS).takeIf { it > endMs }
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
