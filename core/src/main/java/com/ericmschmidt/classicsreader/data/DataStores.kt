package com.ericmschmidt.classicsreader.data

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val migratedSettingsKeys: Set<Preferences.Key<*>> = setOf(
    intPreferencesKey(SettingsFields.TEXT_SIZE),
    intPreferencesKey(SettingsFields.POEM_LINES),
    booleanPreferencesKey(SettingsFields.SHOW_PAGE_CONTROLS),
    stringPreferencesKey(SettingsFields.DISPLAY_TYPE),
    stringPreferencesKey(SettingsFields.RECENTLY_READ),
)

/**
 * Single DataStore instance for dictionary preferences (e.g., search history).
 */
val Context.dictionaryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "dictionary_prefs",
)

/**
 * Single DataStore instance for EPUB reading progress (serialized locator JSON keyed by work ID).
 */
val Context.readingProgressDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "reading_progress",
)

/**
 * Single DataStore instance for app settings.
 *
 * Migrates legacy SharedPreferences ("settings") and any settings keys written to
 * "dictionary_prefs" in v3.0.0 before the DataStore instances were separated.
 */
val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    produceMigrations = { context ->
        listOf(
            SharedPreferencesMigration(context, "settings"),
            LegacyDictionaryPrefsSettingsMigration(context.dictionaryDataStore),
        )
    },
)

internal class LegacyDictionaryPrefsSettingsMigration(
    private val dictionaryDataStore: DataStore<Preferences>,
) : DataMigration<Preferences> {

    override suspend fun shouldMigrate(currentData: Preferences): Boolean {
        val legacyKeys = dictionaryDataStore.data.first().asMap().keys
        return migratedSettingsKeys.any { it in legacyKeys }
    }

    override suspend fun migrate(currentData: Preferences): Preferences {
        val legacy = dictionaryDataStore.data.first().asMap()
        val mutable = currentData.toMutablePreferences()
        for ((key, value) in legacy) {
            if (key in migratedSettingsKeys && key !in mutable) {
                @Suppress("UNCHECKED_CAST")
                mutable[key as Preferences.Key<Any>] = value
            }
        }
        return mutable.toPreferences()
    }

    override suspend fun cleanUp() {
        dictionaryDataStore.edit { prefs ->
            migratedSettingsKeys.forEach { prefs.remove(it) }
        }
    }
}
