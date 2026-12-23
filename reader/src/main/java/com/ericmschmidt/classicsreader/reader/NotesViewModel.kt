package com.ericmschmidt.classicsreader.reader

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/** ViewModel coordinating creation, editing, and deletion of [ReaderNote] items across the app. */
class NotesViewModel(
    private val repository: NotesRepository,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val externalScope: CoroutineScope? = null,
) : ViewModel() {

    private val scope: CoroutineScope get() = externalScope ?: viewModelScope

    val notes: StateFlow<List<ReaderNote>> = repository.notes

    fun saveNote(
        existingNote: ReaderNote? = null,
        workId: String,
        workTitle: String,
        isTranslation: Boolean = false,
        locationLabel: String = "",
        position: Int? = null,
        chapterFilename: String? = null,
        anchorId: String? = null,
        progression: Double? = null,
        totalProgression: Double? = null,
        excerpt: String = "",
        body: String,
    ) {
        val trimmedBody = body.trim()
        if (trimmedBody.isEmpty()) return
        val now = clockMs()
        val note = if (existingNote != null) {
            existingNote.copy(
                excerpt = excerpt.trim(),
                body = trimmedBody,
                updatedAtEpochMs = now,
            )
        } else {
            ReaderNote(
                id = idGenerator(),
                workId = workId,
                workTitle = workTitle,
                isTranslation = isTranslation,
                locationLabel = locationLabel,
                position = position,
                chapterFilename = chapterFilename?.ifBlank { null },
                anchorId = anchorId?.ifBlank { null },
                progression = progression,
                totalProgression = totalProgression,
                excerpt = excerpt.trim(),
                body = trimmedBody,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            )
        }
        scope.launch(dispatcher) {
            repository.saveNote(note)
        }
    }

    fun deleteNote(noteId: String) {
        scope.launch(dispatcher) {
            repository.deleteNote(noteId)
        }
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    NotesViewModel(FileNotesRepository.getInstance(application)) as T
            }
    }
}
