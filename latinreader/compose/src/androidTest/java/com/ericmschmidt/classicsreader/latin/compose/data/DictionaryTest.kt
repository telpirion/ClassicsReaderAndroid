package com.ericmschmidt.classicsreader.latin.compose.data

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.telpirion.compose.MainActivity
import com.telpirion.compose.ui.screens.DICTIONARY_BROWSE_LIST_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_ENTRY_CONTENT_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_TOC_BUTTON_TAG
import com.telpirion.compose.ui.screens.DICTIONARY_TOC_LIST_TAG
import org.junit.Rule
import org.junit.Test

/** Ported from `partial-stem-search` and updated for the Phase 5 SQLite [DictionaryScreen]. */
class DictionaryTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun verifyPartialStemSearchAndMinimumLength() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        // 2-letter stems are rejected cleanly.
        searchBox.performTextInput("ab-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNode(hasText("at least 3 letters", substring = true)).isDisplayed()
        }

        // 3-letter stem returns matching entries and opens a definition on tap.
        searchBox.performTextClearance()
        searchBox.performTextInput("fac-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNode(hasText("matches for", substring = true)).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_BROWSE_LIST_TAG)
            .performScrollToNode(hasText("facile", substring = true))
        composeTestRule.onAllNodesWithText("facile", substring = true).onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG).assertIsDisplayed()
    }

    @Test
    fun verifyDictionaryBrowseAndThreeLetterToc() {
        composeTestRule.onAllNodesWithText("Reference").onFirst().performClick()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_BROWSE_LIST_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_TOC_BUTTON_TAG).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_TOC_LIST_TAG).isDisplayed()
        }
    }
}
