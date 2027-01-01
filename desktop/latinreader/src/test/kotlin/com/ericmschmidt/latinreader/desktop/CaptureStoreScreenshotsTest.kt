package com.ericmschmidt.latinreader.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.ericmschmidt.classicsreader.data.SharedDictionaryRepository
import com.ericmschmidt.classicsreader.data.SharedPreferencesStore
import com.ericmschmidt.classicsreader.desktop.DesktopAppPaths
import com.ericmschmidt.classicsreader.desktop.DesktopCatalogDownloadManager
import com.ericmschmidt.classicsreader.desktop.DesktopDictionaryOpener
import com.ericmschmidt.classicsreader.desktop.DesktopFileNotesRepository
import com.ericmschmidt.classicsreader.desktop.DesktopPublicationRepository
import com.ericmschmidt.classicsreader.desktop.DesktopReadingProgressStore
import com.ericmschmidt.classicsreader.desktop.ui.DesktopAppShell
import com.ericmschmidt.classicsreader.desktop.ui.DesktopDestination
import com.ericmschmidt.classicsreader.desktop.ui.DesktopDictionaryController
import com.ericmschmidt.classicsreader.desktop.ui.DesktopReferenceTab
import com.ericmschmidt.classicsreader.reader.WorkspacePanel
import com.ericmschmidt.classicsreader.ui.SharedThemes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import kotlin.test.Test

/**
 * Headless 1920x1080 Microsoft Store screenshot generator.
 * Run with: `./gradlew :desktop:latinreader:test -DcaptureStoreScreenshots=true`
 */
class CaptureStoreScreenshotsTest {

    private fun openRes(path: String): InputStream? =
        LatinDesktopCatalog::class.java.classLoader.getResourceAsStream(path.trimStart('/'))

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).canonicalFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle").exists()) return dir
            dir = dir.parentFile
        }
        error("Repo root not found")
    }

    @Test
    fun captureFiveWindowsStoreScreenshots() {
        if (!System.getProperty("captureStoreScreenshots", "false").equals("true", ignoreCase = true)) {
            return
        }

        val outDir = File(repoRoot(), "store-assets/latinreader-windows/screenshots").apply { mkdirs() }
        val tmpRoot = Files.createTempDirectory("latin-desktop-shots").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val paths = DesktopAppPaths("latin-shots", tmpRoot)
        val preferencesStore = SharedPreferencesStore(paths.createPreferencesDataStore("settings"))
        val progressStore = DesktopReadingProgressStore(paths.createPreferencesDataStore("reading_progress"))
        val notesRepository = DesktopFileNotesRepository(paths.notesFile)
        val publicationRepository = DesktopPublicationRepository(
            cacheDir = File(paths.rootDir, "epub_cache"),
            openBundledAsset = ::openRes,
        )
        val dictionaryRepository = SharedDictionaryRepository(
            dataSource = DesktopDictionaryOpener.createDataSource(
                paths = paths,
                assetName = LatinDesktopCatalog.DICTIONARY_ASSET,
                isGreek = false,
                assetStamp = LatinDesktopCatalog.DICTIONARY_STAMP,
                openAssetStream = { openRes(LatinDesktopCatalog.DICTIONARY_ASSET)!! },
            ),
            dataStore = paths.createPreferencesDataStore("dictionary"),
            isGreek = false,
        )
        val dictionaryController = DesktopDictionaryController(dictionaryRepository, scope)
        val catalogManager = DesktopCatalogDownloadManager(
            paths = paths,
            baseWorks = LatinDesktopCatalog.baseWorks,
            readBundledCatalogJson = { openRes(LatinDesktopCatalog.CATALOG_ASSET)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } },
            remoteCatalogUrl = null,
            scope = scope,
            autoRefreshOnInit = false,
        )

        val aboutMd = openRes("docs/info.md")?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val helpMd = openRes("docs/help.md")?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

        try {
            // Wait for dictionary SQLite extraction & baseline catalog load.
            runBlocking {
                repeat(40) {
                    if (!dictionaryController.state.value.isLoading && catalogManager.works.value.size >= 11) return@repeat
                    Thread.sleep(100)
                }
            }

            fun renderShot(
                filename: String,
                darkTheme: Boolean = false,
                destination: DesktopDestination = DesktopDestination.Library,
                referenceTab: DesktopReferenceTab = DesktopReferenceTab.Dictionary,
                showingReader: Boolean = false,
                activeWorkId: String? = null,
                panels: Set<WorkspacePanel> = setOf(WorkspacePanel.SOURCE),
                chapterIndex: Int = 0,
                showDictToc: Boolean = false,
                dictQuery: String? = null,
            ) {
                if (dictQuery != null) {
                    dictionaryController.search(dictQuery)
                    Thread.sleep(350)
                } else {
                    dictionaryController.clearSearch()
                }
                val scene = ImageComposeScene(
                    width = 1920,
                    height = 1080,
                    density = Density(1.35f),
                ) {
                    DesktopAppShell(
                        appTitle = LatinDesktopCatalog.APP_TITLE,
                        lightColorScheme = SharedThemes.LatinLight,
                        darkColorScheme = SharedThemes.LatinDark,
                        grammarWork = LatinDesktopCatalog.grammarWork,
                        aboutMarkdown = aboutMd,
                        helpMarkdown = helpMd,
                        preferencesStore = preferencesStore,
                        catalogManager = catalogManager,
                        publicationRepository = publicationRepository,
                        progressStore = progressStore,
                        notesRepository = notesRepository,
                        dictionaryController = dictionaryController,
                        openResource = ::openRes,
                        initialDarkTheme = darkTheme,
                        initialDestination = destination,
                        initialReferenceTab = referenceTab,
                        initialShowingReader = showingReader,
                        initialActiveWorkId = activeWorkId,
                        initialReaderPanels = panels,
                        initialChapterIndex = chapterIndex,
                        initialShowDictionaryToc = showDictToc,
                    )
                }
                try {
                    // Pump frames so LaunchedEffects (EPUB chapter load, companion sync, animations) settle completely.
                    var ts = 0L
                    repeat(15) {
                        scene.render(ts)
                        Thread.sleep(120)
                        ts += 16_000_000L
                    }
                    val image = scene.render(ts)
                    val pngBytes = image.encodeToData(EncodedImageFormat.PNG)?.bytes
                        ?: error("Failed to encode PNG for $filename")
                    File(outDir, filename).writeBytes(pngBytes)
                } finally {
                    scene.close()
                }
            }

            // 1. Library (On this device + Available to download + Details pane)
            renderShot(
                filename = "01_library.png",
                destination = DesktopDestination.Library,
            )

            // 2. Multi-panel Reader Workspace: Caesar De Bello Gallico + Synced Translation + Docked Lewis Dictionary
            renderShot(
                filename = "02_reader_multipanel.png",
                showingReader = true,
                activeWorkId = "CaesarBG",
                panels = setOf(WorkspacePanel.SOURCE, WorkspacePanel.TRANSLATION, WorkspacePanel.DICTIONARY),
                dictQuery = "divido",
            )

            // 3. Full Lewis Dictionary with search results, homonyms & A-Z index
            renderShot(
                filename = "03_dictionary.png",
                destination = DesktopDestination.Reference,
                referenceTab = DesktopReferenceTab.Dictionary,
                showDictToc = true,
                dictQuery = "amo",
            )

            // 4. Allen & Greenough's New Latin Grammar with § jump bar & paradigm table (chapter 10 = First Declension)
            renderShot(
                filename = "04_grammar.png",
                destination = DesktopDestination.Reference,
                referenceTab = DesktopReferenceTab.Grammar,
                chapterIndex = 6,
            )

            // 5. Dark Mode Multi-panel Reader: Vergil's Aeneid + Synced English Translation + TOC
            renderShot(
                filename = "05_dark_mode.png",
                darkTheme = true,
                showingReader = true,
                activeWorkId = "VirgA",
                panels = setOf(WorkspacePanel.TOC, WorkspacePanel.SOURCE, WorkspacePanel.TRANSLATION),
            )
        } finally {
            catalogManager.close()
            dictionaryRepository.close()
            scope.cancel()
            tmpRoot.deleteRecursively()
        }
    }
}
