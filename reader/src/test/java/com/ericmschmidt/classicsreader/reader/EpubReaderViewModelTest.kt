package com.ericmschmidt.classicsreader.reader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.ericmschmidt.classicsreader.data.WorkInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryPreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        transform(state.value).also { state.value = it }
}

private class FakeOpenedPublication(
    override val title: String,
    override val author: String = "Author",
    override val chapterFilenames: List<String> = listOf("ch001.xhtml", "ch002.xhtml", "ch003.xhtml"),
    override val tableOfContents: List<ReaderTocItem> = listOf(
        ReaderTocItem("Book I", "text/ch001.xhtml", 0),
        ReaderTocItem("Book II", "text/ch002.xhtml", 0),
    ),
    override val totalPositions: Int = 40,
    override val sections: Map<String, String> = emptyMap(),
) : OpenedPublication {
    var closed = false
    override fun close() {
        closed = true
    }
}

private class FakePublicationRepository(
    private val publications: Map<String, FakeOpenedPublication>,
    private val anchorIndexes: Map<String, AnchorIndex> = emptyMap(),
) : PublicationRepository {
    val openedKeys = mutableListOf<String>()
    val anchorIndexKeys = mutableListOf<String>()

    override suspend fun open(source: ReaderSource, loadSections: Boolean): OpenedPublication {
        openedKeys.add(source.cacheKey)
        return publications[source.cacheKey] ?: error("Missing fake publication ${source.cacheKey}")
    }

    override suspend fun loadAnchorIndex(source: ReaderSource): AnchorIndex {
        anchorIndexKeys.add(source.cacheKey)
        return anchorIndexes[source.cacheKey] ?: AnchorIndex.EMPTY
    }
}

class EpubReaderViewModelTest {

    private fun sampleBook() = WorkInfo(
        id = "CaesarBG",
        title = "De Bello Gallico",
        englishTitle = "The Gallic Wars",
        epubAsset = "books/CaesarBG_la.epub",
        englishEpubAsset = "books/CaesarBG_en.epub",
        workType = WorkInfo.WorkType.PROSE,
        format = WorkInfo.ContentFormat.EPUB,
        image = 0,
    )

    private fun sampleGrammar() = WorkInfo(
        id = "grammar",
        title = "A Greek Grammar for Colleges",
        epubAsset = "smyth.epub",
        workType = WorkInfo.WorkType.GRAMMAR,
        format = WorkInfo.ContentFormat.EPUB,
        image = 0,
    )

    @Test
    fun loadsBookRecordsRecentlyReadMigratesLegacyAndOpensCompanionLazily() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val primaryPub = FakeOpenedPublication(title = "De Bello Gallico")
            val companionPub = FakeOpenedPublication(title = "The Gallic Wars")
            val repo = FakePublicationRepository(
                publications = mapOf(
                    "asset:books/CaesarBG_la.epub" to primaryPub,
                    "asset:books/CaesarBG_en.epub" to companionPub,
                ),
                anchorIndexes = mapOf(
                    "asset:books/CaesarBG_la.epub" to AnchorIndex(
                        anchorToChapter = mapOf("b2-c1-s1" to "ch002.xhtml"),
                        chapterRootAnchor = mapOf("ch002.xhtml" to "b2"),
                    ),
                    "asset:books/CaesarBG_en.epub" to AnchorIndex(
                        anchorToChapter = mapOf("b2-c1" to "ch002.xhtml", "b2" to "ch002.xhtml"),
                        chapterRootAnchor = mapOf("ch002.xhtml" to "b2"),
                    ),
                ),
            )
            val progressStore = ReadingProgressStore(
                dataStore = InMemoryPreferencesDataStore(),
                legacyReader = { if (it == "CaesarBG") "1,42" else null },
            )
            val recentlyRead = mutableListOf<String>()

            val vm = EpubReaderViewModel(
                workInfo = sampleBook(),
                isTranslation = false,
                repository = repo,
                progressStore = progressStore,
                onRecordRecentlyRead = { recentlyRead.add(it) },
                saveDebounceMs = 0L,
                mainDispatcher = Dispatchers.Unconfined,
                externalScope = scope,
            )

            val state = vm.uiState.value
            assertFalse(state.isLoading)
            assertNull(state.errorMessage)
            assertEquals(listOf("CaesarBG"), recentlyRead)
            assertEquals("ch002.xhtml", state.initialLocation?.chapterFilename)
            assertTrue(state.hasCompanion)
            // Companion must NOT be opened until requested.
            assertEquals(listOf("asset:books/CaesarBG_la.epub"), repo.openedKeys)
            assertNull(state.companionPublication)

            // TOC filtering
            vm.onTocFilterChange("II")
            assertEquals(listOf("Book II"), vm.uiState.value.filteredTocItems.map { it.title })

            // Location persistence
            vm.onLocationChanged(
                ReaderLocation(
                    href = "OEBPS/text/ch002.xhtml",
                    progression = 0.3,
                    totalProgression = 0.5,
                    position = 20,
                    rawJson = """{"href":"OEBPS/text/ch002.xhtml"}""",
                ),
            )
            assertEquals("""{"href":"OEBPS/text/ch002.xhtml"}""", progressStore.loadLocatorJson("CaesarBG", false))

            // Lazy companion open with anchor walk-up (b2-c1-s1 -> b2-c1)
            vm.openOrSyncCompanion(visibleAnchorId = "b2-c1-s1")
            val synced = vm.uiState.value
            assertNotNull(synced.companionPublication)
            assertEquals(
                listOf("asset:books/CaesarBG_la.epub", "asset:books/CaesarBG_en.epub"),
                repo.openedKeys,
            )
            assertEquals("ch002.xhtml", synced.companionInitialTarget?.chapterFilename)
            assertEquals("b2-c1", synced.companionInitialTarget?.anchorId)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun prefersSavedDataStoreLocatorOverLegacyPosition() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = FakePublicationRepository(
                mapOf("asset:books/CaesarBG_la.epub" to FakeOpenedPublication("De Bello Gallico")),
            )
            val dataStore = InMemoryPreferencesDataStore()
            val progressStore = ReadingProgressStore(
                dataStore = dataStore,
                legacyReader = { "2,10" },
            )
            progressStore.saveLocatorJson("CaesarBG", false, """{"href":"OEBPS/text/ch001.xhtml","locations":{"position":5}}""")

            val vm = EpubReaderViewModel(
                workInfo = sampleBook(),
                isTranslation = false,
                repository = repo,
                progressStore = progressStore,
                onRecordRecentlyRead = {},
                saveDebounceMs = 0L,
                mainDispatcher = Dispatchers.Unconfined,
                externalScope = scope,
            )

            assertEquals(
                """{"href":"OEBPS/text/ch001.xhtml","locations":{"position":5}}""",
                vm.uiState.value.initialLocation?.rawJson,
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun grammarSkipsRecentlyReadDisablesCompanionAndJumpsBySection() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val grammarPub = FakeOpenedPublication(
                title = "Smyth",
                sections = mapOf("832" to "text/ch004.xhtml#s832"),
            )
            val repo = FakePublicationRepository(mapOf("asset:smyth.epub" to grammarPub))
            val recentlyRead = mutableListOf<String>()

            val vm = EpubReaderViewModel(
                workInfo = sampleGrammar(),
                isTranslation = false,
                repository = repo,
                progressStore = ReadingProgressStore(InMemoryPreferencesDataStore()),
                onRecordRecentlyRead = { recentlyRead.add(it) },
                saveDebounceMs = 0L,
                mainDispatcher = Dispatchers.Unconfined,
                externalScope = scope,
            )

            assertTrue(recentlyRead.isEmpty())
            assertFalse(vm.uiState.value.hasCompanion)
            assertTrue(vm.uiState.value.hasSectionIndex)

            assertFalse(vm.jumpToSection("99999"))
            assertTrue(vm.uiState.value.sectionJumpNotFound)

            assertTrue(vm.jumpToSection("§ 832"))
            assertFalse(vm.uiState.value.sectionJumpNotFound)
            val jump = vm.uiState.value.pendingJump
            assertNotNull(jump)
            assertEquals("ch004.xhtml", jump?.chapterFilename)
            assertEquals("s832", jump?.anchorId)

            vm.consumePendingJump(jump!!.id)
            assertNull(vm.uiState.value.pendingJump)
        } finally {
            scope.cancel()
        }
    }
}
