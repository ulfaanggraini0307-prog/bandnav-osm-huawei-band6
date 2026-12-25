package com.bandnav.osm.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDeep = Color(0xFF0A0F1A)
val SurfaceDark = Color(0xFF111827)
val SurfaceCard = Color(0xFF182235)
val SurfaceElevated = Color(0xFF212E45)
val Emerald = Color(0xFF00E5A3)
val EmeraldDark = Color(0xFF00A876)
val CyanAccent = Color(0xFF38BDF8)
val AmberWarn = Color(0xFFF59E0B)
val RedAlert = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF8FAFC)
val TextMuted = Color(0xFF94A3B8)
val BorderSubtle = Color(0xFF27354E)

private val BandNavColorScheme = darkColorScheme(
    primary = Emerald,
    onPrimary = Color(0xFF04140F),
    secondary = CyanAccent,
    onSecondary = Color(0xFF04121D),
    tertiary = AmberWarn,
    background = BgDeep,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextMuted,
    error = RedAlert,
    onError = Color.White,
    outline = BorderSubtle,
)

@Composable
fun BandNavTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BandNavColorScheme,
        content = content,
    )
}
