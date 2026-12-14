package com.sandos.rider.domain

import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Resolves effective dark/light theme when Auto Sunlight (Chennai Noon 9:00 AM – 5:30 PM) is enabled. */
object AutoSunlightResolver {
    private const val DAY_START_MINUTES = 9 * 60
    private const val DAY_END_MINUTES = 17 * 60 + 30

    fun isDaylightWindow(hourOfDay: Int, minute: Int = 0): Boolean {
        val total = hourOfDay.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)
        return total in DAY_START_MINUTES..DAY_END_MINUTES
    }

    fun effectiveDarkMode(
        darkModeSetting: Boolean,
        autoSunlight: Boolean,
        hourOfDay: Int = currentHour(),
        minute: Int = currentMinute(),
    ): Boolean = if (autoSunlight) !isDaylightWindow(hourOfDay, minute) else darkModeSetting

    private fun currentHour(): Int =
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour

    private fun currentMinute(): Int =
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).minute
}
