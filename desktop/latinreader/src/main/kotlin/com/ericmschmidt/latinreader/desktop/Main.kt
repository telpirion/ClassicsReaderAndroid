package com.ericmschmidt.latinreader.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.ericmschmidt.classicsreader.data.SharedDictionaryRepository
import com.ericmschmidt.classicsreader.data.SharedPreferencesStore
import com.ericmschmidt.classicsreader.desktop.DesktopAppPaths
import com.ericmschmidt.classicsreader.desktop.DesktopCatalogDownloadManager
import com.ericmschmidt.classicsreader.desktop.DesktopDictionaryOpener
import com.ericmschmidt.classicsreader.desktop.DesktopFileNotesRepository
import com.ericmschmidt.classicsreader.desktop.DesktopPublicationRepository
import com.ericmschmidt.classicsreader.desktop.DesktopReadingProgressStore
import com.ericmschmidt.classicsreader.desktop.ui.DesktopAppShell
import com.ericmschmidt.classicsreader.desktop.ui.DesktopDictionaryController
import com.ericmschmidt.classicsreader.ui.SharedThemes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.io.InputStream

private fun openClasspathResource(path: String): InputStream? {
    val clean = path.trimStart('/')
    return Thread.currentThread().contextClassLoader?.getResourceAsStream(clean)
        ?: LatinDesktopCatalog::class.java.classLoader?.getResourceAsStream(clean)
}

private fun readDocOrFallback(path: String, fallback: String): String =
    openClasspathResource(path)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: fallback

fun main() = application {
    val windowState = rememberWindowState(width = 1360.dp, height = 880.dp)
    val appScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    val paths = remember { DesktopAppPaths(LatinDesktopCatalog.APP_ID) }

    val preferencesStore = remember {
        SharedPreferencesStore(paths.createPreferencesDataStore("settings"))
    }
    val progressStore = remember {
        DesktopReadingProgressStore(paths.createPreferencesDataStore("reading_progress"))
    }
    val notesRepository = remember {
        DesktopFileNotesRepository(paths.notesFile)
    }
    val publicationRepository = remember {
        DesktopPublicationRepository(
            cacheDir = File(paths.rootDir, "epub_cache"),
            openBundledAsset = ::openClasspathResource,
        )
    }
    val dictionaryRepository = remember {
        val dataSource = DesktopDictionaryOpener.createDataSource(
            paths = paths,
            assetName = LatinDesktopCatalog.DICTIONARY_ASSET,
            isGreek = false,
            assetStamp = LatinDesktopCatalog.DICTIONARY_STAMP,
            openAssetStream = {
                openClasspathResource(LatinDesktopCatalog.DICTIONARY_ASSET)
                    ?: error("Missing bundled dictionary ${LatinDesktopCatalog.DICTIONARY_ASSET}")
            },
        )
        SharedDictionaryRepository(
            dataSource = dataSource,
            dataStore = paths.createPreferencesDataStore("dictionary"),
            isGreek = false,
        )
    }
    val dictionaryController = remember {
        DesktopDictionaryController(repository = dictionaryRepository, scope = appScope)
    }
    val catalogManager = remember {
        DesktopCatalogDownloadManager(
            paths = paths,
            baseWorks = LatinDesktopCatalog.baseWorks,
            readBundledCatalogJson = {
                openClasspathResource(LatinDesktopCatalog.CATALOG_ASSET)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
            },
            remoteCatalogUrl = LatinDesktopCatalog.REMOTE_CATALOG_URL,
            scope = appScope,
        )
    }

    val aboutMarkdown = remember {
        readDocOrFallback("docs/info.md", "# Latin Reader\n\nClassical Latin texts with integrated Lewis dictionary and Allen & Greenough grammar.")
    }
    val helpMarkdown = remember {
        readDocOrFallback("docs/help.md", "# Help\n\nClick any Latin word in the reader to look it up in the dictionary.")
    }

    DisposableEffect(Unit) {
        onDispose {
            catalogManager.close()
            dictionaryRepository.close()
            appScope.cancel()
        }
    }

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = LatinDesktopCatalog.APP_TITLE,
    ) {
        DesktopAppShell(
            appTitle = LatinDesktopCatalog.APP_TITLE,
            lightColorScheme = SharedThemes.LatinLight,
            darkColorScheme = SharedThemes.LatinDark,
            grammarWork = LatinDesktopCatalog.grammarWork,
            aboutMarkdown = aboutMarkdown,
            helpMarkdown = helpMarkdown,
            preferencesStore = preferencesStore,
            catalogManager = catalogManager,
            publicationRepository = publicationRepository,
            progressStore = progressStore,
            notesRepository = notesRepository,
            dictionaryController = dictionaryController,
            openResource = ::openClasspathResource,
        )
    }
}
