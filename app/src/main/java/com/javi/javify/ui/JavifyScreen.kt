package com.javi.javify.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.javi.javify.data.PlayedSong
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.javi.javify.R
import com.javi.javify.data.Countries
import com.javi.javify.data.Genre
import com.javi.javify.data.Station
import com.javi.javify.data.ThemeMode
import com.javi.javify.playback.PlayerConnection
import java.time.LocalTime

@Composable
fun JavifyScreen(
    ui: MainViewModel.UiState,
    player: PlayerConnection.State,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    onGenre: (Genre) -> Unit,
    onRefresh: () -> Unit,
    onStation: (Station) -> Unit,
    onTogglePlay: () -> Unit,
    favorites: List<Station>,
    onToggleFavorite: (Station) -> Unit,
    extras: ExtrasUi = ExtrasUi(),
    actions: ExtrasActions = ExtrasActions(),
    alarmOn: Boolean = false,
    onAlarm: () -> Unit = {},
    onCountry: (String?) -> Unit = {},
    onQuery: (String) -> Unit = {},
    recents: List<Station> = emptyList(),
    songs: List<PlayedSong> = emptyList(),
    onClearSongs: () -> Unit = {},
    playlists: PlaylistsUi = PlaylistsUi(),
    playlistActions: PlaylistActions = PlaylistActions(),
    /** Lista que hay que abrir (recién importada), o null. */
    openPlaylist: String? = null,
    onPlaylistOpened: () -> Unit = {},
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(HomeTab.HOME) }
    val showFavorites = tab == HomeTab.FAVORITES
    val showRecent = tab == HomeTab.RECENT
    val showPlaylists = tab == HomeTab.PLAYLISTS
    var playlistId by rememberSaveable { mutableStateOf<String?>(null) }
    val playlist = playlists.lists.firstOrNull { it.id == playlistId }.takeIf { showPlaylists }
    val peek = playlists.search.peek.takeIf { showPlaylists && playlist == null }
    LaunchedEffect(openPlaylist) {
        if (openPlaylist != null) {
            tab = HomeTab.PLAYLISTS
            expanded = false
            playlistId = openPlaylist
            onPlaylistOpened()
        }
    }
    // Cada pestaña recuerda por dónde iba; cada lista abierta empieza arriba.
    val tabScroll = HomeTab.entries.associateWith { key(it) { rememberLazyGridState() } }
    val scope = rememberCoroutineScope()
    val detailScroll = remember(playlistId, peek?.list?.id) { LazyGridState() }
    var recentSongsTab by rememberSaveable { mutableStateOf(false) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(StationSort.POPULAR) }
    val pickGenre: (Genre) -> Unit = {
        tab = HomeTab.HOME
        showPicker = false
        onGenre(it)
    }
    val favoriteIds = favorites.map { it.id }.toSet()
    val current = ui.stations.firstOrNull { it.id == player.stationId }
        ?: ui.others.firstOrNull { it.id == player.stationId }
        ?: favorites.firstOrNull { it.id == player.stationId }
        ?: recents.firstOrNull { it.id == player.stationId }
    val hasPlayer = player.stationId != null
    val visible = when {
        showFavorites -> favorites
        showRecent -> recents
        else -> ui.stations
    }

    // Emisora anterior/siguiente dentro de la lista visible.
    fun step(delta: Int) {
        if (visible.isEmpty()) return
        val idx = visible.indexOfFirst { it.id == player.stationId }
        val next = if (idx < 0) 0 else (idx + delta).mod(visible.size)
        onStation(visible[next])
    }

    // Barra de abajo (80 dp) más la zona de gestos del móvil.
    val barsHeight = 80.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = if (playlist != null || peek != null) detailScroll else tabScroll.getValue(tab),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp,
                bottom = barsHeight + if (hasPlayer) 104.dp else 24.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) {
            if (playlist != null) {
                playlistDetailItems(playlist, playlists, player, onBack = { playlistId = null }, playlistActions)
                return@LazyVerticalGrid
            }
            if (peek != null) {
                peekItems(peek, playlists, onOpen = { playlistId = it.id }, playlistActions)
                return@LazyVerticalGrid
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                val subtitle = when (tab) {
                    HomeTab.HOME -> null
                    HomeTab.FAVORITES -> when (favorites.size) {
                        0 -> "Aún no tienes ninguna"
                        1 -> "1 emisora guardada en tu móvil"
                        else -> "${favorites.size} emisoras guardadas en tu móvil"
                    }
                    HomeTab.RECENT ->
                        if (recentSongsTab) "Canciones que han sonado"
                        else "Últimas emisoras escuchadas"
                    HomeTab.PLAYLISTS -> "Importadas de YouTube"
                }
                Header(
                    title = if (tab == HomeTab.HOME) null else tab.label,
                    subtitle = subtitle,
                    themeMode, onThemeMode,
                    onRefresh = onRefresh.takeIf { tab == HomeTab.HOME },
                    alarmOn, onAlarm,
                )
            }
            if (showPlaylists) {
                playlistItems(playlists, player, onOpen = { playlistId = it.id }, playlistActions)
                return@LazyVerticalGrid
            }
            if (showRecent) {
                recentItems(
                    recents = recents,
                    songs = songs,
                    songsTab = recentSongsTab,
                    onTab = { recentSongsTab = it },
                    player = player,
                    favoriteIds = favoriteIds,
                    onStation = onStation,
                    onToggleFavorite = onToggleFavorite,
                    onClearSongs = onClearSongs,
                )
                return@LazyVerticalGrid
            }
            if (!showFavorites) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    GenreBanner(
                        genre = ui.genre,
                        count = ui.stations.size,
                        loading = ui.loading,
                        onClick = { showPicker = true },
                    )
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    StationFilters(
                        genre = ui.genre,
                        query = ui.query,
                        onQuery = onQuery,
                        country = ui.country,
                        countries = ui.countries,
                        onCountry = onCountry,
                    )
                }
            }

            if (showFavorites) {
                player.error?.let { message ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (favorites.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { EmptyFavorites() }
                }
                items(favorites, key = { "fav-" + it.id }, span = { GridItemSpan(maxLineSpan) }) { station ->
                    StationCard(
                        station = station,
                        isCurrent = station.id == player.stationId,
                        isPlaying = player.isPlaying,
                        isFavorite = true,
                        onToggleFavorite = { onToggleFavorite(station) },
                        onClick = { onStation(station) },
                    )
                }
                return@LazyVerticalGrid
            }

            if (favorites.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle("Tus favoritas", "Siempre a mano", onMore = { tab = HomeTab.FAVORITES })
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        modifier = Modifier.layoutBleed(),
                    ) {
                        items(favorites, key = { "fr-" + it.id }) { station ->
                            FavoriteChip(
                                station = station,
                                isCurrent = station.id == player.stationId,
                                isPlaying = player.isPlaying,
                                onClick = { onStation(station) },
                            )
                        }
                    }
                }
            }

            val message = player.error ?: ui.error
            if (message != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            if (ui.loading && ui.stations.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().height(240.dp), Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (ui.filtered && !ui.loading && ui.stations.isEmpty() && ui.others.isEmpty() && ui.error == null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    NoResults(
                        hasCountry = ui.activeCountry != null,
                        onAllCountries = { onCountry(null) },
                    )
                }
            }

            // Con filtros activos se muestra la lista a secas, sin carrusel de destacadas.
            val featured = if (ui.filtered) emptyList() else ui.stations.take(6)
            if (ui.filtered && ui.stations.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle(
                        "Resultados",
                        "${ui.stations.size} de ${ui.genre.noun}" +
                            (ui.activeCountry?.let { " · ${Countries.flag(it)} ${Countries.name(it)}" } ?: ""),
                    )
                }
            }
            val rest = sortStations(ui.stations.drop(featured.size), sort)
            if (featured.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle("Destacadas", "Para empezar ya")
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        // Que el carrusel llegue a los bordes de la pantalla.
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        modifier = Modifier.layoutBleed(),
                    ) {
                        items(featured, key = { "f-" + it.id }) { station ->
                            FeaturedCard(
                                station = station,
                                isCurrent = station.id == player.stationId,
                                isPlaying = player.isPlaying,
                                isFavorite = station.id in favoriteIds,
                                onToggleFavorite = { onToggleFavorite(station) },
                                onClick = { onStation(station) },
                            )
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle(
                        "Más emisoras",
                        "${ui.stations.size} ${if (ui.genre.country != null) ui.genre.noun else "emisoras de ${ui.genre.noun}"} · ${sort.hint}",
                    )
                }
            }
            if (rest.size > 1) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SortChips(sort, onSort = { sort = it })
                }
            }

            items(rest, key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { station ->
                StationCard(
                    station = station,
                    isCurrent = station.id == player.stationId,
                    isPlaying = player.isPlaying,
                    isFavorite = station.id in favoriteIds,
                    onToggleFavorite = { onToggleFavorite(station) },
                    onClick = { onStation(station) },
                )
            }

            if (ui.others.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle("En otros géneros", "También coinciden con “${ui.query.trim()}”")
                }
                items(ui.others, key = { "o-" + it.id }, span = { GridItemSpan(maxLineSpan) }) { station ->
                    StationCard(
                        station = station,
                        isCurrent = station.id == player.stationId,
                        isPlaying = player.isPlaying,
                        isFavorite = station.id in favoriteIds,
                        onToggleFavorite = { onToggleFavorite(station) },
                        onClick = { onStation(station) },
                    )
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter)) {
            if (hasPlayer) {
                MiniPlayer(
                    player = player,
                    favicon = current?.faviconUrl,
                    onTogglePlay = onTogglePlay,
                    onOpen = { expanded = true },
                    extras = extras,
                    playlistActions = playlistActions,
                )
            }
            BottomBar(
                selected = tab,
                onSelect = { selected ->
                    if (selected != tab) {
                        tab = selected
                    } else {
                        // Tocar la pestaña en la que ya estás: sale de la lista abierta o sube arriba.
                        if (playlist != null) playlistId = null
                        else if (peek != null) playlistActions.onPeek(null)
                        else scope.launch { tabScroll.getValue(tab).animateScrollToItem(0) }
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = expanded && hasPlayer,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(
                player = player,
                station = current,
                genre = ui.genre,
                listLabel = when {
                    player.track != null -> player.track.playlistName
                    showFavorites -> "Tus favoritas"
                    showRecent -> "Recientes"
                    else -> null
                },
                isFavorite = player.stationId in favoriteIds,
                onToggleFavorite = onToggleFavorite,
                onClose = { expanded = false },
                onTogglePlay = onTogglePlay,
                onPrevious = { if (player.track != null) playlistActions.onSkip(-1) else step(-1) },
                onNext = { if (player.track != null) playlistActions.onSkip(1) else step(1) },
                extras = extras,
                actions = actions,
                playlistActions = playlistActions,
            )
        }
    }
    }
    if (showPicker) {
        GenrePickerSheet(
            selected = ui.genre,
            onPick = pickGenre,
            onDismiss = { showPicker = false },
        )
    }
    BackHandler(enabled = tab != HomeTab.HOME && !expanded) {
        when {
            playlist != null -> playlistId = null
            peek != null -> playlistActions.onPeek(null)
            showPlaylists && playlists.search.query.isNotEmpty() -> playlistActions.onSearch("")
            else -> tab = HomeTab.HOME
        }
    }
    BackHandler(enabled = expanded) { expanded = false }
}

/** Buscador por nombre y filtro rápido por país dentro del género. */
@Composable
private fun StationFilters(
    genre: Genre,
    query: String,
    onQuery: (String) -> Unit,
    country: String?,
    countries: List<String>,
    onCountry: (String?) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text("Buscar en ${genre.noun}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Borrar búsqueda")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        // Una sección de país ya va filtrada: no tiene sentido ofrecer otros países.
        if (genre.country == null) LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier.layoutBleed(),
        ) {
            item(key = "all") {
                FilterChip(
                    selected = country == null,
                    onClick = { onCountry(null) },
                    label = { Text("🌍 Todos") },
                    shape = CircleShape,
                )
            }
            items(countries, key = { it }) { code ->
                FilterChip(
                    selected = code == country,
                    onClick = { onCountry(if (code == country) null else code) },
                    label = { Text("${Countries.flag(code)} ${Countries.name(code)}") },
                    shape = CircleShape,
                )
            }
        }
    }
}

@Composable
private fun NoResults(hasCountry: Boolean, onAllCountries: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.SearchOff, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text("No hay emisoras con ese filtro", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Prueba con otro nombre u otro país.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (hasCountry) {
            TextButton(onClick = onAllCountries) { Text("Ver todos los países") }
        }
    }
}

/** Permite que un hijo de la cuadrícula ocupe también el margen lateral. */
private fun Modifier.layoutBleed(): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val extra = 40.dp.roundToPx()
        val placeable = measurable.measure(
            constraints.copy(
                minWidth = constraints.maxWidth + extra,
                maxWidth = constraints.maxWidth + extra,
            )
        )
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
    }
)

@Composable
private fun Header(
    /** Nombre de la pestaña, o null en Inicio (que saluda). */
    title: String?,
    subtitle: String?,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
    onRefresh: (() -> Unit)?,
    alarmOn: Boolean,
    onAlarm: () -> Unit,
) {
    val greeting = when (LocalTime.now().hour) {
        in 6..13 -> "Buenos días"
        in 14..20 -> "Buenas tardes"
        else -> "Buenas noches"
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = if (subtitle != null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_pulso_logo),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "JAVIFY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(title ?: greeting, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) {
                Text(
                    subtitle, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onAlarm) {
            Icon(
                if (alarmOn) Icons.Rounded.AlarmOn else Icons.Rounded.Alarm,
                contentDescription = "Alarma",
                tint = if (alarmOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (onRefresh != null) {
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Recargar")
            }
        }
        ThemeMenu(themeMode, onThemeMode)
    }
}

/** Pestañas de la barra de abajo. */
enum class HomeTab(val label: String, val icon: ImageVector) {
    HOME("Inicio", Icons.Rounded.Home),
    FAVORITES("Favoritas", Icons.Rounded.Favorite),
    RECENT("Recientes", Icons.Rounded.History),
    PLAYLISTS("Mis listas", Icons.AutoMirrored.Rounded.QueueMusic),
}

@Composable
private fun BottomBar(selected: HomeTab, onSelect: (HomeTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
        HomeTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.onPrimary,
                    selectedTextColor = colors.primary,
                    indicatorColor = colors.primary,
                    unselectedIconColor = colors.onSurfaceVariant,
                    unselectedTextColor = colors.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
internal fun SectionTitle(title: String, subtitle: String, onMore: (() -> Unit)? = null, moreLabel: String = "Ver todas") {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onMore != null) {
            TextButton(onClick = onMore) { Text(moreLabel) }
        }
    }
}

@Composable
private fun EmptyFavorites() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.FavoriteBorder, null, tint = FavoriteColor, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text("Guarda aquí tus emisoras", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Toca el corazón de cualquier emisora o de la pantalla de reproducción.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Tarjeta pequeña del carrusel de favoritas en el inicio. */
@Composable
private fun FavoriteChip(station: Station, isCurrent: Boolean, isPlaying: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(96.dp).clickable(onClick = onClick)) {
        Box {
            StationCover(station.name, station.faviconUrl, Modifier.size(96.dp), corner = 18.dp)
            if (isCurrent) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    PulseBars(
                        isPlaying, Modifier.size(12.dp), bars = 3, barWidth = 3.dp, gap = 1.dp,
                        colors = listOf(MaterialTheme.colorScheme.onPrimary, MaterialTheme.colorScheme.onPrimary),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            station.name, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
        )
    }
}

private fun Station.subtitle(): String = listOfNotNull(
    tags?.split(",")?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() },
    country,
    if (bitrate > 0) "$bitrate kbps" else null,
).joinToString(" · ")

@Composable
private fun FeaturedCard(
    station: Station,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    Column(Modifier.width(176.dp).clickable(onClick = onClick)) {
        Box {
            StationCover(
                station.name, station.faviconUrl,
                Modifier.size(176.dp).shadow(10.dp, RoundedCornerShape(20.dp)),
                corner = 20.dp,
            )
            FavoriteBadge(isFavorite, onToggleFavorite, Modifier.align(Alignment.TopEnd).padding(8.dp))
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(44.dp)
                    .shadow(6.dp, CircleShape)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                if (isCurrent && isPlaying) {
                    PulseBars(
                        true, Modifier.size(18.dp), bars = 3, barWidth = 4.dp,
                        colors = listOf(MaterialTheme.colorScheme.onPrimary, MaterialTheme.colorScheme.onPrimary),
                    )
                } else {
                    Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            station.name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
        )
        Text(
            station.subtitle(), style = MaterialTheme.typography.bodySmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun StationCard(
    station: Station,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    // Fila compacta: logo pequeño, nombre, descripción y corazón.
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationCover(station.name, station.faviconUrl, Modifier.size(56.dp), corner = 12.dp, compact = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) {
                    PulseBars(isPlaying, Modifier.height(14.dp), bars = 3, barWidth = 3.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    station.name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                station.subtitle(), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isFavorite) "Quitar de favoritas" else "Añadir a favoritas",
                tint = if (isFavorite) FavoriteColor else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MiniPlayer(
    player: PlayerConnection.State,
    favicon: String?,
    onTogglePlay: () -> Unit,
    onOpen: () -> Unit,
    extras: ExtrasUi,
    playlistActions: PlaylistActions,
    modifier: Modifier = Modifier,
) {
    val name = player.stationName ?: ""
    // Debajo del nombre: dónde suena y cuánto le queda al temporizador, si aplica.
    val status = listOfNotNull(
        extras.cast.connected?.let { "📺 ${it.name}" },
        timerLabel(extras.timer)?.let { "🌙 $it" },
        if (player.track != null) trackStatus(player, rememberProgress(player, playlistActions.progress))
        else statusText(player),
    ).joinToString("  ·  ")
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = 12.dp,
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (player.track != null) {
                    TrackCover(name, player.track.id.videoId, Modifier.size(48.dp), corner = 10.dp)
                } else {
                    StationCover(name, favicon, Modifier.size(48.dp), corner = 10.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        status, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (player.track == null) PulseBars(player.isPlaying, Modifier.height(18.dp).padding(horizontal = 8.dp))
                IconButton(onClick = onTogglePlay) {
                    if (player.isBuffering) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (player.isPlaying) "Pausar" else "Reproducir",
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                if (player.track != null) {
                    IconButton(onClick = { playlistActions.onSkip(1) }) {
                        Icon(Icons.Rounded.SkipNext, "Canción siguiente", Modifier.size(28.dp))
                    }
                }
            }
            // Línea de directo con los colores del logo.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                        )
                    )
            )
        }
    }
}

/** Posición y duración de la canción, al día mientras se ve en pantalla. */
@Composable
internal fun rememberProgress(player: PlayerConnection.State, read: () -> Pair<Long, Long>): Pair<Long, Long> {
    var value by remember(player.track?.id) { mutableStateOf(0L to 0L) }
    LaunchedEffect(player.track?.id, player.isPlaying, player.isBuffering) {
        value = read()
        while (player.track != null && player.isPlaying) {
            delay(500)
            value = read()
        }
    }
    return value
}

private fun trackStatus(player: PlayerConnection.State, progress: Pair<Long, Long>): String {
    val (position, duration) = progress
    val time = when {
        player.error != null -> "No se pudo poner"
        player.isBuffering && duration == 0L -> "Cargando…"
        duration > 0 -> "${clock(position)} / ${clock(duration)}"
        else -> null
    }
    return listOfNotNull(player.track?.playlistName, time).joinToString(" · ")
}

fun statusText(player: PlayerConnection.State): String = when {
    player.track != null -> player.track.artist ?: player.track.playlistName
    player.isBuffering -> "Conectando…"
    player.nowPlaying != null -> player.nowPlaying
    player.isPlaying -> "En directo"
    else -> "En pausa"
}

@Composable
private fun ThemeMenu(current: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.Contrast, contentDescription = "Tema")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ThemeMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(mode.label) },
                    leadingIcon = { RadioButton(selected = mode == current, onClick = null) },
                    onClick = {
                        onSelect(mode)
                        open = false
                    },
                )
            }
        }
    }
}


/** Orden de la lista «Más emisoras». */
enum class StationSort(val label: String, val hint: String) {
    POPULAR("Más escuchadas", "de la más escuchada a la menos"),
    NAME("A-Z", "por orden alfabético"),
    QUALITY("Mejor sonido", "de mejor a peor calidad de sonido"),
}

private fun sortStations(list: List<Station>, sort: StationSort): List<Station> = when (sort) {
    // Radio Browser ya las da de la más escuchada a la menos.
    StationSort.POPULAR -> list
    StationSort.NAME -> list.sortedBy { it.name.trim().trimStart('#', ' ', '.', '-').lowercase() }
    StationSort.QUALITY -> list.sortedByDescending { it.bitrate }
}

@Composable
private fun SortChips(selected: StationSort, onSort: (StationSort) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StationSort.entries.forEach { s ->
            FilterChip(
                selected = s == selected,
                onClick = { onSort(s) },
                label = { Text(s.label) },
                shape = CircleShape,
            )
        }
    }
}