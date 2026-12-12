package com.sandos.rider.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sandos.rider.data.api.DayEarning
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.EarningsBreakdown
import com.sandos.rider.data.api.Incentive
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.TripRecord
import com.sandos.rider.domain.DailyGoalCalculator
import com.sandos.rider.domain.NetProfit
import com.sandos.rider.domain.NetProfitCalculator
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.StatementExport
import com.sandos.rider.ui.components.IntelligencePill
import com.sandos.rider.ui.components.RiderPillShape
import com.sandos.rider.ui.components.SandosSurfaceCard
import com.sandos.rider.ui.components.SlidingSegmentedPill
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import java.util.Locale

private enum class EarningsPeriod { TODAY, WEEK, MONTH }

/**
 * Interactive Earnings & Net Profit Intelligence:
 * - Single top switcher ("Today" | "This Week" | "Month") — zero duplicate toggle
 * - Rider Daily Goal Ring (tappable to edit target)
 * - True Take-Home Breakdown Card (stacked Net vs Fuel bar + 100% Customer Tips badge)
 * - Interactive 7-Day Gradient Bar Chart (tap any day for trips, gross, tips, fuel, net)
 * - Monthly Statement PDF card with month totals preview
 */
@Composable
fun EarningsScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val earnings = state.earnings
    if (earnings == null) {
        Column(
            modifier = modifier.fillMaxSize().background(c.canvas).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(color = c.ember)
            Spacer(Modifier.height(16.dp))
            Text(tr(S.LOADING), style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { onAction(RiderAction.Refresh) },
                modifier = Modifier.height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.ember, contentColor = c.onEmber),
            ) { Text(tr(S.REFRESH), style = MaterialTheme.typography.titleMedium) }
        }
        return
    }

    var period by rememberSaveable { mutableStateOf(EarningsPeriod.TODAY) }
    var editFuelRate by remember { mutableStateOf(false) }
    var editGoal by remember { mutableStateOf(false) }

    val todayProfit = state.netProfitToday ?: NetProfitCalculator.today(earnings, state.fuelRatePerKm)
    val weekProfit = state.netProfitWeek ?: NetProfitCalculator.week(earnings, state.fuelRatePerKm)
    val monthGross = (weekProfit.gross * 4.2).toInt().coerceAtLeast(weekProfit.gross)
    val monthKm = earnings.kmRiddenWeek * 4.2
    val monthProfit = NetProfitCalculator.compute(monthGross, monthKm, state.fuelRatePerKm, earnings.onlineMinutesWeek * 4)

    val activeProfit = when (period) {
        EarningsPeriod.TODAY -> todayProfit
        EarningsPeriod.WEEK -> weekProfit
        EarningsPeriod.MONTH -> monthProfit
    }
    val breakdown = when (period) {
        EarningsPeriod.TODAY -> earnings.todayBreakdown
        EarningsPeriod.WEEK, EarningsPeriod.MONTH -> earnings.weekBreakdown
    }
    val periodTrips = when (period) {
        EarningsPeriod.TODAY -> earnings.todayTrips
        EarningsPeriod.WEEK -> earnings.week.sumOf { it.trips }.takeIf { it > 0 } ?: earnings.todayTrips
        EarningsPeriod.MONTH -> (earnings.week.sumOf { it.trips } * 4).coerceAtLeast(earnings.todayTrips)
    }

    val lang = LocalLang.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = tr(S.TAB_EARNINGS),
            style = MaterialTheme.typography.headlineMedium,
            color = c.textPrimary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        // Single Top Switcher ("Today" | "This Week" | "Month")
        SlidingSegmentedPill(
            options = listOf(
                EarningsPeriod.TODAY to tr(S.EARNINGS_TODAY),
                EarningsPeriod.WEEK to tr(S.EARNINGS_WEEK),
                EarningsPeriod.MONTH to tr(S.EARNINGS_MONTH),
            ),
            selected = period,
            onSelect = { period = it },
            accentSelected = true,
        )

        // Daily Goal Ring (shown prominently on Today)
        if (period == EarningsPeriod.TODAY) {
            DailyGoalRingCard(
                currentNet = todayProfit.net,
                todayTrips = earnings.todayTrips,
                targetNet = state.dailyGoalNet,
                onEditGoal = { editGoal = true },
            )
        }

        // True Take-Home Breakdown Card
        TrueTakeHomeCard(
            profit = activeProfit,
            breakdown = breakdown,
            waitPayToday = if (period == EarningsPeriod.TODAY) earnings.todayWaitPay else 0,
            tripsCount = periodTrips,
            fuelRatePerKm = state.fuelRatePerKm,
            onEditFuel = { editFuelRate = true },
        )

        // Interactive 7-Day Gradient Bar Chart
        if (earnings.week.isNotEmpty()) {
            InteractiveWeekChartCard(
                earnings = earnings,
                selectedIndex = state.selectedChartDayIndex,
                fuelRatePerKm = state.fuelRatePerKm,
                onSelectDay = { onAction(RiderAction.SelectEarningsDay(it)) },
            )
        }

        // Streak & Incentives
        StreakProgressCard(earnings)

        if (earnings.incentives.isNotEmpty()) {
            SandosSurfaceCard(color = c.card, padding = 16.dp) {
                Text(tr(S.EARN_INCENTIVES), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                earnings.incentives.forEach { IncentiveRow(it, lang) }
            }
        }

        // Polished Monthly Statement PDF Card with month totals preview
        MonthlyStatementCard(
            monthGross = DemoFixturesV11.monthlyStatement(
                state.rider ?: com.sandos.rider.data.api.RiderProfile("r1", "Rider", "", branch = com.sandos.rider.data.api.Branch("b1", "Thoraipakkam", "OMR", 12.94, 80.23)),
                "2026-12",
                state.nowMs,
            ).let { NetProfitCalculator.applyToStatement(it, state.fuelRatePerKm) },
            export = state.statementExport,
            onExport = { onAction(RiderAction.ExportMonthlyStatement) },
        )

        // Trip History
        if (earnings.trips.isNotEmpty()) {
            SandosSurfaceCard(color = c.card, padding = 16.dp) {
                Text(tr(S.TRIP_HISTORY), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                earnings.trips.forEachIndexed { index, trip ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
                    TripRow(trip)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    if (editFuelRate) {
        FuelRateEditDialog(
            current = state.fuelRatePerKm,
            onDismiss = { editFuelRate = false },
            onConfirm = { rate ->
                editFuelRate = false
                onAction(RiderAction.SetFuelRate(rate))
            },
        )
    }

    if (editGoal) {
        DailyGoalDialog(
            currentTarget = state.dailyGoalNet,
            onDismiss = { editGoal = false },
            onConfirm = { target ->
                editGoal = false
                onAction(RiderAction.SetDailyGoal(target))
            },
        )
    }
}

@Composable
private fun DailyGoalRingCard(
    currentNet: Int,
    todayTrips: Int,
    targetNet: Int,
    onEditGoal: () -> Unit,
) {
    val c = SandosTheme.colors
    val goal = remember(currentNet, todayTrips, targetNet) {
        DailyGoalCalculator.computeGoal(currentNet, todayTrips, targetNet)
    }
    val animFraction by animateFloatAsState(
        targetValue = goal.fraction,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "goalRing",
    )
    val ringColor = if (goal.reached) c.emerald else c.ember

    SandosSurfaceCard(color = c.cardElevated, padding = 16.dp, onClick = onEditGoal) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(modifier = Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                val track = c.cardSunken
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 8.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                    drawArc(
                        ringColor,
                        -90f,
                        360f * animFraction,
                        false,
                        Offset(inset, inset),
                        arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = "${(animFraction * 100).toInt()}%",
                    style = SandosTheme.numeric.small,
                    color = ringColor,
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Flag, null, tint = ringColor, modifier = Modifier.size(15.dp))
                    Text(tr(S.EARNINGS_GOAL_TITLE), style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                }
                Text(
                    text = "${Format.rupees(goal.currentNet)} / ${Format.rupees(goal.targetNet)}",
                    style = SandosTheme.numeric.medium,
                    color = c.textPrimary,
                )
                Text(
                    text = if (goal.reached) tr(S.EARNINGS_GOAL_REACHED) else tr(S.EARNINGS_GOAL_TRIPS, goal.estimatedTripsLeft),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (goal.reached) c.emerald else c.textSecondary,
                )
            }

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(c.cardSunken),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, tint = c.textMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrueTakeHomeCard(
    profit: NetProfit,
    breakdown: EarningsBreakdown,
    waitPayToday: Int,
    tripsCount: Int,
    fuelRatePerKm: Double,
    onEditFuel: () -> Unit,
) {
    val c = SandosTheme.colors
    val fuelRatio = profit.fuelCostRatio.coerceIn(0f, 1f)
    val netRatio = (1f - fuelRatio).coerceIn(0f, 1f)

    SandosSurfaceCard(color = c.card, padding = 16.dp, elevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(tr(S.PROFIT_NET), style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                Text(
                    text = Format.rupees(profit.net),
                    style = SandosTheme.numeric.hero.copy(fontSize = 40.sp, lineHeight = 44.sp),
                    color = c.emerald,
                )
                Text(
                    text = "$tripsCount ${tr(S.STAT_TRIPS)} · ${Format.rupees(profit.gross)} ${tr(S.PROFIT_GROSS).lowercase()}",
                    style = SandosTheme.numeric.micro,
                    color = c.textMuted,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    onClick = onEditFuel,
                    shape = RiderPillShape,
                    color = c.amberSoft,
                    border = BorderStroke(1.dp, c.amber.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.LocalGasStation, null, tint = c.amber, modifier = Modifier.size(14.dp))
                        Text(
                            "${rateLabel(fuelRatePerKm)}/km",
                            style = SandosTheme.numeric.micro,
                            color = c.amber,
                        )
                        Icon(Icons.Rounded.Edit, null, tint = c.amber, modifier = Modifier.size(12.dp))
                    }
                }
                profit.netPerHour?.let {
                    IntelligencePill(tr(S.PROFIT_PER_HOUR, Format.rupees(it)), c.textPrimary, c.cardElevated, borderColor = c.hairline)
                }
            }
        }

        // Visual Stacked Bar: Net Take-Home (Emerald) vs Est. Fuel (Amber)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RiderPillShape)
                .background(c.cardSunken),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (netRatio > 0f) {
                Box(
                    Modifier
                        .weight(netRatio.coerceAtLeast(0.05f))
                        .fillMaxHeight()
                        .clip(RiderPillShape)
                        .background(c.emerald),
                )
            }
            if (fuelRatio > 0f) {
                Box(
                    Modifier
                        .weight(fuelRatio.coerceAtLeast(0.05f))
                        .fillMaxHeight()
                        .clip(RiderPillShape)
                        .background(c.amber),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(c.emerald))
                Text(
                    "${tr(S.PROFIT_NET)} ${Format.rupees(profit.net)}",
                    style = SandosTheme.numeric.micro,
                    color = c.emerald,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(c.amber))
                Text(
                    "${tr(S.PROFIT_FUEL)} -${Format.rupees(profit.fuelCost)}",
                    style = SandosTheme.numeric.micro,
                    color = c.amber,
                )
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))

        // Itemized Breakdown Pills + 100% Customer Tips badge
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IntelligencePill(
                text = "${tr(S.PAYOUT_BASE)}+${tr(S.PAYOUT_DISTANCE)} ${Format.rupees(breakdown.basePay + breakdown.distancePay)}",
                tint = c.textPrimary,
                background = c.cardElevated,
                borderColor = c.hairline,
            )
            if (waitPayToday > 0) {
                IntelligencePill(
                    text = "${tr(S.PAYOUT_WAIT)} ${Format.rupees(waitPayToday)}",
                    tint = c.emerald,
                    background = c.emeraldSoft,
                )
            }
            val bonus = breakdown.peakBonus + breakdown.rainBonus + breakdown.incentives
            if (bonus > 0) {
                IntelligencePill(
                    text = "${tr(S.PAYOUT_RAIN_PEAK)} ${Format.rupees(bonus)}",
                    tint = c.ember,
                    background = c.emberSoft,
                )
            }
            IntelligencePill(
                text = "${tr(S.EARNINGS_TIPS_KEPT)}: ${Format.rupees(breakdown.tips)}",
                tint = c.emerald,
                background = c.emeraldSoft,
                icon = Icons.Rounded.Favorite,
                borderColor = c.emerald.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun InteractiveWeekChartCard(
    earnings: Earnings,
    selectedIndex: Int?,
    fuelRatePerKm: Double,
    onSelectDay: (Int) -> Unit,
) {
    val c = SandosTheme.colors
    val week = earnings.week
    val activeIdx = (selectedIndex ?: (week.size - 1)).coerceIn(0, (week.size - 1).coerceAtLeast(0))
    val selectedDay = week.getOrNull(activeIdx)
    val dayDetail = selectedDay?.let { DailyGoalCalculator.dayStats(it, earnings, fuelRatePerKm) }

    val measurer = rememberTextMeasurer()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(week.size) {
        progress.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
    }
    val maxAmount = (week.maxOfOrNull { it.amount } ?: 0).coerceAtLeast(1)

    val labelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.textMuted, textAlign = TextAlign.Center)
    val selectedLabelStyle = labelStyle.copy(color = c.textPrimary, fontWeight = FontWeight.ExtraBold)
    val amountStyle = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        color = c.textSecondary,
        textAlign = TextAlign.Center,
        fontFeatureSettings = "tnum",
    )
    val selectedAmountStyle = amountStyle.copy(color = c.ember, fontSize = 11.sp)

    SandosSurfaceCard(color = c.card, padding = 16.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(tr(S.EARNINGS_WEEK), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            if (dayDetail != null) {
                Text(
                    text = tr(S.EARNINGS_SELECTED_DAY, dayDetail.dayLabel, dayDetail.trips),
                    style = SandosTheme.numeric.micro,
                    color = c.ember,
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .pointerInput(week.size) {
                    detectTapGestures { pos ->
                        val slot = size.width.toFloat() / week.size
                        val tapped = (pos.x / slot).toInt().coerceIn(0, week.size - 1)
                        onSelectDay(tapped)
                    }
                },
        ) {
            val slot = size.width / week.size
            val barWidth = slot * 0.48f
            val labelBand = 22.dp.toPx()
            val topBand = 20.dp.toPx()
            val chartHeight = size.height - labelBand - topBand
            val baseY = size.height - labelBand

            // Faint horizontal gridlines
            listOf(0.25f, 0.5f, 0.75f, 1f).forEach { frac ->
                val y = baseY - chartHeight * frac
                drawLine(c.hairline.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), strokeWidth = 0.7.dp.toPx())
            }

            week.forEachIndexed { i, day ->
                val h = (day.amount.toFloat() / maxAmount) * chartHeight * progress.value
                val barH = h.coerceAtLeast(6.dp.toPx())
                val left = i * slot + (slot - barWidth) / 2f
                val top = baseY - barH
                val isSel = i == activeIdx

                val brush = if (isSel) {
                    Brush.verticalGradient(listOf(c.ember, c.emberDeep), startY = top, endY = baseY)
                } else {
                    Brush.verticalGradient(
                        listOf(c.ember.copy(alpha = 0.36f), c.ember.copy(alpha = 0.14f)),
                        startY = top,
                        endY = baseY,
                    )
                }
                drawTopRoundedBar(left, top, barWidth, barH, brush)
                drawCentered(measurer, day.dayLabel, i * slot + slot / 2f, baseY + 4.dp.toPx(), if (isSel) selectedLabelStyle else labelStyle)
                drawCentered(
                    measurer,
                    "₹${day.amount}",
                    i * slot + slot / 2f,
                    (top - 16.dp.toPx()).coerceAtLeast(0f),
                    if (isSel) selectedAmountStyle else amountStyle,
                )
            }
        }

        if (dayDetail != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.cardElevated)
                    .border(1.dp, c.hairline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DayStatMini(tr(S.PROFIT_GROSS), Format.rupees(dayDetail.gross), c.textPrimary)
                DayStatMini(tr(S.EARN_TIPS), Format.rupees(dayDetail.tips), c.emerald)
                DayStatMini(tr(S.PROFIT_FUEL), "-${Format.rupees(dayDetail.estFuel)}", c.amber)
                DayStatMini(tr(S.PROFIT_NET), Format.rupees(dayDetail.net), c.emerald)
            }
        }
    }
}

@Composable
private fun DayStatMini(label: String, value: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = SandosTheme.numeric.small, color = tint)
        Text(label, style = MaterialTheme.typography.labelSmall, color = SandosTheme.colors.textMuted)
    }
}

@Composable
private fun MonthlyStatementCard(
    monthGross: com.sandos.rider.data.api.MonthlyStatement,
    export: StatementExport,
    onExport: () -> Unit,
) {
    val c = SandosTheme.colors
    SandosSurfaceCard(color = c.card, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.emberSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PictureAsPdf, null, tint = c.ember, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(tr(S.STATEMENT_TITLE), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(
                    "${monthGross.daysWorked} days · ${monthGross.totalTrips} ${tr(S.STAT_TRIPS)} · ${monthGross.onTimeRatePct}% ${tr(S.ON_TIME)}",
                    style = SandosTheme.numeric.micro,
                    color = c.textSecondary,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(c.cardSunken)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            DayStatMini(tr(S.PROFIT_GROSS), Format.rupees(monthGross.grossEarnings), c.textPrimary)
            DayStatMini(tr(S.PROFIT_FUEL), "-${Format.rupees(monthGross.estimatedFuelCost)}", c.amber)
            DayStatMini(tr(S.PROFIT_NET), Format.rupees(monthGross.netTakeHome), c.emerald)
        }

        OutlinedButton(
            onClick = { if (export !is StatementExport.Working) onExport() },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, c.ember),
        ) {
            if (export is StatementExport.Working) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.ember)
            } else {
                Icon(Icons.Rounded.PictureAsPdf, null, tint = c.ember, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(tr(S.STATEMENT_DOWNLOAD), color = c.textPrimary, style = MaterialTheme.typography.labelLarge)
        }
        if (export is StatementExport.Failed) {
            Text(tr(S.STATEMENT_FAILED), color = c.crimson, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun StreakProgressCard(earnings: Earnings) {
    val c = SandosTheme.colors
    val target = earnings.streakTarget.coerceAtLeast(1)
    val fraction = (earnings.onTimeStreak.toFloat() / target).coerceIn(0f, 1f)
    SandosSurfaceCard(color = c.card, padding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tr(S.ON_TIME_STREAK), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(tr(S.STREAK_PROGRESS, earnings.onTimeStreak, earnings.streakTarget), style = SandosTheme.numeric.small, color = c.textSecondary)
            }
            Text("+" + Format.rupees(earnings.streakBonus), style = SandosTheme.numeric.medium, color = c.emerald)
        }
        ProgressBar(fraction = fraction, fill = c.emerald)
    }
}

@Composable
private fun IncentiveRow(incentive: Incentive, lang: Lang) {
    val c = SandosTheme.colors
    val title = if (lang == Lang.TA && incentive.titleTa.isNotBlank()) incentive.titleTa else incentive.title
    val target = incentive.target.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, modifier = Modifier.weight(1f))
            Text("+" + Format.rupees(incentive.reward), style = SandosTheme.numeric.small, color = c.ember)
        }
        ProgressBar(fraction = (incentive.progress.toFloat() / target).coerceIn(0f, 1f), fill = c.ember)
    }
}

@Composable
private fun ProgressBar(fraction: Float, fill: Color) {
    val c = SandosTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RiderPillShape)
            .background(c.cardSunken),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(8.dp)
                .clip(RiderPillShape)
                .background(fill),
        )
    }
}

@Composable
private fun TripRow(trip: TripRecord) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("#${trip.orderNumber}", style = SandosTheme.numeric.small, color = c.textPrimary)
            Text(
                "${trip.area} · ${Format.timeOfDay(trip.completedAt)} · ${Format.distance(trip.distanceKm)}",
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val modeLabel = when (trip.paymentMode) {
                    PaymentCollectedMode.COD_CASH -> tr(S.PAY_CASH)
                    PaymentCollectedMode.COD_UPI -> "UPI"
                    PaymentCollectedMode.PREPAID -> tr(S.PREPAID)
                }
                IntelligencePill(modeLabel, c.textSecondary, c.cardElevated, borderColor = c.hairline, numeric = false)
                if (trip.onTime) {
                    IntelligencePill(tr(S.ON_TIME), c.emerald, c.emeraldSoft, numeric = false)
                } else {
                    IntelligencePill(tr(S.LATE), c.amber, c.amberSoft, numeric = false)
                }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(Format.rupees(trip.amount), style = SandosTheme.numeric.medium, color = c.textPrimary)
            if (trip.tip > 0) {
                Text("+${Format.rupees(trip.tip)} ${tr(S.EARN_TIPS)}", style = SandosTheme.numeric.micro, color = c.emerald)
            }
        }
    }
}

@Composable
private fun FuelRateEditDialog(current: Double, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    val parsed = NetProfitCalculator.sanitizeRate(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(S.PROFIT_FUEL)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(6) },
                singleLine = true,
                isError = parsed == null,
                label = { Text(bi("₹ per km", "₹ / கி.மீ")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onConfirm) }, enabled = parsed != null) { Text(tr(S.OK)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(S.CANCEL)) } },
    )
}

@Composable
private fun DailyGoalDialog(currentTarget: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val c = SandosTheme.colors
    var text by remember { mutableStateOf(currentTarget.toString()) }
    val parsed = text.toIntOrNull()?.takeIf { it in DailyGoalCalculator.MIN_DAILY_GOAL..DailyGoalCalculator.MAX_DAILY_GOAL }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(S.EARNINGS_GOAL_TITLE)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(500, 800, 1000, 1200).forEach { preset ->
                        Text(
                            text = Format.rupees(preset),
                            style = SandosTheme.numeric.micro,
                            color = if (text == preset.toString()) c.onEmber else c.textPrimary,
                            modifier = Modifier
                                .clip(RiderPillShape)
                                .background(if (text == preset.toString()) c.ember else c.cardElevated)
                                .clickable(role = Role.Button) { text = preset.toString() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(4) },
                    singleLine = true,
                    isError = parsed == null,
                    prefix = { Text("₹") },
                    label = { Text(bi("Daily net target", "தினசரி லாப இலக்கு")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onConfirm) }, enabled = parsed != null) { Text(tr(S.OK)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(S.CANCEL)) } },
    )
}

private fun rateLabel(rate: Double): String =
    "₹" + (if (rate % 1.0 == 0.0) rate.toInt().toString() else String.format(Locale.US, "%.2f", rate).trimEnd('0').trimEnd('.'))

private fun DrawScope.drawTopRoundedBar(left: Float, top: Float, width: Float, height: Float, brush: Brush) {
    val r = (width / 2f).coerceAtMost(8.dp.toPx()).coerceAtMost(height)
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
    drawPath(path, brush)
}

private fun DrawScope.drawCentered(measurer: TextMeasurer, text: String, centerX: Float, top: Float, style: TextStyle) {
    val layout = measurer.measure(text = text, style = style, maxLines = 1)
    drawText(layout, topLeft = Offset(centerX - layout.size.width / 2f, top))
}

private fun sampleEarnings(): Earnings {
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val amounts = listOf(640, 820, 710, 940, 1100, 1280, 486)
    return Earnings(
        todayTrips = 6,
        todayEarnings = 486,
        onTimeStreak = 7,
        streakTarget = 10,
        streakBonus = 150,
        kmRiddenToday = 38.4,
        kmRiddenWeek = 412.6,
        onlineMinutesToday = 312,
        onlineMinutesWeek = 2870,
        todayWaitPay = 6,
        todayBreakdown = EarningsBreakdown(220, 140, 40, 26, 40, 20),
        weekBreakdown = EarningsBreakdown(2400, 1500, 420, 160, 310, 160),
        week = days.mapIndexed { i, d -> DayEarning(d, "2026-12-0${i + 1}", amounts[i], 5 + i % 3) },
        incentives = listOf(Incentive("i1", "Complete 40 trips this week", "இந்த வாரம் 40 trips முடிங்க", 40, 28, 500)),
        trips = listOf(
            TripRecord("o1", "SD-1042", "Perungudi", 1_765_540_000_000, 72, 3.4, true, PaymentCollectedMode.COD_CASH, 10),
            TripRecord("o2", "SD-1041", "Thoraipakkam", 1_765_538_000_000, 64, 2.1, false, PaymentCollectedMode.PREPAID),
        ),
    )
}

@Preview(showBackground = true, heightDp = 1280)
@Composable
private fun EarningsV2DarkPreview() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            EarningsScreen(state = RiderUiState(earnings = sampleEarnings()), onAction = {})
        }
    }
}
