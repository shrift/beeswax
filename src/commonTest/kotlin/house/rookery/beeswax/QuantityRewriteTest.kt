package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertContentEquals
import kotlin.text.CharacterCodingException

class QuantityRewriteTest {

    @Test
    fun replacesOnlyTheTargetBracesGroup() {
        val src = "Add @milk{3/4%cup}(or more to taste) to #pot{}.\n\nAdd more @milk{} later."
        val recipe = CooklangParser.parse(src)
        val first = recipe.ingredients[0]
        val result = QuantityRewrite.rewriteQuantity(src, first, "350", "ml")
        assertEquals("Add @milk{350%ml}(or more to taste) to #pot{}.\n\nAdd more @milk{} later.", result)
    }

    @Test
    fun secondOccurrenceCanBeTargetedIndependently() {
        val src = "Add @milk{3/4%cup} now.\n\nAdd more @milk{} later."
        val recipe = CooklangParser.parse(src)
        val second = recipe.ingredients[1]
        val result = QuantityRewrite.rewriteQuantity(src, second, "1/4", "cup")
        assertEquals("Add @milk{3/4%cup} now.\n\nAdd more @milk{1/4%cup} later.", result)
    }

    @Test
    fun bracelessIngredientGetsBracesInserted() {
        val src = "Rub with @salt and rinse."
        val recipe = CooklangParser.parse(src)
        val result = QuantityRewrite.rewriteQuantity(src, recipe.ingredients.single(), "13", "g")
        assertEquals("Rub with @salt{13%g} and rinse.", result)
    }

    @Test
    fun nullUnitWritesNoPercent() {
        val src = "Crack @egg{1} into the ring."
        val recipe = CooklangParser.parse(src)
        val result = QuantityRewrite.rewriteQuantity(src, recipe.ingredients.single(), "2", null)
        assertEquals("Crack @egg{2} into the ring.", result)
    }

    @Test
    fun everyByteOutsideTheTokenIsUntouched() {
        // multibyte characters BEFORE the token shift byte offsets — fidelity must hold
        val src = "Zest into @heavy cream{3%cups} in the crème brûlée pan."
        val recipe = CooklangParser.parse(src)
        val ing = recipe.ingredients.single()
        val result = QuantityRewrite.rewriteQuantity(src, ing, "700", "g")
        assertEquals("Zest into @heavy cream{700%g} in the crème brûlée pan.", result)
        val bracesStart = ing.amount!!.span.start
        val bracesEnd = ing.amount!!.span.end
        assertContentEquals(
            src.substring(0, bracesStart).encodeToByteArray(),
            result.substring(0, bracesStart).encodeToByteArray(),
        )
        assertContentEquals(
            src.substring(bracesEnd).encodeToByteArray(),
            result.substring(result.length - (src.length - bracesEnd)).encodeToByteArray(),
        )
    }

    @Test
    fun byteArrayApiRoundTripsUtf8() {
        val srcBytes = "Add @crème fraîche{100%g} now.".encodeToByteArray()
        val recipe = CooklangParser.parse(srcBytes.decodeToString())
        val out = QuantityRewrite.rewriteQuantityBytes(srcBytes, recipe.ingredients.single(), "250", "ml")
        assertContentEquals("Add @crème fraîche{250%ml} now.".encodeToByteArray(), out)
    }

    @Test
    fun staleSpanIsRejected() {
        val src = "Add @milk{1%cup}."
        val recipe = CooklangParser.parse(src)
        val edited = "Oops, prefix. $src"
        assertFailsWith<IllegalArgumentException> {
            QuantityRewrite.rewriteQuantity(edited, recipe.ingredients.single(), "2", "cups")
        }
    }

    @Test
    fun staleAmountSpanIsRejected() {
        // text inserted between the name and the braces shifts the amount span
        // out from under the token without disturbing the '@' or name checks —
        // must be caught explicitly, or the splice corrupts the file.
        val src = "Add @milk{3/4%cup} now."
        val recipe = CooklangParser.parse(src)
        val staleToken = recipe.ingredients.single()
        val edited = "Add @milk fresh{3/4%cup} now."
        assertFailsWith<IllegalArgumentException> {
            QuantityRewrite.rewriteQuantity(edited, staleToken, "2", "cups")
        }
    }

    @Test
    fun structuralCharactersInQuantityAreRejected() {
        val src = "Add @milk{1%cup}."
        val recipe = CooklangParser.parse(src)
        val ing = recipe.ingredients.single()
        for (bad in listOf("2%g", "2}", "2{", "2\n3")) {
            assertFailsWith<IllegalArgumentException> {
                QuantityRewrite.rewriteQuantity(src, ing, bad, "cups")
            }
        }
    }

    @Test
    fun structuralCharactersInUnitAreRejected() {
        val src = "Add @milk{1%cup}."
        val recipe = CooklangParser.parse(src)
        val ing = recipe.ingredients.single()
        for (bad in listOf("g}", "g{", "g\ng")) {
            assertFailsWith<IllegalArgumentException> {
                QuantityRewrite.rewriteQuantity(src, ing, "2", bad)
            }
        }
    }

    @Test
    fun degenerateTokensAreRejectedNotIndexOutOfBounds() {
        // Hand-built garbage tokens that a naive re-index would crash on before ever
        // reaching the structural-character checks. Before the guards, both threw
        // StringIndexOutOfBoundsException, breaking the "always IllegalArgumentException"
        // contract from the KDoc.
        val src = "Add @milk{1%cup}."

        // An empty span sitting exactly at source.length: `source[span.start]` indexes
        // past the end.
        val emptySpanAtEnd = IngredientToken(
            span = Span(src.length, src.length),
            name = "",
            nameSpan = Span(src.length, src.length),
            amount = null,
            note = null,
            noteSpan = null,
        )
        assertFailsWith<IllegalArgumentException> {
            QuantityRewrite.rewriteQuantity(src, emptySpanAtEnd, "2", "cups")
        }

        // span is in-bounds and points at '@', but nameSpan reaches past source.length —
        // nameSpan.textIn(source) would otherwise throw.
        val nameSpanBeyondSource = IngredientToken(
            span = Span(4, 9),
            name = "milk",
            nameSpan = Span(5, src.length + 50),
            amount = null,
            note = null,
            noteSpan = null,
        )
        assertFailsWith<IllegalArgumentException> {
            QuantityRewrite.rewriteQuantity(src, nameSpanBeyondSource, "2", "cups")
        }
    }

    @Test
    fun invalidUtf8IsRejectedNotMangled() {
        val src = "Add @milk{1%cup}."
        val recipe = CooklangParser.parse(src)
        val ing = recipe.ingredients.single()
        val bytes = src.encodeToByteArray()
        bytes[0] = 0xFF.toByte()
        assertFailsWith<CharacterCodingException> {
            QuantityRewrite.rewriteQuantityBytes(bytes, ing, "2", "cups")
        }
    }
}
