package com.javi.javify.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.javi.javify.playback.CastDevices
import com.javi.javify.playback.SleepTimer

/** Estado de Cast y temporizador que necesita la interfaz del reproductor. */
data class ExtrasUi(
    val cast: CastDevices.State = CastDevices.State(),
    val timer: SleepTimer.State = SleepTimer.State.Off,
)

class ExtrasActions(
    val onCastScan: (Boolean) -> Unit = {},
    val onCastConnect: (String) -> Unit = {},
    val onCastDisconnect: () -> Unit = {},
    val onTimer: (Int) -> Unit = {},
    val onTimerEndOfSong: () -> Unit = {},
    val onTimerCancel: () -> Unit = {},
)

/** "12:05" o "1:02:05". */
fun formatRemaining(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Texto corto del temporizador, o null si está apagado. */
fun timerLabel(timer: SleepTimer.State): String? = when (timer) {
    SleepTimer.State.Off -> null
    is SleepTimer.State.Countdown -> formatRemaining(timer.remainingMs)
    is SleepTimer.State.EndOfSong -> if (timer.fading) "Apagando…" else "Fin canción"
}

/** Botones de Cast y temporizador, en forma de píldora neón. */
@Composable
fun ExtrasRow(extras: ExtrasUi, onCast: () -> Unit, onTimer: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val cast = extras.cast
        NeonPill(
            icon = if (cast.connected != null) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
            text = cast.connected?.name ?: cast.connecting?.let { "Conectando…" } ?: "Emitir",
            active = cast.connected != null,
            busy = cast.connecting != null,
            onClick = onCast,
            modifier = Modifier.weight(1f),
        )
        val label = timerLabel(extras.timer)
        NeonPill(
            icon = Icons.Rounded.Bedtime,
            text = label ?: "Temporizador",
            active = label != null,
            busy = false,
            onClick = onTimer,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun NeonPill(
    icon: ImageVector,
    text: String,
    active: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val neon = Brush.horizontalGradient(listOf(colors.primary, colors.secondary))
    Row(
        modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(if (active) colors.primary.copy(alpha = 0.12f) else colors.surfaceVariant.copy(alpha = 0.6f))
            .border(1.5.dp, if (active) neon else SolidColor(colors.outline), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.primary)
        } else {
            Icon(icon, null, tint = if (active) colors.primary else colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text, style = MaterialTheme.typography.titleSmall,
            color = if (active) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Selector de dispositivo: este móvil o un Chromecast / altavoz de la wifi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(cast: CastDevices.State, actions: ExtrasActions, onDismiss: () -> Unit) {
    // Búsqueda activa solo mientras la hoja está abierta (gasta batería).
    DisposableEffect(Unit) {
        actions.onCastScan(true)
        onDispose { actions.onCastScan(false) }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("¿Dónde suena?", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Chromecast y altavoces Google conectados a tu misma wifi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            DeviceRow(
                icon = Icons.Rounded.PhoneAndroid,
                name = "Este móvil",
                description = null,
                selected = cast.connected == null && cast.connecting == null,
                busy = false,
            ) {
                if (cast.connected != null || cast.connecting != null) actions.onCastDisconnect()
                onDismiss()
            }
            cast.devices.forEach { device ->
                Spacer(Modifier.height(10.dp))
                DeviceRow(
                    icon = if (device.isSpeaker) Icons.Rounded.Speaker else Icons.Rounded.Tv,
                    name = device.name,
                    description = device.description,
                    selected = cast.connected?.id == device.id,
                    busy = cast.connecting?.id == device.id,
                ) {
                    if (cast.connected?.id != device.id) actions.onCastConnect(device.id)
                    onDismiss()
                }
            }

            Spacer(Modifier.height(16.dp))
            when {
                !cast.available -> Hint("Este móvil no tiene Google Play Services, así que no puede emitir.")
                cast.devices.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                    ScanDot()
                    Spacer(Modifier.width(10.dp))
                    Hint("Buscando dispositivos… Comprueba que estén encendidos y en tu wifi.")
                }
                else -> Hint("Algunas radios antiguas (solo http) pueden no sonar en el Chromecast.")
            }
        }
    }
}

@Composable
private fun DeviceRow(
    icon: ImageVector,
    name: String,
    description: String?,
    selected: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.primary.copy(alpha = 0.12f) else colors.surfaceVariant)
            .then(
                if (selected) Modifier.border(
                    1.5.dp, Brush.horizontalGradient(listOf(colors.primary, colors.secondary)), shape,
                ) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) colors.primary else colors.onSurfaceVariant, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (description != null) {
                Text(
                    description, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when {
            busy -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            selected -> Icon(Icons.Rounded.CheckCircle, "Seleccionado", tint = colors.secondary)
        }
    }
}

/** Temporizador de apagado: minutos fijos o "al acabar la canción". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    timer: SleepTimer.State,
    songKnown: Boolean,
    actions: ExtrasActions,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Temporizador", style = MaterialTheme.typography.headlineSmall)
            Text(
                "La música se apaga sola, bajando el volumen poco a poco.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (timer != SleepTimer.State.Off) {
                Spacer(Modifier.height(16.dp))
                ActiveTimer(timer, onCancel = {
                    actions.onTimerCancel()
                    onDismiss()
                })
            }

            Spacer(Modifier.height(16.dp))
            SleepTimer.OPTIONS_MIN.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { min ->
                        TimeTile("$min", "min", Modifier.weight(1f)) {
                            actions.onTimer(min)
                            onDismiss()
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(10.dp))
            }
            // Solo tiene sentido si la radio dice qué canción suena.
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .alpha(if (songKnown) 1f else 0.45f)
                    .clickable(enabled = songKnown) {
                        actions.onTimerEndOfSong()
                        onDismiss()
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Al acabar esta canción", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (songKnown) "Se apaga cuando termine"
                        else "Esta radio no dice qué canción suena",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveTimer(timer: SleepTimer.State, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.primary.copy(alpha = 0.12f))
            .border(1.5.dp, Brush.horizontalGradient(listOf(colors.primary, colors.secondary)), shape)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if ((timer as? SleepTimer.State.Countdown)?.fading == true || (timer as? SleepTimer.State.EndOfSong)?.fading == true)
                        "BAJANDO EL VOLUMEN" else "SE APAGA EN",
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                )
                Text(
                    when (timer) {
                        is SleepTimer.State.Countdown -> formatRemaining(timer.remainingMs)
                        else -> "Fin de la canción"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.primary,
                )
            }
            TextButton(onClick = onCancel) { Text("Cancelar") }
        }
        if (timer is SleepTimer.State.Countdown) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { timer.remainingMs.toFloat() / timer.totalMs },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                color = colors.secondary,
                trackColor = colors.outline.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun TimeTile(value: String, unit: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .height(76.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ScanDot() {
    val t = rememberInfiniteTransition(label = "scan")
    val a by t.animateFloat(1f, 0.2f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(10.dp).alpha(a).clip(CircleShape).background(MaterialTheme.colorScheme.secondary))
}
