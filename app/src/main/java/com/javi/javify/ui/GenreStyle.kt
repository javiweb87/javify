package com.javi.javify.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Nightlife
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.javi.javify.data.Genre

/** Icono y degradado neón de cada género. */
data class GenreStyle(val icon: ImageVector, val from: Color, val to: Color) {
    val brush: Brush get() = Brush.linearGradient(listOf(from, to))
}

val Genre.style: GenreStyle
    get() = when (this) {
        Genre.SPAIN -> GenreStyle(Icons.Rounded.Radio, Color(0xFFFF1744), Color(0xFFFFD600))
        Genre.LOFI ->GenreStyle(Icons.Rounded.Headphones, Color(0xFF00E5FF), Color(0xFF7C4DFF))
        Genre.RELAX -> GenreStyle(Icons.Rounded.Spa, Color(0xFF1DE9B6), Color(0xFF2979FF))
        Genre.NATURE -> GenreStyle(Icons.Rounded.Forest, Color(0xFF00C853), Color(0xFFB6FF00))
        Genre.JAZZ -> GenreStyle(Icons.Rounded.Piano, Color(0xFFFFAB00), Color(0xFFFF4081))
        Genre.ROCK -> GenreStyle(Icons.Rounded.ElectricBolt, Color(0xFFFF1744), Color(0xFFFF9100))
        Genre.TECHNO -> GenreStyle(Icons.Rounded.GraphicEq, Color(0xFFD500F9), Color(0xFF3D5AFE))
        Genre.DANCE90 -> GenreStyle(Icons.Rounded.Nightlife, Color(0xFFFF4081), Color(0xFFFFEA00))
    }

private val Ink = Color(0xFF07070C)

/** Tarjeta del género actual: al tocarla abre el selector. */
@Composable
fun GenreBanner(genre: Genre, count: Int, loading: Boolean, onClick: () -> Unit) {
    val style = genre.style
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = style.from, spotColor = style.to)
            .clip(RoundedCornerShape(22.dp))
            .background(style.brush)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(Ink.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(style.icon, null, tint = Ink, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("SECCIÓN", style = MaterialTheme.typography.labelSmall, color = Ink.copy(alpha = 0.7f))
            Text(
                genre.label,
                // Los nombres largos («Radios de España») caben en una línea con letra algo menor.
                style = if (genre.label.length > 12) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // Sin descripción: no cabía junto a «Cambiar» y se cortaba (la ves en el selector).
        }
        Row(
            Modifier.clip(CircleShape).background(Ink.copy(alpha = 0.85f)).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Cambiar", style = MaterialTheme.typography.labelLarge, color = style.from)
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = style.from, modifier = Modifier.size(20.dp))
        }
    }
}

/** Selector de géneros: hoja inferior con una cuadrícula de tarjetas neón. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenrePickerSheet(selected: Genre?, onPick: (Genre) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("¿Qué te apetece?", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Elige un tipo de música. Todas las emisoras son gratuitas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Genre.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { genre ->
                        GenreTile(genre, genre == selected, Modifier.weight(1f)) { onPick(genre) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun GenreTile(genre: Genre, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val style = genre.style
    Box(
        modifier
            .height(124.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(style.brush)
            .then(
                if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(20.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Icon(style.icon, null, tint = Ink, modifier = Modifier.size(28.dp))
        if (isSelected) {
            Icon(
                Icons.Rounded.CheckCircle, "Seleccionado", tint = Ink,
                modifier = Modifier.align(Alignment.TopEnd).size(22.dp),
            )
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            Text(genre.label, style = MaterialTheme.typography.titleMedium, color = Ink)
            Text(
                genre.description, style = MaterialTheme.typography.bodySmall,
                color = Ink.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
