package house.rookery.beeswax

/**
 * Groups body lines into sections/blocks:
 *  - blank (or fully-commented) lines separate paragraphs
 *  - consecutive plain lines form one Step
 *  - consecutive `>` lines form one Note
 *  - a line starting with `=` is a section header (`== Name ==`, trailing = optional)
 *  - `>> key: value` is an inline metadata entry
 */
internal object BlockParser {

    fun parse(
        source: String,
        lines: List<Line>,
        commentSpans: List<Span>,
    ): Pair<List<Section>, List<MetadataEntry>> {
        val sections = mutableListOf<Section>()
        val inlineMetadata = mutableListOf<MetadataEntry>()
        var currentName: String? = null
        var currentHeaderSpan: Span? = null
        var blocks = mutableListOf<Block>()
        val pendingStepLines = mutableListOf<Line>()
        val pendingNoteLines = mutableListOf<Line>()

        fun flushStep() {
            if (pendingStepLines.isEmpty()) return
            val span = Span(pendingStepLines.first().span.start, pendingStepLines.last().span.end)
            val items = StepTokenizer.tokenize(source, span, commentSpans)
            if (items.isNotEmpty()) blocks += Step(span, items)
            pendingStepLines.clear()
        }

        fun flushNote() {
            if (pendingNoteLines.isEmpty()) return
            val span = Span(pendingNoteLines.first().span.start, pendingNoteLines.last().span.end)
            val text = pendingNoteLines.joinToString(" ") { it.visible.trim().removePrefix(">").trim() }
            blocks += Note(span, text)
            pendingNoteLines.clear()
        }

        fun flushBlocks() {
            flushStep()
            flushNote()
        }

        fun flushSection() {
            flushBlocks()
            if (blocks.isNotEmpty() || currentName != null) {
                // Full extent: header line (or first block for the implicit section)
                // through the last block's end. The guard guarantees at least one of
                // currentHeaderSpan / blocks is present.
                val start = currentHeaderSpan?.start ?: blocks.first().span.start
                val end = blocks.lastOrNull()?.span?.end ?: currentHeaderSpan!!.end
                sections += Section(Span(start, end), currentName, currentHeaderSpan, blocks.toList())
            }
            blocks = mutableListOf()
        }

        for (line in lines) {
            val trimmed = line.visible.trim()
            when {
                trimmed.isEmpty() -> flushBlocks()

                trimmed.startsWith("=") -> {
                    flushSection()
                    currentName = trimmed.trim('=').trim().ifEmpty { null }
                    currentHeaderSpan = line.span
                }

                trimmed.startsWith(">>") -> {
                    flushBlocks()
                    val vis = line.visible
                    val arrow = vis.indexOf(">>")
                    val colon = vis.indexOf(':', arrow + 2)
                    if (colon >= 0) {
                        val key = vis.substring(arrow + 2, colon).trim()
                        val afterColon = vis.substring(colon + 1)
                        val value = afterColon.trim()
                        if (key.isNotEmpty()) {
                            val valueStart = line.span.start + colon + 1 +
                                (afterColon.length - afterColon.trimStart().length)
                            inlineMetadata += MetadataEntry(
                                key = key,
                                value = value,
                                span = line.span,
                                valueSpan = Span(valueStart, valueStart + value.length),
                                origin = MetadataOrigin.INLINE,
                            )
                        }
                    }
                }

                trimmed.startsWith(">") -> {
                    flushStep()
                    pendingNoteLines += line
                }

                else -> {
                    flushNote()
                    pendingStepLines += line
                }
            }
        }
        flushSection()
        return sections.toList() to inlineMetadata.toList()
    }
}
