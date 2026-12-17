package com.javi.javify.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.absoluteValue

/** Degradados propios de Javify para las portadas: neón sobre noche. */
private val CoverGradients = listOf(
    listOf(Color(0xFF00E5FF), Color(0xFF3D2BFF)),
    listOf(Color(0xFFB6FF00), Color(0xFF00B3A4)),
    listOf(Color(0xFFFF3DCB), Color(0xFF6A00FF)),
    listOf(Color(0xFFFF8A00), Color(0xFFFF2E63)),
    listOf(Color(0xFF00E5FF), Color(0xFFB6FF00)),
    listOf(Color(0xFF8C7CFF), Color(0xFF00E5FF)),
    listOf(Color(0xFFFFD60A), Color(0xFFFF5E00)),
)

fun coverColors(seed: String): List<Color> =
    CoverGradients[seed.hashCode().absoluteValue % CoverGradients.size]

private fun initials(name: String): String {
    // "SomaFM · Groove Salad" -> "GS": se queda con la parte más descriptiva.
    val main = name.split("·", "|", "-", "–").last().trim().ifBlank { name }
    return main.split(" ").filter { it.firstOrNull()?.isLetterOrDigit() == true }
        .take(2).joinToString("") { it.first().uppercase() }.ifBlank { "♪" }
}

/**
 * Portada de una emisora: degradado con sus iniciales y, si la emisora tiene
 * logo, el logo encima en una tarjeta blanca para que siempre se lea.
 */
@Composable
fun StationCover(
    name: String,
    faviconUrl: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    /** Portada pequeña: el logo ocupa toda la portada para que se reconozca. */
    compact: Boolean = false,
) {
    var logoLoaded by remember(faviconUrl) { mutableStateOf(false) }
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(coverColors(name))),
        contentAlignment = Alignment.Center,
    ) {
        val size = maxWidth
        if (!logoLoaded) {
            Text(
                initials(name),
                color = Color.White.copy(alpha = 0.92f),
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.34f).sp,
                letterSpacing = (-1).sp,
            )
        }
        if (!faviconUrl.isNullOrBlank()) {
            Box(
                Modifier
                    .fillMaxSize(if (compact) 1f else 0.62f)
                    .clip(RoundedCornerShape(if (compact) corner else corner * 0.6f))
                    .background(if (logoLoaded) Color.White else Color.Transparent)
                    .padding(size * if (compact) 0.08f else 0.06f),
            ) {
                AsyncImage(
                    model = faviconUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    onSuccess = { logoLoaded = true },
                    onError = { logoLoaded = false },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Rosa neón de los favoritos (el mismo que en las portadas). */
val FavoriteColor = Color(0xFFFF3DCB)

/** Corazón sobre una portada: círculo oscuro translúcido para que se vea siempre. */
@Composable
fun FavoriteBadge(
    isFavorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
) {
    val scale by animateFloatAsState(if (isFavorite) 1f else 0.9f, spring(dampingRatio = 0.4f), label = "fav")
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (isFavorite) "Quitar de favoritas" else "Añadir a favoritas",
            tint = if (isFavorite) FavoriteColor else Color.White,
            modifier = Modifier.size(size * 0.58f).scale(scale),
        )
    }
}

/** Barras de ecualizador animadas: el "pulso" de Javify. */
@Composable
fun PulseBars(
    playing: Boolean,
    modifier: Modifier = Modifier,
    bars: Int = 4,
    barWidth: Dp = 3.dp,
    gap: Dp = 2.dp,
    colors: List<Color> = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary),
) {
    // En pausa no se anima nada: así la pantalla no se redibuja 60 veces por segundo sin motivo.
    val transition = if (playing) rememberInfiniteTransition(label = "pulse") else null
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(bars) { i ->
            val still = listOf(0.35f, 0.6f, 0.45f, 0.7f, 0.3f)[i % 5]
            val height = transition?.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(durationMillis = 380 + (i * 137) % 420, easing = FastOutSlowInEasing),
                    RepeatMode.Reverse,
                ),
                label = "bar$i",
            )?.value ?: still
            Box(
                Modifier
                    .width(barWidth)
                    .fillMaxHeight(height)
                    .clip(RoundedCornerShape(barWidth / 2))
                    .background(Brush.verticalGradient(colors.reversed())),
            )
        }
    }
}

/** Ancho completo de barras para la pantalla de reproducción. */
@Composable
fun WidePulse(playing: Boolean, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val count = ((maxWidth.value + 4) / 10).toInt().coerceAtLeast(8)
        PulseBars(playing, bars = count, barWidth = 6.dp, gap = 4.dp, modifier = Modifier.fillMaxSize())
    }
}
