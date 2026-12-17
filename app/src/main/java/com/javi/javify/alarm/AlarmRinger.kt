package com.javi.javify.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.javi.javify.R
import com.javi.javify.playback.stationMediaItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Hace sonar la alarma dentro de PlaybackService:
 * emisora con el volumen subiendo poco a poco y, si la radio no arranca
 * (sin internet, emisora caída…), el tono de alarma que va dentro de la app.
 */
object AlarmRinger {

    enum class Status { CONNECTING, RADIO, TONE }

    data class Ringing(val stationName: String?, val status: Status)

    /** Lo que el servicio de reproducción presta a la alarma. */
    interface Host {
        val context: Context
        /** Pasa la reproducción a este móvil (si estaba en un Chromecast) y devuelve el reproductor. */
        fun useLocalPlayer(): ExoPlayer
        fun startAlarmForeground(id: Int, notification: Notification)
        fun stopAlarmForeground()
        /** Devuelve la notificación de reproducción de siempre (la radio sigue sonando). */
        fun showMediaNotification()
    }

    private val _state = MutableStateFlow<Ringing?>(null)
    val state: StateFlow<Ringing?> = _state.asStateFlow()
    val isRinging: Boolean get() = _state.value != null

    private val scope = MainScope()
    private var host: Host? = null
    private var player: ExoPlayer? = null
    private val jobs = mutableListOf<Job>()

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val s = _state.value ?: return
            if (isPlaying && s.status == Status.CONNECTING) _state.value = s.copy(status = Status.RADIO)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (_state.value?.status != Status.TONE) playTone()
        }
    }

    fun attach(host: Host) {
        this.host = host
    }

    fun detach() {
        stop(keepPlaying = false)
        host = null
    }

    /** Empieza a sonar. Lo llama el servicio al recibir la alarma. */
    fun ring() {
        val h = host ?: return
        if (isRinging) stop(keepPlaying = false)
        val config = AlarmStore.get(h.context)
        val station = config.station

        h.startAlarmForeground(NOTIFICATION_ID, buildNotification(h.context, station?.name))

        val p = h.useLocalPlayer()
        player = p
        // Suena por el canal de alarma: se oye aunque el volumen multimedia esté a cero.
        // Media3 solo gestiona el foco de audio con USAGE_MEDIA/GAME: con alarma lo pedimos a mano.
        p.setAudioAttributes(ALARM_AUDIO, /* handleAudioFocus = */ false)
        requestAlarmFocus(h.context)
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.volume = START_VOLUME
        p.addListener(listener)
        _state.value = Ringing(station?.name, Status.CONNECTING)

        if (station == null) {
            playTone()
        } else {
            p.setMediaItem(stationMediaItem(station, withUri = true))
            p.prepare()
            p.play()
            // Si en 25 s la radio no ha empezado a sonar, tono de alarma.
            jobs += scope.launch {
                delay(RADIO_TIMEOUT_MS)
                if (_state.value?.status == Status.CONNECTING) playTone()
            }
        }

        // Volumen de casi nada a tope en un minuto.
        jobs += scope.launch {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                val t = ((SystemClock.elapsedRealtime() - start).toFloat() / RAMP_MS).coerceAtMost(1f)
                p.volume = START_VOLUME + (1f - START_VOLUME) * t * t
                if (t >= 1f) break
                delay(250)
            }
        }
        // Si nadie la para en media hora, se apaga sola.
        jobs += scope.launch {
            delay(AUTO_STOP_MS)
            stop(keepPlaying = false)
        }
    }

    private fun playTone() {
        val p = player ?: return
        val context = host?.context ?: return
        val uri = "android.resource://${context.packageName}/${R.raw.alarma}"
        p.setMediaItem(
            MediaItem.Builder()
                .setMediaId("javify-alarma")
                .setUri(uri)
                .setMediaMetadata(
                    MediaMetadata.Builder().setTitle("Alarma").setStation("Javify").build()
                )
                .build()
        )
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.prepare()
        p.play()
        _state.value = _state.value?.copy(status = Status.TONE)
    }

    /**
     * Para la alarma. Con [keepPlaying] la radio sigue sonando como siempre
     * (volumen y canal normales); el tono, en cambio, se apaga siempre.
     */
    fun stop(keepPlaying: Boolean) {
        val s = _state.value ?: return
        jobs.forEach { it.cancel() }
        jobs.clear()
        player?.let { p ->
            p.removeListener(listener)
            p.repeatMode = Player.REPEAT_MODE_OFF
            p.setAudioAttributes(MEDIA_AUDIO, true)
            p.volume = 1f
            if (!keepPlaying || s.status != Status.RADIO) {
                p.stop()
                p.clearMediaItems()
            }
        }
        player = null
        _state.value = null
        host?.let { abandonAlarmFocus(it.context) }
        host?.let { h ->
            if (!keepPlaying || s.status != Status.RADIO) h.stopAlarmForeground() else h.showMediaNotification()
            NotificationManagerCompat.from(h.context).cancel(NOTIFICATION_ID)
        }
    }

    private var focusRequest: AudioFocusRequest? = null

    /** Las demás apps se callan mientras suena la alarma. */
    private fun requestAlarmFocus(context: Context) {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { }
            .build()
        context.getSystemService(AudioManager::class.java).requestAudioFocus(request)
        focusRequest = request
    }

    private fun abandonAlarmFocus(context: Context) {
        focusRequest?.let { context.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    /** Para y vuelve a sonar dentro de 10 minutos. */
    fun snooze() {
        val context = host?.context ?: return
        stop(keepPlaying = false)
        AlarmScheduler.snooze(context)
    }

    @SuppressLint("MissingPermission")
    private fun buildNotification(context: Context, stationName: String?): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Alarma", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Alarma con tu emisora"
                    setSound(null, null) // el sonido lo pone la propia alarma
                }
            )
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val screen = PendingIntent.getActivity(
            context, 10,
            Intent(context, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            flags,
        )
        fun action(action: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, AlarmReceiver::class.java).setAction(action), flags,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Javify · Alarma")
            .setContentText(stationName?.let { "Sonando: $it" } ?: "Tono de alarma")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .addAction(0, "Posponer ${AlarmScheduler.SNOOZE_MIN} min", action(AlarmReceiver.ACTION_SNOOZE, 11))
            .addAction(0, "Detener", action(AlarmReceiver.ACTION_STOP, 12))
            .build()
    }

    /** ¿Puede Javify mostrar la alarma con aviso y a pantalla completa? */
    fun canNotify(context: Context): Boolean {
        val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (android.os.Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED)
        // Android 14 permite quitar a una app el permiso de pantalla completa.
        val fullScreen = android.os.Build.VERSION.SDK_INT < 34 ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        return enabled && fullScreen
    }

    const val NOTIFICATION_ID = 2001
    private const val CHANNEL_ID = "alarma"
    private const val START_VOLUME = 0.05f
    private const val RAMP_MS = 60_000f
    private const val RADIO_TIMEOUT_MS = 25_000L
    private const val AUTO_STOP_MS = 30 * 60_000L

    private val ALARM_AUDIO = AudioAttributes.Builder()
        .setUsage(C.USAGE_ALARM)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()
    val MEDIA_AUDIO: AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()
}
