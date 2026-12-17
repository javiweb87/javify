package com.javi.javify.playback

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.extractor.metadata.icy.IcyInfo
import com.javi.javify.data.History
import com.javi.javify.data.PlayedSong
import com.javi.javify.data.Playlists
import com.javi.javify.data.YouTubeException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import com.google.android.gms.cast.framework.CastContext
import com.javi.javify.alarm.AlarmRinger

/**
 * Servicio de reproducción: mantiene la música sonando con la pantalla apagada
 * y muestra la notificación con controles (Media3 la crea automáticamente).
 *
 * Tiene dos reproductores: ExoPlayer (este móvil) y CastPlayer (Chromecast / altavoz Google).
 * Al conectar o desconectar un dispositivo Cast, la emisora pasa de uno a otro sin cortes de mando.
 */
class PlaybackService : MediaLibraryService(), AlarmRinger.Host {

    private var session: MediaLibrarySession? = null
    private lateinit var localPlayer: ExoPlayer
    private var castPlayer: CastPlayer? = null

    /** Última emisora pedida, para poder moverla entre móvil y Cast. */
    private var lastItem: MediaItem? = null
    private var castWasPlaying = false

    /** Cola completa cuando suena una lista (vacía con una radio). Al Cast se le pasa por tandas. */
    private var queue: List<MediaItem> = emptyList()
    /** Por dónde iba el Cast, para seguir en el móvil si se desconecta de golpe. */
    private var castTrackId: String? = null
    private var castPosition = 0L
    private val relay by lazy { CastRelay(this) }
    /** Canciones seguidas que han fallado sin que ninguna llegue a sonar. */
    private var failedInARow = 0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val history by lazy { History(this) }
    /** Última canción apuntada, para no repetirla con cada aviso del reproductor. */
    private var lastSong: String? = null

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val releaseIfPaused = Runnable {
        if (!localPlayer.playWhenReady && localPlayer.playbackState != Player.STATE_IDLE &&
            !AlarmRinger.isRinging
        ) localPlayer.stop()
    }

    override fun onCreate() {
        super.onCreate()
        // Muchas radios redirigen de http a https (o al revés): hay que seguir esos saltos.
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("Javify")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        localPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    YouTubeDataSource.RoutingFactory(DefaultDataSource.Factory(this, http))
                ).setLoadErrorHandlingPolicy(YouTubeDataSource.ErrorPolicy())
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pausa al quitar los cascos
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        // Cast necesita Google Play Services; si no están, la app sigue funcionando sin él.
        castPlayer = runCatching { CastPlayer(CastContext.getSharedInstance(this)) }
            .onFailure { Log.w(TAG, "Cast no disponible", it) }
            .getOrNull()

        val castSessionActive = castPlayer?.isCastSessionAvailable == true
        val startPlayer: Player = if (castSessionActive) castPlayer!! else localPlayer

        // Sesión «biblioteca»: además de los mandos normales, Android Auto puede navegar
        // por Favoritas, Recientes y las secciones (ver AutoLibrary).
        val library = AutoLibrary(this, scope) { mediaSession, items, start ->
            items.lastOrNull()?.let { lastItem = it }
            queue = if (TrackId.parse(items.firstOrNull()?.mediaId) != null) items else emptyList()
            failedInARow = 0
            // Si eliges otra emisora mientras suena la alarma, la alarma se da por atendida.
            AlarmRinger.stop(keepPlaying = true)
            itemsFor(mediaSession.player, items, start)
        }
        session = MediaLibrarySession.Builder(this, startPlayer, library).build()
        // Recordamos si en el Cast sonaba algo, para seguir (o no) en el móvil al desconectar.
        castPlayer?.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (castPlayer?.isCastSessionAvailable == true) castWasPlaying = playWhenReady
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = feedCast()
        })
        castPlayer?.setSessionAvailabilityListener(object : SessionAvailabilityListener {
            override fun onCastSessionAvailable() {
                castPlayer?.let { switchTo(it) }
            }

            override fun onCastSessionUnavailable() = switchTo(localPlayer)
        })

        // Canción que suena (metadatos ICY StreamTitle): solo llegan al reproductor del móvil.
        // Media3 no los pasa al título por su cuenta, así que lo hacemos aquí.
        localPlayer.addListener(object : Player.Listener {
            override fun onMetadata(metadata: Metadata) {
                for (i in 0 until metadata.length()) {
                    val entry = metadata.get(i)
                    if (entry is IcyInfo) onIcyTitle(entry.title)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                lastSong = null
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) failedInARow = 0
            }

            override fun onPlayerError(error: PlaybackException) = skipBrokenTrack(error)

            // En pausa mucho rato, se suelta la conexión con la radio (y su memoria).
            // Al darle a play se vuelve a conectar al directo.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                handler.removeCallbacks(releaseIfPaused)
                if (!playWhenReady) handler.postDelayed(releaseIfPaused, PAUSE_RELEASE_MS)
            }
        })

        SleepTimer.attach { session?.player }
        AlarmRinger.attach(this)
    }

    /**
     * La radio ha dicho qué suena: se apunta en el historial y se pone como título
     * («canción / emisora»), que es lo que leen la app, la notificación y la pantalla de bloqueo.
     * Si deja de enviarlo, se vuelve a «emisora / país · estilo».
     */
    private fun onIcyTitle(raw: String?) {
        val item = localPlayer.currentMediaItem ?: return
        val meta = item.mediaMetadata
        val station = meta.station?.toString() ?: return
        val song = songTitle(raw, station)

        if (song != null && song != lastSong) {
            val entry = PlayedSong(
                title = song,
                stationId = item.mediaId,
                stationName = station,
                faviconUrl = meta.artworkUri?.toString(),
                time = System.currentTimeMillis(),
            )
            scope.launch { runCatching { history.addSong(entry) } }
        }
        lastSong = song

        val title = song ?: station
        val artist = if (song != null) station else meta.extras?.getString(EXTRA_INFO)
        if (meta.title?.toString() == title && meta.artist?.toString() == artist) return
        val updated = item.buildUpon()
            .setMediaMetadata(meta.buildUpon().setTitle(title).setArtist(artist).build())
            .build()
        // Solo cambian los datos, no la dirección: Media3 lo aplica sin cortar el sonido.
        runCatching { localPlayer.replaceMediaItem(localPlayer.currentMediaItemIndex, updated) }
            .onFailure { Log.w(TAG, "No pude actualizar la canción", it) }
    }

    /**
     * Una canción de la lista no se puede poner: se pasa a la siguiente. Si fallan varias seguidas
     * (YouTube ha cambiado algo, por ejemplo) se para, en vez de recorrer la lista entera.
     */
    private fun skipBrokenTrack(error: PlaybackException) {
        if (AlarmRinger.isRinging) return
        val cause = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<YouTubeException>().firstOrNull() ?: return
        Log.w(TAG, "No puedo poner ${cause.videoId} (no disponible: ${cause.unavailable})", cause)
        if (cause.unavailable) Playlists.get(this).markUnavailable(cause.videoId)
        else if (!isOnline()) return
        failedInARow++
        if (failedInARow > if (cause.unavailable) MAX_UNAVAILABLE else MAX_FAILED) return
        // El fallo puede ser de la siguiente, que se carga un poco antes de acabar la actual.
        val broken = (localPlayer.currentMediaItemIndex until localPlayer.mediaItemCount).firstOrNull {
            TrackId.parse(localPlayer.getMediaItemAt(it).mediaId)?.videoId == cause.videoId
        } ?: return
        if (broken + 1 >= localPlayer.mediaItemCount) return
        localPlayer.seekTo(broken + 1, 0)
        localPlayer.prepare()
    }

    private fun isOnline(): Boolean {
        val manager = getSystemService(android.net.ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_ALARM) {
            // Sin la app abierta nadie ha conectado con la sesión: la añadimos para que
            // Media3 muestre sus controles en la notificación.
            session?.let { addSession(it) }
            AlarmRinger.ring()
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    // --- AlarmRinger.Host ---
    override val context: Context get() = this

    override fun useLocalPlayer(): ExoPlayer {
        switchTo(localPlayer)
        return localPlayer
    }

    override fun startAlarmForeground(id: Int, notification: Notification) {
        ServiceCompat.startForeground(
            this, id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
    }

    override fun stopAlarmForeground() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun showMediaNotification() {
        val s = session ?: return
        super.onUpdateNotification(s, s.player.playWhenReady)
    }

    /**
     * Mientras suena la alarma, su aviso (con pantalla completa, Posponer y Detener) es el del
     * servicio. Si Media3 pusiera el suyo, Android cancelaría el de la alarma al cambiar de id.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (AlarmRinger.isRinging) return
        super.onUpdateNotification(session, startInForegroundRequired)
    }

    /** Pasa la emisora actual al reproductor indicado (móvil ↔ Cast). */
    private fun switchTo(target: Player) {
        val s = session ?: return
        val previous = s.player
        if (previous === target) return

        // Una lista: viaja la cola, por la misma canción y el mismo segundo.
        val trackId = previous.currentMediaItem?.mediaId ?: castTrackId.takeIf { previous === castPlayer }
        val queueIndex = if (TrackId.parse(trackId) == null) -1 else queue.indexOfFirst { it.mediaId == trackId }
        val queuePosition = if (previous.currentMediaItem != null) previous.currentPosition else castPosition

        // La canción no viaja al Chromecast (allí no llegan los títulos): vuelve a «emisora».
        val item = (previous.currentMediaItem ?: lastItem)?.let { it ->
            val station = it.mediaMetadata.station ?: return@let it
            it.buildUpon().setMediaMetadata(
                it.mediaMetadata.buildUpon()
                    .setTitle(station)
                    .setArtist(it.mediaMetadata.extras?.getString(EXTRA_INFO))
                    .build()
            ).build()
        }
        lastSong = null
        // Al desconectar el Cast, su estado ya puede estar vacío: si sonaba algo, seguimos aquí.
        val keepPlaying = if (previous === castPlayer) castWasPlaying else previous.playWhenReady
        if (target === castPlayer) castWasPlaying = keepPlaying

        previous.stop()
        previous.clearMediaItems()
        // Al salir del móvil, dejamos el volumen como estaba por si el temporizador lo bajó.
        if (previous === localPlayer) localPlayer.volume = 1f

        s.player = target
        if (target === localPlayer) relay.stop()
        if (queueIndex >= 0) {
            val start = itemsFor(target, queue, queueIndex, queuePosition)
            target.setMediaItems(start.mediaItems, start.startIndex, start.startPositionMs)
            target.playWhenReady = keepPlaying
            target.prepare()
        } else if (item != null) {
            target.setMediaItem(adaptFor(target, item))
            target.playWhenReady = keepPlaying
            target.prepare()
        }
    }

    /** Prepara los elementos para el reproductor: en el Cast, una lista va por tandas. */
    private fun itemsFor(
        player: Player,
        items: List<MediaItem>,
        start: Int,
        position: Long = C.TIME_UNSET,
    ): MediaSession.MediaItemsWithStartPosition {
        val window = if (player === castPlayer && queue.isNotEmpty()) {
            startCastTracking()
            items.drop(start).take(CAST_BATCH)
        } else items
        return MediaSession.MediaItemsWithStartPosition(
            window.map { adaptFor(player, it) },
            if (window === items) start else 0,
            position,
        )
    }

    /** Los mensajes al Chromecast tienen un tamaño máximo: se le añaden canciones según avanza. */
    private fun feedCast() {
        val cast = castPlayer ?: return
        if (session?.player !== cast || queue.isEmpty() || cast.mediaItemCount == 0) return
        if (cast.mediaItemCount - cast.currentMediaItemIndex > CAST_MARGIN) return
        val lastId = cast.getMediaItemAt(cast.mediaItemCount - 1).mediaId
        val index = queue.indexOfFirst { it.mediaId == lastId }
        if (index < 0) return
        val more = queue.drop(index + 1).take(CAST_BATCH).map { adaptFor(cast, it) }
        if (more.isNotEmpty()) cast.addMediaItems(more)
    }

    private var castTracking: Job? = null

    private fun startCastTracking() {
        if (castTracking?.isActive == true) return
        castTracking = scope.launch {
            do {
                castPlayer?.currentMediaItem?.let {
                    castTrackId = it.mediaId
                    castPosition = castPlayer?.currentPosition ?: 0
                }
                delay(2_000)
            } while (session?.player === castPlayer && queue.isNotEmpty())
        }
    }

    /**
     * El receptor de Google necesita saber el tipo de audio; ExoPlayer lo detecta solo
     * (y es mejor no forzarlo, porque algunas radios declaran mal el códec).
     */
    private fun adaptFor(player: Player, item: MediaItem): MediaItem {
        if (player !== castPlayer || item.localConfiguration == null) return item
        TrackId.parse(item.mediaId)?.let { track ->
            val url = relay.urlFor(track.videoId) ?: return item
            return item.buildUpon().setUri(url).setMimeType("audio/mp4").build()
        }
        val mime = item.requestMetadata.extras?.getString(EXTRA_MIME) ?: "audio/mpeg"
        return item.buildUpon().setMimeType(mime).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        // Cerrar Javify desde la multitarea apaga la radio (pasar a otra app no la para).
        // Excepción: una alarma sonando no se corta por esto.
        if (AlarmRinger.isRinging) return
        session?.player?.run {
            stop()
            clearMediaItems()
        }
        stopSelf()
    }

    override fun onDestroy() {
        SleepTimer.detach()
        AlarmRinger.detach()
        scope.cancel()
        handler.removeCallbacks(releaseIfPaused)
        castPlayer?.setSessionAvailabilityListener(null)
        castPlayer?.release()
        relay.release()
        localPlayer.release()
        session?.release()
        session = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PlaybackService"
        const val EXTRA_MIME = "javify.mime"
        const val EXTRA_INFO = "javify.info"
        private const val PAUSE_RELEASE_MS = 10 * 60 * 1000L
        private const val MAX_FAILED = 3
        private const val MAX_UNAVAILABLE = 20
        private const val CAST_BATCH = 20
        private const val CAST_MARGIN = 5

        /**
         * Título de canción útil a partir de los metadatos ICY, o null si la radio no lo envía
         * (o envía solo su propio nombre o algo vacío como " - ").
         */
        fun songTitle(raw: CharSequence?, station: String?): String? {
            val t = raw?.toString()?.trim()?.trim('-', ' ', '|')?.trim() ?: return null
            if (t.length < 3 || t.none { it.isLetterOrDigit() }) return null
            if (station != null && (t.equals(station, ignoreCase = true) ||
                    station.endsWith(t, ignoreCase = true))) return null
            return t
        }
        const val ACTION_ALARM = "com.javi.javify.ALARM"
    }
}
