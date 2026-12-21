package com.javi.javify.playback

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.javi.javify.data.Favorites
import com.javi.javify.data.Genre
import com.javi.javify.data.History
import com.javi.javify.data.Playlist
import com.javi.javify.data.Playlists
import com.javi.javify.data.Station
import com.javi.javify.data.StationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Menú de emisoras para Android Auto (y otros mandos que navegan, como el del coche):
 *
 *   Javify (Android Auto enseña cada carpeta de aquí como una pestaña; caben 4 como mucho)
 *   ├── Favoritas
 *   ├── Recientes
 *   ├── Mis listas (las importadas de YouTube: «Aleatorio» y luego sus canciones)
 *   └── Secciones
 *       └── Radios de España, Lofi, Rock… (las de la app)
 *
 * Android Auto solo envía el id de la emisora al pulsarla: aquí se guarda cada emisora
 * mostrada para poder reproducirla después.
 */
class AutoLibrary(
    context: Context,
    private val scope: CoroutineScope,
    /** Prepara los MediaItem ya resueltos para el reproductor actual (móvil o Cast). */
    private val prepare: (MediaSession, List<MediaItem>, start: Int) -> MediaSession.MediaItemsWithStartPosition,
) : MediaLibrarySession.Callback {

    private val favorites = Favorites(context)
    private val history = History(context)
    private val repository = StationRepository()
    private val playlists = Playlists.get(context)

    /** Emisoras ya mostradas, por id. */
    private val known = ConcurrentHashMap<String, Station>()
    /** Listas de cada sección, para no preguntar a internet cada vez que se abre. */
    private val genreCache = ConcurrentHashMap<Genre, Pair<Long, List<Station>>>()

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val root = folder(ROOT, "Javify")
        // Que Android Auto lo muestre todo en lista (las carpetas no tienen imagen).
        val extras = Bundle().apply {
            putInt(CONTENT_STYLE_BROWSABLE, STYLE_LIST)
            putInt(CONTENT_STYLE_PLAYABLE, STYLE_LIST)
        }
        return Futures.immediateFuture(
            LibraryResult.ofItem(root, LibraryParams.Builder().setExtras(extras).build())
        )
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val folders = when (parentId) {
            ROOT -> listOf(folder(FAVORITES, "Favoritas"), folder(RECENT, "Recientes"), folder(PLAYLISTS, "Mis listas"), folder(SECTIONS, "Secciones"))
            SECTIONS -> Genre.entries.map { folder(GENRE_PREFIX + it.name, it.label) }
            else -> null
        }
        if (folders != null) return Futures.immediateFuture(LibraryResult.ofItemList(folders, params))
        val future = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch {
            val items = runCatching { playlistItems(parentId) ?: stationItems(parentId) }
                .onFailure { Log.w(TAG, "No pude cargar $parentId", it) }
                .getOrDefault(emptyList())
            // Paginación por si el coche la pide (normalmente pide todo de golpe).
            val paged = if (pageSize in 1 until Int.MAX_VALUE) {
                items.drop(page * pageSize).take(pageSize)
            } else items
            future.set(LibraryResult.ofItemList(paged, params))
        }
        return future
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val future = SettableFuture.create<LibraryResult<MediaItem>>()
        scope.launch {
            val track = TrackId.parse(mediaId)
            val shuffleOf = mediaId.removePrefix(SHUFFLE_PREFIX).takeIf { mediaId.startsWith(SHUFFLE_PREFIX) }
            val item = if (shuffleOf != null) {
                playlists.find(shuffleOf)?.let(::shuffleItem)
            } else if (track != null) {
                playlists.find(track.playlistId)?.let { list ->
                    list.tracks.firstOrNull { it.videoId == track.videoId }?.let { trackMediaItem(list, it) }
                }
            } else find(mediaId)?.let { stationMediaItem(it, withUri = true) }
            future.set(
                if (item != null) LibraryResult.ofItem(item, null)
                else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            )
        }
        return future
    }

    /** Una canción de una lista (desde la app o el coche): se monta la cola con la lista entera. */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val request = mediaItems.singleOrNull()
        // «Aleatorio» del coche: la lista entera desordenada, empezando por una canción al azar.
        val shuffleOf = request?.mediaId?.takeIf { it.startsWith(SHUFFLE_PREFIX) }?.removePrefix(SHUFFLE_PREFIX)
        if (shuffleOf != null) {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                val list = playlists.find(shuffleOf)
                if (list == null || list.tracks.isEmpty()) {
                    future.setException(UnsupportedOperationException("Lista no encontrada"))
                } else {
                    future.set(prepare(mediaSession, list.tracks.shuffled().map { trackMediaItem(list, it) }, 0))
                }
            }
            return future
        }
        val id = TrackId.parse(request?.mediaId)
            ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        scope.launch {
            val list = playlists.find(id.playlistId)
            if (list == null || list.tracks.isEmpty()) {
                future.setException(UnsupportedOperationException("Lista no encontrada"))
                return@launch
            }
            val shuffle = request?.requestMetadata?.extras?.getBoolean(EXTRA_SHUFFLE) == true
            val tracks = if (shuffle) list.tracks.shuffled() else list.tracks
            val start = tracks.indexOfFirst { it.videoId == id.videoId }.coerceAtLeast(0)
            future.set(prepare(mediaSession, tracks.map { trackMediaItem(list, it) }, start))
        }
        return future
    }

    /**
     * La app manda la URI en requestMetadata; Android Auto solo manda el id.
     * En ese caso se busca la emisora y se apunta en Recientes.
     */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> {
        val future = SettableFuture.create<MutableList<MediaItem>>()
        scope.launch {
            val resolved = mediaItems.mapNotNull { item ->
                val uri = item.requestMetadata.mediaUri
                when {
                    uri != null -> item.buildUpon().setUri(uri).build()
                    item.localConfiguration != null -> item
                    else -> find(item.mediaId)?.let { station ->
                        runCatching { history.addStation(station) }
                        stationMediaItem(station, withUri = true)
                    }
                }
            }
            future.set(prepare(mediaSession, resolved, 0).mediaItems.toMutableList())
        }
        return future
    }

    /** Al conectar el coche (o pulsar play en unos cascos) sin nada sonando: la última emisora. */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        scope.launch {
            val last = runCatching { history.stations.first().firstOrNull() }.getOrNull()
            if (last == null) {
                future.setException(UnsupportedOperationException("Sin emisoras recientes"))
            } else {
                known[last.id] = last
                future.set(prepare(mediaSession, listOf(stationMediaItem(last, withUri = true)), 0))
            }
        }
        return future
    }

    /** «Mis listas» y el contenido de cada una, o null si [parentId] es otra cosa. */
    private suspend fun playlistItems(parentId: String): List<MediaItem>? = when {
        parentId == PLAYLISTS -> playlists.load().map {
            folder(PLAYLIST_PREFIX + it.id, it.title, MediaMetadata.MEDIA_TYPE_PLAYLIST)
        }
        parentId.startsWith(PLAYLIST_PREFIX) -> {
            val id = parentId.removePrefix(PLAYLIST_PREFIX)
            val list = playlists.load().firstOrNull { it.id == id }
            if (list == null || list.tracks.isEmpty()) emptyList()
            else listOf(shuffleItem(list)) + list.tracks.take(MAX_TRACKS).map { trackMediaItem(list, it) }
        }
        else -> null
    }

    /** Primera fila de cada lista en el coche: ponerla entera en aleatorio. */
    private fun shuffleItem(list: Playlist): MediaItem = MediaItem.Builder()
        .setMediaId(SHUFFLE_PREFIX + list.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Aleatorio")
                .setArtist("${list.tracks.size} canciones de ${list.title} al azar")
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                .build()
        )
        .build()

    private suspend fun stationItems(parentId: String): List<MediaItem> {
        val stations = stationsOf(parentId)
        stations.forEach { known[it.id] = it }
        return stations.map { stationMediaItem(it, withUri = true) }
    }

    private suspend fun stationsOf(parentId: String): List<Station> = when {
        parentId == FAVORITES -> favorites.stations.first()
        parentId == RECENT -> history.stations.first()
        parentId.startsWith(GENRE_PREFIX) -> {
            val genre = Genre.valueOf(parentId.removePrefix(GENRE_PREFIX))
            val cached = genreCache[genre]
            if (cached != null && System.currentTimeMillis() - cached.first < CACHE_MS) {
                cached.second
            } else {
                // En el coche basta con las más escuchadas: una lista corta se maneja mejor.
                repository.load(genre).stations.take(MAX_PER_GENRE).also {
                    if (it.isNotEmpty()) genreCache[genre] = System.currentTimeMillis() to it
                }
            }
        }
        else -> emptyList()
    }

    private suspend fun find(id: String): Station? =
        known[id]
            ?: favorites.stations.first().firstOrNull { it.id == id }
            ?: history.stations.first().firstOrNull { it.id == id }
            ?: Genre.entries.flatMap { it.curated }.firstOrNull { it.id == id }

    private fun folder(
        id: String,
        title: String,
        type: Int = MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(type)
                .build()
        )
        .build()

    private companion object {
        const val TAG = "AutoLibrary"
        const val ROOT = "root"
        const val FAVORITES = "favorites"
        const val RECENT = "recent"
        const val SECTIONS = "sections"
        const val PLAYLISTS = "playlists"
        const val PLAYLIST_PREFIX = "playlist:"
        const val SHUFFLE_PREFIX = "shuffle:"
        /** Canciones que se enseñan en el coche (al poner una, la cola lleva la lista entera). */
        const val MAX_TRACKS = 200
        const val GENRE_PREFIX = "genre:"
        const val CACHE_MS = 10 * 60 * 1000L
        const val MAX_PER_GENRE = 40

        const val CONTENT_STYLE_BROWSABLE = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        const val CONTENT_STYLE_PLAYABLE = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        const val STYLE_LIST = 1

    }
}
