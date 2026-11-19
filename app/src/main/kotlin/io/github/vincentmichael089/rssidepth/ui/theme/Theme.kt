package io.github.vincentmichael089.rssidepth.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.vincentmichael089.rssidepth.format.UnitFormatter

/** Colour-blind safe pair (Okabe-Ito): blue for known (paired) devices, orange for unknown. */
object DeviceColors {
    val Known = Color(0xFF0072B2)
    val Unknown = Color(0xFFE69F00)
}

internal val LightColors = lightColorScheme(
    primary = Color(0xFF00405F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE5F6),
    onPrimaryContainer = Color(0xFF00202F),
    secondary = Color(0xFF3A4A55),
    error = Color(0xFF9B0000),
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD0FF),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF004B6F),
    onPrimaryContainer = Color(0xFFCDE5FF),
    secondary = Color(0xFFC3D2DC),
    error = Color(0xFFFFB4AB),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF101418),
    onSurface = Color.White,
)

val LocalUnitFormatter = staticCompositionLocalOf { UnitFormatter() }

@Composable
fun GemasTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    unitFormatter: UnitFormatter = UnitFormatter(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalUnitFormatter provides unitFormatter) {
        MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
    }
}
