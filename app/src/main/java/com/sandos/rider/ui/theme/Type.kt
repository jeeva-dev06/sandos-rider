package com.sandos.rider.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sandos.rider.R

/** Plus Jakarta Sans (OFL). Tamil glyphs fall back to the system Noto Sans Tamil. */
val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold),
)

/** OpenType tabular figures: use on every rupee amount, timer, distance and PIN. */
const val TABULAR = "tnum"

/** Returns a copy of this style with tabular (fixed-width) figures. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = TABULAR)

private fun jakarta(size: Int, weight: FontWeight, line: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = PlusJakartaSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

val SandosTypography = Typography(
    displayLarge = jakarta(48, FontWeight.ExtraBold, 54, -1.0),
    displayMedium = jakarta(38, FontWeight.ExtraBold, 44, -0.8),
    displaySmall = jakarta(30, FontWeight.Bold, 36, -0.5),
    headlineLarge = jakarta(28, FontWeight.Bold, 34, -0.4),
    headlineMedium = jakarta(24, FontWeight.Bold, 30, -0.3),
    headlineSmall = jakarta(20, FontWeight.Bold, 26, -0.2),
    titleLarge = jakarta(19, FontWeight.Bold, 24),
    titleMedium = jakarta(16, FontWeight.SemiBold, 22),
    titleSmall = jakarta(14, FontWeight.SemiBold, 20),
    bodyLarge = jakarta(16, FontWeight.Normal, 23),
    bodyMedium = jakarta(14, FontWeight.Normal, 20),
    bodySmall = jakarta(12, FontWeight.Normal, 16),
    labelLarge = jakarta(14, FontWeight.SemiBold, 18, 0.1),
    labelMedium = jakarta(12, FontWeight.SemiBold, 16, 0.2),
    labelSmall = jakarta(11, FontWeight.SemiBold, 14, 0.4),
)

/** Numeric styles, all tabular. */
@Immutable
data class SandosNumericType(
    val hero: TextStyle = jakarta(44, FontWeight.ExtraBold, 50, -1.2).tabular(),
    val large: TextStyle = jakarta(30, FontWeight.ExtraBold, 36, -0.6).tabular(),
    val medium: TextStyle = jakarta(20, FontWeight.Bold, 26, -0.2).tabular(),
    val small: TextStyle = jakarta(14, FontWeight.SemiBold, 18).tabular(),
    val pin: TextStyle = jakarta(34, FontWeight.ExtraBold, 40, 0.0).tabular(),
    val timer: TextStyle = jakarta(26, FontWeight.ExtraBold, 30, -0.4).tabular(),
)

val LocalSandosNumeric = staticCompositionLocalOf { SandosNumericType() }
