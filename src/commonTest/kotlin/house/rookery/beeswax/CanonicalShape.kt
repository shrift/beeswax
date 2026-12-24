package house.rookery.beeswax

/**
 * Converts a parsed Recipe into the canonical suite's expected shape:
 * steps = list of list of item maps; adjacent text runs merged, newlines → spaces
 * (the suite treats a multi-line paragraph as one step with spaces at line joins).
 * Canonical defaults: braceless/empty ingredient quantity = "some"; timer without
 * amount = "" / ""; cookware without braces gets quantity 1 (adjust ONLY if the
 * fetched suite says otherwise — the suite is the arbiter).
 */
internal object CanonicalShape {

    fun steps(recipe: Recipe): List<List<Map<String, Any?>>> = recipe.steps.map { itemsOf(it) }

    fun metadata(recipe: Recipe): Map<String, String> = recipe.metadataMap()

    private fun itemsOf(step: Step): List<Map<String, Any?>> {
        val out = mutableListOf<Map<String, Any?>>()
        for (item in step.items) {
            when (item) {
                is TextRun -> {
                    val text = item.text.replace('\n', ' ')
                    val prev = out.lastOrNull()
                    if (prev != null && prev["type"] == "text") {
                        out[out.size - 1] = prev + ("value" to (prev["value"] as String + text))
                    } else {
                        out += mapOf("type" to "text", "value" to text)
                    }
                }
                is IngredientToken -> out += mapOf(
                    "type" to "ingredient",
                    "name" to item.name,
                    "quantity" to quantityOf(item.amount, emptyDefault = "some"),
                    "units" to (item.amount?.unit ?: ""),
                )
                // Not part of the canonical suite (an extension); shaped here so `when` stays exhaustive.
                is IntermediateToken -> out += mapOf("type" to "intermediate", "name" to item.name)
                is CookwareToken -> out += mapOf(
                    "type" to "cookware",
                    "name" to item.name,
                    "quantity" to quantityOf(item.amount, emptyDefault = 1.0),
                    "units" to (item.amount?.unit ?: ""),
                )
                is TimerToken -> out += mapOf(
                    "type" to "timer",
                    "name" to (item.name ?: ""),
                    "quantity" to quantityOf(item.amount, emptyDefault = ""),
                    "units" to (item.amount?.unit ?: ""),
                )
            }
        }
        return out
    }

    private fun quantityOf(amount: Amount?, emptyDefault: Any): Any {
        if (amount == null || amount.quantityText.isEmpty()) return emptyDefault
        return amount.numericQuantity ?: amount.quantityText
    }
}
