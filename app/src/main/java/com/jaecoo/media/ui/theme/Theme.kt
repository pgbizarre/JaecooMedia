package com.jaecoo.media.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

val BgDark = Color(0xFF0B0F14)
val SurfaceDark = Color(0xFF141A22)
val SurfaceElevated = Color(0xFF1C2430)
val BorderSubtle = Color(0xFF283344)
val AccentCyan = Color(0xFF38BDF8)
val AccentBlue = Color(0xFF2563EB)
val YouTubeRed = Color(0xFFEF4444)
val FavoriteGold = Color(0xFFFBBF24)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

private val JaecooColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF031525),
    secondary = AccentBlue,
    onSecondary = Color.White,
    tertiary = YouTubeRed,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle
)

val LocalBaseDensity = staticCompositionLocalOf<Density?> { null }
private const val APP_FONT_SCALE_MULTIPLIER = 1.25f

@Composable
fun JaecooMediaTheme(content: @Composable () -> Unit) {
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * APP_FONT_SCALE_MULTIPLIER
        )
    }
    CompositionLocalProvider(
        LocalBaseDensity provides baseDensity,
        LocalDensity provides scaledDensity
    ) {
        MaterialTheme(
            colorScheme = JaecooColorScheme,
            content = content
        )
    }
}
