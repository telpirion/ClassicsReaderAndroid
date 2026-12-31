package com.ericmschmidt.hittitereader

import com.ericmschmidt.hittitereader.data.HittiteReaderLibrary
import com.ericmschmidt.hittitereader.utilities.HittiteTextConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HittiteTextConverterTest {

    private val converter = HittiteTextConverter()

    @Test
    fun convertsHittiteTransliterationAndLogogramsToUnicodeCuneiform() {
        assertEquals("𒉿𒀀𒋻", converter.convertSourceToTargetCharacters("wa-a-tar"))
        assertEquals("𒉿𒀀𒋻", converter.convertSourceToTargetCharacters("wātar"))
        assertEquals("𒈗", converter.convertSourceToTargetCharacters("LUGAL"))
        assertEquals("𒌷", converter.convertSourceToTargetCharacters("URU"))
        assertEquals("𒉡", converter.convertSourceToTargetCharacters("nu"))
        assertEquals("𒀜𒋫𒀸", converter.convertSourceToTargetCharacters("at-ta-aš"))
        assertEquals("𒄩𒀜𒌅𒅆𒇷", converter.convertSourceToTargetCharacters("ḫa-at-tu-ši-li"))
    }

    @Test
    fun libraryDeclaresFiveCuneiformTabletsDictionaryAndGrammar() {
        val library = HittiteReaderLibrary()
        assertEquals(5, library.getCatalogWorks().size)
        assertEquals("hittite.db.gz", library.getDictionaryAssetName())
        assertEquals("hittite_grammar.epub", library.getEpubGrammar().epubAsset)
        assertTrue(library.getCatalogWorks().all { it.isBundled && it.epubAsset.endsWith("_hit.epub") })
    }
}
