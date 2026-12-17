package com.javi.javify.playback

import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.javi.javify.data.Playlist
import com.javi.javify.data.Track

/** Id de una canción en el reproductor: «yt/lista/vídeo». Sin vídeo, es la lista entera. */
data class TrackId(val playlistId: String, val videoId: String) {
    override fun toString() = "$PREFIX$playlistId/$videoId"

    companion object {
        private const val PREFIX = "yt/"

        fun parse(mediaId: String?): TrackId? {
            if (mediaId == null || !mediaId.startsWith(PREFIX)) return null
            val parts = mediaId.removePrefix(PREFIX).split("/")
            return if (parts.size == 2) TrackId(parts[0], parts[1]) else null
        }
    }
}

const val EXTRA_SHUFFLE = "javify.shuffle"

fun trackMediaItem(playlist: Playlist, track: Track): MediaItem = MediaItem.Builder()
    .setMediaId(TrackId(playlist.id, track.videoId).toString())
    .setUri("${YouTubeDataSource.SCHEME}://v/${track.videoId}")
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(playlist.title)
            .setArtworkUri(track.thumbUrl.toUri())
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
    )
    .build()

/**
 * Lo que envía la app para poner una lista: solo el id. El servicio monta la cola entera
 * empezando por [videoId] (o por el principio, o en orden aleatorio).
 */
fun playlistRequest(playlistId: String, videoId: String? = null, shuffle: Boolean = false): MediaItem =
    MediaItem.Builder()
        .setMediaId(TrackId(playlistId, videoId.orEmpty()).toString())
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder().setExtras(bundleOf(EXTRA_SHUFFLE to shuffle)).build()
        )
        .build()
