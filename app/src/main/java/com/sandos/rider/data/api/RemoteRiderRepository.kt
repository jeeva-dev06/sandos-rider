package com.sandos.rider.data.api

import com.sandos.rider.data.auth.TokenStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn

/**
 * Production [RiderRepository] talking to sandos-backend v4.x over Retrofit (REST) and OkHttp (WebSocket).
 *
 * Successful logins are persisted to [tokenStore] immediately so the auth interceptor and the realtime
 * socket can use the session without waiting for the caller.
 */
class RemoteRiderRepository(
    baseUrl: String,
    private val tokenStore: TokenStore,
    onSessionExpired: () -> Unit,
    debugLogging: Boolean,
) : RiderRepository {

    override val isDemo: Boolean = false

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val normalizedBaseUrl = RiderNetwork.normalizeBaseUrl(baseUrl)
    private val client = RiderNetwork.okHttpClient(normalizedBaseUrl, tokenStore, onSessionExpired, debugLogging)
    private val api: RiderApi = RiderNetwork.api(RiderNetwork.retrofit(normalizedBaseUrl, client))
    private val socket = RiderSocket(client, normalizedBaseUrl) { tokenStore.tokens()?.accessToken }

    override val events: Flow<RiderEvent> =
        socket.events().shareIn(repositoryScope, SharingStarted.WhileSubscribed(5_000))

    /** The server this repository talks to (normalised, trailing slash). */
    val serverUrl: String get() = normalizedBaseUrl

    // ------------------------------------------------------------ auth

    override suspend fun requestOtp(phone: String): RiderResult<Unit> =
        safeCall(Unit) { api.requestOtp(OtpRequest(phone)) }

    override suspend fun verifyOtp(phone: String, otp: String): RiderResult<LoginResponse> =
        safeCall { api.verifyOtp(OtpVerifyRequest(phone, otp)) }.persistSession()

    override suspend fun staffLogin(staffCode: String, pin: String): RiderResult<LoginResponse> =
        safeCall { api.staffLogin(StaffLoginRequest(staffCode, pin)) }.persistSession()

    override suspend fun profile(): RiderResult<RiderProfile> =
        safeCall { api.me() }.onSuccess { tokenStore.saveRider(it) }

    // ------------------------------------------------------------ duty & dispatch

    override suspend fun setDuty(online: Boolean, branchId: String): RiderResult<DutyState> =
        safeCall { api.setDuty(DutyRequest(online, branchId)) }

    override suspend fun activeOrders(): RiderResult<List<RiderOrder>> =
        safeCall { api.activeOrders() }

    override suspend fun availableOrders(): RiderResult<List<DispatchOffer>> =
        safeCall { api.availableOrders() }

    override suspend fun accept(orderId: String): RiderResult<RiderOrder> =
        safeCall { api.accept(orderId) }

    override suspend fun reject(orderId: String, reason: RejectReason): RiderResult<Unit> =
        safeCall(Unit) { api.reject(orderId, RejectRequest(reason)) }

    // ------------------------------------------------------------ delivery lifecycle

    override suspend fun pickup(orderId: String, request: PickupRequest): RiderResult<RiderOrder> =
        safeCall { api.pickup(orderId, request) }

    override suspend fun arrived(orderId: String, request: ArrivedRequest): RiderResult<RiderOrder> =
        safeCall { api.arrived(orderId, request) }

    override suspend fun deliver(orderId: String, request: DeliverRequest): RiderResult<RiderOrder> =
        safeCall { api.deliver(orderId, request) }

    override suspend fun sendQuickMessage(orderId: String, request: QuickMessageRequest): RiderResult<Unit> =
        safeCall(Unit) { api.sendQuickMessage(orderId, request) }

    // ------------------------------------------------------------ telemetry, cash, earnings

    override suspend fun sendLocation(ping: LocationPing): RiderResult<Unit> =
        safeCall(Unit) { api.sendLocation(ping) }

    override suspend fun cashShift(): RiderResult<CashShift> =
        safeCall { api.cashShift() }

    override suspend fun earnings(): RiderResult<Earnings> =
        safeCall { api.earnings() }

    /** Stops the realtime socket and drops idle connections, e.g. when the app switches to another repository. */
    fun close() {
        repositoryScope.cancel()
        client.connectionPool.evictAll()
    }

    private fun RiderResult<LoginResponse>.persistSession(): RiderResult<LoginResponse> = onSuccess {
        tokenStore.saveTokens(it.tokens)
        tokenStore.saveRider(it.rider)
        tokenStore.setDemoSession(false)
    }
}
