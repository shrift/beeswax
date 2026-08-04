package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AmountTest {

    @Test
    fun plainNumbersParse() {
        assertEquals(2.0, Amount.parseNumeric("2"))
        assertEquals(0.5, Amount.parseNumeric("0.5"))
        assertEquals(240.0, Amount.parseNumeric("240"))
        assertEquals(0.0, Amount.parseNumeric("0"))
        assertEquals(10.0, Amount.parseNumeric("10"))
    }

    @Test
    fun simpleFractionsParse() {
        assertEquals(0.5, Amount.parseNumeric("1/2"))      // canonical testFractions
        assertEquals(0.5, Amount.parseNumeric("1 / 2"))    // canonical testFractionsWithSpaces
    }

    @Test
    fun textualQuantitiesDoNotParse() {
        assertNull(Amount.parseNumeric("01/2"))    // canonical testFractionsLike: leading zero = text
        assertNull(Amount.parseNumeric("1/02"))    // symmetric extension: denominator leading zero = text
        assertNull(Amount.parseNumeric("few"))     // canonical testQuantityAsText
        assertNull(Amount.parseNumeric("7 k"))     // canonical testQuantityDigitalString
        assertNull(Amount.parseNumeric("a pinch")) // corpus: Lemon Crème Brûlée
        assertNull(Amount.parseNumeric("5-6"))     // corpus: One Pot Carbonara
        assertNull(Amount.parseNumeric("1 1/2"))   // corpus: Mac & Cheese — mixed numbers stay textual in v0.1
        assertNull(Amount.parseNumeric(""))
        assertNull(Amount.parseNumeric("1/0"))
        assertNull(Amount.parseNumeric("007"))       // leading-zero padding: textual, symmetric with fractions
        assertNull(Amount.parseNumeric("00"))
        assertNull(Amount.parseNumeric("01.5"))
        assertNull(Amount.parseNumeric("9".repeat(400))) // overflows Double -> Infinity, must stay textual
    }

    @Test
    fun hugeFractionPartsAreTextual() {
        // A fraction part that overflows Double parses to Infinity; dividing it away
        // (e.g. 1/Infinity == 0.0) must not silently produce a finite-looking result.
        assertNull(Amount.parseNumeric("1/" + "9".repeat(400)))
        assertNull(Amount.parseNumeric("9".repeat(400) + "/1"))
    }

    @Test
    fun doubleSyntaxThatIsNotARecipeQuantityStaysTextual() {
        // String.toDouble accepts all of these; a recipe quantity grammar must not.
        assertNull(Amount.parseNumeric("1e2"))      // exponent notation
        assertNull(Amount.parseNumeric("0x1p1"))    // hex float
        assertNull(Amount.parseNumeric("2d"))       // Java type suffix
        assertNull(Amount.parseNumeric("-3"))       // negative quantities are prose
        assertNull(Amount.parseNumeric("+3"))
        assertNull(Amount.parseNumeric("Infinity"))
        assertNull(Amount.parseNumeric("NaN"))
    }

    @Test
    fun numericQuantityIsDerivedFromQuantityText() {
        assertEquals(0.5, Amount(Span(0, 9), "1/2", "cup").numericQuantity)
        assertNull(Amount(Span(0, 2), "", null).numericQuantity)
    }
}
