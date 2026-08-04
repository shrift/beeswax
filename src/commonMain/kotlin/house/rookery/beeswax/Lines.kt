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
        while (start < to) {
            var end = source.indexOf('\n', start)
            if (end == -1 || end > to) end = to
            val raw = source.substring(start, end)
            val sb = StringBuilder(raw)
            for (cs in commentSpans) {
                if (cs.end <= start || cs.start >= end) continue
                val a = maxOf(cs.start, start) - start
                val b = minOf(cs.end, end) - start
                for (k in a until b) sb.setCharAt(k, ' ')
            }
            lines += Line(Span(start, end), raw, sb.toString())
            start = end + 1
        }
        return lines
    }
}
