package com.javi.javify.alarm

import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.javi.javify.R
import com.javi.javify.ui.JavifyTheme
import com.javi.javify.ui.WidePulse
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Pantalla de la alarma: aparece sobre la pantalla de bloqueo y enciende la pantalla. */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            JavifyTheme(darkTheme = true) {
                val ringing by AlarmRinger.state.collectAsStateWithLifecycle()
                // Si la alarma ya no suena (parada desde la notificación, o sola), cerramos.
                LaunchedEffect(ringing) { if (ringing == null) finish() }
                ringing?.let {
                    AlarmScreen(
                        ringing = it,
                        onSnooze = { AlarmRinger.snooze() },
                        onStop = { AlarmRinger.stop(keepPlaying = false) },
                        onKeepListening = ::keepListening,
                    )
                }
            }
        }
    }

    /** Para la alarma pero deja la radio sonando, y desbloquea para abrir Javify. */
    private fun keepListening() {
        AlarmRinger.stop(keepPlaying = true)
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, null)
        startActivity(
            packageManager.getLaunchIntentForPackage(packageName)
                ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }
}

@Composable
private fun AlarmScreen(
    ringing: AlarmRinger.Ringing,
    onSnooze: () -> Unit,
    onStop: () -> Unit,
    onKeepListening: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(1_000)
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_pulso_logo), null, Modifier.size(32.dp))
            Spacer(Modifier.width(10.dp))
            Text("JAVIFY · ALARMA", style = MaterialTheme.typography.labelSmall, color = colors.primary)
        }
        Spacer(Modifier.height(40.dp))
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
            fontSize = 88.sp,
            fontWeight = FontWeight.Black,
            color = colors.onBackground,
        )
        Text(
            when (ringing.status) {
                AlarmRinger.Status.CONNECTING -> "Conectando con la radio…"
                AlarmRinger.Status.RADIO -> "Buenos días"
                AlarmRinger.Status.TONE ->
                    if (ringing.stationName != null) "La radio no responde: suena el tono" else "Tono de alarma"
            },
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (ringing.stationName != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                ringing.stationName,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))
        WidePulse(playing = true, modifier = Modifier.height(64.dp))

        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BigButton(Icons.Rounded.Snooze, "Posponer ${AlarmScheduler.SNOOZE_MIN} min", false, onSnooze, Modifier.weight(1f))
            BigButton(Icons.Rounded.AlarmOff, "Detener", true, onStop, Modifier.weight(1f))
        }
        if (ringing.status == AlarmRinger.Status.RADIO) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onKeepListening) { Text("Seguir escuchando la radio") }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun BigButton(
    icon: ImageVector,
    text: String,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val neon = Brush.horizontalGradient(listOf(colors.primary, colors.secondary))
    Box(
        modifier
            .height(96.dp)
            .clip(CircleShape)
            .background(if (accent) colors.primary.copy(alpha = 0.16f) else colors.surfaceVariant)
            .border(2.dp, if (accent) neon else SolidColor(colors.outline), CircleShape)
            .clickable(onClick = onClick)
            .fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = if (accent) colors.primary else colors.onSurface, modifier = Modifier.size(30.dp))
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        }
    }
}
