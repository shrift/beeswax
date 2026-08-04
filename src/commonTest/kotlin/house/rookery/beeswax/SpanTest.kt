package house.rookery.beeswax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SpanTest {

    @Test
    fun textInExtractsTheSpannedText() {
        val source = "Add @salt now"
        assertEquals("@salt", Span(4, 9).textIn(source))
        assertEquals(5, Span(4, 9).length)
    }

    @Test
    fun invalidSpanIsRejected() {
        assertFailsWith<IllegalArgumentException> { Span(-1, 0) }
        assertFailsWith<IllegalArgumentException> { Span(5, 4) }
    }

    @Test
    fun utf8ByteOffsetsAccountForMultibyteCharacters() {
        // '1' = 1 byte, 'û' = 2 bytes, '2' = 1 byte, '🍅' = surrogate pair = 4 bytes, '3' = 1 byte
        val s = "1û2🍅3"
        assertEquals(6, s.length) // UTF-16 code units
        assertEquals(0, s.utf8ByteOffsetOf(0))
        assertEquals(1, s.utf8ByteOffsetOf(1))
        assertEquals(3, s.utf8ByteOffsetOf(2))
        assertEquals(4, s.utf8ByteOffsetOf(3))
        assertEquals(8, s.utf8ByteOffsetOf(5))
        assertEquals(9, s.utf8ByteOffsetOf(6))
    }

    @Test
    fun toUtf8ByteSpanConvertsBothEnds() {
        val source = "Lemon Crème Brûlée" // è, û, é are 2 UTF-8 bytes each
        val span = Span(12, 18) // "Brûlée"
        assertEquals("Brûlée", span.textIn(source))
        // bytes before index 12: "Lemon Crème " has one 2-byte char (è) → 13 bytes
        // bytes before index 18: adds "Brûlée" which has two more 2-byte chars (û, é) → 13 + 8 = 21 bytes
        assertEquals(Span(13, 21), span.toUtf8ByteSpan(source))
    }

    @Test
    fun utf8ByteOffsetsMatchRealEncodingOnEveryPrefix() {
        val s = "1û2🍅3 Crème"
        for (i in 0..s.length) {
            val splitsASurrogatePair = i > 0 && s[i - 1].isHighSurrogate() && i < s.length && s[i].isLowSurrogate()
            if (splitsASurrogatePair) continue
            assertEquals(s.substring(0, i).encodeToByteArray().size, s.utf8ByteOffsetOf(i))
        }
    }

    @Test
    fun loneSurrogateIsRejected() {
        assertFailsWith<IllegalArgumentException> { "a\uD800b".utf8ByteOffsetOf(3) }
        assertFailsWith<IllegalArgumentException> { "a\uDC00b".utf8ByteOffsetOf(2) }
    }

    @Test
    fun outOfRangeOffsetIsRejected() {
        assertFailsWith<IllegalArgumentException> { "abc".utf8ByteOffsetOf(4) }
        assertFailsWith<IllegalArgumentException> { "abc".utf8ByteOffsetOf(-1) }
    }
}
