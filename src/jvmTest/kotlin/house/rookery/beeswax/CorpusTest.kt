package house.rookery.beeswax

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CorpusTest {

    // Gradle's jvmTest working directory is the project root.
    private val corpusDir = File("src/jvmTest/resources/corpus")

    private fun corpus(): List<Pair<String, String>> =
        corpusDir.walkTopDown()
            .filter { it.isFile && it.extension == "cook" }
            .map { it.relativeTo(corpusDir).path to it.readText() }
            .sortedBy { it.first }
            .toList()

    @Test
    fun curatedFixtureSetIsComplete() {
        assertEquals(14, corpus().size)
    }

    @Test
    fun everyFileParsesWithSaneStructure() {
        for ((path, text) in corpus()) {
            val recipe = CooklangParser.parse(text)
            assertTrue(recipe.steps.isNotEmpty(), "$path: no steps parsed")
            assertTrue(recipe.metadata.isNotEmpty(), "$path: no metadata parsed (all files have front matter)")
        }
    }

    @Test
    fun everySpanIsExactAndInBounds() {
        for ((path, text) in corpus()) {
            val recipe = CooklangParser.parse(text)
            for (step in recipe.steps) {
                assertTrue(step.span.end <= text.length, "$path: step span out of bounds")
                var prevEnd = step.span.start
                for (item in step.items) {
                    assertTrue(item.span.start >= prevEnd, "$path: overlapping/unordered item spans")
                    assertTrue(item.span.end <= step.span.end, "$path: item escapes its step")
                    prevEnd = item.span.end
                }
            }
            for (ing in recipe.ingredients) {
                assertEquals('@', text[ing.span.start], "$path: ingredient span must start at @")
                assertEquals(ing.name, ing.nameSpan.textIn(text), "$path: nameSpan drift")
                ing.amount?.let { a ->
                    assertEquals('{', text[a.span.start], "$path: amount span must start at {")
                    assertEquals('}', text[a.span.end - 1], "$path: amount span must end at }")
                }
            }
            for (cw in recipe.cookware) {
                assertEquals('#', text[cw.span.start], "$path: cookware sigil")
                assertEquals(cw.name, cw.nameSpan.textIn(text), "$path: cookware nameSpan drift")
            }
            for (t in recipe.timers) {
                assertEquals('~', text[t.span.start], "$path: timer sigil")
                t.nameSpan?.let { ns ->
                    assertEquals(t.name, ns.textIn(text), "$path: timer nameSpan drift")
                }
            }
            for (entry in recipe.metadata) {
                assertEquals(entry.value, entry.valueSpan.textIn(text), "$path: metadata valueSpan drift for ${entry.key}")
            }
            for (ing in recipe.ingredients) {
                ing.noteSpan?.let { ns ->
                    assertEquals('(', text[ns.start], "$path: note span must start at (")
                    assertEquals(')', text[ns.end - 1], "$path: note span must end at )")
                }
            }
        }
    }

    @Test
    fun fixturesHaveSubstantialTokenCoverage() {
        val all = corpus().map { CooklangParser.parse(it.second) }
        val ingredients = all.sumOf { it.ingredients.size }
        val timers = all.sumOf { it.timers.size }
        val cookware = all.sumOf { it.cookware.size }
        println("fixture totals: $ingredients ingredients, $cookware cookware, $timers timers")
        assertTrue(ingredients >= 100, "expected a large ingredient count, got $ingredients")
        assertTrue(timers >= 35, "expected many timers, got $timers")
        assertTrue(cookware >= 20, "expected several cookware tokens, got $cookware")
    }

    @Test
    fun bagelsParsesToItsKnownStructure() {
        val text = File(corpusDir, "Bagels.cook").readText()
        val recipe = CooklangParser.parse(text)
        assertEquals("8", recipe.metadataMap()["servings"])
        assertEquals(
            listOf(null, "Yukone", "Dough", "Shape", "Boil", "Finish"),
            recipe.sections.map { it.name },
        )
        val note = recipe.sections[0].blocks.filterIsInstance<Note>().single()
        assertTrue(note.text.startsWith("Bagels that are both chewy"))
    }

    @Test
    fun multiOccurrenceIngredientsAreSeparateTokens() {
        val text = File(corpusDir, "Mac & Cheese.cook").readText()
        val recipe = CooklangParser.parse(text)
        val byName = recipe.ingredients.groupBy { it.name }
        assertEquals(3, byName.getValue("elbows").size)
        assertEquals(3, byName.getValue("starchy water").size)
        // first occurrence carries the amount, later ones are empty-brace references
        assertEquals("16", byName.getValue("elbows")[0].amount?.quantityText)
        assertEquals("", byName.getValue("elbows")[1].amount?.quantityText)
    }
}
