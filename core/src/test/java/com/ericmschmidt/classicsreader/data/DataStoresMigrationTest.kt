package com.ericmschmidt.classicsreader.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryPreferencesDataStore(initial: Preferences) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val updated = transform(state.value)
        state.value = updated
        return updated
    }
}

class DataStoresMigrationTest {

    private val textSizeKey = intPreferencesKey(SettingsFields.TEXT_SIZE)
    private val showControlsKey = booleanPreferencesKey(SettingsFields.SHOW_PAGE_CONTROLS)
    private val historyKey = stringSetPreferencesKey("search_history")

    @Test
    fun migratesOnlySettingsKeysAndPreservesExistingValuesAndSearchHistory() = runBlocking {
        val dictStore = InMemoryPreferencesDataStore(
            preferencesOf(
                textSizeKey to 24,
                showControlsKey to false,
                historyKey to setOf("amo", "porto"),
            ),
        )
        val migration = LegacyDictionaryPrefsSettingsMigration(dictStore)
        val currentSettings = preferencesOf(textSizeKey to 18)

        assertTrue(migration.shouldMigrate(currentSettings))
        val migrated = migration.migrate(currentSettings)
        assertEquals(18, migrated[textSizeKey])
        assertEquals(false, migrated[showControlsKey])
        assertNull(migrated[historyKey])

        migration.cleanUp()
        assertFalse(migration.shouldMigrate(migrated))
        val remainingDict = (dictStore.data as MutableStateFlow).value
        assertNull(remainingDict[textSizeKey])
        assertNull(remainingDict[showControlsKey])
        assertEquals(setOf("amo", "porto"), remainingDict[historyKey])
    }

    @Test
    fun skipsMigrationWhenNoSettingsKeysExist() = runBlocking {
        val dictStore = InMemoryPreferencesDataStore(preferencesOf(historyKey to setOf("amo")))
        val migration = LegacyDictionaryPrefsSettingsMigration(dictStore)
        assertFalse(migration.shouldMigrate(emptyPreferences()))
    }
}
