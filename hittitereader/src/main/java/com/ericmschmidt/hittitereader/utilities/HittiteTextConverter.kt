package com.ericmschmidt.hittitereader.utilities

import com.ericmschmidt.classicsreader.utilities.ITextConverter
import java.text.Normalizer

/**
 * Converts Hittite syllabic transliterations and common Sumerograms/Akkadograms to Unicode
 * Cuneiform (`U+12000..U+1254F`) for live search bar preview (e.g. `wa-a-tar` -> `𒉿𒀀𒋻`,
 * `lugal` -> `𒈗`, `nu` -> `𒉡`, `uru` -> `𒌷`).
 */
class HittiteTextConverter : ITextConverter {

    override fun getLang(): String = "hit"

    override fun convertSourceToTargetCharacters(source: String?): String? {
        if (source.isNullOrEmpty()) return source
        val normalized = foldTranslit(source)
        val tokens = normalized.split(Regex("[\\s\\-.]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return source

        val out = StringBuilder()
        var convertedAny = false
        for (token in tokens) {
            val whole = WORD_AND_LOGOGRAM_MAP[token]
            if (whole != null) {
                out.append(whole)
                convertedAny = true
                continue
            }
            val syllabified = convertSyllables(token)
            if (syllabified != null) {
                out.append(syllabified)
                convertedAny = true
            } else {
                out.append(token)
            }
        }
        return if (convertedAny) out.toString() else source
    }

    override fun convertTargetToSourceCharacters(target: String?): String? {
        if (target.isNullOrEmpty()) return target
        val out = mutableListOf<String>()
        var i = 0
        while (i < target.length) {
            val cp = Character.codePointAt(target, i)
            val sign = String(Character.toChars(cp))
            out.add(REVERSE_SIGN_MAP[sign] ?: sign)
            i += Character.charCount(cp)
        }
        return out.joinToString("-")
    }

    private fun convertSyllables(token: String): String? {
        val out = StringBuilder()
        var i = 0
        val n = token.length
        while (i < n) {
            var matched = false
            for ((syl, sign) in SYLLABARY) {
                if (token.startsWith(syl, i)) {
                    out.append(sign)
                    i += syl.length
                    matched = true
                    break
                }
            }
            if (!matched) return null
        }
        return out.toString()
    }

    private fun foldTranslit(raw: String): String {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            out.append(ch.lowercaseChar())
        }
        return out.toString().trim()
    }

    private companion object {
        val WORD_AND_LOGOGRAM_MAP: Map<String, String> = mapOf(
            "lugal" to "𒈗",
            "uru" to "𒌷",
            "dingir" to "𒀭",
            "kur" to "𒆳",
            "dumu" to "𒌉",
            "lu" to "𒇽",
            "ninda" to "𒃻",
            "gal" to "𒃲",
            "ina" to "𒀸",
            "ana" to "𒀀𒈾",
            "umma" to "𒌝𒈠",
            "watar" to "𒉿𒀀𒋻",
            "attas" to "𒀜𒋫𒀸",
            "annas" to "𒀭𒈾𒀸",
            "nepis" to "𒉈𒁉𒅖",
            "eszi" to "𒂊𒌍𒍣",
            "anitta" to "𒁹𒀀𒉌𒀉𒋫",
            "hattusa" to "𒌷𒄩𒀜𒌅𒊭",
            "hatti" to "𒆳𒌷𒄩𒀜𒋾",
            "nu" to "𒉡",
        )

        // Core Hittite cuneiform syllabary (longest keys first).
        val SYLLABARY: List<Pair<String, String>> = listOf(
            "tar" to "𒋻", "kal" to "𒆗", "kar" to "𒋼𒀀", "mar" to "𒈥", "par" to "𒁇",
            "sar" to "𒊬", "har" to "𒄯", "hal" to "𒄬", "kan" to "𒃷", "san" to "𒊭𒀭",
            "man" to "𒈠𒀭", "nam" to "𒉆", "dam" to "𒁮", "tam" to "𒁮", "kam" to "𒄰",
            "ba" to "𒁀", "be" to "𒁁", "bi" to "𒁉", "bu" to "𒁍",
            "pa" to "𒉺", "pe" to "𒁉", "pi" to "𒁉", "pu" to "𒁍",
            "da" to "𒁕", "de" to "𒁲", "di" to "𒁲", "du" to "𒁺",
            "ta" to "𒋫", "te" to "𒋼", "ti" to "𒋾", "tu" to "𒌅",
            "ga" to "𒂵", "ge" to "𒄀", "gi" to "𒄀", "gu" to "𒄖",
            "ka" to "𒅗", "ke" to "𒆠", "ki" to "𒆠", "ku" to "𒆪",
            "ha" to "𒄩", "he" to "𒄭", "hi" to "𒄭", "hu" to "𒄷",
            "la" to "𒆷", "le" to "𒇷", "li" to "𒇷", "lu" to "𒇻",
            "ma" to "𒈠", "me" to "𒈨", "mi" to "𒈪", "mu" to "𒈬",
            "na" to "𒈾", "ne" to "𒉈", "ni" to "𒉌", "nu" to "𒉡",
            "ra" to "𒊏", "re" to "𒊑", "ri" to "𒊑", "ru" to "𒊒",
            "sa" to "𒊭", "se" to "𒊺", "si" to "𒅆", "su" to "𒋗",
            "wa" to "𒉿", "wi" to "𒉿", "ya" to "𒅀", "za" to "𒍝", "ze" to "𒍣", "zi" to "𒍣", "zu" to "𒍪",
            "ab" to "𒀊", "ap" to "𒀊", "ad" to "𒀜", "at" to "𒀜", "ag" to "𒀝", "ak" to "𒀝",
            "ah" to "𒄴", "al" to "𒀠", "am" to "𒄠", "an" to "𒀭", "ar" to "𒅈", "as" to "𒀸", "az" to "𒊍",
            "eb" to "𒅁", "ep" to "𒅁", "ed" to "𒀉", "et" to "𒀉", "ek" to "𒅅", "el" to "𒂖",
            "em" to "𒅎", "en" to "𒂗", "er" to "𒅕", "es" to "𒌍",
            "ib" to "𒅁", "ip" to "𒅁", "id" to "𒀉", "it" to "𒀉", "ik" to "𒅅", "il" to "𒅋",
            "im" to "𒅎", "in" to "𒅔", "ir" to "𒅕", "is" to "𒅖", "iz" to "𒄑",
            "ub" to "𒌒", "up" to "𒌒", "ud" to "𒌓", "ut" to "𒌓", "uk" to "𒊌", "ul" to "𒌌",
            "um" to "𒌝", "un" to "𒌦", "ur" to "𒌨", "us" to "𒍑", "uz" to "𒊻",
            "a" to "𒀀", "e" to "𒂊", "i" to "𒄿", "u" to "𒌋",
        )

        val REVERSE_SIGN_MAP: Map<String, String> =
            (SYLLABARY.associate { (k, v) -> v to k }) +
                WORD_AND_LOGOGRAM_MAP.filterValues { it.codePointCount(0, it.length) == 1 }
                    .entries.associate { (k, v) -> v to k.uppercase() }
    }
}
