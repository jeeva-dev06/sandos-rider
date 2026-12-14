package com.sandos.rider.data.prefs

import com.sandos.rider.i18n.Lang
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class AppSettings(
    val lang: Lang = Lang.EN,
    val darkMode: Boolean = true,
    val demoMode: Boolean = false,
    /** Empty = use BuildConfig.DEFAULT_API_URL. */
    val serverUrl: String = "",
    // ---- v1.1 shift preferences (persisted across launches)
    val headingHomeEnabled: Boolean = false,
    val homeAreaName: String = "",
    val homeLat: Double? = null,
    val homeLng: Double? = null,
    val rainGloveMode: Boolean = false,
    val voiceCues: Boolean = true,
    /** Editable fuel cost used for Net Take-Home Profit (₹ per km). */
    val fuelRatePerKm: Double = 2.5,
    // ---- v2.0 cockpit preferences
    val dailyGoalNet: Int = 800,
    val autoSunlightMode: Boolean = false,
    val keepScreenOnActive: Boolean = true,
    // ---- v2.2.1 developer tools
    /** Dev Route Simulator (Test GPS): drives a simulated rider along the real road route. Off for real riders. */
    val devRouteSimulator: Boolean = false,
)

/** Persisted app preferences (DataStore in the app, in-memory in tests/previews). */
interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

class InMemorySettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<AppSettings> = state
    override suspend fun update(transform: (AppSettings) -> AppSettings) = state.update(transform)
}
