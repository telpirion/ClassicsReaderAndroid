package com.ericmschmidt.classicsreader.desktop

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ericmschmidt.classicsreader.reader.NotesFilter
import com.ericmschmidt.classicsreader.reader.NotesRepository
import com.ericmschmidt.classicsreader.reader.ReaderNote
import com.ericmschmidt.classicsreader.reader.ReaderNotesCodec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Persists per-work reading locators in Desktop DataStore (`reading_progress.preferences_pb`). */
class DesktopReadingProgressStore(
    private val dataStore: DataStore<Preferences>,
) {
    private fun keyFor(workId: String, isTranslation: Boolean): Preferences.Key<String> =
        stringPreferencesKey("${workId}_${if (isTranslation) "en" else "src"}")

    suspend fun loadLocatorJson(workId: String, isTranslation: Boolean): String? {
        if (workId.isBlank()) return null
        val prefs = dataStore.data.first()
        return prefs[keyFor(workId, isTranslation)]
    }

    suspend fun saveLocatorJson(workId: String, isTranslation: Boolean, rawJson: String) {
        if (workId.isBlank() || rawJson.isBlank()) return
        dataStore.edit { prefs ->
            prefs[keyFor(workId, isTranslation)] = rawJson
        }
    }
}

/** Atomic JSON-file-backed [NotesRepository] for Desktop builds using [ReaderNotesCodec]. */
class DesktopFileNotesRepository(
    private val notesFile: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : NotesRepository {

    private val mutex = Mutex()
    private val _notes = MutableStateFlow(loadSync())
    override val notes: StateFlow<List<ReaderNote>> = _notes.asStateFlow()

    override suspend fun saveNote(note: ReaderNote) {
        mutex.withLock {
            val updated = NotesFilter.sortNewestFirst(
                _notes.value.filterNot { it.id == note.id } + note,
            )
            persist(updated)
            _notes.value = updated
        }
    }

    override suspend fun deleteNote(noteId: String) {
        mutex.withLock {
            val updated = _notes.value.filterNot { it.id == noteId }
            persist(updated)
            _notes.value = updated
        }
    }

    private fun loadSync(): List<ReaderNote> {
        if (!notesFile.exists()) return emptyList()
        return runCatching { ReaderNotesCodec.decode(notesFile.readText(Charsets.UTF_8)) }
            .getOrDefault(emptyList())
    }

    private suspend fun persist(items: List<ReaderNote>) = withContext(ioDispatcher) {
        notesFile.parentFile?.mkdirs()
        val tmp = File(notesFile.parentFile, "${notesFile.name}.tmp")
        tmp.writeText(ReaderNotesCodec.encode(items), Charsets.UTF_8)
        if (notesFile.exists()) notesFile.delete()
        if (!tmp.renameTo(notesFile)) {
            notesFile.writeText(ReaderNotesCodec.encode(items), Charsets.UTF_8)
            tmp.delete()
        }
    }
}
