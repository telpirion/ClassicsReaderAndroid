package com.ericmschmidt.classicsreader.data

import com.ericmschmidt.classicsreader.utilities.CodePoints
import com.ericmschmidt.classicsreader.utilities.CodePoints.appendCodePointCompat
import com.ericmschmidt.classicsreader.utilities.UnicodeNormalizer

/** Parsed user dictionary query supporting exact/prefix, romanized transliteration (Beta Code / IAST / Hittite), and trailing-hyphen stems. */
sealed interface ParsedDictionaryQuery {
    data object Empty : ParsedDictionaryQuery

    data class StemTooShort(val stem: String) : ParsedDictionaryQuery

    data class PartialStem(
        val rawStem: String,
        val normalizedStem: String,
        val betaCodeStem: String?,
    ) : ParsedDictionaryQuery {
        val lookupKey: String get() = betaCodeStem ?: normalizedStem
    }

    data class Term(
        val raw: String,
        val normalized: String,
        val betaCode: String?,
    ) : ParsedDictionaryQuery {
        val lookupKey: String get() = betaCode ?: normalized
    }
}

/**
 * Multiplatform query normalization mirroring the content pipeline's `normalize_headword` and
 * `betacode` transliteration index across Latin, Greek, Sanskrit (Devanāgarī / IAST), and
 * Hittite (Unicode Cuneiform / transliteration) so lookups hit the API-24-compatible
 * `COLLATE BINARY` B-tree indexes identically on Android, Desktop, and iOS.
 */
object DictionaryQueryNormalizer {

    const val MIN_STEM_LENGTH = 3

    fun normalizeHeadword(raw: String, isGreek: Boolean): String {
        if (raw.isBlank()) return ""
        if (containsCuneiform(raw)) {
            return normalizeCuneiform(raw)
        }
        if (containsDevanagari(raw)) {
            return normalizeDevanagari(raw)
        }
        val decomposed = UnicodeNormalizer.normalizeNfd(raw)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (UnicodeNormalizer.isNonSpacingMark(ch)) continue
            if (!UnicodeNormalizer.isLetter(ch)) continue
            val lower = ch.lowercaseChar()
            if (isGreek && (lower == '\u03c2' || lower == '\u03f2')) {
                out.append('\u03c3')
            } else {
                out.append(lower)
            }
        }
        return out.toString()
    }

    /**
     * Normalizes Latin/IAST/Beta-Code/Hittite transliteration input to lowercase ASCII `a-z`
     * (stripping combining diacritics like ā, ī, ū, ṛ, ṣ, ś, ñ, ṭ, ḍ, ṇ, ṃ, ḥ, ḫ, š).
     */
    fun normalizeBetaCode(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = UnicodeNormalizer.normalizeNfd(raw)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (UnicodeNormalizer.isNonSpacingMark(ch)) continue
            val lower = ch.lowercaseChar()
            if (lower in 'a'..'z') {
                out.append(lower)
            }
        }
        return out.toString()
    }

    /** Returns true if [raw] contains any ASCII or diacritic Latin letter. */
    fun containsAsciiLetter(raw: String): Boolean {
        val decomposed = UnicodeNormalizer.normalizeNfd(raw)
        for (ch in decomposed) {
            if (ch in 'a'..'z' || ch in 'A'..'Z') return true
        }
        return false
    }

    fun containsDevanagari(raw: String): Boolean =
        raw.any { it.code in 0x0900..0x097F }

    fun containsCuneiform(raw: String): Boolean {
        var i = 0
        while (i < raw.length) {
            val cp = CodePoints.codePointAt(raw, i)
            if (cp in 0x12000..0x1254F) return true
            i += CodePoints.charCount(cp)
        }
        return false
    }

    private fun normalizeDevanagari(raw: String): String {
        val nfc = UnicodeNormalizer.normalizeNfc(raw)
        val out = StringBuilder(nfc.length)
        for (ch in nfc) {
            val code = ch.code
            if (code in 0x0901..0x094F || code in 0x0958..0x0963 || code in 0x0971..0x097F) {
                out.append(ch)
            }
        }
        return out.toString()
    }

    private fun normalizeCuneiform(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val cp = CodePoints.codePointAt(raw, i)
            if (cp in 0x12000..0x1254F) {
                out.appendCodePointCompat(cp)
            }
            i += CodePoints.charCount(cp)
        }
        return out.toString()
    }

    /** Exclusive upper bound for a `COLLATE BINARY` prefix range query (`col >= p AND col < hi`). */
    fun prefixUpperBound(prefix: String): String {
        if (prefix.isEmpty()) return ""
        val lastCp = CodePoints.codePointBefore(prefix, prefix.length)
        val cutIndex = prefix.length - CodePoints.charCount(lastCp)
        if (lastCp >= CodePoints.MAX_CODE_POINT) return prefix + "\u0000"
        val nextCp = lastCp + 1
        return buildString(prefix.length + 2) {
            append(prefix, 0, cutIndex)
            appendCodePointCompat(nextCp)
        }
    }

    fun parse(raw: String, isGreek: Boolean): ParsedDictionaryQuery {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ParsedDictionaryQuery.Empty

        val isStem = trimmed.endsWith('-')
        val body = if (isStem) trimmed.dropLast(1).trimEnd() else trimmed
        if (body.isEmpty()) {
            return if (isStem) ParsedDictionaryQuery.StemTooShort("") else ParsedDictionaryQuery.Empty
        }

        val useTransliteration = isGreek && containsAsciiLetter(body) && !containsDevanagari(body) && !containsCuneiform(body)
        val betaCode = if (useTransliteration) normalizeBetaCode(body) else null
        val normalized = if (useTransliteration) "" else normalizeHeadword(body, isGreek = isGreek)
        val effective = betaCode ?: normalized

        if (isStem) {
            if (CodePoints.count(effective) < MIN_STEM_LENGTH) {
                return ParsedDictionaryQuery.StemTooShort(effective)
            }
            return ParsedDictionaryQuery.PartialStem(
                rawStem = body,
                normalizedStem = normalized,
                betaCodeStem = betaCode,
            )
        }

        if (effective.isEmpty()) return ParsedDictionaryQuery.Empty
        return ParsedDictionaryQuery.Term(
            raw = body,
            normalized = normalized,
            betaCode = betaCode,
        )
    }

    fun groupTocByLetter(prefixes: List<TocPrefix>): List<TocLetterBucket> {
        if (prefixes.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<String, MutableList<TocPrefix>>()
        for (prefix in prefixes) {
            grouped.getOrPut(prefix.letter) { mutableListOf() }.add(prefix)
        }
        return grouped.map { (letter, list) ->
            TocLetterBucket(
                letter = letter,
                totalCount = list.sumOf { it.entryCount },
                prefixes = list,
            )
        }
    }
}
