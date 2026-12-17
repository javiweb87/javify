package com.javi.javify.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder

/**
 * Cliente mínimo de Radio Browser (https://www.radio-browser.info), un directorio
 * libre y gratuito de radios por internet. No necesita clave de API.
 */
object RadioBrowserApi {

    private const val USER_AGENT = "Javify/0.8"
    private val fallbackServers = listOf(
        "de1.api.radio-browser.info",
        "de2.api.radio-browser.info",
        "fi1.api.radio-browser.info",
    )

    @Volatile
    private var workingServer: String? = null

    /** Servidores según la recomendación oficial: DNS de all.api.radio-browser.info. */
    private fun servers(): List<String> {
        val fromDns = runCatching {
            InetAddress.getAllByName("all.api.radio-browser.info")
                .map { it.canonicalHostName }
                .filter { it.endsWith("radio-browser.info") }
                .distinct()
                .shuffled()
        }.getOrDefault(emptyList())
        return (listOfNotNull(workingServer) + fromDns + fallbackServers).distinct()
    }

    suspend fun stationsByTag(tag: String, limit: Int = 40): List<Station> =
        search(tag = tag, limit = limit)

    /**
     * Busca emisoras combinando etiqueta, país (código ISO, p. ej. "ES") y nombre.
     * Cualquiera puede ir vacío; las más escuchadas van primero.
     */
    suspend fun search(
        tag: String? = null,
        countryCode: String? = null,
        name: String? = null,
        limit: Int = 40,
    ): List<Station> =
        withContext(Dispatchers.IO) {
            val path = if (countryCode == null && name.isNullOrBlank() && tag != null) {
                "bytag/${enc(tag)}?"
            } else {
                buildString {
                    append("search?")
                    tag?.let { append("tag=${enc(it)}&") }
                    countryCode?.let { append("countrycode=${enc(it)}&") }
                    name?.takeIf { it.isNotBlank() }?.let { append("name=${enc(it.trim())}&") }
                }
            }
            var lastError: Exception? = null
            for (host in servers()) {
                try {
                    val result = fetch(host, path, limit)
                    workingServer = host
                    return@withContext result
                } catch (e: Exception) {
                    lastError = e
                }
            }
            throw lastError ?: IOException("No hay servidores disponibles")
        }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun fetch(host: String, path: String, limit: Int): List<Station> {
        val url = URL(
            "https://$host/json/stations/$path" +
                "hidebroken=true&order=clickcount&reverse=true&limit=$limit"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode} en $host")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return parse(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(json: String): List<Station> {
        val array = JSONArray(json)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.getJSONObject(i)
            val streamUrl = o.optString("url_resolved").ifBlank { o.optString("url") }
            if (streamUrl.isBlank()) return@mapNotNull null
            Station(
                id = o.optString("stationuuid", streamUrl),
                name = o.optString("name").trim().ifBlank { "Sin nombre" },
                streamUrl = streamUrl,
                faviconUrl = o.optString("favicon").ifBlank { null },
                country = o.optString("countrycode").ifBlank { null },
                tags = o.optString("tags").ifBlank { null },
                codec = o.optString("codec").ifBlank { null },
                bitrate = o.optInt("bitrate", 0),
            )
        }
    }
}
