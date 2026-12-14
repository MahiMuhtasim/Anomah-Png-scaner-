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

enum class ReaderColorTheme {
    PAPER,
    SEPIA,
    NIGHT,
    HIGH_CONTRAST,
    AMBER_DARK,
    COOL_MINT;

    companion object {
        fun fromStored(value: String?): ReaderColorTheme =
            entries.firstOrNull { it.name == value } ?: PAPER
    }
}

enum class ReaderFontStyle {
    BOOK_SERIF,
    CLEAN_SANS;

    companion object {
        fun fromStored(value: String?): ReaderFontStyle =
            entries.firstOrNull { it.name == value } ?: BOOK_SERIF
    }
}

data class UserPrefs(
    val isBengaliUi: Boolean = true,
    val preferredMode: OcrMode = OcrMode.OFFLINE_BENGALI_MIXED,
    val unwrapParagraphs: Boolean = true,
    val twoColumnMode: Boolean = false,
    val readerColorTheme: ReaderColorTheme = ReaderColorTheme.PAPER,
    val readerFontStyle: ReaderFontStyle = ReaderFontStyle.BOOK_SERIF
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val IS_BENGALI_UI = booleanPreferencesKey("is_bengali_ui")
        val PREFERRED_MODE = stringPreferencesKey("preferred_mode")
        val UNWRAP_PARAGRAPHS = booleanPreferencesKey("unwrap_paragraphs")
        val TWO_COLUMN_MODE = booleanPreferencesKey("two_column_mode")
        val READER_COLOR_THEME = stringPreferencesKey("reader_color_theme")
        val READER_FONT_STYLE = stringPreferencesKey("reader_font_style")
    }

    val userPrefs: Flow<UserPrefs> = context.dataStore.data.map { prefs ->
        UserPrefs(
            isBengaliUi = prefs[Keys.IS_BENGALI_UI] ?: true,
            preferredMode = OcrMode.fromStored(prefs[Keys.PREFERRED_MODE]),
            unwrapParagraphs = prefs[Keys.UNWRAP_PARAGRAPHS] ?: true,
            twoColumnMode = prefs[Keys.TWO_COLUMN_MODE] ?: false,
            readerColorTheme = ReaderColorTheme.fromStored(prefs[Keys.READER_COLOR_THEME]),
            readerFontStyle = ReaderFontStyle.fromStored(prefs[Keys.READER_FONT_STYLE])
        )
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

    suspend fun setUnwrapParagraphs(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.UNWRAP_PARAGRAPHS] = enabled
        }
    }

    suspend fun setTwoColumnMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TWO_COLUMN_MODE] = enabled
        }
    }

    suspend fun setReaderColorTheme(theme: ReaderColorTheme) {
        context.dataStore.edit { prefs ->
            prefs[Keys.READER_COLOR_THEME] = theme.name
        }
    }

    suspend fun setReaderFontStyle(style: ReaderFontStyle) {
        context.dataStore.edit { prefs ->
            prefs[Keys.READER_FONT_STYLE] = style.name
        }
    }
}
