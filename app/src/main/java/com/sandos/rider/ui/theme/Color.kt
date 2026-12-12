package com.sandos.rider.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Raw Sandos brand palette. Prefer [SandosTheme.colors] inside composables. */
object SandosPalette {
    val Ember = Color(0xFFE8501A)
    val EmberBright = Color(0xFFFF5C26)
    val Emerald = Color(0xFF16A34A)
    val Amber = Color(0xFFD97706)
    val Crimson = Color(0xFFDC2626)

    val ObsidianCanvas = Color(0xFF100F0E)
    val ObsidianCard = Color(0xFF1A1816)
    val ObsidianElevated = Color(0xFF231F1C)
    val ObsidianHairline = Color(0xFF2E2A26)

    val DaylightCanvas = Color(0xFFF7F5F2)
    val DaylightCard = Color(0xFFFFFFFF)
    val DaylightElevated = Color(0xFFFBF9F6)
    val DaylightHairline = Color(0xFFE7E1D9)
}

/** Semantic colour tokens. Every screen reads these, never raw hex. */
@Immutable
data class SandosColors(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val cardElevated: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val ember: Color,
    val emberBright: Color,
    val onEmber: Color,
    val emberSoft: Color,
    val emerald: Color,
    val emeraldSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val crimson: Color,
    val crimsonSoft: Color,
    val scrim: Color,
)

val ObsidianColors = SandosColors(
    isDark = true,
    canvas = SandosPalette.ObsidianCanvas,
    card = SandosPalette.ObsidianCard,
    cardElevated = SandosPalette.ObsidianElevated,
    hairline = SandosPalette.ObsidianHairline,
    textPrimary = Color(0xFFF5F1EC),
    textSecondary = Color(0xFFB9B0A6),
    textMuted = Color(0xFF7D746B),
    ember = SandosPalette.Ember,
    emberBright = SandosPalette.EmberBright,
    onEmber = Color.White,
    emberSoft = Color(0x2EE8501A),
    emerald = Color(0xFF22C55E),
    emeraldSoft = Color(0x2616A34A),
    amber = Color(0xFFF59E0B),
    amberSoft = Color(0x26D97706),
    crimson = Color(0xFFEF4444),
    crimsonSoft = Color(0x29DC2626),
    scrim = Color(0xCC000000),
)

val DaylightColors = SandosColors(
    isDark = false,
    canvas = SandosPalette.DaylightCanvas,
    card = SandosPalette.DaylightCard,
    cardElevated = SandosPalette.DaylightElevated,
    hairline = SandosPalette.DaylightHairline,
    textPrimary = Color(0xFF14110F),
    textSecondary = Color(0xFF4A433D),
    textMuted = Color(0xFF857C73),
    ember = SandosPalette.Ember,
    emberBright = SandosPalette.EmberBright,
    onEmber = Color.White,
    emberSoft = Color(0x1AE8501A),
    emerald = SandosPalette.Emerald,
    emeraldSoft = Color(0x1A16A34A),
    amber = SandosPalette.Amber,
    amberSoft = Color(0x1FD97706),
    crimson = SandosPalette.Crimson,
    crimsonSoft = Color(0x1ADC2626),
    scrim = Color(0x99000000),
)

val LocalSandosColors = staticCompositionLocalOf { ObsidianColors }
