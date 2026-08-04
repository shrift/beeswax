package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BlockParserTest {

    private val mini = """
        |---
        |servings: 8
        |source: Seriouseats.com
        |---
        |
        |> Bagels that are both chewy and flavorful do best with bread flour.
        |
        |== Yukone ==
        |
        |In a 10-inch #skillet{}, whisk @cold water{240%g} and @bread flour{140%g}
        |over medium heat until thick, about ~{2%minutes}.
        |
        |-- a comment-only line separates nothing visible
        |
        |== Dough ==
        |
        |>> glaze: optional
        |
        |Pulse @bread flour{500%g} and @kosher salt{13%g} in a #food processor{}.
        |""".trimMargin()

    private val recipe = CooklangParser.parse(mini)

    @Test
    fun frontMatterAndInlineMetadataBothLand() {
        assertEquals(
            mapOf("servings" to "8", "source" to "Seriouseats.com", "glaze" to "optional"),
            recipe.metadataMap(),
        )
        assertEquals(MetadataOrigin.INLINE, recipe.metadata.single { it.key == "glaze" }.origin)
    }

    @Test
    fun leadingNoteFormsAnUnnamedSection() {
        val first = recipe.sections[0]
        assertNull(first.name)
        assertNull(first.headerSpan)
        val note = first.blocks.single()
        assertIs<Note>(note)
        assertEquals("Bagels that are both chewy and flavorful do best with bread flour.", note.text)
        assertTrue(note.span.textIn(mini).startsWith("> Bagels"))
        // implicit section's full-extent span = its only block's span
        assertEquals(note.span, first.span)
    }

    @Test
    fun namedSectionsCarryHeaderAndFullExtentSpans() {
        assertEquals(listOf(null, "Yukone", "Dough"), recipe.sections.map { it.name })
        assertEquals("== Yukone ==", recipe.sections[1].headerSpan?.textIn(mini))
        // full-extent span: header line through the last block's end
        val yukone = recipe.sections[1].span.textIn(mini)
        assertTrue(yukone.startsWith("== Yukone =="))
        assertTrue(yukone.endsWith("about ~{2%minutes}."))
    }

    @Test
    fun multiLineParagraphIsOneStep() {
        val yukone = recipe.sections[1].blocks.single()
        assertIs<Step>(yukone)
        assertTrue(yukone.span.textIn(mini).contains("\nover medium heat"))
        val names = yukone.items.filterIsInstance<IngredientToken>().map { it.name }
        assertEquals(listOf("cold water", "bread flour"), names)
        assertEquals(1, yukone.items.filterIsInstance<CookwareToken>().size)
        assertEquals(1, yukone.items.filterIsInstance<TimerToken>().size)
    }

    @Test
    fun commentOnlyLinesProduceNoBlocks() {
        // the "-- a comment-only line..." paragraph must not become a Step
        assertEquals(1, recipe.sections[1].blocks.size)
    }

    @Test
    fun flattenedAccessorsSeeEverything() {
        assertEquals(
            listOf("cold water", "bread flour", "bread flour", "kosher salt"),
            recipe.ingredients.map { it.name },
        )
        assertEquals(listOf("skillet", "food processor"), recipe.cookware.map { it.name })
        assertEquals(2, recipe.steps.size)
    }

    @Test
    fun everyTokenSpanPointsAtItsSigil() {
        for (ing in recipe.ingredients) assertEquals('@', mini[ing.span.start])
        for (cw in recipe.cookware) assertEquals('#', mini[cw.span.start])
        for (t in recipe.timers) assertEquals('~', mini[t.span.start])
    }

    @Test
    fun sourceIsKeptVerbatim() {
        assertEquals(mini, recipe.source)
    }

    @Test
    fun malformedInlineMetadataFallsBackToStepText() {
        val source = "Add flour\n>> just some text no colon\nand mix\n"
        val malformed = CooklangParser.parse(source)
        assertEquals(1, malformed.steps.size)
        val step = malformed.steps.single()
        assertTrue(step.span.textIn(source).contains(">> just some text"))
        val text = step.items.filterIsInstance<TextRun>().joinToString("") { it.text }
        assertTrue(text.contains(">> just some text"))
    }

    @Test
    fun emptyKeyInlineMetadataFallsBackToStepText() {
        val source = ">> : value only\n"
        val malformed = CooklangParser.parse(source)
        assertEquals(1, malformed.steps.size)
        val step = malformed.steps.single()
        assertTrue(step.span.textIn(source).contains(">> : value only"))
    }
}
