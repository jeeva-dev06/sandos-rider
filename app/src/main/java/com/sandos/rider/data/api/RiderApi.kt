package com.sandos.rider.data.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit binding of the sandos-backend v4.x rider routes (see [RiderRepository]).
 * Paths are relative (no leading slash) so they resolve against the configured base URL.
 */
interface RiderApi {

    // ------------------------------------------------------------ auth

    @POST("api/v1/rider/auth/otp/request")
    suspend fun requestOtp(@Body body: OtpRequest): Response<OtpRequestResponse>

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

    // ---------------------------------------------------------------- v1.1 (backend v4.4)

    @POST("api/v1/rider/offers/{offerId}/accept-batch")
    suspend fun acceptBatch(@Path("offerId") offerId: String): Response<List<RiderOrder>>

    @POST("api/v1/rider/orders/{id}/at-kitchen")
    suspend fun arrivedAtKitchen(@Path("id") orderId: String, @Body body: KitchenArrivalRequest): Response<RiderOrder>

    @GET("api/v1/rider/gate-notes")
    suspend fun gateNotes(@Query("building_key") buildingKey: String): Response<List<GateNote>>

    @POST("api/v1/rider/gate-notes")
    suspend fun submitGateNote(@Body body: GateNoteSubmit): Response<GateNote>

    @POST("api/v1/rider/orders/{id}/unreachable")
    suspend fun closeUnreachable(@Path("id") orderId: String, @Body body: UnreachableAudit): Response<RiderOrder>

    @POST("api/v1/rider/escalations")
    suspend fun escalate(@Body body: ManagerEscalationRequest): Response<ManagerEscalationStatus>

    @POST("api/v1/rider/sos")
    suspend fun sos(@Body body: SosAlertRequest): Response<Unit>

    @POST("api/v1/rider/orders/{id}/relay")
    suspend fun requestRelay(@Path("id") orderId: String, @Body body: BreakdownRelayRequest): Response<RelayHandover>

    @GET("api/v1/rider/relays/{relayId}")
    suspend fun relayStatus(@Path("relayId") relayId: String): Response<RelayHandover>

    @POST("api/v1/rider/relays/{relayId}/handover")
    suspend fun confirmRelay(@Path("relayId") relayId: String, @Body body: RelayConfirmRequest): Response<RelayHandover>

    @POST("api/v1/rider/break")
    suspend fun startBreak(@Body body: BreakRequest): Response<BreakStatus>

    @POST("api/v1/rider/break/end")
    suspend fun endBreak(): Response<BreakStatus>

    @POST("api/v1/rider/heading-home")
    suspend fun headingHome(@Body body: HeadingHomeRequest): Response<Unit>

    @GET("api/v1/rider/kitchen-pulse")
    suspend fun kitchenPulse(): Response<KitchenReturnPulse>

    @GET("api/v1/rider/statements/monthly")
    suspend fun monthlyStatement(@Query("month") month: String): Response<MonthlyStatement>

    // ------------------------------------------------------------ v2.1.0 maps & doorstep UPI

    @GET("api/v1/maps/config")
    suspend fun mapsConfig(): Response<MapsConfig>

    @POST("api/v1/maps/route")
    suspend fun mapsRoute(@Body body: MapsRouteRequest): Response<MapsRouteResponse>

    @GET("api/v1/payments/config")
    suspend fun paymentsConfig(): Response<PaymentsConfig>

    @POST("api/v1/payments/razorpay/doorstep-qr")
    suspend fun doorstepQr(@Body body: DoorstepQrRequest): Response<DoorstepQrResponse>

    @GET("api/v1/payments/razorpay/status/{orderId}")
    suspend fun razorpayStatus(@Path("orderId") orderId: Long): Response<RazorpayPaymentStatus>
}
