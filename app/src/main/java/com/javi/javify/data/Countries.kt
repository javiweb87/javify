package com.javi.javify.data

import java.util.Locale

/** Utilidades para mostrar países a partir del código ISO que da Radio Browser. */
object Countries {
    const val SPAIN = "ES"
    private val spanish = Locale("es", "ES")

    fun name(code: String): String =
        Locale("", code).getDisplayCountry(spanish).ifBlank { code }

    /** Bandera emoji a partir de las dos letras del código. */
    fun flag(code: String): String {
        if (code.length != 2 || !code.all { it.isLetter() }) return ""
        val up = code.uppercase()
        return String(Character.toChars(0x1F1E6 + (up[0] - 'A'))) +
            String(Character.toChars(0x1F1E6 + (up[1] - 'A')))
    }

    /** España primero y después los países con más emisoras en la lista. */
    fun top(stations: List<Station>, max: Int = 8): List<String> {
        val counted = stations.mapNotNull { it.country?.uppercase()?.takeIf { c -> c.length == 2 } }
            .groupingBy { it }.eachCount()
            .filterKeys { it != SPAIN }
            .entries.sortedByDescending { it.value }
            .map { it.key }
        return listOf(SPAIN) + counted.take(max - 1)
    }
}
