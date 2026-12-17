package com.javi.javify.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.javi.javify.data.Station
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Conecta la interfaz con PlaybackService y expone el estado del reproductor. */
class PlayerConnection(context: Context) {

    /** Canción de una lista que está puesta. */
    data class TrackInfo(
        val id: TrackId,
        val title: String,
        val artist: String?,
        val playlistName: String,
    )

    data class State(
        val stationId: String? = null,
        val stationName: String? = null,
        val nowPlaying: String? = null,
        val isPlaying: Boolean = false,
        val isBuffering: Boolean = false,
        val error: String? = null,
        /** Suena en un Chromecast / altavoz Google en vez de en el móvil. */
        val isRemote: Boolean = false,
        /** Con una lista, la canción actual; null si suena una radio. */
        val track: TrackInfo? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var controller: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)
    }

    private val future = MediaController.Builder(
        context,
        SessionToken(context, ComponentName(context, PlaybackService::class.java)),
    ).buildAsync()

    init {
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()?.also {
                it.addListener(listener)
                sync(it)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun sync(player: Player) {
        val item = player.currentMediaItem
        val track = TrackId.parse(item?.mediaId)?.let { id ->
            val meta = item!!.mediaMetadata
            TrackInfo(id, meta.title?.toString().orEmpty(), meta.artist?.toString(), meta.albumTitle?.toString().orEmpty())
        }
        val stationName = if (track != null) track.title else item?.mediaMetadata?.station?.toString()
        // Muchas radios envían el título de la canción (metadatos ICY).
        val title = player.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() && it != stationName }
        _state.value = State(
            stationId = item?.mediaId,
            stationName = stationName,
            nowPlaying = title,
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            error = player.playerError?.let {
                if (track != null) "No se pudo reproducir la canción. Comprueba la conexión o prueba otra."
                else "No se pudo reproducir esta emisora. Prueba otra."
            },
            track = track,
            isRemote = player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE,
        )
    }

    fun play(station: Station) {
        val c = controller ?: return
        c.setMediaItem(stationMediaItem(station))
        c.prepare()
        c.play()
    }

    /** Pone una lista, empezando por [videoId] si se indica. */
    fun playPlaylist(playlistId: String, videoId: String? = null, shuffle: Boolean = false) {
        val c = controller ?: return
        c.setMediaItem(playlistRequest(playlistId, videoId, shuffle))
        c.prepare()
        c.play()
    }

    /** Canción siguiente o anterior de la lista. */
    fun skipTrack(delta: Int) {
        val c = controller ?: return
        if (delta > 0) c.seekToNextMediaItem() else c.seekToPrevious()
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
    }

    /** Posición y duración en milisegundos (0 si aún no se sabe). */
    fun progress(): Pair<Long, Long> {
        val c = controller ?: return 0L to 0L
        return c.currentPosition.coerceAtLeast(0) to c.duration.coerceAtLeast(0)
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            // Una radio en directo: al reanudar volvemos al punto en vivo.
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            // (En Cast, el receptor ya se encarga del directo.)
            // Una canción, en cambio, sigue por donde iba (o vuelve a empezar la lista si se acabó).
            if (_state.value.track != null) {
                if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0)
            } else if (!_state.value.isRemote) c.seekToDefaultPosition()
            c.play()
        }
    }

    fun release() {
        controller?.removeListener(listener)
        MediaController.releaseFuture(future)
        controller = null
    }
}
