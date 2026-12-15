package com.sandos.rider.data.api

import kotlinx.coroutines.flow.Flow

/**
 * Everything the rider app needs from sandos-backend v4.x. Two implementations:
 * [RemoteRiderRepository] (Retrofit + WebSocket) and [DemoRiderRepository] (in-memory Chennai OMR sandbox).
 *
 * Routes (all under the configured base URL):
 *  POST /api/v1/rider/auth/otp/request      POST /api/v1/rider/auth/otp/verify
 *  POST /api/v1/rider/auth/login (staff)    POST /api/v1/rider/auth/refresh      GET /api/v1/rider/me
 *  POST /api/v1/rider/duty                  GET  /api/v1/rider/orders/active     GET /api/v1/rider/orders/available
 *  POST /api/v1/rider/orders/{id}/accept    POST /api/v1/rider/orders/{id}/reject
 *  POST /api/v1/rider/orders/{id}/pickup    POST /api/v1/rider/orders/{id}/arrived
 *  POST /api/v1/rider/orders/{id}/deliver   POST /api/v1/rider/orders/{id}/message
 *  POST /api/v1/rider/location              GET  /api/v1/rider/cash-shift        GET /api/v1/rider/earnings
 *  WS   /ws/rider?token=<access>            (RiderEvent JSON, discriminator "type")
 *
 * v1.1 (backend v4.4):
 *  POST /api/v1/rider/offers/{offerId}/accept-batch     POST /api/v1/rider/orders/{id}/at-kitchen
 *  GET  /api/v1/rider/gate-notes?building_key=          POST /api/v1/rider/gate-notes
 *  POST /api/v1/rider/orders/{id}/unreachable           POST /api/v1/rider/escalations     POST /api/v1/rider/sos
 *  POST /api/v1/rider/orders/{id}/relay                 GET  /api/v1/rider/relays/{relayId}
 *  POST /api/v1/rider/relays/{relayId}/handover         POST /api/v1/rider/break           POST /api/v1/rider/break/end
 *  POST /api/v1/rider/heading-home                      GET  /api/v1/rider/kitchen-pulse
 *  GET  /api/v1/rider/statements/monthly?month=YYYY-MM
 *
 * v2.1.0:
 *  GET  /api/v1/maps/config                 POST /api/v1/maps/route
 *  GET  /api/v1/payments/config             POST /api/v1/payments/razorpay/doorstep-qr
 *  GET  /api/v1/payments/razorpay/status/{order_id}
 *
 * v1.1 members have default bodies (reported as unsupported) so older implementations keep compiling.
 */
interface RiderRepository {
    val isDemo: Boolean

    /** Hot stream of realtime dispatch / KDS events. Collect while logged in. */
    val events: Flow<RiderEvent>

    suspend fun requestOtp(phone: String): RiderResult<OtpRequestResponse>
    suspend fun verifyOtp(phone: String, otp: String): RiderResult<LoginResponse>
    suspend fun staffLogin(staffCode: String, pin: String): RiderResult<LoginResponse>
    suspend fun profile(): RiderResult<RiderProfile>

    suspend fun setDuty(online: Boolean, branchId: String): RiderResult<DutyState>
    suspend fun activeOrders(): RiderResult<List<RiderOrder>>
    suspend fun availableOrders(): RiderResult<List<DispatchOffer>>
    suspend fun accept(orderId: String): RiderResult<RiderOrder>
    suspend fun reject(orderId: String, reason: RejectReason): RiderResult<Unit>

    suspend fun pickup(orderId: String, request: PickupRequest): RiderResult<RiderOrder>
    suspend fun arrived(orderId: String, request: ArrivedRequest): RiderResult<RiderOrder>
    suspend fun deliver(orderId: String, request: DeliverRequest): RiderResult<RiderOrder>
    suspend fun sendQuickMessage(orderId: String, request: QuickMessageRequest): RiderResult<Unit>

    suspend fun sendLocation(ping: LocationPing): RiderResult<Unit>
    suspend fun cashShift(): RiderResult<CashShift>
    suspend fun earnings(): RiderResult<Earnings>

    // ---------------------------------------------------------------- v1.1

    /** Accepts every order of a (possibly batched) offer. Single-order offers fall back to [accept]. */
    suspend fun acceptBatch(offer: DispatchOffer): RiderResult<List<RiderOrder>> =
        when (val r = accept(offer.order.id)) {
            is RiderResult.Success -> RiderResult.Success(listOf(r.data))
            is RiderResult.Failure -> r
        }

    suspend fun arrivedAtKitchen(orderId: String, request: KitchenArrivalRequest): RiderResult<RiderOrder> = unsupported()
    suspend fun gateNotes(buildingKey: String): RiderResult<List<GateNote>> = RiderResult.Success(emptyList())
    suspend fun submitGateNote(submit: GateNoteSubmit): RiderResult<GateNote> = unsupported()
    suspend fun closeUnreachable(orderId: String, audit: UnreachableAudit): RiderResult<RiderOrder> = unsupported()
    suspend fun escalate(request: ManagerEscalationRequest): RiderResult<ManagerEscalationStatus> = unsupported()
    suspend fun sos(request: SosAlertRequest): RiderResult<Unit> = unsupported()
    suspend fun requestRelay(request: BreakdownRelayRequest): RiderResult<RelayHandover> = unsupported()
    suspend fun relayStatus(relayId: String): RiderResult<RelayHandover> = unsupported()
    suspend fun confirmRelay(relayId: String, handoverCode: String): RiderResult<RelayHandover> = unsupported()
    suspend fun startBreak(request: BreakRequest): RiderResult<BreakStatus> = unsupported()
    suspend fun endBreak(): RiderResult<BreakStatus> = unsupported()
    suspend fun setHeadingHome(request: HeadingHomeRequest): RiderResult<Unit> = unsupported()
    suspend fun kitchenPulse(): RiderResult<KitchenReturnPulse> = unsupported()
    suspend fun monthlyStatement(month: String): RiderResult<MonthlyStatement> = unsupported()

    // ---------------------------------------------------------------- v2.1.0

    suspend fun mapsConfig(): RiderResult<MapsConfig> = unsupported()
    suspend fun mapsRoute(request: MapsRouteRequest): RiderResult<MapsRouteResponse> = unsupported()
    suspend fun paymentsConfig(): RiderResult<PaymentsConfig> = unsupported()
    suspend fun doorstepQr(orderId: String): RiderResult<DoorstepQrResponse> = unsupported()
    suspend fun razorpayStatus(orderId: String): RiderResult<RazorpayPaymentStatus> = unsupported()

    // ---------------------------------------------------------------- v2.3

    /**
     * Whether the backend is up and its database answers (the cold-start wake-up probe). True by default: a server
     * that cannot be probed is treated as ready so the caller simply retries.
     */
    suspend fun serverReady(): RiderResult<Boolean> = RiderResult.Success(true)
}

private fun unsupported(): RiderResult<Nothing> =
    RiderResult.Failure(RiderError.Http(501, "Not supported by this server"))
