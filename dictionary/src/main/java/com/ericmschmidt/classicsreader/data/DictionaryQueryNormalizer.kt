package com.ericmschmidt.classicsreader.data

import java.text.Normalizer
import java.util.Locale

/** Parsed user dictionary query supporting exact/prefix, Greek Beta Code, and trailing-hyphen stems. */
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
 * Pure-JVM query normalization mirroring `tools/content-pipeline/beta_code.py`'s
 * `normalize_headword` and `build_dictionaries.py`'s `betacode` column so lookups
 * hit the API-24-compatible `COLLATE BINARY` B-tree indexes identically on all devices.
 */
object DictionaryQueryNormalizer {

    const val MIN_STEM_LENGTH = 3

    fun normalizeHeadword(raw: String, isGreek: Boolean): String {
        if (raw.isBlank()) return ""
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

    fun normalizeBetaCode(raw: String): String {
        if (raw.isBlank()) return ""
        val out = StringBuilder(raw.length)
        for (ch in raw.lowercase(Locale.ROOT)) {
            if (ch in 'a'..'z') {
                out.append(ch)
            }
        }
        return out.toString()
    }

    fun containsAsciiLetter(raw: String): Boolean = raw.any { it in 'a'..'z' || it in 'A'..'Z' }

    /** Exclusive upper bound for a `COLLATE BINARY` prefix range query (`col >= p AND col < hi`). */
    fun prefixUpperBound(prefix: String): String {
        if (prefix.isEmpty()) return ""
        val last = prefix.last()
        if (last == Char.MAX_VALUE) return prefix + Char.MIN_VALUE
        return prefix.dropLast(1) + (last.code + 1).toChar()
    }

    fun parse(raw: String, isGreek: Boolean): ParsedDictionaryQuery {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ParsedDictionaryQuery.Empty

        val isStem = trimmed.endsWith('-')
        val body = if (isStem) trimmed.dropLast(1).trimEnd() else trimmed
        if (body.isEmpty()) {
            return if (isStem) ParsedDictionaryQuery.StemTooShort("") else ParsedDictionaryQuery.Empty
        }

        val useBetaCode = isGreek && containsAsciiLetter(body)
        val betaCode = if (useBetaCode) normalizeBetaCode(body) else null
        val normalized = if (useBetaCode) "" else normalizeHeadword(body, isGreek = isGreek)
        val effective = betaCode ?: normalized

        if (isStem) {
            if (effective.length < MIN_STEM_LENGTH) {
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
