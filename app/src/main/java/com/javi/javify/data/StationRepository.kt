package com.javi.javify.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class StationRepository(private val api: RadioBrowserApi = RadioBrowserApi) {

    /**
     * @param stations emisoras del género que cumplen los filtros.
     * @param others al buscar por nombre: coincidencias de otros géneros.
     */
    data class Result(
        val stations: List<Station>,
        val onlineError: String?,
        val others: List<Station> = emptyList(),
    )

    /**
     * Emisoras fijas del género + las que encuentre Radio Browser, sin duplicados.
     * [country] (código ISO, p. ej. "ES") y [query] (parte del nombre) son opcionales.
     */
    suspend fun load(genre: Genre, country: String? = null, query: String = ""): Result = coroutineScope {
        // Una sección de país (p. ej. «Radios de España») fija su país e ignora el filtro.
        @Suppress("NAME_SHADOWING")
        val country = genre.country ?: country
        val q = query.trim()
        val filtered = country != null || q.isNotEmpty()
        val limit = if (filtered) 60 else 40
        val calls = if (genre.country != null) {
            // Las más escuchadas del país (o las que coincidan con el nombre buscado).
            listOf(async { runCatching { api.search(countryCode = country, name = q, limit = 80) } })
        } else {
            genre.tags.map { tag ->
                async { runCatching { api.search(tag = tag, countryCode = country, name = q, limit = limit) } }
            }
        }
        // Al buscar por nombre, mira también fuera del género por si está en otro.
        val wide = if (q.length >= 2 && genre.country == null) {
            async { runCatching { api.search(countryCode = country, name = q, limit = 30) } }
        } else null
        val results = calls.awaitAll()
        val online = results.flatMap { it.getOrDefault(emptyList()) }.filterNot(::isNoise)
        val error = if (results.all { it.isFailure }) {
            results.first().exceptionOrNull()?.message ?: "Error de red"
        } else null

        val curated = genre.curated.filter { station ->
            (country == null || station.country.equals(country, ignoreCase = true)) &&
                (q.isEmpty() || station.name.contains(q, ignoreCase = true))
        }
        val seen = HashSet<String>()
        val merged = dedupe(curated + online, seen)
        val others = wide?.await()?.getOrDefault(emptyList())
            ?.filterNot(::isNoise)
            ?.let { dedupe(it, seen) }
            .orEmpty()
        Result(merged, error, others)
    }

    private fun dedupe(list: List<Station>, seen: HashSet<String>): List<Station> =
        list.filter { station ->
            val key = station.streamUrl.trimEnd('/').substringAfter("://").lowercase()
            seen.add(key) && seen.add(station.name.lowercase())
        }

    /**
     * Descarta lo que no encaja: emisoras navideñas que se cuelan en todas las
     * etiquetas y nombres kilométricos llenos de palabras clave (suelen ser spam).
     */
    private fun isNoise(station: Station): Boolean {
        val text = (station.name + " " + station.tags.orEmpty()).lowercase()
        return station.name.length > 60 || OFF_TOPIC.any { it in text }
    }

    private companion object {
        val OFF_TOPIC = listOf("christmas", "xmas", "navidad", "weihnacht", "noël")
    }
}
