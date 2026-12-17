package com.javi.javify.playback

import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Temporizador de apagado. Vive junto al servicio de reproducción, así que sigue
 * contando aunque cierres la pantalla. Al final baja el volumen poco a poco y pausa.
 */
object SleepTimer {

    sealed interface State {
        data object Off : State
        /** Cuenta atrás de minutos. */
        data class Countdown(val remainingMs: Long, val totalMs: Long, val fading: Boolean) : State
        /** Espera a que cambie la canción (radios que envían el título). */
        data class EndOfSong(val fading: Boolean) : State
    }

    val OPTIONS_MIN = listOf(15, 30, 45, 60, 90)
    private const val FADE_MS = 30_000L       // bajada suave al final de la cuenta atrás
    private const val SONG_FADE_MS = 6_000L   // al cambiar de canción, más corta

    private val scope = MainScope()
    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null
    private var playerProvider: () -> Player? = { null }

    fun attach(provider: () -> Player?) {
        playerProvider = provider
    }

    fun detach() {
        cancel()
        playerProvider = { null }
    }

    fun start(minutes: Int) {
        cancel()
        val total = minutes * 60_000L
        val end = SystemClock.elapsedRealtime() + total
        job = scope.launch {
            while (true) {
                val remaining = end - SystemClock.elapsedRealtime()
                if (remaining <= FADE_MS) break
                _state.value = State.Countdown(remaining, total, fading = false)
                delay(minOf(1_000L, remaining - FADE_MS))
            }
            fadeAndPause(FADE_MS) { left -> State.Countdown(left, total, fading = true) }
            _state.value = State.Off
        }
    }

    fun startEndOfSong() {
        cancel()
        job = scope.launch {
            _state.value = State.EndOfSong(fading = false)
            var stationId: String? = null
            var baseline: String? = null
            while (true) {
                val player = playerProvider() ?: break
                val id = player.currentMediaItem?.mediaId
                val title = currentSong(player)
                if (TrackId.parse(id) != null) {
                    // Canción de una lista: se sabe cuándo acaba, así que se baja justo antes.
                    val left = player.duration - player.currentPosition
                    if (player.duration > 0 && left <= SONG_FADE_MS + 1_000) break
                    delay(500)
                    continue
                }
                if (id != stationId) {
                    // Cambiaste de emisora: empezamos a vigilar la canción de la nueva.
                    stationId = id
                    baseline = title
                } else if (baseline == null) {
                    baseline = title
                } else if (title != null && title != baseline) {
                    break
                }
                delay(1_000)
            }
            fadeAndPause(SONG_FADE_MS) { State.EndOfSong(fading = true) }
            _state.value = State.Off
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = State.Off
    }

    /** Título de la canción (metadatos ICY), ignorando el nombre de la emisora. */
    private fun currentSong(player: Player): String? {
        val station = player.currentMediaItem?.mediaMetadata?.station?.toString()
        return player.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() && it != station }
    }

    private suspend fun fadeAndPause(durationMs: Long, stateFor: (Long) -> State) {
        val player = playerProvider() ?: return
        // En el móvil bajamos el volumen; si el reproductor no lo permite (algunos Cast), solo pausamos.
        val canFade = player.isCommandAvailable(Player.COMMAND_SET_VOLUME) &&
            player.isCommandAvailable(Player.COMMAND_GET_VOLUME)
        val startVolume = if (canFade) player.volume else 1f
        val start = SystemClock.elapsedRealtime()
        try {
            while (true) {
                val left = durationMs - (SystemClock.elapsedRealtime() - start)
                if (left <= 0) break
                _state.value = stateFor(left)
                if (canFade) player.volume = startVolume * (left.toFloat() / durationMs)
                delay(100)
            }
            player.pause()
        } finally {
            // Dejamos el volumen como estaba para la próxima vez (también si se cancela).
            if (canFade) player.volume = startVolume
        }
    }
}
