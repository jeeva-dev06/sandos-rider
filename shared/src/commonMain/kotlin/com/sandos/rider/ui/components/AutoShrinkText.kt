package com.sandos.rider.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * One-line text that steps its font size down (to [minFontSize] at the least) until it fits the width it is given,
 * so a long label ("Cash Vault", Tamil tab names, 1.3x font scale) shows whole instead of ending in "…".
 */
@Composable
fun AutoShrinkText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    minFontSize: TextUnit = 8.sp,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val maxWidth = constraints.maxWidth
        val bounded = constraints.hasBoundedWidth
        val fitted = remember(text, style, maxWidth, bounded, density, minFontSize) {
            val base = if (style.fontSize.isSpecified) style.fontSize.value else 12f
            var size = base
            if (bounded) {
                while (size > minFontSize.value) {
                    val width = measurer.measure(
                        text = text,
                        style = style.copy(fontSize = size.sp),
                        maxLines = 1,
                        softWrap = false,
                    ).size.width
                    if (width <= maxWidth) break
                    size = maxOf(minFontSize.value, size - 0.5f)
                }
            }
            style.copy(fontSize = size.sp)
        }
        Text(
            text = text,
            style = fitted,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
