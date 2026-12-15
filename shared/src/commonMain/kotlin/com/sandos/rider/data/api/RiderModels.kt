package com.sandos.rider.data.api

import com.sandos.rider.domain.OrderKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Wire + domain models for the sandos-backend v4.x rider API.
 * JSON is snake_case. Money is whole rupees (Int). Timestamps are epoch milliseconds (Long).
 */

// ---------------------------------------------------------------- enums

@Serializable
enum class OrderStatus { ASSIGNED, AT_KITCHEN, PICKED_UP, ARRIVED_AT_DROP, DELIVERED, CANCELLED }

/** Live Sandos KDS state of the order in the kitchen. */
@Serializable
enum class KitchenStatus { QUEUED, PREPARING, PACKING, READY }

@Serializable
enum class PaymentMode { COD, PREPAID }

@Serializable
enum class PaymentCollectedMode { COD_CASH, COD_UPI, PREPAID }

@Serializable
enum class DutyStatus { ONLINE, OFFLINE }

@Serializable
enum class ItemFlag { FREE_OFFER, FRAGILE_DRINK, HOT_FOOD, VEG }

@Serializable
enum class DeliveryPreset { LEAVE_AT_GATE, DONT_RING_BELL, CALL_ON_ARRIVAL, LEAVE_WITH_SECURITY, CONTACTLESS }

@Serializable
enum class RejectReason { TOO_FAR, VEHICLE_ISSUE, ON_BREAK, LOW_PAYOUT, OTHER }

@Serializable
enum class ShiftStatus { OPEN, SETTLEMENT_PENDING, SETTLED }

// ---------------------------------------------------------------- auth

@Serializable
data class OtpRequest(val phone: String)

/** [devOtp] is the code itself, sent only by a server in development mode (no SMS gateway there). */
@Serializable
data class OtpRequestResponse(val devOtp: String? = null)

@Serializable
data class OtpVerifyRequest(val phone: String, val otp: String)

@Serializable
data class StaffLoginRequest(@SerialName("staff_code") val staffCode: String, val pin: String)

@Serializable
data class RefreshRequest(@SerialName("refresh_token") val refreshToken: String)

@Serializable
data class AuthTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresInSec: Long = 3600,
)

@Serializable
data class LoginResponse(val tokens: AuthTokens, val rider: RiderProfile)

@Serializable
data class Branch(
    val id: String,
    val name: String,
    val area: String,
    val lat: Double,
    val lng: Double,
    val phone: String = "",
    @SerialName("upi_vpa") val upiVpa: String = "",
)

@Serializable
data class RiderProfile(
    val id: String,
    val name: String,
    val phone: String,
    @SerialName("vehicle_type") val vehicleType: String = "Bike",
    @SerialName("vehicle_number") val vehicleNumber: String = "",
    val branch: Branch,
    val rating: Double = 0.0,
    @SerialName("joined_on") val joinedOn: String = "",
    @SerialName("manager_name") val managerName: String = "",
    @SerialName("manager_phone") val managerPhone: String = "",
)

// ---------------------------------------------------------------- duty & dispatch

@Serializable
data class DutyRequest(val online: Boolean, @SerialName("branch_id") val branchId: String)

@Serializable
data class DutyState(
    val status: DutyStatus,
    @SerialName("branch_id") val branchId: String,
    @SerialName("since") val sinceEpochMs: Long = 0,
)

@Serializable
data class GeoPoint(val lat: Double, val lng: Double)

@Serializable
data class OrderItem(
    val id: String,
    val name: String,
    val qty: Int = 1,
    val flags: Set<ItemFlag> = emptySet(),
    val note: String? = null,
)

@Serializable
data class Customer(
    val name: String,
    /** Number to put in ACTION_DIAL (masked/proxied by backend). */
    val phone: String,
)

@Serializable
data class DropAddress(
    val line1: String,
    val apartment: String = "",
    val landmark: String = "",
    val area: String,
    val lat: Double,
    val lng: Double,
)

@Serializable
data class RiderOrder(
    val id: String,
    @SerialName("order_number") val orderNumber: String,
    val status: OrderStatus = OrderStatus.ASSIGNED,
    @SerialName("kitchen_status") val kitchenStatus: KitchenStatus = KitchenStatus.QUEUED,
    /** Human KDS stage from the kitchen display, e.g. "Grilling", "Packing". */
    @SerialName("kitchen_stage") val kitchenStage: String? = null,
    /** Seconds until kitchen expects READY. Null when unknown or already ready. */
    @SerialName("kitchen_eta_sec") val kitchenEtaSec: Int? = null,
    val branch: Branch,
    val customer: Customer,
    val drop: DropAddress,
    val items: List<OrderItem>,
    @SerialName("payment_mode") val paymentMode: PaymentMode,
    /** Cash to collect at door. 0 for PREPAID. */
    @SerialName("cod_amount") val codAmount: Int = 0,
    @SerialName("amount_due") val amountDue: Int? = null,
    @SerialName("amount_payable") val amountPayable: Int? = null,
    @SerialName("amount_to_collect") val amountToCollect: Int? = null,
    @SerialName("amountToCollect") val amountToCollectCamel: Int? = null,
    @SerialName("wallet_amount_used") val walletAmountUsed: Int? = null,
    @SerialName("walletAmountUsed") val walletAmountUsedCamel: Int? = null,
    @SerialName("order_total") val orderTotal: Int,
    @SerialName("distance_km") val distanceKm: Double,
    /** Rider payout for this trip. */
    val payout: Int,
    val presets: List<DeliveryPreset> = emptyList(),
    @SerialName("no_cutlery") val noCutlery: Boolean = false,
    @SerialName("contactless_allowed") val contactlessAllowed: Boolean = false,
    /** sha256("$orderId:$pin") hex, lets the device verify the PIN offline. Null = server-only check. */
    @SerialName("delivery_pin_sha256") val deliveryPinSha256: String? = null,
    @SerialName("placed_at") val placedAt: Long = 0,
    @SerialName("promised_by") val promisedBy: Long = 0,
    @SerialName("picked_up_at") val pickedUpAt: Long? = null,
    @SerialName("delivered_at") val deliveredAt: Long? = null,
    // ---- v1.1 (all optional, backwards compatible)
    /** When the rider reached the kitchen counter; starts the wait-pay clock. */
    @SerialName("arrived_at_kitchen_at") val arrivedAtKitchenAt: Long? = null,
    @SerialName("batch_id") val batchId: String? = null,
    @SerialName("bag_color") val bagColor: BagColorTag? = null,
    /** Stable building identifier used to look up verified Gate Notes. */
    @SerialName("building_key") val buildingKey: String? = null,
    @SerialName("payout_breakdown") val payoutBreakdown: PayoutBreakdown? = null,
    // ---- v2.2.2 (backend v4.6.1 kitchen scheduling; optional: an older server omits them)
    /** STANDARD / SCHEDULED / BULK, sent explicitly since backend bcaf553 (snake or camel case). */
    @SerialName("order_type") val orderTypeSnake: String? = null,
    @SerialName("orderType") val orderTypeCamel: String? = null,
    /** Customer / catering note for the whole order (e.g. "Bulk catering · 40 guests · Lunch"). */
    @SerialName("delivery_instructions") val deliveryInstructions: String? = null,
    // ---- v2.3 (backend bcaf553)
    /** The booked slot (epoch ms); null for an order cooked now. */
    @SerialName("scheduled_for") val scheduledFor: Long? = null,
    /** ACTIVE (the kitchen is cooking it) or UPCOMING (it waits for its prep time). */
    @SerialName("kitchen_queue") val kitchenQueueRaw: String? = null,
) {
    /** The kitchen queue the server reports; ACTIVE when an older server sends none. */
    val kitchenQueue: KitchenQueue get() = KitchenQueue.parse(kitchenQueueRaw)

    val itemCount: Int get() = items.sumOf { it.qty }

    /** STANDARD, SCHEDULED (a booked slot or a `#P-` pre-order token) or BULK. */
    val orderKind: OrderKind get() = OrderKind.of(this)

    /** "#S-0042" / "#P-0042": the backend strips the "#" and the app adds exactly one back. */
    val displayToken: String get() = OrderKind.displayToken(orderNumber)

    /**
     * The booked slot (epoch ms) for a scheduled / bulk order, else null: the server's `scheduled_for` when it sends
     * one, else (an older server) the promised time of an order recognised as scheduled.
     */
    val scheduledSlotMs: Long?
        get() {
            val kind = orderKind
            if (kind == OrderKind.STANDARD) return null
            scheduledFor?.takeIf { it > 0 }?.let { return it }
            return promisedBy.takeIf { it > 0 }
        }
    val isCod: Boolean get() = paymentMode == PaymentMode.COD

    /**
     * Authoritative rupees due at doorstep. Handles alternate backend keys (`amount_due`,
     * `amount_payable`, `amount_to_collect` / `amountToCollect`) and net `(orderTotal - wallet)`
     * fallback when `cod_amount` was omitted on a `COD` payload; returns `0` for `PREPAID`.
     */
    val effectiveCodAmount: Int
        get() {
            if (paymentMode == PaymentMode.PREPAID) return 0
            codAmount.takeIf { it > 0 }?.let { return it }
            amountDue?.let { return it.coerceAtLeast(0) }
            amountPayable?.let { return it.coerceAtLeast(0) }
            amountToCollect?.let { return it.coerceAtLeast(0) }
            amountToCollectCamel?.let { return it.coerceAtLeast(0) }
            return (orderTotal - (walletAmountUsed ?: walletAmountUsedCamel ?: 0)).coerceAtLeast(0)
        }

    /** True when the order genuinely requires collecting cash or UPI at the doorstep. */
    val hasCodDue: Boolean
        get() = paymentMode == PaymentMode.COD && effectiveCodAmount > 0

    /** Keeps prior COD amount if an intermediate server response omitted it while still `COD`. */
    fun preserveCodFrom(previous: RiderOrder?): RiderOrder {
        if (paymentMode == PaymentMode.PREPAID) return this
        val explicitlyZero = amountDue == 0 || amountPayable == 0 || amountToCollect == 0 || amountToCollectCamel == 0
        val current = effectiveCodAmount
        val resolved = when {
            current > 0 -> current
            explicitlyZero -> 0
            else -> previous?.takeIf { it.id == id && it.paymentMode == PaymentMode.COD }?.effectiveCodAmount ?: 0
        }
        return if (resolved != codAmount) copy(codAmount = resolved) else this
    }
}

@Serializable
data class DispatchOffer(
    @SerialName("offer_id") val offerId: String,
    val order: RiderOrder,
    @SerialName("expires_in_sec") val expiresInSec: Int = 30,
    @SerialName("pickup_distance_km") val pickupDistanceKm: Double = 0.0,
    /** Upfront, guaranteed payout for the whole offer (single order or corridor batch). */
    @SerialName("payout_breakdown") val payoutBreakdown: PayoutBreakdown? = null,
    /** Two same-corridor orders offered together. Empty for a single order; [order] is always slot 1. */
    val batch: List<BatchedOrderSlot> = emptyList(),
) {
    val isBatch: Boolean get() = batch.size > 1
    val allOrders: List<RiderOrder> get() = if (batch.isEmpty()) listOf(order) else batch.sortedBy { it.dropSequence }.map { it.order }
}

@Serializable
data class RejectRequest(val reason: RejectReason)

// ---------------------------------------------------------------- delivery lifecycle

@Serializable
data class PickupRequest(
    @SerialName("bag_check_verified") val bagCheckVerified: Boolean,
    @SerialName("client_event_id") val clientEventId: String,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("at") val atEpochMs: Long,
)

@Serializable
data class ArrivedRequest(
    @SerialName("client_event_id") val clientEventId: String,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("at") val atEpochMs: Long,
)

@Serializable
data class DeliverRequest(
    @SerialName("delivery_pin") val deliveryPin: String? = null,
    @SerialName("proof_photo_uri") val proofPhotoUri: String? = null,
    @SerialName("payment_collected_mode") val paymentCollectedMode: PaymentCollectedMode,
    @SerialName("collected_amount") val collectedAmount: Int = 0,
    @SerialName("client_event_id") val clientEventId: String,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("at") val atEpochMs: Long,
    /** v1.1: wait-pay the rider accrued at the counter (server recomputes and is authoritative). */
    @SerialName("wait_pay") val waitPay: Int = 0,
)

@Serializable
data class QuickMessageRequest(@SerialName("preset") val presetKey: String, val text: String)

// ---------------------------------------------------------------- telemetry

@Serializable
data class LocationPing(
    val lat: Double,
    val lng: Double,
    val bearing: Float = 0f,
    val speed: Float = 0f,
    val accuracy: Float = 0f,
    @SerialName("battery_pct") val batteryPct: Int = -1,
    @SerialName("order_id") val orderId: String? = null,
    @SerialName("at") val atEpochMs: Long,
)

// ---------------------------------------------------------------- cash shift

@Serializable
data class CodLedgerEntry(
    @SerialName("order_id") val orderId: String,
    @SerialName("order_number") val orderNumber: String,
    @SerialName("customer_name") val customerName: String,
    val amount: Int,
    val mode: PaymentCollectedMode,
    @SerialName("collected_at") val collectedAt: Long,
)

@Serializable
data class CashShift(
    @SerialName("shift_id") val shiftId: String,
    @SerialName("started_at") val startedAt: Long,
    @SerialName("cash_in_hand") val cashInHand: Int,
    @SerialName("upi_collected") val upiCollected: Int = 0,
    @SerialName("prepaid_count") val prepaidCount: Int = 0,
    val ledger: List<CodLedgerEntry> = emptyList(),
    /** Short human code the branch cashier types/scans to close the shift, e.g. "TPK-4F7Q". */
    @SerialName("settlement_code") val settlementCode: String,
    @SerialName("cashier_name") val cashierName: String = "",
    @SerialName("threshold_amount") val thresholdAmount: Int = 2000,
    val status: ShiftStatus = ShiftStatus.OPEN,
)

// ---------------------------------------------------------------- earnings

@Serializable
data class EarningsBreakdown(
    @SerialName("base_pay") val basePay: Int = 0,
    @SerialName("distance_pay") val distancePay: Int = 0,
    @SerialName("peak_bonus") val peakBonus: Int = 0,
    @SerialName("rain_bonus") val rainBonus: Int = 0,
    val tips: Int = 0,
    val incentives: Int = 0,
) {
    val total: Int get() = basePay + distancePay + peakBonus + rainBonus + tips + incentives
}

@Serializable
data class DayEarning(
    @SerialName("day_label") val dayLabel: String,
    @SerialName("date") val dateIso: String,
    val amount: Int,
    val trips: Int,
)

@Serializable
data class TripRecord(
    @SerialName("order_id") val orderId: String,
    @SerialName("order_number") val orderNumber: String,
    val area: String,
    @SerialName("completed_at") val completedAt: Long,
    val amount: Int,
    @SerialName("distance_km") val distanceKm: Double,
    @SerialName("on_time") val onTime: Boolean,
    @SerialName("payment_mode") val paymentMode: PaymentCollectedMode,
    val tip: Int = 0,
)

@Serializable
data class Incentive(
    val id: String,
    val title: String,
    @SerialName("title_ta") val titleTa: String = "",
    val target: Int,
    val progress: Int,
    val reward: Int,
)

@Serializable
data class Earnings(
    @SerialName("today_trips") val todayTrips: Int,
    @SerialName("today_earnings") val todayEarnings: Int,
    @SerialName("on_time_streak") val onTimeStreak: Int,
    @SerialName("streak_target") val streakTarget: Int = 10,
    @SerialName("streak_bonus") val streakBonus: Int = 0,
    @SerialName("today_breakdown") val todayBreakdown: EarningsBreakdown = EarningsBreakdown(),
    @SerialName("week_breakdown") val weekBreakdown: EarningsBreakdown = EarningsBreakdown(),
    val week: List<DayEarning> = emptyList(),
    val incentives: List<Incentive> = emptyList(),
    val trips: List<TripRecord> = emptyList(),
    // ---- v1.1
    @SerialName("km_ridden_today") val kmRiddenToday: Double = 0.0,
    @SerialName("km_ridden_week") val kmRiddenWeek: Double = 0.0,
    @SerialName("online_minutes_today") val onlineMinutesToday: Int = 0,
    @SerialName("online_minutes_week") val onlineMinutesWeek: Int = 0,
    @SerialName("today_wait_pay") val todayWaitPay: Int = 0,
)

// ---------------------------------------------------------------- realtime (/ws/rider)

/** Messages pushed by the backend over WebSocket `/ws/rider`. Discriminator field: "type". */
@Serializable
sealed interface RiderEvent {
    @Serializable @SerialName("offer")
    data class OfferReceived(val offer: DispatchOffer) : RiderEvent

    @Serializable @SerialName("offer_withdrawn")
    data class OfferWithdrawn(@SerialName("offer_id") val offerId: String) : RiderEvent

    @Serializable @SerialName("kitchen_status")
    data class KitchenUpdate(
        @SerialName("order_id") val orderId: String,
        @SerialName("kitchen_status") val kitchenStatus: KitchenStatus,
        @SerialName("kitchen_stage") val kitchenStage: String? = null,
        @SerialName("kitchen_eta_sec") val kitchenEtaSec: Int? = null,
    ) : RiderEvent

    @Serializable @SerialName("order_updated")
    data class OrderUpdated(val order: RiderOrder) : RiderEvent

    @Serializable @SerialName("order_cancelled")
    data class OrderCancelled(@SerialName("order_id") val orderId: String, val reason: String = "") : RiderEvent

    /**
     * Local marker, never sent by the server: `/ws/rider` came back after a drop. Frames sent while it was down
     * (order_updated, order_cancelled) are not replayed, so the app re-reads its active orders and offers.
     */
    @Serializable @SerialName("_socket_resynced")
    data object Resynced : RiderEvent
}

// ---------------------------------------------------------------- result wrapper

sealed interface RiderError {
    /** No connectivity / timeout. Lifecycle actions should be queued offline. */
    data object Network : RiderError
    data object Unauthorized : RiderError
    data class Http(val code: Int, val message: String) : RiderError
    data class Rejected(val message: String) : RiderError
}

sealed interface RiderResult<out T> {
    data class Success<T>(val data: T) : RiderResult<T>
    data class Failure(val error: RiderError) : RiderResult<Nothing>
}

inline fun <T> RiderResult<T>.onSuccess(block: (T) -> Unit): RiderResult<T> {
    if (this is RiderResult.Success) block(data)
    return this
}

fun <T> RiderResult<T>.getOrNull(): T? = (this as? RiderResult.Success)?.data

// =====================================================================================
// v1.1 — rider-first enhancements (backend v4.4). All additive.
// =====================================================================================

@Serializable
enum class BagColorTag { ORANGE, TEAL }

@Serializable
enum class GateTag { SECURITY_ID, KEYCARD_LIFT, BACK_GATE, CALL_AT_GATE }

@Serializable
enum class UnreachableResolution { RETURN_TO_BRANCH, SAFE_DROP_AT_GATE }

@Serializable
enum class EscalationReason { LONG_COUNTER_WAIT, WRONG_CUSTOMER_PIN, PAYMENT_DISPUTE, CUSTOMER_UNREACHABLE, ADDRESS_ISSUE, SAFETY_CONCERN }

@Serializable
enum class EscalationState { SENT, ACKNOWLEDGED, RESOLVED }

@Serializable
enum class BreakdownReason { FLAT_TIRE, ENGINE_ISSUE, RAIN_FLOOD, ACCIDENT }

@Serializable
enum class RelayStatus { ACTIVE, REQUESTING_RELAY, RELAY_ASSIGNED, HANDED_OVER, CANCELLED }

@Serializable
enum class BreakReason { FUEL, WATER, PRAYER, REST }

@Serializable
enum class PickupChance { HIGH, MEDIUM, LOW }

/** Upfront, itemised, guaranteed payout. Wait-pay accrues ₹[waitRatePerMin]/min after [waitThresholdMins]. */
@Serializable
data class PayoutBreakdown(
    @SerialName("base_pay") val basePay: Int,
    @SerialName("distance_pay") val distancePay: Int,
    @SerialName("wait_pay") val waitPay: Int = 0,
    @SerialName("rain_bonus") val rainBonus: Int = 0,
    @SerialName("peak_bonus") val peakBonus: Int = 0,
    val tip: Int = 0,
    @SerialName("guaranteed_total") val guaranteedTotal: Int,
    @SerialName("distance_km") val distanceKm: Double,
    @SerialName("wait_rate_per_min") val waitRatePerMin: Int = 2,
    @SerialName("wait_threshold_mins") val waitThresholdMins: Int = 7,
) {
    val itemizedTotal: Int get() = basePay + distancePay + waitPay + rainBonus + peakBonus + tip
}

/** One order inside a 2-order same-corridor batch. */
@Serializable
data class BatchedOrderSlot(
    val order: RiderOrder,
    @SerialName("bag_color_tag") val bagColorTag: BagColorTag,
    @SerialName("bag_label") val bagLabel: String,
    @SerialName("drop_sequence") val dropSequence: Int,
    @SerialName("corridor_name") val corridorName: String,
)

@Serializable
data class KitchenArrivalRequest(
    @SerialName("client_event_id") val clientEventId: String,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("at") val atEpochMs: Long,
)

/** Rider-verified building delivery tip ("Use Back Gate 2 · Security checks ID"). */
@Serializable
data class GateNote(
    val id: String,
    @SerialName("building_key") val buildingKey: String,
    @SerialName("building_name") val buildingName: String,
    @SerialName("actual_gate_lat") val actualGateLat: Double,
    @SerialName("actual_gate_lng") val actualGateLng: Double,
    val tags: List<GateTag> = emptyList(),
    val note: String = "",
    @SerialName("note_ta") val noteTa: String = "",
    @SerialName("verified_by_count") val verifiedByCount: Int = 0,
    @SerialName("updated_at") val updatedAtEpochMs: Long = 0,
)

@Serializable
data class GateNoteSubmit(
    @SerialName("building_key") val buildingKey: String,
    @SerialName("building_name") val buildingName: String,
    @SerialName("actual_gate_lat") val actualGateLat: Double,
    @SerialName("actual_gate_lng") val actualGateLng: Double,
    val tags: List<GateTag>,
    val note: String = "",
    @SerialName("order_id") val orderId: String? = null,
)

/** Immutable evidence that the 5-minute customer-unreachable protocol was followed. */
@Serializable
data class UnreachableAudit(
    @SerialName("order_id") val orderId: String,
    @SerialName("started_at") val startedAtEpochMs: Long,
    @SerialName("call_attempts_count") val callAttemptsCount: Int,
    @SerialName("call_attempts_at") val callAttemptsAtEpochMs: List<Long> = emptyList(),
    @SerialName("ping_sent_at") val pingSentAtEpochMs: Long? = null,
    @SerialName("gate_photo_uri") val gatePhotoUri: String? = null,
    @SerialName("gate_lat") val gateLat: Double? = null,
    @SerialName("gate_lng") val gateLng: Double? = null,
    @SerialName("eligible_for_penalty_free_close") val eligibleForPenaltyFreeClose: Boolean,
    val resolution: UnreachableResolution? = null,
    @SerialName("closed_at") val closedAtEpochMs: Long? = null,
    @SerialName("client_event_id") val clientEventId: String = "",
)

@Serializable
data class ManagerEscalationRequest(
    @SerialName("order_id") val orderId: String? = null,
    val reason: EscalationReason,
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("branch_manager_phone") val branchManagerPhone: String = "",
    @SerialName("client_event_id") val clientEventId: String,
)

@Serializable
data class ManagerEscalationStatus(
    @SerialName("ticket_id") val ticketId: String,
    @SerialName("order_id") val orderId: String? = null,
    val reason: EscalationReason,
    val state: EscalationState = EscalationState.SENT,
    @SerialName("acknowledged_by") val acknowledgedBy: String? = null,
    @SerialName("created_at") val createdAtEpochMs: Long = 0,
)

/** Smart SOS: live location shared to the branch manager and the rider's emergency contact. */
@Serializable
data class SosAlertRequest(
    val lat: Double? = null,
    val lng: Double? = null,
    @SerialName("order_id") val orderId: String? = null,
    @SerialName("client_event_id") val clientEventId: String,
)

@Serializable
data class BreakdownRelayRequest(
    @SerialName("order_id") val orderId: String,
    @SerialName("order_ids") val orderIds: List<String> = emptyList(),
    val reason: BreakdownReason,
    @SerialName("rider_lat") val riderLat: Double? = null,
    @SerialName("rider_lng") val riderLng: Double? = null,
    @SerialName("client_event_id") val clientEventId: String,
)

@Serializable
data class RelayHandover(
    @SerialName("relay_id") val relayId: String,
    @SerialName("order_id") val orderId: String,
    @SerialName("order_ids") val orderIds: List<String> = emptyList(),
    val reason: BreakdownReason,
    @SerialName("handover_code") val handoverCode: String,
    @SerialName("incoming_rider_name") val incomingRiderName: String? = null,
    @SerialName("incoming_rider_phone") val incomingRiderPhone: String? = null,
    @SerialName("incoming_rider_eta_mins") val incomingRiderEtaMins: Int? = null,
    val status: RelayStatus,
)

@Serializable
data class RelayConfirmRequest(@SerialName("handover_code") val handoverCode: String)

/** Shift controls; persisted locally, break state mirrored to the backend. */
@Serializable
data class ShiftControlsState(
    @SerialName("is_on_break") val isOnBreak: Boolean = false,
    @SerialName("break_ends_at") val breakEndsAtEpochMs: Long? = null,
    @SerialName("break_reason") val breakReason: BreakReason? = null,
    @SerialName("breaks_used_today") val breaksUsedToday: Int = 0,
    @SerialName("heading_home_enabled") val headingHomeEnabled: Boolean = false,
    @SerialName("home_area_name") val homeAreaName: String = "",
    @SerialName("home_lat") val homeLat: Double? = null,
    @SerialName("home_lng") val homeLng: Double? = null,
    @SerialName("rain_glove_mode_enabled") val rainGloveModeEnabled: Boolean = false,
    @SerialName("voice_cues_enabled") val voiceCuesEnabled: Boolean = true,
)

@Serializable
data class BreakRequest(val reason: BreakReason, val minutes: Int = 15)

@Serializable
data class BreakStatus(
    @SerialName("is_on_break") val isOnBreak: Boolean,
    @SerialName("break_ends_at") val breakEndsAtEpochMs: Long? = null,
    val reason: BreakReason? = null,
    @SerialName("breaks_used_today") val breaksUsedToday: Int = 0,
)

@Serializable
data class HeadingHomeRequest(
    val enabled: Boolean,
    @SerialName("area_name") val areaName: String = "",
    @SerialName("home_lat") val homeLat: Double? = null,
    @SerialName("home_lng") val homeLng: Double? = null,
)

/** Live kitchen demand so idle riders know whether heading back to the branch pays off. */
@Serializable
data class KitchenReturnPulse(
    @SerialName("branch_name") val branchName: String,
    @SerialName("branch_lat") val branchLat: Double,
    @SerialName("branch_lng") val branchLng: Double,
    @SerialName("grilling_orders_count") val grillingOrdersCount: Int,
    @SerialName("expected_pickup_chance") val expectedPickupChance: PickupChance,
    @SerialName("message_en") val messageEn: String,
    @SerialName("message_ta") val messageTa: String,
    @SerialName("updated_at") val updatedAtEpochMs: Long = 0,
)

@Serializable
data class FuelProfitConfig(
    @SerialName("fuel_rate_per_km") val fuelRatePerKm: Double = 2.5,
    @SerialName("km_ridden_today") val kmRiddenToday: Double = 0.0,
)

/** Bank / loan-ready monthly earnings & attendance statement. */
@Serializable
data class MonthlyStatement(
    @SerialName("rider_id") val riderId: String,
    @SerialName("rider_name") val riderName: String,
    @SerialName("branch_name") val branchName: String,
    @SerialName("month_label") val monthLabel: String,
    @SerialName("days_worked") val daysWorked: Int,
    @SerialName("total_trips") val totalTrips: Int,
    @SerialName("base_pay") val basePay: Int,
    @SerialName("distance_pay") val distancePay: Int,
    @SerialName("total_wait_pay") val totalWaitPay: Int,
    @SerialName("total_tips") val totalTips: Int,
    val bonuses: Int = 0,
    @SerialName("gross_earnings") val grossEarnings: Int,
    @SerialName("km_ridden") val kmRidden: Double,
    @SerialName("fuel_rate_per_km") val fuelRatePerKm: Double = 2.5,
    @SerialName("estimated_fuel_cost") val estimatedFuelCost: Int,
    @SerialName("net_take_home") val netTakeHome: Int,
    @SerialName("on_time_rate_pct") val onTimeRatePct: Int = 0,
    @SerialName("generated_at") val generatedAtEpochMs: Long = 0,
)

/** Where a scheduled order sits in the kitchen (backend bcaf553 `kitchen_queue`). */
enum class KitchenQueue {
    ACTIVE,
    UPCOMING,
    ;

    companion object {
        fun parse(raw: String?): KitchenQueue =
            if (raw?.trim()?.uppercase() == "UPCOMING") UPCOMING else ACTIVE
    }
}
