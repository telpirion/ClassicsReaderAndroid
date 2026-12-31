package com.ericmschmidt.classicsreader.data

import java.text.Normalizer
import java.util.Locale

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
 * Pure-JVM query normalization mirroring the content pipeline's `normalize_headword` and
 * `betacode` transliteration index across Latin, Greek, Sanskrit (Devanāgarī / IAST), and
 * Hittite (Unicode Cuneiform / transliteration) so lookups hit the API-24-compatible
 * `COLLATE BINARY` B-tree indexes identically on all devices.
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
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            if (!ch.isLetter()) continue
            val lower = ch.lowercaseChar()
            if (isGreek && (lower == '\u03c2' || lower == '\u03f2')) {
                // Fold final sigma (ς) and lunate sigma (ϲ) into medial sigma (σ).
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
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            val lower = ch.lowercaseChar()
            if (lower in 'a'..'z') {
                out.append(lower)
            }
        }
        return out.toString()
    }

    /** Returns true if [raw] contains any ASCII or diacritic Latin letter (e.g. Beta Code, IAST, Hittite transliteration). */
    fun containsAsciiLetter(raw: String): Boolean {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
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
            val cp = Character.codePointAt(raw, i)
            if (cp in 0x12000..0x1254F) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun normalizeDevanagari(raw: String): String {
        val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val out = StringBuilder(nfc.length)
        for (ch in nfc) {
            val code = ch.code
            // Keep Devanāgarī letters, vowel signs (matras), anusvāra, visarga, and virama;
            // drop Vedic pitch accents (U+0951..U+0954), daṇḍas (U+0964..U+0965), digits, and whitespace.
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
            val cp = Character.codePointAt(raw, i)
            if (cp in 0x12000..0x1254F) {
                out.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    /** Exclusive upper bound for a `COLLATE BINARY` prefix range query (`col >= p AND col < hi`). */
    fun prefixUpperBound(prefix: String): String {
        if (prefix.isEmpty()) return ""
        val lastCp = Character.codePointBefore(prefix, prefix.length)
        val cutIndex = prefix.length - Character.charCount(lastCp)
        if (lastCp >= Character.MAX_CODE_POINT) return prefix + "\u0000"
        val nextCp = lastCp + 1
        return buildString(prefix.length + 2) {
            append(prefix, 0, cutIndex)
            appendCodePoint(nextCp)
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
            if (effective.codePointCount(0, effective.length) < MIN_STEM_LENGTH) {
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
