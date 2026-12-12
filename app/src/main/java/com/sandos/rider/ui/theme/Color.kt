package com.sandos.rider.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Raw Sandos Rider brand palette. Prefer [SandosTheme.colors] inside composables. */
object SandosPalette {
    val Ember = Color(0xFFFF5722)
    val EmberDeep = Color(0xFFE6400E)
    val EmberBright = Color(0xFFFF7043)

    val Emerald = Color(0xFF22C55E)
    val EmeraldDeep = Color(0xFF16A34A)
    val Amber = Color(0xFFF59E0B)
    val AmberDeep = Color(0xFFD97706)
    val Crimson = Color(0xFFEF4444)
    val CrimsonDeep = Color(0xFFDC2626)

    val BagOrange = Color(0xFFFF6B2C)
    val BagTeal = Color(0xFF14B8A6)

    // Midnight Cockpit (OLED Dark)
    val ObsidianCanvas = Color(0xFF090A0D)
    val ObsidianCard = Color(0xFF13151B)
    val ObsidianElevated = Color(0xFF1B1E26)
    val ObsidianSunken = Color(0xFF0E1015)
    val ObsidianHairline = Color(0xFF282D38)

    // Chennai Noon (Sunlight High-Contrast Light)
    val DaylightCanvas = Color(0xFFF6F4F0)
    val DaylightCard = Color(0xFFFFFFFF)
    val DaylightElevated = Color(0xFFFFFFFF)
    val DaylightSunken = Color(0xFFECE8E1)
    val DaylightHairline = Color(0xFFE2DDD4)
}

/** Semantic colour tokens. Every screen reads these, never raw hex. */
@Immutable
data class SandosColors(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val cardElevated: Color,
    val cardSunken: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val ember: Color,
    val emberDeep: Color,
    val emberBright: Color,
    val onEmber: Color,
    val emberSoft: Color,
    val emerald: Color,
    val emeraldSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val crimson: Color,
    val crimsonSoft: Color,
    val bagOrange: Color,
    val bagOrangeSoft: Color,
    val bagTeal: Color,
    val bagTealSoft: Color,
    val disabledSurface: Color,
    val disabledContent: Color,
    val shadow: Color,
    val scrim: Color,
    val mapCanvas: Color,
    val mapRoadPrimary: Color,
    val mapRoadSecondary: Color,
    val mapWater: Color,
    val mapBlock: Color,
) {
    val emberGradient: Brush
        get() = Brush.linearGradient(listOf(ember, emberDeep))
}

/** Midnight Cockpit: deep obsidian canvas + slate-charcoal layered cards + crisp 1dp hairlines. */
val ObsidianColors = SandosColors(
    isDark = true,
    canvas = SandosPalette.ObsidianCanvas,
    card = SandosPalette.ObsidianCard,
    cardElevated = SandosPalette.ObsidianElevated,
    cardSunken = SandosPalette.ObsidianSunken,
    hairline = SandosPalette.ObsidianHairline,
    textPrimary = Color(0xFFF4F6FA),
    textSecondary = Color(0xFFA3AAB8),
    textMuted = Color(0xFF6B7280),
    ember = SandosPalette.Ember,
    emberDeep = SandosPalette.EmberDeep,
    emberBright = SandosPalette.EmberBright,
    onEmber = Color.White,
    emberSoft = Color(0x24FF5722),
    emerald = SandosPalette.Emerald,
    emeraldSoft = Color(0x2222C55E),
    amber = SandosPalette.Amber,
    amberSoft = Color(0x24F59E0B),
    crimson = SandosPalette.Crimson,
    crimsonSoft = Color(0x26EF4444),
    bagOrange = SandosPalette.BagOrange,
    bagOrangeSoft = Color(0x29FF6B2C),
    bagTeal = SandosPalette.BagTeal,
    bagTealSoft = Color(0x2914B8A6),
    disabledSurface = Color(0xFF1E222B),
    disabledContent = Color(0xFF6B7280),
    shadow = Color.Transparent,
    scrim = Color(0xCC050608),
    mapCanvas = Color(0xFF0C0E14),
    mapRoadPrimary = Color(0xFF232836),
    mapRoadSecondary = Color(0xFF171B24),
    mapWater = Color(0xFF0F1926),
    mapBlock = Color(0xFF13161F),
)

/** Chennai Noon: warm alabaster canvas + pure white cards + deep ink for 2 PM outdoor glare resistance. */
val DaylightColors = SandosColors(
    isDark = false,
    canvas = SandosPalette.DaylightCanvas,
    card = SandosPalette.DaylightCard,
    cardElevated = SandosPalette.DaylightElevated,
    cardSunken = SandosPalette.DaylightSunken,
    hairline = SandosPalette.DaylightHairline,
    textPrimary = Color(0xFF111318),
    textSecondary = Color(0xFF474D59),
    textMuted = Color(0xFF757C8A),
    ember = SandosPalette.Ember,
    emberDeep = SandosPalette.EmberDeep,
    emberBright = SandosPalette.EmberBright,
    onEmber = Color.White,
    emberSoft = Color(0x18FF5722),
    emerald = SandosPalette.EmeraldDeep,
    emeraldSoft = Color(0x1816A34A),
    amber = SandosPalette.AmberDeep,
    amberSoft = Color(0x1FD97706),
    crimson = SandosPalette.CrimsonDeep,
    crimsonSoft = Color(0x1ADC2626),
    bagOrange = Color(0xFFEA580C),
    bagOrangeSoft = Color(0x1FEA580C),
    bagTeal = Color(0xFF0D9488),
    bagTealSoft = Color(0x1F0D9488),
    disabledSurface = Color(0xFFE4E1DA),
    disabledContent = Color(0xFF8C929E),
    shadow = Color(0x24111318),
    scrim = Color(0x99111318),
    mapCanvas = Color(0xFFEBE7DF),
    mapRoadPrimary = Color(0xFFFFFFFF),
    mapRoadSecondary = Color(0xFFF5F2EC),
    mapWater = Color(0xFFD6E4F0),
    mapBlock = Color(0xFFE4DFD5),
)

val LocalSandosColors = staticCompositionLocalOf { ObsidianColors }
