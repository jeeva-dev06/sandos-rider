package com.sandos.rider.domain

import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.MonthlyStatement
import kotlin.math.abs

/** Gross earnings minus the rider's estimated fuel cost. Money in whole rupees. */
data class NetProfit(
    val gross: Int,
    val kmRidden: Double,
    val fuelRatePerKm: Double,
    val fuelCost: Int,
    val net: Int,
    /** fuelCost / gross; 0 when gross ≤ 0. */
    val fuelCostRatio: Float,
    /** Net rupees per online hour (rounded half-up); null when no online minutes are known. */
    val netPerHour: Int?,
)

/** "Fuel-aware" take-home maths for the earnings card and the monthly statement. Pure and total. */
object NetProfitCalculator {
    const val DEFAULT_FUEL_RATE = 2.5
    const val MAX_FUEL_RATE = 50.0

    private val RATE_PATTERN = Regex("""^(\d+(\.\d*)?|\.\d+)$""")

    /** fuelCost = round-half-up(km × rate). Negative / non-finite inputs are clamped to 0. Net may be negative. */
    fun compute(gross: Int, kmRidden: Double, fuelRatePerKm: Double, onlineMinutes: Int = 0): NetProfit {
        val g = gross.coerceAtLeast(0)
        val km = nonNegative(kmRidden)
        val rate = nonNegative(fuelRatePerKm)
        val fuelCost = multiplyRoundHalfUp(km, rate)
        val net = (g.toLong() - fuelCost).toIntClamped()
        val ratio = if (g <= 0) 0f else (fuelCost.toDouble() / g).toFloat()
        val perHour = if (onlineMinutes <= 0) {
            null
        } else {
            divideRoundHalfUp(net.toLong() * 60L, onlineMinutes.toLong())
        }
        return NetProfit(
            gross = g,
            kmRidden = km,
            fuelRatePerKm = rate,
            fuelCost = fuelCost,
            net = net,
            fuelCostRatio = ratio,
            netPerHour = perHour,
        )
    }

    fun today(earnings: Earnings, fuelRatePerKm: Double): NetProfit =
        compute(earnings.todayEarnings, earnings.kmRiddenToday, fuelRatePerKm, earnings.onlineMinutesToday)

    /** Week gross = sum of the per-day amounts, falling back to weekBreakdown.total when the days are empty / zero. */
    fun week(earnings: Earnings, fuelRatePerKm: Double): NetProfit {
        val daySum = earnings.week.sumOf { it.amount.toLong().coerceAtLeast(0L) }.toIntClamped()
        val gross = if (daySum > 0) daySum else earnings.weekBreakdown.total
        return compute(gross, earnings.kmRiddenWeek, fuelRatePerKm, earnings.onlineMinutesWeek)
    }

    /**
     * Recomputes estimatedFuelCost / netTakeHome with the rider's own rate. An unusable rate (≤ 0, > MAX, NaN)
     * falls back to the statement's rate, then to [DEFAULT_FUEL_RATE].
     */
    fun applyToStatement(statement: MonthlyStatement, fuelRatePerKm: Double): MonthlyStatement {
        val rate = when {
            isUsableRate(fuelRatePerKm) -> fuelRatePerKm
            isUsableRate(statement.fuelRatePerKm) -> statement.fuelRatePerKm
            else -> DEFAULT_FUEL_RATE
        }
        val p = compute(statement.grossEarnings, statement.kmRidden, rate)
        return statement.copy(fuelRatePerKm = rate, estimatedFuelCost = p.fuelCost, netTakeHome = p.net)
    }

    /** Parses "2.5", "2,5", " 3 "; null unless 0 < rate ≤ [MAX_FUEL_RATE]. */
    fun sanitizeRate(input: String): Double? {
        val s = input.trim().replace(',', '.')
        if (s.isEmpty() || s.length > 10 || !RATE_PATTERN.matches(s)) return null
        val value = s.toDoubleOrNull() ?: return null
        return value.takeIf { isUsableRate(it) }
    }

    // ------------------------------------------------------------------ exact decimal helpers

    private fun isUsableRate(rate: Double): Boolean = rate.isFinite() && rate > 0.0 && rate <= MAX_FUEL_RATE

    private fun nonNegative(v: Double): Double = if (v.isFinite() && v > 0.0) v else 0.0

    /** Exact base-10 decimal multiplication + half-up rounding without JVM BigDecimal. */
    private fun multiplyRoundHalfUp(a: Double, b: Double): Int {
        if (a <= 0.0 || b <= 0.0) return 0
        val approx = a * b
        if (!approx.isFinite() || approx >= Int.MAX_VALUE.toDouble() - 0.5) return Int.MAX_VALUE

        val (dA, scaleA) = parseDecimal(a)
        val (dB, scaleB) = parseDecimal(b)
        val totalScale = scaleA + scaleB
        if (dA.isEmpty() || dB.isEmpty()) return 0

        // Multiply reversed-digit arrays cleanly in base 10.
        val prod = IntArray(dA.size + dB.size)
        for (i in dA.indices) {
            val da = dA[i]
            var carry = 0
            for (j in dB.indices) {
                val sum = prod[i + j] + da * dB[j] + carry
                prod[i + j] = sum % 10
                carry = sum / 10
            }
            if (carry > 0) prod[i + dB.size] += carry
        }

        // Convert digits at indices >= totalScale into an integer (saturating safely at Int.MAX_VALUE).
        var integer = 0L
        for (k in prod.lastIndex downTo totalScale.coerceAtLeast(0)) {
            if (k >= prod.size) continue
            integer = integer * 10L + prod[k]
            if (integer >= Int.MAX_VALUE) return Int.MAX_VALUE
        }

        // Half-up check on the first fractional digit (`totalScale - 1`).
        val roundUp = if (totalScale > 0 && totalScale - 1 < prod.size) {
            prod[totalScale - 1] >= 5
        } else {
            false
        }
        val finalVal = if (roundUp) integer + 1L else integer
        return finalVal.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /** Parses `d.toString()` into reversed decimal digits `[lsd..msd]` plus decimal scale (places after `.`). */
    private fun parseDecimal(d: Double): Pair<IntArray, Int> {
        val raw = d.toString().uppercase()
        val parts = raw.split('E')
        val mantissaStr = parts[0]
        val exp = if (parts.size > 1) parts[1].toIntOrNull() ?: 0 else 0
        val dotIdx = mantissaStr.indexOf('.')
        val fracDigits = if (dotIdx >= 0) mantissaStr.length - dotIdx - 1 else 0
        val scale = fracDigits - exp
        val clean = mantissaStr.replace(".", "").trimStart('0')
        if (clean.isEmpty()) return intArrayOf(0) to 0

        val trailingZerosNeeded = if (scale < 0) -scale else 0
        val effectiveScale = if (scale < 0) 0 else scale
        val reversed = IntArray(clean.length + trailingZerosNeeded)
        for (i in clean.indices) {
            val ch = clean[clean.lastIndex - i]
            reversed[trailingZerosNeeded + i] = if (ch in '0'..'9') ch - '0' else 0
        }
        return reversed to effectiveScale
    }

    private fun divideRoundHalfUp(numerator: Long, denominator: Long): Int {
        if (denominator <= 0L) return 0
        val q = numerator / denominator
        val rem = abs(numerator % denominator)
        val adjusted = if (rem * 2L >= denominator) {
            q + if (numerator >= 0L) 1L else -1L
        } else {
            q
        }
        return adjusted.toIntClamped()
    }

    private fun Long.toIntClamped(): Int = coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}
