package com.ericmschmidt.classicsreader.utilities

import java.text.Normalizer

actual object UnicodeNormalizer {
    actual fun normalizeNfc(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)
    actual fun normalizeNfd(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    actual fun isNonSpacingMark(ch: Char): Boolean =
        Character.getType(ch) == Character.NON_SPACING_MARK.toInt()
    actual fun isLetter(ch: Char): Boolean = ch.isLetter()
}
