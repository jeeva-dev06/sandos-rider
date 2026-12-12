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
 */
interface RiderRepository {
    val isDemo: Boolean

    /** Hot stream of realtime dispatch / KDS events. Collect while logged in. */
    val events: Flow<RiderEvent>

    suspend fun requestOtp(phone: String): RiderResult<Unit>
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
}
