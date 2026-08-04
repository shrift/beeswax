package house.rookery.beeswax

/**
 * A half-open range [start, end) of UTF-16 code-unit offsets into a source string —
 * the native coordinate system of Kotlin string operations, so span edits are a
 * plain replaceRange. Use [toUtf8ByteSpan] when byte coordinates are needed.
 */
public data class Span(val start: Int, val end: Int) {
    init {
        require(start >= 0 && end >= start) { "invalid span [$start, $end)" }
    }

    public val length: Int get() = end - start

    public fun textIn(source: String): String = source.substring(start, end)
}

/**
 * Convert a UTF-16 code-unit offset into the equivalent UTF-8 byte offset.
 *
 * Produces exact byte offsets for well-formed UTF-16 — which any String decoded
 * from valid UTF-8 always is. Malformed input (an unpaired surrogate) is rejected
 * rather than guessed at, since there is no portable "correct" byte count for it:
 * platforms differ on how they'd encode a lone surrogate.
 *
 * This walks the string from the start on every call, so it is O(n) in [utf16Offset];
 * batch conversion can be added later if profiling shows it's needed.
 */
public fun String.utf8ByteOffsetOf(utf16Offset: Int): Int {
    require(utf16Offset in 0..length) { "offset $utf16Offset out of range 0..$length" }
    var bytes = 0
    var i = 0
    while (i < utf16Offset) {
        val c = this[i]
        when {
            c.code < 0x80 -> { bytes += 1; i += 1 }
            c.code < 0x800 -> { bytes += 2; i += 1 }
            c.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate() -> { bytes += 4; i += 2 }
            !c.isSurrogate() -> { bytes += 3; i += 1 }
            else -> throw IllegalArgumentException("malformed UTF-16: unpaired surrogate at index $i")
        }
    }
    return bytes
}

/** This span's exact UTF-8 byte coordinates in [source]. */
public fun Span.toUtf8ByteSpan(source: String): Span =
    Span(source.utf8ByteOffsetOf(start), source.utf8ByteOffsetOf(end))
