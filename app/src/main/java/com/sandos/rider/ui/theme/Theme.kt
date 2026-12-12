package com.sandos.rider.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.dp

val SandosShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Convenience accessors: `SandosTheme.colors.ember`, `SandosTheme.numeric.hero`. */
object SandosTheme {
    val colors: SandosColors
        @Composable @ReadOnlyComposable get() = LocalSandosColors.current
    val numeric: SandosNumericType
        @Composable @ReadOnlyComposable get() = LocalSandosNumeric.current
}

/**
 * Sandos Rider theme. Riders default to Warm Obsidian ([darkTheme] = true);
 * High-Contrast Daylight is a Profile toggle for harsh noon sun.
 */
@Composable
fun SandosRiderTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val c = if (darkTheme) ObsidianColors else DaylightColors
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = c.ember, onPrimary = c.onEmber, primaryContainer = c.emberSoft,
            onPrimaryContainer = c.emberBright, secondary = c.emerald, tertiary = c.amber,
            background = c.canvas, onBackground = c.textPrimary, surface = c.card,
            onSurface = c.textPrimary, surfaceVariant = c.cardElevated, onSurfaceVariant = c.textSecondary,
            surfaceContainer = c.card, surfaceContainerHigh = c.cardElevated, surfaceContainerLow = c.card,
            outline = c.hairline, outlineVariant = c.hairline, error = c.crimson, scrim = c.scrim,
        )
    } else {
        lightColorScheme(
            primary = c.ember, onPrimary = c.onEmber, primaryContainer = c.emberSoft,
            onPrimaryContainer = c.ember, secondary = c.emerald, tertiary = c.amber,
            background = c.canvas, onBackground = c.textPrimary, surface = c.card,
            onSurface = c.textPrimary, surfaceVariant = c.cardElevated, onSurfaceVariant = c.textSecondary,
            surfaceContainer = c.card, surfaceContainerHigh = c.cardElevated, surfaceContainerLow = c.card,
            outline = c.hairline, outlineVariant = c.hairline, error = c.crimson, scrim = c.scrim,
        )
    }
    CompositionLocalProvider(
        LocalSandosColors provides c,
        LocalSandosNumeric provides SandosNumericType(),
    ) {
        MaterialTheme(colorScheme = scheme, typography = SandosTypography, shapes = SandosShapes, content = content)
    }
}
