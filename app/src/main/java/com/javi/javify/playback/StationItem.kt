package com.javi.javify.playback

import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.javi.javify.data.Station

/**
 * MediaItem de una emisora. Desde la interfaz la URI viaja en requestMetadata
 * (el servicio la reconstruye); [withUri] la pone ya, para usarlo dentro del servicio.
 */
fun stationMediaItem(station: Station, withUri: Boolean = false): MediaItem {
    val info = listOfNotNull(station.country, station.tags).joinToString(" · ").ifBlank { null }
    val metadata = MediaMetadata.Builder()
        .setTitle(station.name)
        .setStation(station.name)
        .setArtist(info)
        .setArtworkUri(station.faviconUrl?.toUri())
        // Para Android Auto: es una emisora que se puede poner, no una carpeta.
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
        // El servicio cambia el artista por el nombre de la emisora cuando se sabe la canción;
        // aquí guarda el texto original para volver a él.
        .setExtras(bundleOf(PlaybackService.EXTRA_INFO to info))
        .build()
    return MediaItem.Builder()
        .setMediaId(station.id)
        .setMediaMetadata(metadata)
        .apply { if (withUri) setUri(station.streamUrl) }
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setMediaUri(station.streamUrl.toUri())
                .setExtras(bundleOf(PlaybackService.EXTRA_MIME to mimeFor(station)))
                .build()
        )
        .build()
}

/** Tipo de audio para el receptor de Chromecast, a partir del códec que anuncia la radio. */
private fun mimeFor(station: Station): String {
    val url = station.streamUrl.lowercase()
    if (".m3u8" in url) return "application/x-mpegURL"
    return when (station.codec?.uppercase()?.trim()) {
        "AAC", "AAC+", "AACP", "HE-AAC" -> "audio/aac"
        "OGG", "VORBIS" -> "audio/ogg"
        "OPUS" -> "audio/ogg"
        "FLAC" -> "audio/flac"
        else -> "audio/mpeg"
    }
}
