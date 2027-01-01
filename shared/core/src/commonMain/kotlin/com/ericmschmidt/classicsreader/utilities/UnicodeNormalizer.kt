package com.ericmschmidt.classicsreader.utilities

/**
 * Platform Unicode normalization and character-category helpers used by dictionary and text search.
 *
 * Implemented via `java.text.Normalizer` on Android/Desktop JVM and `NSString` on iOS.
 */
expect object UnicodeNormalizer {
    fun normalizeNfc(text: String): String
    fun normalizeNfd(text: String): String
    fun isNonSpacingMark(ch: Char): Boolean
    fun isLetter(ch: Char): Boolean
}

/** Pure-Kotlin UTF-16 code-point helpers supporting supplementary planes (e.g. Unicode Cuneiform). */
object CodePoints {
    const val MAX_CODE_POINT: Int = 0x10FFFF

    fun codePointAt(text: String, index: Int): Int {
        val c1 = text[index]
        if (c1.isHighSurrogate() && index + 1 < text.length) {
            val c2 = text[index + 1]
            if (c2.isLowSurrogate()) {
                return ((c1.code - 0xD800) shl 10) + (c2.code - 0xDC00) + 0x10000
            }
        }
        return c1.code
    }

    fun codePointBefore(text: String, index: Int): Int {
        val c2 = text[index - 1]
        if (c2.isLowSurrogate() && index - 2 >= 0) {
            val c1 = text[index - 2]
            if (c1.isHighSurrogate()) {
                return ((c1.code - 0xD800) shl 10) + (c2.code - 0xDC00) + 0x10000
            }
        }
        return c2.code
    }

    fun charCount(codePoint: Int): Int = if (codePoint >= 0x10000) 2 else 1

    fun count(text: String): Int {
        var i = 0
        var n = 0
        while (i < text.length) {
            val cp = codePointAt(text, i)
            i += charCount(cp)
            n++
        }
        return n
    }

    fun StringBuilder.appendCodePointCompat(codePoint: Int): StringBuilder {
        if (codePoint < 0x10000) {
            append(codePoint.toChar())
        } else {
            val offset = codePoint - 0x10000
            append((0xD800 + (offset ushr 10)).toChar())
            append((0xDC00 + (offset and 0x3FF)).toChar())
        }
        return this
    }
}
