package com.sandos.rider.domain

import com.sandos.rider.data.api.DayEarning
import com.sandos.rider.data.api.Earnings
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Progress toward the rider's personal daily net earnings goal. */
data class DailyGoalProgress(
    val targetNet: Int,
    val currentNet: Int,
    val remainingNet: Int,
    val fraction: Float,
    val avgNetPerTrip: Int,
    val estimatedTripsLeft: Int,
    val reached: Boolean,
)

/** Per-day breakdown shown when a rider taps a bar in the 7-day chart. */
data class DayDetailStats(
    val dayLabel: String,
    val dateIso: String,
    val trips: Int,
    val gross: Int,
    val estFuel: Int,
    val net: Int,
    val tips: Int,
)

/** Pure arithmetic for daily earnings goal ring and interactive 7-day chart day details. */
object DailyGoalCalculator {
    const val DEFAULT_DAILY_GOAL = 800
    const val MIN_DAILY_GOAL = 200
    const val MAX_DAILY_GOAL = 5000
    const val FALLBACK_AVG_NET_PER_TRIP = 65
    private const val FALLBACK_AVG_KM_PER_TRIP = 3.2

    fun computeGoal(
        currentNet: Int,
        todayTrips: Int,
        targetNet: Int,
    ): DailyGoalProgress {
        val target = targetNet.coerceIn(MIN_DAILY_GOAL, MAX_DAILY_GOAL)
        val net = currentNet.coerceAtLeast(0)
        val remaining = (target - net).coerceAtLeast(0)
        val fraction = (net.toFloat() / target.toFloat()).coerceIn(0f, 1f)
        val avgPerTrip = if (todayTrips > 0 && net > 0) {
            (net.toDouble() / todayTrips).roundToInt().coerceAtLeast(1)
        } else {
            FALLBACK_AVG_NET_PER_TRIP
        }
        val tripsLeft = if (remaining <= 0) 0 else ceil(remaining.toDouble() / avgPerTrip).toInt().coerceAtLeast(1)
        return DailyGoalProgress(
            targetNet = target,
            currentNet = net,
            remainingNet = remaining,
            fraction = fraction,
            avgNetPerTrip = avgPerTrip,
            estimatedTripsLeft = tripsLeft,
            reached = remaining == 0,
        )
    }

    fun dayStats(
        day: DayEarning,
        earnings: Earnings,
        fuelRatePerKm: Double,
    ): DayDetailStats {
        val gross = day.amount.coerceAtLeast(0)
        val weekTrips = earnings.week.sumOf { it.trips }.coerceAtLeast(1)
        val avgKmPerTrip = if (earnings.kmRiddenWeek > 0.0) {
            earnings.kmRiddenWeek / weekTrips
        } else {
            FALLBACK_AVG_KM_PER_TRIP
        }
        val estKm = day.trips.coerceAtLeast(0) * avgKmPerTrip
        val netProfit = NetProfitCalculator.compute(gross, estKm, fuelRatePerKm)
        val weekTotal = earnings.week.sumOf { it.amount }.coerceAtLeast(1)
        val estTips = if (earnings.weekBreakdown.tips > 0) {
            ((gross.toDouble() / weekTotal) * earnings.weekBreakdown.tips).roundToInt()
        } else {
            0
        }
        return DayDetailStats(
            dayLabel = day.dayLabel,
            dateIso = day.dateIso,
            trips = day.trips.coerceAtLeast(0),
            gross = gross,
            estFuel = netProfit.fuelCost,
            net = netProfit.net,
            tips = estTips,
        )
    }
}
