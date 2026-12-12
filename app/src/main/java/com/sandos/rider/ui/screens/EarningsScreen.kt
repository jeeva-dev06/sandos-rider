package com.sandos.rider.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.data.api.DayEarning
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.EarningsBreakdown
import com.sandos.rider.data.api.Incentive
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.TripRecord
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.ui.components.NetProfitEarningsCard
import com.sandos.rider.util.Format

/** Earnings: today / week totals, bar chart, payout breakdown, streak bonus, incentives and trip history. */
@Composable
fun EarningsScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SandosTheme.colors
    val earnings = state.earnings
    if (earnings == null) {
        Column(
            modifier = modifier.fillMaxSize().background(colors.canvas).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(color = colors.ember)
            Spacer(Modifier.height(16.dp))
            Text(tr(S.LOADING), style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { onAction(RiderAction.Refresh) },
                modifier = Modifier.height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.ember, contentColor = colors.onEmber),
            ) { Text(tr(S.REFRESH), style = MaterialTheme.typography.titleMedium) }
        }
        return
    }

    var weekTab by rememberSaveable { mutableStateOf(false) }
    val breakdown = if (weekTab) earnings.weekBreakdown else earnings.todayBreakdown
    val weekSum = earnings.week.sumOf { it.amount }
    val heroTotal = if (weekTab) (if (weekSum > 0) weekSum else breakdown.total) else earnings.todayEarnings
    val lang = LocalLang.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            tr(S.TAB_EARNINGS),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        TabSwitch(weekSelected = weekTab, onSelect = { weekTab = it })

        Column(modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                if (weekTab) tr(S.EARNINGS_WEEK) else tr(S.EARNINGS_TODAY),
                style = MaterialTheme.typography.labelLarge,
                color = colors.textMuted,
            )
            Text(Format.rupees(heroTotal), style = SandosTheme.numeric.hero, color = colors.textPrimary)
            Text(
                text = if (weekTab) {
                    "${earnings.week.sumOf { it.trips }} ${tr(S.STAT_TRIPS)}"
                } else {
                    "${earnings.todayTrips} ${tr(S.STAT_TRIPS)}"
                },
                style = SandosTheme.numeric.small,
                color = colors.textSecondary,
            )
        }

        NetProfitEarningsCard(
            today = state.netProfitToday,
            week = state.netProfitWeek,
            fuelRatePerKm = state.fuelRatePerKm,
            export = state.statementExport,
            onAction = onAction,
        )

        if (earnings.week.isNotEmpty()) {
            SectionCard {
                WeekBarChart(week = earnings.week)
            }
        }

        SectionCard {
            BreakdownRow(tr(S.EARN_BASE), breakdown.basePay)
            BreakdownRow(tr(S.EARN_DISTANCE), breakdown.distancePay)
            BreakdownRow(tr(S.EARN_PEAK), breakdown.peakBonus)
            BreakdownRow(tr(S.EARN_RAIN), breakdown.rainBonus)
            BreakdownRow(tr(S.EARN_TIPS), breakdown.tips)
            BreakdownRow(tr(S.EARN_INCENTIVES), breakdown.incentives)
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (weekTab) tr(S.EARNINGS_WEEK) else tr(S.EARNINGS_TODAY),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                )
                Text(Format.rupees(breakdown.total), style = SandosTheme.numeric.medium, color = colors.ember)
            }
        }

        StreakCard(earnings)

        if (earnings.incentives.isNotEmpty()) {
            SectionCard {
                Text(tr(S.EARN_INCENTIVES), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                earnings.incentives.forEach { IncentiveRow(it, lang) }
            }
        }

        SectionCard {
            Text(tr(S.TRIP_HISTORY), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            earnings.trips.forEachIndexed { index, trip ->
                if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
                TripRow(trip)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = SandosTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.card)
            .border(1.dp, colors.hairline, RoundedCornerShape(22.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun TabSwitch(weekSelected: Boolean, onSelect: (Boolean) -> Unit) {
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
        listOf(false to tr(S.EARNINGS_TODAY), true to tr(S.EARNINGS_WEEK)).forEach { (isWeek, label) ->
            val selected = weekSelected == isWeek
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) colors.ember else Color.Transparent)
                    .clickable { onSelect(isWeek) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) colors.onEmber else colors.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun BreakdownRow(label: String, amount: Int) {
    val colors = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary)
        Text(Format.rupees(amount), style = SandosTheme.numeric.small.copy(fontSize = 16.sp), color = colors.textPrimary)
    }
}

@Composable
private fun StreakCard(earnings: Earnings) {
    val colors = SandosTheme.colors
    val target = earnings.streakTarget.coerceAtLeast(1)
    val fraction = (earnings.onTimeStreak.toFloat() / target).coerceIn(0f, 1f)
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tr(S.ON_TIME_STREAK), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Text(
                    tr(S.STREAK_PROGRESS, earnings.onTimeStreak, earnings.streakTarget),
                    style = SandosTheme.numeric.small,
                    color = colors.textSecondary,
                )
            }
            Text("+" + Format.rupees(earnings.streakBonus), style = SandosTheme.numeric.medium, color = colors.emerald)
        }
        ProgressBar(fraction = fraction, fill = colors.emerald)
    }
}

@Composable
private fun IncentiveRow(incentive: Incentive, lang: Lang) {
    val colors = SandosTheme.colors
    val title = if (lang == Lang.TA && incentive.titleTa.isNotBlank()) incentive.titleTa else incentive.title
    val target = incentive.target.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.textPrimary, modifier = Modifier.weight(1f))
            Text("+" + Format.rupees(incentive.reward), style = SandosTheme.numeric.small, color = colors.ember)
        }
        ProgressBar(fraction = (incentive.progress.toFloat() / target).coerceIn(0f, 1f), fill = colors.ember)
        Text("${incentive.progress} / ${incentive.target}", style = SandosTheme.numeric.small, color = colors.textMuted)
    }
}

@Composable
private fun ProgressBar(fraction: Float, fill: Color) {
    val colors = SandosTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(colors.hairline),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(fill),
        )
    }
}

@Composable
private fun TripRow(trip: TripRecord) {
    val colors = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "#${trip.orderNumber}",
                style = SandosTheme.numeric.small.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
            )
            Text(
                "${trip.area} · ${Format.shortDate(trip.completedAt)} ${Format.timeOfDay(trip.completedAt)} · ${Format.distance(trip.distanceKm)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(
                    text = when (trip.paymentMode) {
                        PaymentCollectedMode.COD_CASH -> tr(S.PAY_CASH)
                        PaymentCollectedMode.COD_UPI -> "UPI"
                        PaymentCollectedMode.PREPAID -> tr(S.PREPAID)
                    },
                    fg = colors.textSecondary,
                    bg = colors.cardElevated,
                )
                if (trip.onTime) Chip(tr(S.ON_TIME), colors.emerald, colors.emeraldSoft)
                else Chip(tr(S.LATE), colors.amber, colors.amberSoft)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Format.rupees(trip.amount), style = SandosTheme.numeric.medium, color = colors.textPrimary)
            if (trip.tip > 0) {
                Text("+" + Format.rupees(trip.tip) + " " + tr(S.EARN_TIPS), style = SandosTheme.numeric.small, color = colors.emerald)
            }
        }
    }
}

@Composable
private fun Chip(text: String, fg: Color, bg: Color) {
    Text(
        text = text,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall,
        color = fg,
    )
}

@Composable
private fun WeekBarChart(week: List<DayEarning>) {
    val colors = SandosTheme.colors
    val measurer = rememberTextMeasurer()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMillis = 700, easing = FastOutSlowInEasing)) }
    var selected by remember(week.size) { mutableIntStateOf((week.size - 1).coerceAtLeast(0)) }
    val maxAmount = (week.maxOfOrNull { it.amount } ?: 0).coerceAtLeast(1)

    val labelStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textMuted, textAlign = TextAlign.Center)
    val selectedLabelStyle = labelStyle.copy(color = colors.textPrimary)
    val amountStyle = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = colors.ember,
        textAlign = TextAlign.Center,
        fontFeatureSettings = "tnum",
    )
    val ember = colors.ember
    val soft = colors.emberSoft
    val hairline = colors.hairline

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .pointerInput(week.size) {
                detectTapGestures { pos ->
                    val slot = size.width.toFloat() / week.size
                    selected = (pos.x / slot).toInt().coerceIn(0, week.size - 1)
                }
            },
    ) {
        val slot = size.width / week.size
        val barWidth = slot * 0.5f
        val labelBand = 24.dp.toPx()
        val topBand = 22.dp.toPx()
        val chartHeight = size.height - labelBand - topBand
        val baseY = size.height - labelBand
        week.forEachIndexed { i, day ->
            val h = (day.amount.toFloat() / maxAmount) * chartHeight * progress.value
            val left = i * slot + (slot - barWidth) / 2f
            val isSel = i == selected
            val fill = if (isSel) ember else if (colors.isDark) soft else hairline
            drawTopRoundedBar(left, baseY - h.coerceAtLeast(4.dp.toPx()), barWidth, h.coerceAtLeast(4.dp.toPx()), fill)
            drawCentered(measurer, day.dayLabel, i * slot + slot / 2f, baseY + 4.dp.toPx(), if (isSel) selectedLabelStyle else labelStyle)
            if (isSel) {
                drawCentered(
                    measurer, Format.rupees(day.amount), i * slot + slot / 2f,
                    (baseY - h.coerceAtLeast(4.dp.toPx()) - 20.dp.toPx()).coerceAtLeast(0f), amountStyle,
                )
            }
        }
    }
}

private fun DrawScope.drawTopRoundedBar(left: Float, top: Float, width: Float, height: Float, color: Color) {
    val r = (width / 2f).coerceAtMost(10.dp.toPx()).coerceAtMost(height)
    val path = Path().apply {
        addRoundRect(
            RoundRect(
                left = left, top = top, right = left + width, bottom = top + height,
                topLeftCornerRadius = CornerRadius(r, r),
                topRightCornerRadius = CornerRadius(r, r),
                bottomLeftCornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                bottomRightCornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            ),
        )
    }
    drawPath(path, color)
}

private fun DrawScope.drawCentered(
    measurer: TextMeasurer,
    text: String,
    centerX: Float,
    top: Float,
    style: TextStyle,
) {
    val layout = measurer.measure(text = text, style = style, maxLines = 1)
    drawText(layout, topLeft = Offset(centerX - layout.size.width / 2f, top))
}

private fun sampleEarnings(): Earnings {
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val amounts = listOf(640, 820, 710, 940, 1100, 1280, 460)
    return Earnings(
        todayTrips = 6,
        todayEarnings = 460,
        onTimeStreak = 7,
        streakTarget = 10,
        streakBonus = 150,
        todayBreakdown = EarningsBreakdown(220, 140, 40, 0, 40, 20),
        weekBreakdown = EarningsBreakdown(2400, 1500, 420, 160, 310, 160),
        week = days.mapIndexed { i, d -> DayEarning(d, "2026-12-0${i + 1}", amounts[i], 5 + i % 3) },
        incentives = listOf(Incentive("i1", "Complete 40 trips this week", "இந்த வாரம் 40 trips முடிங்க", 40, 28, 500)),
        trips = listOf(
            TripRecord("o1", "SD-1042", "Perungudi", 1_765_540_000_000, 72, 3.4, true, PaymentCollectedMode.COD_CASH, 10),
            TripRecord("o2", "SD-1041", "Thoraipakkam", 1_765_538_000_000, 64, 2.1, false, PaymentCollectedMode.PREPAID),
        ),
    )
}

@Preview(showBackground = true, heightDp = 1200)
@Composable
private fun EarningsPreviewDark() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            EarningsScreen(state = RiderUiState(earnings = sampleEarnings()), onAction = {})
        }
    }
}

@Preview(showBackground = true, heightDp = 1200)
@Composable
private fun EarningsPreviewDaylightTamil() {
    SandosRiderTheme(darkTheme = false) {
        CompositionLocalProvider(LocalLang provides Lang.TA) {
            EarningsScreen(state = RiderUiState(lang = Lang.TA, earnings = sampleEarnings()), onAction = {})
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EarningsPreviewLoading() {
    SandosRiderTheme(darkTheme = true) { EarningsScreen(state = RiderUiState(), onAction = {}) }
}
