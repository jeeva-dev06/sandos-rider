package com.sandos.rider.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---------------------------------------------------------------- v2.1.0 maps (backend /api/v1/maps/*)

@Serializable
data class MapsPoint(val lat: Double, val lng: Double)

/** Body of `POST /api/v1/maps/route`. The backend rejects NaN, out-of-range and `0,0` points with 422. */
@Serializable
data class MapsRouteRequest(
    val origin: MapsPoint,
    val destination: MapsPoint,
)

/**
 * Response of `POST /api/v1/maps/route`. [encodedPolyline] is always a Google encoded polyline with
 * 5-decimal precision (1e5), whichever provider answered.
 */
@Serializable
data class MapsRouteResponse(
    @SerialName("encoded_polyline") val encodedPolyline: String = "",
    @SerialName("distance_meters") val distanceMeters: Double = 0.0,
    @SerialName("duration_seconds") val durationSeconds: Double = 0.0,
    @SerialName("eta_minutes") val etaMinutes: Int = 1,
    /** "google" | "osrm" | "haversine" */
    val provider: String = "haversine",
    val cached: Boolean = false,
)

/** `GET /api/v1/maps/config`. */
@Serializable
data class MapsConfig(
    /** "google" | "osrm" */
    val provider: String = "osrm",
    @SerialName("places_enabled") val placesEnabled: Boolean = false,
    @SerialName("traffic_mode") val trafficMode: String? = null,
    @SerialName("daily_cap_reached") val dailyCapReached: Boolean = false,
)

// ---------------------------------------------------------------- v2.1.0 payments (Razorpay doorstep UPI)

/** `GET /api/v1/payments/config`. Only the public key id is ever exposed; secrets stay on the server. */
@Serializable
data class PaymentsConfig(
    @SerialName("razorpay_enabled") val razorpayEnabled: Boolean = false,
    @SerialName("key_id") val keyId: String? = null,
    /** "test" | "live" */
    val mode: String = "live",
) {
    val isTestMode: Boolean get() = mode.equals("test", ignoreCase = true)
}

/** Body of `POST /api/v1/payments/razorpay/doorstep-qr`. The backend order id is an integer. */
@Serializable
data class DoorstepQrRequest(@SerialName("order_id") val orderId: Long)

/**
 * `POST /api/v1/payments/razorpay/doorstep-qr`.
 *
 * Live Razorpay: `status = "CREATED"`, `provider = "razorpay_qr" | "razorpay_payment_link"`, a [qrId] and
 * either [qrImageUrl] or a payment-link [upiUri]. Fallback: `status = "MANUAL_CONFIRM"` with
 * `provider = "branch_upi"` (static branch UPI deeplink) or `status = "UNAVAILABLE"` / `provider = "none"`.
 */
@Serializable
data class DoorstepQrResponse(
    @SerialName("qr_id") val qrId: String? = null,
    @SerialName("qr_image_url") val qrImageUrl: String? = null,
    @SerialName("upi_uri") val upiUri: String? = null,
    @SerialName("amount_paise") val amountPaise: Long = 0,
    val status: String = STATUS_UNAVAILABLE,
    val provider: String = PROVIDER_NONE,
) {
    /** A real Razorpay QR / payment link whose settlement the backend reports via the status endpoint. */
    val isLiveRazorpay: Boolean
        get() = status.equals(STATUS_CREATED, ignoreCase = true) && provider.startsWith("razorpay", ignoreCase = true)

    /** Static branch UPI: the rider must check the customer's UPI app manually (no webhook). */
    val isManualBranchUpi: Boolean
        get() = !isLiveRazorpay && provider.equals(PROVIDER_BRANCH_UPI, ignoreCase = true) && !upiUri.isNullOrBlank()

    companion object {
        const val STATUS_CREATED = "CREATED"
        const val STATUS_MANUAL_CONFIRM = "MANUAL_CONFIRM"
        const val STATUS_UNAVAILABLE = "UNAVAILABLE"
        const val PROVIDER_BRANCH_UPI = "branch_upi"
        const val PROVIDER_NONE = "none"
    }
}

/** `GET /api/v1/payments/razorpay/status/{order_id}`. */
@Serializable
data class RazorpayPaymentStatus(
    @SerialName("order_id") val orderId: Long = 0,
    @SerialName("payment_status") val paymentStatus: String = "UNPAID",
    @SerialName("is_paid") val isPaidFlag: Boolean = false,
    @SerialName("payment_method") val paymentMethod: String? = null,
    @SerialName("amount_due_paise") val amountDuePaise: Long = 0,
    @SerialName("cod_amount_due") val codAmountDue: Double = 0.0,
    @SerialName("razorpay_payment_id") val razorpayPaymentId: String? = null,
    @SerialName("refund_due") val refundDue: Boolean = false,
) {
    val isPaid: Boolean get() = isPaidFlag || paymentStatus.equals("PAID", ignoreCase = true)
}

/** Backend order ids are integers serialised as strings in rider order JSON. */
fun backendOrderIdOrNull(orderId: String): Long? =
    orderId.trim().toLongOrNull()?.takeIf { it in 1..Int.MAX_VALUE.toLong() }
