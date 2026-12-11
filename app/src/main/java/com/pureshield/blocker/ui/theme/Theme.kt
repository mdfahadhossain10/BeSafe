package com.pureshield.blocker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF05070B)
val SurfaceDark = Color(0xFF0D1119)
val SurfaceElevated = Color(0xFF151C28)
val BorderDark = Color(0xFF1F2937)
val EmeraldPrimary = Color(0xFF10B981)
val SkyAccent = Color(0xFF38BDF8)
val DangerRed = Color(0xFFEF4444)
val WarnAmber = Color(0xFFF59E0B)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

private val PureShieldDarkColors = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color(0xFF04130D),
    secondary = SkyAccent,
    onSecondary = Color(0xFF061621),
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderDark,
    error = DangerRed,
    onError = Color.White
)

@Composable
fun PureShieldTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PureShieldDarkColors,
        content = content
    )
}
