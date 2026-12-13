package com.sandos.rider.domain

import com.sandos.rider.data.api.DoorstepQrResponse
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RazorpayPaymentStatus
import com.sandos.rider.data.api.RiderOrder

/** Where the doorstep UPI collection of one COD order stands. */
enum class DoorstepUpiPhase {
    /** Asking the backend for a QR. */
    LOADING,

    /** Live Razorpay QR / payment link: the app polls the status endpoint until it reports PAID. */
    LIVE_QR,

    /** Razorpay confirmed the payment: the order is now prepaid and must be completed as PREPAID. */
    PAID,

    /** Static branch UPI from the backend: no webhook, the rider checks the customer's UPI app. */
    MANUAL_BRANCH_UPI,

    /** Backend could not offer a QR (Razorpay off/unreachable): the app's own UPI QR, checked manually. */
    LOCAL_FALLBACK,
}

data class DoorstepUpiState(
    val orderId: String,
    val phase: DoorstepUpiPhase,
    /** Exact amount the customer pays, in paise. */
    val amountPaise: Long,
    val qrImageUrl: String? = null,
    val upiUri: String? = null,
    val qrId: String? = null,
    val provider: String? = null,
    val testMode: Boolean = false,
    val razorpayPaymentId: String? = null,
    val pollCount: Int = 0,
) {
    val isPolling: Boolean get() = phase == DoorstepUpiPhase.LIVE_QR
    val isPaid: Boolean get() = phase == DoorstepUpiPhase.PAID
    val requiresManualCheck: Boolean
        get() = phase == DoorstepUpiPhase.MANUAL_BRANCH_UPI || phase == DoorstepUpiPhase.LOCAL_FALLBACK

    /** What the QR encodes when no hosted QR image is available. */
    val qrContent: String? get() = upiUri?.takeIf { it.isNotBlank() }
}

/** The `payment_collected_mode` / `collected_amount` pair sent to `POST /rider/orders/{id}/deliver`. */
data class DoorstepCompletion(val mode: PaymentCollectedMode, val collectedAmount: Int)

/**
 * Pure rules for Razorpay doorstep UPI, mirroring sandos-backend's `_check_payment`:
 *
 * - Live Razorpay QR: poll every [POLL_INTERVAL_MS] until the status endpoint reports PAID. The backend then
 *   treats the order as prepaid and refuses `COD_UPI` / `COD_CASH` ("already paid"), so the completion MUST be
 *   `PREPAID` with `collected_amount = 0`.
 * - Branch UPI / local fallback: no webhook ever arrives, so the rider confirms collection manually as
 *   `COD_UPI` (or switches to cash) with `collected_amount` equal to the whole-rupee COD due.
 */
object DoorstepUpiFlow {

    const val POLL_INTERVAL_MS: Long = 4_000L

    fun loading(orderId: String, codDue: Int, testMode: Boolean): DoorstepUpiState =
        DoorstepUpiState(orderId, DoorstepUpiPhase.LOADING, codDue.coerceAtLeast(0) * 100L, testMode = testMode)

    /** Maps the doorstep-qr response to a state; never leaves the rider without a usable QR. */
    fun fromQrResponse(
        orderId: String,
        codDue: Int,
        response: DoorstepQrResponse,
        localFallbackUri: String?,
        testMode: Boolean,
    ): DoorstepUpiState {
        val amount = response.amountPaise.takeIf { it > 0 } ?: (codDue.coerceAtLeast(0) * 100L)
        val image = response.qrImageUrl?.takeIf { it.isNotBlank() }
        val uri = response.upiUri?.takeIf { it.isNotBlank() }
        return when {
            response.isLiveRazorpay && (image != null || uri != null) -> DoorstepUpiState(
                orderId = orderId,
                phase = DoorstepUpiPhase.LIVE_QR,
                amountPaise = amount,
                qrImageUrl = image,
                upiUri = uri,
                qrId = response.qrId,
                provider = response.provider,
                testMode = testMode,
            )
            response.isManualBranchUpi -> DoorstepUpiState(
                orderId = orderId,
                phase = DoorstepUpiPhase.MANUAL_BRANCH_UPI,
                amountPaise = amount,
                upiUri = uri,
                provider = response.provider,
                testMode = testMode,
            )
            else -> localFallback(orderId, codDue, localFallbackUri, testMode)
        }
    }

    /** Used when the backend has no QR to give or cannot be reached. */
    fun localFallback(orderId: String, codDue: Int, localFallbackUri: String?, testMode: Boolean): DoorstepUpiState =
        DoorstepUpiState(
            orderId = orderId,
            phase = DoorstepUpiPhase.LOCAL_FALLBACK,
            amountPaise = codDue.coerceAtLeast(0) * 100L,
            upiUri = localFallbackUri?.takeIf { it.isNotBlank() },
            provider = DoorstepQrResponse.PROVIDER_NONE,
            testMode = testMode,
        )

    /** Applies one status poll. Only a live QR (or an already-paid state) can become PAID. */
    fun onStatus(state: DoorstepUpiState, status: RazorpayPaymentStatus): DoorstepUpiState = when {
        state.isPaid -> state
        status.isPaid -> state.copy(
            phase = DoorstepUpiPhase.PAID,
            razorpayPaymentId = status.razorpayPaymentId ?: state.razorpayPaymentId,
            pollCount = state.pollCount + 1,
        )
        else -> state.copy(pollCount = state.pollCount + 1)
    }

    /** Whether the app should keep polling (live QR, sheet visible, rider still on UPI). */
    fun shouldPoll(state: DoorstepUpiState?, orderId: String?, visible: Boolean, selected: PaymentCollectedMode?): Boolean =
        state != null && orderId != null && state.orderId == orderId && state.isPolling && visible &&
            selected == PaymentCollectedMode.COD_UPI

    /**
     * Completion payload for [orderId]. A Razorpay-paid order is always PREPAID / 0; a COD order is the rider's
     * cash/UPI choice (cash when nothing was chosen) for exactly [codDue]; anything else is PREPAID / 0.
     */
    fun completion(
        state: DoorstepUpiState?,
        orderId: String,
        codDue: Int,
        isCodOrder: Boolean,
        selected: PaymentCollectedMode?,
    ): DoorstepCompletion {
        if (state != null && state.orderId == orderId && state.isPaid) {
            return DoorstepCompletion(PaymentCollectedMode.PREPAID, 0)
        }
        if (isCodOrder && codDue > 0) {
            val mode = selected?.takeIf { it == PaymentCollectedMode.COD_CASH || it == PaymentCollectedMode.COD_UPI }
                ?: PaymentCollectedMode.COD_CASH
            return DoorstepCompletion(mode, codDue)
        }
        return DoorstepCompletion(PaymentCollectedMode.PREPAID, 0)
    }

    /** The order as the backend reports it after Razorpay settles: prepaid, nothing left to collect. */
    fun settledOrder(order: RiderOrder): RiderOrder =
        order.copy(paymentMode = PaymentMode.PREPAID, codAmount = 0)

    /** "₹1,250" or "₹1,250.50" for an exact paise amount. */
    fun formatPaise(amountPaise: Long): String {
        val safe = amountPaise.coerceAtLeast(0)
        val rupees = com.sandos.rider.util.Format.rupees((safe / 100).toInt())
        val paise = (safe % 100).toInt()
        return if (paise == 0) rupees else rupees + "." + paise.toString().padStart(2, '0')
    }
}
