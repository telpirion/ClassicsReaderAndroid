package com.telpirion.compose.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ericmschmidt.classicsreader.data.PreferencesDataStore
import com.ericmschmidt.classicsreader.data.PreferencesState
import com.telpirion.compose.R
import com.telpirion.compose.ui.DevicePreviews
import kotlinx.coroutines.launch
import com.ericmschmidt.classicsreader.R as CoreResources

const val SETTING_WAVY_SLIDER_TAG = "SettingWavyProgressSlider"

/**
 * The main composable for the settings screen, which displays a list of preferences.
 *
 * In a production app, the state for these settings would typically be hoisted to a
 * ViewModel and persisted using DataStore. For this example, we use `rememberSavable`
 * to maintain state across configuration changes.
 */
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preferencesDataStore = remember(context) { PreferencesDataStore(context) }
    val scope = rememberCoroutineScope()

    val preferences = preferencesDataStore.preferencesFlow().collectAsState(
        initial = PreferencesState()
    ).value

    // Placeholder data for ListPreferences, as these are defined in XML arrays.
    val textSizeOptions = stringArrayResource(CoreResources.array.pref_array)
    val poemLinesOptions = stringArrayResource(CoreResources.array.poem_lines_array)
    val displayTypeOptions = listOf(
        stringResource(CoreResources.string.action_display_row),
        "Grid"
    )

    val textSize = preferences.textSize
    val poemLines = preferences.poemLines
    val showPageControls = preferences.showPageControls
    val useWavyProgressSlider = preferences.useWavyProgressSlider
    val displayType = preferences.displayType

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = stringResource(CoreResources.string.action_settings),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        item {
            SettingsListPreference(
                title = stringResource(CoreResources.string.pref_text_size),
                summary = stringResource(CoreResources.string.pref_text_size_summary),
                currentValue = textSize.toString(),
                options = textSizeOptions.toList(),
                onValueChange = { value ->
                    scope.launch { preferencesDataStore.updateTextSize(value.toInt()) }
                }
            )
        }

        item {
            SettingsListPreference(
                title = stringResource(CoreResources.string.pref_poem_lines),
                summary = stringResource(CoreResources.string.pref_poem_lines_summary),
                currentValue = poemLines.toString(),
                options = poemLinesOptions.toList(),
                onValueChange = { value ->
                    scope.launch { preferencesDataStore.updatePoemLines(value.toInt()) }
                }
            )
        }

        item {
            SettingsSwitchPreference(
                title = stringResource(CoreResources.string.pref_show_page_controls),
                summary = stringResource(CoreResources.string.pref_show_page_controls_summary),
                isChecked = showPageControls,
                onCheckedChange = { checked ->
                    scope.launch { preferencesDataStore.updateShowPageControls(checked) }
                }
            )
        }

        item {
            SettingsSwitchPreference(
                title = stringResource(R.string.pref_use_wavy_progress_slider),
                summary = if (useWavyProgressSlider) {
                    stringResource(R.string.pref_use_wavy_progress_slider_summary_on)
                } else {
                    stringResource(R.string.pref_use_wavy_progress_slider_summary_off)
                },
                isChecked = useWavyProgressSlider,
                onCheckedChange = { checked ->
                    scope.launch { preferencesDataStore.updateUseWavyProgressSlider(checked) }
                },
                modifier = Modifier.testTag(SETTING_WAVY_SLIDER_TAG),
            )
        }

        item {
            SettingsListPreference(
                title = stringResource(CoreResources.string.action_display),
                summary = stringResource(CoreResources.string.action_display_description),
                currentValue = displayType,
                options = displayTypeOptions,
                onValueChange = { value ->
                    scope.launch { preferencesDataStore.updateDisplayType(value) }
                }
            )
        }
    }
}

/**
 * A composable that replicates the behavior of a ListPreference.
 *
 * @param title The title of the preference.
 * @param summary A short description of the preference.
 * @param currentValue The currently selected value.
 * @param options The list of available options to choose from.
 * @param onValueChange A callback invoked when a new value is selected.
 */
@Composable
private fun SettingsListPreference(
    title: String,
    summary: String,
    currentValue: String,
    options: List<String>,
    onValueChange: (String) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }

    PreferenceItem(
        title = title,
        summary = summary,
        onClick = { showDialog = true }
    )

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(title) },
            text = {
                Column {
                    options.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onValueChange(option)
                                    showDialog = false
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = (option == currentValue),
                                onClick = {
                                    onValueChange(option)
                                    showDialog = false
                                }
                            )
                            Text(
                                text = option,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * A composable that replicates the behavior of a CheckBoxPreference or SwitchPreference.
 *
 * @param title The title of the preference.
 * @param summary A short description of the preference.
 * @param isChecked The current checked state.
 * @param onCheckedChange A callback invoked when the state is changed.
 */
@Composable
private fun SettingsSwitchPreference(
    title: String,
    summary: String,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!isChecked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(text = summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

@Composable
private fun PreferenceItem(
    title: String,
    summary: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(text = summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@DevicePreviews
@Composable
fun SettingsScreenPreview() {
    MaterialTheme {
        SettingsScreen()
    }
}
