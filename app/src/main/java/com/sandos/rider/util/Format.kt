package com.sandos.rider.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** All money in the app is whole rupees (Int). Indian digit grouping: ₹1,23,456. */
object Format {
    fun rupees(amount: Int): String = (if (amount < 0) "-₹" else "₹") + indianGrouping(abs(amount.toLong()))

    fun indianGrouping(value: Long): String {
        val s = value.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val rest = s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        return "$rest,$last3"
    }

    /** 2.4 km / 850 m */
    fun distance(km: Double): String =
        if (km < 1.0) "${(km * 1000).roundToInt()} m" else String.format(Locale.US, "%.1f km", km)

    /** 0:07, 4:05, 12:00 */
    fun clock(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    /** Minutes rounded up, minimum 1 (for "Ready in 4 min"). */
    fun minutesCeil(totalSeconds: Int): Int = ((totalSeconds.coerceAtLeast(0) + 59) / 60).coerceAtLeast(1)

    /** 7:42 PM */
    fun timeOfDay(epochMs: Long): String = SimpleDateFormat("h:mm a", Locale.US).format(Date(epochMs))

    /** 12 Dec */
    fun shortDate(epochMs: Long): String = SimpleDateFormat("d MMM", Locale.US).format(Date(epochMs))
}
