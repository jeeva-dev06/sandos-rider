package com.sandos.rider.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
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

private val TrimLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/** Returns a copy of this style with tabular (fixed-width) figures. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = TABULAR)

private fun jakarta(
    size: Int,
    weight: FontWeight,
    line: Int,
    tracking: Double = 0.0,
    tabular: Boolean = false,
) = TextStyle(
    fontFamily = PlusJakartaSans,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = if (tabular) TABULAR else null,
    lineHeightStyle = TrimLineHeight,
)

/** Tabular numeric text style helper for ad-hoc sizes. */
fun numericStyle(size: Int, weight: FontWeight = FontWeight.Bold, line: Int = size + 4): TextStyle =
    jakarta(size = size, weight = weight, line = line, tracking = -0.2, tabular = true)

val SandosTypography = Typography(
    displayLarge = jakarta(48, FontWeight.ExtraBold, 54, -1.0, tabular = true),
    displayMedium = jakarta(38, FontWeight.ExtraBold, 44, -0.8, tabular = true),
    displaySmall = jakarta(30, FontWeight.ExtraBold, 36, -0.5, tabular = true),
    headlineLarge = jakarta(28, FontWeight.Bold, 34, -0.4),
    headlineMedium = jakarta(24, FontWeight.Bold, 30, -0.3),
    headlineSmall = jakarta(20, FontWeight.Bold, 26, -0.2),
    titleLarge = jakarta(19, FontWeight.Bold, 24, -0.2),
    titleMedium = jakarta(16, FontWeight.SemiBold, 22, -0.1),
    titleSmall = jakarta(14, FontWeight.SemiBold, 20),
    bodyLarge = jakarta(16, FontWeight.Normal, 23),
    bodyMedium = jakarta(14, FontWeight.Normal, 20),
    bodySmall = jakarta(12, FontWeight.Normal, 16),
    labelLarge = jakarta(14, FontWeight.Bold, 18, 0.1),
    labelMedium = jakarta(12, FontWeight.SemiBold, 16, 0.2),
    labelSmall = jakarta(11, FontWeight.Bold, 14, 0.3),
)

/** Numeric styles, all with OpenType `tnum` tabular figures. */
@Immutable
data class SandosNumericType(
    val hero: TextStyle = jakarta(44, FontWeight.ExtraBold, 50, -1.2, tabular = true),
    val large: TextStyle = jakarta(28, FontWeight.ExtraBold, 34, -0.6, tabular = true),
    val medium: TextStyle = jakarta(20, FontWeight.Bold, 25, -0.2, tabular = true),
    val small: TextStyle = jakarta(14, FontWeight.Bold, 18, 0.0, tabular = true),
    val micro: TextStyle = jakarta(12, FontWeight.Bold, 16, 0.0, tabular = true),
    val pin: TextStyle = jakarta(34, FontWeight.ExtraBold, 40, 0.0, tabular = true),
    val timer: TextStyle = jakarta(24, FontWeight.ExtraBold, 28, -0.4, tabular = true),
)

val LocalSandosNumeric = staticCompositionLocalOf { SandosNumericType() }
