package com.ericmschmidt.classicsreader.info

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.ericmschmidt.classicsreader.R as CoreR

enum class InfoTab(@StringRes val labelRes: Int) {
    Info(CoreR.string.nav_drawer_info),
    Help(CoreR.string.nav_drawer_help),
}

@Composable
fun HelpScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val markdown = remember(context) { HelpContentLoader.buildHelpString(context) }
    MarkdownDocument(markdown = markdown, modifier = modifier)
}

@Composable
fun InfoScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val markdown = remember(context) { InfoContentBuilder.buildInfoString(context) }
    MarkdownDocument(markdown = markdown, modifier = modifier)
}

/**
 * Tabbed Info & Help screen prepared for the consolidated 5-destination navigation shell.
 */
@Composable
fun HelpInfoScreen(
    modifier: Modifier = Modifier,
    initialTab: InfoTab = InfoTab.Info,
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    val tabs = InfoTab.entries

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
            tabs.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(stringResource(tab.labelRes)) },
                )
            }
        }
        when (selectedTab) {
            InfoTab.Info -> InfoScreen(modifier = Modifier.weight(1f))
            InfoTab.Help -> HelpScreen(modifier = Modifier.weight(1f))
        }
    }
}
