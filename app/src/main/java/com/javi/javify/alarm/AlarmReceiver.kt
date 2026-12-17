package com.javi.javify.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.javi.javify.playback.PlaybackService

/**
 * - ACTION_FIRE: ha llegado la hora → arranca la reproducción en PlaybackService.
 * - Detener / Posponer desde la notificación.
 * - Reinicio del móvil, cambio de hora o actualización de la app → vuelve a programarla.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_FIRE -> fire(context)
            ACTION_STOP -> AlarmRinger.stop(keepPlaying = false)
            ACTION_SNOOZE -> AlarmRinger.snooze()
            else -> AlarmScheduler.reschedule(context) // arranque, hora cambiada, app actualizada
        }
    }

    private fun fire(context: Context) {
        val config = AlarmStore.get(context)
        val isSnooze = config.snoozeAt in 1..(System.currentTimeMillis() + 60_000L)
        if (!config.enabled && !isSnooze) return
        // Una alarma de "una vez" se apaga al sonar; las de días concretos siguen programadas.
        val next = config.copy(
            snoozeAt = 0L,
            enabled = if (isSnooze) config.enabled else config.enabled && config.days.isNotEmpty(),
        )
        AlarmScheduler.apply(context, next)

        // Las alarmas exactas permiten arrancar un servicio en primer plano desde segundo plano.
        ContextCompat.startForegroundService(
            context,
            Intent(context, PlaybackService::class.java).setAction(PlaybackService.ACTION_ALARM),
        )
    }

    companion object {
        const val ACTION_FIRE = "com.javi.javify.alarm.FIRE"
        const val ACTION_STOP = "com.javi.javify.alarm.STOP"
        const val ACTION_SNOOZE = "com.javi.javify.alarm.SNOOZE"
    }
}
