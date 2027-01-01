package com.ericmschmidt.classicsreader.data

import android.content.Context
import kotlinx.coroutines.flow.Flow

/** Android wrapper around [SharedPreferencesStore] backed by `context.settingsDataStore`. */
class PreferencesDataStore(val context: Context) {
    private val delegate = SharedPreferencesStore(context.settingsDataStore)

    fun preferencesFlow(): Flow<PreferencesState> = delegate.preferencesFlow()

    suspend fun updateTextSize(newValue: Int) = delegate.updateTextSize(newValue)

    suspend fun updatePoemLines(newValue: Int) = delegate.updatePoemLines(newValue)

    suspend fun updateShowPageControls(newValue: Boolean) = delegate.updateShowPageControls(newValue)

    suspend fun updateUseWavyProgressSlider(newValue: Boolean) = delegate.updateUseWavyProgressSlider(newValue)

    suspend fun updateDisplayType(newValue: String) = delegate.updateDisplayType(newValue)

    suspend fun updateRecentlyRead(newValue: String) = delegate.updateRecentlyRead(newValue)
}
