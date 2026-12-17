package com.javi.javify.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.favoritesStore by preferencesDataStore(name = "favorites")
private val FAVORITES_KEY = stringPreferencesKey("stations")

/**
 * Emisoras favoritas guardadas en el móvil. Se guarda la emisora completa
 * para poder reproducirla aunque ya no salga en la lista de su género.
 * La más reciente va primero.
 */
class Favorites(context: Context) {
    private val store = context.applicationContext.favoritesStore

    val stations: Flow<List<Station>> = store.data.map { StationJson.decode(it[FAVORITES_KEY]) }

    suspend fun toggle(station: Station) {
        store.edit { prefs ->
            val current = StationJson.decode(prefs[FAVORITES_KEY])
            val updated = if (current.any { it.id == station.id }) {
                current.filterNot { it.id == station.id }
            } else {
                listOf(station) + current
            }
            prefs[FAVORITES_KEY] = StationJson.encode(updated)
        }
    }
}

/** Guarda listas de emisoras completas como JSON (favoritas, recientes). */
object StationJson {
    fun encode(list: List<Station>): String = JSONArray().apply {
        list.forEach { s ->
            put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("streamUrl", s.streamUrl)
                    .put("faviconUrl", s.faviconUrl)
                    .put("country", s.country)
                    .put("tags", s.tags)
                    .put("codec", s.codec)
                    .put("bitrate", s.bitrate)
            )
        }
    }.toString()

    fun decode(json: String?): List<Station> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Station(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    streamUrl = o.getString("streamUrl"),
                    // Guardadas antes de que las fijas tuvieran logo: lo toman de la lista actual.
                    faviconUrl = o.optStringOrNull("faviconUrl") ?: curatedLogos[o.optString("id")],
                    country = o.optStringOrNull("country"),
                    tags = o.optStringOrNull("tags"),
                    codec = o.optStringOrNull("codec"),
                    bitrate = o.optInt("bitrate", 0),
                )
            }
        }.getOrDefault(emptyList())
    }

    private val curatedLogos: Map<String, String> by lazy {
        Genre.entries.flatMap { it.curated }.mapNotNull { s -> s.faviconUrl?.let { s.id to it } }.toMap()
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
