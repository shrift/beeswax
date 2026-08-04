package house.rookery.beeswax

/**
 * The ONLY mutation this library performs: replace one ingredient occurrence's
 * `{quantity%unit}` group (or insert one after a braceless name) and leave every
 * other character — and therefore every other byte — untouched.
 */
object QuantityRewrite {

    /**
     * @param source the EXACT text the [ingredient] was parsed from
     * @param newUnit null or empty writes `{qty}` with no `%`
     * @throws IllegalArgumentException when: the token's span no longer matches [source]
     *         (stale span — re-parse and retry with a fresh token); the token's amount
     *         span no longer bounds a `{…}` group (stale amount span, e.g. text was
     *         inserted between the name and the braces); or [newQuantity]/[newUnit]
     *         contain structural characters (`{`, `}`, `%` in the quantity, or a newline)
     *         that would corrupt the surrounding syntax
     */
    fun rewriteQuantity(
        source: String,
        ingredient: IngredientToken,
        newQuantity: String,
        newUnit: String?,
    ): String {
        require(ingredient.span.end <= source.length) { "token span exceeds source" }
        require(source[ingredient.span.start] == '@') { "span does not point at an ingredient token" }
        require(ingredient.nameSpan.textIn(source) == ingredient.name) {
            "stale token: name at span is '${ingredient.nameSpan.textIn(source)}', expected '${ingredient.name}'"
        }
        val amount = ingredient.amount
        if (amount != null) {
            // Length check must precede indexing: an edit that shrank the source
            // could otherwise turn a stale span into an index-out-of-bounds crash
            // instead of a clean rejection.
            require(
                amount.span.end <= source.length &&
                    source[amount.span.start] == '{' &&
                    source[amount.span.end - 1] == '}'
            ) { "stale amount span" }
        }
        require(newQuantity.none { it == '{' || it == '}' || it == '%' || it == '\n' }) {
            "newQuantity must not contain structural characters ('{', '}', '%', or newline)"
        }
        if (!newUnit.isNullOrEmpty()) {
            // '%' is permitted in the unit: only the FIRST '%' inside the braces splits
            // quantity from unit, so any further '%' just round-trips as unit text.
            require(newUnit.none { it == '{' || it == '}' || it == '\n' }) {
                "newUnit must not contain structural characters ('{', '}', or newline)"
            }
        }
        val braces = if (newUnit.isNullOrEmpty()) "{$newQuantity}" else "{$newQuantity%$newUnit}"
        val target = amount?.span ?: Span(ingredient.nameSpan.end, ingredient.nameSpan.end)
        return source.replaceRange(target.start, target.end, braces)
    }

    /**
     * Byte-level convenience: UTF-8 in, UTF-8 out; malformed input bytes are rejected
     * loudly, never silently replaced.
     *
     * @throws CharacterCodingException when [sourceBytes] is not well-formed UTF-8
     */
    fun rewriteQuantityBytes(
        sourceBytes: ByteArray,
        ingredient: IngredientToken,
        newQuantity: String,
        newUnit: String?,
    ): ByteArray =
        rewriteQuantity(
            sourceBytes.decodeToString(throwOnInvalidSequence = true),
            ingredient,
            newQuantity,
            newUnit,
        ).encodeToByteArray()
}
