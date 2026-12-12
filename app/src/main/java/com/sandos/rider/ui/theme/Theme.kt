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
    large = RoundedCornerShape(20.dp),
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
 * Sandos Rider theme. Riders default to Midnight Cockpit ([darkTheme] = true);
 * Chennai Noon High-Contrast Light is 1-tap or Auto-Sunlight for harsh 2 PM outdoor glare.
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
            surfaceContainerLowest = c.cardSunken, surfaceContainerLow = c.card,
            surfaceContainer = c.card, surfaceContainerHigh = c.cardElevated,
            surfaceContainerHighest = c.cardElevated,
            outline = c.hairline, outlineVariant = c.hairline, error = c.crimson, scrim = c.scrim,
        )
    } else {
        lightColorScheme(
            primary = c.ember, onPrimary = c.onEmber, primaryContainer = c.emberSoft,
            onPrimaryContainer = c.emberDeep, secondary = c.emerald, tertiary = c.amber,
            background = c.canvas, onBackground = c.textPrimary, surface = c.card,
            onSurface = c.textPrimary, surfaceVariant = c.cardSunken, onSurfaceVariant = c.textSecondary,
            surfaceContainerLowest = c.card, surfaceContainerLow = c.card,
            surfaceContainer = c.card, surfaceContainerHigh = c.cardElevated,
            surfaceContainerHighest = c.cardSunken,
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
