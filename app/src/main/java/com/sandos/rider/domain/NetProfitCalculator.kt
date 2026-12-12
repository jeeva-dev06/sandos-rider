package com.sandos.rider.domain

import com.sandos.rider.data.api.Earnings
import com.sandos.rider.data.api.MonthlyStatement
import java.math.BigDecimal
import java.math.RoundingMode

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
        val fuelCost = roundHalfUp(BigDecimal.valueOf(km).multiply(BigDecimal.valueOf(rate)))
        val net = (g.toLong() - fuelCost).toIntClamped()
        val ratio = if (g <= 0) 0f else (fuelCost.toDouble() / g).toFloat()
        val perHour = if (onlineMinutes <= 0) {
            null
        } else {
            roundHalfUp(BigDecimal.valueOf(net.toLong() * 60L).divide(BigDecimal.valueOf(onlineMinutes.toLong()), 6, RoundingMode.HALF_UP))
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

    // ------------------------------------------------------------------ helpers

    private fun isUsableRate(rate: Double): Boolean = rate.isFinite() && rate > 0.0 && rate <= MAX_FUEL_RATE

    private fun nonNegative(v: Double): Double = if (v.isFinite() && v > 0.0) v else 0.0

    private val INT_MAX = BigDecimal.valueOf(Int.MAX_VALUE.toLong())
    private val INT_MIN = BigDecimal.valueOf(Int.MIN_VALUE.toLong())

    private fun roundHalfUp(v: BigDecimal): Int {
        val r = v.setScale(0, RoundingMode.HALF_UP)
        return when {
            r > INT_MAX -> Int.MAX_VALUE
            r < INT_MIN -> Int.MIN_VALUE
            else -> r.toInt()
        }
    }

    private fun Long.toIntClamped(): Int = coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}
