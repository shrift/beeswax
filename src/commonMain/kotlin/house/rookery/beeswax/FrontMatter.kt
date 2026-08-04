package house.rookery.beeswax

internal data class FrontMatterResult(
    val entries: List<MetadataEntry>,
    /** Offset of the first character after the closing fence line, 0 when no front matter. */
    val bodyStart: Int,
)

/**
 * Shallow YAML front matter: a leading `---` line, `key: value` lines (split on the
 * first colon, both sides trimmed), and a closing `---` line. Nested YAML is out of
 * scope by design — the corpus only uses flat scalar values.
 */
internal object FrontMatter {

    fun scan(source: String): FrontMatterResult {
        val none = FrontMatterResult(emptyList(), 0)
        val firstLineEnd = source.indexOf('\n')
        if (firstLineEnd == -1 || source.substring(0, firstLineEnd).trimEnd('\r') != "---") return none

        val entries = mutableListOf<MetadataEntry>()
        var lineStart = firstLineEnd + 1
        while (lineStart <= source.length) {
            val newline = source.indexOf('\n', lineStart)
            val lineEnd = if (newline == -1) source.length else newline
            val line = source.substring(lineStart, lineEnd).trimEnd('\r')

            if (line.trim() == "---") {
                val bodyStart = if (lineEnd == source.length) lineEnd else lineEnd + 1
                return FrontMatterResult(entries, bodyStart)
            }

            parseKeyValueLine(line, Span(lineStart, lineEnd), 0, MetadataOrigin.FRONT_MATTER)?.let { entries += it }
            if (newline == -1) break
            lineStart = lineEnd + 1
        }
        return none // opening fence but no closing fence: not front matter
    }
}
