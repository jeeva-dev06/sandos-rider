package com.sandos.rider.ui.screens

import com.sandos.rider.ui.components.QrCodeImage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TwoWheeler
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sandos.rider.PlatformActions
import com.sandos.rider.PlatformConfig
import com.sandos.rider.domain.ActiveRouteHudCalculator
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteProgress
import com.sandos.rider.domain.SimulatorLegPlanner
import com.sandos.rider.location.SimulatorUiState
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DeliveryPreset
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.ItemFlag
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RelayStatus
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.BatchOrderCoordinator
import com.sandos.rider.domain.BatchState
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.MapGeoMath
import com.sandos.rider.domain.UpiPayment
import com.sandos.rider.domain.WaitPayCalculator
import com.sandos.rider.domain.WaitPayStatus
import com.sandos.rider.domain.toStringKey
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.LocalLang
import com.sandos.rider.i18n.S
import com.sandos.rider.i18n.bi
import com.sandos.rider.i18n.tr
import com.sandos.rider.ui.RiderAction
import com.sandos.rider.ui.RiderUiState
import com.sandos.rider.ui.components.BagChecklistCard
import com.sandos.rider.ui.components.BreakdownRelaySheet
import com.sandos.rider.ui.components.ChangeHelperBar
import com.sandos.rider.ui.components.EmberGradientButton
import com.sandos.rider.ui.components.GateNoteCard
import com.sandos.rider.ui.components.GateNotesSheet
import com.sandos.rider.ui.components.IntelligencePill
import com.sandos.rider.ui.components.ManagerEscalationSheet
import com.sandos.rider.ui.components.OrderKindBadge
import com.sandos.rider.ui.components.OrderNoteLine
import com.sandos.rider.ui.components.OrderTokenText
import com.sandos.rider.ui.components.RiderTestTags
import com.sandos.rider.ui.components.QrCodeImage
import com.sandos.rider.ui.components.RiderHapticEvent
import com.sandos.rider.ui.components.RiderHaptics
import com.sandos.rider.ui.components.RiderPillShape
import com.sandos.rider.ui.components.RiderQuickCommBar
import com.sandos.rider.ui.components.SandosStreetMap
import com.sandos.rider.ui.components.SandosSurfaceCard
import com.sandos.rider.ui.components.SlideToConfirmBar
import com.sandos.rider.ui.components.SlidingSegmentedPill
import com.sandos.rider.ui.components.TacticalStopMarker
import com.sandos.rider.ui.components.UnreachableProtocolSheet
import com.sandos.rider.ui.components.launchNavigation
import com.sandos.rider.ui.components.softShadow
import com.sandos.rider.ui.theme.SandosRiderTheme
import com.sandos.rider.ui.theme.SandosTheme
import com.sandos.rider.util.Format
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Share of the screen the stage cockpit sheet covers when there is room. */
private const val SHEET_FRACTION = 0.66f

/** The sheet never shrinks below this share, however tall the floating top controls get. */
private const val MIN_SHEET_FRACTION = 0.5f

/** Free map kept between the floating top controls (HUD, simulator bar) and the map controls below them. */
private val MAP_TOP_CLEARANCE: Dp = 24.dp

/** How far the map runs under the sheet's rounded top edge. */
private val SHEET_TUCK: Dp = 24.dp

/** Clearance between the sheet's top edge and the floating map controls (Recenter, Navigate). */
private val MAP_CONTROL_GAP: Dp = 12.dp

private fun stepIndex(status: OrderStatus): Int = when (status) {
    OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN -> 0
    OrderStatus.PICKED_UP -> 1
    OrderStatus.ARRIVED_AT_DROP -> 2
    OrderStatus.DELIVERED -> 3
    OrderStatus.CANCELLED -> 0
}

private fun presetKey(p: DeliveryPreset): S = when (p) {
    DeliveryPreset.LEAVE_AT_GATE -> S.PRESET_LEAVE_AT_GATE
    DeliveryPreset.DONT_RING_BELL -> S.PRESET_DONT_RING
    DeliveryPreset.CALL_ON_ARRIVAL -> S.PRESET_CALL_ON_ARRIVAL
    DeliveryPreset.LEAVE_WITH_SECURITY -> S.PRESET_SECURITY
    DeliveryPreset.CONTACTLESS -> S.PRESET_CONTACTLESS
}

/**
 * Stage-Adaptive Active Delivery Cockpit:
 * - Top 36% live tactical route map + ETA pill + Navigate FAB + Safety & Help Shield
 * - Bottom 64% context-aware sheet showing ONLY controls relevant to the active stage:
 *   Stage 1A (ASSIGNED): Heading to Kitchen
 *   Stage 1B (AT_KITCHEN): Bag Verification & Color Tag
 *   Stage 2 (PICKED_UP): En Route + Gate Note + Quick Comms
 *   Stage 3 (ARRIVED_AT_DROP): COD/UPI QR + Change Helper + 5-min Shield + 4-digit PIN CTA
 * - Plus a 2-second Instant Trip Celebration micro-overlay when a drop completes!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveDeliveryScreen(
    state: RiderUiState,
    onAction: (RiderAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val haptics = LocalHapticFeedback.current
    val order = state.activeOrder
    val delivery = state.delivery

    var gateSheetOpen by remember { mutableStateOf(false) }
    var safetyHubOpen by remember { mutableStateOf(false) }
    var helpSheetOpen by remember { mutableStateOf(false) }
    var relaySheetOpen by remember { mutableStateOf(false) }
    var showDoorstepQr by remember(order?.id) { mutableStateOf(false) }

    val relay = state.relay
    val relayLive = relay != null && (relay.status == RelayStatus.REQUESTING_RELAY || relay.status == RelayStatus.RELAY_ASSIGNED)

    // Auto-dismiss the 2-second celebration overlay if still on Active (e.g. after Stop 1 of a batch)
    LaunchedEffect(state.lastDeliveredPayout) {
        if (state.lastDeliveredPayout != null) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(2_200L)
            onAction(RiderAction.DismissDeliveredBanner)
        }
    }

    if (order == null || delivery == null) {
        if (relay?.status == RelayStatus.HANDED_OVER) {
            BreakdownRelaySheet(
                relay = relay,
                hasActiveOrder = false,
                sosSentAtMs = state.sosSentAtMs,
                managerPhone = state.rider?.managerPhone.orEmpty(),
                onAction = onAction,
                onDismiss = { onAction(RiderAction.DismissRelay) },
            )
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(c.canvas),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(c.cardElevated)
                        .border(1.dp, c.hairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.TwoWheeler, null, tint = c.textMuted, modifier = Modifier.size(48.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    tr(S.NO_ACTIVE_ORDER),
                    style = MaterialTheme.typography.titleLarge,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            TripCelebrationOverlay(
                payout = state.lastDeliveredPayout,
                streak = state.earnings?.onTimeStreak ?: 0,
                streakTarget = state.earnings?.streakTarget ?: 10,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        return
    }

    val status = delivery.status
    val batch = state.batch
    val focusedSlot = batch?.slot(order.id)
    val bagColorOk = batch == null || !batch.isBatched || focusedSlot?.bagColorVerified != false
    val preKitchenExit = status == OrderStatus.ASSIGNED || status == OrderStatus.AT_KITCHEN

    val kitchenPt = remember(order.branch.lat, order.branch.lng) {
        MapGeoMath.sanitizePoint(order.branch.lat, order.branch.lng)
    }
    val dropPt = remember(order.drop.lat, order.drop.lng, kitchenPt) {
        MapGeoMath.sanitizePoint(order.drop.lat, order.drop.lng, kitchenPt)
    }
    val navTarget = if (preKitchenExit) kitchenPt else dropPt
    val navLabel = if (preKitchenExit) order.branch.name else order.customer.name
    val effectiveRiderPt = state.riderLocation ?: if (state.demoMode) {
        GeoPoint(12.9355, 80.2338)
    } else {
        null
    }
    var activeLegRoute by remember(order.id, preKitchenExit) { mutableStateOf<RoadRoute?>(null) }
    var liveProgress by remember(order.id, preKitchenExit) { mutableStateOf<Pair<RouteProgress, RoadRoute>?>(null) }
    val sim = state.simulator
    val simLeg = SimulatorLegPlanner.legFor(status)
    val simOwnsLeg = sim.active && sim.orderId == order.id && sim.leg != null && sim.leg == simLeg
    val simRoute = remember(simOwnsLeg, sim.path, sim.roadSnapped, sim.routeDurationSeconds) {
        if (simOwnsLeg && sim.path.size >= 2) {
            RoadRoute(points = sim.path, durationSeconds = sim.routeDurationSeconds, isRoadSnapped = sim.roadSnapped)
        } else {
            null
        }
    }
    val simArrived = simOwnsLeg && sim.arrived
    val hudMetrics = remember(preKitchenExit, kitchenPt, dropPt, effectiveRiderPt, order.distanceKm, activeLegRoute, liveProgress, simArrived) {
        val live = liveProgress
        when {
            // The simulated ride parks ~15 m short of the pin: the leg is done.
            simArrived -> ActiveRouteHudCalculator.fromProgress(
                RouteProgress(dropPt, 0, emptyList(), emptyList(), 0.0, 0.0, 0.0, 0.0, 0.0),
                null,
            )
            live != null -> ActiveRouteHudCalculator.fromProgress(live.first, live.second)
            else -> ActiveRouteHudCalculator.compute(
                preKitchenExit = preKitchenExit,
                kitchenPt = kitchenPt,
                dropPt = dropPt,
                riderPt = effectiveRiderPt,
                orderDistanceKm = order.distanceKm,
                activeLegRoute = activeLegRoute,
            )
        }
    }
    val distKm = hudMetrics.distanceKm
    val etaMins = hudMetrics.etaMinutes

    val mapStops = remember(order, batch) {
        if (batch != null && batch.isBatched) {
            batch.slots.sortedBy { it.slot.dropSequence }.map { s ->
                TacticalStopMarker(
                    id = s.order.id,
                    label = s.slot.bagLabel,
                    area = s.order.drop.area,
                    lat = s.order.drop.lat,
                    lng = s.order.drop.lng,
                    bagColor = s.slot.bagColorTag,
                    isFocused = s.order.id == order.id,
                    isDelivered = s.isDelivered,
                )
            }
        } else {
            listOf(
                TacticalStopMarker(
                    id = order.id,
                    label = order.displayToken,
                    area = order.drop.area,
                    lat = order.drop.lat,
                    lng = order.drop.lng,
                    bagColor = order.bagColor,
                    isFocused = true,
                ),
            )
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(c.canvas)) {
        // The cockpit sheet covers the bottom 66%; the map runs SHEET_TUCK under its rounded top edge and every
        // floating map control sits MAP_CONTROL_GAP above that edge, whatever the screen height. On short screens
        // with tall top controls (status bar, 1.3x font, rain / glove mode, simulator bar) the sheet gives up just
        // enough height for Navigate / Recenter to stay clear of them.
        val density = LocalDensity.current
        var topControlsHeight by remember { mutableStateOf(0.dp) }
        var navigateHeight by remember { mutableStateOf(44.dp) }
        val roomForMap = maxHeight - topControlsHeight - MAP_TOP_CLEARANCE - navigateHeight - MAP_CONTROL_GAP
        val sheetHeight = roomForMap.coerceIn(maxHeight * MIN_SHEET_FRACTION, maxHeight * SHEET_FRACTION)
        val mapHeight = maxHeight - sheetHeight + SHEET_TUCK
        val controlsBottom = SHEET_TUCK + MAP_CONTROL_GAP
        // Live interactive street map
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(mapHeight)
                .align(Alignment.TopCenter),
        ) {
            SandosStreetMap(
                modifier = Modifier.fillMaxSize(),
                online = true,
                kitchenLat = kitchenPt.lat,
                kitchenLng = kitchenPt.lng,
                riderLat = effectiveRiderPt?.lat,
                riderLng = effectiveRiderPt?.lng,
                stops = mapStops,
                highlightKitchenToFirst = preKitchenExit,
                showRadarOnRider = false,
                interactive = true,
                recenterAlignment = Alignment.BottomStart,
                recenterPadding = PaddingValues(start = 14.dp, bottom = controlsBottom),
                onRecenter = { onAction(RiderAction.RefreshLocation) },
                onActiveRouteChanged = { activeLegRoute = it },
                liveTracking = true,
                simulatedRoute = simRoute,
                onLiveProgress = { progress, leg -> liveProgress = progress?.let { it to leg } },
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, c.canvas))),
            )

            // Floating top controls: the HUD row, then (when enabled) the simulator bar right under it, so the two
            // can never overlap at any font scale; both start below the status bar.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { topControlsHeight = with(density) { it.height.toDp() } }
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag(RiderTestTags.HUD_PILL)
                        .softShadow(4.dp, RiderPillShape)
                        .clip(RiderPillShape)
                        .background(c.card.copy(alpha = 0.94f))
                        .border(1.dp, c.hairline, RiderPillShape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        if (preKitchenExit) Icons.Rounded.Storefront else Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = c.ember,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "${Format.distance(distKm)} · ~$etaMins min",
                        style = SandosTheme.numeric.small,
                        color = c.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(10.dp))

                Box(
                    modifier = Modifier
                        .testTag(RiderTestTags.SOS_SHIELD)
                        .size(42.dp)
                        .softShadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(if (relayLive) c.amberSoft else c.card.copy(alpha = 0.94f))
                        .border(1.dp, if (relayLive) c.amber else c.hairline, CircleShape)
                        .clickable { safetyHubOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = tr(S.ACTIVE_SAFETY_HELP),
                        tint = if (relayLive) c.amber else c.ember,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Dev Route Simulator bar: right below the HUD row, clear of the SOS shield, Recenter and Navigate.
            if (state.devRouteSimulator && (simLeg != null || simOwnsLeg)) {
                DevSimulatorBar(
                    sim = sim,
                    ownsLeg = simOwnsLeg,
                    onPlayPause = { onAction(RiderAction.SimulatorPlayPause) },
                    onSpeed = { onAction(RiderAction.SimulatorCycleSpeed) },
                    onReset = { onAction(RiderAction.SimulatorReset) },
                    modifier = Modifier.testTag(RiderTestTags.SIM_BAR),
                )
            }
            }

            // Floating 1-Tap Navigate FAB
            Surface(
                onClick = { launchNavigation(navTarget, navLabel) },
                shape = RiderPillShape,
                color = c.ember,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = controlsBottom)
                    .onSizeChanged { navigateHeight = with(density) { it.height.toDp() } }
                    .testTag(RiderTestTags.NAVIGATE),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Navigation, contentDescription = null, tint = c.onEmber, modifier = Modifier.size(17.dp))
                    Text(
                        text = tr(S.NAVIGATE),
                        style = MaterialTheme.typography.labelLarge,
                        color = c.onEmber,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }

        // Bottom 66% Stage-Adaptive Cockpit Sheet
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .align(Alignment.BottomCenter)
                .testTag(RiderTestTags.SHEET),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = c.canvas,
            border = BorderStroke(1.dp, c.hairline),
            shadowElevation = if (c.isDark) 0.dp else 10.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Sleek Compact Stepper + Batch Switcher Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.card)
                        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag(RiderTestTags.SHEET_HANDLE)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RiderPillShape)
                            .background(c.hairline),
                    )
                    CompactStepperBar(activeIndex = stepIndex(status), orderNumber = order.orderNumber)
                    if (batch != null && batch.isBatched) {
                        CompactBatchSwitcherBar(
                            batch = batch,
                            onFocus = { onAction(RiderAction.FocusOrder(it)) },
                            onSwapNext = { targetId -> onAction(RiderAction.SetNextDrop(targetId)) },
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))

                // Stage-Adaptive Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (status) {
                        OrderStatus.ASSIGNED -> StageHeadingToKitchen(order = order)
                        OrderStatus.AT_KITCHEN -> StageAtCounterVerification(
                            order = order,
                            delivery = delivery,
                            waitPay = state.waitPay,
                            batch = batch,
                            bagColorVerified = bagColorOk,
                            actionBusy = state.actionBusy,
                            onAction = onAction,
                        )
                        OrderStatus.PICKED_UP -> StageEnRouteToCustomer(
                            order = order,
                            gateNotes = state.gateNotes,
                            navTarget = navTarget,
                            navLabel = navLabel,
                            onOpenGateNotes = { gateSheetOpen = true },
                            onQuickChat = { onAction(RiderAction.SendQuickChat(it)) },
                        )
                        OrderStatus.ARRIVED_AT_DROP -> StageAtDoorstep(
                            order = order,
                            showQr = showDoorstepQr,
                            onToggleQr = { showDoorstepQr = !showDoorstepQr },
                            onStartUnreachable = { onAction(RiderAction.StartUnreachable) },
                            actionBusy = state.actionBusy,
                        )
                        else -> Unit
                    }

                    state.deliveryError?.let { err ->
                        if (!state.showPinSheet) {
                            Text(
                                text = tr(err.toStringKey()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.crimson,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Sticky Bottom Stage Action Dock
                Box(
                    modifier = Modifier
                        .testTag(RiderTestTags.ACTION_DOCK)
                        .fillMaxWidth()
                        .background(c.card)
                        .border(BorderStroke(1.dp, c.hairline))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    when (status) {
                        OrderStatus.ASSIGNED -> SlideToConfirmBar(
                            label = tr(S.SLIDE_REACHED_COUNTER),
                            onConfirmed = { onAction(RiderAction.ReachedKitchen) },
                            enabled = !state.actionBusy,
                            resetKey = status to order.id,
                        )
                        OrderStatus.AT_KITCHEN -> SlideToConfirmBar(
                            label = tr(S.SLIDE_PICKED_UP),
                            onConfirmed = { onAction(RiderAction.ConfirmPickup) },
                            enabled = delivery.bagVerified && bagColorOk && !state.actionBusy,
                            resetKey = status to order.id,
                        )
                        OrderStatus.PICKED_UP -> SlideToConfirmBar(
                            label = tr(S.SLIDE_ARRIVED),
                            onConfirmed = { onAction(RiderAction.ConfirmArrived) },
                            enabled = !state.actionBusy,
                            resetKey = status to order.id,
                        )
                        OrderStatus.ARRIVED_AT_DROP -> EmberGradientButton(
                            text = tr(S.ACTIVE_ENTER_PIN_CTA),
                            enabled = !state.actionBusy,
                            onClick = { onAction(RiderAction.OpenPinSheet) },
                        )
                        else -> Unit
                    }
                }
            }
        }

        // Instant 2s Trip Celebration Overlay
        TripCelebrationOverlay(
            payout = state.lastDeliveredPayout,
            streak = state.earnings?.onTimeStreak ?: 0,
            streakTarget = state.earnings?.streakTarget ?: 10,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 60.dp, start = 20.dp, end = 20.dp),
        )
    }

    // ---- Sheets & Modals

    if (safetyHubOpen) {
        SafetyAndHelpHubSheet(
            managerName = state.rider?.managerName.orEmpty(),
            managerPhone = state.rider?.managerPhone.orEmpty(),
            sosSentAtMs = state.sosSentAtMs,
            onTriggerSos = { onAction(RiderAction.TriggerSos) },
            onOpenEscalation = {
                safetyHubOpen = false
                helpSheetOpen = true
            },
            onOpenRelay = {
                safetyHubOpen = false
                relaySheetOpen = true
            },
            onDismiss = { safetyHubOpen = false },
        )
    }

    if (state.showPinSheet) {
        PinDeliverySheet(
            order = order,
            delivery = delivery,
            error = state.deliveryError,
            serverError = state.pinSubmitError,
            errorSeq = state.pinErrorSeq,
            actionBusy = state.actionBusy,
            doorstepUpi = state.doorstepUpi,
            onAction = onAction,
            onDismiss = { onAction(RiderAction.DismissPinSheet) },
        )
    }

    state.unreachable?.takeIf { it.orderId == order.id }?.let { protocol ->
        UnreachableProtocolSheet(
            state = protocol,
            nowMs = state.nowMs,
            customerPhone = order.customer.phone,
            onAction = onAction,
            onDismiss = { onAction(RiderAction.CancelUnreachable) },
        )
    }

    if (gateSheetOpen) {
        GateNotesSheet(
            buildingName = state.gateNotes.firstOrNull()?.buildingName ?: order.drop.line1,
            notes = state.gateNotes,
            onSave = { tags, note ->
                onAction(RiderAction.SaveGateNote(tags, note))
                gateSheetOpen = false
            },
            onDismiss = { gateSheetOpen = false },
        )
    }

    if (helpSheetOpen) {
        ManagerEscalationSheet(
            managerName = state.rider?.managerName.orEmpty(),
            managerPhone = state.rider?.managerPhone.orEmpty(),
            orderNumber = order.orderNumber,
            status = state.escalation,
            onSend = { onAction(RiderAction.SendEscalation(it)) },
            onDismiss = { helpSheetOpen = false },
        )
    }

    if (relaySheetOpen) {
        BreakdownRelaySheet(
            relay = state.relay,
            hasActiveOrder = true,
            sosSentAtMs = state.sosSentAtMs,
            managerPhone = state.rider?.managerPhone.orEmpty(),
            onAction = onAction,
            onDismiss = { relaySheetOpen = false },
        )
    }
}

// ---------------------------------------------------------------- Stepper & Batch Switcher

@Composable
private fun CompactStepperBar(activeIndex: Int, orderNumber: String) {
    val c = SandosTheme.colors
    val steps = listOf(S.STEP_PICKUP, S.STEP_EN_ROUTE, S.STEP_AT_DOOR, S.STEP_DONE)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OrderTokenText(
            orderNumber = orderNumber,
            style = SandosTheme.numeric.micro,
            color = c.ember,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(c.emberSoft)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            steps.forEachIndexed { idx, key ->
                val done = idx < activeIndex
                val current = idx == activeIndex
                val fg = when {
                    done -> c.emerald
                    current -> c.ember
                    else -> c.textMuted
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (done || current) fg else c.cardSunken),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(10.dp))
                        } else if (current) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
                        }
                    }
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = tr(key),
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                        fontWeight = if (current) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactBatchSwitcherBar(
    batch: BatchState,
    onFocus: (String) -> Unit,
    onSwapNext: (String) -> Unit,
) {
    val c = SandosTheme.colors
    val slots = batch.slots.sortedBy { it.slot.dropSequence }
    val otherOpen = slots.firstOrNull { it.order.id != batch.focusedOrderId && !it.isClosed }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            slots.forEach { slot ->
                val focused = slot.order.id == batch.focusedOrderId
                val bagColor = if (slot.slot.bagColorTag == BagColorTag.ORANGE) c.bagOrange else c.bagTeal
                val bagSoft = if (slot.slot.bagColorTag == BagColorTag.ORANGE) c.bagOrangeSoft else c.bagTealSoft
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (focused) bagSoft else c.cardSunken)
                        .border(if (focused) 1.5.dp else 1.dp, if (focused) bagColor else c.hairline, RoundedCornerShape(12.dp))
                        .clickable(enabled = !slot.isDelivered) { onFocus(slot.order.id) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (slot.isDelivered) c.emerald else bagColor))
                    Text(
                        text = "${tr(S.BATCH_STOP, slot.slot.dropSequence)} · ${slot.slot.bagLabel}",
                        style = SandosTheme.numeric.micro,
                        color = if (focused) c.textPrimary else c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (otherOpen != null && batch.slots.none { it.delivery.status == OrderStatus.ARRIVED_AT_DROP }) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.cardElevated)
                    .border(1.dp, c.hairline, RoundedCornerShape(12.dp))
                    .clickable { onSwapNext(otherOpen.order.id) }
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = tr(S.ACTIVE_SWAP_STOP), tint = c.ember, modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- Stage 1A: Heading to Kitchen

@Composable
private fun StageHeadingToKitchen(order: RiderOrder) {
    val c = SandosTheme.colors
    Text(tr(S.ACTIVE_HEADING_KITCHEN), style = MaterialTheme.typography.titleMedium, color = c.textSecondary)
    SandosSurfaceCard(color = c.card, padding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(order.branch.name, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                Text(order.branch.area, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            }
            KdsStatusPill(order)
        }
        OrderKindBadge(order)
        OrderNoteLine(order)
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${tr(S.ORDER_ITEMS, order.itemCount)} · ${order.customer.name}",
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            IntelligencePill(
                text = Format.rupees(order.payout),
                tint = c.emerald,
                background = c.emeraldSoft,
            )
        }
    }
}

// ---------------------------------------------------------------- Stage 1B: At Counter (Verify Bag)

@Composable
private fun StageAtCounterVerification(
    order: RiderOrder,
    delivery: DeliveryContext,
    waitPay: WaitPayStatus?,
    batch: BatchState?,
    bagColorVerified: Boolean,
    actionBusy: Boolean,
    onAction: (RiderAction) -> Unit,
) {
    val c = SandosTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            tr(S.ACTIVE_AT_COUNTER),
            style = MaterialTheme.typography.titleMedium,
            color = c.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        KdsStatusPill(order)
    }
    OrderKindBadge(order)

    if (waitPay != null && !waitPay.stopped) {
        val active = waitPay.amount > 0
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (active) c.emeraldSoft else c.amberSoft)
                .border(1.dp, (if (active) c.emerald else c.amber).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.HourglassTop, null, tint = if (active) c.emerald else c.amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = WaitPayCalculator.tickerText(waitPay, LocalLang.current),
                style = SandosTheme.numeric.small,
                color = if (active) c.emerald else c.amber,
            )
        }
    }

    BagChecklistCard(
        items = order.items,
        checkedIds = delivery.checkedItemIds,
        noCutlery = order.noCutlery,
        onToggle = { onAction(RiderAction.ToggleBagItem(it)) },
    )

    if (order.items.any { ItemFlag.VEG in it.flags } && order.items.any { ItemFlag.VEG !in it.flags }) {
        IntelligencePill(
            text = bi("SEPARATE VEG BAG", "தனி சைவ பை"),
            tint = c.emerald,
            background = c.emeraldSoft,
            borderColor = c.emerald.copy(alpha = 0.4f),
            numeric = false,
        )
    }

    EmberGradientButton(
        text = if (delivery.bagVerified) "${tr(S.BAG_CONFIRM)} ✓" else tr(S.BAG_CONFIRM),
        enabled = delivery.allItemsChecked && !delivery.bagVerified && !actionBusy,
        overrideColor = if (delivery.bagVerified) c.emerald else c.emerald,
        icon = if (delivery.bagVerified) Icons.Rounded.Check else null,
        height = 52.dp,
        onClick = {
            RiderHaptics.trigger(RiderHapticEvent.BAG_VERIFIED)
            onAction(RiderAction.ConfirmBag)
        },
    )

    if (batch != null && batch.isBatched) {
        val slot = batch.slot(order.id)
        val chosen = if (bagColorVerified) slot?.slot?.bagColorTag else null
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = if (bagColorVerified) tr(S.BAG_COLOR_OK) else tr(S.BAG_COLOR_CONFIRM),
                style = MaterialTheme.typography.labelLarge,
                color = if (bagColorVerified) c.emerald else c.amber,
            )
            SlidingSegmentedPill(
                options = listOf(
                    BagColorTag.ORANGE to tr(S.BAG_ORANGE),
                    BagColorTag.TEAL to tr(S.BAG_TEAL),
                ),
                selected = chosen ?: BagColorTag.ORANGE,
                onSelect = { onAction(RiderAction.VerifyBagColor(order.id, it)) },
                accentSelected = bagColorVerified,
            )
        }
    }
}

// ---------------------------------------------------------------- Stage 2: En Route to Customer

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageEnRouteToCustomer(
    order: RiderOrder,
    gateNotes: List<com.sandos.rider.data.api.GateNote>,
    navTarget: GeoPoint,
    navLabel: String,
    onOpenGateNotes: () -> Unit,
    onQuickChat: (com.sandos.rider.i18n.QuickChat) -> Unit,
) {
    val c = SandosTheme.colors
    Text(tr(S.ACTIVE_EN_ROUTE), style = MaterialTheme.typography.titleMedium, color = c.textSecondary)

    SandosSurfaceCard(color = c.card, padding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = order.customer.name,
                style = MaterialTheme.typography.titleLarge,
                color = c.textPrimary,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f),
            )
            val codDue = order.effectiveCodAmount
            val isCodDue = order.hasCodDue
            IntelligencePill(
                text = if (isCodDue) "COD ${Format.rupees(codDue)}" else tr(S.PREPAID),
                tint = if (isCodDue) c.amber else c.emerald,
                background = if (isCodDue) c.amberSoft else c.emeraldSoft,
            )
        }
        val d = order.drop
        if (d.apartment.isNotBlank()) {
            Text(d.apartment, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
        }
        if (d.landmark.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, null, tint = c.ember, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(d.landmark, style = MaterialTheme.typography.bodyMedium, color = c.ember, fontWeight = FontWeight.SemiBold)
            }
        }
        Text("${d.line1} · ${d.area}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)

        if (order.presets.isNotEmpty() || order.noCutlery) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                order.presets.forEach { p ->
                    IntelligencePill(tr(presetKey(p)), c.ember, c.emberSoft, numeric = false)
                }
                if (order.noCutlery) {
                    IntelligencePill(tr(S.NO_CUTLERY), c.textSecondary, c.cardElevated, borderColor = c.hairline, numeric = false)
                }
            }
        }
    }

    GateNoteCard(notes = gateNotes, onOpen = onOpenGateNotes)

    RiderQuickCommBar(
        navTarget = navTarget,
        navLabel = navLabel,
        customerPhone = order.customer.phone,
        onQuickChat = onQuickChat,
    )
}

// ---------------------------------------------------------------- Stage 3: At Doorstep

@Composable
private fun StageAtDoorstep(
    order: RiderOrder,
    showQr: Boolean,
    onToggleQr: () -> Unit,
    onStartUnreachable: () -> Unit,
    actionBusy: Boolean,
) {
    val c = SandosTheme.colors
    Text(tr(S.ACTIVE_AT_DOOR), style = MaterialTheme.typography.titleMedium, color = c.textSecondary)

    val codDue = order.effectiveCodAmount
    if (order.hasCodDue) {
        SandosSurfaceCard(
            color = c.amberSoft,
            borderColor = c.amber.copy(alpha = 0.6f),
            padding = 16.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tr(S.ACTIVE_COLLECT_CASH, Format.rupees(codDue)), style = SandosTheme.numeric.large, color = c.amber)
                    Text(order.customer.name, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                }
                Surface(
                    onClick = onToggleQr,
                    shape = RiderPillShape,
                    color = c.card,
                    border = BorderStroke(1.dp, c.amber.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = c.amber, modifier = Modifier.size(18.dp))
                        Text(tr(S.ACTIVE_SHOW_UPI), style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                    }
                }
            }
            AnimatedVisibility(visible = showQr) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val vpa = order.branch.upiVpa.ifBlank { PlatformConfig.sandosUpiVpa }
                    QrCodeImage(
                        content = UpiPayment.buildUri(vpa, PlatformConfig.sandosUpiName, codDue, order.orderNumber),
                        size = 180.dp,
                    )
                    Text(
                        tr(S.PAY_SCAN_TO_PAY, Format.rupees(codDue)),
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textPrimary,
                    )
                }
            }
            ChangeHelperBar(orderAmount = codDue)
        }
    } else {
        SandosSurfaceCard(
            color = c.emeraldSoft,
            borderColor = c.emerald.copy(alpha = 0.55f),
            padding = 16.dp,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.CheckCircle, null, tint = c.emerald, modifier = Modifier.size(26.dp))
                Column {
                    Text(tr(S.PREPAID), style = MaterialTheme.typography.titleMedium, color = c.emerald, fontWeight = FontWeight.ExtraBold)
                    Text(order.customer.name, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                }
            }
        }
    }

    OutlinedButton(
        onClick = onStartUnreachable,
        enabled = !actionBusy,
        modifier = Modifier.fillMaxWidth().height(50.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, c.amber.copy(alpha = 0.65f)),
    ) {
        Icon(Icons.Rounded.PersonOff, null, tint = c.amber, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(tr(S.UNREACHABLE_START), color = c.textPrimary, style = MaterialTheme.typography.labelLarge)
    }
}

// ---------------------------------------------------------------- Helpers & Overlays

@Composable
private fun KdsStatusPill(order: RiderOrder) {
    val c = SandosTheme.colors
    val ready = order.kitchenStatus == KitchenStatus.READY
    val color = if (ready) c.emerald else c.amber
    val bg = if (ready) c.emeraldSoft else c.amberSoft
    val label = when {
        ready -> tr(S.KDS_READY)
        !order.kitchenStage.isNullOrBlank() && order.kitchenEtaSec != null ->
            "${order.kitchenStage} · ${Format.minutesCeil(order.kitchenEtaSec)}m"
        order.kitchenEtaSec != null -> tr(S.KDS_READY_IN, Format.minutesCeil(order.kitchenEtaSec))
        else -> tr(S.KDS_PREPARING)
    }
    val transition = rememberInfiniteTransition(label = "kdsPulse")
    val alpha by transition.animateFloat(0.6f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "kdsAlpha")
    Row(
        modifier = Modifier
            .alpha(if (ready) alpha else 1f)
            .clip(RiderPillShape)
            .background(bg)
            .border(1.dp, color.copy(alpha = 0.4f), RiderPillShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(Icons.Rounded.Restaurant, null, tint = color, modifier = Modifier.size(14.dp))
        Text(label, style = SandosTheme.numeric.micro, color = color)
    }
}

@Composable
private fun TripCelebrationOverlay(
    payout: Int?,
    streak: Int,
    streakTarget: Int,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    AnimatedVisibility(
        visible = payout != null,
        enter = scaleIn(tween(220)) + fadeIn(tween(220)),
        exit = scaleOut(tween(180)) + fadeOut(tween(180)),
        modifier = modifier,
    ) {
        if (payout != null) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = c.cardElevated,
                border = BorderStroke(1.5.dp, c.emerald),
                shadowElevation = 10.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(c.emeraldSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = c.emerald, modifier = Modifier.size(24.dp))
                    }
                    Column {
                        Text(tr(S.ACTIVE_CELEBRATE_TITLE), style = MaterialTheme.typography.titleSmall, color = c.textPrimary, fontWeight = FontWeight.ExtraBold)
                        Text(
                            tr(S.ACTIVE_CELEBRATE_SUB, Format.rupees(payout), streak, streakTarget),
                            style = SandosTheme.numeric.small,
                            color = c.emerald,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SafetyAndHelpHubSheet(
    managerName: String,
    managerPhone: String,
    sosSentAtMs: Long?,
    onTriggerSos: () -> Unit,
    onOpenEscalation: () -> Unit,
    onOpenRelay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = SandosTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.canvas,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr(S.ACTIVE_SAFETY_HELP), style = MaterialTheme.typography.titleLarge, color = c.textPrimary)

            SafetyHubRow(
                icon = Icons.Rounded.HeadsetMic,
                title = tr(S.ESCALATE_TITLE),
                subtitle = tr(S.ESCALATE_SEND),
                tint = c.ember,
                onClick = onOpenEscalation,
            )
            SafetyHubRow(
                icon = Icons.Rounded.Build,
                title = tr(S.RELAY_TITLE),
                subtitle = tr(S.RELAY_REQUEST),
                tint = c.amber,
                onClick = onOpenRelay,
            )
            if (managerPhone.isNotBlank()) {
                SafetyHubRow(
                    icon = Icons.Rounded.Call,
                    title = tr(S.ESCALATE_CALL_LEAD),
                    subtitle = managerName.ifBlank { managerPhone },
                    tint = c.emerald,
                    onClick = {
                        PlatformActions.dialPhone(managerPhone)
                    },
                )
            }
            SafetyHubRow(
                icon = Icons.Rounded.MyLocation,
                title = tr(S.SOS_TITLE),
                subtitle = if (sosSentAtMs != null) tr(S.SOS_SENT) else tr(S.SOS_SHARE),
                tint = c.crimson,
                onClick = onTriggerSos,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SafetyHubRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val c = SandosTheme.colors
    SandosSurfaceCard(color = c.card, padding = 14.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 2)
            }
        }
    }
}

// ---------------------------------------------------------------- preview

@Preview
@Composable
private fun ActiveDeliveryStage1BPreview() {
    val now = 1_765_500_000_000L
    val offer = com.sandos.rider.data.api.DemoFixturesV11.corridorBatchOffer(now)
    val order = offer.order.copy(status = OrderStatus.AT_KITCHEN, arrivedAtKitchenAt = now - 8 * 60_000L - 15_000L)
    val batch = BatchOrderCoordinator.fromOffer(offer, listOf(order, offer.batch[1].order))
    val delivery = DeliveryContext(
        orderId = order.id,
        status = OrderStatus.AT_KITCHEN,
        paymentMode = order.paymentMode,
        codAmount = order.codAmount,
        contactlessAllowed = true,
        pinSha256 = null,
        itemIds = order.items.map { it.id },
        checkedItemIds = setOf(order.items.first().id),
    )
    SandosRiderTheme(darkTheme = true) {
        CompositionLocalProvider(LocalLang provides Lang.EN) {
            ActiveDeliveryScreen(
                state = RiderUiState(
                    activeOrder = order,
                    delivery = delivery,
                    batch = batch,
                    waitPay = WaitPayCalculator.compute(order.arrivedAtKitchenAt, null, now),
                ),
                onAction = {},
            )
        }
    }
}

/**
 * Compact floating controls of the Dev Route Simulator (Profile -> Developer -> Dev Route Simulator):
 * ▶ Simulate / ⏸ Pause, the 1x · 3x · 6x speed chip and ↺ Reset.
 */
@Composable
private fun DevSimulatorBar(
    sim: SimulatorUiState,
    ownsLeg: Boolean,
    onPlayPause: () -> Unit,
    onSpeed: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = SandosTheme.colors
    val playing = ownsLeg && sim.playing
    Row(
        modifier = modifier
            .softShadow(4.dp, RiderPillShape)
            .clip(RiderPillShape)
            .background(c.card.copy(alpha = 0.95f))
            .border(1.dp, c.amber.copy(alpha = 0.6f), RiderPillShape)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // The badge gives way first: the three controls always keep their full labels.
        Text(
            text = tr(S.SIM_BADGE),
            style = MaterialTheme.typography.labelSmall,
            color = c.amber,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(start = 4.dp, end = 2.dp),
        )
        SimChip(
            text = when {
                ownsLeg && sim.loading -> tr(S.SIM_ROUTING)
                ownsLeg && sim.arrived -> tr(S.SIM_ARRIVED)
                playing -> tr(S.SIM_PAUSE)
                else -> tr(S.SIM_PLAY)
            },
            filled = !playing,
            onClick = onPlayPause,
        )
        SimChip(text = sim.speed.label, filled = false, onClick = onSpeed)
        // Reset is an icon chip ("↺"): language-independent and narrow, with the full label for screen readers.
        val resetLabel = tr(S.SIM_RESET)
        Box(
            modifier = Modifier
                .clip(RiderPillShape)
                .background(c.cardSunken)
                .clickable(onClickLabel = resetLabel, onClick = onReset)
                .semantics { contentDescription = resetLabel }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SimChip(text: String, filled: Boolean, onClick: () -> Unit) {
    val c = SandosTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = if (filled) c.onEmber else c.textPrimary,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RiderPillShape)
            .background(if (filled) c.ember else c.cardSunken)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
