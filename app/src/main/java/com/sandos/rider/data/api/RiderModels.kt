package com.sandos.rider.data.api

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
) {
    val itemCount: Int get() = items.sumOf { it.qty }
    val isCod: Boolean get() = paymentMode == PaymentMode.COD
}

@Serializable
data class DispatchOffer(
    @SerialName("offer_id") val offerId: String,
    val order: RiderOrder,
    @SerialName("expires_in_sec") val expiresInSec: Int = 30,
    @SerialName("pickup_distance_km") val pickupDistanceKm: Double = 0.0,
)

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
