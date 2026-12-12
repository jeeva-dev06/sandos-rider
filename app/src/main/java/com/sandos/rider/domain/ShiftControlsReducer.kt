package com.sandos.rider.domain

import com.sandos.rider.data.api.BreakReason
import com.sandos.rider.data.api.ShiftControlsState
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.location.AdaptiveLocationPolicy

data class HomeAreaPreset(val name: String, val nameTa: String, val lat: Double, val lng: Double)

enum class ShiftError { ALREADY_ON_BREAK, NOT_ON_BREAK, BREAK_LIMIT_REACHED, ACTIVE_ORDER, HOME_AREA_MISSING }

sealed interface ShiftResult {
    val state: ShiftControlsState
    data class Ok(override val state: ShiftControlsState) : ShiftResult
    data class Rejected(val error: ShiftError, override val state: ShiftControlsState) : ShiftResult
}

/** Pure rules for the penalty-free break, heading-home filter and persisted shift toggles. */
object ShiftControlsReducer {
    const val BREAK_MINUTES = 15
    const val MAX_BREAKS_PER_DAY = 3

    val HOME_AREA_PRESETS: List<HomeAreaPreset> = listOf(
        HomeAreaPreset("Tambaram", "தாம்பரம்", 12.9249, 80.1000),
        HomeAreaPreset("Velachery", "வேளச்சேரி", 12.9815, 80.2180),
        HomeAreaPreset("Porur", "போரூர்", 13.0382, 80.1565),
        HomeAreaPreset("Medavakkam", "மேடவாக்கம்", 12.9171, 80.1923),
        HomeAreaPreset("Sholinganallur", "சோழிங்கநல்லூர்", 12.9010, 80.2279),
    )

    fun startBreak(state: ShiftControlsState, reason: BreakReason, nowMs: Long, hasActiveOrder: Boolean): ShiftResult = when {
        state.isOnBreak -> ShiftResult.Rejected(ShiftError.ALREADY_ON_BREAK, state)
        hasActiveOrder -> ShiftResult.Rejected(ShiftError.ACTIVE_ORDER, state)
        state.breaksUsedToday >= MAX_BREAKS_PER_DAY -> ShiftResult.Rejected(ShiftError.BREAK_LIMIT_REACHED, state)
        else -> ShiftResult.Ok(
            state.copy(
                isOnBreak = true,
                breakEndsAtEpochMs = nowMs + BREAK_MINUTES * 60_000L,
                breakReason = reason,
                breaksUsedToday = state.breaksUsedToday + 1,
            ),
        )
    }

    fun endBreak(state: ShiftControlsState): ShiftResult =
        if (!state.isOnBreak) ShiftResult.Rejected(ShiftError.NOT_ON_BREAK, state) else ShiftResult.Ok(cleared(state))

    /** Auto-ends a break whose time is up. */
    fun tick(state: ShiftControlsState, nowMs: Long): ShiftControlsState {
        if (!state.isOnBreak) return state
        val end = state.breakEndsAtEpochMs ?: return cleared(state)
        return if (nowMs >= end) cleared(state) else state
    }

    fun breakSecondsLeft(state: ShiftControlsState, nowMs: Long): Int {
        if (!state.isOnBreak) return 0
        val end = state.breakEndsAtEpochMs ?: return 0
        val ms = end - nowMs
        if (ms <= 0) return 0
        return ((ms + 999) / 1000).toInt()
    }

    fun suppressesOffers(state: ShiftControlsState, nowMs: Long): Boolean = breakSecondsLeft(state, nowMs) > 0

    fun isStreakProtected(state: ShiftControlsState, nowMs: Long): Boolean = suppressesOffers(state, nowMs)

    fun setHeadingHome(state: ShiftControlsState, enabled: Boolean): ShiftResult =
        if (enabled && state.homeAreaName.isBlank()) ShiftResult.Rejected(ShiftError.HOME_AREA_MISSING, state)
        else ShiftResult.Ok(state.copy(headingHomeEnabled = enabled))

    fun setHomeArea(state: ShiftControlsState, name: String, lat: Double?, lng: Double?): ShiftControlsState {
        val trimmed = name.trim()
        val preset = HOME_AREA_PRESETS.firstOrNull {
            it.name.equals(trimmed, ignoreCase = true) || it.nameTa == trimmed
        }
        val useLat = lat ?: preset?.lat
        val useLng = lng ?: preset?.lng
        return state.copy(homeAreaName = trimmed, homeLat = useLat, homeLng = useLng)
    }

    /** True if the filter is off / home unknown, else the drop is closer to home than the branch is. */
    fun isTowardsHome(
        state: ShiftControlsState,
        branchLat: Double, branchLng: Double,
        dropLat: Double, dropLng: Double,
    ): Boolean {
        if (!state.headingHomeEnabled) return true
        val hLat = state.homeLat ?: return true
        val hLng = state.homeLng ?: return true
        val fromBranch = AdaptiveLocationPolicy.distanceMeters(branchLat, branchLng, hLat, hLng)
        val fromDrop = AdaptiveLocationPolicy.distanceMeters(dropLat, dropLng, hLat, hLng)
        return fromDrop < fromBranch
    }

    fun fromSettings(settings: AppSettings, previous: ShiftControlsState = ShiftControlsState()): ShiftControlsState =
        previous.copy(
            headingHomeEnabled = settings.headingHomeEnabled,
            homeAreaName = settings.homeAreaName,
            homeLat = settings.homeLat,
            homeLng = settings.homeLng,
            rainGloveModeEnabled = settings.rainGloveMode,
            voiceCuesEnabled = settings.voiceCues,
        )

    fun toSettings(state: ShiftControlsState, settings: AppSettings): AppSettings = settings.copy(
        headingHomeEnabled = state.headingHomeEnabled,
        homeAreaName = state.homeAreaName,
        homeLat = state.homeLat,
        homeLng = state.homeLng,
        rainGloveMode = state.rainGloveModeEnabled,
        voiceCues = state.voiceCuesEnabled,
    )

    private fun cleared(state: ShiftControlsState) =
        state.copy(isOnBreak = false, breakEndsAtEpochMs = null, breakReason = null)
}
