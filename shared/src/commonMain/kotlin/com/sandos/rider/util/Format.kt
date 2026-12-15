package com.sandos.rider.util

import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** All money in the app is whole rupees (Int). Indian digit grouping: ₹1,23,456. */
object Format {
    private val MONTHS_SHORT = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )

    fun rupees(amount: Int): String = (if (amount < 0) "-₹" else "₹") + indianGrouping(abs(amount.toLong()))

    fun indianGrouping(value: Long): String {
        val s = value.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val rest = s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        return "$rest,$last3"
    }

    /** Formats a finite double to 1 decimal place using US dot separator (e.g., 2.4). */
    fun decimal1(value: Double): String {
        if (!value.isFinite()) return "0.0"
        val neg = value < 0.0
        val scaled = (abs(value) * 10.0 + 1e-9).roundToLong()
        val whole = scaled / 10L
        val tenths = scaled % 10L
        return if (neg && scaled > 0L) "-$whole.$tenths" else "$whole.$tenths"
    }

    /** Formats a rate cleanly up to 2 decimals without trailing zeros (e.g., 2.5 -> "2.5", 3.0 -> "3"). */
    fun decimal2Trimmed(value: Double): String {
        if (!value.isFinite()) return "0"
        val scaled = (abs(value) * 100.0 + 1e-9).roundToLong()
        val whole = scaled / 100L
        val frac = (scaled % 100L).toInt()
        val prefix = if (value < 0.0 && scaled > 0L) "-" else ""
        return when {
            frac == 0 -> "$prefix$whole"
            frac % 10 == 0 -> "$prefix$whole.${frac / 10}"
            else -> "$prefix$whole.${frac.toString().padStart(2, '0')}"
        }
    }

    /** 2.4 km / 850 m */
    fun distance(km: Double): String =
        if (km < 1.0) "${(km * 1000).roundToInt()} m" else "${decimal1(km)} km"

    /** 0:07, 4:05, 12:00 */
    fun clock(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        val mins = s / 60
        val secs = s % 60
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    /** Minutes rounded up, minimum 1 (for "Ready in 4 min"). */
    fun minutesCeil(totalSeconds: Int): Int = ((totalSeconds.coerceAtLeast(0) + 59) / 60).coerceAtLeast(1)

    /** 7:42 PM */
    fun timeOfDay(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
        val dt = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
        val hour12 = if (dt.hour % 12 == 0) 12 else dt.hour % 12
        val min = dt.minute.toString().padStart(2, '0')
        val amPm = if (dt.hour < 12) "AM" else "PM"
        return "$hour12:$min $amPm"
    }

    /**
     * A booked slot as compactly as it reads on one 360 dp line: "12:30 PM" today, "Tomorrow 12:30 PM" (EN) /
     * "நாளை 12:30 PM" (TA) the next day, else "18 Dec 12:30 PM" (EN) / "18/12 12:30 PM" (TA, no month names).
     */
    fun slot(
        slotMs: Long,
        nowMs: Long,
        tomorrow: String,
        numericDate: Boolean,
        /** An IANA zone id ("Asia/Kolkata"); null = the device's zone. */
        zoneId: String? = null,
    ): String {
        val zone = zoneId?.let { TimeZone.of(it) } ?: TimeZone.currentSystemDefault()
        val time = timeOfDay(slotMs, zone)
        val slotDate = Instant.fromEpochMilliseconds(slotMs).toLocalDateTime(zone).date
        val today = Instant.fromEpochMilliseconds(nowMs).toLocalDateTime(zone).date
        val days = today.daysUntil(slotDate)
        return when {
            days <= 0 -> time
            days == 1 -> "$tomorrow $time"
            numericDate -> "${slotDate.dayOfMonth}/${slotDate.monthNumber} $time"
            else -> "${slotDate.dayOfMonth} ${MONTHS_SHORT.getOrElse(slotDate.monthNumber - 1) { "Jan" }} $time"
        }
    }

    /** 12 Dec */
    fun shortDate(epochMs: Long): String {
        val dt = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault())
        val month = MONTHS_SHORT.getOrElse(dt.monthNumber - 1) { "Jan" }
        return "${dt.dayOfMonth} $month"
    }
}
