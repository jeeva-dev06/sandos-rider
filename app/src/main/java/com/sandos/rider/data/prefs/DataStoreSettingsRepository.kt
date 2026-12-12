package com.sandos.rider.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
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
        }
    }

    private fun Preferences.toSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            lang = if (this[KEY_LANG] == Lang.TA.code) Lang.TA else Lang.EN,
            darkMode = this[KEY_DARK_MODE] ?: defaults.darkMode,
            demoMode = this[KEY_DEMO_MODE] ?: defaults.demoMode,
            serverUrl = this[KEY_SERVER_URL] ?: defaults.serverUrl,
        )
    }

    private companion object {
        val KEY_LANG = stringPreferencesKey("lang")
        val KEY_DARK_MODE = booleanPreferencesKey("dark_mode")
        val KEY_DEMO_MODE = booleanPreferencesKey("demo_mode")
        val KEY_SERVER_URL = stringPreferencesKey("server_url")
    }
}
