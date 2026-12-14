package com.sandos.rider.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sandos.rider.PlatformQrCodeImage

/** Cross-platform dark-on-white QR code renderer (ZXing Canvas on Android, CoreImage on iOS). */
@Composable
fun QrCodeImage(content: String, size: Dp = 220.dp, modifier: Modifier = Modifier) {
    PlatformQrCodeImage(content = content, size = size, modifier = modifier)
}
