package com.sandos.rider.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.AuthUiState
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.ui.theme.tabular

/** Sign-in: rider OTP flow, staff code + PIN, language toggle and Demo Mode entry. */
@Composable
fun RiderLoginScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    var staffMode by rememberSaveable { mutableStateOf(false) }
    var phone by rememberSaveable(state.auth.phone) { mutableStateOf(state.auth.phone) }
    var otp by rememberSaveable { mutableStateOf("") }
    var staffCode by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }

    Box(modifier = modifier.fillMaxSize().background(colors.canvas)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(380.dp)) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(colors.ember.copy(alpha = if (colors.isDark) 0.26f else 0.16f), Color.Transparent),
                    center = Offset(size.width / 2f, 0f),
                    radius = size.width * 0.95f,
                ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                LangToggle(lang = state.lang, onClick = { onAction(RiderAction.ToggleLanguage) })
            }
            Spacer(Modifier.height(24.dp))
            BrandHeader()
            Spacer(Modifier.height(32.dp))

            SegmentedTwo(
                leftLabel = tr(S.LOGIN_RIDER),
                rightLabel = tr(S.LOGIN_STAFF),
                rightSelected = staffMode,
                onSelect = { staffMode = it },
            )
            Spacer(Modifier.height(20.dp))

            if (!staffMode) {
                if (!state.auth.otpSent) {
                    PhoneField(value = phone, onChange = { phone = it.filter(Char::isDigit).take(10) })
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        label = tr(S.LOGIN_SEND_OTP),
                        loading = state.auth.loading,
                        enabled = phone.length == 10 && !state.auth.loading,
                        onClick = { onAction(RiderAction.RequestOtp(phone)) },
                    )
                } else {
                    Text(
                        text = "+91 ${state.auth.phone.ifBlank { phone }}",
                        style = SandosTheme.numeric.medium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = editLabel(),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { otp = ""; onAction(RiderAction.EditPhone) }
                            .padding(vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.ember,
                    )
                    Spacer(Modifier.height(8.dp))
                    LoginField(
                        value = otp,
                        onChange = { otp = it.filter(Char::isDigit).take(6) },
                        label = tr(S.LOGIN_OTP),
                        keyboardType = KeyboardType.NumberPassword,
                        tabularText = true,
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        label = tr(S.LOGIN_VERIFY),
                        loading = state.auth.loading,
                        enabled = otp.length == 6 && !state.auth.loading,
                        onClick = { onAction(RiderAction.VerifyOtp(state.auth.phone.ifBlank { phone }, otp)) },
                    )
                }
            } else {
                LoginField(
                    value = staffCode,
                    onChange = { staffCode = it.trim() },
                    label = tr(S.LOGIN_STAFF_CODE),
                    keyboardType = KeyboardType.Ascii,
                )
                Spacer(Modifier.height(12.dp))
                LoginField(
                    value = pin,
                    onChange = { pin = it.take(12) },
                    label = tr(S.LOGIN_STAFF_PIN),
                    keyboardType = KeyboardType.NumberPassword,
                    password = true,
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton(
                    label = tr(S.LOGIN_SIGN_IN),
                    loading = state.auth.loading,
                    enabled = staffCode.isNotBlank() && pin.isNotBlank() && !state.auth.loading,
                    onClick = { onAction(RiderAction.StaffLogin(staffCode, pin)) },
                )
            }

            state.auth.error?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = it,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.crimsonSoft)
                        .padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.crimson,
                )
            }

            Spacer(Modifier.height(32.dp))
            OutlinedButton(
                onClick = { onAction(RiderAction.StartDemo) },
                modifier = Modifier.align(Alignment.CenterHorizontally).height(48.dp),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, colors.hairline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textSecondary),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(6.dp))
                Text(tr(S.LOGIN_TRY_DEMO), style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = tr(S.LOGIN_DEMO_HINT),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun editLabel(): String = if (LocalLang.current == Lang.TA) "மாத்து" else "Edit number"

@Composable
private fun LangToggle(lang: Lang, onClick: () -> Unit) {
    val colors = SandosTheme.colors
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, colors.hairline, RoundedCornerShape(24.dp))
            .background(colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "EN",
            style = MaterialTheme.typography.labelLarge,
            color = if (lang == Lang.EN) colors.ember else colors.textMuted,
            fontWeight = if (lang == Lang.EN) FontWeight.ExtraBold else FontWeight.Medium,
        )
        Text("  |  ", style = MaterialTheme.typography.labelLarge, color = colors.hairline)
        Text(
            "த",
            style = MaterialTheme.typography.labelLarge,
            color = if (lang == Lang.TA) colors.ember else colors.textMuted,
            fontWeight = if (lang == Lang.TA) FontWeight.ExtraBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun BrandHeader() {
    val colors = SandosTheme.colors
    Column(horizontalAlignment = Alignment.Start) {
        Box(
            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(colors.ember),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(36.dp)) {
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
        Spacer(Modifier.height(16.dp))
        Text(
            text = tr(S.APP_NAME),
            style = MaterialTheme.typography.headlineLarge,
            color = colors.textPrimary,
            fontWeight = FontWeight.ExtraBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(text = tr(S.LOGIN_SUBTITLE), style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
    }
}

@Composable
private fun SegmentedTwo(
    leftLabel: String,
    rightLabel: String,
    rightSelected: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    val colors = SandosTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, colors.hairline, RoundedCornerShape(18.dp))
            .background(colors.card)
            .padding(4.dp),
    ) {
        listOf(leftLabel to false, rightLabel to true).forEach { (label, isRight) ->
            val selected = rightSelected == isRight
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) colors.ember else Color.Transparent)
                    .clickable { onSelect(isRight) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) colors.onEmber else colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun PhoneField(value: String, onChange: (String) -> Unit) {
    val colors = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .height(64.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
                .background(colors.card)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("+91", style = SandosTheme.numeric.medium, color = colors.textPrimary)
        }
        Box(modifier = Modifier.weight(1f)) {
            LoginField(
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
private fun LoginField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType,
    tabularText: Boolean = false,
    password: Boolean = false,
) {
    val colors = SandosTheme.colors
    val textStyle = if (tabularText) SandosTheme.numeric.medium else MaterialTheme.typography.titleMedium.tabular()
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().height(64.dp),
        label = { Text(label) },
        singleLine = true,
        textStyle = textStyle,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.textPrimary,
            unfocusedTextColor = colors.textPrimary,
            focusedBorderColor = colors.ember,
            unfocusedBorderColor = colors.hairline,
            focusedLabelColor = colors.ember,
            unfocusedLabelColor = colors.textMuted,
            cursorColor = colors.ember,
            focusedContainerColor = colors.card,
            unfocusedContainerColor = colors.card,
        ),
    )
}

@Composable
private fun PrimaryButton(label: String, loading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = SandosTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.ember,
            contentColor = colors.onEmber,
            disabledContainerColor = colors.ember.copy(alpha = 0.35f),
            disabledContentColor = colors.onEmber.copy(alpha = 0.7f),
        ),
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.onEmber, strokeWidth = 2.5.dp)
        } else {
            Text(label, style = MaterialTheme.typography.titleMedium, fontSize = 17.sp)
        }
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun LoginPreviewOtp() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            RiderLoginScreen(
                state = RiderUiState(auth = AuthUiState(otpSent = true, phone = "9876543210")),
                onAction = {},
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun LoginPreviewDaylightTamil() {
    SandosRiderTheme(darkTheme = false) {
        CompositionLocalProvider(LocalLang provides Lang.TA) {
            RiderLoginScreen(
                state = RiderUiState(lang = Lang.TA, darkMode = false, auth = AuthUiState(error = "Invalid OTP")),
                onAction = {},
            )
        }
    }
}
