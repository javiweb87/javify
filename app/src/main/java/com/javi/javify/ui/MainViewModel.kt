package com.javi.javify.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.javi.javify.data.Countries
import com.javi.javify.data.Genre
import com.javi.javify.data.Station
import com.javi.javify.data.StationRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MainViewModel : ViewModel() {

    data class UiState(
        val genre: Genre = Genre.LOFI,
        val stations: List<Station> = emptyList(),
        val loading: Boolean = true,
        val error: String? = null,
        /** País del filtro rápido (código ISO) o null para todos. */
        val country: String? = null,
        /** Países que ofrecer como filtro: España primero y luego los que más emisoras tienen. */
        val countries: List<String> = listOf(Countries.SPAIN),
        /** Texto del buscador por nombre. */
        val query: String = "",
        /** Coincidencias del buscador en otros géneros. */
        val others: List<Station> = emptyList(),
    ) {
        /** País del filtro aplicado: las secciones de un país ignoran el filtro rápido. */
        val activeCountry: String? get() = if (genre.country != null) null else country
        val filtered: Boolean get() = activeCountry != null || query.isNotBlank()
    }

    private val repository = StationRepository()
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()
    private var loadJob: Job? = null
    private var started = false
    /** Países de cada género, calculados en la última carga sin filtros. */
    private val countriesByGenre = HashMap<Genre, List<String>>()

    /** Primera carga con el último género y país guardados. Ignora llamadas repetidas (p. ej. al girar). */
    fun start(genre: Genre, country: String? = null) {
        if (started) return
        started = true
        _ui.update { it.copy(country = country) }
        load(genre)
    }

    /**
     * Cambia de género (o recarga el actual). Al cambiar, se vacían el buscador y el filtro
     * de país, para que se vean todas las emisoras del estilo nuevo.
     */
    fun load(genre: Genre = _ui.value.genre) {
        started = true
        val changed = genre != _ui.value.genre
        // Al cambiar de género, vacía la lista para no mezclar emisoras.
        _ui.update {
            it.copy(
                genre = genre,
                stations = if (changed) emptyList() else it.stations,
                query = if (changed) "" else it.query,
                country = if (changed) null else it.country,
                others = if (changed) emptyList() else it.others,
            )
        }
        fetch()
    }

    fun setCountry(code: String?) {
        if (code == _ui.value.country) return
        _ui.update { it.copy(country = code, stations = emptyList(), others = emptyList()) }
        fetch()
    }

    /** El buscador espera a que dejes de escribir un momento antes de preguntar. */
    fun setQuery(text: String) {
        if (text == _ui.value.query) return
        _ui.update { it.copy(query = text) }
        fetch(debounceMs = 450)
    }

    private fun fetch(debounceMs: Long = 0) {
        loadJob?.cancel()
        _ui.update { it.copy(loading = true, error = null) }
        loadJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            val state = _ui.value
            val result = repository.load(state.genre, state.country, state.query)
            if (!state.filtered && result.onlineError == null) {
                countriesByGenre[state.genre] = Countries.top(result.stations)
            }
            _ui.update {
                val known = countriesByGenre[it.genre] ?: listOf(Countries.SPAIN)
                it.copy(
                    stations = result.stations,
                    others = result.others,
                    countries = (known + listOfNotNull(it.country)).distinct(),
                    loading = false,
                    error = result.onlineError?.let {
                        "No pude cargar más emisoras de internet. Muestro las fijas."
                    },
                )
            }
        }
    }
}
