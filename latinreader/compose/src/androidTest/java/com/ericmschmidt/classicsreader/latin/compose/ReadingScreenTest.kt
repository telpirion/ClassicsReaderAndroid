package com.ericmschmidt.classicsreader.latin.compose

import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToLog
import androidx.test.espresso.device.action.ScreenOrientation
import androidx.test.espresso.device.filter.RequiresDisplay
import androidx.test.espresso.device.rules.ScreenOrientationRule
import androidx.test.espresso.device.sizeclass.HeightSizeClass
import androidx.test.espresso.device.sizeclass.WidthSizeClass
import com.telpirion.compose.MainActivity
import com.telpirion.compose.ui.components.SUPPORTING_PANE_TAG
import com.telpirion.compose.ui.screens.READING_SCREEN_TAG
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ReadingScreenTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val screenOrientationRule: ScreenOrientationRule = ScreenOrientationRule(ScreenOrientation.PORTRAIT)

    @Before
    fun setup() {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNode(
                hasText("De Bello Gallico", substring = true, ignoreCase = true))
                .isDisplayed()
        }

        val actualCaesarItem = composeTestRule.onNode(hasText("De Bello Gallico", substring = true, ignoreCase = true))
        actualCaesarItem.performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onNodeWithText("Read").isDisplayed()
        }
        composeTestRule.onNodeWithText("Read").performClick()

        composeTestRule.waitUntil(15_000) {
            composeTestRule.onNodeWithTag(READING_SCREEN_TAG).isDisplayed()
        }
    }

    // This runs on a compact portrait phone
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    @RequiresDisplay(widthSizeClass = WidthSizeClass.Companion.WidthSizeClassEnum.COMPACT,
        heightSizeClass = HeightSizeClass.Companion.HeightSizeClassEnum.EXPANDED)
    @Test
    fun compactDevicePortrait_verifySupportingPaneHeight() {
        val readingSurface = composeTestRule.onNodeWithTag(READING_SCREEN_TAG)
        readingSurface.assertIsDisplayed()
        readingSurface.printToLog(READING_SCREEN_TAG)

        val supportingPane = composeTestRule.onNodeWithTag(SUPPORTING_PANE_TAG)
        supportingPane.assertDoesNotExist()

        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule
                .onNodeWithText("Show English")
                .isDisplayed()
        }

        composeTestRule.onNodeWithText("Show English")
            .performClick()
        composeTestRule.waitUntil(15_000) {
            composeTestRule
                .onNodeWithTag(SUPPORTING_PANE_TAG).isDisplayed()
        }
        supportingPane.assertIsDisplayed()
    }
}