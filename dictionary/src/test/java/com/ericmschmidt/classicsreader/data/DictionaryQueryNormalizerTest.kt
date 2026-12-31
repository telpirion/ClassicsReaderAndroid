package com.ericmschmidt.classicsreader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryQueryNormalizerTest {

    @Test
    fun normalizeLatinStripsMacronsDigitsAndPunctuation() {
        assertEquals("abdico", DictionaryQueryNormalizer.normalizeHeadword("abdīcō2", isGreek = false))
        assertEquals("adfluenter", DictionaryQueryNormalizer.normalizeHeadword("(adfluenter)", isGreek = false))
        assertEquals("adsum", DictionaryQueryNormalizer.normalizeHeadword("ad-sum", isGreek = false))
        assertEquals("facio", DictionaryQueryNormalizer.normalizeHeadword("  Faciō  ", isGreek = false))
    }

    @Test
    fun normalizeGreekStripsDiacriticsIncludingOxiaAndFoldsSigma() {
        // U+1F79 (oxia) and U+03CC (tonos) both normalize identically; final ς and lunate ϲ fold to σ.
        assertEquals("λογοσ", DictionaryQueryNormalizer.normalizeHeadword("λόγος", isGreek = true))
        assertEquals("λογοσ", DictionaryQueryNormalizer.normalizeHeadword("λ\u1f79γος", isGreek = true))
        assertEquals("λογοσ", DictionaryQueryNormalizer.normalizeHeadword("λογοϲ", isGreek = true))
        assertEquals("ααατοσ", DictionaryQueryNormalizer.normalizeHeadword("ἀάᾱτος1", isGreek = true))
        assertEquals("η", DictionaryQueryNormalizer.normalizeHeadword("Ἥ", isGreek = true))
    }

    @Test
    fun parseEnforcesMinimumThreeLetterPartialStemAndNeverCrashes() {
        assertEquals(ParsedDictionaryQuery.Empty, DictionaryQueryNormalizer.parse("", isGreek = false))
        assertEquals(ParsedDictionaryQuery.Empty, DictionaryQueryNormalizer.parse("   ", isGreek = true))
        assertEquals(ParsedDictionaryQuery.StemTooShort(""), DictionaryQueryNormalizer.parse("-", isGreek = false))
        assertEquals(ParsedDictionaryQuery.StemTooShort("a"), DictionaryQueryNormalizer.parse("a-", isGreek = false))
        assertEquals(ParsedDictionaryQuery.StemTooShort("ab"), DictionaryQueryNormalizer.parse("ab-", isGreek = false))
        assertEquals(ParsedDictionaryQuery.StemTooShort("ab"), DictionaryQueryNormalizer.parse("ab1-", isGreek = false))
        assertEquals(ParsedDictionaryQuery.StemTooShort("po"), DictionaryQueryNormalizer.parse("p/o-", isGreek = true))

        val latinStem = DictionaryQueryNormalizer.parse("fac-", isGreek = false) as ParsedDictionaryQuery.PartialStem
        assertEquals("fac", latinStem.normalizedStem)
        assertNull(latinStem.betaCodeStem)

        val greekUniStem = DictionaryQueryNormalizer.parse("λόγ-", isGreek = true) as ParsedDictionaryQuery.PartialStem
        assertEquals("λογ", greekUniStem.normalizedStem)
        assertNull(greekUniStem.betaCodeStem)

        val greekBetaStem = DictionaryQueryNormalizer.parse("lo/g-", isGreek = true) as ParsedDictionaryQuery.PartialStem
        assertEquals("log", greekBetaStem.betaCodeStem)
        assertEquals("log", greekBetaStem.lookupKey)
    }

    @Test
    fun parseNormalTermsAndAsciiDetection() {
        assertTrue(DictionaryQueryNormalizer.containsAsciiLetter("lo/gos"))
        assertFalse(DictionaryQueryNormalizer.containsAsciiLetter("λόγος"))

        val term = DictionaryQueryNormalizer.parse("lo/gos", isGreek = true) as ParsedDictionaryQuery.Term
        assertEquals("logos", term.betaCode)

        val latin = DictionaryQueryNormalizer.parse("abactus", isGreek = false) as ParsedDictionaryQuery.Term
        assertEquals("abactus", latin.normalized)
        assertNull(latin.betaCode)
    }

    @Test
    fun prefixUpperBoundAndTocGrouping() {
        assertEquals("fad", DictionaryQueryNormalizer.prefixUpperBound("fac"))
        assertEquals("λοδ", DictionaryQueryNormalizer.prefixUpperBound("λογ"))
        assertEquals("", DictionaryQueryNormalizer.prefixUpperBound(""))

        val buckets = DictionaryQueryNormalizer.groupTocByLetter(
            listOf(
                TocPrefix("A", "aba", 0, 12),
                TocPrefix("A", "abd", 12, 8),
                TocPrefix("F", "fac", 20, 5),
            ),
        )
        assertEquals(2, buckets.size)
        assertEquals("A", buckets[0].letter)
        assertEquals(20, buckets[0].totalCount)
        assertEquals(2, buckets[0].prefixes.size)
        assertEquals("F", buckets[1].letter)
        assertEquals(5, buckets[1].totalCount)
    }

    @Test
    fun wrapIfGzippedHandlesBothRawAndGzippedStreams() {
        val payload = "SQLite format 3\u0000hello".toByteArray(Charsets.UTF_8)
        val rawOut = SQLiteDictionaryDataSource.wrapIfGzipped(payload.inputStream()).use { it.readBytes() }
        assertEquals(payload.toList(), rawOut.toList())

        val gzBuf = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(gzBuf).use { it.write(payload) }
        val gzOut = SQLiteDictionaryDataSource.wrapIfGzipped(gzBuf.toByteArray().inputStream()).use { it.readBytes() }
        assertEquals(payload.toList(), gzOut.toList())
    }

    @Test
    fun normalizeAndParseSanskritDevanagariIastAndHittiteCuneiform() {
        // Devanāgarī preserves vowel matras and virama while stripping daṇḍas/Vedic pitch accents.
        assertEquals("धर्म", DictionaryQueryNormalizer.normalizeHeadword("धर्म।", isGreek = true))
        assertEquals("आत्मन्", DictionaryQueryNormalizer.normalizeHeadword("आत्मन्", isGreek = true))
        assertEquals("कृष्ण", DictionaryQueryNormalizer.normalizeHeadword("कृष्ण", isGreek = true))

        // IAST diacritics fold cleanly to ASCII for the betacode/transliteration B-tree index.
        val iastTerm = DictionaryQueryNormalizer.parse("ātman", isGreek = true) as ParsedDictionaryQuery.Term
        assertEquals("atman", iastTerm.betaCode)
        val iastKrsna = DictionaryQueryNormalizer.parse("kṛṣṇa", isGreek = true) as ParsedDictionaryQuery.Term
        assertEquals("krsna", iastKrsna.betaCode)
        val iastStem = DictionaryQueryNormalizer.parse("dharm-", isGreek = true) as ParsedDictionaryQuery.PartialStem
        assertEquals("dharm", iastStem.betaCodeStem)

        // Unicode Cuneiform (supplementary plane U+12000..U+1254F) stays intact across normalization & upper-bound.
        val watar = "𒉿𒀀𒋻"
        assertEquals(watar, DictionaryQueryNormalizer.normalizeHeadword(watar, isGreek = true))
        val cuneiTerm = DictionaryQueryNormalizer.parse(watar, isGreek = true) as ParsedDictionaryQuery.Term
        assertEquals(watar, cuneiTerm.normalized)
        assertNull(cuneiTerm.betaCode)
        val upper = DictionaryQueryNormalizer.prefixUpperBound(watar)
        assertTrue(upper > watar)
        assertEquals(3, upper.codePointCount(0, upper.length))

        // Hittite Latin transliteration with ḫ / š folds cleanly to ASCII.
        val hitTerm = DictionaryQueryNormalizer.parse("ḫattušili", isGreek = true) as ParsedDictionaryQuery.Term
        assertEquals("hattusili", hitTerm.betaCode)
    }
}
