package com.sandos.rider.e2e

import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.LoginResponse
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderJson
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.OrderKind
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rider order / offer JSON exactly as sandos-backend serialises it, decoded by the app's own [RiderJson]. */
class BackendContractParsingTest {

    private val backend = FakeSandosBackend { NOW }

    private fun order(
        token: String,
        orderType: String? = null,
        instructions: String? = null,
        placedAt: Long = NOW,
        promisedBy: Long = NOW + 35 * 60_000L,
    ) = FakeSandosBackend.Order(
        id = "5001", token = token, cod = true, total = 486, payout = 62,
        items = listOf(
            FakeSandosBackend.Item("i1", "Chicken Biryani", 2, listOf("HOT_FOOD")),
            FakeSandosBackend.Item("i2", "Rose Milk", 3, listOf("FRAGILE_DRINK"), note = "Less sugar"),
        ),
        placedAt = placedAt, promisedBy = promisedBy, pin = "4321", orderType = orderType, instructions = instructions,
    )

    private fun decode(json: JsonObject): RiderOrder = RiderJson.decodeFromJsonElement(RiderOrder.serializer(), json)

    @Test
    fun todaysBackendRiderView_withoutOrderType_decodesAsAStandardOrder() {
        val o = decode(backend.orderView(order("S-0412")))
        assertEquals("5001", o.id)
        assertEquals(OrderKind.STANDARD, o.orderKind)
        assertEquals("#S-0412", o.displayToken)
        assertEquals(PaymentMode.COD, o.paymentMode)
        assertEquals(486, o.codAmount)
        assertEquals(5, o.itemCount)
        assertEquals("Less sugar", o.items.single { it.id == "i2" }.note)
        assertNull(o.scheduledSlotMs)
        assertNull(o.deliveryInstructions)
    }

    @Test
    fun preOrderToken_isScheduled_withItsSlot_evenWithoutOrderType() {
        val slot = NOW + 26 * 3_600_000L
        val o = decode(backend.orderView(order("P-0042", placedAt = NOW - 2 * 3_600_000L, promisedBy = slot)))
        assertEquals(OrderKind.SCHEDULED, o.orderKind)
        assertEquals("#P-0042", o.displayToken)
        assertEquals(slot, o.scheduledSlotMs)
        assertEquals("P-0042", OrderKind.shortToken(o.orderNumber))
    }

    @Test
    fun aLateSameDaySlot_isScheduled_butAnAsapOrderIsNot() {
        val booked = decode(backend.orderView(order("S-0500", placedAt = NOW, promisedBy = NOW + 3 * 3_600_000L)))
        assertEquals(OrderKind.SCHEDULED, booked.orderKind)
        val asap = decode(backend.orderView(order("S-0501", placedAt = NOW, promisedBy = NOW + 45 * 60_000L)))
        assertEquals(OrderKind.STANDARD, asap.orderKind)
    }

    @Test
    fun forwardCompatibleOrderType_andInstructions_areRead_snakeOrCamel() {
        val bulk = decode(backend.orderView(order("S-0520", orderType = "BULK", instructions = "Use service gate 2")))
        assertEquals(OrderKind.BULK, bulk.orderKind)
        assertEquals("Use service gate 2", bulk.deliveryInstructions)

        val camel = JsonObject(backend.orderView(order("S-0521")) + ("orderType" to JsonPrimitive("scheduled")))
        assertEquals(OrderKind.SCHEDULED, decode(camel).orderKind)

        val unknownField = JsonObject(backend.orderView(order("S-0522")) + ("kitchen_station" to JsonPrimitive("tandoor")))
        assertEquals(OrderKind.STANDARD, decode(unknownField).orderKind)
    }

    @Test
    fun offerFrom_ordersAvailable_decodes() {
        val offer = RiderJson.decodeFromJsonElement(DispatchOffer.serializer(), backend.offerView(order("P-0099")))
        assertEquals("off-5001", offer.offerId)
        assertEquals(30, offer.expiresInSec)
        assertFalse(offer.isBatch)
        assertEquals(OrderKind.SCHEDULED, offer.order.orderKind)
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
    fun loginAndDutyShapes_decode() {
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
