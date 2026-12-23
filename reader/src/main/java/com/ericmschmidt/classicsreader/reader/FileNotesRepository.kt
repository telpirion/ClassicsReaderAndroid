package com.ericmschmidt.classicsreader.reader

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Atomic JSON-file-backed [NotesRepository] stored in `filesDir/notes/notes.json`.
 *
 * Shared as an application-scoped singleton so notes added while reading appear immediately in the
 * Reference → Notes tab and vice versa.
 */
class FileNotesRepository(
    private val notesFile: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) : NotesRepository {

    private val mutex = Mutex()
    private val _notes = MutableStateFlow<List<ReaderNote>>(emptyList())
    override val notes: StateFlow<List<ReaderNote>> = _notes.asStateFlow()

    @Volatile
    private var loadedFromDisk = false

    init {
        scope.launch {
            ensureLoaded()
        }
    }

    private suspend fun ensureLoaded() {
        if (loadedFromDisk) return
        mutex.withLock {
            if (loadedFromDisk) return
            val existing = withContext(ioDispatcher) {
                if (!notesFile.exists()) {
                    emptyList()
                } else {
                    runCatching { ReaderNotesCodec.decode(notesFile.readText(Charsets.UTF_8)) }
                        .getOrDefault(emptyList())
                }
            }
            _notes.value = existing
            loadedFromDisk = true
        }
    }

    override suspend fun saveNote(note: ReaderNote) {
        ensureLoaded()
        mutex.withLock {
            val current = _notes.value
            val updated = NotesFilter.sortNewestFirst(
                current.filterNot { it.id == note.id } + note,
            )
            persistLocked(updated)
            _notes.value = updated
        }
    }

    override suspend fun deleteNote(noteId: String) {
        ensureLoaded()
        mutex.withLock {
            val current = _notes.value
            val updated = current.filterNot { it.id == noteId }
            if (updated.size == current.size) return
            persistLocked(updated)
            _notes.value = updated
        }
    }

    private suspend fun persistLocked(list: List<ReaderNote>) = withContext(ioDispatcher) {
        val parent = notesFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmp = File(notesFile.parentFile, "${notesFile.name}.tmp")
        val encoded = ReaderNotesCodec.encode(list).toByteArray(Charsets.UTF_8)
        FileOutputStream(tmp).use { out ->
            out.write(encoded)
            out.fd.sync()
        }
        if (notesFile.exists() && !notesFile.delete()) {
            tmp.delete()
            throw IllegalStateException("Could not replace notes file ${notesFile.name}")
        }
        if (!tmp.renameTo(notesFile)) {
            tmp.delete()
            throw IllegalStateException("Could not commit notes file ${notesFile.name}")
        }
    }

    companion object {
        private const val NOTES_DIR = "notes"
        private const val NOTES_FILE = "notes.json"

        @Volatile
        private var instance: FileNotesRepository? = null

        fun getInstance(context: Context): FileNotesRepository {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: FileNotesRepository(
                    notesFile = File(File(context.applicationContext.filesDir, NOTES_DIR), NOTES_FILE),
                ).also { instance = it }
            }
        }
    }
}
