package com.javi.javify.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.javi.javify.MainActivity

/** Programa la alarma con AlarmManager.setAlarmClock: exacta, despierta al móvil y sale en la barra de estado. */
object AlarmScheduler {

    /** Android 12+ puede exigir el permiso de "alarmas y recordatorios". */
    fun canSchedule(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Guarda la configuración y (re)programa o cancela la alarma. */
    fun apply(context: Context, config: AlarmConfig) {
        AlarmStore.save(context, config)
        reschedule(context)
    }

    fun reschedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val fire = firePendingIntent(context)
        am.cancel(fire)
        val next = AlarmStore.get(context).nextTrigger() ?: return
        if (!canSchedule(context)) return
        val show = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(next.toInstant().toEpochMilli(), show), fire)
    }

    /** Posponer: vuelve a sonar dentro de [minutes] minutos. */
    fun snooze(context: Context, minutes: Int = SNOOZE_MIN) {
        val config = AlarmStore.get(context)
        apply(context, config.copy(snoozeAt = System.currentTimeMillis() + minutes * 60_000L))
    }

    /** Prueba: la alarma de verdad (con la emisora elegida) dentro de unos segundos. */
    fun test(context: Context, seconds: Int = 10) {
        val config = AlarmStore.get(context)
        apply(context, config.copy(snoozeAt = System.currentTimeMillis() + seconds * 1_000L))
    }

    private fun firePendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    const val SNOOZE_MIN = 10
}
