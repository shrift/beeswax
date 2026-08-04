package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CookwareTimerTokenizerTest {

    private fun tokenize(src: String): List<InlineItem> =
        StepTokenizer.tokenize(src, Span(0, src.length), Comments.scan(src, 0, src.length))

    @Test
    fun multiWordCookwareWithEmptyBraces() {
        // from Bagels.cook
        val src = "Pulse the mix in a #food processor{} fitted with a metal blade."
        val cookware = tokenize(src).filterIsInstance<CookwareToken>().single()
        assertEquals("food processor", cookware.name)
        assertEquals("#food processor{}", cookware.span.textIn(src))
        assertEquals("", cookware.amount?.quantityText)
    }

    @Test
    fun singleWordCookwareWithoutBraces() {
        // canonical testEquipmentOneWord
        val src = "Fill a #pot with water"
        val cookware = tokenize(src).filterIsInstance<CookwareToken>().single()
        assertEquals("pot", cookware.name)
        assertNull(cookware.amount)
    }

    @Test
    fun cookwareFollowedByPunctuation() {
        // from Bagels.cook
        val src = "In a 10-inch #skillet{}, whisk it"
        val items = tokenize(src)
        val cookware = items.filterIsInstance<CookwareToken>().single()
        assertEquals("skillet", cookware.name)
        assertEquals(", whisk it", (items.last() as TextRun).text)
    }

    @Test
    fun cookwareQuantity() {
        // canonical testEquipmentQuantity
        val src = "#frying pan{2}"
        val cookware = tokenize(src).filterIsInstance<CookwareToken>().single()
        assertEquals("frying pan", cookware.name)
        assertEquals("2", cookware.amount?.quantityText)
        assertEquals(2.0, cookware.amount?.numericQuantity)
    }

    @Test
    fun anonymousTimer() {
        // from Bagels.cook
        val src = "cover and refrigerate ~{24%hours} to 36 hours"
        val timer = tokenize(src).filterIsInstance<TimerToken>().single()
        assertNull(timer.name)
        assertEquals("24", timer.amount?.quantityText)
        assertEquals("hours", timer.amount?.unit)
        assertEquals("~{24%hours}", timer.span.textIn(src))
    }

    @Test
    fun namedTimerWithAmount() {
        // canonical testTimerWithName
        val src = "Fry for ~potato{42%minutes}"
        val timer = tokenize(src).filterIsInstance<TimerToken>().single()
        assertEquals("potato", timer.name)
        assertEquals("42", timer.amount?.quantityText)
        assertEquals("minutes", timer.amount?.unit)
    }

    @Test
    fun bareNamedTimer() {
        // canonical testSingleWordTimer
        val src = "Let it ~rest after plating"
        val items = tokenize(src)
        val timer = items.filterIsInstance<TimerToken>().single()
        assertEquals("rest", timer.name)
        assertNull(timer.amount)
        assertEquals(" after plating", (items.last() as TextRun).text)
    }

    @Test
    fun invalidTimersStayText() {
        // canonical testInvalidMultiWordTimer + testInvalidSingleWordTimer
        assertEquals("It is ~ {5}", (tokenize("It is ~ {5}").single() as TextRun).text)
        assertEquals("It is ~ 5", (tokenize("It is ~ 5").single() as TextRun).text)
    }

    @Test
    fun timersNeverTakeMultiWordNames() {
        // "~big rest{5%minutes}": timer name stops at the space; "big" alone, rest is text
        val src = "~big rest{5%minutes}"
        val items = tokenize(src)
        val timer = items.filterIsInstance<TimerToken>().single()
        assertEquals("big", timer.name)
        assertNull(timer.amount)
    }

    @Test
    fun multiWordNameTailDoesNotCrossAnotherSigil() {
        // Reference (cookcli 0.32.1) probe: "#pan lid, then #pot{2}" tokenizes as
        // cookware "pan" (single-word, no amount), text " lid, then ", cookware
        // "pot" with amount 2 — the tail scan for "pan" must stop at the '#' that
        // opens the next token, not run all the way to pot's '{'.
        val src = "#pan lid, then #pot{2}"
        val items = tokenize(src)
        assertEquals(3, items.size)
        val pan = items[0] as CookwareToken
        assertEquals("pan", pan.name)
        assertNull(pan.amount)
        assertEquals(" lid, then ", (items[1] as TextRun).text)
        val pot = items[2] as CookwareToken
        assertEquals("pot", pot.name)
        assertEquals("2", pot.amount?.quantityText)
    }

    @Test
    fun cookwareNeverCapturesANote() {
        // CookwareToken has no note field by canonical design: "(hot) now" is not absorbed
        val src = "grab a #pan(hot) now"
        val items = tokenize(src)
        val cookware = items.filterIsInstance<CookwareToken>().single()
        assertEquals("pan", cookware.name)
        assertEquals("#pan", cookware.span.textIn(src))
        assertEquals("(hot) now", (items.last() as TextRun).text)
    }

    @Test
    fun cookwareBracesSplitOnPercentLikeAllTokens() {
        val src = "#pan{2%units}"
        val cookware = tokenize(src).filterIsInstance<CookwareToken>().single()
        assertEquals("pan", cookware.name)
        assertEquals("2", cookware.amount?.quantityText)
        assertEquals("units", cookware.amount?.unit)
    }

    @Test
    fun unclosedTimerBraceFallsBackToBareNamedTimer() {
        val src = "Let it ~rest{ a while"
        val items = tokenize(src)
        val timer = items.filterIsInstance<TimerToken>().single()
        assertEquals("rest", timer.name)
        assertNull(timer.amount)
        assertEquals("~rest", timer.span.textIn(src))
        assertEquals("{ a while", (items.last() as TextRun).text)
    }

    @Test
    fun backslashEscapedCookwareSigilStaysLiteralText() {
        // Reference (cookcli 0.32.1) probe: "use \#24 scoop" produces zero cookware
        // (CLI renders the text with the backslash stripped: "use #24 scoop"). Our
        // TextRun stays RAW source, so the backslash itself is kept in the text —
        // only the token classification matches the CLI.
        val src = "use \\#24 scoop"
        val items = tokenize(src)
        assertEquals(1, items.size)
        assertEquals(0, items.filterIsInstance<CookwareToken>().size)
        assertEquals(src, (items[0] as TextRun).text)
    }

    @Test
    fun backslashEscapedTimerSigilStaysLiteralText() {
        // Same escape rule applied to the timer sigil '~' (not covered by a live
        // corpus example or a direct CLI probe, but the escape check in
        // StepTokenizer is shared across all three sigils).
        val src = "ping \\~timer now"
        val items = tokenize(src)
        assertEquals(1, items.size)
        assertEquals(0, items.filterIsInstance<TimerToken>().size)
        assertEquals(src, (items[0] as TextRun).text)
    }

    @Test
    fun commentStartingInsideTimerBracesInvalidatesTheGroup() {
        val src = "wait ~{5 -- x%minutes}\n"
        val items = tokenize(src)
        assertEquals(0, items.filterIsInstance<TimerToken>().size)
        assertEquals("wait ~{5 ", (items[0] as TextRun).text)
        assertEquals("\n", (items[1] as TextRun).text)
    }
}
