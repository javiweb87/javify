package com.javi.javify.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javi.javify.data.Playlist
import com.javi.javify.data.Playlists
import com.javi.javify.data.YouTube
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException

/** Importar, actualizar y borrar listas de YouTube. */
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
    )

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

    private var job: Job? = null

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
        val id = YouTube.playlistId(text)
        if (id == null || YouTube.isMix(id)) {
            _add.update {
                it.copy(
                    error = if (id == null) "Ese enlace no es de una lista de YouTube."
                    else "Es una mezcla automática de YouTube, no una lista guardada."
                )
            }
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

    /** Importa la lista encontrada y, al acabar, llama a [onDone] con su id. */
    fun import(onDone: (String) -> Unit) {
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
