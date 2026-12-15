package com.sandos.rider.ui.screens

import com.sandos.rider.BrandConfig
import com.sandos.rider.domain.MapsDiagnostic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.PlatformActions
import com.sandos.rider.PlatformClock
import com.sandos.rider.PlatformConfig
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.AuthUiState
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.components.BreathingStatusDot
import com.sandos.rider.ui.components.EmberGradientButton
import com.sandos.rider.ui.components.RiderPillShape
import com.sandos.rider.ui.components.SandosSurfaceCard
import com.sandos.rider.ui.components.SlidingSegmentedPill
import com.sandos.rider.ui.components.softShadow
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.ui.theme.tabular

private enum class LoginMode { STAFF_PIN, MOBILE_OTP }

/** Executive Fleet sign-in: tactical grid backdrop, sliding Staff PIN / Mobile OTP pill, and OMR Demo card. */
@Composable
fun RiderLoginScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    var mode by rememberSaveable { mutableStateOf(LoginMode.MOBILE_OTP) }
    var phone by rememberSaveable(state.auth.phone) { mutableStateOf(state.auth.phone) }
    var otp by rememberSaveable { mutableStateOf("") }
    var staffCode by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }

    var tapCount by remember { mutableStateOf(0) }
    var firstTapAt by remember { mutableLongStateOf(0L) }
    var devUnlocked by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(c.canvas),
    ) {
        TacticalLoginBackdrop()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RiderPillShape)
                        .background(c.card.copy(alpha = 0.85f))
                        .border(1.dp, c.hairline, RiderPillShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BreathingStatusDot(color = c.ember, size = 7.dp)
                    Text(
                        text = tr(S.LOGIN_FLEET_BADGE),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        letterSpacing = 0.8.sp,
                    )
                }
                LangTogglePill(lang = state.lang, onClick = { onAction(RiderAction.ToggleLanguage) })
            }

            Spacer(Modifier.height(22.dp))
            ExecutiveBrandHeader()
            Spacer(Modifier.height(24.dp))

            SandosSurfaceCard(
                color = c.card,
                borderColor = c.hairline,
                padding = 18.dp,
                elevation = 4.dp,
            ) {
                SlidingSegmentedPill(
                    options = listOf(
                        LoginMode.STAFF_PIN to tr(S.LOGIN_STAFF_PIN),
                        LoginMode.MOBILE_OTP to tr(S.LOGIN_RIDER),
                    ),
                    selected = mode,
                    onSelect = { mode = it },
                    icons = listOf(Icons.Rounded.Badge, Icons.Rounded.PhoneAndroid),
                    accentSelected = false,
                )

                Spacer(Modifier.height(6.dp))

                when (mode) {
                    LoginMode.MOBILE_OTP -> {
                        if (!state.auth.otpSent) {
                            PhoneInputRow(
                                value = phone,
                                onChange = { phone = it.filter(Char::isDigit).take(10) },
                            )
                            Spacer(Modifier.height(6.dp))
                            EmberGradientButton(
                                text = tr(S.LOGIN_SEND_OTP),
                                enabled = phone.length == 10 && !state.auth.loading,
                                loading = state.auth.loading,
                                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                                onClick = { onAction(RiderAction.RequestOtp(phone)) },
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "+91 ${state.auth.phone.ifBlank { phone }}",
                                    style = SandosTheme.numeric.medium,
                                    color = c.textPrimary,
                                )
                                Text(
                                    text = editNumberLabel(),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { otp = ""; onAction(RiderAction.EditPhone) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = c.ember,
                                )
                            }
                            state.auth.devOtp?.let {
                                Text(
                                    text = "${tr(S.LOGIN_TEST_CODE)}: $it",
                                    style = SandosTheme.numeric.medium,
                                    color = c.ember,
                                )
                            }
                            LoginInputField(
                                value = otp,
                                onChange = { otp = it.filter(Char::isDigit).take(6) },
                                label = tr(S.LOGIN_OTP),
                                keyboardType = KeyboardType.NumberPassword,
                                tabularText = true,
                            )
                            Spacer(Modifier.height(6.dp))
                            EmberGradientButton(
                                text = tr(S.LOGIN_VERIFY),
                                enabled = otp.length == 6 && !state.auth.loading,
                                loading = state.auth.loading,
                                onClick = {
                                    onAction(RiderAction.VerifyOtp(state.auth.phone.ifBlank { phone }, otp))
                                },
                            )
                        }
                    }

                    LoginMode.STAFF_PIN -> {
                        LoginInputField(
                            value = staffCode,
                            onChange = { staffCode = it.trim() },
                            label = tr(S.LOGIN_STAFF_CODE),
                            keyboardType = KeyboardType.Ascii,
                        )
                        LoginInputField(
                            value = pin,
                            onChange = { pin = it.take(12) },
                            label = tr(S.LOGIN_STAFF_PIN),
                            keyboardType = KeyboardType.NumberPassword,
                            password = true,
                        )
                        Spacer(Modifier.height(6.dp))
                        EmberGradientButton(
                            text = tr(S.LOGIN_SIGN_IN),
                            enabled = staffCode.isNotBlank() && pin.isNotBlank() && !state.auth.loading,
                            loading = state.auth.loading,
                            onClick = { onAction(RiderAction.StaffLogin(staffCode, pin)) },
                        )
                    }
                }

                // A cold-starting backend: a calm notice while the app retries (no error, the button keeps spinning).
                if (state.serverWaking) {
                    Text(
                        text = tr(S.SERVER_WAKING),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.amberSoft)
                            .border(1.dp, c.amber.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.amber,
                    )
                }

                state.auth.error?.let { err ->
                    Text(
                        text = err,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.crimsonSoft)
                            .border(1.dp, c.crimson.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.crimson,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            DemoPreviewCard(onClick = { onAction(RiderAction.StartDemo) })

            AnimatedVisibility(visible = devUnlocked) {
                Column(Modifier.padding(top = 14.dp)) {
                    LoginServerPanel(
                        serverUrl = state.serverUrl,
                        onSave = { onAction(RiderAction.SetServerUrl(it)) },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "${BrandConfig.APP_NAME} v${PlatformConfig.versionName}",
                modifier = Modifier
                    .fillMaxWidth()
                    // Hidden developer gesture (5 quick taps): a plain tap detector, not a button, so screen
                    // readers do not announce a control that visibly does nothing.
                    .pointerInput(Unit) {
                        detectTapGestures {
                        val now = PlatformClock.nowMillis()
                        if (tapCount == 0 || now - firstTapAt > 3_000L) {
                            firstTapAt = now
                            tapCount = 1
                        } else {
                            tapCount += 1
                        }
                        if (tapCount >= 5) {
                            devUnlocked = !devUnlocked
                            tapCount = 0
                        }
                        }
                    }
                    .padding(vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TacticalLoginBackdrop() {
    val c = SandosTheme.colors
    val transition = rememberInfiniteTransition(label = "loginBackdrop")
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Reverse),
        label = "glowPulse",
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(380.dp),
    ) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    c.ember.copy(alpha = if (c.isDark) 0.24f else 0.14f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.28f, size.height * 0.18f),
                radius = size.width * 0.85f * pulse,
            ),
        )
        val grid = 34.dp.toPx()
        val lineColor = c.hairline.copy(alpha = if (c.isDark) 0.35f else 0.45f)
        var x = 0f
        while (x < size.width) {
            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.7.dp.toPx())
            x += grid
        }
        var y = 0f
        while (y < size.height) {
            drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.7.dp.toPx())
            y += grid
        }
        drawLine(
            brush = Brush.linearGradient(
                listOf(Color.Transparent, c.ember.copy(alpha = 0.28f), Color.Transparent),
                start = Offset(size.width * 0.15f, size.height),
                end = Offset(size.width * 0.88f, 0f),
            ),
            start = Offset(size.width * 0.15f, size.height),
            end = Offset(size.width * 0.88f, 0f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, c.canvas),
                startY = size.height * 0.55f,
                endY = size.height,
            ),
        )
    }
}

@Composable
private fun ExecutiveBrandHeader() {
    val c = SandosTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .softShadow(8.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .background(c.emberGradient),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(32.dp)) {
                val w = size.width
                val h = size.height
                val p = Path().apply {
                    moveTo(w * 0.78f, h * 0.24f)
                    cubicTo(w * 0.62f, h * 0.06f, w * 0.18f, h * 0.10f, w * 0.22f, h * 0.34f)
                    cubicTo(w * 0.26f, h * 0.56f, w * 0.78f, h * 0.44f, w * 0.80f, h * 0.70f)
                    cubicTo(w * 0.82f, h * 0.96f, w * 0.34f, h * 0.98f, w * 0.20f, h * 0.76f)
                }
                drawPath(
                    path = p,
                    color = Color.White,
                    style = Stroke(width = w * 0.17f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr(S.APP_NAME),
                style = MaterialTheme.typography.headlineLarge,
                color = c.textPrimary,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = tr(S.LOGIN_SUBTITLE),
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DemoPreviewCard(onClick: () -> Unit) {
    val c = SandosTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = c.cardElevated,
        border = BorderStroke(1.dp, c.ember.copy(alpha = 0.38f)),
        modifier = Modifier
            .fillMaxWidth()
            .softShadow(3.dp, RoundedCornerShape(18.dp)),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(c.emberSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.TwoWheeler, contentDescription = null, tint = c.ember, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr(S.LOGIN_DEMO_TITLE),
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textPrimary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = tr(S.LOGIN_DEMO_SUB),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(c.emberGradient),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = c.onEmber, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun LoginServerPanel(serverUrl: String, onSave: (String) -> Unit) {
    val c = SandosTheme.colors
    var url by remember(serverUrl) { mutableStateOf(serverUrl.ifBlank { PlatformConfig.defaultApiUrl }) }
    SandosSurfaceCard(color = c.cardElevated) {
        Text(tr(S.DEV_SERVER_URL), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = c.textPrimary,
                unfocusedTextColor = c.textPrimary,
                focusedBorderColor = c.ember,
                unfocusedBorderColor = c.hairline,
                cursorColor = c.ember,
                focusedContainerColor = c.cardSunken,
                unfocusedContainerColor = c.cardSunken,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("http://192.168.1.6:8000", "http://10.0.2.2:8000").forEach { preset ->
                Text(
                    text = preset,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.emberSoft)
                        .clickable { url = preset }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.ember,
                )
            }
        }
        Text(
            text = MapsDiagnostic.formatLine(PlatformConfig.mapsEngineStatus()),
            style = MaterialTheme.typography.labelSmall,
            color = c.textMuted,
        )
        EmberGradientButton(
            text = tr(S.DEV_SAVE),
            height = 48.dp,
            onClick = { onSave(url.trim()) },
        )
    }
}

@Composable
private fun editNumberLabel(): String = if (LocalLang.current == Lang.TA) "மாத்து" else "Edit number"

@Composable
private fun LangTogglePill(lang: Lang, onClick: () -> Unit) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RiderPillShape)
            .border(1.dp, c.hairline, RiderPillShape)
            .background(c.card.copy(alpha = 0.9f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "EN",
            style = MaterialTheme.typography.labelMedium,
            color = if (lang == Lang.EN) c.ember else c.textMuted,
            fontWeight = if (lang == Lang.EN) FontWeight.ExtraBold else FontWeight.Medium,
        )
        Text("  |  ", style = MaterialTheme.typography.labelMedium, color = c.hairline)
        Text(
            "த",
            style = MaterialTheme.typography.labelMedium,
            color = if (lang == Lang.TA) c.ember else c.textMuted,
            fontWeight = if (lang == Lang.TA) FontWeight.ExtraBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun PhoneInputRow(value: String, onChange: (String) -> Unit) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .height(60.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, c.hairline, RoundedCornerShape(14.dp))
                .background(c.cardSunken)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("+91", style = SandosTheme.numeric.medium, color = c.textPrimary)
        }
        Box(modifier = Modifier.weight(1f)) {
            LoginInputField(
                value = value,
                onChange = onChange,
                label = tr(S.LOGIN_PHONE),
                keyboardType = KeyboardType.Phone,
                tabularText = true,
            )
        }
    }
}

@Composable
private fun LoginInputField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType,
    tabularText: Boolean = false,
    password: Boolean = false,
) {
    val c = SandosTheme.colors
    val textStyle = if (tabularText) SandosTheme.numeric.medium else MaterialTheme.typography.titleMedium.tabular()
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp),
        label = { Text(label) },
        singleLine = true,
        textStyle = textStyle,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.textPrimary,
            unfocusedTextColor = c.textPrimary,
            focusedBorderColor = c.ember,
            unfocusedBorderColor = c.hairline,
            focusedLabelColor = c.ember,
            unfocusedLabelColor = c.textMuted,
            cursorColor = c.ember,
            focusedContainerColor = c.cardSunken,
            unfocusedContainerColor = c.cardSunken,
        ),
    )
}

@Preview
@Composable
private fun LoginPreviewMidnight() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            RiderLoginScreen(
                state = RiderUiState(auth = AuthUiState(otpSent = false)),
                onAction = {},
            )
        }
    }
}

@Preview
@Composable
private fun LoginPreviewChennaiNoonTamil() {
    SandosRiderTheme(darkTheme = false) {
        CompositionLocalProvider(LocalLang provides Lang.TA) {
            RiderLoginScreen(
                state = RiderUiState(lang = Lang.TA, darkMode = false, auth = AuthUiState(otpSent = true, phone = "9876543210")),
                onAction = {},
            )
        }
    }
}
