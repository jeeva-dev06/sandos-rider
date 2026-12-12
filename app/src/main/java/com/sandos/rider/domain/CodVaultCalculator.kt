package com.sandos.rider.domain

import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.CodLedgerEntry
import com.sandos.rider.data.api.PaymentCollectedMode
import java.net.URLEncoder

/** How full the rider's cash pouch is relative to the branch limit. */
enum class VaultLevel {
    /** At or below 75% of the threshold. */
    SAFE,

    /** Above 75% and at or below the threshold. */
    NEAR_LIMIT,

    /** Above the threshold: rider should settle at the branch (amber alert). */
    OVER_LIMIT,
}

/** Aggregate of a shift's COD ledger. Money in whole rupees. */
data class VaultSummary(
    val cashInHand: Int,
    val upiCollected: Int,
    val cashOrders: Int,
    val upiOrders: Int,
    val totalCollected: Int,
    val threshold: Int,
    val level: VaultLevel,
    /** cashInHand / threshold, clamped to 0..1. */
    val fillFraction: Float,
)

/** Pure arithmetic for the Cash Vault: summaries, ledger edits and the settlement QR payload. */
object CodVaultCalculator {
    const val DEFAULT_THRESHOLD = 2000

    private val codModes = setOf(PaymentCollectedMode.COD_CASH, PaymentCollectedMode.COD_UPI)

    fun summarize(ledger: List<CodLedgerEntry>, threshold: Int = DEFAULT_THRESHOLD): VaultSummary {
        var cash = 0
        var upi = 0
        var cashOrders = 0
        var upiOrders = 0
        for (entry in ledger) {
            when (entry.mode) {
                PaymentCollectedMode.COD_CASH -> { cash += entry.amount; cashOrders++ }
                PaymentCollectedMode.COD_UPI -> { upi += entry.amount; upiOrders++ }
                PaymentCollectedMode.PREPAID -> Unit
            }
        }
        return VaultSummary(
            cashInHand = cash,
            upiCollected = upi,
            cashOrders = cashOrders,
            upiOrders = upiOrders,
            totalCollected = cash + upi,
            threshold = threshold,
            level = levelFor(cash, threshold),
            fillFraction = fillFor(cash, threshold),
        )
    }

    /** Adds [entry] or replaces the existing entry for the same order in place. PREPAID entries are ignored. */
    fun record(ledger: List<CodLedgerEntry>, entry: CodLedgerEntry): List<CodLedgerEntry> {
        if (entry.mode !in codModes) return ledger
        val index = ledger.indexOfFirst { it.orderId == entry.orderId }
        return if (index < 0) ledger + entry
        else ledger.toMutableList().also { it[index] = entry }
    }

    /** Re-labels a COD entry between cash and UPI. Any other combination leaves the ledger unchanged. */
    fun flip(ledger: List<CodLedgerEntry>, orderId: String, mode: PaymentCollectedMode): List<CodLedgerEntry> {
        if (mode !in codModes) return ledger
        val index = ledger.indexOfFirst { it.orderId == orderId }
        if (index < 0) return ledger
        val current = ledger[index]
        if (current.mode !in codModes || current.mode == mode) return ledger
        return ledger.toMutableList().also { it[index] = current.copy(mode = mode) }
    }

    /** Returns [shift] carrying [ledger] with cash-in-hand and UPI totals recomputed from it. */
    fun applyToShift(shift: CashShift, ledger: List<CodLedgerEntry>): CashShift {
        val summary = summarize(ledger, shift.thresholdAmount)
        return shift.copy(ledger = ledger, cashInHand = summary.cashInHand, upiCollected = summary.upiCollected)
    }

    /** Deep link the branch cashier scans to close the shift. Every value is URL-encoded. */
    fun settlementPayload(shift: CashShift, riderId: String): String = buildString {
        append("sandos://cash-settle?shift=").append(enc(shift.shiftId))
        append("&rider=").append(enc(riderId))
        append("&code=").append(enc(shift.settlementCode))
        append("&amount=").append(shift.cashInHand)
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun levelFor(cash: Int, threshold: Int): VaultLevel = when {
        threshold <= 0 -> if (cash > 0) VaultLevel.OVER_LIMIT else VaultLevel.SAFE
        cash.toLong() * 4 <= threshold.toLong() * 3 -> VaultLevel.SAFE
        cash <= threshold -> VaultLevel.NEAR_LIMIT
        else -> VaultLevel.OVER_LIMIT
    }

    private fun fillFor(cash: Int, threshold: Int): Float = when {
        threshold <= 0 -> if (cash > 0) 1f else 0f
        else -> (cash.toFloat() / threshold.toFloat()).coerceIn(0f, 1f)
    }
}
