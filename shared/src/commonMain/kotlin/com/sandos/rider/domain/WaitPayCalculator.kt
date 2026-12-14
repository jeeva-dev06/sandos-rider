package com.sandos.rider.domain

import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.util.Format

/** Live counter-wait snapshot for one order. */
data class WaitPayStatus(
    val elapsedSec: Long,
    val freeWindowSec: Long,
    val billableMinutes: Int,
    val amount: Int,
    /** elapsed >= free window. */
    val active: Boolean,
    /** 0 when active. */
    val secondsUntilPaid: Long,
    /** pickedUpAt != null: the clock no longer runs. */
    val stopped: Boolean,
)

/**
 * Counter wait-pay: the first [FREE_WINDOW_MINUTES] at the kitchen counter are free, then every started
 * minute pays ₹[RATE_PER_MINUTE] (the minute starting at 7:00 is billable). 6:59 → ₹0, 7:00 → ₹2,
 * 7:59 → ₹2, 8:00 → ₹4, 8:15 → ₹4, 10:00 → ₹8. The server recomputes and is authoritative.
 */
object WaitPayCalculator {
    const val FREE_WINDOW_MINUTES = 7
    const val RATE_PER_MINUTE = 2

    /** Null when the rider has not reached the counter yet. Never throws; negative inputs are clamped. */
    fun compute(
        arrivedAtKitchenAt: Long?,
        pickedUpAt: Long?,
        nowMs: Long,
        thresholdMins: Int = FREE_WINDOW_MINUTES,
        ratePerMin: Int = RATE_PER_MINUTE,
    ): WaitPayStatus? {
        if (arrivedAtKitchenAt == null) return null
        val end = minOf(pickedUpAt ?: nowMs, nowMs)
        val elapsedSec = ((end - arrivedAtKitchenAt) / 1000L).coerceAtLeast(0L)
        val freeWindowSec = thresholdMins.coerceAtLeast(0) * 60L
        val rate = ratePerMin.coerceAtLeast(0)
        val active = elapsedSec >= freeWindowSec
        val billable = if (active) ((elapsedSec - freeWindowSec) / 60L + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 0
        val amount = (billable.toLong() * rate).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return WaitPayStatus(
            elapsedSec = elapsedSec,
            freeWindowSec = freeWindowSec,
            billableMinutes = billable,
            amount = amount,
            active = active,
            secondsUntilPaid = if (active) 0L else freeWindowSec - elapsedSec,
            stopped = pickedUpAt != null,
        )
    }

    /** Uses the order's own wait threshold / rate from [RiderOrder.payoutBreakdown] when present. */
    fun forOrder(order: RiderOrder, nowMs: Long): WaitPayStatus? {
        val payout = order.payoutBreakdown
        return compute(
            arrivedAtKitchenAt = order.arrivedAtKitchenAt,
            pickedUpAt = order.pickedUpAt,
            nowMs = nowMs,
            thresholdMins = payout?.waitThresholdMins ?: FREE_WINDOW_MINUTES,
            ratePerMin = payout?.waitRatePerMin ?: RATE_PER_MINUTE,
        )
    }

    /** "Waiting 8:15 · +₹4 wait-pay" when active, else "Free wait · 2:30 left". */
    fun tickerText(status: WaitPayStatus, lang: Lang): String =
        if (status.active) {
            RiderStrings.get(lang, S.WAIT_TIMER, Format.clock(status.elapsedSec.toClockInt()), Format.rupees(status.amount))
        } else {
            RiderStrings.get(lang, S.WAIT_FREE_LEFT, Format.clock(status.secondsUntilPaid.toClockInt()))
        }

    private fun Long.toClockInt(): Int = coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}
