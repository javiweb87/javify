package com.javi.javify.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) {
    SYSTEM("Según el sistema"),
    LIGHT("Claro"),
    DARK("Oscuro"),
}

private val Context.settings by preferencesDataStore(name = "settings")
private val THEME_KEY = stringPreferencesKey("theme_mode")
private val GENRE_KEY = stringPreferencesKey("last_genre")
private val COUNTRY_KEY = stringPreferencesKey("last_country")

/** Guarda la preferencia de tema. Por defecto sigue al sistema. */
class ThemeSettings(context: Context) {
    private val store = context.applicationContext.settings

    val mode: Flow<ThemeMode> = store.data.map { prefs ->
        prefs[THEME_KEY]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM
    }

    suspend fun set(mode: ThemeMode) {
        store.edit { it[THEME_KEY] = mode.name }
    }

    /** Último género escuchado, para abrir la app donde lo dejaste. */
    suspend fun lastGenre(): Genre =
        store.data.first()[GENRE_KEY]?.let { runCatching { Genre.valueOf(it) }.getOrNull() } ?: Genre.LOFI

    suspend fun setLastGenre(genre: Genre) {
        store.edit { it[GENRE_KEY] = genre.name }
    }

    /** País elegido en el filtro (null = todos). */
    suspend fun lastCountry(): String? = store.data.first()[COUNTRY_KEY]?.ifBlank { null }

    suspend fun setLastCountry(code: String?) {
        store.edit { it[COUNTRY_KEY] = code.orEmpty() }
    }
}
