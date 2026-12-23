package com.ericmschmidt.classicsreader.reader

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.math.abs

/**
 * Engine- and platform-agnostic user study note (KMP-ready for Phase 9).
 *
 * A note may be anchored to a passage in a work ([workId] non-blank, with optional
 * [chapterFilename], [anchorId], [progression], and quoted [excerpt]) or stored as a general study
 * note ([workId] blank).
 */
data class ReaderNote(
    val id: String,
    val workId: String,
    val workTitle: String,
    val isTranslation: Boolean = false,
    val locationLabel: String = "",
    val position: Int? = null,
    val chapterFilename: String? = null,
    val anchorId: String? = null,
    val progression: Double? = null,
    val totalProgression: Double? = null,
    val excerpt: String = "",
    val body: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    val hasLocationTarget: Boolean
        get() = position != null || !chapterFilename.isNullOrBlank() || progression != null || totalProgression != null
}

/** Reactive persistence contract for user notes. */
interface NotesRepository {
    val notes: StateFlow<List<ReaderNote>>
    suspend fun saveNote(note: ReaderNote)
    suspend fun deleteNote(noteId: String)
}

/** Pure query helpers for filtering and sorting notes. */
object NotesFilter {
    private const val PROGRESSION_MATCH_TOLERANCE = 0.02

    fun forWork(notes: List<ReaderNote>, workId: String): List<ReaderNote> =
        notes.filter { it.workId == workId }

    fun forPage(
        notes: List<ReaderNote>,
        workId: String,
        isTranslation: Boolean,
        currentLocation: ReaderLocation?,
    ): List<ReaderNote> {
        if (workId.isBlank() || currentLocation == null) return emptyList()
        val currentPosition = currentLocation.position
        val currentChapter = currentLocation.chapterFilename
        val currentAnchor = currentLocation.fragment
        val currentProgression = currentLocation.progression

        return notes.filter { note ->
            if (note.workId != workId || note.isTranslation != isTranslation) return@filter false
            val notePosition = note.position
            when {
                notePosition != null && currentPosition != null -> notePosition == currentPosition
                !note.chapterFilename.isNullOrBlank() && note.chapterFilename == currentChapter -> {
                    when {
                        !note.anchorId.isNullOrBlank() && !currentAnchor.isNullOrBlank() ->
                            note.anchorId == currentAnchor
                        note.progression != null && currentProgression != null ->
                            abs(note.progression - currentProgression) <= PROGRESSION_MATCH_TOLERANCE
                        else -> false
                    }
                }
                else -> false
            }
        }
    }

    fun search(notes: List<ReaderNote>, query: String): List<ReaderNote> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return notes
        return notes.filter { note ->
            note.body.lowercase().contains(needle) ||
                note.excerpt.lowercase().contains(needle) ||
                note.workTitle.lowercase().contains(needle) ||
                note.locationLabel.lowercase().contains(needle)
        }
    }

    fun sortNewestFirst(notes: List<ReaderNote>): List<ReaderNote> =
        notes.sortedWith(compareByDescending<ReaderNote> { it.updatedAtEpochMs }.thenByDescending { it.createdAtEpochMs })
}

/**
 * Reflection-free, R8-safe JSON codec for [ReaderNote] lists.
 *
 * Avoids requiring the Kotlin serialization compiler plugin in `:reader` (which `:views` depends on).
 */
object ReaderNotesCodec {
    private const val FORMAT_VERSION = 1
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(notes: List<ReaderNote>): String {
        val root = buildJsonObject {
            put("version", FORMAT_VERSION)
            put(
                "notes",
                buildJsonArray {
                    for (note in notes) {
                        add(
                            buildJsonObject {
                                put("id", note.id)
                                put("workId", note.workId)
                                put("workTitle", note.workTitle)
                                put("isTranslation", note.isTranslation)
                                put("locationLabel", note.locationLabel)
                                note.position?.let { put("position", it) }
                                note.chapterFilename?.let { put("chapterFilename", it) }
                                note.anchorId?.let { put("anchorId", it) }
                                note.progression?.let { put("progression", it) }
                                note.totalProgression?.let { put("totalProgression", it) }
                                put("excerpt", note.excerpt)
                                put("body", note.body)
                                put("createdAtEpochMs", note.createdAtEpochMs)
                                put("updatedAtEpochMs", note.updatedAtEpochMs)
                            },
                        )
                    }
                },
            )
        }
        return root.toString()
    }

    fun decode(raw: String): List<ReaderNote> {
        if (raw.isBlank()) return emptyList()
        val element = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        val array = when (element) {
            is JsonObject -> element["notes"] as? JsonArray
            is JsonArray -> element
            else -> null
        } ?: return emptyList()

        val out = ArrayList<ReaderNote>(array.size)
        for (item in array) {
            val obj = item as? JsonObject ?: continue
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
            val body = obj["body"]?.jsonPrimitive?.contentOrNull ?: continue
            val created = obj["createdAtEpochMs"]?.jsonPrimitive?.longOrNull ?: 0L
            val updated = obj["updatedAtEpochMs"]?.jsonPrimitive?.longOrNull ?: created
            out.add(
                ReaderNote(
                    id = id,
                    workId = obj["workId"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    workTitle = obj["workTitle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    isTranslation = obj["isTranslation"]?.jsonPrimitive?.booleanOrNull ?: false,
                    locationLabel = obj["locationLabel"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    position = obj["position"]?.jsonPrimitive?.intOrNull,
                    chapterFilename = obj["chapterFilename"]?.jsonPrimitive?.contentOrNull?.ifBlank { null },
                    anchorId = obj["anchorId"]?.jsonPrimitive?.contentOrNull?.ifBlank { null },
                    progression = obj["progression"]?.jsonPrimitive?.doubleOrNull,
                    totalProgression = obj["totalProgression"]?.jsonPrimitive?.doubleOrNull,
                    excerpt = obj["excerpt"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    body = body,
                    createdAtEpochMs = created,
                    updatedAtEpochMs = updated,
                ),
            )
        }
        return NotesFilter.sortNewestFirst(out)
    }
}
