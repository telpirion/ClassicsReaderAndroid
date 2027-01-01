package com.ericmschmidt.latinreader.desktop

import com.ericmschmidt.classicsreader.reader.CatalogParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LatinDesktopResourceSmokeTest {

    private fun openRes(path: String) =
        LatinDesktopCatalog::class.java.classLoader.getResourceAsStream(path)

    @Test
    fun allBundledLatinDesktopResourcesArePackagedOnClasspath() {
        val catalogText = openRes(LatinDesktopCatalog.CATALOG_ASSET)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        assertNotNull(catalogText, "Missing catalog.json on desktop classpath")
        val manifest = CatalogParser.parseManifest(catalogText)
        assertNotNull(manifest)
        assertEquals("latin", manifest.app)
        assertEquals(2, manifest.catalogVersion)
        assertTrue(manifest.works.size >= 11, "Expected v2 catalog with 11 Latin works")

        assertNotNull(openRes(LatinDesktopCatalog.DICTIONARY_ASSET), "Missing lewis.db.gz")
        assertNotNull(openRes(LatinDesktopCatalog.grammarWork.epubAsset), "Missing allen_and_greenough.epub")
        assertNotNull(openRes("docs/info.md"), "Missing docs/info.md")
        assertNotNull(openRes("docs/help.md"), "Missing docs/help.md")

        for (work in LatinDesktopCatalog.baseWorks.filter { it.isBundled }) {
            assertNotNull(openRes(work.epubAsset), "Missing ${work.epubAsset}")
            assertNotNull(openRes(work.englishEpubAsset), "Missing ${work.englishEpubAsset}")
            assertNotNull(openRes("covers/${work.coverKey}.webp"), "Missing cover for ${work.id}")
        }
    }
}
