package com.sandos.rider.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.theme.SandosTheme
import kotlinx.coroutines.launch

private const val HOLD_MS = 1200
private const val RAIN_FONT_BOOST = 1.15f

/**
 * Rain / glove mode wrapper: enlarges text, offers a "screen lock" pill and, once locked, swallows
 * every touch (raindrops) until the rider deliberately holds the unlock pill for 1.2 s.
 */
@Composable
fun RainGloveOverlay(
    rainMode: Boolean,
    locked: Boolean,
    onLockChange: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    if (!rainMode) {
        content()
        return
    }
    val base = LocalDensity.current
    val boosted = Density(base.density, fontScale = base.fontScale * RAIN_FONT_BOOST)
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalDensity provides boosted) { content() }

        if (!locked) {
            LockPill(
                onClick = { onLockChange(true) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(12.dp),
            )
        } else {
            // Scrim swallows all touches; the hold button sits above it as a sibling.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    },
            )
            HoldToUnlock(
                onUnlock = { onLockChange(false) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 48.dp, start = 24.dp, end = 24.dp),
            )
        }
    }
}

@Composable
private fun LockPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = SandosTheme.colors
    val label = tr(S.SCREEN_LOCK_RAIN)
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(c.textPrimary)
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = c.canvas)
        Text(
            label,
            color = c.canvas,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun HoldToUnlock(onUnlock: () -> Unit, modifier: Modifier = Modifier) {
    val c = SandosTheme.colors
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val onUnlockState = rememberUpdatedState(onUnlock)
    val label = tr(S.SCREEN_UNLOCK_HOLD)
    val shape = RoundedCornerShape(36.dp)
    Box(
        modifier = modifier
            .heightIn(min = 72.dp)
            .widthIn(min = 260.dp)
            .clip(shape)
            .background(c.card)
            .drawBehind {
                drawRect(c.ember, size = Size(size.width * progress.value, size.height))
            }
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val job = scope.launch {
                            progress.snapTo(0f)
                            progress.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onUnlockState.value()
                        }
                        tryAwaitRelease()
                        if (progress.value < 1f) {
                            job.cancel()
                            scope.launch { progress.snapTo(0f) }
                        }
                    },
                )
            }
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.LockOpen, contentDescription = null, tint = c.textPrimary)
            Text(
                label,
                color = c.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}
