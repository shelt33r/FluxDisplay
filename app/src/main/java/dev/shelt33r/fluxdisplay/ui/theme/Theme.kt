package dev.shelt33r.fluxdisplay.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val FluxDarkColorScheme = darkColorScheme(
    primary = CrimsonPrimary,
    onPrimary = TextPrimary,
    primaryContainer = CrimsonContainer,
    onPrimaryContainer = CrimsonPrimary,
    secondary = TextInactive,
    onSecondary = OledBlack,
    secondaryContainer = CrimsonContainer,
    onSecondaryContainer = CrimsonPrimary,
    background = OledBlack,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextInactive,
    outline = BorderHairline,
    outlineVariant = BorderHairline,
    error = CrimsonPrimary,
    onError = TextPrimary
)

@Composable
fun FluxDisplayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FluxDarkColorScheme,
        typography = FluxTypography,
        content = content
    )
}
