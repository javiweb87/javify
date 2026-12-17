package com.javi.javify.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.javi.javify.data.PlayedSong
import com.javi.javify.data.Station
import com.javi.javify.playback.PlayerConnection
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Vista «Recientes»: últimas emisoras escuchadas y canciones que han sonado. */
fun LazyGridScope.recentItems(
    recents: List<Station>,
    songs: List<PlayedSong>,
    songsTab: Boolean,
    onTab: (Boolean) -> Unit,
    player: PlayerConnection.State,
    favoriteIds: Set<String>,
    onStation: (Station) -> Unit,
    onToggleFavorite: (Station) -> Unit,
    onClearSongs: () -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        var confirmClear by remember { mutableStateOf(false) }
        Column {
            SectionTitle(
                "Recientes",
                if (songsTab) "Canciones de las emisoras que dicen qué suena"
                else "Las últimas emisoras que has escuchado",
                onMore = if (songsTab && songs.isNotEmpty()) ({ confirmClear = true }) else null,
                moreLabel = "Borrar",
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !songsTab, onClick = { onTab(false) },
                    label = { Text("Emisoras") }, shape = CircleShape,
                )
                FilterChip(
                    selected = songsTab, onClick = { onTab(true) },
                    label = { Text(if (songs.isEmpty()) "Canciones" else "Canciones · ${songs.size}") },
                    shape = CircleShape,
                )
            }
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("¿Borrar el historial de canciones?") },
                text = { Text("Se borrará la lista de canciones guardada en este móvil.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClear = false
                        onClearSongs()
                    }) { Text("Borrar") }
                },
                dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
            )
        }
    }

    if (!songsTab) {
        if (recents.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyRecent(Icons.Rounded.History, "Aún no has escuchado nada", "Aquí verás las últimas emisoras que pongas.")
            }
        }
        items(recents, key = { "r-" + it.id }, span = { GridItemSpan(maxLineSpan) }) { station ->
            StationCard(
                station = station,
                isCurrent = station.id == player.stationId,
                isPlaying = player.isPlaying,
                isFavorite = station.id in favoriteIds,
                onToggleFavorite = { onToggleFavorite(station) },
                onClick = { onStation(station) },
            )
        }
        return
    }

    if (songs.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            EmptyRecent(
                Icons.Rounded.MusicNote,
                "Todavía no hay canciones",
                "Solo algunas radios dicen qué canción suena (por ejemplo, las de SomaFM). " +
                    "La mayoría de emisoras comerciales no lo envían.",
            )
        }
        return
    }

    val today = LocalDate.now()
    songs.groupBy { it.day() }.forEach { (day, daySongs) ->
        item(span = { GridItemSpan(maxLineSpan) }, key = "d-$day") {
            Text(
                dayLabel(day, today),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        items(daySongs, key = { "s-${it.time}-${it.title.hashCode()}" }, span = { GridItemSpan(maxLineSpan) }) { song ->
            SongRow(song, onStation = recents.firstOrNull { it.id == song.stationId }?.let { s -> { onStation(s) } })
        }
    }
}

/** Una canción: toca para copiarla; la lupa la busca en internet. */
@Composable
private fun SongRow(song: PlayedSong, onStation: (() -> Unit)?) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                clipboard.setText(AnnotatedString(song.title))
                Toast.makeText(context, "Copiado: ${song.title}", Toast.LENGTH_SHORT).show()
            }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationCover(song.stationName, song.faviconUrl, Modifier.size(48.dp), corner = 10.dp, compact = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${song.clock()} · ${song.stationName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (onStation != null) Modifier.clickable(onClick = onStation) else Modifier,
            )
        }
        IconButton(onClick = {
            val url = "https://www.google.com/search?q=" + Uri.encode(song.title)
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }) {
            Icon(Icons.Rounded.Search, contentDescription = "Buscar en internet")
        }
    }
}

@Composable
private fun EmptyRecent(icon: ImageVector, title: String, text: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private val zone: ZoneId get() = ZoneId.systemDefault()
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dayFormat = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale("es", "ES"))

private fun PlayedSong.day(): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
private fun PlayedSong.clock(): String = Instant.ofEpochMilli(time).atZone(zone).format(clockFormat)

private fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Hoy"
    today.minusDays(1) -> "Ayer"
    else -> day.format(dayFormat).replaceFirstChar { it.uppercase() }
}
