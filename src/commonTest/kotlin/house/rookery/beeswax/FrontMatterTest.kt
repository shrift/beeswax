package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FrontMatterTest {

    private val bagels = """
        |---
        |servings: 8
        |prep time: 24 hours
        |cook time: 1 hour
        |difficulty: Medium
        |source: Seriouseats.com
        |source.url: https://www.seriouseats.com/homemade-bagels-recipe
        |rating: 5
        |migrated: paprika
        |---
        |
        |== Yukone ==
        |""".trimMargin()

    @Test
    fun parsesShallowKeyValuePairs() {
        val result = FrontMatter.scan(bagels)
        assertEquals(8, result.entries.size)
        val map = result.entries.associate { it.key to it.value }
        assertEquals("8", map["servings"])
        assertEquals("24 hours", map["prep time"])
        // value containing ':' — split happens on the FIRST colon only
        assertEquals("https://www.seriouseats.com/homemade-bagels-recipe", map["source.url"])
        assertTrue(result.entries.all { it.origin == MetadataOrigin.FRONT_MATTER })
    }

    @Test
    fun spansPointAtTheExactLineAndValue() {
        val result = FrontMatter.scan(bagels)
        val servings = result.entries.first { it.key == "servings" }
        assertEquals("servings: 8", servings.span.textIn(bagels))
        assertEquals("8", servings.valueSpan.textIn(bagels))
    }

    @Test
    fun bodyStartsRightAfterTheClosingFence() {
        val result = FrontMatter.scan(bagels)
        assertEquals("\n== Yukone ==\n", bagels.substring(result.bodyStart))
    }

    @Test
    fun noFrontMatterWhenFirstLineIsNotAFence() {
        val result = FrontMatter.scan("hello ---\nsourced: babooshka\n---\n")
        assertEquals(0, result.bodyStart)
        assertEquals(emptyList(), result.entries)
    }

    @Test
    fun unclosedFenceIsTreatedAsBody() {
        val result = FrontMatter.scan("---\nservings: 8\nno closing fence")
        assertEquals(0, result.bodyStart)
        assertEquals(emptyList(), result.entries)
    }
}
