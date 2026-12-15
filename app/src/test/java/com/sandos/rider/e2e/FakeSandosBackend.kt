package com.sandos.rider.e2e

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

/**
 * A stateful stand-in for sandos-backend `main` (f98ceab) as the rider app sees it: the `/api/v1/rider/...` REST
 * endpoints answer with the backend's exact snake_case schemas (bcaf553, unless [legacyServer]) (`RiderOrderOut`, `OfferOut`, `DutyOut`,
 * `CashShiftOut`, `EarningsOut`, `LoginOut`) and follow its rules:
 *
 * - every step (at-kitchen, pickup, arrived, deliver) is deduplicated on `client_event_id`;
 * - pickup needs a checked bag and a READY kitchen; a stepped-back order (picked up, then put back to READY by a
 *   manager) is sent out again by the next pickup without a second wait pay;
 * - deliver needs the customer's PIN (a wrong PIN rolls back, so the same event id can be retried) and, for COD,
 *   exactly the amount due; the trip lands in the cash ledger and in the earnings;
 * - `POST /location` pings are recorded.
 *
 * `/ws/rider` is [FakeRiderSocket]: frames sent while it is down are lost, exactly like the real socket.
 */
class FakeSandosBackend(private val clock: () -> Long) {

    data class Call(val method: String, val path: String, val body: JsonObject?)

    enum class Phase { OFFERED, ASSIGNED, AT_KITCHEN, OUT, ARRIVED, DELIVERED, CANCELLED }

    data class Item(val id: String, val name: String, val qty: Int, val flags: List<String> = emptyList(), val note: String? = null)

    class Order(
        val id: String,
        val token: String,
        val cod: Boolean,
        val total: Int,
        val payout: Int,
        val items: List<Item>,
        val placedAt: Long,
        val promisedBy: Long,
        val pin: String,
        /** bcaf553 `order_type`: STANDARD (cooked now), SCHEDULED (a later slot) or BULK (catering). */
        val orderType: String = "STANDARD",
        /** bcaf553 `scheduled_for`: the booked slot (epoch ms); null for an order cooked now. */
        val scheduledFor: Long? = null,
        /** Not in the backend's rider view; sent only when a test opts in (forward compatibility). */
        val instructions: String? = null,
        val customerName: String = "Meena Raghavan",
        val area: String = "Perungudi",
        val dropLat: Double = 12.9606,
        val dropLng: Double = 80.2420,
        val distanceKm: Double = 4.2,
    ) {
        var phase: Phase = Phase.OFFERED
        var kitchenStatus: String = "PREPARING"
        var arrivedAtKitchenAt: Long? = null
        var pickedUpAt: Long? = null
        var arrivedDropAt: Long? = null
        var deliveredAt: Long? = null
        var paidOnline: Boolean = false
        /** bcaf553 `kitchen_queue`: ACTIVE, or UPCOMING while a scheduled order waits for its prep time. */
        var kitchenQueue: String = "ACTIVE"
        var waitPay: Int = 0
        val codDue: Int get() = if (cod && !paidOnline) total else 0
    }

    // ------------------------------------------------------------------ state

    val calls = mutableListOf<Call>()
    val pings = mutableListOf<JsonObject>()
    val orders = linkedMapOf<String, Order>()
    private val claimedEvents = mutableMapOf<String, JsonObject>()

    /**
     * An older backend (before bcaf553) that sends no `order_type`, `scheduled_for` or `kitchen_queue`: the app must
     * still recognise a pre-order by its `#P-` token.
     */
    var legacyServer: Boolean = false

    /** Every request fails like a dead network while true. */
    @Volatile var networkDown: Boolean = false

    /**
     * A sleeping free-tier host (Render): until this clock time every request, the health probes included, gets the
     * host gateway's 503 (or, with [asleepTimesOut], hangs until the client times out) instead of reaching the app.
     */
    var asleepUntil: Long = 0
    var asleepTimesOut: Boolean = false

    /** Requests that hit the sleeping host. */
    var coldHits: Int = 0
        private set

    /** Razorpay reports the doorstep QR as paid once this many status polls have been answered. */
    var upiPaidAfterPolls: Int = 2
    private var upiPolls = 0

    var duty = "OFFLINE"
    var cashInHand = 0
    var upiCollected = 0
    var prepaidCount = 0
    val ledger = mutableListOf<JsonObject>()
    var todayTrips = 0
    var todayEarnings = 0
    var todayWaitPay = 0
    val trips = mutableListOf<JsonObject>()

    val branch: JsonObject = buildJsonObject {
        put("id", "7")
        put("name", "Sandos Thoraipakkam")
        put("area", "Thoraipakkam")
        put("lat", 12.9416)
        put("lng", 80.2366)
        put("phone", "04440000000")
        put("upi_vpa", "sandos.tpk@upi")
    }

    val rider: JsonObject = buildJsonObject {
        put("id", "301")
        put("name", "Karthik S")
        put("phone", "9000000002")
        put("vehicle_type", "Bike")
        put("vehicle_number", "TN09AB1234")
        put("branch", branch)
        put("rating", 4.8)
        put("joined_on", "2025-02-01")
        put("manager_name", "Priya")
        put("manager_phone", "9000000003")
    }

    fun addOrder(order: Order): Order = order.also { orders[it.id] = it }

    fun count(method: String, pathSuffix: String): Int = calls.count { it.method == method && it.path.endsWith(pathSuffix) }

    fun stepCalls(orderId: String, step: String): List<Call> =
        calls.filter { it.method == "POST" && it.path == "/api/v1/rider/orders/$orderId/$step" }

    // ------------------------------------------------------------------ the backend's own moves

    /** The kitchen display marks the order READY. */
    fun kitchenReady(orderId: String) {
        orders.getValue(orderId).kitchenStatus = "READY"
    }

    /** A manager steps a picked-up order back to READY at the counter (the bag came back for a fix). */
    fun managerStepBack(orderId: String) {
        val o = orders.getValue(orderId)
        check(o.pickedUpAt != null) { "only a picked-up order can be stepped back" }
        o.phase = Phase.AT_KITCHEN
        o.arrivedDropAt = null
        o.kitchenStatus = "READY"
    }

    // ------------------------------------------------------------------ wire views (backend-exact)

    fun riderStatus(o: Order): String = when (o.phase) {
        Phase.OFFERED, Phase.ASSIGNED -> if (o.arrivedAtKitchenAt != null) "AT_KITCHEN" else "ASSIGNED"
        Phase.AT_KITCHEN -> "AT_KITCHEN"
        Phase.OUT -> "PICKED_UP"
        Phase.ARRIVED -> "ARRIVED_AT_DROP"
        Phase.DELIVERED -> "DELIVERED"
        Phase.CANCELLED -> "CANCELLED"
    }

    fun orderView(o: Order): JsonObject = buildJsonObject {
        put("id", o.id)
        put("order_number", o.token)
        put("status", riderStatus(o))
        put("kitchen_status", o.kitchenStatus)
        put("kitchen_stage", if (o.kitchenStatus == "READY") JsonNull else JsonPrimitive("Grilling"))
        put("kitchen_eta_sec", if (o.kitchenStatus == "READY") JsonNull else JsonPrimitive(240))
        put("branch", branch)
        putJsonObject("customer") {
            put("name", o.customerName)
            put("phone", "9000000001")
        }
        putJsonObject("drop") {
            put("line1", "14, 3rd Cross Street")
            put("apartment", "Block C, Flat 12B")
            put("landmark", "Opp. temple")
            put("area", o.area)
            put("lat", o.dropLat)
            put("lng", o.dropLng)
        }
        putJsonArray("items") {
            o.items.forEach { item ->
                addJsonObject {
                    put("id", item.id)
                    put("name", item.name)
                    put("qty", item.qty)
                    putJsonArray("flags") { item.flags.forEach { add(JsonPrimitive(it)) } }
                    put("note", item.note?.let(::JsonPrimitive) ?: JsonNull)
                }
            }
        }
        put("payment_mode", if (o.cod && !o.paidOnline) "COD" else "PREPAID")
        put("cod_amount", o.codDue)
        put("order_total", o.total)
        put("distance_km", o.distanceKm)
        put("payout", o.payout)
        putJsonArray("presets") { add(JsonPrimitive("CALL_ON_ARRIVAL")) }
        put("no_cutlery", false)
        put("contactless_allowed", false)
        put("delivery_pin_sha256", JsonNull)
        put("placed_at", o.placedAt)
        put("promised_by", o.promisedBy)
        put("picked_up_at", o.pickedUpAt.json())
        put("delivered_at", o.deliveredAt.json())
        put("arrived_at_kitchen_at", o.arrivedAtKitchenAt.json())
        put("batch_id", JsonNull)
        put("bag_color", JsonNull)
        put("building_key", "bk-${o.id}")
        put("payout_breakdown", JsonNull)
        if (!legacyServer) {
            put("order_type", o.orderType)
            put("scheduled_for", o.scheduledFor.json())
            put("kitchen_queue", o.kitchenQueue)
        }
        o.instructions?.let { put("delivery_instructions", it) }
    }

    fun offerView(o: Order): JsonObject = buildJsonObject {
        put("offer_id", "off-${o.id}")
        put("order", orderView(o))
        put("expires_in_sec", 30)
        put("pickup_distance_km", 1.1)
        put("payout_breakdown", JsonNull)
        putJsonArray("batch") {}
    }

    /** The `/ws/rider` frames the backend publishes. */
    fun offerFrame(o: Order): String = Json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("type", "offer")
        put("offer", offerView(o))
    })

    fun kitchenFrame(o: Order): String = Json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("type", "kitchen_status")
        put("order_id", o.id)
        put("kitchen_status", o.kitchenStatus)
        put("kitchen_stage", JsonNull)
        put("kitchen_eta_sec", JsonNull)
    })

    fun orderUpdatedFrame(o: Order): String = Json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("type", "order_updated")
        put("order", orderView(o))
    })

    private fun cashShiftView(): JsonObject = buildJsonObject {
        put("shift_id", "shift-301-2026-12-14")
        put("started_at", 1_765_690_000_000L)
        put("cash_in_hand", cashInHand)
        put("upi_collected", upiCollected)
        put("prepaid_count", prepaidCount)
        put("ledger", JsonArray(ledger))
        put("settlement_code", "TPK-4F7Q")
        put("cashier_name", "Suresh")
        put("threshold_amount", 2_000)
        put("status", "OPEN")
    }

    private fun earningsView(): JsonObject = buildJsonObject {
        put("today_trips", todayTrips)
        put("today_earnings", todayEarnings)
        put("on_time_streak", todayTrips)
        put("streak_target", 10)
        put("streak_bonus", 150)
        put("today_breakdown", breakdown(todayEarnings - todayWaitPay))
        put("week_breakdown", breakdown(todayEarnings - todayWaitPay))
        putJsonArray("week") {}
        putJsonArray("incentives") {}
        put("trips", JsonArray(trips))
        put("km_ridden_today", trips.size * 4.2)
        put("km_ridden_week", trips.size * 4.2)
        put("online_minutes_today", 60)
        put("online_minutes_week", 60)
        put("today_wait_pay", todayWaitPay)
    }

    private fun breakdown(base: Int) = buildJsonObject {
        put("base_pay", base)
        put("distance_pay", 0)
        put("peak_bonus", 0)
        put("rain_bonus", 0)
        put("tips", 0)
        put("incentives", 0)
    }

    // ------------------------------------------------------------------ HTTP

    fun engine(dispatcher: CoroutineDispatcher): HttpClientEngine =
        MockEngine(MockEngineConfig().apply {
            this.dispatcher = dispatcher
            addHandler { request -> handle(request) }
        })

    private suspend fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
        val path = request.url.encodedPath
        val body = request.bodyJson()
        if (networkDown) throw IOException("network down")
        if (clock() < asleepUntil) {
            coldHits++
            if (asleepTimesOut) throw IOException("timeout: the host is still booting")
            return respond("Service Unavailable", HttpStatusCode.ServiceUnavailable, headersOf(HttpHeaders.ContentType, "text/html"))
        }
        calls += Call(request.method.value, path, body)

        // The health probes are public, like the backend's.
        if (path == "/health") return ok(buildJsonObject { put("status", "ok") })
        if (path == "/api/v1/health/deep") {
            return ok(buildJsonObject { put("status", "ok"); put("database", "ok"); put("version", "4.6.1") })
        }

        val authRoute = path.startsWith("/api/v1/rider/auth/")
        if (!authRoute && request.headers[HttpHeaders.Authorization] != "Bearer at-301") {
            return error(HttpStatusCode.Unauthorized, "Not authenticated")
        }
        val get = request.method == HttpMethod.Get
        val segments = path.removePrefix("/api/v1/").split('/')
        return when {
            path == "/api/v1/rider/auth/otp/request" -> ok(buildJsonObject { put("sent", true); put("devOtp", "246810") })
            path == "/api/v1/rider/auth/otp/verify" ->
                if (body?.str("otp") == "246810") {
                    ok(buildJsonObject {
                        putJsonObject("tokens") {
                            put("access_token", "at-301")
                            put("refresh_token", "rt-301")
                            put("expires_in", 3600)
                        }
                        put("rider", rider)
                    })
                } else error(HttpStatusCode.Unauthorized, "Wrong or expired OTP")
            path == "/api/v1/rider/me" -> ok(rider)
            path == "/api/v1/rider/duty" -> {
                duty = if (body?.bool("online") == true) "ONLINE" else "OFFLINE"
                ok(buildJsonObject { put("status", duty); put("branch_id", "7"); put("since", clock()) })
            }
            path == "/api/v1/rider/orders/available" ->
                ok(JsonArray(orders.values.filter { it.phase == Phase.OFFERED && duty == "ONLINE" }.map(::offerView)))
            path == "/api/v1/rider/orders/active" ->
                ok(JsonArray(orders.values.filter { it.phase in ACTIVE }.map(::orderView)))
            path == "/api/v1/rider/cash-shift" -> ok(cashShiftView())
            path == "/api/v1/rider/earnings" -> ok(earningsView())
            path == "/api/v1/rider/location" -> {
                body?.let { pings += it }
                ok(OK)
            }
            path == "/api/v1/payments/config" ->
                ok(buildJsonObject { put("razorpay_enabled", true); put("key_id", "rzp_test_x"); put("mode", "test") })
            path == "/api/v1/payments/razorpay/doorstep-qr" -> {
                val o = orders[body?.get("order_id")?.jsonPrimitive?.contentOrNull] ?: return error(HttpStatusCode.NotFound, "Order not found")
                ok(buildJsonObject {
                    put("qr_id", "qr_${o.id}")
                    put("qr_image_url", "https://rzp.example/qr/${o.id}.png")
                    put("upi_uri", "upi://pay?pa=sandos.tpk@upi&am=${o.codDue}.00&tr=${o.id}")
                    put("amount_paise", o.codDue * 100L)
                    put("status", "CREATED")
                    put("provider", "razorpay_qr")
                })
            }
            path.startsWith("/api/v1/payments/razorpay/status/") -> {
                val o = orders[segments.last()] ?: return error(HttpStatusCode.NotFound, "Order not found")
                upiPolls++
                if (upiPolls >= upiPaidAfterPolls) o.paidOnline = true
                ok(buildJsonObject {
                    put("order_id", o.id.toInt())
                    put("payment_status", if (o.paidOnline) "PAID" else "PENDING")
                    put("is_paid", o.paidOnline)
                    put("payment_method", if (o.paidOnline) "UPI" else "")
                    put("amount_due_paise", o.codDue * 100L)
                    put("cod_amount_due", o.codDue)
                    put("razorpay_payment_id", if (o.paidOnline) JsonPrimitive("pay_${o.id}") else JsonNull)
                    put("refund_due", false)
                })
            }
            segments.size == 4 && segments[0] == "rider" && segments[1] == "orders" && !get ->
                orderStep(segments[2], segments[3], body)
            path == "/api/v1/rider/gate-notes" -> ok(JsonArray(emptyList()))
            else -> error(HttpStatusCode.NotFound, "Not Found")
        }
    }

    private fun MockRequestHandleScope.orderStep(orderId: String, step: String, body: JsonObject?): HttpResponseData {
        val o = orders[orderId] ?: return error(HttpStatusCode.NotFound, "Order not found")
        if (step == "accept") {
            if (o.phase != Phase.OFFERED) return error(HttpStatusCode.Conflict, "This order was taken")
            o.phase = Phase.ASSIGNED
            return ok(orderView(o))
        }
        if (step == "reject") {
            o.phase = Phase.CANCELLED
            return ok(OK)
        }
        if (step == "message") return ok(OK)
        val eventId = body?.str("client_event_id") ?: return error(HttpStatusCode.UnprocessableEntity, "client_event_id is required")
        claimedEvents[eventId]?.let { return ok(orderView(o)) } // `_step`: an event already applied is a no-op
        val now = body.long("at") ?: clock()
        when (step) {
            "at-kitchen" -> {
                if (o.arrivedAtKitchenAt == null) o.arrivedAtKitchenAt = now
                if (o.phase == Phase.ASSIGNED) o.phase = Phase.AT_KITCHEN
            }
            "pickup" -> {
                if (body.bool("bag_check_verified") != true) {
                    return error(HttpStatusCode.UnprocessableEntity, "Check every item in the bag before picking it up")
                }
                if (o.phase !in setOf(Phase.OUT, Phase.ARRIVED)) {
                    if (o.kitchenStatus != "READY") return error(HttpStatusCode.UnprocessableEntity, "The order is still in the kitchen")
                    if (o.pickedUpAt == null) {
                        // First pickup: the counter wait is paid once, at ₹2/min after a 10-minute grace.
                        val waited = o.arrivedAtKitchenAt?.let { now - it } ?: 0L
                        o.waitPay = ((waited / 60_000L - 10).coerceAtLeast(0) * 2).toInt()
                        o.pickedUpAt = now
                    }
                    o.phase = Phase.OUT
                }
            }
            "arrived" -> {
                if (o.phase != Phase.OUT && o.phase != Phase.ARRIVED) return error(HttpStatusCode.UnprocessableEntity, "Pick up the order first")
                if (o.arrivedDropAt == null) o.arrivedDropAt = now
                o.phase = Phase.ARRIVED
            }
            "deliver" -> {
                if (o.phase == Phase.DELIVERED) return ok(orderView(o))
                if (o.phase != Phase.OUT && o.phase != Phase.ARRIVED) return error(HttpStatusCode.UnprocessableEntity, "Pick up the order first")
                val pin = body.str("delivery_pin") ?: return error(HttpStatusCode.UnprocessableEntity, "Enter the customer's 4-digit delivery PIN")
                val mode = body.str("payment_collected_mode")
                val collected = body.int("collected_amount") ?: 0
                when {
                    o.codDue == 0 && mode != "PREPAID" ->
                        return error(HttpStatusCode.UnprocessableEntity, "This order is already paid; do not collect any money")
                    o.codDue > 0 && mode == "PREPAID" ->
                        return error(HttpStatusCode.UnprocessableEntity, "Collect ₹${o.codDue} in cash or by UPI first")
                    o.codDue > 0 && collected != o.codDue ->
                        return error(HttpStatusCode.UnprocessableEntity, "The amount to collect is ₹${o.codDue}")
                }
                // A wrong PIN rolls the whole step back: the same client_event_id may be sent again.
                if (pin != o.pin) return error(HttpStatusCode.BadRequest, "Incorrect delivery PIN")
                o.phase = Phase.DELIVERED
                o.deliveredAt = now
                when (mode) {
                    "COD_CASH" -> cashInHand += collected
                    "COD_UPI" -> upiCollected += collected
                    else -> prepaidCount++
                }
                if (mode != "PREPAID") {
                    ledger += buildJsonObject {
                        put("order_id", o.id)
                        put("order_number", o.token)
                        put("customer_name", o.customerName)
                        put("amount", collected)
                        put("mode", mode)
                        put("collected_at", now)
                    }
                }
                todayTrips++
                todayEarnings += o.payout + o.waitPay
                todayWaitPay += o.waitPay
                trips += buildJsonObject {
                    put("order_id", o.id)
                    put("order_number", o.token)
                    put("area", o.area)
                    put("completed_at", now)
                    put("amount", o.payout + o.waitPay)
                    put("distance_km", o.distanceKm)
                    put("on_time", true)
                    put("payment_mode", mode ?: "PREPAID")
                    put("tip", 0)
                }
            }
            else -> return error(HttpStatusCode.NotFound, "Not Found")
        }
        val view = orderView(o)
        claimedEvents[eventId] = view
        return ok(view)
    }

    // ------------------------------------------------------------------ helpers

    private fun MockRequestHandleScope.ok(json: JsonElement): HttpResponseData =
        respond(Json.encodeToString(JsonElement.serializer(), json), HttpStatusCode.OK, JSON_HEADERS)

    private fun MockRequestHandleScope.error(status: HttpStatusCode, detail: String): HttpResponseData =
        respond(Json.encodeToString(JsonObject.serializer(), buildJsonObject { put("detail", detail) }), status, JSON_HEADERS)

    private fun HttpRequestData.bodyJson(): JsonObject? {
        val text = when (val b = body) {
            is TextContent -> b.text
            is ByteArrayContent -> b.bytes().decodeToString()
            else -> null
        } ?: return null
        if (text.isBlank()) return null
        return runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonObject.bool(key: String): Boolean? = (get(key) as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.int(key: String): Int? = (get(key) as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull
    private fun Long?.json(): JsonElement = this?.let(::JsonPrimitive) ?: JsonNull

    companion object {
        private val ACTIVE = setOf(Phase.ASSIGNED, Phase.AT_KITCHEN, Phase.OUT, Phase.ARRIVED)
        private val OK = buildJsonObject { put("ok", true) }
        private val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")
        const val BASE_URL = "https://api.sandos.test/"
    }
}

/**
 * `/ws/rider` for [com.sandos.rider.data.api.RiderSocket]'s injectable session: each connection reads the frames
 * the test sends; [drop] kills the connection and frames sent while it is down are lost, as on the real server.
 */
class FakeRiderSocket {
    @Volatile var refuse: Boolean = false
    var connections = 0
        private set
    private var current: Channel<String>? = null

    val isConnected: Boolean get() = current != null

    suspend fun session(url: String, onOpen: suspend () -> Unit, onText: suspend (String) -> Unit) {
        check(url.startsWith("wss://api.sandos.test/ws/rider?token=")) { "unexpected socket url $url" }
        if (refuse) throw IOException("connection refused")
        val channel = Channel<String>(Channel.UNLIMITED)
        current = channel
        connections++
        onOpen()
        for (text in channel) onText(text)
        throw IOException("socket closed")
    }

    /** Publishes a frame; returns false when nobody is connected (the frame is lost). */
    fun send(frame: String): Boolean = current?.trySend(frame)?.isSuccess == true

    fun drop() {
        current?.close()
        current = null
    }
}
