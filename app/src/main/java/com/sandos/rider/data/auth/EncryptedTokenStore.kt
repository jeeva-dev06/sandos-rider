package com.sandos.rider.data.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.sandos.rider.data.api.AuthTokens
import com.sandos.rider.data.api.RiderJson
import com.sandos.rider.data.api.RiderProfile
import kotlinx.serialization.KSerializer

/**
 * [TokenStore] backed by EncryptedSharedPreferences (AES-256 keys in the Android Keystore).
 *
 * If the encrypted file or its keyset is corrupt (e.g. after a backup restore onto another device) the file is
 * deleted and recreated once; if that still fails the session is kept in memory only, so the rider simply has to
 * log in again on the next cold start instead of the app crashing.
 */
class EncryptedTokenStore(context: Context) : TokenStore {

    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences? = openPrefs()
    private val memory = InMemoryTokenStore()

    @Volatile private var cachedTokens: AuthTokens? = null
    @Volatile private var cachedRider: RiderProfile? = null
    @Volatile private var loaded = false
    private val lock = Any()

    override fun tokens(): AuthTokens? {
        ensureLoaded()
        return cachedTokens
    }

    override fun saveTokens(tokens: AuthTokens) {
        synchronized(lock) {
            cachedTokens = tokens
            loaded = true
            val p = prefs ?: return memory.saveTokens(tokens)
            write(p) { putString(KEY_TOKENS, RiderJson.encodeToString(AuthTokens.serializer(), tokens)) }
        }
    }

    override fun rider(): RiderProfile? {
        ensureLoaded()
        return cachedRider
    }

    override fun saveRider(rider: RiderProfile) {
        synchronized(lock) {
            cachedRider = rider
            loaded = true
            val p = prefs ?: return memory.saveRider(rider)
            write(p) { putString(KEY_RIDER, RiderJson.encodeToString(RiderProfile.serializer(), rider)) }
        }
    }

    override fun isDemoSession(): Boolean {
        val p = prefs ?: return memory.isDemoSession()
        return try {
            p.getBoolean(KEY_DEMO, false)
        } catch (e: Exception) {
            false
        }
    }

    override fun setDemoSession(demo: Boolean) {
        val p = prefs ?: return memory.setDemoSession(demo)
        write(p) { putBoolean(KEY_DEMO, demo) }
    }

    override fun clear() {
        synchronized(lock) {
            cachedTokens = null
            cachedRider = null
            loaded = true
            memory.clear()
            prefs?.let { p -> write(p) { clear() } }
        }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val p = prefs
            if (p == null) {
                cachedTokens = memory.tokens()
                cachedRider = memory.rider()
            } else {
                cachedTokens = read(p, KEY_TOKENS, AuthTokens.serializer())
                cachedRider = read(p, KEY_RIDER, RiderProfile.serializer())
            }
            loaded = true
        }
    }

    private fun <T> read(p: SharedPreferences, key: String, serializer: KSerializer<T>): T? = try {
        p.getString(key, null)?.let { RiderJson.decodeFromString(serializer, it) }
    } catch (e: Exception) {
        Log.w(TAG, "Discarding unreadable session entry '$key'", e)
        null
    }

    private inline fun write(p: SharedPreferences, block: SharedPreferences.Editor.() -> Unit) {
        try {
            p.edit().apply(block).apply()
        } catch (e: Exception) {
            Log.w(TAG, "Could not persist session", e)
        }
    }

    private fun openPrefs(): SharedPreferences? = try {
        createEncryptedPrefs()
    } catch (first: Exception) {
        Log.w(TAG, "Encrypted session store unreadable, recreating", first)
        try {
            appContext.deleteSharedPreferences(PREFS_NAME)
            createEncryptedPrefs()
        } catch (second: Exception) {
            Log.e(TAG, "Encrypted session store unavailable, keeping session in memory", second)
            null
        }
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private companion object {
        const val TAG = "EncryptedTokenStore"
        const val PREFS_NAME = "sandos_rider_secure"
        const val KEY_TOKENS = "auth_tokens"
        const val KEY_RIDER = "rider_profile"
        const val KEY_DEMO = "demo_session"
    }
}
