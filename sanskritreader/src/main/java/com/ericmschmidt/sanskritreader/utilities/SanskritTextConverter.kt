package com.ericmschmidt.sanskritreader.utilities

import com.ericmschmidt.classicsreader.utilities.ITextConverter
import java.text.Normalizer

/**
 * Lossless IAST (and common ASCII) <-> Devanāgarī converter for live search input preview in
 * Sanskrit Reader (e.g. `dharmakṣetre` -> `धर्मक्षेत्रे`, `ātman` -> `आत्मन्`, `kṛṣṇa` -> `कृष्ण`).
 */
class SanskritTextConverter : ITextConverter {

    override fun getLang(): String = "sa"

    override fun convertSourceToTargetCharacters(source: String?): String? {
        if (source.isNullOrEmpty()) return source
        val input = Normalizer.normalize(source, Normalizer.Form.NFC).lowercase()
        val out = StringBuilder(input.length)
        var i = 0
        val n = input.length

        while (i < n) {
            val consonant = matchLongest(input, i, CONSONANTS)
            if (consonant != null) {
                val (cLen, cDev) = consonant
                i += cLen
                val vowel = matchLongest(input, i, VOWEL_MATRAS)
                if (vowel != null) {
                    val (vLen, vMatra) = vowel
                    out.append(cDev).append(vMatra)
                    i += vLen
                } else {
                    out.append(cDev).append(VIRAMA)
                }
                continue
            }

            val indepVowel = matchLongest(input, i, VOWELS_INDEP)
            if (indepVowel != null) {
                val (vLen, vDev) = indepVowel
                out.append(vDev)
                i += vLen
                continue
            }

            val mark = MARKS[input[i]]
            if (mark != null) {
                out.append(mark)
                i++
                continue
            }

            out.append(input[i])
            i++
        }
        return Normalizer.normalize(out.toString(), Normalizer.Form.NFC)
    }

    override fun convertTargetToSourceCharacters(target: String?): String? {
        if (target.isNullOrEmpty()) return target
        val nfc = Normalizer.normalize(target, Normalizer.Form.NFC)
        val out = StringBuilder(nfc.length * 2)
        var i = 0
        val n = nfc.length
        while (i < n) {
            val ch = nfc[i]
            val cIast = DEV_CONSONANTS[ch]
            if (cIast != null) {
                out.append(cIast)
                val next = if (i + 1 < n) nfc[i + 1] else '\u0000'
                when {
                    next == VIRAMA -> i += 2
                    DEV_MATRAS.containsKey(next) -> {
                        out.append(DEV_MATRAS[next])
                        i += 2
                    }
                    else -> {
                        out.append('a')
                        i++
                    }
                }
                continue
            }
            val vIast = DEV_VOWELS[ch]
            if (vIast != null) {
                out.append(vIast)
                i++
                continue
            }
            val mIast = DEV_MARKS[ch]
            if (mIast != null) {
                out.append(mIast)
                i++
                continue
            }
            out.append(ch)
            i++
        }
        return Normalizer.normalize(out.toString(), Normalizer.Form.NFC)
    }

    private fun matchLongest(text: String, offset: Int, table: List<Pair<String, String>>): Pair<Int, String>? {
        for ((token, mapped) in table) {
            if (text.startsWith(token, offset)) {
                return token.length to mapped
            }
        }
        return null
    }

    private companion object {
        const val VIRAMA = '\u094D'

        // Ordered longest-first so digraphs (kh, gh, ch, jh, ṭh, ḍh, th, dh, ph, bh, sh) match before single letters.
        val CONSONANTS: List<Pair<String, String>> = listOf(
            "kh" to "ख", "gh" to "घ", "ch" to "छ", "jh" to "झ",
            "ṭh" to "ठ", "ḍh" to "ढ", "th" to "थ", "dh" to "ध",
            "ph" to "फ", "bh" to "भ", "sh" to "श",
            "k" to "क", "g" to "ग", "ṅ" to "ङ",
            "c" to "च", "j" to "ज", "ñ" to "ञ",
            "ṭ" to "ट", "ḍ" to "ड", "ṇ" to "ण",
            "t" to "त", "d" to "द", "n" to "न",
            "p" to "प", "b" to "ब", "m" to "म",
            "y" to "य", "r" to "र", "l" to "ल", "ḻ" to "ळ", "v" to "व", "w" to "व",
            "ś" to "श", "ṣ" to "ष", "s" to "स", "h" to "ह",
        )

        val VOWEL_MATRAS: List<Pair<String, String>> = listOf(
            "ai" to "ै", "au" to "ौ", "aa" to "ा", "ii" to "ी", "uu" to "ू",
            "ā" to "ा", "ī" to "ी", "ū" to "ू", "ṝ" to "ॄ", "ṛ" to "ृ", "ḹ" to "ॣ", "ḷ" to "ॢ",
            "a" to "", "i" to "ि", "u" to "ु", "e" to "े", "o" to "ो",
        )

        val VOWELS_INDEP: List<Pair<String, String>> = listOf(
            "ai" to "ऐ", "au" to "औ", "aa" to "आ", "ii" to "ई", "uu" to "ऊ",
            "ā" to "आ", "ī" to "ई", "ū" to "ऊ", "ṝ" to "ॠ", "ṛ" to "ऋ", "ḹ" to "ॡ", "ḷ" to "ऌ",
            "a" to "अ", "i" to "इ", "u" to "उ", "e" to "ए", "o" to "ओ",
        )

        val MARKS: Map<Char, String> = mapOf(
            'ṃ' to "ं", 'ṁ' to "ं", 'ḥ' to "ः", '\'' to "ऽ",
        )

        val DEV_CONSONANTS: Map<Char, String> = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ṅ",
            'च' to "c", 'छ' to "ch", 'ज' to "j", 'झ' to "jh", 'ञ' to "ñ",
            'ट' to "ṭ", 'ठ' to "ṭh", 'ड' to "ḍ", 'ढ' to "ḍh", 'ण' to "ṇ",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "ḻ", 'व' to "v",
            'श' to "ś", 'ष' to "ṣ", 'स' to "s", 'ह' to "h",
        )

        val DEV_MATRAS: Map<Char, String> = mapOf(
            'ा' to "ā", 'ि' to "i", 'ी' to "ī", 'ु' to "u", 'ू' to "ū",
            'ृ' to "ṛ", 'ॄ' to "ṝ", 'ॢ' to "ḷ", 'ॣ' to "ḹ",
            'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        )

        val DEV_VOWELS: Map<Char, String> = mapOf(
            'अ' to "a", 'आ' to "ā", 'इ' to "i", 'ई' to "ī", 'उ' to "u", 'ऊ' to "ū",
            'ऋ' to "ṛ", 'ॠ' to "ṝ", 'ऌ' to "ḷ", 'ॡ' to "ḹ",
            'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        )

        val DEV_MARKS: Map<Char, String> = mapOf(
            'ं' to "ṃ", 'ः' to "ḥ", 'ँ' to "m̐", 'ऽ' to "'",
        )
    }
}
