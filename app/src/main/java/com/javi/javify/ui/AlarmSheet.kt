package com.javi.javify.ui

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.javi.javify.alarm.AlarmConfig
import com.javi.javify.alarm.AlarmRinger
import com.javi.javify.alarm.AlarmScheduler
import com.javi.javify.data.Station
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val ES = Locale.forLanguageTag("es-ES")
private val DAY_LETTERS = listOf("L", "M", "X", "J", "V", "S", "D")
private val WEEKDAYS = (1..5).map(DayOfWeek::of).toSet()

/** Configurar la alarma: hora, días y emisora. Cada cambio se guarda al momento. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmSheet(
    config: AlarmConfig,
    favorites: List<Station>,
    current: Station?,
    onChange: (AlarmConfig) -> Unit,
    onTest: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var showTime by remember { mutableStateOf(false) }
    // Se recalcula al volver de Ajustes, por si diste algún permiso.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val warnings = remember(resumes) { alarmWarnings(context) }

    // Emisoras que se pueden elegir: tus favoritas, la que suena y la ya elegida.
    val choices = remember(favorites, current, config.station) {
        (listOfNotNull(config.station, current) + favorites).distinctBy { it.id }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Alarma", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        nextLabel(config),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (config.enabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = config.enabled, onCheckedChange = { onChange(config.copy(enabled = it, snoozeAt = 0L)) })
            }

            Spacer(Modifier.height(16.dp))
            TimeDisplay(config, onClick = { showTime = true })

            Spacer(Modifier.height(16.dp))
            Text(daysLabel(config.days), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                DayOfWeek.values().forEachIndexed { i, day ->
                    DayDot(DAY_LETTERS[i], day in config.days) {
                        val days = if (day in config.days) config.days - day else config.days + day
                        onChange(config.copy(days = days, enabled = true))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text("CON QUÉ TE DESPIERTAS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            choices.forEach { station ->
                ChoiceRow(
                    selected = config.station?.id == station.id,
                    title = station.name,
                    subtitle = if (station.id == current?.id) "Sonando ahora" else "Favorita",
                    cover = { StationCover(station.name, station.faviconUrl, Modifier.size(40.dp), corner = 10.dp) },
                ) { onChange(config.copy(station = station, enabled = true)) }
                Spacer(Modifier.height(8.dp))
            }
            ChoiceRow(
                selected = config.station == null,
                title = "Solo tono de alarma",
                subtitle = "Sin radio",
                cover = { IconCover(Icons.Rounded.NotificationsActive) },
            ) { onChange(config.copy(station = null, enabled = true)) }
            if (favorites.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Hint("Marca emisoras con ♥ para poder elegirlas aquí.")
            }
            Spacer(Modifier.height(8.dp))
            Hint("Empieza bajito y sube en un minuto. Si no hay internet o la radio falla, suena el tono.")

            warnings.forEach { w ->
                Spacer(Modifier.height(12.dp))
                WarningCard(w.text, w.button) { w.intent?.let { context.startActivity(it) } }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onTest, modifier = Modifier.fillMaxWidth()) {
                Text("Probar: sonará en 10 segundos")
            }
        }
    }

    if (showTime) {
        val state = rememberTimePickerState(config.hour, config.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = {
                    onChange(config.copy(hour = state.hour, minute = state.minute, enabled = true, snoozeAt = 0L))
                    showTime = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancelar") } },
            text = { TimePicker(state) },
        )
    }
}

@Composable
private fun TimeDisplay(config: AlarmConfig, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (config.enabled) colors.primary.copy(alpha = 0.10f) else colors.surfaceVariant)
            .then(
                if (config.enabled) Modifier.border(1.5.dp, Brush.horizontalGradient(listOf(colors.primary, colors.secondary)), shape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "%02d:%02d".format(config.hour, config.minute),
            fontSize = 64.sp,
            fontWeight = FontWeight.Black,
            color = if (config.enabled) colors.primary else colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun DayDot(letter: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = MaterialTheme.typography.titleSmall, color = if (selected) colors.onPrimary else colors.onSurfaceVariant)
    }
}

@Composable
private fun ChoiceRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    cover: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else colors.surfaceVariant)
            .then(
                if (selected) Modifier.border(1.5.dp, Brush.horizontalGradient(listOf(colors.primary, colors.secondary)), shape)
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Rounded.CheckCircle, "Elegida", tint = colors.secondary)
    }
}

@Composable
private fun IconCover(icon: ImageVector) {
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
}

@Composable
private fun WarningCard(text: String, button: String?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.secondaryContainer)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.WarningAmber, null, tint = colors.onSecondaryContainer)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer, modifier = Modifier.weight(1f))
        if (button != null) TextButton(onClick = onClick) { Text(button) }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun daysLabel(days: Set<DayOfWeek>): String = when {
    days.isEmpty() -> "UNA SOLA VEZ"
    days.size == 7 -> "TODOS LOS DÍAS"
    days == WEEKDAYS -> "DE LUNES A VIERNES"
    days == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> "FINES DE SEMANA"
    else -> days.sorted().joinToString(", ") { it.getDisplayName(TextStyle.SHORT, ES) }.uppercase(ES)
}

/** "Sonará mañana a las 07:30 · dentro de 9 h 5 min" */
fun nextLabel(config: AlarmConfig, now: ZonedDateTime = ZonedDateTime.now()): String {
    val next = config.nextTrigger(now) ?: return "Desactivada"
    val day = when (next.toLocalDate()) {
        now.toLocalDate() -> "hoy"
        now.toLocalDate().plusDays(1) -> "mañana"
        else -> "el " + next.dayOfWeek.getDisplayName(TextStyle.FULL, ES)
    }
    val totalMin = (Duration.between(now, next).seconds + 59) / 60
    val h = totalMin / 60
    val m = totalMin % 60
    val inText = if (h > 0) "$h h $m min" else "$m min"
    return "Sonará $day a las ${next.format(DateTimeFormatter.ofPattern("HH:mm"))} · dentro de $inText"
}

private class Warning(val text: String, val button: String?, val intent: Intent?)

private fun alarmWarnings(context: Context): List<Warning> = buildList {
    val pkg = Uri.parse("package:${context.packageName}")
    if (!AlarmScheduler.canSchedule(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(Warning(
            "Android no deja a Javify programar alarmas exactas.", "Permitir",
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg),
        ))
    }
    if (!AlarmRinger.canNotify(context)) {
        val intent = if (Build.VERSION.SDK_INT >= 34 &&
            context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
        ) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        add(Warning("Sin notificaciones no verás la alarma con el móvil bloqueado.", "Activar", intent))
    }
    val audio = context.getSystemService(AudioManager::class.java)
    if (audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
        add(Warning("El volumen de alarma del móvil está a cero.", null, null))
    }
}
