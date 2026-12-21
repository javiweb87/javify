package com.javi.javify.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Una canción de una lista. El audio se busca justo antes de sonar, aquí solo van los datos. */
data class Track(
    val videoId: String,
    val title: String,
    val artist: String?,
    val durationSec: Long,
) {
    val thumbUrl: String get() = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"
}

data class Playlist(
    val id: String,
    /** Nombre que tiene en YouTube. */
    val youTubeTitle: String,
    val tracks: List<Track>,
    val addedAt: Long,
    /** Nombre puesto a mano, o null si usa el de YouTube. */
    val customTitle: String? = null,
    /** Hecha por ti con canciones sueltas (no viene de una lista de YouTube). */
    val own: Boolean = false,
) {
    val title: String get() = customTitle ?: youTubeTitle

    val durationSec: Long get() = tracks.sumOf { it.durationSec.coerceAtLeast(0) }
}

/**
 * Listas importadas, guardadas en el móvil: un archivo por lista (pueden tener cientos
 * de canciones). Hay una sola instancia, compartida por la app y el servicio.
 */
class Playlists private constructor(context: Context) {
    private val dir = File(context.filesDir, "playlists")
    private val mutex = Mutex()
    private var loaded = false

    private val _all = MutableStateFlow<List<Playlist>>(emptyList())
    val all: StateFlow<List<Playlist>> = _all.asStateFlow()

    /** Canciones que YouTube ha dicho que no están disponibles (desde que se abrió la app). */
    private val _unavailable = MutableStateFlow<Set<String>>(emptySet())
    val unavailable: StateFlow<Set<String>> = _unavailable.asStateFlow()

    suspend fun load(): List<Playlist> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                _all.value = dir.listFiles { f -> f.extension == "json" }.orEmpty()
                    .mapNotNull { file ->
                        runCatching { decode(file.readText()) }
                            .onFailure { Log.w(TAG, "Lista ilegible: ${file.name}", it) }
                            .getOrNull()
                    }
                    .sortedByDescending { it.addedAt }
                loaded = true
            }
        }
        _all.value
    }

    /**
     * Guarda una lista nueva o sustituye la que ya había con el mismo id. Si a esa le
     * habías cambiado el nombre, lo conserva.
     */
    suspend fun save(playlist: Playlist) {
        load()
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val previous = _all.value.firstOrNull { it.id == playlist.id }
                write(if (previous != null) playlist.copy(customTitle = previous.customTitle) else playlist)
                _unavailable.update { it - playlist.tracks.map(Track::videoId).toSet() }
            }
        }
    }

    /** Cambia el nombre solo en Javify; vacío (o el mismo de YouTube) vuelve al original. */
    suspend fun rename(id: String, name: String) {
        load()
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = _all.value.firstOrNull { it.id == id } ?: return@withLock
                write(list.copy(customTitle = name.trim().takeIf { it.isNotEmpty() && it != list.youTubeTitle }))
            }
        }
    }

    private fun write(playlist: Playlist) {
        dir.mkdirs()
        // Primero a un archivo temporal: si se corta a medias, no se pierde la anterior.
        val tmp = File(dir, "${playlist.id}.tmp")
        tmp.writeText(encode(playlist))
        check(tmp.renameTo(file(playlist.id))) { "No se pudo guardar la lista" }
        _all.update { list ->
            (list.filterNot { it.id == playlist.id } + playlist).sortedByDescending { it.addedAt }
        }
    }

    suspend fun delete(id: String) {
        load()
        withContext(Dispatchers.IO) {
            mutex.withLock {
                file(id).delete()
                _all.update { list -> list.filterNot { it.id == id } }
            }
        }
    }

    /** Cola de canciones del buscador: solo en memoria, para poder ponerlas sin guardarlas. */
    @Volatile private var temp: Playlist? = null

    fun setTemporary(list: Playlist) { temp = list }

    /** Una lista guardada (o la del buscador). */
    suspend fun find(id: String): Playlist? = temp?.takeIf { it.id == id } ?: load().firstOrNull { it.id == id }

    /** Lista tuya nueva, vacía. */
    suspend fun create(name: String): Playlist {
        load()
        val list = Playlist(
            id = OWN_PREFIX + UUID.randomUUID().toString().take(8),
            youTubeTitle = name.trim().take(80),
            tracks = emptyList(),
            addedAt = System.currentTimeMillis(),
            own = true,
        )
        withContext(Dispatchers.IO) { mutex.withLock { write(list) } }
        return list
    }

    /** Añade una canción al final de una lista tuya. False si ya estaba. */
    suspend fun addTrack(listId: String, track: Track): Boolean {
        load()
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = _all.value.firstOrNull { it.id == listId && it.own } ?: return@withLock false
                if (list.tracks.any { it.videoId == track.videoId }) return@withLock false
                write(list.copy(tracks = list.tracks + track))
                true
            }
        }
    }

    suspend fun removeTrack(listId: String, videoId: String) {
        load()
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val list = _all.value.firstOrNull { it.id == listId && it.own } ?: return@withLock
                write(list.copy(tracks = list.tracks.filterNot { it.videoId == videoId }))
            }
        }
    }

    fun markUnavailable(videoId: String) = _unavailable.update { it + videoId }

    private fun file(id: String) = File(dir, "$id.json")

    private fun encode(p: Playlist): String = JSONObject()
        .put("id", p.id)
        .put("title", p.youTubeTitle)
        .put("name", p.customTitle)
        .put("own", p.own)
        .put("addedAt", p.addedAt)
        .put("tracks", JSONArray().apply {
            p.tracks.forEach { t ->
                put(
                    JSONObject().put("v", t.videoId).put("t", t.title)
                        .put("a", t.artist).put("d", t.durationSec)
                )
            }
        })
        .toString()

    private fun decode(json: String): Playlist {
        val o = JSONObject(json)
        val array = o.getJSONArray("tracks")
        return Playlist(
            id = o.getString("id"),
            youTubeTitle = o.getString("title"),
            customTitle = o.optString("name").ifBlank { null },
            own = o.optBoolean("own"),
            addedAt = o.getLong("addedAt"),
            tracks = (0 until array.length()).map { i ->
                val t = array.getJSONObject(i)
                Track(t.getString("v"), t.getString("t"), t.optString("a").ifBlank { null }, t.getLong("d"))
            },
        )
    }

    companion object {
        private const val TAG = "Playlists"
        const val OWN_PREFIX = "my-"
        const val SEARCH_ID = "search"
        @Volatile private var instance: Playlists? = null

        fun get(context: Context): Playlists = instance ?: synchronized(this) {
            instance ?: Playlists(context.applicationContext).also { instance = it }
        }
    }
}
