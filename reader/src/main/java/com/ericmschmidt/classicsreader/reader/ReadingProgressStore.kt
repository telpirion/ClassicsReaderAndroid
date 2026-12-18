package com.ericmschmidt.classicsreader.reader

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.preference.PreferenceManager
import com.ericmschmidt.classicsreader.data.readingProgressDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

/** Persists serialized Readium locator JSON per `(workId, isTranslation)` in DataStore. */
class ReadingProgressStore(
    private val dataStore: DataStore<Preferences>,
    private val legacyReader: (String) -> String? = { null },
) {

    constructor(context: Context) : this(
        dataStore = context.applicationContext.readingProgressDataStore,
        legacyReader = { workId -> readLegacyPreference(context.applicationContext, workId) },
    )

    private fun keyFor(workId: String, isTranslation: Boolean): Preferences.Key<String> =
        stringPreferencesKey("${workId}_${if (isTranslation) "en" else "src"}")

    suspend fun loadLocatorJson(workId: String, isTranslation: Boolean): String? {
        if (workId.isBlank()) return null
        val prefs = dataStore.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()
        return prefs[keyFor(workId, isTranslation)]
    }

    suspend fun saveLocatorJson(workId: String, isTranslation: Boolean, locatorJson: String) {
        if (workId.isBlank() || locatorJson.isBlank()) return
        dataStore.edit { prefs ->
            prefs[keyFor(workId, isTranslation)] = locatorJson
        }
    }

    /**
     * Reads any legacy `SharedPreferences` `"bookIndex,lineIndex"` progress saved by the XML
     * reader (if no EPUB locator has been saved yet for [workId]).
     */
    fun loadLegacyPosition(workId: String): Pair<Int, Int>? {
        if (workId.isBlank()) return null
        return LegacyProgressParser.parse(legacyReader(workId))
    }

    private companion object {
        fun readLegacyPreference(appContext: Context, workId: String): String? = try {
            PreferenceManager.getDefaultSharedPreferences(appContext).getString(workId, null)
        } catch (_: Throwable) {
            null
        }
    }
}
