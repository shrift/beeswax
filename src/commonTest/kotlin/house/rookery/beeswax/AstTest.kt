package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals

class AstTest {

    private fun ingredient(name: String, at: Int) = IngredientToken(
        span = Span(at, at + name.length + 1),
        name = name,
        nameSpan = Span(at + 1, at + 1 + name.length),
        amount = null,
        note = null,
        noteSpan = null,
    )

    @Test
    fun recipeFlattensBlocksAcrossSections() {
        val step1 = Step(Span(0, 10), listOf(ingredient("salt", 0)))
        val step2 = Step(Span(20, 30), listOf(TextRun(Span(20, 30), "mix it all")))
        val recipe = Recipe(
            source = "irrelevant here",
            metadata = emptyList(),
            sections = listOf(
                Section(Span(0, 10), null, null, listOf(Note(Span(0, 5), "hi"), step1)),
                Section(Span(11, 30), "Dough", Span(11, 19), listOf(step2)),
            ),
        )
        assertEquals(listOf(step1, step2), recipe.steps)
        assertEquals(listOf("salt"), recipe.ingredients.map { it.name })
        assertEquals(emptyList(), recipe.cookware)
        assertEquals(emptyList(), recipe.timers)
    }

    @Test
    fun metadataMapLaterEntryWins() {
        val e1 = MetadataEntry("servings", "4", Span(0, 11), Span(10, 11), MetadataOrigin.FRONT_MATTER)
        val e2 = MetadataEntry("servings", "8", Span(20, 31), Span(30, 31), MetadataOrigin.INLINE)
        val recipe = Recipe("x", listOf(e1, e2), emptyList())
        assertEquals(mapOf("servings" to "8"), recipe.metadataMap())
    }
}
