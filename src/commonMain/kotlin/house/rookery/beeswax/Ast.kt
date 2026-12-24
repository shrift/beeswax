package house.rookery.beeswax

public enum class MetadataOrigin { FRONT_MATTER, INLINE }

/** One `key: value` pair, from YAML front matter or a `>> key: value` line. */
public data class MetadataEntry(
    val key: String,
    val value: String,
    /** The whole line (front matter) or whole `>>` line. */
    val span: Span,
    /** Exactly the (trimmed) value text. Always contained within [span]. */
    val valueSpan: Span,
    val origin: MetadataOrigin,
)

/**
 * Shared `key: value` split for both metadata sources (FrontMatter.scan's fence body,
 * BlockParser's `>>` branch): split [visible] on the first colon at-or-after [keyStart],
 * both sides trimmed. Returns null when there's no colon or the key is empty — callers
 * treat that as "not metadata" (front matter skips the line; BlockParser falls through
 * to plain step text). [lineSpan] becomes the entry's [MetadataEntry.span] verbatim, so
 * callers control exactly what "the whole line" means (e.g. FrontMatter's CRLF quirk:
 * span reaches the line's raw end, past a trailing '\r' that [visible] itself lacks).
 */
internal fun parseKeyValueLine(visible: String, lineSpan: Span, keyStart: Int, origin: MetadataOrigin): MetadataEntry? {
    val colon = visible.indexOf(':', keyStart)
    if (colon < 0) return null
    val key = visible.substring(keyStart, colon).trim()
    if (key.isEmpty()) return null
    val afterColon = visible.substring(colon + 1)
    val value = afterColon.trim()
    val valueStart = lineSpan.start + colon + 1 + (afterColon.length - afterColon.trimStart().length)
    return MetadataEntry(
        key = key,
        value = value,
        span = lineSpan,
        valueSpan = Span(valueStart, valueStart + value.length),
        origin = origin,
    )
}

/** The `{quantity%unit}` group of a token. [span] covers the braces inclusively. */
public data class Amount(
    val span: Span,
    /** Trimmed text before `%` (or the whole braces content when no `%`). "" for `{}`. */
    val quantityText: String,
    /** Trimmed text after `%`, or null when the braces contain no `%`. */
    val unit: String?,
) {
    /** Numeric value when the quantity is a plain number or simple fraction, else null. */
    val numericQuantity: Double? = parseNumeric(quantityText)

    public companion object {
        private val DECIMAL = Regex("""^(?:0|[1-9]\d*)(?:\.\d+)?$""")
        private val FRACTION = Regex("""^(\d+)\s*/\s*(\d+)$""")

        /**
         * Numeric grammar for recipe quantities — deliberately narrower than
         * String.toDouble(): plain non-negative decimals ("2", "0.5", "240")
         * and simple fractions ("1/2", "1 / 2"). Exponents, hex floats, type
         * suffixes, signs, "Infinity", and "NaN" are prose, not quantities.
         * A leading zero on either side of a fraction ("01/2", "1/02") makes
         * it textual — canonical testFractionsLike pins the numerator case;
         * the denominator rule is our symmetric extension. The same padding
         * rule applies to plain decimals ("007", "01.5" are textual, "0" and
         * "0.5" are not), for symmetry with the fraction rule. Values that
         * overflow Double (e.g. a 400-digit run) are also textual — including
         * a fraction part that overflows on its own, even though the ratio
         * itself would otherwise look finite (e.g. 1/9…9 (400 nines) must not
         * silently divide down to 0.0).
         */
        public fun parseNumeric(text: String): Double? {
            val t = text.trim()
            if (DECIMAL.matches(t)) return t.toDouble().takeIf { it.isFinite() }
            val m = FRACTION.find(t) ?: return null
            val (num, den) = m.destructured
            if (num.length > 1 && num.startsWith("0")) return null
            if (den.length > 1 && den.startsWith("0")) return null
            val numD = num.toDouble()
            val denD = den.toDouble()
            if (denD == 0.0) return null
            if (!numD.isFinite() || !denD.isFinite()) return null
            return (numD / denD).takeIf { it.isFinite() }
        }
    }
}

public sealed interface InlineItem {
    /** Exact extent of this item in the source, from first to last character. */
    public val span: Span
}

/**
 * [text] is always a byte-faithful substring of the source — including a
 * backslash that escaped a sigil (`\@`, `\#`, `\~`) elsewhere in the step. The
 * tokenizer only stops the escaped sigil from opening a token; it never strips
 * the backslash. Unescaping for display is a consumer concern.
 */
public data class TextRun(override val span: Span, val text: String) : InlineItem

public data class IngredientToken(
    /** From `@` through the last consumed character (name, braces, or note). */
    override val span: Span,
    val name: String,
    /** Always contained within [span]. */
    val nameSpan: Span,
    /** null when the ingredient has no braces (single-word form like `@salt`). */
    val amount: Amount?,
    /** `(…)` note content, ingredients only. Non-null exactly when [noteSpan] is non-null. */
    val note: String?,
    /** The whole `(…)` including parentheses. */
    val noteSpan: Span?,
) : InlineItem

/**
 * Where an [IntermediateToken] points: a step of its own section or a whole section, by
 * number (counted from 1) or by distance back from where the token stands.
 */
public data class IntermediateTarget(val kind: Kind, val relative: Boolean, val number: Int) {
    public enum class Kind { STEP, SECTION }
}

/**
 * A reference to something an earlier step or section prepared, such as `@&(~1)dough{}` or
 * `@&(=~1)sauce mixture{}` (the "intermediate preparations" extension of cooklang-rs). It reads
 * like an ingredient in the step, but it is not one: it is never in [Recipe.ingredients].
 * [Recipe.resolve] finds what it points to.
 */
public data class IntermediateToken(
    /** From `@` through the last consumed character (name, braces, or note). */
    override val span: Span,
    val name: String,
    /** Always contained within [span]. */
    val nameSpan: Span,
    val target: IntermediateTarget,
    /** The `(…)` that holds the target, parentheses included. */
    val targetSpan: Span,
    /** null when there are no braces (single-word form like `@&(~1)dough`). */
    val amount: Amount?,
    /** `(…)` note content after the braces. Non-null exactly when [noteSpan] is non-null. */
    val note: String?,
    val noteSpan: Span?,
) : InlineItem

/** What an [IntermediateToken] refers to, once found in the recipe. */
public sealed interface IntermediateSource {
    public data class OfStep(val step: Step) : IntermediateSource
    public data class OfSection(val section: Section) : IntermediateSource
}

public data class CookwareToken(
    override val span: Span,
    val name: String,
    /** Always contained within [span]. */
    val nameSpan: Span,
    val amount: Amount?,
) : InlineItem

public data class TimerToken(
    override val span: Span,
    /** null for anonymous timers like `~{30%minutes}`. */
    val name: String?,
    /** Always contained within [span]. */
    val nameSpan: Span?,
    /** null for bare named timers like `~rest`. */
    val amount: Amount?,
) : InlineItem

public sealed interface Block {
    public val span: Span
}

/** One blank-line-separated paragraph of instruction prose (may span multiple lines). */
public data class Step(override val span: Span, val items: List<InlineItem>) : Block

/** One `>`-prefixed note paragraph (consecutive `>` lines merged). */
public data class Note(override val span: Span, val text: String) : Block

public data class Section(
    /** Full extent of the section: from the header line (or first block for the implicit section) through the last block's end. Span(0,0) for an empty implicit section. */
    val span: Span,
    /** null for the implicit unnamed section before the first `== header ==`. */
    val name: String?,
    /** The whole header line, null for the implicit section. */
    val headerSpan: Span?,
    val blocks: List<Block>,
)

public data class Recipe(
    /** The exact source text this recipe was parsed from. All spans index into it. */
    val source: String,
    val metadata: List<MetadataEntry>,
    val sections: List<Section>,
) {
    val steps: List<Step> get() = sections.flatMap { it.blocks.filterIsInstance<Step>() }
    val ingredients: List<IngredientToken> get() = steps.flatMap { it.items.filterIsInstance<IngredientToken>() }
    val cookware: List<CookwareToken> get() = steps.flatMap { it.items.filterIsInstance<CookwareToken>() }
    val timers: List<TimerToken> get() = steps.flatMap { it.items.filterIsInstance<TimerToken>() }
    val intermediates: List<IntermediateToken> get() = steps.flatMap { it.items.filterIsInstance<IntermediateToken>() }

    /**
     * The step or section that [token] refers to, or null when it points at nothing it may:
     * only earlier steps of the token's own section and earlier sections can be referred to.
     * Steps are numbered within their section, and notes are not steps, so a relative count
     * passes over them. Sections are numbered as they appear; the unnamed section before the
     * first header counts only when it holds something.
     */
    public fun resolve(token: IntermediateToken): IntermediateSource? {
        val counted = sections.filter { it.headerSpan != null || it.blocks.isNotEmpty() }
        val sectionIndex = counted.indexOfFirst { section ->
            section.blocks.any { it is Step && token in it.items }
        }
        if (sectionIndex < 0) return null
        val target = token.target
        return when (target.kind) {
            IntermediateTarget.Kind.SECTION -> {
                val index = if (target.relative) sectionIndex - target.number else target.number - 1
                if (index in 0 until sectionIndex) IntermediateSource.OfSection(counted[index]) else null
            }
            IntermediateTarget.Kind.STEP -> {
                val stepsHere = counted[sectionIndex].blocks.filterIsInstance<Step>()
                val stepIndex = stepsHere.indexOfFirst { token in it.items }
                val index = if (target.relative) stepIndex - target.number else target.number - 1
                if (index in 0 until stepIndex) IntermediateSource.OfStep(stepsHere[index]) else null
            }
        }
    }

    /** Flat key→value view; later entries (inline `>>`) shadow earlier ones. */
    public fun metadataMap(): Map<String, String> = metadata.associate { it.key to it.value }
}
