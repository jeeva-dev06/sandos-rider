package com.sandos.rider.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val TrackHeight = 60.dp
private val ThumbSize = 52.dp
private val ThumbPadding = 4.dp
private const val CONFIRM_FRACTION = 0.9f
private const val HALF_FRACTION = 0.5f

private class SlideState {
    var pos = 0f
    var busy = false
    var halfFired = false
    var fullFired = false

    fun reset() {
        pos = 0f
        busy = false
        halfFired = false
        fullFired = false
    }
}

/**
 * Glove-friendly slide-to-confirm control. Only a deliberate drag of the thumb past 90% of the
 * track fires [onConfirmed]; taps are ignored. The bar resets itself after confirming and
 * whenever [resetKey] changes.
 */
@Composable
fun SlideToConfirmBar(
    label: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = SandosTheme.colors.ember,
    resetKey: Any? = null,
) {
    val colors = SandosTheme.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentOnConfirmed by rememberUpdatedState(onConfirmed)
    val offset = remember { Animatable(0f) }
    val slide = remember { SlideState() }
    val density = LocalDensity.current
    val thumbPx = with(density) { ThumbSize.toPx() }
    val padPx = with(density) { ThumbPadding.toPx() }

    LaunchedEffect(resetKey) {
        slide.reset()
        offset.snapTo(0f)
    }

    val hint = rememberInfiniteTransition(label = "slideHint")
    val phase by hint.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "slidePhase",
    )

    val brightAccent = remember(accent) { lerp(accent, Color.White, 0.22f) }
    val trackColor = if (enabled) colors.cardElevated else colors.card
    val thumbColor = if (enabled) accent else colors.textMuted

    BoxWithConstraints(
        modifier = modifier
            .testTag(RiderTestTags.SLIDE_BAR)
            .semantics(mergeDescendants = false) {
                contentDescription = label
                if (enabled) {
                    // Screen readers cannot drag: the same confirmation as a full slide.
                    customActions = listOf(
                        CustomAccessibilityAction(label) {
                            if (slide.busy) return@CustomAccessibilityAction false
                            currentOnConfirmed()
                            true
                        },
                    )
                } else {
                    disabled()
                }
            }
            .fillMaxWidth()
            .height(TrackHeight)
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, colors.hairline, CircleShape),
    ) {
        val maxTravel = (constraints.maxWidth - thumbPx - 2 * padPx).coerceAtLeast(1f)

        // Ember fill trail behind the thumb.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val progress = (offset.value / maxTravel).coerceIn(0f, 1f)
                    if (progress > 0f) {
                        val width = (offset.value + thumbPx + 2 * padPx).coerceAtMost(size.width)
                        drawRoundRect(
                            brush = Brush.horizontalGradient(listOf(accent, brightAccent)),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                            alpha = 0.25f + 0.75f * progress,
                        )
                    }
                },
        )

        // Label, fading as the thumb advances.
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = ThumbSize + ThumbPadding * 2, end = 72.dp)
                .graphicsLayer {
                    val p = (offset.value / maxTravel).coerceIn(0f, 1f)
                    alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) colors.textPrimary else colors.textMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Pulsing directional chevrons inviting a swipe.
        Row(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
                .graphicsLayer {
                    val p = (offset.value / maxTravel).coerceIn(0f, 1f)
                    alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
                },
        ) {
            for (i in 0 until 3) {
                val shifted = ((phase - i * 0.18f) % 1f + 1f) % 1f
                val pulse = 1f - abs(2f * shifted - 1f)
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = (if (enabled) accent else colors.textMuted).copy(alpha = 0.25f + 0.75f * pulse),
                    modifier = Modifier
                        .size(22.dp)
                        .padding(0.dp),
                )
            }
        }

        // Draggable thumb.
        val dragModifier = if (enabled) {
            Modifier.pointerInput(maxTravel) {
                detectHorizontalDragGestures(
                    onDragStart = { },
                    onDragEnd = {
                        if (!slide.busy) {
                            scope.launch {
                                if (slide.pos / maxTravel >= CONFIRM_FRACTION) {
                                    slide.busy = true
                                    offset.animateTo(maxTravel, tween(120))
                                    RiderHaptics.trigger(RiderHapticEvent.SLIDE_CONFIRMED)
                                    currentOnConfirmed()
                                    delay(250)
                                    offset.animateTo(0f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMedium))
                                    slide.reset()
                                } else {
                                    slide.halfFired = false
                                    slide.fullFired = false
                                    slide.pos = 0f
                                    offset.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        if (!slide.busy) {
                            scope.launch {
                                slide.reset()
                                offset.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                            }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (!slide.busy) {
                            slide.pos = (slide.pos + dragAmount).coerceIn(0f, maxTravel)
                            val fraction = slide.pos / maxTravel
                            if (fraction >= HALF_FRACTION && !slide.halfFired) {
                                slide.halfFired = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (fraction < HALF_FRACTION) {
                                slide.halfFired = false
                            }
                            if (fraction >= CONFIRM_FRACTION && !slide.fullFired) {
                                slide.fullFired = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            } else if (fraction < CONFIRM_FRACTION) {
                                slide.fullFired = false
                            }
                            val target = slide.pos
                            scope.launch { offset.snapTo(target) }
                        }
                    },
                )
            }
        } else {
            Modifier
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((padPx + offset.value).roundToInt(), 0) }
                .size(ThumbSize)
                .clip(CircleShape)
                .background(thumbColor)
                .then(dragModifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = label,
                tint = colors.onEmber,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Preview
@Composable
private fun SlideToConfirmBarPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            Box(Modifier.padding(16.dp)) {
                SlideToConfirmBar(label = "Slide · Picked up order", onConfirmed = {})
            }
        }
    }
}

@Preview
@Composable
private fun SlideToConfirmBarDisabledPreview() {
    SandosRiderTheme {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            Box(Modifier.padding(16.dp)) {
                SlideToConfirmBar(label = "Slide · Complete delivery", onConfirmed = {}, enabled = false)
            }
        }
    }
}
