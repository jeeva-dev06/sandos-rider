package com.sandos.rider.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sandos.rider.i18n.Lang
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.riderSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "sandos_rider_settings")

/** [SettingsRepository] persisted with Jetpack DataStore (`sandos_rider_settings`). */
class DataStoreSettingsRepository(context: Context) : SettingsRepository {

    private val store: DataStore<Preferences> = context.applicationContext.riderSettingsStore

    override val settings: Flow<AppSettings> = store.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { it.toSettings() }
        .distinctUntilChanged()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs[KEY_LANG] = next.lang.code
            prefs[KEY_DARK_MODE] = next.darkMode
            prefs[KEY_DEMO_MODE] = next.demoMode
            prefs[KEY_SERVER_URL] = next.serverUrl.trim()
            prefs[KEY_HEADING_HOME] = next.headingHomeEnabled
            prefs[KEY_HOME_AREA] = next.homeAreaName.trim()
            if (next.homeLat != null && next.homeLng != null) {
                prefs[KEY_HOME_LAT] = next.homeLat
                prefs[KEY_HOME_LNG] = next.homeLng
            } else {
                prefs.remove(KEY_HOME_LAT)
                prefs.remove(KEY_HOME_LNG)
            }
            prefs[KEY_RAIN_GLOVE] = next.rainGloveMode
            prefs[KEY_VOICE_CUES] = next.voiceCues
            prefs[KEY_FUEL_RATE] = next.fuelRatePerKm
            prefs[KEY_DAILY_GOAL] = next.dailyGoalNet
            prefs[KEY_AUTO_SUNLIGHT] = next.autoSunlightMode
            prefs[KEY_KEEP_SCREEN_ON] = next.keepScreenOnActive
            prefs[KEY_DEV_ROUTE_SIMULATOR] = next.devRouteSimulator
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            lang = if (this[KEY_LANG] == Lang.TA.code) Lang.TA else Lang.EN,
            darkMode = this[KEY_DARK_MODE] ?: defaults.darkMode,
            demoMode = this[KEY_DEMO_MODE] ?: defaults.demoMode,
            serverUrl = this[KEY_SERVER_URL] ?: defaults.serverUrl,
            headingHomeEnabled = this[KEY_HEADING_HOME] ?: defaults.headingHomeEnabled,
            homeAreaName = this[KEY_HOME_AREA] ?: defaults.homeAreaName,
            homeLat = this[KEY_HOME_LAT],
            homeLng = this[KEY_HOME_LNG],
            rainGloveMode = this[KEY_RAIN_GLOVE] ?: defaults.rainGloveMode,
            voiceCues = this[KEY_VOICE_CUES] ?: defaults.voiceCues,
            fuelRatePerKm = this[KEY_FUEL_RATE] ?: defaults.fuelRatePerKm,
            dailyGoalNet = this[KEY_DAILY_GOAL] ?: defaults.dailyGoalNet,
            autoSunlightMode = this[KEY_AUTO_SUNLIGHT] ?: defaults.autoSunlightMode,
            keepScreenOnActive = this[KEY_KEEP_SCREEN_ON] ?: defaults.keepScreenOnActive,
            devRouteSimulator = this[KEY_DEV_ROUTE_SIMULATOR] ?: defaults.devRouteSimulator,
        )
    }

    private companion object {
        val KEY_LANG = stringPreferencesKey("lang")
        val KEY_DARK_MODE = booleanPreferencesKey("dark_mode")
        val KEY_DEMO_MODE = booleanPreferencesKey("demo_mode")
        val KEY_SERVER_URL = stringPreferencesKey("server_url")
        val KEY_HEADING_HOME = booleanPreferencesKey("heading_home")
        val KEY_HOME_AREA = stringPreferencesKey("home_area")
        val KEY_HOME_LAT = doublePreferencesKey("home_lat")
        val KEY_HOME_LNG = doublePreferencesKey("home_lng")
        val KEY_RAIN_GLOVE = booleanPreferencesKey("rain_glove_mode")
        val KEY_VOICE_CUES = booleanPreferencesKey("voice_cues")
        val KEY_FUEL_RATE = doublePreferencesKey("fuel_rate_per_km")
        val KEY_DAILY_GOAL = intPreferencesKey("daily_goal_net")
        val KEY_AUTO_SUNLIGHT = booleanPreferencesKey("auto_sunlight_mode")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on_active")
        val KEY_DEV_ROUTE_SIMULATOR = booleanPreferencesKey("dev_route_simulator")
    }
}
