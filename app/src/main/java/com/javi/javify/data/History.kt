package com.javi.javify.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.historyStore by preferencesDataStore(name = "history")
private val STATIONS_KEY = stringPreferencesKey("stations")
private val SONGS_KEY = stringPreferencesKey("songs")

/** Una canción que sonó, con la emisora y la hora (milisegundos). */
data class PlayedSong(
    val title: String,
    val stationId: String,
    val stationName: String,
    val faviconUrl: String?,
    val time: Long,
)

/**
 * Historial guardado en el móvil: las últimas emisoras escuchadas (sirve para todas)
 * y las canciones que han sonado en las emisoras que envían el título.
 */
class History(context: Context) {
    private val store = context.applicationContext.historyStore

    val stations: Flow<List<Station>> = store.data.map { StationJson.decode(it[STATIONS_KEY]) }
    val songs: Flow<List<PlayedSong>> = store.data.map { decodeSongs(it[SONGS_KEY]) }

    /** La pone la primera (sin repetirla). */
    suspend fun addStation(station: Station) {
        store.edit { prefs ->
            val current = StationJson.decode(prefs[STATIONS_KEY])
            val updated = (listOf(station) + current.filterNot { it.id == station.id }).take(MAX_STATIONS)
            prefs[STATIONS_KEY] = StationJson.encode(updated)
        }
    }

    /** Apunta una canción; si es la misma que la última de esa emisora (p. ej. al reconectar), no la repite. */
    suspend fun addSong(song: PlayedSong) {
        store.edit { prefs ->
            val current = decodeSongs(prefs[SONGS_KEY])
            val last = current.firstOrNull()
            if (last != null && last.stationId == song.stationId && last.title == song.title) return@edit
            prefs[SONGS_KEY] = encodeSongs((listOf(song) + current).take(MAX_SONGS))
        }
    }

    suspend fun clearSongs() {
        store.edit { it.remove(SONGS_KEY) }
    }

    suspend fun clearStations() {
        store.edit { it.remove(STATIONS_KEY) }
    }

    private fun encodeSongs(list: List<PlayedSong>): String = JSONArray().apply {
        list.forEach { s ->
            put(
                JSONObject()
                    .put("title", s.title)
                    .put("stationId", s.stationId)
                    .put("stationName", s.stationName)
                    .put("faviconUrl", s.faviconUrl)
                    .put("time", s.time)
            )
        }
    }.toString()

    private fun decodeSongs(json: String?): List<PlayedSong> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                PlayedSong(
                    title = o.getString("title"),
                    stationId = o.getString("stationId"),
                    stationName = o.getString("stationName"),
                    faviconUrl = if (o.isNull("faviconUrl")) null else o.optString("faviconUrl").ifBlank { null },
                    time = o.getLong("time"),
                )
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val MAX_STATIONS = 20
        const val MAX_SONGS = 200
    }
}
