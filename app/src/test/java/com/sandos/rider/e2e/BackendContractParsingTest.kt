package com.sandos.rider.e2e

import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.KitchenQueue
import com.sandos.rider.data.api.LoginResponse
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderEvent
import com.sandos.rider.data.api.RiderJson
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.OrderKind
import com.sandos.rider.ui.components.orderKindLabel
import com.sandos.rider.util.Format
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rider order / offer JSON exactly as sandos-backend serialises it, decoded by the app's own [RiderJson]: the
 * explicit bcaf553 `order_type` / `scheduled_for` / `kitchen_queue`, and an older server that sends none of them.
 */
class BackendContractParsingTest {

    private val backend = FakeSandosBackend { NOW }
    private val legacy = FakeSandosBackend { NOW }.apply { legacyServer = true }

    private fun order(
        token: String,
        orderType: String = "STANDARD",
        scheduledFor: Long? = null,
        instructions: String? = null,
        placedAt: Long = NOW,
        promisedBy: Long = NOW + 35 * 60_000L,
    ) = FakeSandosBackend.Order(
        id = "5001", token = token, cod = true, total = 486, payout = 62,
        items = listOf(
            FakeSandosBackend.Item("i1", "Chicken Biryani", 2, listOf("HOT_FOOD")),
            FakeSandosBackend.Item("i2", "Rose Milk", 3, listOf("FRAGILE_DRINK"), note = "Less sugar"),
        ),
        placedAt = placedAt, promisedBy = promisedBy, pin = "4321", orderType = orderType,
        scheduledFor = scheduledFor, instructions = instructions,
    )

    private fun decode(json: JsonObject): RiderOrder = RiderJson.decodeFromJsonElement(RiderOrder.serializer(), json)

    // ------------------------------------------------------------------ bcaf553: explicit metadata

    @Test
    fun bcaf553_standardOrder_isExplicitlyStandard_withNoSlot() {
        val json = backend.orderView(order("S-0412"))
        assertEquals(JsonPrimitive("STANDARD"), json["order_type"])
        assertEquals(JsonNull, json["scheduled_for"])
        assertEquals(JsonPrimitive("ACTIVE"), json["kitchen_queue"])
        val o = decode(json)
        assertEquals("5001", o.id)
        assertEquals(OrderKind.STANDARD, o.orderKind)
        assertEquals(KitchenQueue.ACTIVE, o.kitchenQueue)
        assertNull(o.scheduledFor)
        assertNull(o.scheduledSlotMs)
        assertEquals("#S-0412", o.displayToken)
        assertEquals(PaymentMode.COD, o.paymentMode)
        assertEquals(486, o.codAmount)
        assertEquals(5, o.itemCount)
        assertEquals("Less sugar", o.items.single { it.id == "i2" }.note)
    }

    @Test
    fun bcaf553_scheduledOrder_usesScheduledFor_notThePromise() {
        val slot = NOW + 26 * 3_600_000L
        val o = decode(backend.orderView(order("P-0042", orderType = "SCHEDULED", scheduledFor = slot, promisedBy = slot + 600_000L)))
        assertEquals(OrderKind.SCHEDULED, o.orderKind)
        assertEquals(slot, o.scheduledFor)
        assertEquals("the explicit slot wins over promised_by", slot, o.scheduledSlotMs)
        assertEquals("#P-0042", o.displayToken)
    }

    @Test
    fun bcaf553_explicitStandard_beatsTheTokenAndPromiseHeuristics() {
        // Explicit STANDARD is trusted even for a P- token and a far promise (those are fallbacks for an older server).
        val o = decode(backend.orderView(order("P-0007", promisedBy = NOW + 5 * 3_600_000L)))
        assertEquals(OrderKind.STANDARD, o.orderKind)
        assertNull(o.scheduledSlotMs)
    }

    @Test
    fun bcaf553_bulkOrder_andUpcomingKitchenQueue() {
        val slot = NOW + 4 * 3_600_000L
        val upcoming = order("S-0520", orderType = "BULK", scheduledFor = slot, instructions = "Use service gate 2")
            .apply { kitchenQueue = "UPCOMING" }
        val o = decode(backend.orderView(upcoming))
        assertEquals(OrderKind.BULK, o.orderKind)
        assertEquals(KitchenQueue.UPCOMING, o.kitchenQueue)
        assertEquals(slot, o.scheduledSlotMs)
        assertEquals("Use service gate 2", o.deliveryInstructions)
        assertEquals(KitchenQueue.ACTIVE, KitchenQueue.parse("something-new"))
        assertEquals(KitchenQueue.UPCOMING, KitchenQueue.parse(" upcoming "))
    }

    @Test
    fun bcaf553_fieldsArriveOnRestOffers_andOnEveryWebSocketFrame() {
        val slot = NOW + 2 * 3_600_000L
        val o = order("P-0099", orderType = "SCHEDULED", scheduledFor = slot)
        val rest = RiderJson.decodeFromJsonElement(DispatchOffer.serializer(), backend.offerView(o))
        assertEquals("off-5001", rest.offerId)
        assertEquals(30, rest.expiresInSec)
        assertFalse(rest.isBatch)
        assertEquals(slot, rest.order.scheduledFor)

        val offerFrame = RiderJson.decodeFromString(RiderEvent.serializer(), backend.offerFrame(o))
        val live = (offerFrame as RiderEvent.OfferReceived).offer.order
        assertEquals(OrderKind.SCHEDULED, live.orderKind)
        assertEquals(slot, live.scheduledFor)
        assertEquals(KitchenQueue.ACTIVE, live.kitchenQueue)

        val updated = RiderJson.decodeFromString(RiderEvent.serializer(), backend.orderUpdatedFrame(o))
        val order = (updated as RiderEvent.OrderUpdated).order
        assertEquals(OrderKind.SCHEDULED, order.orderKind)
        assertEquals(slot, order.scheduledSlotMs)
    }

    // ------------------------------------------------------------------ an older server: the fallbacks

    @Test
    fun olderServer_withoutTheFields_fallsBackToTheTokenAndPromise() {
        val slot = NOW + 26 * 3_600_000L
        val json = legacy.orderView(order("P-0042", orderType = "SCHEDULED", scheduledFor = slot, placedAt = NOW - 2 * 3_600_000L, promisedBy = slot))
        assertFalse(json.containsKey("order_type") || json.containsKey("scheduled_for") || json.containsKey("kitchen_queue"))
        val pre = decode(json)
        assertEquals(OrderKind.SCHEDULED, pre.orderKind)
        assertEquals(slot, pre.scheduledSlotMs)
        assertEquals(KitchenQueue.ACTIVE, pre.kitchenQueue)

        val booked = decode(legacy.orderView(order("S-0500", promisedBy = NOW + 3 * 3_600_000L)))
        assertEquals(OrderKind.SCHEDULED, booked.orderKind)
        val asap = decode(legacy.orderView(order("S-0501", promisedBy = NOW + 45 * 60_000L)))
        assertEquals(OrderKind.STANDARD, asap.orderKind)
    }

    @Test
    fun camelCaseOrderType_andUnknownFields_areTolerated() {
        val camel = JsonObject(legacy.orderView(order("S-0521")) + ("orderType" to JsonPrimitive("scheduled")))
        assertEquals(OrderKind.SCHEDULED, decode(camel).orderKind)
        val unknown = JsonObject(backend.orderView(order("S-0522")) + ("kitchen_station" to JsonPrimitive("tandoor")))
        assertEquals(OrderKind.STANDARD, decode(unknown).orderKind)
    }

    // ------------------------------------------------------------------ slot label (EN / TA)

    @Test
    fun slotLabel_isCompact_inEnglishAndTamil() {
        val ist = "Asia/Kolkata"
        val now = 1_765_699_200_000L // 14 Dec 2025 13:30 IST
        val laterToday = now + 2 * 3_600_000L
        val tomorrow = now + 23 * 3_600_000L
        val later = now + 3 * 24 * 3_600_000L
        assertEquals("3:30 PM", Format.slot(laterToday, now, "Tomorrow", numericDate = false, zoneId = ist))
        assertEquals("Tomorrow 12:30 PM", Format.slot(tomorrow, now, "Tomorrow", numericDate = false, zoneId = ist))
        assertEquals("நாளை 12:30 PM", Format.slot(tomorrow, now, "நாளை", numericDate = true, zoneId = ist))
        assertEquals("17 Dec 1:30 PM", Format.slot(later, now, "Tomorrow", numericDate = false, zoneId = ist))
        assertEquals("17/12 1:30 PM", Format.slot(later, now, "நாளை", numericDate = true, zoneId = ist))
    }

    @Test
    fun kindLabel_readsTheExplicitSlot() {
        val slot = NOW + 26 * 3_600_000L
        val o = decode(backend.orderView(order("P-0042", orderType = "SCHEDULED", scheduledFor = slot)))
        val en = orderKindLabel(o, "Scheduled", "Pre-order", "Bulk", "5 items", nowMs = NOW, tomorrow = "Tomorrow")!!
        assertTrue(en, en.startsWith("Pre-order · Tomorrow "))
        val ta = orderKindLabel(o, "முன்பதிவு", "முன் ஆர்டர்", "மொத்த ஆர்டர்", "5 பொருட்கள்", nowMs = NOW, tomorrow = "நாளை", numericDate = true)!!
        assertTrue(ta, ta.startsWith("முன் ஆர்டர் · நாளை "))
        val std = decode(backend.orderView(order("S-0001")))
        assertNull(orderKindLabel(std, "Scheduled", "Pre-order", "Bulk", "5 items", nowMs = NOW))
    }

    @Test
    fun tokenHelpers_normaliseHashesAndBlanks() {
        assertEquals("#P-0042", OrderKind.displayToken("  ##P-0042 "))
        assertEquals("#", OrderKind.displayToken("  "))
        assertEquals("1042", OrderKind.shortToken("SND-1042"))
        assertEquals("P-0042", OrderKind.shortToken("#p-0042"))
        assertTrue(OrderKind.isPreOrderToken("#p-7"))
        assertFalse(OrderKind.isPreOrderToken("SP-7"))
    }

    @Test
    fun loginShape_decodes() {
        val login = buildJsonObject {
            put("tokens", buildJsonObject { put("access_token", "a"); put("refresh_token", "r"); put("expires_in", 3600) })
            put("rider", backend.rider)
        }
        val out = RiderJson.decodeFromJsonElement(LoginResponse.serializer(), login)
        assertEquals("Karthik S", out.rider.name)
        assertEquals("a", out.tokens.accessToken)
    }

    private companion object {
        const val NOW = 1_765_700_000_000L
    }
}
