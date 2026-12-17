package com.javi.javify.playback

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.javi.javify.data.YouTube
import com.javi.javify.data.YouTubeException
import java.io.IOException

/**
 * Lee el audio de direcciones «yt://v/ID». La dirección real se pide al abrir, y se descarga a
 * trozos: si YouTube corta a mitad (error 403), se pide otra y se sigue desde el mismo byte,
 * sin que se note.
 */
@UnstableApi
class YouTubeDataSource : BaseDataSource(/* isNetwork = */ true) {

    private val http = DefaultHttpDataSource.Factory()
        .setUserAgent(YouTube.USER_AGENT)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(15_000)
        .createDataSource()

    private var uri: Uri? = null
    private var videoId = ""
    private var audio: YouTube.Audio? = null
    private var position = 0L
    /** Primer byte que ya no hay que leer. */
    private var end = 0L
    private var chunkEnd = 0L
    private var httpOpen = false
    private var started = false

    /** Tamaño del archivo completo; se sabe tras abrir. */
    var totalBytes = -1L
        private set

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        videoId = checkNotNull(dataSpec.uri.lastPathSegment)
        audio = null
        totalBytes = -1
        position = dataSpec.position
        end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) Long.MAX_VALUE else position + dataSpec.length
        openChunk()
        end = minOf(end, totalBytes)
        started = true
        transferStarted(dataSpec)
        return (end - position).coerceAtLeast(0)
    }

    /** Abre el siguiente trozo, renovando la dirección si la actual ya no vale. */
    private fun openChunk() {
        closeHttp()
        var current = audio ?: YouTube.audio(videoId)
        var attempt = 0
        while (true) {
            if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException()
            try {
                val length = minOf(CHUNK, end - position)
                http.open(
                    DataSpec.Builder().setUri(current.url).setPosition(position).setLength(length).build()
                )
                httpOpen = true
                val total = totalFromHeaders() ?: throw IOException("Respuesta sin tamaño")
                if (totalBytes >= 0 && total != totalBytes) throw IOException("El audio ha cambiado")
                totalBytes = total
                chunkEnd = minOf(position + length, total)
                audio = current
                return
            } catch (e: IOException) {
                closeHttp()
                if (Thread.currentThread().isInterrupted) throw e
                val code = (e as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                if (++attempt > MAX_RENEWALS) throw YouTubeException(videoId, unavailable = false, e)
                Log.i(TAG, "Renuevo $videoId en el byte $position (http $code, intento $attempt)")
                if (attempt > 1) sleep(500L * attempt)
                current = YouTube.audio(videoId, failed = current)
            }
        }
    }

    private fun sleep(ms: Long) = try {
        Thread.sleep(ms)
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        throw java.io.InterruptedIOException()
    }

    private fun totalFromHeaders(): Long? = http.responseHeaders.entries
        .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
        ?.value?.firstOrNull()?.substringAfterLast('/')?.toLongOrNull()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position >= end) return C.RESULT_END_OF_INPUT
        var failures = 0
        while (true) {
            if (!httpOpen || position >= chunkEnd) openChunk()
            val wanted = minOf(length.toLong(), chunkEnd - position, end - position).toInt()
            val read = try {
                http.read(buffer, offset, wanted)
            } catch (e: IOException) {
                if (Thread.currentThread().isInterrupted || ++failures > MAX_RENEWALS) throw e
                closeHttp() // conexión cortada: se abre otra desde el mismo byte
                continue
            }
            if (read > 0) {
                position += read
                bytesTransferred(read)
                return read
            }
            if (++failures > MAX_RENEWALS) throw YouTubeException(videoId, false, IOException("Audio incompleto"))
            closeHttp()
        }
    }

    override fun getUri(): Uri? = uri

    private fun closeHttp() {
        if (httpOpen) runCatching { http.close() }
        httpOpen = false
    }

    override fun close() {
        closeHttp()
        uri = null
        if (started) {
            started = false
            transferEnded()
        }
    }

    /** Las canciones van por [YouTubeDataSource]; las radios, por donde siempre. */
    class RoutingFactory(private val radio: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = Routing(radio.createDataSource())
    }

    private class Routing(private val radio: DataSource) : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            radio.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val source = if (dataSpec.uri.scheme == SCHEME) {
                YouTubeDataSource().also { yt -> listeners.forEach(yt::addTransferListener) }
            } else radio
            active = source
            return source.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int) = active!!.read(buffer, offset, length)
        override fun getUri(): Uri? = active?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()
        override fun close() {
            active?.close()
            active = null
        }
    }

    /** Si la canción no está disponible no sirve de nada reintentar: mejor saltarla cuanto antes. */
    class ErrorPolicy : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
            if (info.exception is YouTubeException) C.TIME_UNSET else super.getRetryDelayMsFor(info)
    }

    companion object {
        const val SCHEME = "yt"
        private const val TAG = "YouTubeDataSource"
        private const val CHUNK = 512 * 1024L
        private const val MAX_RENEWALS = 6
    }
}
