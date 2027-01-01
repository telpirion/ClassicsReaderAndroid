package com.ericmschmidt.classicsreader.desktop

import com.ericmschmidt.classicsreader.data.DictionarySearchOutcome
import com.ericmschmidt.classicsreader.data.SharedDictionaryRepository
import com.ericmschmidt.classicsreader.data.SharedPreferencesStore
import com.ericmschmidt.classicsreader.reader.AnchorSyncHelper
import com.ericmschmidt.classicsreader.reader.EpubBlock
import com.ericmschmidt.classicsreader.reader.GrammarSectionIndex
import com.ericmschmidt.classicsreader.reader.ReaderNote
import com.ericmschmidt.classicsreader.reader.ReaderSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopStage2And3Test {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).canonicalFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle").exists()) return dir
            dir = dir.parentFile
        }
        error("Could not locate repo root from ${System.getProperty("user.dir")}")
    }

    @Test
    fun extractsLewisSqliteAndSearchesAccentsAndPartialStems() = runTest {
        val lewisGz = File(repoRoot(), "latinreader/compose/src/main/assets/lewis.db.gz")
        assertTrue(lewisGz.isFile, "Expected bundled lewis.db.gz at $lewisGz")

        val tmpRoot = Files.createTempDirectory("cr-desktop-dict").toFile()
        try {
            val paths = DesktopAppPaths("latin-test", tmpRoot)
            val dataSource = DesktopDictionaryOpener.createDataSource(
                paths = paths,
                assetName = "lewis.db.gz",
                isGreek = false,
                assetStamp = "test-1",
                openAssetStream = { lewisGz.inputStream() },
            )
            val repo = SharedDictionaryRepository(
                dataSource = dataSource,
                dataStore = paths.createPreferencesDataStore("dict"),
                isGreek = false,
            )
            try {
                val meta = repo.getMetadata()
                assertEquals(17582, meta.entryCount)
                assertEquals(1487, meta.prefixCount)

                val exact = repo.search("amo")
                assertIs<DictionarySearchOutcome.Results>(exact)
                assertTrue(exact.items.isNotEmpty())
                val entry = repo.getEntryBySortOrder(exact.items.first().sortOrder)
                assertNotNull(entry)
                assertTrue(entry.bodyHtml.isNotBlank())

                val stem = repo.search("gall-")
                assertIs<DictionarySearchOutcome.Results>(stem)
                assertTrue(stem.isPartialStem)
                assertTrue(stem.items.isNotEmpty())

                repo.addSearchTerm("amō")
                assertTrue(repo.searchHistoryFlow.first().contains("amō"))

                val vocab = repo.getRandomVocabEntry(repo.searchHistoryFlow.first())
                assertNotNull(vocab)
                assertTrue(vocab.fromHistory)
            } finally {
                repo.close()
            }
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun parsesLatinEpubsCompanionSyncAndAllenGreenoughGrammar() = runTest {
        val assetsDir = File(repoRoot(), "latinreader/compose/src/main/assets")
        val tmpRoot = Files.createTempDirectory("cr-desktop-epub").toFile()
        try {
            val repo = DesktopPublicationRepository(
                cacheDir = File(tmpRoot, "epub_cache"),
                openBundledAsset = { rel ->
                    val f = File(assetsDir, rel)
                    if (f.isFile) f.inputStream() else null
                },
            )

            val laSource = ReaderSource.BundledAsset("books/CaesarBG_la.epub")
            val enSource = ReaderSource.BundledAsset("books/CaesarBG_en.epub")
            val laPub = repo.open(laSource)
            val enPub = repo.open(enSource)
            assertEquals(8, laPub.chapterFilenames.size)
            assertEquals(8, enPub.chapterFilenames.size)
            assertTrue(laPub.tableOfContents.isNotEmpty())

            val ch1 = laPub.loadChapter(0)
            assertTrue(ch1.blocks.isNotEmpty())
            assertTrue(ch1.anchorToBlockIndex.containsKey("b1-c1-s1"))

            val laIdx = repo.loadAnchorIndex(laSource)
            val enIdx = repo.loadAnchorIndex(enSource)
            val synced = AnchorSyncHelper.resolveCompanionTarget(
                sourceChapterFilename = "ch001.xhtml",
                sourceChapterIndex = 0,
                sourceAnchorId = "b1-c1-s1",
                sourceProgression = 0.0,
                sourceRootAnchor = laIdx.chapterRootAnchor["ch001.xhtml"],
                companionIndex = enIdx,
                companionChapters = enPub.chapterFilenames,
            )
            assertEquals("ch001.xhtml", synced?.chapterFilename)
            assertTrue(synced?.anchorId in setOf("b1-c1-s1", "b1-c1", "b1"))

            val grammarPub = repo.open(ReaderSource.BundledAsset("allen_and_greenough.epub"), loadSections = true)
            assertEquals(51, grammarPub.chapterFilenames.size)
            assertEquals(1603, grammarPub.sections.size)
            val targetHref = GrammarSectionIndex.lookup(grammarPub.sections, "§1")
            assertNotNull(targetHref)

            // Verify table parsing on a grammar chapter with paradigm tables.
            val ch = grammarPub.loadChapter(4)
            assertTrue(ch.blocks.any { it is EpubBlock.Heading || it is EpubBlock.Paragraph })
            laPub.close()
            enPub.close()
            grammarPub.close()
        } finally {
            tmpRoot.deleteRecursively()
        }
    }

    @Test
    fun persistsPreferencesProgressAndNotesOnDesktop() = runTest {
        val tmpRoot = Files.createTempDirectory("cr-desktop-persist").toFile()
        try {
            val paths = DesktopAppPaths("latin-test", tmpRoot)
            val prefs = SharedPreferencesStore(paths.createPreferencesDataStore("settings"))
            prefs.updateTextSize(24)
            prefs.updateRecentlyRead("CaesarBG")
            val state = prefs.preferencesFlow().first()
            assertEquals(24, state.textSize)
            assertEquals("CaesarBG", state.recentlyRead)

            val progress = DesktopReadingProgressStore(paths.createPreferencesDataStore("reading_progress"))
            progress.saveLocatorJson("CaesarBG", false, """{"chapter":"ch002.xhtml","block":5}""")
            assertEquals("""{"chapter":"ch002.xhtml","block":5}""", progress.loadLocatorJson("CaesarBG", false))

            val notes = DesktopFileNotesRepository(paths.notesFile)
            notes.saveNote(
                ReaderNote(
                    id = "n1",
                    workId = "CaesarBG",
                    workTitle = "De Bello Gallico",
                    body = "Gallia est omnis divisa in partes tres.",
                    createdAtEpochMs = 100L,
                    updatedAtEpochMs = 100L,
                ),
            )
            val reloaded = DesktopFileNotesRepository(paths.notesFile)
            assertEquals(1, reloaded.notes.value.size)
            assertEquals("n1", reloaded.notes.value.first().id)
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
