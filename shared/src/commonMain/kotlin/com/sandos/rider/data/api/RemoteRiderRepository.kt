package com.sandos.rider.data.api

import com.sandos.rider.data.auth.TokenStore
import com.sandos.rider.domain.percentEncodeQueryValue
import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn

/**
 * Cross-platform [RiderRepository] talking to sandos-backend v4.4 / v4.5 over Ktor HTTP + WebSockets.
 * Preserves 100% of the 32 REST endpoints and `/ws/rider` realtime frame contracts.
 */
class RemoteRiderRepository(
    baseUrl: String,
    private val tokenStore: TokenStore,
    onSessionExpired: () -> Unit,
    debugLogging: Boolean,
    /** Null = the platform engine; tests pass a mock engine that answers like sandos-backend. */
    engine: HttpClientEngine? = null,
) : RiderRepository {

    override val isDemo: Boolean = false

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val normalizedBaseUrl = RiderNetwork.normalizeBaseUrl(baseUrl)
    private val client = RiderNetwork.httpClient(debugLogging, engine)
    private val http = RiderHttpSession(normalizedBaseUrl, client, tokenStore, onSessionExpired)
    private val socket = RiderSocket(client, normalizedBaseUrl) { tokenStore.tokens()?.accessToken }

    override val events: Flow<RiderEvent> =
        socket.events().shareIn(repositoryScope, SharingStarted.WhileSubscribed(5_000))

    /** The server this repository talks to (normalised, trailing slash). */
    val serverUrl: String get() = normalizedBaseUrl

    // ------------------------------------------------------------ auth

    override suspend fun requestOtp(phone: String): RiderResult<OtpRequestResponse> =
        safeApiCall(OtpRequestResponse()) { http.post("api/v1/rider/auth/otp/request", OtpRequest(phone)) }

    override suspend fun verifyOtp(phone: String, otp: String): RiderResult<LoginResponse> =
        safeApiCall<LoginResponse> { http.post("api/v1/rider/auth/otp/verify", OtpVerifyRequest(phone, otp)) }
            .persistSession()

    override suspend fun staffLogin(staffCode: String, pin: String): RiderResult<LoginResponse> =
        safeApiCall<LoginResponse> { http.post("api/v1/rider/auth/login", StaffLoginRequest(staffCode, pin)) }
            .persistSession()

    override suspend fun profile(): RiderResult<RiderProfile> =
        safeApiCall<RiderProfile> { http.get("api/v1/rider/me") }
            .onSuccess { tokenStore.saveRider(it) }

    // ------------------------------------------------------------ duty & dispatch

    override suspend fun setDuty(online: Boolean, branchId: String): RiderResult<DutyState> =
        safeApiCall { http.post("api/v1/rider/duty", DutyRequest(online, branchId)) }

    override suspend fun activeOrders(): RiderResult<List<RiderOrder>> =
        safeApiCall { http.get("api/v1/rider/orders/active") }

    override suspend fun availableOrders(): RiderResult<List<DispatchOffer>> =
        safeApiCall { http.get("api/v1/rider/orders/available") }

    override suspend fun accept(orderId: String): RiderResult<RiderOrder> =
        safeApiCall { http.postEmpty("api/v1/rider/orders/${enc(orderId)}/accept") }

    override suspend fun reject(orderId: String, reason: RejectReason): RiderResult<Unit> =
        safeApiCall(Unit) { http.post("api/v1/rider/orders/${enc(orderId)}/reject", RejectRequest(reason)) }

    // ------------------------------------------------------------ delivery lifecycle

    override suspend fun pickup(orderId: String, request: PickupRequest): RiderResult<RiderOrder> =
        safeApiCall { http.post("api/v1/rider/orders/${enc(orderId)}/pickup", request) }

    override suspend fun arrived(orderId: String, request: ArrivedRequest): RiderResult<RiderOrder> =
        safeApiCall { http.post("api/v1/rider/orders/${enc(orderId)}/arrived", request) }

    override suspend fun deliver(orderId: String, request: DeliverRequest): RiderResult<RiderOrder> =
        safeApiCall { http.post("api/v1/rider/orders/${enc(orderId)}/deliver", request) }

    override suspend fun sendQuickMessage(orderId: String, request: QuickMessageRequest): RiderResult<Unit> =
        safeApiCall(Unit) { http.post("api/v1/rider/orders/${enc(orderId)}/message", request) }

    // ------------------------------------------------------------ telemetry, cash, earnings

    override suspend fun sendLocation(ping: LocationPing): RiderResult<Unit> =
        safeApiCall(Unit) { http.post("api/v1/rider/location", ping) }

    override suspend fun cashShift(): RiderResult<CashShift> =
        safeApiCall { http.get("api/v1/rider/cash-shift") }

    override suspend fun earnings(): RiderResult<Earnings> =
        safeApiCall { http.get("api/v1/rider/earnings") }

    // ------------------------------------------------------------ v1.1 (backend v4.4)

    override suspend fun acceptBatch(offer: DispatchOffer): RiderResult<List<RiderOrder>> =
        if (offer.isBatch) safeApiCall { http.postEmpty("api/v1/rider/offers/${enc(offer.offerId)}/accept-batch") }
        else super.acceptBatch(offer)

    override suspend fun arrivedAtKitchen(orderId: String, request: KitchenArrivalRequest): RiderResult<RiderOrder> =
        safeApiCall { http.post("api/v1/rider/orders/${enc(orderId)}/at-kitchen", request) }

    override suspend fun gateNotes(buildingKey: String): RiderResult<List<GateNote>> =
        safeApiCall { http.get("api/v1/rider/gate-notes?building_key=${enc(buildingKey)}") }

    override suspend fun submitGateNote(submit: GateNoteSubmit): RiderResult<GateNote> =
        safeApiCall { http.post("api/v1/rider/gate-notes", submit) }

    override suspend fun closeUnreachable(orderId: String, audit: UnreachableAudit): RiderResult<RiderOrder> =
        safeApiCall { http.post("api/v1/rider/orders/${enc(orderId)}/unreachable", audit) }

    override suspend fun escalate(request: ManagerEscalationRequest): RiderResult<ManagerEscalationStatus> =
        safeApiCall { http.post("api/v1/rider/escalations", request) }

    override suspend fun sos(request: SosAlertRequest): RiderResult<Unit> =
        safeApiCall(Unit) { http.post("api/v1/rider/sos", request) }

    override suspend fun requestRelay(request: BreakdownRelayRequest): RiderResult<RelayHandover> =
        safeApiCall { http.post("api/v1/rider/orders/${enc(request.orderId)}/relay", request) }

    override suspend fun relayStatus(relayId: String): RiderResult<RelayHandover> =
        safeApiCall { http.get("api/v1/rider/relays/${enc(relayId)}") }

    override suspend fun confirmRelay(relayId: String, handoverCode: String): RiderResult<RelayHandover> =
        safeApiCall { http.post("api/v1/rider/relays/${enc(relayId)}/handover", RelayConfirmRequest(handoverCode)) }

    override suspend fun startBreak(request: BreakRequest): RiderResult<BreakStatus> =
        safeApiCall { http.post("api/v1/rider/break", request) }

    override suspend fun endBreak(): RiderResult<BreakStatus> =
        safeApiCall { http.postEmpty("api/v1/rider/break/end") }

    override suspend fun setHeadingHome(request: HeadingHomeRequest): RiderResult<Unit> =
        safeApiCall(Unit) { http.post("api/v1/rider/heading-home", request) }

    override suspend fun kitchenPulse(): RiderResult<KitchenReturnPulse> =
        safeApiCall { http.get("api/v1/rider/kitchen-pulse") }

    override suspend fun monthlyStatement(month: String): RiderResult<MonthlyStatement> =
        safeApiCall { http.get("api/v1/rider/statements/monthly?month=${enc(month)}") }

    // ------------------------------------------------------------ v2.1.0 maps & doorstep UPI

    override suspend fun mapsConfig(): RiderResult<MapsConfig> =
        safeApiCall { http.get("api/v1/maps/config") }

    override suspend fun mapsRoute(request: MapsRouteRequest): RiderResult<MapsRouteResponse> =
        safeApiCall { http.post("api/v1/maps/route", request) }

    override suspend fun paymentsConfig(): RiderResult<PaymentsConfig> =
        safeApiCall { http.get("api/v1/payments/config") }

    override suspend fun doorstepQr(orderId: String): RiderResult<DoorstepQrResponse> {
        val id = backendOrderIdOrNull(orderId)
            ?: return RiderResult.Failure(RiderError.Http(422, "Order id is not a backend order"))
        return safeApiCall { http.post("api/v1/payments/razorpay/doorstep-qr", DoorstepQrRequest(id)) }
    }

    /**
     * sandos-backend's readiness probe `GET /api/v1/health/deep`: 200 once the app and its database answer, 503 while
     * the database is still waking. A server without it (404) falls back to the liveness probe `GET /health`.
     */
    override suspend fun serverReady(): RiderResult<Boolean> = try {
        val deep = http.get("api/v1/health/deep").status.value
        when {
            deep in 200..299 -> RiderResult.Success(true)
            deep == 404 -> RiderResult.Success(http.get("health").status.value in 200..299)
            else -> RiderResult.Success(false)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        RiderResult.Failure(RiderError.Network)
    }

    override suspend fun razorpayStatus(orderId: String): RiderResult<RazorpayPaymentStatus> {
        val id = backendOrderIdOrNull(orderId)
            ?: return RiderResult.Failure(RiderError.Http(422, "Order id is not a backend order"))
        return safeApiCall { http.get("api/v1/payments/razorpay/status/$id") }
    }

    /** Stops the realtime socket and drops idle HTTP connections. */
    fun close() {
        repositoryScope.cancel()
        client.close()
    }

    private fun enc(value: String): String = percentEncodeQueryValue(value)

    private fun RiderResult<LoginResponse>.persistSession(): RiderResult<LoginResponse> = onSuccess {
        tokenStore.saveTokens(it.tokens)
        tokenStore.saveRider(it.rider)
        tokenStore.setDemoSession(false)
    }
}
