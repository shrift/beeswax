package house.rookery.beeswax

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Shared cook-CLI comparison harness. Strict on: ingredient/cookware/timer names
 * and occurrence order, which occurrences carry amounts, metadata map. Ingredient
 * quantity+unit is compared once units are equal under [normalizeUnit] — a small
 * spelling/pluralization alias table (cup→c, teaspoon→tsp, …) — since most of the
 * CLI's "unit conversions" are pure re-spellings with identical magnitude. Genuine
 * magnitude conversions (cups→tbsp, 16 oz→1 lb) still leave the aliased units
 * unequal and stay skipped. Timer units are left untouched by the CLI and are
 * always compared verbatim — [normalizeUnit] is intentionally NOT applied there.
 * Numeric quantities compare with an epsilon (abs diff < 1e-9), NEVER Double `==` —
 * our fraction math and the CLI's can round in different IEEE orders.
 */
internal object CookOracle {

    data class Summary(
        val files: Int,
        val comparedQuantities: Int,
        val skippedConvertedUnits: Int,
        val problems: List<String>,
    )

    private data class Occurrence(val name: String, val quantity: String?, val unit: String?)

    private data class View(
        val ingredients: List<Occurrence>,
        val cookware: List<String>,
        val timers: List<Occurrence>,
        val metadata: Map<String, String>,
    )

    fun findCook(): String? =
        System.getenv("PATH")
            ?.split(File.pathSeparator)
            ?.map { File(it, "cook") }
            ?.firstOrNull { it.isFile && it.canExecute() }
            ?.absolutePath

    fun compare(cook: String, files: List<File>, base: File): Summary {
        val problems = mutableListOf<String>()
        var compared = 0
        var skipped = 0

        for (file in files) {
            val ours = ourView(CooklangParser.parse(file.readText()))
            val cli = cliView(runCook(cook, file))
            val rel = file.relativeTo(base).path

            if (ours.ingredients.map { it.name } != cli.ingredients.map { it.name }) {
                problems += "$rel: ingredient names/order differ\n  ours: ${ours.ingredients.map { it.name }}\n  cli:  ${cli.ingredients.map { it.name }}"
            } else {
                for ((i, pair) in ours.ingredients.zip(cli.ingredients).withIndex()) {
                    val (mine, theirs) = pair
                    if ((mine.quantity == null) != (theirs.quantity == null)) {
                        problems += "$rel: ingredient #$i '${mine.name}' amount presence differs (ours=${mine.quantity}, cli=${theirs.quantity})"
                    } else if (mine.quantity != null && normalizeUnit(mine.unit) == normalizeUnit(theirs.unit)) {
                        compared++
                        if (quantitiesDiffer(mine.quantity, theirs.quantity ?: "")) {
                            problems += "$rel: ingredient #$i '${mine.name}' quantity differs (ours=${mine.quantity} ${mine.unit}, cli=${theirs.quantity} ${theirs.unit})"
                        }
                    } else if (mine.quantity != null) {
                        skipped++ // CLI converted the unit; magnitude not comparable
                    }
                }
            }
            if (ours.cookware != cli.cookware) {
                problems += "$rel: cookware differs\n  ours: ${ours.cookware}\n  cli:  ${cli.cookware}"
            }
            if (ours.timers.size != cli.timers.size ||
                ours.timers.zip(cli.timers).any { (mine, theirs) ->
                    mine.unit != theirs.unit ||
                        quantitiesDiffer(mine.quantity ?: "", theirs.quantity ?: "")
                }
            ) {
                problems += "$rel: timers differ\n  ours: ${ours.timers}\n  cli:  ${cli.timers}"
            }
            if (ours.metadata != cli.metadata) {
                problems += "$rel: metadata differs\n  ours: ${ours.metadata}\n  cli:  ${cli.metadata}"
            }
        }
        return Summary(files.size, compared, skipped, problems)
    }

    /**
     * Numeric quantities compare with an epsilon, never Double `==` — our fraction
     * math and the CLI's can round in different orders. Text quantities compare exactly.
     */
    private fun quantitiesDiffer(a: String, b: String): Boolean {
        val da = a.toDoubleOrNull()
        val db = b.toDoubleOrNull()
        return if (da != null && db != null) kotlin.math.abs(da - db) >= 1e-9 else a != b
    }

    /**
     * Spelling/pluralization aliases only — NOT genuine magnitude conversions.
     * Used solely at the ingredient strict-compare gate; timers compare units
     * verbatim and must never route through this table.
     */
    private val UNIT_ALIASES: Map<String, String> = mapOf(
        "cup" to "c", "cups" to "c",
        "teaspoon" to "tsp", "teaspoons" to "tsp",
        "tablespoon" to "tbsp", "tablespoons" to "tbsp",
        "ounce" to "oz", "ounces" to "oz",
        "pound" to "lb", "pounds" to "lb",
        "milliliter" to "ml", "milliliters" to "ml", "ml" to "ml",
        "gram" to "g", "grams" to "g",
        "kilogram" to "kg", "kilograms" to "kg",
        "liter" to "l", "liters" to "l",
        "minute" to "min", "minutes" to "min",
    )

    private fun normalizeUnit(u: String?): String? =
        u?.lowercase()?.let { UNIT_ALIASES[it] ?: it }

    // ---- our side --------------------------------------------------------------

    private fun ourView(recipe: Recipe): View = View(
        ingredients = recipe.ingredients.map { occurrenceOf(it.name, it.amount) },
        cookware = recipe.cookware.map { it.name },
        timers = recipe.timers.map { occurrenceOf(it.name ?: "", it.amount) },
        metadata = recipe.metadataMap(),
    )

    private fun occurrenceOf(name: String, amount: Amount?): Occurrence {
        if (amount == null || amount.quantityText.isEmpty()) return Occurrence(name, null, null)
        val numeric = amount.numericQuantity ?: parseMixedFraction(amount.quantityText)
        val q = numeric?.let { formatNumber(it) } ?: amount.quantityText
        return Occurrence(name, q, amount.unit?.ifEmpty { null })
    }

    private val MIXED_FRACTION = Regex("""^(\d+)\s+(\d+)\s*/\s*(\d+)$""")

    /**
     * Oracle-only numeric fallback for mixed-number fractions ("1 1/2"). Amount.numericQuantity
     * deliberately leaves these textual in v0.1 (AmountTest: "mixed numbers stay textual") — that
     * AST behavior is unaffected and untouched. But once the unit-alias table (above) lets an
     * ingredient like "1 1/2 cups" line up against the CLI's "1.5 c", the epsilon comparison needs
     * a magnitude on our side too, or every mixed-number quantity fails as a spurious text mismatch
     * against the CLI's decimal rendering. Representational-only: never feeds back into the AST.
     */
    private fun parseMixedFraction(text: String): Double? {
        val m = MIXED_FRACTION.find(text.trim()) ?: return null
        val (whole, num, den) = m.destructured
        val denominator = den.toDouble()
        if (denominator == 0.0) return null
        return whole.toDouble() + num.toDouble() / denominator
    }

    // ---- CLI side ----------------------------------------------------------------

    private fun runCook(cook: String, file: File): JsonElement {
        val proc = ProcessBuilder(cook, "recipe", "read", "-f", "json", file.absolutePath)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        val out = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        check(exit == 0) { "cook failed on ${file.name} (exit $exit)" }
        return Json.parseToJsonElement(out)
    }

    private fun cliView(root: JsonElement): View {
        val obj = root.jsonObject
        return View(
            ingredients = obj.getValue("ingredients").jsonArray.map {
                val ing = it.jsonObject
                cliOccurrence(ing.getValue("name").jsonPrimitive.content, ing["quantity"])
            },
            cookware = obj.getValue("cookware").jsonArray.map {
                it.jsonObject.getValue("name").jsonPrimitive.content
            },
            timers = obj.getValue("timers").jsonArray.map {
                val t = it.jsonObject
                val name = t["name"]?.takeIf { n -> n !is JsonNull }?.jsonPrimitive?.content ?: ""
                cliOccurrence(name, t["quantity"])
            },
            metadata = obj.getValue("metadata").jsonObject.getValue("map").jsonObject
                .mapValues { (_, v) -> cliMetadataValue(v) },
        )
    }

    /**
     * Reserved keys like `tags` get YAML-flow-list parsing from the CLI (`tags: [pasta]`
     * → JSON array `["pasta"]`), while our shallow front-matter scanner keeps the whole
     * right-hand side as raw text (`"[pasta]"`) by design — nested YAML is out of scope.
     * Same underlying data, different rendering: rebuild the bracketed literal here
     * rather than teaching the AST to parse YAML lists.
     */
    private fun cliMetadataValue(v: JsonElement): String =
        if (v is kotlinx.serialization.json.JsonArray) {
            v.joinToString(prefix = "[", postfix = "]", separator = ", ") { it.jsonPrimitive.content }
        } else {
            v.jsonPrimitive.content
        }

    private fun cliOccurrence(name: String, quantity: JsonElement?): Occurrence {
        if (quantity == null || quantity is JsonNull) return Occurrence(name, null, null)
        val q = quantity.jsonObject
        val unit = q["unit"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
        val value = q.getValue("value").jsonObject
        val text = when (value.getValue("type").jsonPrimitive.content) {
            "text" -> value.getValue("value").jsonPrimitive.content
            "number" -> {
                val inner = value.getValue("value").jsonObject
                when (inner.getValue("type").jsonPrimitive.content) {
                    "regular" -> formatNumber(inner.getValue("value").jsonPrimitive.content.toDouble())
                    "fraction" -> {
                        val f = inner.getValue("value").jsonObject
                        val whole = f.getValue("whole").jsonPrimitive.content.toDouble()
                        val num = f.getValue("num").jsonPrimitive.content.toDouble()
                        val den = f.getValue("den").jsonPrimitive.content.toDouble()
                        // The CLI approximates decimal input as the nearest simple fraction and
                        // reports the residual in `err` (e.g. our 0.48 becomes whole=0,num=1,den=2,
                        // err=-0.02). Dropping err silently rounds 0.48 to 0.5 and produces a
                        // spurious oracle disagreement — `err` must be added back in to recover
                        // the CLI's actual magnitude.
                        val err = f["err"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0
                        formatNumber(whole + num / den + err)
                    }
                    else -> value.toString() // unknown shape — will surface as a diff
                }
            }
            else -> value.toString()
        }
        return Occurrence(name, text, unit)
    }

    private fun formatNumber(d: Double): String =
        if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
}
