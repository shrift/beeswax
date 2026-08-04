package house.rookery.beeswax

/**
 * Context-free scan for Cooklang comments in [from, to):
 *  - `[- … -]` block comments (unclosed runs to the end of the range)
 *  - `--` line comments — but ONLY a run of exactly two dashes; `---` and longer
 *    runs are plain text (canonical suite: testMetadataBreak vs testComments).
 * Returned spans are non-overlapping and in source order. Line comment spans do
 * NOT include the terminating newline.
 *
 * Callers pass `to == source.length` in this codebase; a `to` that cuts inside a
 * dash run or a block comment clips mechanically (spans clamp to `to`) — the
 * dash-run count only ever looks at characters within [from, to).
 */
internal object Comments {

    fun scan(source: String, from: Int, to: Int): List<Span> {
        val spans = mutableListOf<Span>()
        var i = from
        while (i < to) {
            val c = source[i]
            if (c == '[' && i + 1 < to && source[i + 1] == '-') {
                val close = source.indexOf("-]", i + 2)
                val end = if (close == -1 || close + 2 > to) to else close + 2
                spans += Span(i, end)
                i = end
            } else if (c == '-') {
                var runEnd = i
                while (runEnd < to && source[runEnd] == '-') runEnd++
                if (runEnd - i == 2) {
                    var end = source.indexOf('\n', i)
                    if (end == -1 || end > to) end = to
                    spans += Span(i, end)
                    i = end
                } else {
                    i = runEnd
                }
            } else {
                i++
            }
        }
        return spans
    }
}
