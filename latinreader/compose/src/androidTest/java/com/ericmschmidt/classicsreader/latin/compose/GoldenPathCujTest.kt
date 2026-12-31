package com.ericmschmidt.classicsreader.latin.compose

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.telpirion.compose.MainActivity
import com.telpirion.compose.ui.components.DETAILS_DOWNLOAD_BUTTON_TAG
import com.telpirion.compose.ui.components.DETAILS_READ_BUTTON_TAG
import com.telpirion.compose.ui.components.LIBRARY_WORK_LIST_TAG
import com.telpirion.compose.ui.components.NOTE_EDITOR_BODY_TAG
import com.telpirion.compose.ui.components.NOTE_EDITOR_SAVE_TAG
import com.telpirion.compose.ui.components.READER_WAVY_SLIDER_TAG
import com.telpirion.compose.ui.components.SUPPORTING_PANE_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_BROWSE_LIST_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_ENTRY_CONTENT_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_HEADWORD_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_TOC_BUTTON_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_TOC_LIST_TAG
import com.telpirion.compose.ui.screens.GRAMMAR_SECTION_FIELD_TAG
import com.telpirion.compose.ui.screens.GRAMMAR_SECTION_GO_TAG
import com.telpirion.compose.ui.screens.READER_LOADING_DONUT_TAG
import com.telpirion.compose.ui.screens.READER_NOTES_ADD_BUTTON_TAG
import com.telpirion.compose.ui.screens.READER_PAGE_NOTE_INDICATOR_TAG
import com.telpirion.compose.ui.screens.READER_POSITION_TAG
import com.telpirion.compose.ui.screens.READING_SCREEN_TAG
import com.telpirion.compose.ui.screens.SETTING_WAVY_SLIDER_TAG
import com.telpirion.compose.ui.screens.VOCAB_CONTENT_TAG
import com.telpirion.compose.ui.screens.VOCAB_HEADWORD_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** End-to-end golden-path CUJ tests for the Latin Reader Compose app. */
class GoldenPathCujTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    private fun readNodeText(tag: String): String =
        composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.Text)
            ?.joinToString("") { it.text }
            .orEmpty()

    @Test
    fun cuj_dictionarySearch_exactMacronInsensitive() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        searchBox.performTextInput("facio")
        searchBox.performImeAction()

        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "faciō"
        }
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG)
            .assertIsDisplayed()
            .assertTextContains("make", substring = true, ignoreCase = true)
    }

    @Test
    fun cuj_dictionaryPersistsAcrossActivityRecreation() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        searchBox.performTextInput("facio")
        searchBox.performImeAction()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "faciō"
        }

        // Simulates orientation / foldable mode-change Activity recreation with saved instance state.
        composeTestRule.activityRule.scenario.recreate()

        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "faciō"
        }
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG)
            .assertIsDisplayed()
            .assertTextContains("make", substring = true, ignoreCase = true)
        composeTestRule.onNodeWithTag("SearchField")
            .assertTextContains("facio", substring = true)
    }

    @Test
    fun cuj_dictionaryPartialStemSearch() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        searchBox.performTextInput("ab-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNode(hasText("at least 3 letters", substring = true)).isDisplayed()
        }

        searchBox.performTextClearance()
        searchBox.performTextInput("fac-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNode(hasText("matches for", substring = true)).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_BROWSE_LIST_TAG)
            .performScrollToNode(hasText("facile"))
        composeTestRule.onAllNodesWithText("facile").onFirst().performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).assertTextEquals("facile")
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG)
            .assertIsDisplayed()
            .assertTextContains("easily", substring = true, ignoreCase = true)
    }

    @Test
    fun cuj_dictionaryBrowseTocJumpAndPageTurning() {
        composeTestRule.onAllNodesWithText("Reference").onFirst().performClick()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_BROWSE_LIST_TAG).isDisplayed()
        }

        // Open 3-letter TOC, collapse 'A', expand 'F', jump to 'fac'.
        composeTestRule.onNodeWithTag(DICTIONARY_TOC_BUTTON_TAG).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_TOC_LIST_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_TOC_LIST_TAG).performScrollToNode(hasText("A"))
        composeTestRule.onNodeWithText("A").performClick()
        composeTestRule.onNodeWithTag(DICTIONARY_TOC_LIST_TAG).performScrollToNode(hasText("F"))
        composeTestRule.onNodeWithText("F").performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("fac (", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithText("fac (", substring = true).onFirst().performClick()

        composeTestRule.waitUntil(10_000) {
            composeTestRule.onAllNodesWithText("facessō").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithText("facessō").onFirst().performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "facessō"
        }

        // Turn page forward and back.
        composeTestRule.onNodeWithContentDescription("Next page").performClick()
        composeTestRule.waitUntil(5_000) {
            readNodeText(DICTIONARY_HEADWORD_TAG) == "facētē"
        }
        composeTestRule.onNodeWithContentDescription("Previous page").performClick()
        composeTestRule.waitUntil(5_000) {
            readNodeText(DICTIONARY_HEADWORD_TAG) == "facessō"
        }
    }

    @Test
    fun cuj_readingBookPageTurnAndTranslationPane() {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNode(hasText("De Bello Gallico", substring = true)).isDisplayed()
        }
        composeTestRule.onAllNodesWithText("De Bello Gallico", substring = true).onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithText("Read").isDisplayed()
        }
        composeTestRule.onNodeWithText("Read").performClick()

        composeTestRule.waitUntil(20_000) {
            composeTestRule.onNodeWithTag(READING_SCREEN_TAG).isDisplayed() &&
                composeTestRule.onAllNodesWithText("Page ", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        val firstPosition = readNodeText(READER_POSITION_TAG)
        assertTrue("Expected initial page label, got: $firstPosition", firstPosition.startsWith("Page "))
        composeTestRule.onNodeWithTag(READER_WAVY_SLIDER_TAG).assertIsDisplayed()

        // Toggle to arrow controls in Settings and verify page turn works.
        composeTestRule.onAllNodesWithText("Settings").onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(SETTING_WAVY_SLIDER_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(SETTING_WAVY_SLIDER_TAG).performClick()

        composeTestRule.onAllNodesWithText("Recent").onFirst().performClick()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithContentDescription("Next page").isDisplayed()
        }
        composeTestRule.onNodeWithContentDescription("Next page").performClick()
        composeTestRule.waitUntil(15_000) {
            val updated = readNodeText(READER_POSITION_TAG)
            updated.isNotBlank() && updated != firstPosition
        }

        // Open parallel English translation pane from overflow menu.
        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithText("Show English").isDisplayed()
        }
        composeTestRule.onNodeWithText("Show English").performClick()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(SUPPORTING_PANE_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(SUPPORTING_PANE_TAG).assertIsDisplayed()

        // Add a note on the current page, verify the page-note badge appears, then delete it.
        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNode(hasText("Notes", substring = true)).isDisplayed()
        }
        composeTestRule.onNode(hasText("Notes", substring = true)).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(READER_NOTES_ADD_BUTTON_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(READER_NOTES_ADD_BUTTON_TAG).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(NOTE_EDITOR_BODY_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(NOTE_EDITOR_BODY_TAG).performTextInput("Ablative absolute review")
        composeTestRule.onNodeWithTag(NOTE_EDITOR_SAVE_TAG).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNode(hasText("Ablative absolute review")).isDisplayed()
        }
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(READER_PAGE_NOTE_INDICATOR_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(READER_PAGE_NOTE_INDICATOR_TAG).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithContentDescription("Delete").isDisplayed()
        }
        composeTestRule.onNodeWithContentDescription("Delete").performClick()
        composeTestRule.onNodeWithContentDescription("Close").performClick()

        // Restore default wavy progress slider setting.
        composeTestRule.onAllNodesWithText("Settings").onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(SETTING_WAVY_SLIDER_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(SETTING_WAVY_SLIDER_TAG).performClick()
    }

    @Test
    fun cuj_grammarOpenSectionJumpAndNoTranslationToggle() {
        composeTestRule.onAllNodesWithText("Reference").onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithText("Grammar").isDisplayed()
        }
        composeTestRule.onNodeWithText("Grammar").performClick()

        composeTestRule.waitUntil(20_000) {
            composeTestRule.onNodeWithTag(READING_SCREEN_TAG).isDisplayed() &&
                composeTestRule.onNodeWithTag(GRAMMAR_SECTION_FIELD_TAG).isDisplayed() &&
                composeTestRule.onAllNodesWithText("Page ", substring = true).fetchSemanticsNodes().isNotEmpty() &&
                composeTestRule.onAllNodesWithTag(READER_LOADING_DONUT_TAG).fetchSemanticsNodes().isEmpty()
        }

        val field = composeTestRule.onNodeWithTag(GRAMMAR_SECTION_FIELD_TAG)
        val goButton = composeTestRule.onNodeWithTag(GRAMMAR_SECTION_GO_TAG)

        val initialPos = readNodeText(READER_POSITION_TAG)
        if (!initialPos.startsWith("Page 1 ")) {
            field.performTextInput("1")
            goButton.performClick()
            composeTestRule.waitUntil(15_000) {
                readNodeText(READER_POSITION_TAG) != initialPos
            }
            field.performTextClearance()
        }
        val posAt1 = readNodeText(READER_POSITION_TAG)

        field.performTextInput("145")
        goButton.performClick()
        composeTestRule.waitUntil(15_000) {
            val pos = readNodeText(READER_POSITION_TAG)
            pos.startsWith("Page ") && pos != posAt1
        }
        assertTrue(
            composeTestRule.onAllNodesWithText("Section not found").fetchSemanticsNodes().isEmpty(),
        )

        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithText("Table of Contents").isDisplayed()
        }
        assertTrue(
            composeTestRule.onAllNodesWithText("Show English").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun cuj_vocabLookupNextWordAndOpenInDictionary() {
        composeTestRule.onAllNodesWithText("Reference").onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithText("Vocabulary").isDisplayed()
        }
        composeTestRule.onNodeWithText("Vocabulary").performClick()

        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(VOCAB_HEADWORD_TAG).isDisplayed() &&
                readNodeText(VOCAB_HEADWORD_TAG).isNotBlank()
        }
        val firstWord = readNodeText(VOCAB_HEADWORD_TAG)
        val firstDef = readNodeText(VOCAB_CONTENT_TAG)
        assertTrue(firstDef.isNotBlank())
        assertFalse(firstDef.contains("Entry not found", ignoreCase = true))

        composeTestRule.onNodeWithText("Next word").performClick()
        composeTestRule.waitUntil(5_000) {
            val next = readNodeText(VOCAB_HEADWORD_TAG)
            next.isNotBlank() && next != firstWord
        }
        val secondWord = readNodeText(VOCAB_HEADWORD_TAG)
        assertNotEquals(firstWord, secondWord)

        composeTestRule.onNodeWithText("Open in Dictionary").performClick()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == secondWord
        }
        assertEquals(secondWord, readNodeText(DICTIONARY_HEADWORD_TAG))
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG).assertIsDisplayed()
    }

    @Test
    fun cuj_fiveNavigationDestinationsAndTabs() {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("Translations").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithText("Translations").onFirst().assertIsDisplayed()

        composeTestRule.onAllNodesWithText("Reference").onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("Grammar").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithText("Dictionary").onFirst().assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Vocabulary").onFirst().assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Grammar").onFirst().assertIsDisplayed()
        assertTrue(
            composeTestRule.onAllNodesWithText("Notes").fetchSemanticsNodes().isEmpty(),
        )

        composeTestRule.onAllNodesWithText("Help").onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("About").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithText("About").onFirst().assertIsDisplayed()

        composeTestRule.onAllNodesWithText("Recent").onFirst().assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Settings").onFirst().assertIsDisplayed()
    }

    @Test
    fun cuj_remoteBookShowsDownloadButtonAndBundledLivyShowsRead() {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithText("On this device").assertIsDisplayed()
        composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG)
            .performScrollToNode(hasText("Available to download"))
        composeTestRule.onNodeWithText("Available to download").assertIsDisplayed()
        composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG)
            .performScrollToNode(hasText("Carmina", substring = true))
        composeTestRule.onAllNodesWithText("Carmina", substring = true).onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DETAILS_DOWNLOAD_BUTTON_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DETAILS_DOWNLOAD_BUTTON_TAG)
            .assertTextContains("Download", substring = true)
        assertTrue(
            composeTestRule.onAllNodesWithText("Read").fetchSemanticsNodes().isEmpty(),
        )

        composeTestRule.onNodeWithContentDescription("Close").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG)
            .performScrollToNode(hasText("Ab Urbe Condita", substring = true))
        composeTestRule.onAllNodesWithText("Ab Urbe Condita", substring = true).onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DETAILS_READ_BUTTON_TAG).isDisplayed()
        }
    }
}
