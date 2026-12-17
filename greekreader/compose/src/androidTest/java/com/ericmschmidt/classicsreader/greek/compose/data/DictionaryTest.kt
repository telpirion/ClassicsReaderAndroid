package com.ericmschmidt.classicsreader.greek.compose.data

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
import org.junit.Rule
import org.junit.Test

/** Ported from `partial-stem-search` and updated for the Phase 5 SQLite [DictionaryScreen] (>=3-letter stems). */
class DictionaryTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun verifyPartialStemSearchWithBetaCodeAndMinimumLength() {
        val searchBox = composeTestRule.onNodeWithTag("SearchField")
        composeTestRule.waitUntil(5_000) { searchBox.isDisplayed() }

        // 2-letter stem (previously "po-") is rejected under the >=3-letter rule.
        searchBox.performTextInput("po-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNode(hasText("at least 3 letters", substring = true)).isDisplayed()
        }

        // 3-letter Beta Code stem matches polytonic Greek NFC entries.
        searchBox.performTextClearance()
        searchBox.performTextInput("log-")
        searchBox.performImeAction()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onNode(hasText("matches for", substring = true)).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_BROWSE_LIST_TAG)
            .performScrollToNode(hasText("λόγος"))
        composeTestRule.onAllNodesWithText("λόγος").onFirst().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG).isDisplayed()
        }
        composeTestRule.onNodeWithTag(DICTIONARY_ENTRY_CONTENT_TAG).assertIsDisplayed()
    }
}
