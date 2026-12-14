package com.sandos.rider.data.auth

import com.sandos.rider.data.api.AuthTokens
import com.sandos.rider.data.api.RiderProfile
import kotlin.concurrent.Volatile

/** Session storage. App: EncryptedSharedPreferences ([EncryptedTokenStore]). Tests: [InMemoryTokenStore]. */
interface TokenStore {
    fun tokens(): AuthTokens?
    fun saveTokens(tokens: AuthTokens)
    fun rider(): RiderProfile?
    fun saveRider(rider: RiderProfile)
    fun isDemoSession(): Boolean
    fun setDemoSession(demo: Boolean)
    fun clear()
}

class InMemoryTokenStore : TokenStore {
    @Volatile private var tokens: AuthTokens? = null
    @Volatile private var rider: RiderProfile? = null
    @Volatile private var demo = false
    override fun tokens() = tokens
    override fun saveTokens(tokens: AuthTokens) { this.tokens = tokens }
    override fun rider() = rider
    override fun saveRider(rider: RiderProfile) { this.rider = rider }
    override fun isDemoSession() = demo
    override fun setDemoSession(demo: Boolean) { this.demo = demo }
    override fun clear() { tokens = null; rider = null; demo = false }
}
