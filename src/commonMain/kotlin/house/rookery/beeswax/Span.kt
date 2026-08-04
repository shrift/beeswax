package house.rookery.beeswax

/**
 * A half-open range [start, end) of UTF-16 code-unit offsets into a source string —
 * the native coordinate system of Kotlin string operations, so span edits are a
 * plain replaceRange. Use [toUtf8ByteSpan] when byte coordinates are needed.
 */
data class Span(val start: Int, val end: Int) {
    init {
        require(start >= 0 && end >= start) { "invalid span [$start, $end)" }
    }

    val length: Int get() = end - start

    fun textIn(source: String): String = source.substring(start, end)
}

/** Convert a UTF-16 code-unit offset into the equivalent UTF-8 byte offset. */
fun String.utf8ByteOffsetOf(charOffset: Int): Int {
    require(charOffset in 0..length) { "offset $charOffset out of range 0..$length" }
    var bytes = 0
    var i = 0
    while (i < charOffset) {
        val c = this[i]
        when {
            c.code < 0x80 -> { bytes += 1; i += 1 }
            c.code < 0x800 -> { bytes += 2; i += 1 }
            c.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate() -> { bytes += 4; i += 2 }
            else -> { bytes += 3; i += 1 }
        }
    }
    return bytes
}

/** This span's exact UTF-8 byte coordinates in [source]. */
fun Span.toUtf8ByteSpan(source: String): Span =
    Span(source.utf8ByteOffsetOf(start), source.utf8ByteOffsetOf(end))
