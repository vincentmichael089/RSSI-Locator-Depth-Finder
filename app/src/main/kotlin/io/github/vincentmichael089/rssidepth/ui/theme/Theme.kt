package io.github.vincentmichael089.rssidepth.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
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

/** The only text sizes in the app (sp) with their line heights; every style snaps to one of them. */
internal val TextScale: List<Pair<TextUnit, TextUnit>> = listOf(24.sp to 32.sp, 16.sp to 24.sp, 14.sp to 20.sp, 12.sp to 16.sp)

/** The only two weights: titles and headlines are bold, everything else regular. */
internal fun snapped(name: String, style: TextStyle): TextStyle {
    val (size, lineHeight) = TextScale.minBy { kotlin.math.abs(it.first.value - style.fontSize.value) }
    val weight = if (name == "titleMedium" || name == "titleSmall" || name == "headlineSmall") FontWeight.Bold else FontWeight.Normal
    return style.copy(fontSize = size, lineHeight = lineHeight, fontWeight = weight)
}

/** Material typography reduced to 4 sizes (24, 16, 14, 12 sp) and 2 weights (regular, bold). */
internal val AppTypography: Typography = Typography().let { t ->
    Typography(
        displayLarge = snapped("displayLarge", t.displayLarge), displayMedium = snapped("displayMedium", t.displayMedium),
        displaySmall = snapped("displaySmall", t.displaySmall), headlineLarge = snapped("headlineLarge", t.headlineLarge),
        headlineMedium = snapped("headlineMedium", t.headlineMedium), headlineSmall = snapped("headlineSmall", t.headlineSmall),
        titleLarge = snapped("titleLarge", t.titleLarge), titleMedium = snapped("titleMedium", t.titleMedium),
        titleSmall = snapped("titleSmall", t.titleSmall), bodyLarge = snapped("bodyLarge", t.bodyLarge),
        bodyMedium = snapped("bodyMedium", t.bodyMedium), bodySmall = snapped("bodySmall", t.bodySmall),
        labelLarge = snapped("labelLarge", t.labelLarge), labelMedium = snapped("labelMedium", t.labelMedium),
        labelSmall = snapped("labelSmall", t.labelSmall),
    )
}

/** Equal-width digits so a changing number (depth, accuracy, countdown) does not jitter. */
fun TextStyle.tabular(): TextStyle = merge(TextStyle(fontFeatureSettings = "tnum"))

val LocalUnitFormatter = staticCompositionLocalOf { UnitFormatter() }

@Composable
fun GemasTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    unitFormatter: UnitFormatter = UnitFormatter(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalUnitFormatter provides unitFormatter) {
        MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, typography = AppTypography, content = content)
    }
}
