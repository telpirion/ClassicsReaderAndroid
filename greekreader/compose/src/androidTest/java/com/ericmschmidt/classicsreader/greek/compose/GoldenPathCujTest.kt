package com.ericmschmidt.classicsreader.greek.compose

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
import com.telpirion.compose.ui.components.LIBRARY_WORK_LIST_TAG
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

/** End-to-end golden-path CUJ tests for the Greek Reader Compose app. */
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
    fun cuj_dictionarySearch_betaCodeReturnsNfcGreek() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        searchBox.performTextInput("lo/gos")
        searchBox.performImeAction()

        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "λόγος"
        }
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG)
            .assertIsDisplayed()
            .assertTextContains("word", substring = true, ignoreCase = true)
    }

    @Test
    fun cuj_dictionaryPersistsAcrossActivityRecreation() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        searchBox.performTextInput("lo/gos")
        searchBox.performImeAction()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "λόγος"
        }

        composeTestRule.activityRule.scenario.recreate()

        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "λόγος"
        }
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG)
            .assertIsDisplayed()
            .assertTextContains("word", substring = true, ignoreCase = true)
        composeTestRule.onNodeWithTag("SearchField")
            .assertTextContains("lo/gos", substring = true)
    }

    @Test
    fun cuj_dictionaryPartialStemSearch() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        searchBox.performTextInput("po-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNode(hasText("at least 3 letters", substring = true)).isDisplayed()
        }

        searchBox.performTextClearance()
        searchBox.performTextInput("log-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNode(hasText("matches for", substring = true)).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_BROWSE_LIST_TAG)
            .performScrollToNode(hasText("λόγος"))
        composeTestRule.onAllNodesWithText("λόγος").onFirst().performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).assertTextEquals("λόγος")
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG)
            .assertIsDisplayed()
            .assertTextContains("word", substring = true, ignoreCase = true)
    }

    @Test
    fun cuj_dictionaryBrowseTocJumpAndPageTurning() {
        composeTestRule.onAllNodesWithText("Reference").onFirst().performClick()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_BROWSE_LIST_TAG).isDisplayed()
        }

        // Open 3-letter TOC, collapse 'Α', expand 'Β', jump to 'βαβ'.
        composeTestRule.onNodeWithTag(DICTIONARY_TOC_BUTTON_TAG).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_TOC_LIST_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_TOC_LIST_TAG).performScrollToNode(hasText("Α"))
        composeTestRule.onNodeWithText("Α").performClick()
        composeTestRule.onNodeWithTag(DICTIONARY_TOC_LIST_TAG).performScrollToNode(hasText("Β"))
        composeTestRule.onNodeWithText("Β").performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("βαβ (", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithText("βαβ (", substring = true).onFirst().performClick()

        composeTestRule.waitUntil(10_000) {
            composeTestRule.onAllNodesWithText("βαβαί").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onAllNodesWithText("βαβαί").onFirst().performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_HEADWORD_TAG).isDisplayed() &&
                readNodeText(DICTIONARY_HEADWORD_TAG) == "βαβαί"
        }

        composeTestRule.onNodeWithContentDescription("Next page").performClick()
        composeTestRule.waitUntil(5_000) {
            readNodeText(DICTIONARY_HEADWORD_TAG) == "βαβύκα"
        }
        composeTestRule.onNodeWithContentDescription("Previous page").performClick()
        composeTestRule.waitUntil(5_000) {
            readNodeText(DICTIONARY_HEADWORD_TAG) == "βαβαί"
        }
    }

    @Test
    fun cuj_readingBookPageTurnAndTranslationPane() {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNode(hasText("Anabasis", substring = true)).isDisplayed()
        }
        composeTestRule.onAllNodesWithText("Anabasis", substring = true).onFirst().performClick()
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

        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithText("Show English").isDisplayed()
        }
        composeTestRule.onNodeWithText("Show English").performClick()
        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(SUPPORTING_PANE_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(SUPPORTING_PANE_TAG).assertIsDisplayed()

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

        field.performTextInput("832")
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
    fun cuj_remoteHerodotusShowsDownloadButton() {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithText("On this device").assertIsDisplayed()
        composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG)
            .performScrollToNode(hasText("Available to download"))
        composeTestRule.onNodeWithText("Available to download").assertIsDisplayed()
        composeTestRule.onNodeWithTag(LIBRARY_WORK_LIST_TAG)
            .performScrollToNode(hasText("Histories", substring = true))
        composeTestRule.onAllNodesWithText("Histories", substring = true).onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DETAILS_DOWNLOAD_BUTTON_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DETAILS_DOWNLOAD_BUTTON_TAG)
            .assertTextContains("Download", substring = true)
        assertTrue(
            composeTestRule.onAllNodesWithText("Read").fetchSemanticsNodes().isEmpty(),
        )
    }
}
