package com.javi.javify.data

import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** No se pudo conseguir el audio de [videoId]. Con [unavailable], YouTube dice que ya no se puede ver. */
class YouTubeException(
    val videoId: String,
    val unavailable: Boolean,
    cause: Throwable?,
) : IOException("YouTube $videoId: ${cause?.message}", cause)

/**
 * Lee listas públicas (u ocultas, con el enlace) de YouTube y encuentra el audio de cada canción
 * con NewPipeExtractor, sin iniciar sesión. Todo aquí bloquea: hay que llamarlo fuera del hilo principal.
 */
object YouTube {

    const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    /** Tope por lista, para que la cola del reproductor no se haga enorme. */
    const val MAX_TRACKS = 1000

    /** Audio de una canción. [key] identifica el formato: al renovar hay que seguir con el mismo. */
    data class Audio(val url: String, val key: String, val time: Long)

    /** Lo que se enseña antes de importar. [info] ya trae la primera página de canciones. */
    class Preview(val id: String, val title: String, val count: Long, internal val info: PlaylistInfo) {
        val firstTracks: List<Track> by lazy { info.relatedItems.mapNotNull(::track).distinctBy { it.videoId } }
    }

    private val ready by lazy { NewPipe.init(HttpDownloader) }
    private val cache = ConcurrentHashMap<String, Audio>()
    private val locks = ConcurrentHashMap<String, Any>()

    /** Las mezclas automáticas (RD…) no son listas de verdad: cambian para cada persona. */
    fun isMix(id: String) = id.startsWith("RD")

    fun preview(id: String): Preview {
        ready
        val info = PlaylistInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/playlist?list=$id")
        return Preview(id, info.name, info.streamCount, info)
    }

    /** Una lista encontrada en un canal o en una búsqueda. [count] es 0 si YouTube no lo dice. */
    data class Found(val id: String, val title: String, val author: String?, val count: Long)

    /** Las listas públicas de un canal (la primera página, unas 30). */
    fun channelLists(url: String): List<Found> {
        ready
        val tab = ChannelInfo.getInfo(ServiceList.YouTube, url).tabs
            .firstOrNull { ChannelTabs.PLAYLISTS in it.contentFilters } ?: return emptyList()
        return found(ChannelTabInfo.getInfo(ServiceList.YouTube, tab).relatedItems)
    }

    /** Las primeras listas (unas 20) que salen al buscar [query]. */
    fun searchLists(query: String): List<Found> {
        ready
        val handler = ServiceList.YouTube.searchQHFactory
            .fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.PLAYLISTS), "")
        return found(SearchInfo.getInfo(ServiceList.YouTube, handler).relatedItems)
    }

    /** Canciones que salen al buscar [query] (las de YouTube Music; si no hay, vídeos). */
    fun searchSongs(query: String): List<Track> {
        ready
        fun search(filter: String): List<Track> {
            val handler = ServiceList.YouTube.searchQHFactory.fromQuery(query, listOf(filter), "")
            return SearchInfo.getInfo(ServiceList.YouTube, handler).relatedItems
                .filterIsInstance<StreamInfoItem>().mapNotNull(::track).distinctBy { it.videoId }
        }
        return search(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS)
            .ifEmpty { search(YoutubeSearchQueryHandlerFactory.VIDEOS) }
    }

    private fun found(items: List<InfoItem>): List<Found> =
        items.filterIsInstance<PlaylistInfoItem>().mapNotNull { item ->
            val id = Regex("[?&]list=([A-Za-z0-9_-]{10,})").find(item.url)?.groupValues?.get(1)
            if (id == null || isMix(id)) null
            else Found(id, item.name, item.uploaderName?.ifBlank { null }, item.streamCount.coerceAtLeast(0))
        }.distinctBy { it.id }

    private fun track(item: StreamInfoItem): Track? {
        val videoId = videoId(item.url) ?: return null
        // Los canales automáticos de los artistas se llaman «Artista - Topic».
        val artist = item.uploaderName?.removeSuffix(" - Topic")?.ifBlank { null }
        return Track(videoId, item.name, artist, item.duration)
    }

    /** Carga todas las páginas (de 100 en 100). */
    fun import(preview: Preview, addedAt: Long, onProgress: (Int) -> Unit = {}): Playlist {
        val tracks = LinkedHashMap<String, Track>()
        fun add(items: List<StreamInfoItem>) {
            items.forEach { item ->
                val track = track(item) ?: return@forEach
                tracks.getOrPut(track.videoId) { track }
            }
            onProgress(tracks.size)
        }
        add(preview.info.relatedItems)
        var next = preview.info.nextPage
        while (next != null && tracks.size < MAX_TRACKS) {
            if (Thread.interrupted()) throw InterruptedIOException()
            val page = PlaylistInfo.getMoreItems(ServiceList.YouTube, preview.info.url, next)
            add(page.items)
            next = page.nextPage
        }
        return Playlist(preview.id, preview.title, tracks.values.take(MAX_TRACKS), addedAt)
    }

    /**
     * Dirección del audio. Caduca a las pocas horas y a veces YouTube la corta antes:
     * en ese caso se pide otra pasando en [failed] la que ha fallado.
     */
    @Throws(YouTubeException::class, InterruptedIOException::class)
    fun audio(videoId: String, failed: Audio? = null): Audio {
        ready
        return synchronized(locks.getOrPut(videoId) { Any() }) {
            val cached = cache[videoId]
            val fresh = cached != null && System.currentTimeMillis() - cached.time < URL_LIFE_MS
            if (fresh && cached!!.url != failed?.url) return cached
            try {
                extract(videoId, failed?.key).also { cache[videoId] = it }
            } catch (e: InterruptedIOException) {
                // Un timeout también es InterruptedIOException: solo es una cancelación si el hilo lo dice.
                if (Thread.currentThread().isInterrupted) throw e
                throw YouTubeException(videoId, unavailable = false, e)
            } catch (e: ContentNotAvailableException) {
                throw YouTubeException(videoId, unavailable = true, e)
            } catch (e: Exception) {
                throw YouTubeException(videoId, unavailable = false, e)
            }
        }
    }

    private fun extract(videoId: String, key: String?): Audio {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val m4a = info.audioStreams.filter { it.isUrl && it.format == MediaFormat.M4A }
        val stream = if (key != null) {
            m4a.firstOrNull { it.key() == key } ?: throw IOException("Ya no está el formato $key")
        } else {
            // Algunos vídeos traen el audio doblado a otros idiomas: se prefiere el original.
            val original = m4a.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
            original.ifEmpty { m4a }.maxByOrNull { it.averageBitrate } ?: throw IOException("Sin audio M4A")
        }
        return Audio(stream.content, stream.key(), System.currentTimeMillis())
    }

    private fun AudioStream.key() = "$itag/${audioTrackId.orEmpty()}"

    private fun videoId(url: String): String? =
        Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)

    private const val URL_LIFE_MS = 4 * 60 * 60 * 1000L

    /** Las peticiones de NewPipeExtractor, con la conexión HTTP de Android. */
    private object HttpDownloader : Downloader() {
        override fun execute(request: Request): Response {
            val connection = URL(request.url()).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.requestMethod = request.httpMethod()
                connection.setRequestProperty("User-Agent", USER_AGENT)
                request.headers().forEach { (name, values) ->
                    values.forEachIndexed { i, value ->
                        if (i == 0) connection.setRequestProperty(name, value)
                        else connection.addRequestProperty(name, value)
                    }
                }
                request.dataToSend()?.let { body ->
                    connection.doOutput = true
                    connection.setFixedLengthStreamingMode(body.size)
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                if (code == 429) throw ReCaptchaException("YouTube pide esperar", request.url())
                val stream = if (code >= 400) connection.errorStream else connection.inputStream
                val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                val headers = connection.headerFields.filterKeys { it != null }
                return Response(code, connection.responseMessage, headers, text, connection.url.toString())
            } finally {
                connection.disconnect()
            }
        }
    }
}
