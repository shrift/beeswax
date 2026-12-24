package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The "intermediate preparations" extension: `@&(~1)dough{}` refers to what an earlier step or section made. */
class IntermediateTest {

    private fun tokenize(src: String): List<InlineItem> =
        StepTokenizer.tokenize(src, Span(0, src.length), Comments.scan(src, 0, src.length))

    private fun only(src: String): IntermediateToken = tokenize(src).filterIsInstance<IntermediateToken>().single()

    @Test
    fun oneStepBack() {
        val src = "Let the @&(~1)dough{} rest for ~{1%hour}."
        val items = tokenize(src)
        val dough = items[1] as IntermediateToken
        assertEquals("Let the ", (items[0] as TextRun).text)
        assertEquals("dough", dough.name)
        assertEquals("@&(~1)dough{}", dough.span.textIn(src))
        assertEquals("dough", dough.nameSpan.textIn(src))
        assertEquals("(~1)", dough.targetSpan.textIn(src))
        assertEquals(IntermediateTarget(IntermediateTarget.Kind.STEP, relative = true, number = 1), dough.target)
        assertEquals(" rest for ", (items[2] as TextRun).text)
        assertTrue(items.none { it is IngredientToken })
    }

    @Test
    fun theFourTargetForms() {
        val step = IntermediateTarget.Kind.STEP
        val section = IntermediateTarget.Kind.SECTION
        assertEquals(IntermediateTarget(step, relative = true, number = 1), only("@&(~1)thing{}").target)
        assertEquals(IntermediateTarget(step, relative = false, number = 2), only("@&(2)thing{}").target)
        assertEquals(IntermediateTarget(section, relative = false, number = 2), only("@&(=2)thing{}").target)
        assertEquals(IntermediateTarget(section, relative = true, number = 12), only("@&(=~12)thing{}").target)
    }

    @Test
    fun multiWordNameBracesAndNote() {
        val src = "Stir the @&(=~1)sauce mixture{}(well) and pour it in."
        val sauce = only(src)
        assertEquals("sauce mixture", sauce.name)
        assertEquals("@&(=~1)sauce mixture{}(well)", sauce.span.textIn(src))
        assertEquals("{}", sauce.amount?.span?.textIn(src))
        assertEquals("well", sauce.note)
        assertEquals("(well)", sauce.noteSpan?.textIn(src))
    }

    @Test
    fun singleWordWithoutBraces() {
        val src = "Let the @&(~1)dough rest."
        val dough = only(src)
        assertEquals("dough", dough.name)
        assertNull(dough.amount)
        assertEquals("@&(~1)dough", dough.span.textIn(src))
    }

    @Test
    fun malformedTargetsStayPlainText() {
        for (src in listOf(
            "@&()dough{}", "@&(~)dough{}", "@&(x)dough{}", "@&(0)dough{}", "@&(~0)dough{}", "@&(1 )dough{}",
            "@&(~=1)dough{}", "@&(-1)dough{}", "@&(1", "@&(1)", "@&(1) dough{}", "@&(1\n)dough{}",
        )) {
            val items = tokenize(src)
            assertTrue(items.none { it is IntermediateToken }, src)
            assertEquals(src, items.joinToString("") { it.span.textIn(src) }, src)
        }
    }

    @Test
    fun thePlainReferenceModifierIsStillNotAToken() {
        // "@&flour{300%g}" (reference without a target) is another extension, not supported:
        // it stays text, exactly as before this extension existed.
        val src = "then add more @&flour{300%g}."
        assertEquals(listOf(TextRun(Span(0, src.length), src)), tokenize(src))
    }

    @Test
    fun anEscapedSigilDoesNotOpenOne() {
        // The "~" inside is still a live timer sigil, as it would be in any escaped text,
        // so only the reference itself is checked for.
        val src = """Write \@&(~1)dough{} to refer back."""
        assertTrue(tokenize(src).none { it is IntermediateToken || it is IngredientToken })
        assertTrue(tokenize("""Write \@&(2)dough{} to refer back.""").all { it is TextRun })
    }

    @Test
    fun aCommentInsideTheTargetVoidsIt() {
        val src = "@&(~1 -- note\n)dough{}"
        assertTrue(tokenize(src).none { it is IntermediateToken })
    }

    // ---- in a whole recipe ---------------------------------------------------

    private val recipe = CooklangParser.parse(
        """
        |> A note before anything else.
        |
        |== Prep ==
        |
        |Mix @paprika{1%tsp} and @salt{1/2%tsp} in a dish.
        |
        |Whisk @broth{1/3%cup} and @soy sauce{2%tsp}.
        |
        |== Cook ==
        |
        |Fry the @onion{1}.
        |
        |> Keep the heat low.
        |
        |Add the @&(=~1)spice mixture{} to the @&(~1)onion{}, then the @&(=2)sauce{}.
        |
        |Serve the @&(1)onion{} with @&(~5)nothing{}, @&(3)later{}, @&(=3)self{}, @&(=9)nowhere{} and @&(=~2)notes{}.
        |
        |Rest.
        """.trimMargin(),
    )

    @Test
    fun intermediatesAreNotIngredients() {
        assertEquals(listOf("paprika", "salt", "broth", "soy sauce", "onion"), recipe.ingredients.map { it.name })
        assertEquals(
            listOf("spice mixture", "onion", "sauce", "onion", "nothing", "later", "self", "nowhere", "notes"),
            recipe.intermediates.map { it.name },
        )
    }

    private fun resolved(name: String, nth: Int = 0): IntermediateSource? =
        recipe.resolve(recipe.intermediates.filter { it.name == name }[nth])

    private fun stepText(source: IntermediateSource?): String? =
        (source as? IntermediateSource.OfStep)?.step?.span?.textIn(recipe.source)

    @Test
    fun aRelativeStepCountsBackOverNotes() {
        // One step back from the "Add the…" step is "Fry the onion", not the note between them.
        assertEquals("Fry the @onion{1}.", stepText(resolved("onion", 0)))
    }

    @Test
    fun anAbsoluteStepIsCountedWithinItsOwnSection() {
        assertEquals("Fry the @onion{1}.", stepText(resolved("onion", 1)))
    }

    @Test
    fun sectionsByNumberAndByDistance() {
        // The opening note makes an unnamed first section, so Prep is section 2.
        assertEquals("Prep", (resolved("sauce") as IntermediateSource.OfSection).section.name)
        assertEquals("Prep", (resolved("spice mixture") as IntermediateSource.OfSection).section.name)
        assertNull((resolved("notes") as IntermediateSource.OfSection).section.name)
    }

    @Test
    fun onlyEarlierStepsAndSectionsResolve() {
        assertNull(resolved("nothing"))   // more steps back than there are
        assertNull(resolved("later"))     // the step it is in, or one after it
        assertNull(resolved("self"))      // its own section
        assertNull(resolved("nowhere"))   // no such section
    }

    @Test
    fun anEmptyUnnamedFirstSectionIsNotCounted() {
        val r = CooklangParser.parse("== One ==\n\nMix @flour{1%cup}.\n\n== Two ==\n\nKnead the @&(=1)dough{}.\n")
        assertEquals("One", (r.resolve(r.intermediates.single()) as IntermediateSource.OfSection).section.name)
    }
}
