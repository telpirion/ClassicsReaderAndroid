package com.ericmschmidt.classicsreader.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

object SettingsFields {
    const val RECENTLY_READ = "recently_read"
    const val TEXT_SIZE = "textSize"
    const val TEXT_SIZE_DEFAULT = "20"
    const val POEM_LINES = "poemLines"
    const val POEM_LINES_DEFAULT = "5"
    const val SHOW_PAGE_CONTROLS = "showPageControls"
    const val SHOW_PAGE_CONTROLS_DEFAULT = true
    const val USE_WAVY_PROGRESS_SLIDER = "useWavyProgressSlider"
    const val USE_WAVY_PROGRESS_SLIDER_DEFAULT = true
    const val DISPLAY_TYPE = "displayType"
    const val DISPLAY_TYPE_DEFAULT = "List"
}

const val RECENTLY_READ = "recently_read"
const val TEXT_SIZE = "textSize"
const val TEXT_SIZE_DEFAULT = "20"
const val POEM_LINES = "poemLines"
const val POEM_LINES_DEFAULT = "5"
const val SHOW_PAGE_CONTROLS = "showPageControls"
const val SHOW_PAGE_CONTROLS_DEFAULT = true
const val USE_WAVY_PROGRESS_SLIDER = "useWavyProgressSlider"
const val USE_WAVY_PROGRESS_SLIDER_DEFAULT = true
const val DISPLAY_TYPE = "displayType"
const val DISPLAY_TYPE_DEFAULT = "List"

@Suppress("KotlinConstantConditions")
data class PreferencesState(
    val textSize: Int = SettingsFields.TEXT_SIZE_DEFAULT.toInt(),
    val poemLines: Int = SettingsFields.POEM_LINES_DEFAULT.toInt(),
    val showPageControls: Boolean = SettingsFields.SHOW_PAGE_CONTROLS_DEFAULT,
    val useWavyProgressSlider: Boolean = SettingsFields.USE_WAVY_PROGRESS_SLIDER_DEFAULT,
    val displayType: String = SettingsFields.DISPLAY_TYPE_DEFAULT,
    val recentlyRead: String = SettingsFields.RECENTLY_READ,
)

/** Cross-platform preferences store backed by KMP `DataStore<Preferences>`. */
class SharedPreferencesStore(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val TEXT_SIZE = intPreferencesKey(SettingsFields.TEXT_SIZE)
        val POEM_LINES = intPreferencesKey(SettingsFields.POEM_LINES)
        val SHOW_PAGE_CONTROLS = booleanPreferencesKey(SettingsFields.SHOW_PAGE_CONTROLS)
        val USE_WAVY_PROGRESS_SLIDER = booleanPreferencesKey(SettingsFields.USE_WAVY_PROGRESS_SLIDER)
        val DISPLAY_TYPE = stringPreferencesKey(SettingsFields.DISPLAY_TYPE)
        val RECENTLY_READ = stringPreferencesKey(SettingsFields.RECENTLY_READ)
    }

    fun preferencesFlow(): Flow<PreferencesState> = dataStore.data.map { preferences ->
        PreferencesState(
            textSize = preferences[Keys.TEXT_SIZE] ?: SettingsFields.TEXT_SIZE_DEFAULT.toInt(),
            poemLines = preferences[Keys.POEM_LINES] ?: SettingsFields.POEM_LINES_DEFAULT.toInt(),
            showPageControls = preferences[Keys.SHOW_PAGE_CONTROLS] ?: SettingsFields.SHOW_PAGE_CONTROLS_DEFAULT,
            useWavyProgressSlider = preferences[Keys.USE_WAVY_PROGRESS_SLIDER]
                ?: SettingsFields.USE_WAVY_PROGRESS_SLIDER_DEFAULT,
            displayType = preferences[Keys.DISPLAY_TYPE] ?: SettingsFields.DISPLAY_TYPE_DEFAULT,
            recentlyRead = preferences[Keys.RECENTLY_READ] ?: "",
        )
    }

    suspend fun updateTextSize(newValue: Int) {
        dataStore.edit { it[Keys.TEXT_SIZE] = newValue }
    }

    suspend fun updatePoemLines(newValue: Int) {
        dataStore.edit { it[Keys.POEM_LINES] = newValue }
    }

    suspend fun updateShowPageControls(newValue: Boolean) {
        dataStore.edit { it[Keys.SHOW_PAGE_CONTROLS] = newValue }
    }

    suspend fun updateUseWavyProgressSlider(newValue: Boolean) {
        dataStore.edit { it[Keys.USE_WAVY_PROGRESS_SLIDER] = newValue }
    }

    suspend fun updateDisplayType(newValue: String) {
        dataStore.edit { it[Keys.DISPLAY_TYPE] = newValue }
    }

    suspend fun updateRecentlyRead(newValue: String) {
        dataStore.edit { it[Keys.RECENTLY_READ] = newValue }
    }
}
