package com.ericmschmidt.sanskritreader

import com.ericmschmidt.sanskritreader.data.SanskritReaderLibrary
import com.ericmschmidt.sanskritreader.utilities.SanskritTextConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SanskritTextConverterTest {

    private val converter = SanskritTextConverter()

    @Test
    fun convertsIastAndAsciiToDevanagari() {
        assertEquals("धर्म", converter.convertSourceToTargetCharacters("dharma"))
        assertEquals("आत्मन्", converter.convertSourceToTargetCharacters("ātman"))
        assertEquals("कृष्ण", converter.convertSourceToTargetCharacters("kṛṣṇa"))
        assertEquals("शिव", converter.convertSourceToTargetCharacters("śiva"))
        assertEquals("भगवद्गीता", converter.convertSourceToTargetCharacters("bhagavadgītā"))
        assertEquals("ऋषि", converter.convertSourceToTargetCharacters("ṛṣi"))
        assertEquals("अंश", converter.convertSourceToTargetCharacters("aṃśa"))
    }

    @Test
    fun convertsDevanagariBackToIast() {
        assertEquals("dharma", converter.convertTargetToSourceCharacters("धर्म"))
        assertEquals("ātman", converter.convertTargetToSourceCharacters("आत्मन्"))
        assertEquals("kṛṣṇa", converter.convertTargetToSourceCharacters("कृष्ण"))
    }

    @Test
    fun libraryDeclaresBundledTextsDictionaryAndGrammar() {
        val library = SanskritReaderLibrary()
        assertEquals(4, library.getCatalogWorks().size)
        assertEquals("macdonell.db.gz", library.getDictionaryAssetName())
        assertEquals("sanskrit_grammar.epub", library.getEpubGrammar().epubAsset)
        assertTrue(library.getCatalogWorks().all { it.isBundled && it.epubAsset.endsWith("_sa.epub") })
    }
}
