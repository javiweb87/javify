package com.javi.javify.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta "Synthwave": noche violácea, magenta y ámbar, como el logo Latido.
private val SynthDark = darkColorScheme(
    primary = Color(0xFFFF2E97),        // magenta neón
    onPrimary = Color(0xFF2A0016),
    secondary = Color(0xFFFFB800),      // ámbar
    onSecondary = Color(0xFF2A1C00),
    secondaryContainer = Color(0xFF33240A),
    onSecondaryContainer = Color(0xFFFFE08A),
    background = Color(0xFF0C0612),
    surface = Color(0xFF151019),
    surfaceVariant = Color(0xFF201826),
    onBackground = Color(0xFFEDEFF5),
    onSurface = Color(0xFFEDEFF5),
    onSurfaceVariant = Color(0xFFA4A8B8),
    outline = Color(0xFF3A3D4D),
)

private val SynthLight = lightColorScheme(
    primary = Color(0xFFC2006A),        // magenta oscuro, legible sobre claro
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF8A5A00),      // ámbar oscurecido
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE2A8),
    onSecondaryContainer = Color(0xFF2A1C00),
    background = Color(0xFFF6F7FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFFBE8F1),
    onBackground = Color(0xFF0B0B12),
    onSurface = Color(0xFF0B0B12),
    onSurfaceVariant = Color(0xFF4F5363),
    outline = Color(0xFFC3C6D2),
)

// Tipografía más rotunda: títulos gruesos y compactos, texto secundario aireado.
private val Base = Typography()
private val JavifyType = Typography(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.Bold),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = Base.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
)

@Composable
fun JavifyTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) SynthDark else SynthLight,
        typography = JavifyType,
        content = content,
    )
}
