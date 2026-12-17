package com.javi.javify.data

import java.net.URLDecoder

/** Un enlace de YouTube encontrado en un texto. [label] es el título que llevaba escrito al lado o encima. */
sealed interface YouTubeLink {
    val label: String?

    data class ListLink(val id: String, override val label: String?) : YouTubeLink
    /** Un canal: se ofrecen sus listas públicas. */
    data class ChannelLink(val url: String, override val label: String?) : YouTubeLink
    /** Una búsqueda: se ofrecen las listas que encuentra. */
    data class SearchLink(val query: String, override val label: String?) : YouTubeLink
    /** Vídeos sueltos, mezclas automáticas… */
    data class OtherLink(val isMix: Boolean, override val label: String?) : YouTubeLink

    companion object {
        private val URL = Regex(
            "(?:https?://)?(?:[a-z]+\\.)?(?:youtube\\.com|youtu\\.be)/[^\\s<>\"«»]*", RegexOption.IGNORE_CASE,
        )
        private val LIST_ID = Regex("[?&]list=([A-Za-z0-9_-]{10,})")
        private val QUERY = Regex("[?&](?:q|search_query)=([^&#]+)")
        private val CHANNEL = Regex("^(@[^/?#]+|(?:channel|c|user)/[^/?#]+)", RegexOption.IGNORE_CASE)

        /** Todos los enlaces de [text], en orden y sin repetir. */
        fun findAll(text: String): List<YouTubeLink> {
            val found = mutableListOf<YouTubeLink>()
            var title: String? = null
            text.lines().forEach { line ->
                val links = URL.findAll(line).toList()
                if (links.isEmpty()) {
                    if (line.isNotBlank()) title = clean(line)
                    return@forEach
                }
                links.forEachIndexed { i, match ->
                    val from = if (i == 0) 0 else links[i - 1].range.last + 1
                    val before = clean(line.substring(from, match.range.first))
                    found += parse(match.value.trimEnd('.', ',', ';', ')', ']'), before ?: title)
                    // Un título vale para un solo enlace.
                    title = null
                }
            }
            return found.distinctBy {
                when (it) {
                    is ListLink -> it.id
                    is ChannelLink -> it.url
                    is SearchLink -> it.query
                    is OtherLink -> it
                }
            }
        }

        private fun clean(text: String): String? =
            text.trim().trim('-', '•', '*', '·', ':', ' ', '\t').take(80).trim().ifEmpty { null }

        private fun parse(url: String, label: String?): YouTubeLink {
            LIST_ID.find(url)?.groupValues?.get(1)?.let { id ->
                return if (YouTube.isMix(id)) OtherLink(isMix = true, label) else ListLink(id, label)
            }
            val path = url.substringAfter("://").substringAfter('/')
            CHANNEL.find(path)?.let { return ChannelLink("https://www.youtube.com/${it.value}", label) }
            if (path.startsWith("search") || path.startsWith("results")) {
                val query = QUERY.find(url)?.groupValues?.get(1)
                    ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.trim()
                if (!query.isNullOrEmpty()) return SearchLink(query, label)
            }
            return OtherLink(isMix = false, label)
        }
    }
}