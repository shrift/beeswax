package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IngredientTokenizerTest {

    private fun tokenize(src: String): List<InlineItem> =
        StepTokenizer.tokenize(src, Span(0, src.length), Comments.scan(src, 0, src.length))

    @Test
    fun multiWordIngredientWithQuantityAndUnit() {
        // from Bagels.cook
        val src = "whisk @cold water{240%g} and @bread flour{140%g} over medium heat"
        val items = tokenize(src)
        val ingredients = items.filterIsInstance<IngredientToken>()
        assertEquals(listOf("cold water", "bread flour"), ingredients.map { it.name })
        val cold = ingredients[0]
        assertEquals("@cold water{240%g}", cold.span.textIn(src))
        assertEquals("cold water", cold.nameSpan.textIn(src))
        assertEquals("240", cold.amount?.quantityText)
        assertEquals("g", cold.amount?.unit)
        assertEquals("{240%g}", cold.amount?.span?.textIn(src))
        assertEquals(240.0, cold.amount?.numericQuantity)
    }

    @Test
    fun singleWordIngredientWithoutBraces() {
        val src = "Rub with @salt and pepper."
        val items = tokenize(src)
        assertEquals(3, items.size)
        assertEquals("Rub with ", (items[0] as TextRun).text)
        val salt = items[1] as IngredientToken
        assertEquals("salt", salt.name)
        assertNull(salt.amount)
        assertEquals("@salt", salt.span.textIn(src))
        assertEquals(" and pepper.", (items[2] as TextRun).text)
    }

    @Test
    fun punctuationTerminatesSingleWordNames() {
        val src = "Drain @elbows."
        val items = tokenize(src)
        assertEquals("elbows", (items[1] as IngredientToken).name)
        assertEquals(".", (items[2] as TextRun).text)
    }

    @Test
    fun emptyBracesMarkMultiOccurrenceReferences() {
        // from Hainanese Chicken Rice.cook
        val src = "Season to taste with @kosher salt{}."
        val salt = tokenize(src).filterIsInstance<IngredientToken>().single()
        assertEquals("kosher salt", salt.name)
        assertEquals("", salt.amount?.quantityText)
        assertNull(salt.amount?.unit)
    }

    @Test
    fun parentheticalNoteIsCaptured() {
        // from Lemon Crème Brûlée.cook
        val src = "Stir in @turbinado sugar{7%tablespoons}(about 10 tablespoons total) and mix"
        val sugar = tokenize(src).filterIsInstance<IngredientToken>().single()
        assertEquals("turbinado sugar", sugar.name)
        assertEquals("7", sugar.amount?.quantityText)
        assertEquals("tablespoons", sugar.amount?.unit)
        assertEquals("about 10 tablespoons total", sugar.note)
        assertEquals("(about 10 tablespoons total)", sugar.noteSpan?.textIn(src))
        assertEquals("@turbinado sugar{7%tablespoons}(about 10 tablespoons total)", sugar.span.textIn(src))
    }

    @Test
    fun textualQuantityIsKeptRaw() {
        val src = "add @salt{a pinch} now"
        val salt = tokenize(src).filterIsInstance<IngredientToken>().single()
        assertEquals("a pinch", salt.amount?.quantityText)
        assertNull(salt.amount?.numericQuantity)
    }

    @Test
    fun leadingNumbersAndInnerSpacesAreValidInMultiWordNames() {
        // canonical testIngredientMultipleWordsWithLeadingNumber
        val src = "Top with @1000 island dressing{ }"
        val dressing = tokenize(src).filterIsInstance<IngredientToken>().single()
        assertEquals("1000 island dressing", dressing.name)
        assertEquals("", dressing.amount?.quantityText)
    }

    @Test
    fun ingredientWithoutStopperFallsBackToSingleWord() {
        // canonical testIngredientWithoutStopper
        val src = "@chilli cut into pieces"
        val items = tokenize(src)
        assertEquals("chilli", (items[0] as IngredientToken).name)
        assertEquals(" cut into pieces", (items[1] as TextRun).text)
    }

    @Test
    fun invalidSigilStaysText() {
        // canonical testInvalidSingleWordIngredient analog
        val items = tokenize("Message me @ home")
        assertEquals(1, items.size)
        assertEquals("Message me @ home", (items[0] as TextRun).text)
        // a space right after the sigil must not become a multi-word name either
        val items2 = tokenize("Message me @ home {later}")
        assertEquals(1, items2.size)
        assertEquals("Message me @ home {later}", (items2[0] as TextRun).text)
    }

    @Test
    fun commentsAreSkippedAndSplitTextRuns() {
        // canonical testCommentsAfterIngredients
        val src = "@thyme{2%sprigs} -- testing comments\nand some text"
        val items = tokenize(src)
        assertEquals(3, items.size)
        assertTrue(items[0] is IngredientToken)
        assertEquals(" ", (items[1] as TextRun).text)
        assertEquals("\nand some text", (items[2] as TextRun).text)
    }

    @Test
    fun spansAreOrderedAndNonOverlapping() {
        val src = "Pulse @bread flour{500%g}, @sugar{22%g}, and @instant yeast{6%g} in it."
        val items = tokenize(src)
        for (w in items.windowed(2)) {
            assertTrue(w[0].span.end <= w[1].span.start)
        }
        assertEquals(src.length, items.last().span.end)
        assertEquals(0, items.first().span.start)
    }

    @Test
    fun multiWordNameTailDoesNotCrossAnotherSigil() {
        // Reference (cookcli 0.32.1) probe: "@salt, then @pepper{1%tsp}" tokenizes
        // as ingredient "salt" (single-word, no amount), text ", then ", ingredient
        // "pepper" with amount 1 tsp — the tail scan for "salt" must stop at the
        // '@' that opens the next token, not run all the way to pepper's '{'.
        val src = "@salt, then @pepper{1%tsp}"
        val items = tokenize(src)
        assertEquals(3, items.size)
        val salt = items[0] as IngredientToken
        assertEquals("salt", salt.name)
        assertNull(salt.amount)
        assertEquals(", then ", (items[1] as TextRun).text)
        val pepper = items[2] as IngredientToken
        assertEquals("pepper", pepper.name)
        assertEquals("1", pepper.amount?.quantityText)
        assertEquals("tsp", pepper.amount?.unit)
    }

    @Test
    fun multiWordNameTailDoesNotCrossACommentClaim() {
        // Reference probe: "@salt -- see {2%g}" tokenizes as ingredient "salt"
        // (single-word, no amount) followed by a text item " " — the comment
        // "-- see {2%g}" must not be absorbed into the ingredient's name just
        // because it happens to contain a '{'.
        val src = "@salt -- see {2%g}\n"
        val items = tokenize(src)
        val salt = items[0] as IngredientToken
        assertEquals("salt", salt.name)
        assertNull(salt.amount)
        assertEquals("@salt", salt.span.textIn(src))
    }

    @Test
    fun commentStartingInsideBracesInvalidatesTheGroup() {
        // "-- x%g}" is a comment claim (left-to-right); the brace group must not
        // absorb it. The token degrades exactly like an unclosed brace: name-only
        // ingredient, '{' onward is text, and the comment is skipped by the outer loop.
        val src = "@salt{2 -- x%g}\n"
        val items = tokenize(src)
        assertEquals(3, items.size)
        val salt = items[0] as IngredientToken
        assertEquals("salt", salt.name)
        assertNull(salt.amount)
        assertEquals("@salt", salt.span.textIn(src))
        assertEquals("{2 ", (items[1] as TextRun).text)
        assertEquals("\n", (items[2] as TextRun).text)
    }
}
