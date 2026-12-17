package com.javi.javify.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.javi.javify.data.Playlist
import com.javi.javify.data.Track
import com.javi.javify.playback.PlayerConnection

/** Lo que la pantalla puede hacer con las listas. */
class PlaylistActions(
    val onAdd: () -> Unit = {},
    val onPlay: (Playlist, Track?, shuffle: Boolean) -> Unit = { _, _, _ -> },
    val onRefresh: (Playlist) -> Unit = {},
    val onDelete: (Playlist) -> Unit = {},
    val onSkip: (Int) -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val progress: () -> Pair<Long, Long> = { 0L to 0L },
)

data class PlaylistsUi(
    val lists: List<Playlist> = emptyList(),
    val unavailable: Set<String> = emptySet(),
    val refreshing: String? = null,
)

/** Vista «Mis listas». */
fun LazyGridScope.playlistItems(
    ui: PlaylistsUi,
    player: PlayerConnection.State,
    onOpen: (Playlist) -> Unit,
    actions: PlaylistActions,
) {
    item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Mis listas", "Importadas de YouTube") }
    if (ui.lists.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) { EmptyPlaylists() }
    }
    items(ui.lists, key = { "pl-" + it.id }, span = { GridItemSpan(maxLineSpan) }) { list ->
        PlaylistRow(
            list = list,
            isCurrent = player.track?.id?.playlistId == list.id,
            isPlaying = player.isPlaying,
            refreshing = ui.refreshing == list.id,
            onOpen = { onOpen(list) },
            actions = actions,
        )
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        Button(onClick = actions.onAdd, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(50.dp)) {
            Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Añadir lista", style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun PlaylistRow(
    list: Playlist,
    isCurrent: Boolean,
    isPlaying: Boolean,
    refreshing: Boolean,
    onOpen: () -> Unit,
    actions: PlaylistActions,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationCover(list.title, null, Modifier.size(56.dp), corner = 12.dp)
        Spacer(Modifier.width(12.dp))
        TitleAndSubtitle(list.title, songCount(list.tracks.size), isCurrent, isPlaying, Modifier.weight(1f))
        PlaylistMenu(list, refreshing, actions)
    }
}

@Composable
private fun TitleAndSubtitle(
    title: String,
    subtitle: String,
    isCurrent: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isCurrent) {
                PulseBars(isPlaying, Modifier.height(14.dp), bars = 3, barWidth = 3.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
            )
        }
        Text(
            subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Actualizar o eliminar una lista. */
@Composable
private fun PlaylistMenu(list: Playlist, refreshing: Boolean, actions: PlaylistActions) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = !refreshing) {
            if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones de ${list.title}")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Actualizar desde YouTube") }, onClick = {
                open = false
                actions.onRefresh(list)
            })
            DropdownMenuItem(text = { Text("Quitar de Javify") }, onClick = {
                open = false
                confirm = true
            })
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Quitar «${list.title}»?") },
            text = { Text("Se quita solo de Javify. En YouTube no se toca nada.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    actions.onDelete(list)
                }) { Text("Quitar") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun EmptyPlaylists() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.QueueMusic, null,
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text("Trae aquí tus listas", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Pega el enlace de una lista de YouTube pública u oculta.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Una lista abierta: portada, botones y canciones. */
fun LazyGridScope.playlistDetailItems(
    list: Playlist,
    ui: PlaylistsUi,
    player: PlayerConnection.State,
    onBack: () -> Unit,
    actions: PlaylistActions,
) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver a Mis listas") }
            PlaylistMenu(list, ui.refreshing == list.id, actions)
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StationCover(list.title, null, Modifier.size(92.dp), corner = 18.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    list.title, style = MaterialTheme.typography.titleLarge,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${songCount(list.tracks.size)} · ${longDuration(list.durationSec)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { actions.onPlay(list, null, false) }, Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reproducir", maxLines = 1)
            }
            OutlinedButton(onClick = { actions.onPlay(list, null, true) }, Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.Shuffle, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Aleatorio", maxLines = 1)
            }
        }
    }
    player.error?.takeIf { player.track != null }?.let { message ->
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(message, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        }
    }
    items(list.tracks, key = { "t-" + it.videoId }, span = { GridItemSpan(maxLineSpan) }) { track ->
        val missing = track.videoId in ui.unavailable
        val isCurrent = player.track?.id?.let { it.playlistId == list.id && it.videoId == track.videoId } == true
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = !missing) { actions.onPlay(list, track, false) }
                .alpha(if (missing) 0.4f else 1f)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackCover(track.title, track.videoId, Modifier.size(52.dp), corner = 12.dp)
            Spacer(Modifier.width(12.dp))
            TitleAndSubtitle(
                track.title,
                if (missing) "No disponible, se salta sola"
                else listOfNotNull(track.artist, clock(track.durationSec * 1000).takeIf { track.durationSec > 0 })
                    .joinToString(" · "),
                isCurrent, player.isPlaying, Modifier.weight(1f),
            )
        }
    }
}

/** Miniatura de la canción, recortada en cuadrado. Mientras carga (o si falla), un degradado. */
@Composable
fun TrackCover(title: String, videoId: String, modifier: Modifier = Modifier, corner: Dp, large: Boolean = false) {
    // La imagen grande no existe en todos los vídeos: si falla, se usa la normal.
    var big by remember(videoId) { mutableStateOf(large) }
    Box(
        modifier.clip(RoundedCornerShape(corner)).background(Brush.linearGradient(coverColors(title))),
    ) {
        AsyncImage(
            model = "https://i.ytimg.com/vi/$videoId/${if (big) "maxresdefault" else "mqdefault"}.jpg",
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { big = false },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** «3:52» o «1:02:05». */
fun clock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, total % 3600 / 60, total % 60)
    else "%d:%02d".format(total / 60, total % 60)
}

private fun longDuration(sec: Long): String {
    val min = (sec + 30) / 60
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

/** Hoja para pegar el enlace, comprobar que es la lista correcta e importarla. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPlaylistSheet(
    state: PlaylistsViewModel.AddState,
    onText: (String) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val importing = state.imported != null
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp)) {
            Text("Añadir lista de YouTube", style = MaterialTheme.typography.headlineSmall)
            Text(
                "La lista tiene que ser pública u oculta, no privada.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = state.text,
                onValueChange = onText,
                enabled = !importing,
                singleLine = true,
                placeholder = { Text("Pega aquí el enlace") },
                trailingIcon = {
                    if (state.text.isNotEmpty() && !importing) {
                        IconButton(onClick = { onText("") }) { Icon(Icons.Rounded.Close, "Borrar enlace") }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            if (state.searching) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Buscando la lista…", style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(14.dp))
            }
            state.error?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.secondary)
                Spacer(Modifier.height(14.dp))
            }
            state.preview?.let { preview ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceVariant)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StationCover(preview.title, null, Modifier.size(52.dp), corner = 12.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            preview.title, style = MaterialTheme.typography.titleSmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            when {
                                importing -> "Importando… ${state.imported}"
                                preview.count > 0 -> "${songCount(preview.count.toInt())} en YouTube"
                                else -> "Lista encontrada"
                            },
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Rounded.CheckCircle, null, tint = colors.primary)
                }
                Spacer(Modifier.height(14.dp))
            }
            Button(
                onClick = onImport,
                enabled = state.preview != null && !importing,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (importing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text("Importar", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "También: en YouTube, Compartir › Javify",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
