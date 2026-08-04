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
     * @throws IllegalArgumentException when the token's span no longer matches [source]
     *         (stale span — re-parse and retry with a fresh token)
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
        val braces = if (newUnit.isNullOrEmpty()) "{$newQuantity}" else "{$newQuantity%$newUnit}"
        val target = ingredient.amount?.span ?: Span(ingredient.nameSpan.end, ingredient.nameSpan.end)
        return source.replaceRange(target.start, target.end, braces)
    }

    /** Byte-level convenience: UTF-8 in, UTF-8 out. */
    fun rewriteQuantityBytes(
        sourceBytes: ByteArray,
        ingredient: IngredientToken,
        newQuantity: String,
        newUnit: String?,
    ): ByteArray =
        rewriteQuantity(sourceBytes.decodeToString(), ingredient, newQuantity, newUnit).encodeToByteArray()
}
