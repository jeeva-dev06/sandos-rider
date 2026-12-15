package com.sandos.rider.ui.screens

import com.sandos.rider.BrandConfig
import com.sandos.rider.ui.components.OrderTokenText
import com.sandos.rider.ui.components.OrderNoteLine
import com.sandos.rider.ui.components.OrderKindBadge
import com.sandos.rider.PlatformActions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.KitchenReturnPulse
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.PickupChance
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.ShiftControlsReducer
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.components.BreathingStatusDot
import com.sandos.rider.ui.components.EmberGradientButton
import com.sandos.rider.ui.components.IntelligencePill
import com.sandos.rider.ui.components.ReturnToKitchenPulseCard
import com.sandos.rider.ui.components.RiderPillShape
import com.sandos.rider.ui.components.SandosStreetMap
import com.sandos.rider.ui.components.SandosSurfaceCard
import com.sandos.rider.ui.components.ShiftControlsPanel
import com.sandos.rider.ui.components.TacticalStopMarker
import com.sandos.rider.ui.components.launchNavigation
import com.sandos.rider.ui.components.softShadow
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Map-first Tactical Home Cockpit:
 * - Top ~55% full-bleed interactive OMR map with live Kitchen Grill Heat Ring & Rider Radar
 * - Floating Branch + Pulse pill & Safety Shield (SOS)
 * - Floating bottom sheet with compact KPIs, streak bar, single Go-Online control / Quick Shift Pill Dock
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiderHomeScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    onOpenActive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val online = state.duty == DutyStatus.ONLINE
    var showShiftSheet by remember { mutableStateOf(false) }

    val branch = state.rider?.branch
    val branchLabel = shortBranchLabel(branch?.name, branch?.area)
    val pulse = state.kitchenPulse
    val onBreak = state.shift.isOnBreak && ShiftControlsReducer.breakSecondsLeft(state.shift, state.nowMs) > 0

    val activeStops = state.activeOrder?.let { ord ->
        listOf(
            TacticalStopMarker(
                id = ord.id,
                label = ord.displayToken,
                area = ord.drop.area,
                lat = ord.drop.lat,
                lng = ord.drop.lng,
                bagColor = ord.bagColor,
                isFocused = true,
            ),
        )
    }.orEmpty()

    Column(modifier = modifier.fillMaxSize().background(c.canvas)) {
        val kitchenPoint = MapGeoMath.sanitizePoint(branch?.lat, branch?.lng)
        val liveRiderPoint = state.riderLocation ?: if (state.demoMode && online) {
            GeoPoint(12.9355, 80.2338)
        } else {
            null
        }
        val activeOrder = state.activeOrder

        // Top Map Viewport (strictly above docked bottom cockpit sheet — zero overlap)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.92f),
        ) {
            SandosStreetMap(
                modifier = Modifier.fillMaxSize(),
                online = online,
                kitchenLat = kitchenPoint.lat,
                kitchenLng = kitchenPoint.lng,
                riderLat = liveRiderPoint?.lat,
                riderLng = liveRiderPoint?.lng,
                stops = activeStops,
                pickupChance = pulse?.expectedPickupChance ?: PickupChance.HIGH,
                showRadarOnRider = online && activeOrder == null,
                dimWhenOffline = true,
                interactive = true,
                recenterAlignment = if (online && activeOrder != null) Alignment.BottomStart else Alignment.BottomEnd,
                recenterPadding = if (online && activeOrder != null) {
                    PaddingValues(start = 14.dp, bottom = 12.dp)
                } else {
                    PaddingValues(end = 14.dp, bottom = 12.dp)
                },
                onRecenter = { onAction(RiderAction.RefreshLocation) },
            )

            // Subtle bottom transition above docked cockpit sheet
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, c.canvas.copy(alpha = 0.65f)))),
            )

            // Floating Top HUD — flexible branch pill so Power + SOS NEVER clip off right edge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier
                            .softShadow(4.dp, RiderPillShape)
                            .clip(RiderPillShape)
                            .background(c.card.copy(alpha = 0.94f))
                            .border(1.dp, c.hairline, RiderPillShape)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(Icons.Rounded.Storefront, contentDescription = null, tint = c.ember, modifier = Modifier.size(16.dp))
                        Text(
                            text = branchLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        BreathingStatusDot(
                            color = if (online) c.emerald else c.textMuted,
                            size = 7.dp,
                            pulse = online,
                        )
                        Text(
                            text = if (online) tr(S.ONLINE) else tr(S.OFFLINE),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (online) c.emerald else c.textMuted,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                if (online) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .softShadow(4.dp, CircleShape)
                            .clip(CircleShape)
                            .background(c.card.copy(alpha = 0.94f))
                            .border(1.dp, c.hairline, CircleShape)
                            .clickable(enabled = !state.dutyBusy) { onAction(RiderAction.ToggleDuty) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.dutyBusy) {
                            CircularProgressIndicator(color = c.ember, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(
                                Icons.Rounded.PowerSettingsNew,
                                contentDescription = tr(S.GO_OFFLINE),
                                tint = c.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Compact Safety Shield (SOS)
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .softShadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(c.crimsonSoft)
                        .border(1.dp, c.crimson.copy(alpha = 0.5f), CircleShape)
                        .clickable {
                            onAction(RiderAction.TriggerSos)
                            val phone = state.rider?.managerPhone?.ifBlank { null } ?: BrandConfig.EMERGENCY_PHONE
                            PlatformActions.dialPhone(phone)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = tr(S.SOS),
                        tint = c.crimson,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Show floating map Navigate chip only when an active order is on bike (idle pulse card already provides it below)
            if (online && activeOrder != null) {
                val (navTarget, navLabel) = resolveHomeNavigationTarget(activeOrder, branch, kitchenPoint)
                Surface(
                    onClick = { launchNavigation(navTarget, navLabel) },
                    shape = RiderPillShape,
                    color = c.ember,
                    shadowElevation = 5.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Rounded.Navigation, contentDescription = null, tint = c.onEmber, modifier = Modifier.size(16.dp))
                        Text(
                            text = tr(S.NAVIGATE),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.onEmber,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Bottom Docked Cockpit Panel (cleanly below map, comfortable spacing above nav bar)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.08f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = c.canvas,
            border = BorderStroke(1.dp, c.hairline),
            shadowElevation = if (c.isDark) 0.dp else 8.dp,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Subtle grab handle
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(RiderPillShape)
                                .background(c.hairline),
                        )
                    }
                }

                if (!state.networkOnline) {
                    item {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            CompactBanner(tr(S.NETWORK_OFFLINE), Icons.Rounded.WifiOff, c.amber, c.amberSoft)
                        }
                    }
                }
                if (state.serverWaking) {
                    item {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            CompactBanner(tr(S.SERVER_WAKING), Icons.Rounded.HourglassTop, c.amber, c.amberSoft)
                        }
                    }
                }
                if (state.pendingSyncCount > 0) {
                    item {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            CompactBanner(tr(S.PENDING_SYNC, state.pendingSyncCount), Icons.Rounded.Sync, c.amber, c.amberSoft)
                        }
                    }
                }

                state.lastDeliveredPayout?.let { payout ->
                    item {
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            DeliveredCelebrationRow(payout = payout) {
                                onAction(RiderAction.DismissDeliveredBanner)
                            }
                        }
                    }
                }

                // Today's compact KPI strip + Streak bar
                item {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        CompactKpiAndStreakCard(state)
                    }
                }

                if (!online) {
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = tr(S.OFFLINE_HINT),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.textSecondary,
                            )
                            SlideOrTapDutyButton(
                                label = tr(S.HOME_DUTY_CTA),
                                busy = state.dutyBusy,
                                onActivate = { onAction(RiderAction.ToggleDuty) },
                            )
                        }
                    }
                } else {
                    // Edge-to-edge scrolling Quick Shift Pill Dock
                    item {
                        QuickShiftPillDock(
                            state = state,
                            onBreak = onBreak,
                            onOpenShiftSheet = { showShiftSheet = true },
                            onAction = onAction,
                        )
                    }

                    if (onBreak) {
                        item {
                            val left = ShiftControlsReducer.breakSecondsLeft(state.shift, state.nowMs)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(c.amberSoft)
                                    .border(1.dp, c.amber.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Coffee, null, tint = c.amber, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(tr(S.BREAK_ON, Format.clock(left)), style = SandosTheme.numeric.small, color = c.amber)
                                    Text(tr(S.BREAK_STREAK_SAFE), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                                }
                                TextButton(onClick = { onAction(RiderAction.EndBreak) }) {
                                    Text(tr(S.BREAK_END), color = c.amber, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    state.activeOrder?.let { order ->
                        item {
                            Box(Modifier.padding(horizontal = 16.dp)) {
                                ActiveBannerCard(order = order, onOpenActive = onOpenActive)
                            }
                        }
                    }

                    if (state.available.isNotEmpty()) {
                        item {
                            Text(
                                text = tr(S.AVAILABLE_ORDERS),
                                style = MaterialTheme.typography.titleMedium,
                                color = c.textPrimary,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                        items(state.available, key = { it.offerId }) { offer ->
                            Box(Modifier.padding(horizontal = 16.dp)) {
                                AvailableOfferCard(offer) { onAction(RiderAction.AcceptOffer(offer.offerId)) }
                            }
                        }
                    } else if (state.activeOrder == null) {
                        if (pulse != null && !onBreak) {
                            item {
                                ReturnToKitchenPulseCard(
                                    pulse = pulse,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        } else {
                            item {
                                SandosSurfaceCard(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = c.cardElevated,
                                    padding = 14.dp,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        BreathingStatusDot(color = c.emerald, size = 10.dp)
                                        Text(
                                            text = tr(S.WAITING_FOR_ORDERS),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = c.textSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showShiftSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showShiftSheet = false },
            sheetState = sheetState,
            containerColor = c.canvas,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = tr(S.HOME_SHIFT_QUICK),
                    style = MaterialTheme.typography.titleLarge,
                    color = c.textPrimary,
                )
                ShiftControlsPanel(
                    shift = state.shift,
                    nowMs = state.nowMs,
                    onAction = onAction,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

fun resolveHomeNavigationTarget(
    activeOrder: RiderOrder?,
    branch: Branch?,
    kitchenPoint: GeoPoint = MapGeoMath.sanitizePoint(branch?.lat, branch?.lng),
): Pair<GeoPoint, String> {
    if (activeOrder == null) {
        return kitchenPoint to (branch?.name ?: BrandConfig.FALLBACK_KITCHEN_NAME)
    }
    val preKitchen = activeOrder.status == OrderStatus.ASSIGNED || activeOrder.status == OrderStatus.AT_KITCHEN
    val target = if (preKitchen) {
        kitchenPoint
    } else {
        MapGeoMath.sanitizePoint(activeOrder.drop.lat, activeOrder.drop.lng, kitchenPoint)
    }
    val label = if (preKitchen) (branch?.name ?: BrandConfig.FALLBACK_KITCHEN_NAME) else activeOrder.customer.name
    return target to label
}

fun shortBranchLabel(name: String?, area: String?): String {
    val cleanArea = area?.trim().orEmpty()
    val cleanName = name?.trim().orEmpty().removePrefix(BrandConfig.BRANCH_NAME_PREFIX).trim()
    return when {
        cleanName.isNotBlank() -> cleanName
        cleanArea.isNotBlank() -> cleanArea
        else -> BrandConfig.FALLBACK_KITCHEN_AREA
    }
}

@Composable
private fun CompactKpiAndStreakCard(state: RiderUiState) {
    val c = SandosTheme.colors
    val trips = state.earnings?.todayTrips ?: 0
    val net = state.netProfitToday?.net ?: state.earnings?.todayEarnings ?: 0
    val cod = state.vault?.cashInHand ?: state.cashShift?.cashInHand ?: 0
    val streak = state.earnings?.onTimeStreak ?: 0
    val target = (state.earnings?.streakTarget ?: 10).coerceAtLeast(1)
    val bonus = state.earnings?.streakBonus ?: 150
    val fraction = (streak.toFloat() / target.toFloat()).coerceIn(0f, 1f)

    SandosSurfaceCard(color = c.card, padding = 14.dp, elevation = 2.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            KpiStatItem(
                value = trips.toString(),
                label = tr(S.STAT_TRIPS),
                tint = c.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.width(1.dp).height(28.dp).background(c.hairline))
            KpiStatItem(
                value = Format.rupees(net),
                label = tr(S.PROFIT_NET),
                tint = c.emerald,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.width(1.dp).height(28.dp).background(c.hairline))
            KpiStatItem(
                value = Format.rupees(cod),
                label = tr(S.STAT_COD_HELD),
                tint = if (cod > 0) c.amber else c.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }

        // Streak progress bar
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr(S.ON_TIME_STREAK),
                    style = MaterialTheme.typography.labelMedium,
                    color = c.textSecondary,
                )
                Text(
                    text = tr(S.HOME_STREAK_TARGET, streak, target, Format.rupees(bonus)),
                    style = SandosTheme.numeric.micro,
                    color = c.ember,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RiderPillShape)
                    .background(c.cardSunken),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .clip(RiderPillShape)
                        .background(c.emberGradient),
                )
            }
        }
    }
}

@Composable
private fun KpiStatItem(
    value: String,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = value, style = SandosTheme.numeric.medium, color = tint, maxLines = 1)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = SandosTheme.colors.textMuted, maxLines = 1)
    }
}

@Composable
private fun SlideOrTapDutyButton(
    label: String,
    busy: Boolean,
    onActivate: () -> Unit,
) {
    val c = SandosTheme.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestActivate by rememberUpdatedState(onActivate)
    val dragOffset = remember { Animatable(0f) }
    val density = LocalDensity.current
    val thumbSize = 48.dp
    val pad = 5.dp
    val thumbPx = with(density) { thumbSize.toPx() }
    val padPx = with(density) { pad.toPx() }

    val hint = rememberInfiniteTransition(label = "goOnlineChevrons")
    val phase by hint.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "p")

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .softShadow(6.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(c.emberGradient)
            .clickable(enabled = !busy) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                latestActivate()
            },
    ) {
        val totalPx = with(density) { maxWidth.toPx() }
        val maxTravel = (totalPx - thumbPx - padPx * 2).coerceAtLeast(1f)

        // Centered label
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = c.onEmber,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 64.dp),
        )

        // Trailing shimmer chevrons
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(2) { i ->
                val shifted = ((phase - i * 0.25f) % 1f + 1f) % 1f
                val pulse = 1f - abs(2f * shifted - 1f)
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = c.onEmber.copy(alpha = 0.35f + 0.65f * pulse),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // Slideable thumb
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((padPx + dragOffset.value).roundToInt(), 0) }
                .size(thumbSize)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.22f))
                .pointerInput(maxTravel, busy) {
                    if (busy) return@pointerInput
                    var dragged = 0f
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragged = (dragged + dragAmount).coerceIn(0f, maxTravel)
                            scope.launch { dragOffset.snapTo(dragged) }
                        },
                        onDragEnd = {
                            scope.launch {
                                if (dragged / maxTravel >= 0.72f) {
                                    dragOffset.animateTo(maxTravel, tween(100))
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    latestActivate()
                                }
                                dragged = 0f
                                dragOffset.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
                            }
                        },
                        onDragCancel = {
                            dragged = 0f
                            scope.launch { dragOffset.animateTo(0f) }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (busy) {
                CircularProgressIndicator(color = c.onEmber, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
            } else {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = label, tint = c.onEmber, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun QuickShiftPillDock(
    state: RiderUiState,
    onBreak: Boolean,
    onOpenShiftSheet: () -> Unit,
    onAction: (RiderAction) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        item {
            ShiftDockPill(
                icon = Icons.Rounded.Coffee,
                label = tr(S.BREAK_TAKE),
                active = onBreak,
                onClick = onOpenShiftSheet,
            )
        }
        item {
            ShiftDockPill(
                icon = Icons.Rounded.Home,
                label = tr(S.HEADING_HOME),
                active = state.shift.headingHomeEnabled,
                onClick = onOpenShiftSheet,
            )
        }
        item {
            ShiftDockPill(
                icon = Icons.Rounded.Umbrella,
                label = tr(S.HOME_RAIN_SHORT),
                active = state.shift.rainGloveModeEnabled,
                onClick = { onAction(RiderAction.SetRainGloveMode(!state.shift.rainGloveModeEnabled)) },
            )
        }
        item {
            ShiftDockPill(
                icon = Icons.Rounded.RecordVoiceOver,
                label = tr(S.HOME_VOICE_SHORT, state.lang.shortLabel),
                active = state.shift.voiceCuesEnabled,
                onClick = { onAction(RiderAction.SetVoiceCues(!state.shift.voiceCuesEnabled)) },
            )
        }
    }
}

@Composable
private fun ShiftDockPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RiderPillShape)
            .background(if (active) c.emberSoft else c.card)
            .border(1.dp, if (active) c.ember.copy(alpha = 0.6f) else c.hairline, RiderPillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (active) c.ember else c.textSecondary, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) c.ember else c.textPrimary,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun ActiveBannerCard(order: RiderOrder, onOpenActive: () -> Unit) {
    val c = SandosTheme.colors
    SandosSurfaceCard(
        color = c.emberSoft,
        borderColor = c.ember.copy(alpha = 0.55f),
        padding = 14.dp,
        onClick = onOpenActive,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(c.emberGradient),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.TwoWheeler, contentDescription = null, tint = c.onEmber, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OrderTokenText(
                        orderNumber = order.orderNumber,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = c.textPrimary,
                    )
                    Text(
                        text = "· ${order.drop.area}",
                        style = MaterialTheme.typography.titleSmall,
                        color = c.textPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Text(
                    text = tr(S.HOME_ACTIVE_BANNER),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.ember,
                    maxLines = 1,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = c.ember)
        }
    }
}

@Composable
private fun AvailableOfferCard(offer: DispatchOffer, onAccept: () -> Unit) {
    val c = SandosTheme.colors
    val order = offer.order
    SandosSurfaceCard(color = c.card, padding = 14.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(order.drop.area, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OrderTokenText(order.orderNumber, style = SandosTheme.numeric.micro, color = c.textSecondary)
                    Text(
                        "· ${Format.distance(order.distanceKm)} · ${tr(S.ORDER_ITEMS, order.itemCount)}",
                        style = SandosTheme.numeric.micro,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OrderKindBadge(order)
                OrderNoteLine(order)
            }
            IntelligencePill(
                text = Format.rupees(offer.payoutBreakdown?.guaranteedTotal ?: order.payout),
                tint = c.emerald,
                background = c.emeraldSoft,
            )
        }
        EmberGradientButton(
            text = "${tr(S.OFFER_ACCEPT)} · ${Format.rupees(offer.payoutBreakdown?.guaranteedTotal ?: order.payout)}",
            height = 48.dp,
            onClick = onAccept,
        )
    }
}

@Composable
private fun DeliveredCelebrationRow(payout: Int, onDismiss: () -> Unit) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.emeraldSoft)
            .border(1.dp, c.emerald.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CheckCircle, null, tint = c.emerald, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = tr(S.DELIVERED_EARNED, Format.rupees(payout)),
            style = MaterialTheme.typography.titleSmall,
            color = c.emerald,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Rounded.Close, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun CompactBanner(text: String, icon: ImageVector, tint: Color, bg: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = SandosTheme.colors.textPrimary)
    }
}

// ---------------------------------------------------------------- previews

private fun previewBranch() = Branch("b1", "Sandos Thoraipakkam", "OMR", 12.94, 80.24, "9000000000", "sandos@upi")

private fun previewOrder(id: String, status: KitchenStatus, cod: Boolean) = RiderOrder(
    id = id,
    orderNumber = "#SD-" + id,
    kitchenStatus = status,
    kitchenStage = if (status == KitchenStatus.PREPARING) "Grilling" else null,
    kitchenEtaSec = if (status == KitchenStatus.PREPARING) 220 else null,
    branch = previewBranch(),
    customer = Customer("Priya Raman", "9000000001"),
    drop = DropAddress("12, Lake View Rd", "Block B, Flat 4C", "Near Metro Pillar 14", "Perungudi", 12.96, 80.25),
    items = listOf(OrderItem("i1", "Chicken Burger", 2), OrderItem("i2", "Peri Peri Fries", 1)),
    paymentMode = if (cod) PaymentMode.COD else PaymentMode.PREPAID,
    codAmount = if (cod) 480 else 0,
    orderTotal = 480,
    distanceKm = 3.4,
    payout = 62,
)

@Preview
@Composable
private fun RiderHomeOfflinePreview() {
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            RiderHomeScreen(
                state = RiderUiState(
                    duty = DutyStatus.OFFLINE,
                    rider = RiderProfile("r1", "Karthik", "9000000002", branch = previewBranch(), managerPhone = "9000000003"),
                    earnings = Earnings(todayTrips = 6, todayEarnings = 582, onTimeStreak = 6, streakTarget = 10, streakBonus = 150),
                    kitchenPulse = KitchenReturnPulse("Sandos Thoraipakkam", 12.94, 80.24, 3, PickupChance.HIGH, "3 grilling", "3 grill"),
                ),
                onAction = {},
                onOpenActive = {},
            )
        }
    }
}

@Preview
@Composable
private fun RiderHomeOnlinePreview() {
    SandosRiderTheme(darkTheme = false) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            RiderHomeScreen(
                state = RiderUiState(
                    duty = DutyStatus.ONLINE,
                    darkMode = false,
                    rider = RiderProfile("r1", "Karthik", "9000000002", branch = previewBranch(), managerPhone = "9000000003"),
                    earnings = Earnings(todayTrips = 7, todayEarnings = 684, onTimeStreak = 7, streakTarget = 10, streakBonus = 150),
                    kitchenPulse = KitchenReturnPulse("Sandos Thoraipakkam", 12.94, 80.24, 4, PickupChance.HIGH, "4 orders grilling · High pickup chance", "4 order grill"),
                ),
                onAction = {},
                onOpenActive = {},
            )
        }
    }
}
