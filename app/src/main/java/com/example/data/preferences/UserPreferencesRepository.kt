package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.local.OcrMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pagelens_prefs")

data class UserPrefs(
    val isBengaliUi: Boolean = true,
    val preferredMode: OcrMode = OcrMode.AI_MULTILINGUAL
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val IS_BENGALI_UI = booleanPreferencesKey("is_bengali_ui")
        val PREFERRED_MODE = stringPreferencesKey("preferred_mode")
    }

    val userPrefs: Flow<UserPrefs> = context.dataStore.data.map { prefs ->
        val isBn = prefs[Keys.IS_BENGALI_UI] ?: true
        val modeName = prefs[Keys.PREFERRED_MODE]
        val mode = runCatching {
            if (modeName != null) OcrMode.valueOf(modeName) else OcrMode.AI_MULTILINGUAL
        }.getOrDefault(OcrMode.AI_MULTILINGUAL)
        UserPrefs(isBengaliUi = isBn, preferredMode = mode)
    }

    suspend fun setBengaliUi(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_BENGALI_UI] = enabled
        }
    }

    suspend fun setPreferredMode(mode: OcrMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFERRED_MODE] = mode.name
        }
    }
}
