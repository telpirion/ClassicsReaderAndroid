package com.ericmschmidt.classicsreader.reader

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReaderNotesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun codec_roundTripsNotesAndSortsNewestFirst() {
        val older = ReaderNote(
            id = "n1",
            workId = "CaesarBG",
            workTitle = "De Bello Gallico",
            isTranslation = false,
            locationLabel = "Page 1 of 120 · 0%",
            position = 1,
            chapterFilename = "ch001.xhtml",
            anchorId = "b1-c1-s1",
            progression = 0.05,
            totalProgression = 0.0,
            excerpt = "Gallia est omnis divisa in partes tres",
            body = "Opening sentence",
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
        )
        val newer = ReaderNote(
            id = "n2",
            workId = "",
            workTitle = "General notes",
            isTranslation = false,
            body = "Review ablative absolute",
            createdAtEpochMs = 2_000L,
            updatedAtEpochMs = 3_000L,
        )

        val encoded = ReaderNotesCodec.encode(listOf(older, newer))
        val decoded = ReaderNotesCodec.decode(encoded)

        assertEquals(listOf(newer, older), decoded)
        assertTrue(ReaderNotesCodec.decode("not valid json").isEmpty())
    }

    @Test
    fun filter_filtersByWorkAndSearchQuery() {
        val n1 = ReaderNote(
            id = "1",
            workId = "CaesarBG",
            workTitle = "De Bello Gallico",
            excerpt = "Gallia est omnis",
            body = "Note on Caesar",
            createdAtEpochMs = 10L,
            updatedAtEpochMs = 10L,
        )
        val n2 = ReaderNote(
            id = "2",
            workId = "VirgA",
            workTitle = "Aeneid",
            excerpt = "Arma virumque cano",
            body = "Opening hexameter",
            createdAtEpochMs = 20L,
            updatedAtEpochMs = 20L,
        )
        val all = listOf(n2, n1)

        assertEquals(listOf(n1), NotesFilter.forWork(all, "CaesarBG"))
        assertEquals(listOf(n2), NotesFilter.search(all, "hexameter"))
        assertEquals(listOf(n1), NotesFilter.search(all, "GALLIA"))
        assertEquals(all, NotesFilter.search(all, "   "))
    }

    @Test
    fun filter_forPageMatchesExactPageEditionAndFallback() {
        val page4Source = ReaderNote(
            id = "p4s",
            workId = "CaesarBG",
            workTitle = "De Bello Gallico",
            isTranslation = false,
            position = 4,
            chapterFilename = "ch001.xhtml",
            body = "Latin note on page 4",
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L,
        )
        val page4Translation = page4Source.copy(
            id = "p4t",
            isTranslation = true,
            body = "English note on page 4",
        )
        val page5Source = page4Source.copy(
            id = "p5s",
            position = 5,
            body = "Latin note on page 5",
        )
        val legacyAnchorNote = ReaderNote(
            id = "legacy",
            workId = "CaesarBG",
            workTitle = "De Bello Gallico",
            isTranslation = false,
            position = null,
            chapterFilename = "ch002.xhtml",
            anchorId = "b2-c1",
            body = "Legacy anchor note",
            createdAtEpochMs = 2L,
            updatedAtEpochMs = 2L,
        )
        val all = listOf(page4Source, page4Translation, page5Source, legacyAnchorNote)

        val locPage4 = ReaderLocation(href = "OEBPS/text/ch001.xhtml", position = 4)
        assertEquals(
            listOf(page4Source),
            NotesFilter.forPage(all, workId = "CaesarBG", isTranslation = false, currentLocation = locPage4),
        )
        assertEquals(
            listOf(page4Translation),
            NotesFilter.forPage(all, workId = "CaesarBG", isTranslation = true, currentLocation = locPage4),
        )

        val locLegacy = ReaderLocation(href = "OEBPS/text/ch002.xhtml", position = 12, fragment = "b2-c1")
        assertEquals(
            listOf(legacyAnchorNote),
            NotesFilter.forPage(all, workId = "CaesarBG", isTranslation = false, currentLocation = locLegacy),
        )
    }

    @Test
    fun fileRepositoryAndViewModel_persistEditAndDeleteNotes() = runBlocking {
        val file = File(tempFolder.root, "notes/notes.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = FileNotesRepository(file, ioDispatcher = Dispatchers.Unconfined, scope = scope)
            var now = 100L
            var seq = 0
            val vm = NotesViewModel(
                repository = repo,
                clockMs = { now },
                idGenerator = { "id-${++seq}" },
                dispatcher = Dispatchers.Unconfined,
                externalScope = scope,
            )

            vm.saveNote(
                workId = "HomerI",
                workTitle = "Iliad",
                locationLabel = "Page 2 of 200 · 1%",
                chapterFilename = "ch001.xhtml",
                anchorId = "b1-l1",
                progression = 0.01,
                excerpt = "μῆνιν ἄειδε θεὰ",
                body = "First line",
            )
            assertEquals(1, vm.notes.value.size)
            val created = vm.notes.value.first()
            assertEquals("id-1", created.id)
            assertEquals("First line", created.body)

            now = 500L
            vm.saveNote(
                existingNote = created,
                workId = created.workId,
                workTitle = created.workTitle,
                excerpt = created.excerpt,
                body = "First line — wrath of Achilles",
            )
            assertEquals(1, vm.notes.value.size)
            assertEquals("First line — wrath of Achilles", vm.notes.value.first().body)
            assertEquals(500L, vm.notes.value.first().updatedAtEpochMs)

            // Re-open repository from disk to verify atomic persistence.
            val reloadedRepo = FileNotesRepository(file, ioDispatcher = Dispatchers.Unconfined, scope = scope)
            assertEquals("First line — wrath of Achilles", reloadedRepo.notes.value.single().body)

            vm.deleteNote(created.id)
            assertTrue(vm.notes.value.isEmpty())
            val reloadedAfterDelete = FileNotesRepository(file, ioDispatcher = Dispatchers.Unconfined, scope = scope)
            assertTrue(reloadedAfterDelete.notes.value.isEmpty())
        } finally {
            scope.cancel()
        }
    }
}
