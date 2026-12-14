package com.sandos.rider.domain

/** Breakdown of physical Indian currency notes and coins handed over at branch settlement. */
data class DenominationCount(
    val notes500: Int = 0,
    val notes200: Int = 0,
    val notes100: Int = 0,
    val notes50: Int = 0,
    val coins: Int = 0,
) {
    val total: Int
        get() = notes500.coerceAtLeast(0) * 500 +
            notes200.coerceAtLeast(0) * 200 +
            notes100.coerceAtLeast(0) * 100 +
            notes50.coerceAtLeast(0) * 50 +
            coins.coerceAtLeast(0)

    val noteCount: Int
        get() = notes500.coerceAtLeast(0) +
            notes200.coerceAtLeast(0) +
            notes100.coerceAtLeast(0) +
            notes50.coerceAtLeast(0)

    fun delta(expectedCash: Int): Int = total - expectedCash.coerceAtLeast(0)

    fun increment(denom: Int, by: Int = 1): DenominationCount {
        val step = by.coerceAtLeast(1)
        return when (denom) {
            500 -> copy(notes500 = (notes500 + step).coerceAtMost(999))
            200 -> copy(notes200 = (notes200 + step).coerceAtMost(999))
            100 -> copy(notes100 = (notes100 + step).coerceAtMost(999))
            50 -> copy(notes50 = (notes50 + step).coerceAtMost(999))
            1 -> copy(coins = (coins + step).coerceAtMost(9999))
            else -> this
        }
    }

    fun decrement(denom: Int, by: Int = 1): DenominationCount {
        val step = by.coerceAtLeast(1)
        return when (denom) {
            500 -> copy(notes500 = (notes500 - step).coerceAtLeast(0))
            200 -> copy(notes200 = (notes200 - step).coerceAtLeast(0))
            100 -> copy(notes100 = (notes100 - step).coerceAtLeast(0))
            50 -> copy(notes50 = (notes50 - step).coerceAtLeast(0))
            1 -> copy(coins = (coins - step).coerceAtLeast(0))
            else -> this
        }
    }

    companion object {
        /** Greedy pre-fill of notes/coins matching [amount] for quick cashier verification. */
        fun suggestForAmount(amount: Int): DenominationCount {
            var rem = amount.coerceAtLeast(0)
            val n500 = rem / 500
            rem %= 500
            val n200 = rem / 200
            rem %= 200
            val n100 = rem / 100
            rem %= 100
            val n50 = rem / 50
            rem %= 50
            return DenominationCount(
                notes500 = n500,
                notes200 = n200,
                notes100 = n100,
                notes50 = n50,
                coins = rem,
            )
        }
    }
}
