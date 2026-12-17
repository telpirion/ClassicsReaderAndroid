package com.ericmschmidt.greekreader.utilities

import android.util.JsonReader
import com.ericmschmidt.classicsreader.logError
import com.ericmschmidt.classicsreader.utilities.ITextConverter
import com.ericmschmidt.classicsreader.utilities.getResourceStream
import com.ericmschmidt.greekreader.R
import java.io.InputStreamReader
import java.text.Normalizer

/**
 * Optional search-bar input helper converting Perseus Beta Code (Latin + diacritics)
 * into 1-to-1 precomposed UTF-8 polytonic Greek (Unicode NFC, standard tonos) and back.
 *
 * Uses a single-pass [StringBuilder] + lookup tables rather than regex splits and string
 * concatenation, and handles both `*(/h` and `*h(/` capital orderings, single-character
 * sigmas (`"s"` -> `"ς"`), and compounding stems (`"dus-"` -> `"δυσ-"`).
 */
class TextConverter internal constructor(
    forwardOverrides: Map<String, String>,
) : ITextConverter {

    private val reverseMap: Map<String, String>

    constructor() : this(loadDefaultMapping())

    init {
        val rev = HashMap<String, String>(forwardOverrides.size + 64)
        for ((key, value) in forwardOverrides) {
            val nfc = Normalizer.normalize(value, Normalizer.Form.NFC)
            rev.putIfAbsent(nfc, key)
        }
        // Always include standard ASCII base letters so conversion works even without JSON overrides.
        for ((latin, greek) in LOWER_MAP) {
            rev.putIfAbsent(greek.toString(), latin.toString())
        }
        for ((latin, greek) in UPPER_MAP) {
            rev.putIfAbsent(greek.toString(), "*$latin")
        }
        rev["ς"] = "s"
        rev["ϲ"] = "s"
        reverseMap = rev
    }

    override fun getLang(): String = LANG

    /**
     * Converts Beta Code input into precomposed Unicode NFC polytonic Greek, preserving
     * existing Greek characters, whitespace, newlines, and punctuation without crashes on
     * empty strings, standalone `"s"` / `"σ"`, or leading diacritics.
     */
    override fun convertSourceToTargetCharacters(source: String?): String {
        if (source.isNullOrEmpty()) return ""
        val out = StringBuilder(source.length)
        val len = source.length
        var i = 0

        while (i < len) {
            val ch = source[i]
            when {
                ch == '*' -> {
                    i++
                    val preStart = i
                    while (i < len && source[i] in DIACRITIC_COMBINING) i++
                    val preMarks = source.substring(preStart, i)
                    val upper = if (i < len) UPPER_MAP[source[i].lowercaseChar()] else null
                    if (upper != null) {
                        i++
                        val postStart = i
                        while (i < len && source[i] in DIACRITIC_COMBINING) i++
                        val postMarks = source.substring(postStart, i)
                        appendWithDiacritics(out, upper, preMarks, postMarks)
                    } else {
                        out.append('*')
                        appendRaw(out, preMarks)
                    }
                }

                ch.lowercaseChar() in LOWER_MAP -> {
                    val low = ch.lowercaseChar()
                    i++
                    val markStart = i
                    while (i < len && source[i] in DIACRITIC_COMBINING) i++
                    val marks = source.substring(markStart, i)
                    val base = if (low == 's') {
                        if (isMedialSigma(source, i)) 'σ' else 'ς'
                    } else {
                        LOWER_MAP.getValue(low)
                    }
                    appendWithDiacritics(out, base, marks, "")
                }

                ch == 'σ' || ch == 'ς' -> {
                    i++
                    out.append(if (isMedialSigma(source, i)) 'σ' else 'ς')
                }

                ch == ':' -> {
                    out.append('·')
                    i++
                }

                ch == '\'' -> {
                    out.append('’')
                    i++
                }

                else -> {
                    out.append(ch)
                    i++
                }
            }
        }

        return Normalizer.normalize(out.toString(), Normalizer.Form.NFC)
    }

    /**
     * Converts Unicode Greek text back to Beta Code sequences using the reverse lookup table
     * (normalizing input to NFC first so Greek Extended oxia matches standard tonos keys).
     */
    override fun convertTargetToSourceCharacters(target: String?): String {
        if (target.isNullOrEmpty()) return ""
        val nfc = Normalizer.normalize(target, Normalizer.Form.NFC)
        val out = StringBuilder(nfc.length * 2)
        for (ch in nfc) {
            val mapped = reverseMap[ch.toString()]
            if (mapped != null) {
                out.append(mapped)
            } else {
                out.append(revertViaDecomposition(ch))
            }
        }
        return out.toString()
    }

    private fun appendWithDiacritics(
        out: StringBuilder,
        base: Char,
        preMarks: String,
        postMarks: String,
    ) {
        if (preMarks.isEmpty() && postMarks.isEmpty()) {
            out.append(base)
            return
        }
        val cluster = StringBuilder(1 + preMarks.length + postMarks.length)
        cluster.append(base)
        for (m in preMarks) DIACRITIC_COMBINING[m]?.let(cluster::append)
        for (m in postMarks) DIACRITIC_COMBINING[m]?.let(cluster::append)
        out.append(Normalizer.normalize(cluster.toString(), Normalizer.Form.NFC))
    }

    private fun appendRaw(out: StringBuilder, marks: String) {
        for (m in marks) out.append(m)
    }

    private fun isMedialSigma(text: String, nextIndex: Int): Boolean {
        if (nextIndex >= text.length) return false
        val next = text[nextIndex]
        if (next == '-') return true
        if (next == '*') {
            var j = nextIndex + 1
            while (j < text.length && text[j] in DIACRITIC_COMBINING) j++
            return j < text.length && text[j].lowercaseChar() in LOWER_MAP
        }
        return next.lowercaseChar() in LOWER_MAP || isGreekLetter(next)
    }

    private fun revertViaDecomposition(ch: Char): String {
        val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
        if (decomposed.length <= 1) return ch.toString()
        val base = decomposed[0]
        val baseKey = reverseMap[base.toString()] ?: return ch.toString()
        val isUpper = baseKey.startsWith('*')
        val marks = StringBuilder()
        for (idx in 1 until decomposed.length) {
            REVERSE_COMBINING[decomposed[idx]]?.let(marks::append)
        }
        return if (isUpper) {
            "*$marks${baseKey.substring(1)}"
        } else {
            "$baseKey$marks"
        }
    }

    companion object {
        private const val LANG = "greek"

        private val LOWER_MAP = mapOf(
            'a' to 'α', 'b' to 'β', 'g' to 'γ', 'd' to 'δ', 'e' to 'ε',
            'z' to 'ζ', 'h' to 'η', 'q' to 'θ', 'i' to 'ι', 'k' to 'κ',
            'l' to 'λ', 'm' to 'μ', 'n' to 'ν', 'c' to 'ξ', 'o' to 'ο',
            'p' to 'π', 'r' to 'ρ', 's' to 'σ', 't' to 'τ', 'u' to 'υ',
            'f' to 'φ', 'x' to 'χ', 'y' to 'ψ', 'w' to 'ω', 'v' to 'ϝ',
        )

        private val UPPER_MAP = mapOf(
            'a' to 'Α', 'b' to 'Β', 'g' to 'Γ', 'd' to 'Δ', 'e' to 'Ε',
            'z' to 'Ζ', 'h' to 'Η', 'q' to 'Θ', 'i' to 'Ι', 'k' to 'Κ',
            'l' to 'Λ', 'm' to 'Μ', 'n' to 'Ν', 'c' to 'Ξ', 'o' to 'Ο',
            'p' to 'Π', 'r' to 'Ρ', 's' to 'Σ', 't' to 'Τ', 'u' to 'Υ',
            'f' to 'Φ', 'x' to 'Χ', 'y' to 'Ψ', 'w' to 'Ω', 'v' to 'Ϝ',
        )

        private val DIACRITIC_COMBINING = mapOf(
            ')' to '\u0313', // smooth breathing
            '(' to '\u0314', // rough breathing
            '/' to '\u0301', // acute (normalizes to tonos on bare vowels in NFC)
            '\\' to '\u0300', // grave
            '=' to '\u0342', // circumflex (perispomeni)
            '+' to '\u0308', // diaeresis
            '|' to '\u0345', // iota subscript
            '_' to '\u0304', // macron (Perseus)
            '&' to '\u0304', // macron (TLG)
            '^' to '\u0306', // breve (Perseus)
        )

        private val REVERSE_COMBINING = mapOf(
            '\u0313' to ')',
            '\u0314' to '(',
            '\u0301' to '/',
            '\u0300' to '\\',
            '\u0342' to '=',
            '\u0308' to '+',
            '\u0345' to '|',
            '\u0304' to '_',
            '\u0306' to '^',
        )

        private fun isGreekLetter(ch: Char): Boolean {
            val code = ch.code
            return (code in 0x0370..0x03FF || code in 0x1F00..0x1FFF) && ch.isLetter()
        }

        private fun loadDefaultMapping(): Map<String, String> = try {
            val map = HashMap<String, String>()
            getResourceStream(R.raw.latin_greek_text_conversion).use { stream ->
                JsonReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                    reader.beginObject()
                    while (reader.hasNext()) {
                        map[reader.nextName()] = reader.nextString()
                    }
                    reader.endObject()
                }
            }
            map
        } catch (ex: Exception) {
            logError(TextConverter::class.java, ex.message)
            emptyMap()
        }
    }
}
