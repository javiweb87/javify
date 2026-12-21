package com.javi.javify

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.lifecycleScope
import com.javi.javify.data.Favorites
import com.javi.javify.data.History
import com.javi.javify.data.ThemeMode
import com.javi.javify.data.ThemeSettings
import kotlinx.coroutines.launch
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import android.content.Intent
import com.javi.javify.alarm.AlarmActivity
import com.javi.javify.alarm.AlarmRinger
import com.javi.javify.alarm.AlarmScheduler
import com.javi.javify.alarm.AlarmStore
import com.javi.javify.ui.AlarmSheet
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.javi.javify.playback.CastDevices
import com.javi.javify.playback.PlayerConnection
import com.javi.javify.playback.SleepTimer
import com.javi.javify.ui.ExtrasActions
import com.javi.javify.ui.ExtrasUi
import com.javi.javify.ui.JavifyScreen
import com.javi.javify.ui.JavifyTheme
import com.javi.javify.ui.MainViewModel
import com.javi.javify.ui.AddPlaylistSheet
import com.javi.javify.ui.AddToListSheet
import com.javi.javify.ui.PlaylistActions
import com.javi.javify.ui.withListNames
import com.javi.javify.ui.PlaylistsUi
import com.javi.javify.ui.PlaylistsViewModel
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.javi.javify.update.UpdateDialog
import com.javi.javify.update.Updater
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import com.javi.javify.update.UpdateViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val updates: UpdateViewModel by viewModels()
    private val playlists: PlaylistsViewModel by viewModels()
    private lateinit var player: PlayerConnection
    private lateinit var themeSettings: ThemeSettings
    private lateinit var favorites: Favorites
    private lateinit var history: History
    private lateinit var cast: CastDevices
    private lateinit var extrasActions: ExtrasActions

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* opcional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Logos: caché en disco de 20 MB como mucho (Coil, por defecto, puede usar hasta 250 MB).
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .diskCache {
                    DiskCache.Builder()
                        .directory(cacheDir.resolve("logos"))
                        .maxSizeBytes(20L * 1024 * 1024)
                        .build()
                }
                .build()
        )
        // Borra el APK de una actualización que ya está instalada.
        Updater.cleanInstalled(this)
        player = PlayerConnection(this)
        themeSettings = ThemeSettings(this)
        favorites = Favorites(this)
        history = History(this)
        cast = CastDevices(this)
        extrasActions = ExtrasActions(
            onCastScan = cast::setScanning,
            onCastConnect = cast::connect,
            onCastDisconnect = cast::disconnect,
            onTimer = SleepTimer::start,
            onTimerEndOfSong = SleepTimer::startEndOfSong,
            onTimerCancel = SleepTimer::cancel,
        )

        // Android 13+: permiso para ver los controles en la notificación.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (savedInstanceState == null) handleShared(intent)

        // Abre en el último género que escuchaste.
        lifecycleScope.launch { viewModel.start(themeSettings.lastGenre(), themeSettings.lastCountry()) }

        // Carga la alarma guardada y la vuelve a programar (por si se perdió).
        AlarmStore.get(this)
        AlarmScheduler.reschedule(this)

        // Al abrir la app, mira si hay una versión nueva publicada.
        updates.checkOnce()

        setContent {
            val themeMode by themeSettings.mode.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Iconos de la barra de estado acordes al tema elegido.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT,
                    ) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT,
                    ) { dark },
                )
                onDispose {}
            }
            JavifyTheme(darkTheme = dark) {
                val ui by viewModel.ui.collectAsStateWithLifecycle()
                val playerState by player.state.collectAsStateWithLifecycle()
                val favoriteStations by favorites.stations.collectAsStateWithLifecycle(emptyList())
                val recentStations by history.stations.collectAsStateWithLifecycle(emptyList())
                val playedSongs by history.songs.collectAsStateWithLifecycle(emptyList())
                val castState by cast.state.collectAsStateWithLifecycle()
                val timerState by SleepTimer.state.collectAsStateWithLifecycle()
                val alarm by AlarmStore.config.collectAsStateWithLifecycle()
                val myLists by playlists.playlists.collectAsStateWithLifecycle()
                val unavailable by playlists.unavailable.collectAsStateWithLifecycle()
                val refreshing by playlists.refreshing.collectAsStateWithLifecycle()
                val listSearch by playlists.search.collectAsStateWithLifecycle()
                val addList by playlists.add.collectAsStateWithLifecycle()
                val listMessage by playlists.message.collectAsStateWithLifecycle()
                var openPlaylist by rememberSaveable { mutableStateOf<String?>(null) }
                val playlistActions = remember {
                    PlaylistActions(
                        onAdd = { playlists.openAdd() },
                        onPlay = { list, track, shuffle -> player.playPlaylist(list.id, track?.videoId, shuffle) },
                        onRefresh = playlists::refresh,
                        onRename = playlists::rename,
                        onDelete = { playlists.delete(it.id) },
                        onSearch = playlists::setQuery,
                        onRetrySearch = playlists::retrySearch,
                        onPeek = playlists::peek,
                        onAddFound = playlists::addFound,
                        onSongsMode = playlists::setSongsMode,
                        onPlaySong = { track -> player.playPlaylist(playlists.songQueue(), track.videoId) },
                        onPick = playlists::pick,
                        onRemoveTrack = playlists::removeFromList,
                        onSkip = player::skipTrack,
                        onSeek = player::seekTo,
                        progress = player::progress,
                    )
                }
                LaunchedEffect(listMessage) {
                    listMessage?.let {
                        Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show()
                        playlists.messageShown()
                    }
                }
                var showAlarm by rememberSaveable { mutableStateOf(false) }
                JavifyScreen(
                    ui = ui,
                    player = playerState.withListNames(myLists),
                    themeMode = themeMode,
                    onThemeMode = { mode -> lifecycleScope.launch { themeSettings.set(mode) } },
                    onGenre = { genre ->
                        val changed = genre != ui.genre
                        viewModel.load(genre)
                        lifecycleScope.launch {
                            themeSettings.setLastGenre(genre)
                            if (changed) themeSettings.setLastCountry(null)
                        }
                    },
                    onRefresh = { viewModel.load() },
                    onStation = { station ->
                        player.play(station)
                        lifecycleScope.launch { history.addStation(station) }
                    },
                    onTogglePlay = player::togglePlayPause,
                    favorites = favoriteStations,
                    onToggleFavorite = { station -> lifecycleScope.launch { favorites.toggle(station) } },
                    extras = ExtrasUi(cast = castState, timer = timerState),
                    actions = extrasActions,
                    alarmOn = alarm.nextTrigger() != null,
                    onAlarm = { showAlarm = true },
                    onCountry = { code ->
                        viewModel.setCountry(code)
                        lifecycleScope.launch { themeSettings.setLastCountry(code) }
                    },
                    onQuery = viewModel::setQuery,
                    recents = recentStations,
                    songs = playedSongs,
                    onClearSongs = { lifecycleScope.launch { history.clearSongs() } },
                    playlists = PlaylistsUi(myLists, unavailable, refreshing, listSearch),
                    playlistActions = playlistActions,
                    openPlaylist = openPlaylist,
                    onPlaylistOpened = { openPlaylist = null },
                )
                val picking by playlists.picking.collectAsStateWithLifecycle()
                picking?.let { track ->
                    AddToListSheet(
                        track = track,
                        lists = myLists.filter { it.own },
                        onAdd = { list -> playlists.addToList(list, track) },
                        onCreate = { name -> playlists.createList(name, track) },
                        onDismiss = { playlists.pick(null) },
                    )
                }
                if (addList.open) {
                    AddPlaylistSheet(
                        state = addList,
                        saved = myLists.map { it.id }.toSet(),
                        onText = playlists::setText,
                        onToggle = playlists::toggle,
                        onImport = { playlists.import { openPlaylist = it } },
                        onDismiss = playlists::closeAdd,
                    )
                }
                if (showAlarm) {
                    val current = ui.stations.firstOrNull { it.id == playerState.stationId }
                        ?: favoriteStations.firstOrNull { it.id == playerState.stationId }
                        ?: recentStations.firstOrNull { it.id == playerState.stationId }
                    AlarmSheet(
                        config = alarm,
                        favorites = favoriteStations,
                        current = current,
                        onChange = { AlarmScheduler.apply(this@MainActivity, it) },
                        onTest = {
                            AlarmScheduler.test(this@MainActivity)
                            showAlarm = false
                        },
                        onDismiss = { showAlarm = false },
                    )
                }
                val updateState by updates.state.collectAsStateWithLifecycle()
                UpdateDialog(
                    state = updateState,
                    onUpdate = { updates.downloadAndInstall(this@MainActivity, it) },
                    onDismiss = updates::dismiss,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShared(intent)
    }

    /** «Compartir › Javify» desde YouTube: abre «Añadir lista» con el enlace puesto. */
    private fun handleShared(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let(playlists::openAdd)
    }

    override fun onStart() {
        super.onStart()
        cast.setForeground(true)
    }

    override fun onStop() {
        cast.setForeground(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Si la alarma está sonando y abres Javify, te enseña la pantalla para pararla.
        if (AlarmRinger.isRinging) startActivity(Intent(this, AlarmActivity::class.java))
    }

    override fun onDestroy() {
        player.release()
        cast.release()
        super.onDestroy()
    }
}
