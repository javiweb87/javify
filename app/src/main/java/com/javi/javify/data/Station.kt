package com.javi.javify.data

/** Una emisora de radio por internet. */
data class Station(
    val id: String,
    val name: String,
    val streamUrl: String,
    val faviconUrl: String? = null,
    val country: String? = null,
    val tags: String? = null,
    val codec: String? = null,
    val bitrate: Int = 0,
)
