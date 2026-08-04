package house.rookery.beeswax

/**
 * One physical line of the body. [visible] is [raw] with comment-covered characters
 * blanked to spaces — used ONLY for classification (blank? header? note?), never for
 * content extraction, so spans stay exact.
 */
internal data class Line(val span: Span, val raw: String, val visible: String)

internal object Lines {

    fun split(source: String, from: Int, to: Int, commentSpans: List<Span>): List<Line> {
        val lines = mutableListOf<Line>()
        var start = from
        // Cursor into commentSpans: since commentSpans is sorted and non-overlapping
        // (Comments.scan produces it left-to-right) and `start` only grows, a span
        // that has fully ended before the current line can never matter again — so
        // the cursor only ever advances, making the whole split O(lines + spans)
        // instead of O(lines * spans).
        var cursor = 0
        while (start < to) {
            var end = source.indexOf('\n', start)
            if (end == -1 || end > to) end = to
            val raw = source.substring(start, end)
            val sb = StringBuilder(raw)
            while (cursor < commentSpans.size && commentSpans[cursor].end <= start) cursor++
            var idx = cursor
            while (idx < commentSpans.size && commentSpans[idx].start < end) {
                val cs = commentSpans[idx]
                if (cs.end > start) {
                    val a = maxOf(cs.start, start) - start
                    val b = minOf(cs.end, end) - start
                    for (k in a until b) sb.setCharAt(k, ' ')
                }
                idx++
            }
            lines += Line(Span(start, end), raw, sb.toString())
            start = end + 1
        }
        return lines
    }
}
