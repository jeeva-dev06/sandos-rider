package com.sandos.rider.data.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * Retrofit binding of the sandos-backend v4.x rider routes (see [RiderRepository]).
 * Paths are relative (no leading slash) so they resolve against the configured base URL.
 */
interface RiderApi {

    // ------------------------------------------------------------ auth

    @POST("api/v1/rider/auth/otp/request")
    suspend fun requestOtp(@Body body: OtpRequest): Response<Unit>

    @POST("api/v1/rider/auth/otp/verify")
    suspend fun verifyOtp(@Body body: OtpVerifyRequest): Response<LoginResponse>

    @POST("api/v1/rider/auth/login")
    suspend fun staffLogin(@Body body: StaffLoginRequest): Response<LoginResponse>

    @POST("api/v1/rider/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): Response<AuthTokens>

    @GET("api/v1/rider/me")
    suspend fun me(): Response<RiderProfile>

    // ------------------------------------------------------------ duty & dispatch

    @POST("api/v1/rider/duty")
    suspend fun setDuty(@Body body: DutyRequest): Response<DutyState>

    @GET("api/v1/rider/orders/active")
    suspend fun activeOrders(): Response<List<RiderOrder>>

    @GET("api/v1/rider/orders/available")
    suspend fun availableOrders(): Response<List<DispatchOffer>>

    @POST("api/v1/rider/orders/{id}/accept")
    suspend fun accept(@Path("id") orderId: String): Response<RiderOrder>

    @POST("api/v1/rider/orders/{id}/reject")
    suspend fun reject(@Path("id") orderId: String, @Body body: RejectRequest): Response<Unit>

    // ------------------------------------------------------------ delivery lifecycle

    @POST("api/v1/rider/orders/{id}/pickup")
    suspend fun pickup(@Path("id") orderId: String, @Body body: PickupRequest): Response<RiderOrder>

    @POST("api/v1/rider/orders/{id}/arrived")
    suspend fun arrived(@Path("id") orderId: String, @Body body: ArrivedRequest): Response<RiderOrder>

    @POST("api/v1/rider/orders/{id}/deliver")
    suspend fun deliver(@Path("id") orderId: String, @Body body: DeliverRequest): Response<RiderOrder>

    @POST("api/v1/rider/orders/{id}/message")
    suspend fun sendQuickMessage(@Path("id") orderId: String, @Body body: QuickMessageRequest): Response<Unit>

    // ------------------------------------------------------------ telemetry, cash, earnings

    @POST("api/v1/rider/location")
    suspend fun sendLocation(@Body body: LocationPing): Response<Unit>

    @GET("api/v1/rider/cash-shift")
    suspend fun cashShift(): Response<CashShift>

    @GET("api/v1/rider/earnings")
    suspend fun earnings(): Response<Earnings>
}
