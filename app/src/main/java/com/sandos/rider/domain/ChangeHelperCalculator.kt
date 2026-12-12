package com.sandos.rider.domain

/** Quick-tap tender buttons on the COD change helper. [amount] is null for "exact cash". */
enum class TenderPreset(val amount: Int?) { EXACT(null), NOTE_200(200), NOTE_500(500), NOTE_1000(1000), NOTE_2000(2000) }

sealed interface ChangeResult {
    data object Exact : ChangeResult

    /** [notes] is the greedy INR breakdown of [amount] (500, 200, 100, 50, 20, 10, 5, 2, 1). */
    data class ReturnChange(val amount: Int, val notes: List<Int>) : ChangeResult
    data class Shortfall(val amount: Int) : ChangeResult

    /** Zero or negative order amount or tender. */
    data object Invalid : ChangeResult
}

/** COD change maths: "Customer gave ₹500 for ₹415 → return ₹85 (50 + 20 + 10 + 5)". Pure and total. */
object ChangeHelperCalculator {
    const val MAX_CUSTOM_TENDER = 100_000

    private val DENOMINATIONS = listOf(500, 200, 100, 50, 20, 10, 5, 2, 1)

    fun computeChange(orderAmount: Int, noteTendered: Int): ChangeResult = when {
        orderAmount <= 0 || noteTendered <= 0 -> ChangeResult.Invalid
        noteTendered == orderAmount -> ChangeResult.Exact
        noteTendered > orderAmount -> {
            val change = noteTendered - orderAmount
            ChangeResult.ReturnChange(change, breakdown(change))
        }
        else -> ChangeResult.Shortfall(orderAmount - noteTendered)
    }

    /** EXACT → [ChangeResult.Exact] (or Invalid for a non-positive order amount); note presets → [computeChange]. */
    fun forPreset(orderAmount: Int, preset: TenderPreset): ChangeResult {
        if (orderAmount <= 0) return ChangeResult.Invalid
        val note = preset.amount ?: return ChangeResult.Exact
        return computeChange(orderAmount, note)
    }

    /**
     * EXACT plus every note preset that covers [orderAmount]. Always holds at least one note preset: when no note
     * covers the amount (e.g. ₹2,100) the largest note, NOTE_2000, is offered.
     */
    fun presetsFor(orderAmount: Int): List<TenderPreset> {
        val notes = TenderPreset.entries.filter { p -> p.amount != null && p.amount >= orderAmount }
        return listOf(TenderPreset.EXACT) + notes.ifEmpty { listOf(TenderPreset.NOTE_2000) }
    }

    /** Custom tender typed by the rider: ASCII digits only (surrounding spaces ignored), 1..[MAX_CUSTOM_TENDER]. */
    fun parseCustom(input: String): Int? {
        val s = input.trim()
        if (s.isEmpty() || s.length > 6 || s.any { it !in '0'..'9' }) return null
        val value = s.toIntOrNull() ?: return null
        return value.takeIf { it in 1..MAX_CUSTOM_TENDER }
    }

    /** Greedy INR note/coin breakdown, largest first. Empty for amounts ≤ 0. */
    fun breakdown(amount: Int): List<Int> {
        if (amount <= 0) return emptyList()
        val out = ArrayList<Int>()
        var left = amount
        for (d in DENOMINATIONS) {
            while (left >= d) {
                out += d
                left -= d
            }
        }
        return out
    }
}
