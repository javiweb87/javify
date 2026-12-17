package com.javi.javify.alarm

import android.content.Context
import com.javi.javify.data.Station
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * La alarma de Javify: a qué hora, qué días y con qué emisora.
 * [days] vacío = suena una sola vez (y luego se desactiva).
 * [station] null = solo el tono de alarma.
 */
data class AlarmConfig(
    val enabled: Boolean = false,
    val hour: Int = 7,
    val minute: Int = 30,
    val days: Set<DayOfWeek> = emptySet(),
    val station: Station? = null,
    /** Hora (epoch ms) de un "posponer" pendiente, o 0. */
    val snoozeAt: Long = 0L,
) {
    /** Próxima vez que debe sonar, o null si está apagada. */
    fun nextTrigger(now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
        val snooze = snoozeAt.takeIf { it > now.toInstant().toEpochMilli() }
            ?.let { ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), now.zone) }
        val regular = if (enabled) nextRegular(now) else null
        return listOfNotNull(snooze, regular).minOrNull()
    }

    private fun nextRegular(now: ZonedDateTime): ZonedDateTime {
        val time = LocalTime.of(hour, minute)
        for (offset in 0..7) {
            val date = now.toLocalDate().plusDays(offset.toLong())
            val candidate = ZonedDateTime.of(LocalDateTime.of(date, time), now.zone)
            if (!candidate.isAfter(now)) continue
            if (days.isEmpty() || date.dayOfWeek in days) return candidate
        }
        // No debería llegar aquí, pero por si acaso: mañana a esa hora.
        return ZonedDateTime.of(LocalDateTime.of(now.toLocalDate().plusDays(1), time), ZoneId.systemDefault())
    }
}

/** Guarda la alarma en el móvil (SharedPreferences: se lee al instante, también al reiniciar). */
object AlarmStore {
    private const val PREFS = "alarm"
    private val _config = MutableStateFlow(AlarmConfig())
    val config: StateFlow<AlarmConfig> = _config.asStateFlow()
    private var loaded = false

    fun get(context: Context): AlarmConfig {
        if (!loaded) {
            _config.value = read(context)
            loaded = true
        }
        return _config.value
    }

    fun save(context: Context, config: AlarmConfig) {
        _config.value = config
        loaded = true
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", config.enabled)
            .putInt("hour", config.hour)
            .putInt("minute", config.minute)
            .putString("days", config.days.joinToString(",") { it.value.toString() })
            .putString("station", config.station?.let(::encode))
            .putLong("snoozeAt", config.snoozeAt)
            .apply()
    }

    private fun read(context: Context): AlarmConfig {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AlarmConfig(
            enabled = p.getBoolean("enabled", false),
            hour = p.getInt("hour", 7),
            minute = p.getInt("minute", 30),
            days = p.getString("days", "").orEmpty().split(",")
                .mapNotNull { it.toIntOrNull()?.let(DayOfWeek::of) }.toSet(),
            station = p.getString("station", null)?.let(::decode),
            snoozeAt = p.getLong("snoozeAt", 0L),
        )
    }

    private fun encode(s: Station): String = JSONObject()
        .put("id", s.id)
        .put("name", s.name)
        .put("streamUrl", s.streamUrl)
        .put("faviconUrl", s.faviconUrl)
        .put("country", s.country)
        .put("tags", s.tags)
        .put("codec", s.codec)
        .put("bitrate", s.bitrate)
        .toString()

    private fun decode(json: String): Station? = runCatching {
        val o = JSONObject(json)
        fun opt(key: String) = if (o.isNull(key)) null else o.optString(key).takeIf { it.isNotBlank() }
        Station(
            id = o.getString("id"),
            name = o.getString("name"),
            streamUrl = o.getString("streamUrl"),
            faviconUrl = opt("faviconUrl"),
            country = opt("country"),
            tags = opt("tags"),
            codec = opt("codec"),
            bitrate = o.optInt("bitrate", 0),
        )
    }.getOrNull()
}
