package com.sandos.rider.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.CodLedgerEntry
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DeliveryPreset
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.DutyStatus
import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.ItemFlag
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.data.api.RiderProfile
import com.sandos.rider.data.api.TripRecord
import com.sandos.rider.domain.CodVaultCalculator
import com.sandos.rider.domain.DeliveryStateMachine
import com.sandos.rider.data.api.ShiftControlsState
import com.sandos.rider.domain.SimLegKind
import com.sandos.rider.i18n.Lang
import com.sandos.rider.location.SimulatorUiState
import kotlin.math.max
import kotlin.math.min

/** One screen configuration of the automated layout audit. */
data class Viewport(val name: String, val widthDp: Int, val heightDp: Int, val fontScale: Float, val lang: Lang) {
    override fun toString(): String = name
}

/** The audit matrix: compact 360x640 at 1.0 / 1.3 and a standard 412x915 phone, in English and Tamil. */
val AUDIT_VIEWPORTS: List<Viewport> = listOf(
    Viewport("compact-360x640-1.0-EN", 360, 640, 1.0f, Lang.EN),
    Viewport("compact-360x640-1.3-EN", 360, 640, 1.3f, Lang.EN),
    Viewport("compact-360x640-1.0-TA", 360, 640, 1.0f, Lang.TA),
    Viewport("compact-360x640-1.3-TA", 360, 640, 1.3f, Lang.TA),
    Viewport("standard-412x915-1.0-EN", 412, 915, 1.0f, Lang.EN),
    Viewport("standard-412x915-1.0-TA", 412, 915, 1.0f, Lang.TA),
    Viewport("standard-412x915-1.3-TA", 412, 915, 1.3f, Lang.TA),
)

/**
 * Renders [content] in a [viewport]-sized box at its font scale. Inspection mode keeps the map off the network
 * (no tiles, no routing) while every floating control is still laid out exactly as on a phone.
 */
@Composable
fun AuditViewport(viewport: Viewport, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, viewport.fontScale),
        LocalInspectionMode provides true,
    ) {
        Box(Modifier.size(viewport.widthDp.dp, viewport.heightDp.dp)) { content() }
    }
}

/** A status bar this tall must fit between stacked controls that only one of them is pushed down by. */
const val STATUS_BAR_ALLOWANCE_DP = 24f

/** Bounds in dp (root coordinates), clipped by scrolling parents. */
fun SemanticsNodeInteraction.dpRect(density: Float): Rect = fetchSemanticsNode().dpRect(density)

fun SemanticsNode.dpRect(density: Float): Rect {
    val r = boundsInRoot
    return Rect(r.left / density, r.top / density, r.right / density, r.bottom / density)
}

fun Rect.overlapArea(other: Rect): Float {
    val w = min(right, other.right) - max(left, other.left)
    val h = min(bottom, other.bottom) - max(top, other.top)
    return if (w > 0f && h > 0f) w * h else 0f
}

/** True when the two rects share more than a hairline (0.5 dp anti-aliasing slack). */
fun Rect.overlaps(other: Rect, slack: Float = 0.5f): Boolean =
    min(right, other.right) - max(left, other.left) > slack && min(bottom, other.bottom) - max(top, other.top) > slack

fun Rect.fmt(): String = "[%.1f,%.1f - %.1f,%.1f]".format(left, top, right, bottom)

fun SemanticsNode.textLayout(): TextLayoutResult? {
    val results = mutableListOf<TextLayoutResult>()
    config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
    return results.firstOrNull()
}

/**
 * True when laid-out text shows in full on one line: no wrap, no ellipsis, and its box is as wide as the text.
 * (Compose's didOverflowWidth is unreliable for softWrap = false text, so the intrinsic width is compared directly.)
 */
fun TextLayoutResult.fitsOnOneLine(): Boolean =
    lineCount == 1 && !isLineEllipsized(0) && multiParagraph.maxIntrinsicWidth <= size.width + 1f

/**
 * True when no clipping parent cuts the node's box horizontally. A node scrolled fully out of its viewport (empty
 * clipped bounds) is not cut: it is simply not on screen right now.
 */
fun SemanticsNode.notClippedHorizontally(): Boolean =
    boundsInRoot.isEmpty || boundsInRoot.width >= size.width - 1f

fun SemanticsNode.ownLabel(): String? =
    config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
        ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
        ?: config.getOrNull(SemanticsProperties.TestTag)

fun SemanticsNode.label(): String {
    ownLabel()?.let { return it }
    val parts = mutableListOf<String>()
    fun walk(n: SemanticsNode) {
        n.children.forEach { c -> c.ownLabel()?.let { parts += it } ?: walk(c) }
    }
    walk(this)
    return if (parts.isEmpty()) "#$id" else parts.joinToString(" | ").take(60)
}

// ---------------------------------------------------------------- fixtures

object AuditFixtures {
    const val NOW = 1_765_700_000_000L

    /**
     * Booked slots relative to the device clock the kind badge formats against: tomorrow 12:30 PM ("Tomorrow" /
     * "நாளை", the widest Tamil form) and three days out ("18 Dec 12:30 PM" / "18/12 12:30 PM").
     */
    private fun slotInDays(days: Long): Long = java.time.LocalDate.now().plusDays(days).atTime(12, 30)
        .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val SLOT_TOMORROW: Long = slotInDays(1)
    val SLOT_LATER: Long = slotInDays(3)

    val branch = Branch("7", "Sandos Thoraipakkam OMR Signature Kitchen", "Thoraipakkam", 12.9416, 80.2366, "9000000000", "sandos@upi")

    val rider = RiderProfile(
        id = "r1", name = "Karthikeyan Subramanian", phone = "9000000002", branch = branch,
        managerName = "Priya Lakshmi", managerPhone = "9000000003",
    )

    /** A pre-order with long names: the worst case for the token chip and the stage cards. */
    fun order(
        status: OrderStatus,
        id: String = "41",
        token: String = "P-0042",
        cod: Boolean = true,
        orderType: String? = "SCHEDULED",
        /** Backend bcaf553 sends the slot and kitchen queue with an explicit order type; an older server sends neither. */
        scheduledFor: Long? = if (orderType != null) SLOT_TOMORROW else null,
        kitchenQueue: String? = if (orderType != null) "ACTIVE" else null,
    ) = RiderOrder(
        id = id,
        orderNumber = token,
        status = status,
        kitchenStatus = if (status == OrderStatus.ASSIGNED) KitchenStatus.PREPARING else KitchenStatus.READY,
        kitchenStage = "Grilling",
        kitchenEtaSec = 240,
        branch = branch,
        customer = Customer("Venkatalakshmi Ramasubramanian", "9000000001"),
        drop = DropAddress(
            line1 = "No. 14, 3rd Cross Street, Kumaran Nagar Extension",
            apartment = "Block C, Flat 12B, Prestige Lakeside Habitat",
            landmark = "Opposite Sri Varasidhi Vinayagar Temple",
            area = "Perungudi",
            lat = 12.9606, lng = 80.2420,
        ),
        items = listOf(
            OrderItem("i1", "Chettinad Chicken Biryani Family Pack", 3, setOf(ItemFlag.HOT_FOOD)),
            OrderItem("i2", "Paneer Butter Masala", 2, setOf(ItemFlag.VEG), note = "Less spicy"),
            OrderItem("i3", "Rose Milk", 4, setOf(ItemFlag.FRAGILE_DRINK)),
        ),
        paymentMode = if (cod) PaymentMode.COD else PaymentMode.PREPAID,
        codAmount = if (cod) 1_245 else 0,
        orderTotal = 1_245,
        distanceKm = 6.8,
        payout = 96,
        presets = listOf(DeliveryPreset.CALL_ON_ARRIVAL, DeliveryPreset.LEAVE_WITH_SECURITY),
        noCutlery = true,
        placedAt = NOW - 26 * 3_600_000L,
        promisedBy = NOW + 45 * 60_000L,
        pickedUpAt = if (status == OrderStatus.PICKED_UP || status == OrderStatus.ARRIVED_AT_DROP) NOW - 600_000L else null,
        arrivedAtKitchenAt = if (status != OrderStatus.ASSIGNED) NOW - 9 * 60_000L else null,
        bagColor = BagColorTag.ORANGE,
        buildingKey = "bk-1",
        orderTypeSnake = orderType,
        scheduledFor = scheduledFor,
        kitchenQueueRaw = kitchenQueue,
        deliveryInstructions = "Scheduled lunch slot · ring the security desk first",
    )

    fun activeState(
        status: OrderStatus,
        lang: Lang,
        simulator: Boolean = false,
        rainGlove: Boolean = false,
        cod: Boolean = true,
    ): RiderUiState {
        val order = order(status, cod = cod)
        val ctx = DeliveryStateMachine.start(order).let {
            if (status == OrderStatus.ARRIVED_AT_DROP && cod) it.copy(collectedMode = PaymentCollectedMode.COD_CASH) else it
        }
        val leg = when (status) {
            OrderStatus.PICKED_UP -> SimLegKind.TO_DROP
            OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN -> SimLegKind.TO_KITCHEN
            else -> null
        }
        return RiderUiState(
            settingsLoaded = true,
            isLoggedIn = true,
            lang = lang,
            rider = rider,
            duty = DutyStatus.ONLINE,
            onlineSinceMs = NOW - 3_600_000L,
            activeOrder = order,
            delivery = ctx,
            nowMs = NOW,
            earnings = earnings(),
            cashShift = cashShift(),
            vault = CodVaultCalculator.summarize(cashShift().ledger, 2_000),
            shift = ShiftControlsState(rainGloveModeEnabled = rainGlove),
            devRouteSimulator = simulator,
            simulator = if (simulator && leg != null) {
                SimulatorUiState(active = true, playing = true, leg = leg, orderId = order.id)
            } else SimulatorUiState(),
            riderLocation = com.sandos.rider.data.api.GeoPoint(12.9500, 80.2390),
        )
    }

    fun homeState(lang: Lang, online: Boolean = true): RiderUiState = RiderUiState(
        settingsLoaded = true,
        isLoggedIn = true,
        lang = lang,
        rider = rider,
        duty = if (online) DutyStatus.ONLINE else DutyStatus.OFFLINE,
        onlineSinceMs = if (online) NOW - 3_600_000L else null,
        nowMs = NOW,
        available = if (online) {
            listOf(
                // bcaf553: an explicit scheduled order a few days out, still waiting for its prep time.
                DispatchOffer(
                    "off-1",
                    order(OrderStatus.ASSIGNED, id = "51", token = "P-0019", scheduledFor = SLOT_LATER, kitchenQueue = "UPCOMING"),
                    30, 1.2,
                ),
                DispatchOffer("off-2", order(OrderStatus.ASSIGNED, id = "52", token = "S-0104", cod = false, orderType = null)
                    .copy(promisedBy = NOW + 30 * 60_000L, placedAt = NOW), 30, 0.8),
                // An older server: no order_type, recognised by its #P- token.
                DispatchOffer("off-3", order(OrderStatus.ASSIGNED, id = "53", token = "P-0020", orderType = null), 30, 1.6),
            )
        } else emptyList(),
        earnings = earnings(),
        cashShift = cashShift(),
        vault = CodVaultCalculator.summarize(cashShift().ledger, 2_000),
    )

    fun earnings() = Earnings(
        todayTrips = 7, todayEarnings = 742, onTimeStreak = 6, streakTarget = 10, streakBonus = 150,
        trips = listOf(
            TripRecord("41", "P-0042", "Perungudi", NOW - 600_000L, 96, 6.8, true, PaymentCollectedMode.COD_CASH),
            TripRecord("40", "S-0098", "Sholinganallur", NOW - 7_200_000L, 74, 4.1, true, PaymentCollectedMode.PREPAID),
        ),
        kmRiddenToday = 38.4,
    )

    fun cashShift() = CashShift(
        shiftId = "shift-1-2026-12-14",
        startedAt = NOW - 5 * 3_600_000L,
        cashInHand = 1_660,
        upiCollected = 415,
        prepaidCount = 3,
        ledger = listOf(
            CodLedgerEntry("41", "P-0042", "Venkatalakshmi Ramasubramanian", 1_245, PaymentCollectedMode.COD_CASH, NOW - 600_000L),
            CodLedgerEntry("39", "S-0091", "Arun", 415, PaymentCollectedMode.COD_UPI, NOW - 9_000_000L),
            CodLedgerEntry("38", "S-0088", "Meena", 415, PaymentCollectedMode.COD_CASH, NOW - 12_000_000L),
        ),
        settlementCode = "TPK-4F7Q",
        cashierName = "Suresh",
    )
}
