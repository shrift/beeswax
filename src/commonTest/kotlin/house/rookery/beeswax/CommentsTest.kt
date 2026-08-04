package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals

class CommentsTest {

    private fun spansOf(source: String): List<String> =
        Comments.scan(source, 0, source.length).map { it.textIn(source) }

    @Test
    fun lineCommentRunsToEndOfLine() {
        val src = "@thyme{2%sprigs} -- testing comments\nand some text"
        assertEquals(listOf("-- testing comments"), spansOf(src))
    }

    @Test
    fun threeOrMoreDashesAreNotAComment() {
        // canonical testMetadataBreak: "hello ---" stays text
        assertEquals(emptyList(), spansOf("hello ---\nsourced: babooshka\n---\n"))
    }

    @Test
    fun singleDashesAreNotComments() {
        assertEquals(emptyList(), spansOf("add @black pepper{5-6%g} now"))
    }

    @Test
    fun blockCommentIsDelimited() {
        val src = "before [- hidden\nstuff -] after"
        assertEquals(listOf("[- hidden\nstuff -]"), spansOf(src))
    }

    @Test
    fun unclosedBlockCommentRunsToEnd() {
        val src = "before [- never closed"
        assertEquals(listOf("[- never closed"), spansOf(src))
    }

    @Test
    fun scanRespectsTheFromBound() {
        val src = "-- first\nbody"
        assertEquals(emptyList(), Comments.scan(src, 9, src.length))
    }

    @Test
    fun minimalBlockCommentForms() {
        // "[--]": "[-" opens, then "-]" is found immediately — one complete block comment.
        assertEquals(listOf("[--]"), spansOf("[--]"))
        // "[-]": "[-" opens (consuming the only '-'), leaving just "]" — no "-]" pair
        // exists after the opener, so this is an UNCLOSED block comment running to end.
        assertEquals(listOf("[-]"), spansOf("[-]"))
    }

    @Test
    fun closeStraddlingTheToBoundIsClipped() {
        val src = "a [- x -] b"
        // "-]" sits at indices 7-8; cut `to` at 8 so only the '-' is in range and the
        // ']' is not — the span must clamp to `to` rather than reach past it.
        val closeIndex = src.indexOf("-]")
        assertEquals(listOf("[- x -"), Comments.scan(src, 0, closeIndex + 1).map { it.textIn(src) })
    }

    @Test
    fun blockCommentAtFromBound() {
        val src = "[- x -]"
        assertEquals(listOf("[- x -]"), spansOf(src))
    }
}
