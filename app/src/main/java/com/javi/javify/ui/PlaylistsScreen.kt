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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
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
import com.javi.javify.data.YouTube
import com.javi.javify.data.YouTubeLink
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.javi.javify.playback.PlayerConnection

/** Lo que la pantalla puede hacer con las listas. */
class PlaylistActions(
    val onAdd: () -> Unit = {},
    val onPlay: (Playlist, Track?, shuffle: Boolean) -> Unit = { _, _, _ -> },
    val onRefresh: (Playlist) -> Unit = {},
    val onRename: (Playlist, String) -> Unit = { _, _ -> },
    val onDelete: (Playlist) -> Unit = {},
    val onSearch: (String) -> Unit = {},
    val onRetrySearch: () -> Unit = {},
    val onPeek: (YouTube.Found?) -> Unit = {},
    val onAddFound: (YouTube.Found) -> Unit = {},
    val onSongsMode: (Boolean) -> Unit = {},
    /** Poner ya una canción del buscador (con las demás encontradas detrás). */
    val onPlaySong: (Track) -> Unit = {},
    /** Abrir «Añadir a…» para guardar una canción en una lista tuya. */
    val onPick: (Track) -> Unit = {},
    val onRemoveTrack: (Playlist, Track) -> Unit = { _, _ -> },
    val onSkip: (Int) -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val progress: () -> Pair<Long, Long> = { 0L to 0L },
)

data class PlaylistsUi(
    val lists: List<Playlist> = emptyList(),
    val unavailable: Set<String> = emptySet(),
    val refreshing: String? = null,
    val search: PlaylistsViewModel.SearchState = PlaylistsViewModel.SearchState(),
)

/** La cola guarda el nombre que tenía la lista al empezar a sonar: aquí se pone el de ahora. */
fun PlayerConnection.State.withListNames(lists: List<Playlist>): PlayerConnection.State {
    val track = track ?: return this
    val name = lists.firstOrNull { it.id == track.id.playlistId }?.title ?: return this
    return copy(track = track.copy(playlistName = name))
}

/** Vista «Mis listas». */
fun LazyGridScope.playlistItems(
    ui: PlaylistsUi,
    player: PlayerConnection.State,
    onOpen: (Playlist) -> Unit,
    actions: PlaylistActions,
) {
    item(key = "pl-search", span = { GridItemSpan(maxLineSpan) }) { SearchField(ui.search.query, actions.onSearch) }
    if (ui.search.query.isNotBlank()) {
        searchItems(ui, onOpen, actions)
        return
    }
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
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text("Buscar listas en YouTube", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Rounded.Close, "Borrar búsqueda") }
            }
        },
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Resultados del buscador. */
private fun LazyGridScope.searchItems(ui: PlaylistsUi, onOpen: (Playlist) -> Unit, actions: PlaylistActions) {
    val search = ui.search
    item(key = "pl-mode", span = { GridItemSpan(maxLineSpan) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !search.songsMode, onClick = { actions.onSongsMode(false) },
                label = { Text("Listas") }, shape = CircleShape,
            )
            FilterChip(
                selected = search.songsMode, onClick = { actions.onSongsMode(true) },
                label = { Text("Canciones") }, shape = CircleShape,
            )
        }
    }
    if (search.songsMode) {
        songItems(search, actions)
        return
    }
    item(key = "pl-status", span = { GridItemSpan(maxLineSpan) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (search.searching) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            val count = search.results?.size ?: 0
            Text(
                when {
                    search.error != null -> search.error
                    search.results == null -> "Buscando en YouTube…"
                    count == 0 -> "No he encontrado listas. Prueba con otras palabras."
                    count == 1 -> "Listas de YouTube · 1 resultado"
                    else -> "Listas de YouTube · $count resultados"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (search.error != null) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (search.error != null) TextButton(onClick = actions.onRetrySearch) { Text("Reintentar") }
        }
    }
    items(search.results.orEmpty(), key = { "yt-" + it.id }, span = { GridItemSpan(maxLineSpan) }) { found ->
        val saved = ui.lists.firstOrNull { it.id == found.id }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { if (saved != null) onOpen(saved) else actions.onPeek(found) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StationCover(found.title, null, Modifier.size(56.dp), corner = 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    found.title, style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    found.subtitle(), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                saved != null -> Text(
                    "✓ Añadida", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                found.id in search.adding -> CircularProgressIndicator(
                    Modifier.padding(horizontal = 24.dp).size(20.dp), strokeWidth = 2.dp,
                )
                else -> OutlinedButton(
                    onClick = { actions.onAddFound(found) },
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.semantics { contentDescription = "Añadir ${found.title}" },
                ) { Text("+ Añadir", maxLines = 1) }
            }
        }
    }
}

private fun LazyGridScope.songItems(search: PlaylistsViewModel.SearchState, actions: PlaylistActions) {
    item(key = "pl-song-status", span = { GridItemSpan(maxLineSpan) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (search.searching) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
            }
            val count = search.songs?.size ?: 0
            Text(
                when {
                    search.error != null -> search.error
                    search.songs == null -> "Buscando en YouTube…"
                    count == 0 -> "No he encontrado canciones. Prueba con otras palabras."
                    else -> "▶ la pone ya · + la guarda en una lista tuya"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (search.error != null) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (search.error != null) TextButton(onClick = actions.onRetrySearch) { Text("Reintentar") }
        }
    }
    items(search.songs.orEmpty(), key = { "song-" + it.videoId }, span = { GridItemSpan(maxLineSpan) }) { track ->
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { actions.onPlaySong(track) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackCover(track.title, track.videoId, Modifier.size(52.dp), corner = 12.dp)
            Spacer(Modifier.width(12.dp))
            TitleAndSubtitle(track.title, track.subtitle(), isCurrent = false, isPlaying = false, Modifier.weight(1f))
            IconButton(onClick = { actions.onPlaySong(track) }) {
                Icon(Icons.Rounded.PlayArrow, "Poner ${track.title}")
            }
            OutlinedIconButton(onClick = { actions.onPick(track) }) {
                Icon(Icons.Rounded.Add, "Guardar ${track.title} en una lista", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private fun Track.subtitle() =
    listOfNotNull(artist, clock(durationSec * 1000).takeIf { durationSec > 0 }).joinToString(" · ")

/** «Añadir a…»: elegir una lista tuya (o crear una) para guardar [track]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToListSheet(
    track: Track,
    lists: List<Playlist>,
    onAdd: (Playlist) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Añadir a…", style = MaterialTheme.typography.headlineSmall)
            Text(
                listOfNotNull(track.title, track.artist).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                lists.forEach { list ->
                    val inside = list.tracks.any { it.videoId == track.videoId }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onAdd(list) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StationCover(list.title, null, Modifier.size(52.dp), corner = 12.dp)
                        Spacer(Modifier.width(12.dp))
                        TitleAndSubtitle(
                            list.title,
                            if (inside) "Ya está aquí" else songCount(list.tracks.size),
                            isCurrent = false, isPlaying = false, Modifier.weight(1f), own = true,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { naming = true }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Nueva lista", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (lists.isEmpty()) "Aún no tienes listas tuyas: crea la primera."
                else "Solo salen tus listas: las de YouTube se quedan como están en YouTube.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (naming) {
        NameDialog(
            title = "Nueva lista", initial = "", hint = "Por ejemplo: Para el coche",
            confirm = "Crear", onSave = onCreate, onDismiss = { naming = false },
        )
    }
}

private fun YouTube.Found.subtitle() =
    listOfNotNull(songCount(count.toInt()).takeIf { count > 0 }, author).joinToString(" · ")

/** Una lista del buscador, antes de añadirla: sus primeras canciones. */
fun LazyGridScope.peekItems(
    peek: PlaylistsViewModel.Peek,
    ui: PlaylistsUi,
    onOpen: (Playlist) -> Unit,
    actions: PlaylistActions,
) {
    val found = peek.list
    val saved = ui.lists.firstOrNull { it.id == found.id }
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            IconButton(onClick = { actions.onPeek(null) }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver a los resultados")
            }
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StationCover(found.title, null, Modifier.size(92.dp), corner = 18.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    found.title, style = MaterialTheme.typography.titleLarge,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    found.subtitle(), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        val adding = found.id in ui.search.adding
        Button(
            onClick = { if (saved != null) onOpen(saved) else actions.onAddFound(found) },
            enabled = !adding,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(48.dp),
        ) {
            if (adding) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(if (saved != null) "Ya la tienes: abrir" else "+ Añadir a Mis listas", maxLines = 1)
        }
    }
    val tracks = peek.preview?.firstTracks?.take(PEEK_TRACKS)
    item(span = { GridItemSpan(maxLineSpan) }) {
        when {
            peek.error != null -> Text(
                peek.error, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall,
            )
            tracks == null -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() }
            tracks.isEmpty() -> Text("No tiene canciones que se puedan poner.", style = MaterialTheme.typography.bodySmall)
            else -> Text("Primeras canciones", style = MaterialTheme.typography.titleMedium)
        }
    }
    items(tracks.orEmpty(), key = { "pk-" + it.videoId }, span = { GridItemSpan(maxLineSpan) }) { track ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackCover(track.title, track.videoId, Modifier.size(52.dp), corner = 12.dp)
            Spacer(Modifier.width(12.dp))
            TitleAndSubtitle(
                track.title,
                listOfNotNull(track.artist, clock(track.durationSec * 1000).takeIf { track.durationSec > 0 })
                    .joinToString(" · "),
                isCurrent = false, isPlaying = false, Modifier.weight(1f),
            )
        }
    }
}

private const val PEEK_TRACKS = 20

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
        TitleAndSubtitle(list.title, songCount(list.tracks.size), isCurrent, isPlaying, Modifier.weight(1f), own = list.own)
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
    own: Boolean = false,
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
                modifier = Modifier.weight(1f, fill = false),
            )
            if (own) {
                Spacer(Modifier.width(6.dp))
                OwnBadge()
            }
        }
        Text(
            subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Marca de las listas hechas por ti. */
@Composable
private fun OwnBadge() {
    Text(
        "TUYA",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Renombrar, actualizar o quitar una lista. */
@Composable
private fun PlaylistMenu(list: Playlist, refreshing: Boolean, actions: PlaylistActions) {
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, enabled = !refreshing) {
            if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones de ${list.title}")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Cambiar nombre") }, onClick = {
                open = false
                rename = true
            })
            if (!list.own) {
                DropdownMenuItem(text = { Text("Actualizar desde YouTube") }, onClick = {
                    open = false
                    actions.onRefresh(list)
                })
            }
            DropdownMenuItem(text = { Text(if (list.own) "Borrar lista" else "Quitar de Javify") }, onClick = {
                open = false
                confirm = true
            })
        }
    }
    if (rename) {
        RenameDialog(list, onRename = { actions.onRename(list, it) }, onDismiss = { rename = false })
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(if (list.own) "¿Borrar «${list.title}»?" else "¿Quitar «${list.title}»?") },
            text = {
                Text(
                    if (list.own) "Se borra con las canciones que guardaste en ella."
                    else "Se quita solo de Javify. En YouTube no se toca nada."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    actions.onDelete(list)
                }) { Text(if (list.own) "Borrar" else "Quitar") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun RenameDialog(list: Playlist, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    NameDialog(
        title = "Cambiar nombre",
        initial = list.title,
        hint = if (list.own) null else "Solo cambia en Javify, no en YouTube.",
        confirm = "Guardar",
        onSave = onRename,
        onDismiss = onDismiss,
        onReset = if (!list.own && list.customTitle != null) ({ onRename("") }) else null,
    )
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    hint: String?,
    confirm: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    onReset: (() -> Unit)? = null,
) {
    // Todo seleccionado: al escribir se sustituye el nombre anterior.
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val save = {
        if (text.text.isNotBlank()) {
            onSave(text.text)
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.text.length <= MAX_NAME || it.text.length < text.text.length) text = it },
                    singleLine = true,
                    placeholder = { if (initial.isEmpty() && hint != null) Text(hint) },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (hint != null && initial.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        hint, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onReset != null) {
                    TextButton(onClick = {
                        onReset()
                        onDismiss()
                    }) { Text("Volver al nombre de YouTube") }
                }
            }
        },
        confirmButton = { TextButton(onClick = save, enabled = text.text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private const val MAX_NAME = 80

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
            "Búscalas aquí arriba o pega el enlace de una lista pública u oculta.",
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
                if (list.own) OwnBadge()
                Text(
                    if (list.tracks.isEmpty()) songCount(0)
                    else "${songCount(list.tracks.size)} · ${longDuration(list.durationSec)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { actions.onPlay(list, null, false) }, Modifier.weight(1f).height(48.dp), enabled = list.tracks.isNotEmpty()) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reproducir", maxLines = 1)
            }
            OutlinedButton(onClick = { actions.onPlay(list, null, true) }, Modifier.weight(1f).height(48.dp), enabled = list.tracks.isNotEmpty()) {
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
    if (list.tracks.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "Aún no tiene canciones. Búscalas arriba de «Mis listas», en «Canciones», y tócales el +.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
            TrackMenu(list, track, actions)
        }
    }
}

/** ⋮ de cada canción: guardarla en una lista tuya o quitarla de la tuya. */
@Composable
private fun TrackMenu(list: Playlist, track: Track, actions: PlaylistActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreVert, "Opciones de ${track.title}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(if (list.own) "Añadir a otra lista" else "Añadir a una lista tuya") }, onClick = {
                open = false
                actions.onPick(track)
            })
            if (list.own) {
                DropdownMenuItem(text = { Text("Quitar de esta lista") }, onClick = {
                    open = false
                    actions.onRemoveTrack(list, track)
                })
            }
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
    /** Listas que ya están en Javify. */
    saved: Set<String>,
    onText: (String) -> Unit,
    onToggle: (String) -> Unit,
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
            Text("Añadir listas de YouTube", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Pega un enlace o un texto con varios: listas, canales o búsquedas.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = state.text,
                onValueChange = onText,
                enabled = !importing,
                maxLines = 3,
                placeholder = { Text("Pega aquí el enlace o el texto") },
                trailingIcon = {
                    if (state.text.isNotEmpty() && !importing) {
                        IconButton(onClick = { onText("") }) { Icon(Icons.Rounded.Close, "Borrar enlace") }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            if (state.groups.isNotEmpty()) {
                FoundLists(state, saved, onToggle, Modifier.weight(1f, fill = false))
                Spacer(Modifier.height(14.dp))
            }
            if (state.searching && state.groups.isEmpty()) {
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
                enabled = (state.preview != null || state.selected.isNotEmpty()) && !importing,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                if (importing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(
                    when {
                        state.groups.isEmpty() -> "Importar"
                        state.selected.isEmpty() -> "Marca las que quieras"
                        state.selected.size == 1 -> "Importar 1 lista"
                        else -> "Importar ${state.selected.size} listas"
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                state.progress?.takeIf { it.isNotEmpty() } ?: "También: en YouTube, Compartir › Javify",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Lo encontrado en cada enlace del texto, con casillas para elegir. */
@Composable
private fun FoundLists(
    state: PlaylistsViewModel.AddState,
    saved: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        state.groups.forEach { group ->
            val direct = group.link is YouTubeLink.ListLink
            if (!direct || group.lists.isNullOrEmpty()) {
                Text(
                    group.title.ifEmpty { "Lista de YouTube" }, style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    when {
                        group.lists == null -> "Buscando…"
                        group.error != null -> group.error
                        group.lists.isEmpty() -> "No he encontrado listas aquí."
                        group.link is YouTubeLink.ChannelLink -> "Listas de este canal"
                        else -> "Listas que salen en esta búsqueda"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (group.error != null) colors.secondary else colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            var all by remember(group.link) { mutableStateOf(false) }
            val lists = group.lists.orEmpty()
            lists.take(if (all) lists.size else SHOWN).forEach { option ->
                FoundRow(
                    option, checked = option.id in state.selected, isSaved = option.id in saved,
                    enabled = state.progress == null, onToggle = { onToggle(option.id) },
                )
            }
            if (!all && lists.size > SHOWN) {
                TextButton(onClick = { all = true }) { Text("Ver ${lists.size - SHOWN} más") }
            }
        }
        if (state.ignored > 0) {
            Text(
                if (state.ignored == 1) "Hay 1 enlace que no es de una lista y no se usa."
                else "Hay ${state.ignored} enlaces que no son de listas y no se usan.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Listas que se enseñan de cada canal o búsqueda antes de «Ver más». */
private const val SHOWN = 5

@Composable
private fun FoundRow(
    option: PlaylistsViewModel.Option,
    checked: Boolean,
    isSaved: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(checked || isSaved, enabled = enabled && !isSaved, role = Role.Checkbox) { onToggle() }
            .alpha(if (isSaved) 0.5f else 1f)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked || isSaved, onCheckedChange = null, enabled = enabled && !isSaved)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                option.customTitle ?: option.title, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    "Ya la tienes".takeIf { isSaved },
                    songCount(option.count.toInt()).takeIf { option.count > 0 },
                    option.author,
                    option.title.takeIf { option.customTitle != null && it != option.customTitle },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
