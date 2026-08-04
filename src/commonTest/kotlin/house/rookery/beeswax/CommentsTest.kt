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
}
