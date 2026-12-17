package com.javi.javify.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.javi.javify.data.YouTubeException
import java.io.BufferedOutputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Pasa el audio de las canciones al Chromecast a través del móvil. Las direcciones de YouTube
 * pueden ir ligadas a quien las pide y a veces se cortan a mitad; así el Chromecast solo habla
 * con el móvil, que ya sabe renovarlas. Solo está abierto mientras se emite, y la dirección
 * lleva una clave aleatoria para que no la use nadie más de la wifi.
 */
@UnstableApi
class CastRelay(private val context: Context) {

    private val token = UUID.randomUUID().toString()
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "javify:cast").apply { setReferenceCounted(false) }
    @Suppress("DEPRECATION")
    private val wifiLock = context.applicationContext.getSystemService(WifiManager::class.java)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "javify:cast").apply { setReferenceCounted(false) }

    /** Dirección de una canción para el Chromecast, o null si el móvil no está en una wifi. */
    fun urlFor(videoId: String): String? {
        val ip = localIp() ?: return null
        val port = start() ?: return null
        return "http://$ip:$port/$token/$videoId.m4a"
    }

    private fun start(): Int? {
        server?.let { return it.localPort }
        val socket = runCatching { ServerSocket(0) }
            .onFailure { Log.w(TAG, "No pude abrir el puerto", it) }
            .getOrNull() ?: return null
        server = socket
        runCatching { wifiLock.acquire() }
        pool.execute {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute {
                    runCatching { client.use(::serve) }
                        .onFailure { Log.i(TAG, "Conexión cortada: ${it.message}") }
                }
            }
        }
        return socket.localPort
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        if (wifiLock.isHeld) wifiLock.release()
        if (wakeLock.isHeld) wakeLock.release()
    }

    fun release() {
        stop()
        pool.shutdownNow()
    }

    private fun serve(client: Socket) {
        client.soTimeout = 15_000
        val reader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val request = reader.readLine()?.split(" ") ?: return
        var range: String? = null
        while (true) {
            val line = reader.readLine() ?: return
            if (line.isEmpty()) break
            if (line.startsWith("Range:", ignoreCase = true)) range = line.substringAfter(':').trim()
        }
        val out = BufferedOutputStream(client.getOutputStream(), 64 * 1024)
        fun head(status: String, vararg headers: String) {
            val lines = listOf("HTTP/1.1 $status", "Access-Control-Allow-Origin: *", "Connection: close") + headers
            out.write((lines.joinToString("\r\n") + "\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
        }

        val method = request.getOrNull(0)
        val path = request.getOrNull(1).orEmpty().split("/")
        val videoId = path.getOrNull(2)?.removeSuffix(".m4a")
        if (method !in setOf("GET", "HEAD") || path.getOrNull(1) != token || videoId.isNullOrEmpty()) {
            head("404 Not Found", "Content-Length: 0")
            out.flush()
            return
        }
        // Mantiene el móvil despierto mientras el Chromecast va pidiendo audio.
        wakeLock.acquire(WAKE_MS)

        val bounds = range?.removePrefix("bytes=")?.split("-")
        val from = bounds?.getOrNull(0)?.toLongOrNull() ?: 0L
        val to = bounds?.getOrNull(1)?.toLongOrNull()
        val source = YouTubeDataSource()
        try {
            val length = try {
                source.open(
                    DataSpec.Builder()
                        .setUri(Uri.parse("${YouTubeDataSource.SCHEME}://v/$videoId"))
                        .setPosition(from)
                        .setLength(if (to != null) to - from + 1 else C.LENGTH_UNSET.toLong())
                        .build()
                )
            } catch (e: YouTubeException) {
                Log.w(TAG, "Sin audio para $videoId", e)
                head("404 Not Found", "Content-Length: 0")
                out.flush()
                return
            }
            val common = arrayOf("Content-Type: audio/mp4", "Accept-Ranges: bytes", "Content-Length: $length")
            if (range != null) {
                head(
                    "206 Partial Content", *common,
                    "Content-Range: bytes $from-${from + length - 1}/${source.totalBytes}",
                )
            } else {
                head("200 OK", *common)
            }
            if (method == "GET") {
                client.soTimeout = 0
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val n = source.read(buffer, 0, buffer.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    out.write(buffer, 0, n)
                }
            }
            out.flush()
        } finally {
            source.close()
        }
    }

    private fun localIp(): String? {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return manager.allNetworks.firstNotNullOfOrNull { network ->
            val caps = manager.getNetworkCapabilities(network) ?: return@firstNotNullOfOrNull null
            val local = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (!local || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@firstNotNullOfOrNull null
            manager.getLinkProperties(network)?.linkAddresses
                ?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress
        }
    }

    private companion object {
        const val TAG = "CastRelay"
        const val WAKE_MS = 15 * 60 * 1000L
    }
}
