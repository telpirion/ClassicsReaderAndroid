package com.ericmschmidt.classicsreader.desktop

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import okio.Path.Companion.toPath
import java.io.File

/**
 * OS-appropriate persistent storage root for Desktop builds.
 *
 * - Windows: `%LOCALAPPDATA%\ClassicsReader\<appId>` (automatically isolated inside MSIX LocalCache)
 * - macOS: `~/Library/Application Support/ClassicsReader/<appId>`
 * - Linux: `$XDG_DATA_HOME/ClassicsReader/<appId>` or `~/.local/share/ClassicsReader/<appId>`
 */
class DesktopAppPaths(
    val appId: String,
    val rootDir: File = resolveDefaultRoot(appId),
) {
    val dataStoreDir: File get() = File(rootDir, "datastore").apply { mkdirs() }
    val dictionaryDir: File get() = File(rootDir, "dictionary").apply { mkdirs() }
    val booksDir: File get() = File(rootDir, "books").apply { mkdirs() }
    val notesFile: File get() = File(rootDir, "notes.json")

    fun createPreferencesDataStore(name: String): DataStore<Preferences> {
        val file = File(dataStoreDir, "$name.preferences_pb")
        return PreferenceDataStoreFactory.createWithPath(
            produceFile = { file.absolutePath.toPath() },
        )
    }

    companion object {
        fun resolveDefaultRoot(appId: String): File {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            val userHome = System.getProperty("user.home").orEmpty().ifBlank { "." }
            val base = when {
                os.contains("win") -> {
                    val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                    if (localAppData != null) File(localAppData) else File(userHome, "AppData/Local")
                }
                os.contains("mac") -> File(userHome, "Library/Application Support")
                else -> {
                    val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                    if (xdg != null) File(xdg) else File(userHome, ".local/share")
                }
            }
            return File(File(base, "ClassicsReader"), appId).apply { mkdirs() }
        }
    }
}
