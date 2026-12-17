package com.javi.javify.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.javi.javify.data.Genre
import com.javi.javify.data.Station
import com.javi.javify.playback.PlayerConnection

/** Pantalla de reproducción a pantalla completa. */
@Composable
fun NowPlayingScreen(
    player: PlayerConnection.State,
    station: Station?,
    genre: Genre,
    /** Lista de la que viene la emisora (favoritas, recientes) o null si es una sección. */
    listLabel: String?,
    isFavorite: Boolean,
    onToggleFavorite: (Station) -> Unit,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    extras: ExtrasUi = ExtrasUi(),
    actions: ExtrasActions = ExtrasActions(),
    playlistActions: PlaylistActions = PlaylistActions(),
) {
    var showCast by remember { mutableStateOf(false) }
    var showTimer by remember { mutableStateOf(false) }
    val name = player.stationName ?: station?.name ?: ""
    val tint = coverColors(name).first()
    val bg = MaterialTheme.colorScheme.background

    Box(
        Modifier
            .fillMaxSize()
            .background(bg)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.45f), bg), endY = 1600f))
            // Que los toques no atraviesen a la lista de debajo.
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Cerrar", Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        extras.cast.connected?.let { "SONANDO EN ${it.name.uppercase()}" } ?: "SONANDO EN JAVIFY",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        when {
                            listLabel != null -> listLabel
                            genre.country != null -> genre.label
                            else -> "Radio ${genre.label}"
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                if (station != null) {
                    IconButton(onClick = { onToggleFavorite(station) }) {
                        Icon(
                            if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isFavorite) "Quitar de favoritas" else "Añadir a favoritas",
                            tint = if (isFavorite) FavoriteColor else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }

            Spacer(Modifier.weight(0.6f))

            val track = player.track
            val coverModifier = Modifier.fillMaxWidth().aspectRatio(1f).shadow(28.dp, RoundedCornerShape(28.dp))
            if (track != null) {
                TrackCover(name, track.id.videoId, coverModifier, corner = 28.dp, large = true)
            } else {
                StationCover(name, station?.faviconUrl, coverModifier, corner = 28.dp)
            }

            Spacer(Modifier.height(32.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        name, style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (track != null && player.error != null) player.error else statusText(player), style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (track == null) {
                    Spacer(Modifier.width(12.dp))
                    LivePill(player.isPlaying)
                }
            }

            Spacer(Modifier.height(if (track == null) 28.dp else 20.dp))
            if (track != null) {
                TrackSeekBar(player, playlistActions)
            } else {
                WidePulse(player.isPlaying, Modifier.height(36.dp))
            }
            Spacer(Modifier.height(if (track == null) 28.dp else 16.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevious, Modifier.size(64.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, if (track != null) "Canción anterior" else "Emisora anterior", Modifier.size(40.dp))
                }
                Box(
                    Modifier
                        .size(84.dp)
                        .shadow(16.dp, CircleShape)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            )
                        )
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    if (player.isBuffering) {
                        CircularProgressIndicator(
                            Modifier.size(32.dp), strokeWidth = 3.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (player.isPlaying) "Pausar" else "Reproducir",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, Modifier.size(64.dp)) {
                    Icon(Icons.Rounded.SkipNext, if (track != null) "Canción siguiente" else "Emisora siguiente", Modifier.size(40.dp))
                }
            }

            Spacer(Modifier.weight(1f))

            ExtrasRow(
                extras,
                onCast = { showCast = true },
                onTimer = { showTimer = true },
                modifier = Modifier.padding(bottom = 16.dp),
            )

            val details = listOfNotNull(
                station?.codec?.let { if (station.bitrate > 0) "$it ${station.bitrate} kbps" else it },
                station?.country,
                station?.tags?.split(",")?.take(3)?.joinToString(", ") { it.trim() },
            ).joinToString("  ·  ")
            if (details.isNotBlank()) {
                Text(
                    details, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 2,
                    modifier = Modifier.padding(bottom = 20.dp),
                )
            }
        }
    }

    if (showCast) CastSheet(extras.cast, actions) { showCast = false }
    if (showTimer) {
        SleepTimerSheet(extras.timer, songKnown = player.nowPlaying != null || player.track != null, actions = actions) { showTimer = false }
    }
}

/** Barra de la canción: se puede arrastrar para ir a otro punto. */
@Composable
private fun TrackSeekBar(player: PlayerConnection.State, actions: PlaylistActions) {
    val (position, duration) = rememberProgress(player, actions.progress)
    // Mientras se arrastra manda el dedo; al soltar, se salta ahí.
    var dragging by remember(player.track?.id) { mutableStateOf<Float?>(null) }
    val shown = dragging?.let { (it * duration).toLong() } ?: position
    Column {
        Slider(
            value = dragging ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { actions.onSeek((it * duration).toLong()) }
                dragging = null
            },
            enabled = duration > 0,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val style = MaterialTheme.typography.bodySmall
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            Text(clock(shown), style = style, color = color)
            Text(if (duration > 0) clock(duration) else "", style = style, color = color)
        }
    }
}

@Composable
private fun LivePill(playing: Boolean) {
    // El punto solo parpadea mientras suena (en pausa no hay animación que gaste).
    val blink = if (playing) {
        rememberInfiniteTransition(label = "live").animateFloat(
            1f, 0.25f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dot",
        ).value
    } else 0.4f
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .alpha(blink)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondary),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "EN DIRECTO", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}
