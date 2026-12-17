package com.javi.javify.data

/** Emisora fija de SomaFM: radio sin anuncios financiada por sus oyentes. */
private fun soma(id: String, name: String, tags: String, logoExt: String = "png") = Station(
    id = "somafm-$id",
    name = "SomaFM · $name",
    streamUrl = "https://ice2.somafm.com/$id-128-mp3",
    faviconUrl = "https://api.somafm.com/logos/256/${id}256.$logoExt",
    country = "US",
    tags = tags,
    codec = "MP3",
    bitrate = 128,
)

/** Emisora fija española (URLs probadas a mano, dic. 2026). */
private fun es(
    id: String, name: String, url: String, tags: String,
    codec: String = "MP3", bitrate: Int = 128, logo: String? = null,
) = Station(
    id = "es-$id", name = name, streamUrl = url, faviconUrl = logo,
    country = "ES", tags = tags, codec = codec, bitrate = bitrate,
)

private const val STW = "https://playerservices.streamtheworld.com/api/livestream-redirect"

/**
 * Géneros de la app. Cada uno busca emisoras en Radio Browser por sus etiquetas
 * y puede traer emisoras fijas de confianza.
 *
 * Para añadir un género nuevo basta con añadir una entrada aquí (y su estilo
 * en ui/GenreStyle.kt): la interfaz lo muestra solo.
 */
enum class Genre(
    val label: String,
    val description: String,
    val tags: List<String>,
    val curated: List<Station> = emptyList(),
    /** Si no es null, la sección es «de un país»: busca por país en vez de por etiquetas. */
    val country: String? = null,
    /** Cómo nombrarlo dentro de una frase («buscar en …»). */
    val noun: String = label.lowercase(),
) {
    SPAIN(
        label = "Radios de España",
        description = "Los 40, SER, COPE, Rock FM y más",
        tags = emptyList(),
        country = "ES",
        noun = "radios de España",
        curated = listOf(
            es("los40", "LOS40", "$STW/LOS40.mp3", "pop, hits", logo = "https://los40es00.epimg.net/iconos/v1.x/v1.0/touch-apple.png"),
            es("ser", "Cadena SER", "$STW/CADENASER.mp3", "noticias, talk", logo = "https://cadenaser.com/pf/resources/img/favicon.png?d=320"),
            es("cope", "COPE", "https://net1-cope-rrcast.flumotion.com/cope/net1-low.mp3", "noticias, deportes", bitrate = 64, logo = "https://www.cope.es/favicon/cope/apple-touch-icon-192x192.png"),
            es("ondacero", "Onda Cero", "https://atres-live.ondacero.es/live/ondacero/bitrate_1.m3u8", "noticias, talk", codec = "AAC", logo = "https://static.ondacero.es/img/favicon.ico?ondacero"),
            es("rne", "RNE · Radio Nacional", "https://dispatcher.rndfnk.com/crtve/rne1/main/mp3/high", "noticias, pública", logo = "https://img2.rtve.es/a/3893534/square/?h=320"),
            es("radio3", "RNE · Radio 3", "https://dispatcher.rndfnk.com/crtve/rner3/main/mp3/high", "indie, alternativa, pública"),
            es("rockfm", "Rock FM", "https://rockfm-cope-rrcast.flumotion.com/cope/rockfm-low.mp3", "rock, classic rock", bitrate = 96, logo = "https://www.rockfm.fm/estaticos/apple-touch-icon-192x192.png"),
            es("europafm", "Europa FM", "https://atres-live.europafm.com/live/europafm/bitrate_1.m3u8", "pop, hits", codec = "AAC", logo = "https://static.mytuner.mobi/media/tvos_radios/049/europa-fm.da217982.jpg"),
            es("cadena100", "Cadena 100", "https://cadena100-cope-rrcast.flumotion.com/cope/cadena100-low.mp3", "pop, éxitos", logo = "https://www.cadena100.es/estaticos/apple-touch-icon-192x192.png"),
            es("kissfm", "Kiss FM", "https://bbkissfm.kissfmradio.cires21.com/bbkissfm.mp3", "pop, 80s, 90s", bitrate = 56, logo = "https://www.kissfm.es/wp-content/uploads/2024/10/Logo-KISS-FM_Negativo-Color.png"),
            es("dial", "Cadena Dial", "$STW/CADENADIAL.mp3", "música en español", logo = "https://www.cadenadial.com/wp-content/uploads/2024/03/cropped-512x512_favicon_dial-180x180.png"),
            es("marca", "Radio Marca", "$STW/RADIOMARCA_NACIONAL_SC", "deportes", logo = "https://www.marca.com/apple-touch-icon-precomposed.png"),
            es("los40classic", "LOS40 Classic", "$STW/LOS40_CLASSIC.mp3", "80s, 90s, clásicos", logo = "https://los40es00.epimg.net/iconos/v1.x/v1.0/touch-apple.png"),
            es("los40dance", "LOS40 Dance", "$STW/LOS40_DANCE_SC", "dance, electrónica", logo = "https://recursosweb.prisaradio.com/fotos/original/010002753887.png"),
            es("megastar", "MegaStar FM", "https://megastar-cope-rrcast.flumotion.com/cope/megastar-low.mp3", "pop, nuevos éxitos", logo = "https://www.megastar.fm/estaticos/apple-touch-icon-192x192.png"),
            es("radioclasica", "RNE · Radio Clásica", "https://dispatcher.rndfnk.com/crtve/rnerc/main/mp3/high", "clásica, pública"),
            es("flaixfm", "Flaix FM", "https://stream.flaixfm.cat/icecast", "dance, electrónica", codec = "AAC"),
        ),
    ),
    LOFI(
        label = "Lofi",
        description = "Beats tranquilos para trabajar",
        tags = listOf("lofi", "lo-fi", "chillhop"),
        curated = listOf(
            soma("fluid", "Fluid", "instrumental hip hop, chill", logoExt = "jpg"),
            soma("groovesalad", "Groove Salad", "chill, downtempo"),
        ),
    ),
    RELAX(
        label = "Relajante",
        description = "Ambient y calma para desconectar",
        tags = listOf("relaxing", "meditation", "ambient"),
        curated = listOf(
            soma("dronezone", "Drone Zone", "ambient, relax"),
            soma("deepspaceone", "Deep Space One", "ambient, space"),
        ),
    ),
    NATURE(
        label = "Naturaleza",
        description = "Lluvia, bosque, mar y viento",
        tags = listOf("nature sounds", "sounds of nature", "nature", "rain", "forest"),
    ),
    JAZZ(
        label = "Jazz",
        description = "Smooth, clásico y bossa nova",
        tags = listOf("jazz", "smooth jazz", "bossa nova"),
        curated = listOf(
            soma("sonicuniverse", "Sonic Universe", "jazz, nu jazz"),
            soma("bossa", "Bossa Beyond", "bossa nova, jazz", logoExt = "jpg"),
            soma("secretagent", "Secret Agent", "lounge, jazz"),
        ),
    ),
    ROCK(
        label = "Rock",
        description = "Clásico, duro e indie",
        tags = listOf("classic rock", "hard rock", "rock"),
        curated = listOf(
            soma("seventies", "Left Coast 70s", "classic rock, 70s", logoExt = "jpg"),
            soma("indiepop", "Indie Pop Rocks!", "indie rock"),
            soma("metal", "Metal Detector", "metal, hard rock"),
        ),
    ),
    TECHNO(
        label = "Techno",
        description = "Electrónica para la pista",
        tags = listOf("techno", "minimal techno"),
        curated = listOf(
            Station(
                id = "technofm-192",
                name = "Techno.FM",
                streamUrl = "http://stream.techno.fm/radio1-192k.mp3",
                country = "CA",
                tags = "techno",
                codec = "MP3",
                bitrate = 192,
            ),
            Station(
                id = "intergalactic-cbs",
                name = "Intergalactic FM · CBS",
                streamUrl = "https://radio.intergalactic.fm/1",
                country = "NL",
                tags = "techno, electro",
                codec = "MP3",
            ),
            soma("thetrip", "The Trip", "progressive house, trance", logoExt = "jpg"),
            soma("beatblender", "Beat Blender", "deep house, electronic"),
        ),
    ),
    DANCE90(
        label = "Dance 90s",
        description = "Eurodance y clásicos de pista",
        tags = listOf("90s dance", "eurodance"),
    ),
}
