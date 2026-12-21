package com.javi.javify.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javi.javify.data.Playlist
import com.javi.javify.data.Playlists
import com.javi.javify.data.Track
import com.javi.javify.data.YouTube
import com.javi.javify.data.YouTubeLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException

/** Importar, actualizar, renombrar y borrar listas de YouTube. */
class PlaylistsViewModel(app: Application) : AndroidViewModel(app) {

    /** Hoja «Añadir lista». */
    data class AddState(
        val open: Boolean = false,
        val text: String = "",
        val searching: Boolean = false,
        val preview: YouTube.Preview? = null,
        /** Canciones leídas hasta ahora, o null si no se está importando. */
        val imported: Int? = null,
        val error: String? = null,
        /** Con varios enlaces (o un canal o una búsqueda): lo encontrado en cada uno, para elegir. */
        val groups: List<Group> = emptyList(),
        val selected: Set<String> = emptySet(),
        /** Al importar varias: «Importando 2 de 5 · Nombre». */
        val progress: String? = null,
        /** Enlaces del texto que no son de listas, canales ni búsquedas. */
        val ignored: Int = 0,
    )

    /** Lo que ha salido de un enlace. [lists] es null mientras se busca. */
    data class Group(
        val link: YouTubeLink,
        val title: String,
        val lists: List<Option>? = null,
        val error: String? = null,
    )

    data class Option(
        val id: String,
        val title: String,
        /** Nombre que llevaba en el texto pegado; se usa como nombre en Javify. */
        val customTitle: String? = null,
        val author: String? = null,
        val count: Long = 0,
        val preview: YouTube.Preview? = null,
    )

    /** Buscador de «Mis listas». */
    data class SearchState(
        val query: String = "",
        /** Buscando canciones en vez de listas. */
        val songsMode: Boolean = false,
        val searching: Boolean = false,
        /** Null mientras no haya respuesta. */
        val results: List<YouTube.Found>? = null,
        val songs: List<Track>? = null,
        val error: String? = null,
        /** Texto con el que se consiguieron [results] y [songs]. */
        val resultsFor: String? = null,
        val songsFor: String? = null,
        /** Ids de las listas que se están añadiendo. */
        val adding: Set<String> = emptySet(),
        /** Lista abierta para ver sus canciones sin añadirla. */
        val peek: Peek? = null,
    )

    data class Peek(val list: YouTube.Found, val preview: YouTube.Preview? = null, val error: String? = null)

    private val store = Playlists.get(app)
    val playlists = store.all
    val unavailable = store.unavailable

    private val _add = MutableStateFlow(AddState())
    val add: StateFlow<AddState> = _add.asStateFlow()

    /** Id de la lista que se está actualizando. */
    private val _refreshing = MutableStateFlow<String?>(null)
    val refreshing: StateFlow<String?> = _refreshing.asStateFlow()

    /** Aviso corto para enseñar una vez. */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private var job: Job? = null
    private var searchJob: Job? = null
    private var peekJob: Job? = null
    /** De dos en dos, para no saturar a YouTube. */
    private val addGate = Semaphore(2)

    init {
        viewModelScope.launch { store.load() }
    }

    /** Abre la hoja; con [text] (compartido desde YouTube) ya busca la lista. */
    fun openAdd(text: String = "") {
        job?.cancel()
        _add.value = AddState(open = true)
        if (text.isNotBlank()) setText(text)
    }

    fun closeAdd() {
        job?.cancel()
        _add.value = AddState()
    }

    fun setText(text: String) {
        if (_add.value.imported != null) return
        job?.cancel()
        _add.value = AddState(open = true, text = text)
        if (text.isBlank()) return
        val links = YouTubeLink.findAll(text)
        val useful = links.filter { it !is YouTubeLink.OtherLink }
        if (useful.isEmpty()) {
            val mix = links.any { it is YouTubeLink.OtherLink && it.isMix }
            _add.update {
                it.copy(
                    error = if (mix) "Es una mezcla automática de YouTube, no una lista guardada."
                    else "Ahí no hay ningún enlace a una lista de YouTube."
                )
            }
            return
        }
        val id = (useful.singleOrNull() as? YouTubeLink.ListLink)?.id
        if (id == null) {
            findMany(useful, ignored = links.size - useful.size)
            return
        }
        _add.update { it.copy(searching = true) }
        job = viewModelScope.launch {
            delay(300)
            try {
                val preview = runInterruptible(Dispatchers.IO) { YouTube.preview(id) }
                _add.update { it.copy(searching = false, preview = preview) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No pude leer la lista $id", e)
                _add.update { it.copy(searching = false, error = explain(e)) }
            }
        }
    }

    private fun findMany(links: List<YouTubeLink>, ignored: Int) {
        val groups = links.map { link ->
            val title = when (link) {
                is YouTubeLink.ChannelLink -> link.label ?: "Canal ${link.url.substringAfterLast('/')}"
                is YouTubeLink.SearchLink -> link.label ?: "Búsqueda: ${link.query}"
                else -> link.label.orEmpty()
            }
            Group(link, title)
        }
        _add.update { it.copy(searching = true, groups = groups, ignored = ignored) }
        job = viewModelScope.launch {
            delay(300)
            // De tres en tres, para no saturar a YouTube.
            val gate = Semaphore(3)
            coroutineScope {
                groups.forEachIndexed { i, group ->
                    launch {
                        val done = gate.withPermit {
                            try {
                                group.copy(lists = runInterruptible(Dispatchers.IO) { options(group.link) })
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG, "No pude leer ${group.link}", e)
                                group.copy(lists = emptyList(), error = explain(e))
                            }
                        }
                        _add.update { state ->
                            // Las listas enlazadas van marcadas; las de canales y búsquedas, a elegir.
                            val mark = if (group.link is YouTubeLink.ListLink) {
                                done.lists.orEmpty().map { it.id }.filterNot(::isSaved)
                            } else emptyList()
                            state.copy(
                                groups = state.groups.toMutableList().also { it[i] = done },
                                selected = state.selected + mark,
                            )
                        }
                    }
                }
            }
            _add.update { it.copy(searching = false) }
        }
    }

    private fun options(link: YouTubeLink): List<Option> = when (link) {
        is YouTubeLink.ListLink -> {
            val preview = YouTube.preview(link.id)
            listOf(Option(link.id, preview.title, link.label, count = preview.count, preview = preview))
        }
        is YouTubeLink.ChannelLink -> YouTube.channelLists(link.url).map { Option(it.id, it.title, count = it.count) }
        is YouTubeLink.SearchLink ->
            YouTube.searchLists(link.query).map { Option(it.id, it.title, author = it.author, count = it.count) }
        is YouTubeLink.OtherLink -> emptyList()
    }

    private fun isSaved(id: String) = playlists.value.any { it.id == id }

    fun toggle(id: String) {
        if (_add.value.progress != null) return
        _add.update { it.copy(selected = if (id in it.selected) it.selected - id else it.selected + id, error = null) }
    }

    /** Importa las marcadas, una detrás de otra. Las que fallan se quedan marcadas para reintentar. */
    private fun importSelected(onDone: (String) -> Unit) {
        val state = _add.value
        val chosen = state.groups.flatMap { it.lists.orEmpty() }.distinctBy { it.id }.filter { it.id in state.selected }
        if (chosen.isEmpty() || state.progress != null) return
        // Si aún estaba buscando en algún enlace, se deja de buscar.
        job?.cancel()
        _add.update {
            it.copy(imported = 0, progress = "", error = null, searching = false, groups = it.groups.filter { g -> g.lists != null })
        }
        job = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val saved = mutableListOf<String>()
            val failed = mutableListOf<String>()
            var lastError = ""
            chosen.forEachIndexed { i, option ->
                val name = option.customTitle ?: option.title
                fun progress(songs: Int) = _add.update {
                    if (it.progress == null) it
                    else it.copy(progress = "Importando ${i + 1} de ${chosen.size} · $name" + if (songs > 0) " · $songs" else "")
                }
                progress(0)
                try {
                    val list = runInterruptible(Dispatchers.IO) {
                        // Con la hora un poco menor cada vez, quedan en el orden del texto.
                        YouTube.import(option.preview ?: YouTube.preview(option.id), now - i, ::progress)
                    }
                    if (list.tracks.isEmpty()) {
                        lastError = "No tiene canciones que se puedan poner."
                        failed += name
                    } else {
                        store.save(list.copy(customTitle = option.customTitle?.takeIf { it != list.youTubeTitle }))
                        saved += list.id
                        _add.update { it.copy(selected = it.selected - option.id) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "No pude importar ${option.id}", e)
                    lastError = explain(e)
                    failed += name
                }
            }
            if (saved.isNotEmpty()) {
                _message.value = if (saved.size == 1) "1 lista añadida" else "${saved.size} listas añadidas"
            }
            if (failed.isEmpty()) {
                _add.value = AddState()
                saved.singleOrNull()?.let(onDone)
            } else {
                _add.update {
                    it.copy(
                        imported = null, progress = null,
                        error = "No he podido importar: ${failed.joinToString(", ")}. $lastError",
                    )
                }
            }
        }
    }

    /** Importa lo encontrado; si es una sola lista, al acabar llama a [onDone] con su id. */
    fun import(onDone: (String) -> Unit) {
        if (_add.value.groups.isNotEmpty()) {
            importSelected(onDone)
            return
        }
        val preview = _add.value.preview ?: return
        if (_add.value.imported != null) return
        _add.update { it.copy(imported = 0, error = null) }
        job = viewModelScope.launch {
            try {
                val list = runInterruptible(Dispatchers.IO) {
                    YouTube.import(preview, System.currentTimeMillis()) { n ->
                        _add.update { if (it.imported != null) it.copy(imported = n) else it }
                    }
                }
                if (list.tracks.isEmpty()) {
                    _add.update { it.copy(imported = null, error = "La lista no tiene canciones que se puedan poner.") }
                    return@launch
                }
                store.save(list)
                if (preview.count > YouTube.MAX_TRACKS) {
                    _message.value = "La lista es muy larga: he importado las primeras ${YouTube.MAX_TRACKS} canciones."
                }
                _add.value = AddState()
                onDone(list.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No pude importar ${preview.id}", e)
                _add.update { it.copy(imported = null, error = explain(e)) }
            }
        }
    }

    /** Busca en YouTube al dejar de escribir. Si se pega un enlace, abre «Añadir listas» con él. */
    fun setQuery(text: String) {
        // Pegado de golpe: al teclear un enlace letra a letra no debe saltar a medias.
        val pasted = text.length - _search.value.query.length > 5
        if (pasted && YouTubeLink.findAll(text).isNotEmpty()) {
            setQuery("")
            openAdd(text)
            return
        }
        _search.update { it.copy(query = text) }
        runSearch(wait = 600)
    }

    /** Listas o canciones. */
    fun setSongsMode(songs: Boolean) {
        if (_search.value.songsMode == songs) return
        _search.update { it.copy(songsMode = songs) }
        runSearch(wait = 0)
    }

    private fun runSearch(wait: Long) {
        searchJob?.cancel()
        val state = _search.value
        val query = state.query.trim()
        val songs = state.songsMode
        if (query.isEmpty() || (if (songs) state.songsFor else state.resultsFor) == query) {
            _search.update { it.copy(searching = false, error = null) }
            return
        }
        _search.update {
            if (songs) it.copy(searching = true, error = null, songs = null, songsFor = null)
            else it.copy(searching = true, error = null, results = null, resultsFor = null)
        }
        searchJob = viewModelScope.launch {
            delay(wait)
            try {
                if (songs) {
                    val found = runInterruptible(Dispatchers.IO) { YouTube.searchSongs(query) }
                    _search.update { it.copy(searching = false, songs = found, songsFor = query) }
                } else {
                    val found = runInterruptible(Dispatchers.IO) { YouTube.searchLists(query) }
                    _search.update { it.copy(searching = false, results = found, resultsFor = query) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No pude buscar", e)
                _search.update { it.copy(searching = false, error = explainSearch(e)) }
            }
        }
    }

    /** Repite la búsqueda que ha fallado. */
    fun retrySearch() = runSearch(wait = 0)

    /** Prepara las canciones encontradas como cola, para ponerlas sin guardarlas. Devuelve su id. */
    fun songQueue(): String {
        val state = _search.value
        store.setTemporary(Playlist(Playlists.SEARCH_ID, "Búsqueda: ${state.songsFor.orEmpty()}", state.songs.orEmpty(), 0))
        return Playlists.SEARCH_ID
    }

    /** Canción para la que está abierta la ventana «Añadir a…». */
    private val _picking = MutableStateFlow<Track?>(null)
    val picking: StateFlow<Track?> = _picking.asStateFlow()

    fun pick(track: Track?) {
        _picking.value = track
    }

    fun addToList(list: Playlist, track: Track) {
        _picking.value = null
        viewModelScope.launch {
            _message.value = if (store.addTrack(list.id, track)) "Añadida a «${list.title}»"
            else "Ya estaba en «${list.title}»"
        }
    }

    /** Crea una lista tuya; con [track], ya la lleva dentro. */
    fun createList(name: String, track: Track?) {
        _picking.value = null
        viewModelScope.launch {
            val list = store.create(name)
            if (track != null) store.addTrack(list.id, track)
            _message.value = if (track != null) "Lista «${list.title}» creada con «${track.title}»"
            else "Lista «${list.title}» creada"
        }
    }

    fun removeFromList(list: Playlist, track: Track) {
        viewModelScope.launch {
            store.removeTrack(list.id, track.videoId)
            _message.value = "Quitada de «${list.title}»"
        }
    }

    /** Enseña las primeras canciones de una lista encontrada; con null, vuelve a los resultados. */
    fun peek(list: YouTube.Found?) {
        peekJob?.cancel()
        _search.update { it.copy(peek = list?.let(::Peek)) }
        if (list == null) return
        peekJob = viewModelScope.launch {
            val peek = try {
                Peek(list, runInterruptible(Dispatchers.IO) { YouTube.preview(list.id).also { it.firstTracks } })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No pude leer ${list.id}", e)
                Peek(list, error = explain(e))
            }
            _search.update { it.copy(peek = peek) }
        }
    }

    /** Añade una lista encontrada con el buscador. */
    fun addFound(found: YouTube.Found) {
        if (found.id in _search.value.adding || isSaved(found.id)) return
        _search.update { it.copy(adding = it.adding + found.id) }
        val ready = _search.value.peek?.preview?.takeIf { it.id == found.id }
        viewModelScope.launch {
            _message.value = try {
                val list = addGate.withPermit {
                    runInterruptible(Dispatchers.IO) {
                        YouTube.import(ready ?: YouTube.preview(found.id), System.currentTimeMillis())
                    }
                }
                if (list.tracks.isEmpty()) {
                    "«${found.title}» no tiene canciones que se puedan poner."
                } else {
                    store.save(list)
                    "«${list.title}» añadida · ${songCount(list.tracks.size)}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No pude añadir ${found.id}", e)
                explain(e)
            } finally {
                _search.update { it.copy(adding = it.adding - found.id) }
            }
        }
    }

    private fun explainSearch(e: Exception): String = when (e) {
        is ReCaptchaException, is IOException -> explain(e)
        else -> "No he podido buscar en YouTube. Inténtalo más tarde."
    }

    /** Vuelve a leer la lista de YouTube (canciones nuevas o quitadas). */
    fun refresh(list: Playlist) {
        if (_refreshing.value != null) return
        _refreshing.value = list.id
        viewModelScope.launch {
            _message.value = try {
                val updated = runInterruptible(Dispatchers.IO) {
                    YouTube.import(YouTube.preview(list.id), list.addedAt)
                }
                if (updated.tracks.isEmpty()) {
                    "YouTube no ha devuelto canciones. Dejo la lista como estaba."
                } else {
                    store.save(updated)
                    "Lista actualizada: ${songCount(updated.tracks.size)}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No pude actualizar ${list.id}", e)
                explain(e)
            } finally {
                _refreshing.value = null
            }
        }
    }

    fun rename(list: Playlist, name: String) {
        viewModelScope.launch {
            try {
                store.rename(list.id, name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No pude cambiar el nombre de ${list.id}", e)
                _message.value = "No se ha podido guardar el nombre."
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch { store.delete(id) }
    }

    fun messageShown() {
        _message.value = null
    }

    private fun explain(e: Exception): String = when (e) {
        is ContentNotAvailableException -> "YouTube no deja ver esta lista. Comprueba que sea pública u oculta, no privada."
        is ReCaptchaException -> "YouTube pide esperar un poco. Inténtalo más tarde."
        is IOException -> "No hay conexión con YouTube. Inténtalo de nuevo."
        else -> "No he podido leer la lista. Comprueba que sea pública u oculta; si lo es, puede que YouTube haya cambiado algo."
    }

    private companion object {
        const val TAG = "PlaylistsViewModel"
    }
}

fun songCount(n: Int): String = if (n == 1) "1 canción" else "$n canciones"
