package com.pureshield.blocker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF05070B)
val SurfaceDark = Color(0xFF0D1119)
val SurfaceElevatedDark = Color(0xFF151C28)
val BorderDark = Color(0xFF1F2937)

val BgLight = Color(0xFFF4F6FA)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceElevatedLight = Color(0xFFE7ECF3)
val BorderLight = Color(0xFFD5DCE6)

val EmeraldPrimary = Color(0xFF10B981)
val EmeraldLightPrimary = Color(0xFF059669)
val SkyAccent = Color(0xFF38BDF8)
val SkyLightAccent = Color(0xFF0284C7)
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
    surfaceVariant = SurfaceElevatedDark,
    onSurfaceVariant = TextSecondary,
    outline = BorderDark,
    error = DangerRed,
    onError = Color.White
)

private val PureShieldLightColors = lightColorScheme(
    primary = EmeraldLightPrimary,
    onPrimary = Color.White,
    secondary = SkyLightAccent,
    onSecondary = Color.White,
    background = BgLight,
    onBackground = Color(0xFF0F172A),
    surface = SurfaceLight,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = SurfaceElevatedLight,
    onSurfaceVariant = Color(0xFF475569),
    outline = BorderLight,
    error = Color(0xFFDC2626),
    onError = Color.White
)

@Composable
fun PureShieldTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) PureShieldDarkColors else PureShieldLightColors,
        content = content
    )
}
