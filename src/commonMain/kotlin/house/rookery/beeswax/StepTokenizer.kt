package house.rookery.beeswax

/**
 * Scans one step paragraph for inline tokens. Operates on the ORIGINAL source —
 * nothing is ever copied or normalized; comments are skipped via their spans.
 * [TextRun.text] is always a byte-faithful substring of the source: a backslash
 * that escapes a sigil (see [isEscapedSigil]) is NOT stripped here, it just stops
 * the sigil from opening a token and flows into the surrounding text run like any
 * other character. Unescaping backslashes for display is a consumer concern.
 */
internal object StepTokenizer {

    fun tokenize(source: String, range: Span, commentSpans: List<Span>): List<InlineItem> {
        // Clip comments to the range so partially-overlapping block comments still skip cleanly.
        // commentSpans is sorted and non-overlapping (Comments.scan produces it left-to-right),
        // so both its starts and ends are non-decreasing — binary search for the first span
        // that could possibly overlap this step, then walk forward only through spans that
        // actually do. tokenize is called once per step, so a full-list re-scan here would be
        // O(steps * comments) — exactly the quadratic blowup this pass eliminates, and it can
        // dominate a comment-heavy document even though it looks like "once per step, cheap."
        // The narrowed `comments` list this produces is small (bounded by spans genuinely
        // inside this one step), so the per-token lookups below (parseBraces/parseNote/
        // parseName) are left as plain linear scans over it — bounded by token length, not
        // worth their own cursor/binary-search.
        var lo = 0
        var hi = commentSpans.size
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (commentSpans[mid].end <= range.start) lo = mid + 1 else hi = mid
        }
        val comments = mutableListOf<Span>()
        var scan = lo
        while (scan < commentSpans.size && commentSpans[scan].start < range.end) {
            val c = commentSpans[scan]
            if (c.end > range.start) {
                comments += Span(maxOf(c.start, range.start), minOf(c.end, range.end))
            }
            scan++
        }
        val items = mutableListOf<InlineItem>()
        var textStart = range.start
        var i = range.start
        // Cursor into `comments`: it is sorted (order preserved from commentSpans),
        // and `i` only ever moves forward (single-char steps or jumps to a token's/
        // comment's end), so this only ever advances — turning the per-character
        // "is there a comment starting exactly here" check from an O(m) scan into
        // an amortized O(1) one.
        var cIdx = 0

        fun flushText(upTo: Int) {
            if (upTo > textStart) {
                items += TextRun(Span(textStart, upTo), source.substring(textStart, upTo))
            }
        }

        while (i < range.end) {
            while (cIdx < comments.size && comments[cIdx].start < i) cIdx++
            val comment = if (cIdx < comments.size && comments[cIdx].start == i) comments[cIdx] else null
            if (comment != null) {
                flushText(i)
                i = comment.end
                textStart = i
                continue
            }
            val c = source[i]
            if ((c == '@' || c == '#' || c == '~') && !isEscapedSigil(source, range.start, i)) {
                val token: InlineItem? = when (c) {
                    '@' -> parseIngredient(source, i, range.end, comments)
                    '#' -> parseCookware(source, i, range.end, comments)
                    else -> parseTimer(source, i, range.end, comments)
                }
                if (token != null) {
                    flushText(i)
                    items += token
                    i = token.span.end
                    textStart = i
                    continue
                }
            }
            i++
        }
        flushText(range.end)
        return items
    }

    /**
     * Reference (cookcli 0.32.1) probes: a single backslash immediately before a
     * sigil escapes it — `\@3:33`, `\#24` never open a token, and the CLI renders
     * the text with the backslash stripped. Two backslashes escape each other and
     * leave the sigil live — `\\@salt` renders as a literal `\` followed by a REAL
     * ingredient `salt`. So a naive "is the immediately preceding char a backslash"
     * check is wrong on the double-backslash case: it must count the *contiguous*
     * run of backslashes ending right before [pos] and use parity (odd = escaped,
     * even = the backslashes paired off and the sigil is live), matching the
     * reference exactly. The scan never reads before [rangeStart] — a backslash
     * belonging to a previous step/comment can never reach across the boundary.
     * Escapes and comments are treated as non-interacting (this scan ignores
     * comment spans entirely); the corpus has no case where a comment sits between
     * a backslash and a sigil, so that interaction is left unhandled by design.
     */
    private fun isEscapedSigil(source: String, rangeStart: Int, pos: Int): Boolean {
        var count = 0
        var j = pos - 1
        while (j >= rangeStart && source[j] == '\\') {
            count++
            j--
        }
        return count % 2 == 1
    }

    // ---- name scanning -------------------------------------------------------

    /**
     * A name character is anything except whitespace, the structural set, and
     * Unicode punctuation — so `.,;:!?-` terminate a single-word name while
     * accented letters, digits, and emoji are all valid name characters.
     */
    private fun isNameChar(c: Char): Boolean {
        if (c.isWhitespace()) return false
        if (c in "@#~{}()[]%") return false
        if (c.isLetterOrDigit()) return true
        return when (c.category) {
            CharCategory.DASH_PUNCTUATION,
            CharCategory.START_PUNCTUATION,
            CharCategory.END_PUNCTUATION,
            CharCategory.CONNECTOR_PUNCTUATION,
            CharCategory.OTHER_PUNCTUATION,
            CharCategory.INITIAL_QUOTE_PUNCTUATION,
            CharCategory.FINAL_QUOTE_PUNCTUATION -> false
            else -> true // surrogates, marks, misc symbols (emoji)
        }
    }

    private data class NameParse(val nameSpan: Span, val next: Int)

    /**
     * Multi-word rule (per the spec EBNF): the name opens with a maximal
     * name-char run (the "word"), and if a '{' follows later on the same
     * line, EVERY character up to it — including spaces, digits, and
     * punctuation like '-' — joins the name (right-trimmed of trailing
     * spaces). The tail scan stops short, though, at whichever comes first:
     * a line break, another sigil ('@', '#', '~' — reference: cookcli 0.32.1
     * tokenizes "@salt, then @pepper{1%tsp}" as two separate ingredients,
     * not one name that swallows the second '@'), or the start of a comment
     * claim (reference: "@salt -- see {2%g}" does not absorb the comment's
     * '{' into the name). Only when none of those interrupt before a '{' is
     * reached does the multi-word name form; otherwise (or for timers, which
     * never allow multi-word names) the single-word rule applies. Returns
     * null when no valid name starts here (e.g. "@ 5").
     */
    private fun parseName(source: String, nameStart: Int, limit: Int, multiWord: Boolean, comments: List<Span>): NameParse? {
        // A name must BEGIN with a name character: "@ home {later}" is text, not a token.
        if (nameStart >= limit || !isNameChar(source[nameStart])) return null
        if (multiWord) {
            var j = nameStart
            while (j < limit && isNameChar(source[j])) j++
            // Cap the tail scan at the nearest comment claim, if any, so a
            // comment's own text (which may contain '{') never gets pulled in.
            val commentStart = comments.filter { it.start in j..limit }.minOfOrNull { it.start } ?: limit
            var k = j
            while (k < limit && k < commentStart &&
                source[k] != '{' && source[k] != '\n' &&
                source[k] != '@' && source[k] != '#' && source[k] != '~'
            ) k++
            if (k < limit && k < commentStart && source[k] == '{') {
                var end = k
                while (end > nameStart && source[end - 1] == ' ') end--
                if (end > nameStart) return NameParse(Span(nameStart, end), k)
            }
        }
        var j = nameStart
        while (j < limit && isNameChar(source[j])) j++
        return if (j > nameStart) NameParse(Span(nameStart, j), j) else null
    }

    // ---- braces and notes ----------------------------------------------------

    private data class BraceParse(val amount: Amount, val end: Int)

    private fun parseBraces(source: String, braceStart: Int, limit: Int, comments: List<Span>): BraceParse? {
        if (braceStart >= limit || source[braceStart] != '{') return null
        val close = source.indexOf('}', braceStart + 1)
        if (close == -1 || close >= limit) return null
        // Comments are claimed strictly left-to-right: a comment starting inside
        // the group means "-- …}" belongs to the comment, not the braces. The
        // group is invalid — degrade exactly like the unclosed-brace case.
        if (comments.any { it.start > braceStart && it.start < close }) return null
        val inside = source.substring(braceStart + 1, close)
        if ('\n' in inside) return null // braces never span lines
        val percent = inside.indexOf('%')
        val quantityText: String
        val unit: String?
        if (percent >= 0) {
            quantityText = inside.substring(0, percent).trim()
            unit = inside.substring(percent + 1).trim()
        } else {
            quantityText = inside.trim()
            unit = null
        }
        return BraceParse(Amount(Span(braceStart, close + 1), quantityText, unit), close + 1)
    }

    private data class NoteParse(val note: String, val span: Span, val end: Int)

    private fun parseNote(source: String, parenStart: Int, limit: Int, comments: List<Span>): NoteParse? {
        if (parenStart >= limit || source[parenStart] != '(') return null
        val close = source.indexOf(')', parenStart + 1)
        if (close == -1 || close >= limit) return null
        // Same left-to-right comment rule as parseBraces.
        if (comments.any { it.start > parenStart && it.start < close }) return null
        val text = source.substring(parenStart + 1, close)
        if ('\n' in text) return null
        return NoteParse(text, Span(parenStart, close + 1), close + 1)
    }

    // ---- token parsers ---------------------------------------------------------

    private data class TargetParse(val target: IntermediateTarget, val span: Span)

    /**
     * The `(…)` of an intermediate reference, starting at [parenStart]: an optional `=`
     * (a section, not a step), an optional `~` (counted back from here, not from the top),
     * then a whole number of at least 1. Nothing else may be inside, spaces included.
     */
    private fun parseTarget(source: String, parenStart: Int, limit: Int, comments: List<Span>): TargetParse? {
        if (parenStart >= limit || source[parenStart] != '(') return null
        var j = parenStart + 1
        val section = j < limit && source[j] == '='
        if (section) j++
        val relative = j < limit && source[j] == '~'
        if (relative) j++
        val digitsStart = j
        while (j < limit && source[j] in '0'..'9') j++
        if (j == digitsStart || j >= limit || source[j] != ')') return null
        if (comments.any { it.start > parenStart && it.start <= j }) return null
        // Longer than any recipe has steps; also keeps toInt from overflowing.
        if (j - digitsStart > 6) return null
        val number = source.substring(digitsStart, j).toInt()
        if (number < 1) return null
        val kind = if (section) IntermediateTarget.Kind.SECTION else IntermediateTarget.Kind.STEP
        return TargetParse(IntermediateTarget(kind, relative, number), Span(parenStart, j + 1))
    }

    /** `@&(target)name{}`: a reference to an earlier step's or section's result. See [IntermediateToken]. */
    private fun parseIntermediate(source: String, at: Int, limit: Int, comments: List<Span>): IntermediateToken? {
        val target = parseTarget(source, at + 2, limit, comments) ?: return null
        val name = parseName(source, target.span.end, limit, multiWord = true, comments) ?: return null
        val braces = parseBraces(source, name.next, limit, comments)
        var end = braces?.end ?: name.nameSpan.end
        val note = braces?.let { parseNote(source, it.end, limit, comments) }
        if (note != null) end = note.end
        return IntermediateToken(
            span = Span(at, end),
            name = name.nameSpan.textIn(source),
            nameSpan = name.nameSpan,
            target = target.target,
            targetSpan = target.span,
            amount = braces?.amount,
            note = note?.note,
            noteSpan = note?.span,
        )
    }

    private fun parseIngredient(source: String, at: Int, limit: Int, comments: List<Span>): InlineItem? {
        if (at + 1 < limit && source[at + 1] == '&') return parseIntermediate(source, at, limit, comments)
        val name = parseName(source, at + 1, limit, multiWord = true, comments) ?: return null
        val braces = parseBraces(source, name.next, limit, comments)
        var end = braces?.end ?: name.nameSpan.end
        var note: NoteParse? = null
        if (braces != null) {
            // Notes require braces: parseNote runs only after a successful braces
            // group, so "@salt(crushed)" keeps "(crushed)" as plain text.
            note = parseNote(source, braces.end, limit, comments)
            if (note != null) end = note.end
        }
        return IngredientToken(
            span = Span(at, end),
            name = name.nameSpan.textIn(source),
            nameSpan = name.nameSpan,
            amount = braces?.amount,
            note = note?.note,
            noteSpan = note?.span,
        )
    }

    private fun parseCookware(source: String, at: Int, limit: Int, comments: List<Span>): CookwareToken? {
        val name = parseName(source, at + 1, limit, multiWord = true, comments) ?: return null
        val braces = parseBraces(source, name.next, limit, comments)
        val end = braces?.end ?: name.nameSpan.end
        return CookwareToken(
            span = Span(at, end),
            name = name.nameSpan.textIn(source),
            nameSpan = name.nameSpan,
            amount = braces?.amount,
        )
    }

    private fun parseTimer(source: String, at: Int, limit: Int, comments: List<Span>): TimerToken? {
        val name = parseName(source, at + 1, limit, multiWord = false, comments)
        val braces = parseBraces(source, name?.next ?: (at + 1), limit, comments)
        if (name == null && braces == null) return null // "~ {5}" and "~ 5" stay text
        if (braces == null) {
            // Documented fallback leak: "~rest{never-closed" still yields the bare
            // named timer "rest" — the "{never-closed" tail stays in the prose text.
            return TimerToken(Span(at, name!!.nameSpan.end), name.nameSpan.textIn(source), name.nameSpan, null)
        }
        return TimerToken(
            span = Span(at, braces.end),
            name = name?.nameSpan?.textIn(source),
            nameSpan = name?.nameSpan,
            amount = braces.amount,
        )
    }
}
