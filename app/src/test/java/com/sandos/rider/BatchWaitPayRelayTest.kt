package com.sandos.rider

import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.BatchedOrderSlot
import com.sandos.rider.data.api.BreakdownReason
import com.sandos.rider.data.api.DemoFixturesV11
import com.sandos.rider.data.api.DemoRiderRepository
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.KitchenStatus
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PayoutBreakdown
import com.sandos.rider.data.api.RelayHandover
import com.sandos.rider.data.api.RelayStatus
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.BatchError
import com.sandos.rider.domain.BatchOrderCoordinator
import com.sandos.rider.domain.BatchResult
import com.sandos.rider.domain.BatchState
import com.sandos.rider.domain.DeliveryCommand
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.DeliveryPinHash
import com.sandos.rider.domain.RelayCommand
import com.sandos.rider.domain.RelayError
import com.sandos.rider.domain.RelayHandoverEngine
import com.sandos.rider.domain.RelayState
import com.sandos.rider.domain.RelayTransition
import com.sandos.rider.domain.WaitPayCalculator
import com.sandos.rider.domain.WaitPayStatus
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BatchWaitPayRelayTest {

    private val now = 1_765_500_000_000L
    private val pin = DemoRiderRepository.DEMO_PIN
    private val orangeId = "ord-1042"
    private val tealId = "ord-1043"

    // ================================================================== helpers

    private fun ok(result: BatchResult): BatchState {
        assertTrue("expected Ok but was $result", result is BatchResult.Ok)
        return result.state
    }

    private fun batchRejected(result: BatchResult, expected: BatchError): BatchState {
        assertTrue("expected Rejected but was $result", result is BatchResult.Rejected)
        val r = result as BatchResult.Rejected
        assertEquals(expected, r.batchError)
        assertNull(r.deliveryError)
        return r.state
    }

    private fun deliveryRejected(result: BatchResult, expected: DeliveryError): BatchState {
        assertTrue("expected Rejected but was $result", result is BatchResult.Rejected)
        val r = result as BatchResult.Rejected
        assertEquals(expected, r.deliveryError)
        assertNull(r.batchError)
        return r.state
    }

    private fun corridorBatch(): BatchState {
        val offer = DemoFixturesV11.corridorBatchOffer(now)
        return BatchOrderCoordinator.fromOffer(offer, offer.allOrders)
    }

    /** ReachKitchen + tick every item + ConfirmBag for [orderId]. */
    private fun packBag(state: BatchState, orderId: String): BatchState {
        var s = ok(BatchOrderCoordinator.apply(state, orderId, DeliveryCommand.ReachKitchen))
        s.slot(orderId)!!.order.items.forEach { item ->
            s = ok(BatchOrderCoordinator.apply(s, orderId, DeliveryCommand.ToggleItem(item.id)))
        }
        return ok(BatchOrderCoordinator.apply(s, orderId, DeliveryCommand.ConfirmBag))
    }

    /** Both bags packed, colour-verified and picked up. */
    private fun bothPickedUp(): BatchState {
        var s = packBag(packBag(corridorBatch(), orangeId), tealId)
        s = ok(BatchOrderCoordinator.verifyBagColor(s, orangeId, BagColorTag.ORANGE))
        s = ok(BatchOrderCoordinator.verifyBagColor(s, tealId, BagColorTag.TEAL))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp))
        return ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.PickUp))
    }

    private fun status(state: BatchState, id: String): OrderStatus = state.slot(id)!!.delivery.status

    // ================================================================== batch: full run

    @Test
    fun corridorBatch_fullCompletion_bagColours_pickups_sequentialDrops_autoFocus() {
        var s = corridorBatch()
        assertEquals(DemoFixturesV11.BATCH_ID, s.batchId)
        assertEquals(DemoFixturesV11.CORRIDOR_NAME, s.corridorName)
        assertTrue(s.isBatched)
        assertEquals(listOf(orangeId, tealId), s.slots.map { it.order.id })
        assertEquals(BagColorTag.ORANGE, s.slot(orangeId)!!.slot.bagColorTag)
        assertEquals(BagColorTag.TEAL, s.slot(tealId)!!.slot.bagColorTag)
        assertEquals("#1042 ORANGE", s.slot(orangeId)!!.slot.bagLabel)
        assertFalse(s.slots.any { it.bagColorVerified })
        assertEquals(orangeId, s.focusedOrderId)
        assertEquals(orangeId, s.focused.order.id)
        assertEquals(orangeId, BatchOrderCoordinator.nextDropOrderId(s))

        s = packBag(packBag(s, orangeId), tealId)
        assertEquals(OrderStatus.AT_KITCHEN, status(s, orangeId))
        assertEquals(OrderStatus.AT_KITCHEN, status(s, tealId))
        assertTrue(s.slot(orangeId)!!.delivery.bagVerified)

        s = ok(BatchOrderCoordinator.verifyBagColor(s, orangeId, BagColorTag.ORANGE))
        s = ok(BatchOrderCoordinator.verifyBagColor(s, tealId, BagColorTag.TEAL))
        assertTrue(s.slots.all { it.bagColorVerified })

        // Focus teal while packing; first pickup leaves focus alone.
        s = ok(BatchOrderCoordinator.focus(s, tealId))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp))
        assertEquals(OrderStatus.PICKED_UP, status(s, orangeId))
        assertEquals(tealId, s.focusedOrderId)

        // Last pickup → focus jumps to the first drop (#1042).
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.PickUp))
        assertEquals(OrderStatus.PICKED_UP, status(s, tealId))
        assertEquals(orangeId, s.focusedOrderId)

        // Drop #1: #1042, COD ₹415.
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Arrive))
        assertEquals(OrderStatus.ARRIVED_AT_DROP, status(s, orangeId))
        assertEquals(DeliveryPinHash.hash(orangeId, pin), s.slot(orangeId)!!.delivery.pinSha256)
        s = deliveryRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Complete), DeliveryError.PIN_OR_PHOTO_REQUIRED)
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.EnterPin(pin)))
        assertTrue(s.slot(orangeId)!!.delivery.pinVerified)
        s = deliveryRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Complete), DeliveryError.PAYMENT_NOT_RECORDED)
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_CASH)))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Complete))
        assertEquals(OrderStatus.DELIVERED, status(s, orangeId))
        assertTrue(s.slot(orangeId)!!.isDelivered)
        assertEquals(1, s.deliveredCount)
        assertFalse(s.allDelivered)
        assertEquals(tealId, s.focusedOrderId)
        assertEquals(tealId, BatchOrderCoordinator.nextDropOrderId(s))

        // Drop #2: #1043, prepaid.
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Arrive))
        s = deliveryRejected(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.EnterPin("1111")), DeliveryError.PIN_MISMATCH)
        assertFalse(s.slot(tealId)!!.delivery.pinVerified)
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.EnterPin(pin)))
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Complete))
        assertTrue(s.allDelivered)
        assertEquals(2, s.deliveredCount)
        assertEquals(tealId, s.focusedOrderId) // stays when nothing is left
        assertNull(BatchOrderCoordinator.nextDropOrderId(s))

        // Delivered slots refuse everything.
        batchRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Cancel), BatchError.ALREADY_DELIVERED)
        batchRejected(BatchOrderCoordinator.focus(s, orangeId), BatchError.ALREADY_DELIVERED)
    }

    @Test
    fun ordersKeepIndependentDeliveryContexts() {
        var s = corridorBatch()
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.ReachKitchen))
        assertEquals(OrderStatus.AT_KITCHEN, status(s, tealId))
        assertEquals(OrderStatus.ASSIGNED, status(s, orangeId))
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.ToggleItem("$tealId-1")))
        assertEquals(setOf("$tealId-1"), s.slot(tealId)!!.delivery.checkedItemIds)
        assertTrue(s.slot(orangeId)!!.delivery.checkedItemIds.isEmpty())
        // Item of the other order is not part of this bag.
        deliveryRejected(
            BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.ToggleItem("$orangeId-1")),
            DeliveryError.ILLEGAL_TRANSITION,
        )
        assertEquals(PaymentCollectedMode.PREPAID, s.slot(tealId)!!.delivery.collectedMode)
        assertNull(s.slot(orangeId)!!.delivery.collectedMode)
    }

    // ================================================================== batch: bag colours

    @Test
    fun wrongBagColour_isRejected_andStateUnchanged() {
        val s = packBag(packBag(corridorBatch(), orangeId), tealId)
        val r = BatchOrderCoordinator.verifyBagColor(s, orangeId, BagColorTag.TEAL)
        val after = batchRejected(r, BatchError.WRONG_BAG)
        assertEquals(s, after)
        assertFalse(after.slot(orangeId)!!.bagColorVerified)
        batchRejected(BatchOrderCoordinator.verifyBagColor(s, tealId, BagColorTag.ORANGE), BatchError.WRONG_BAG)
        batchRejected(BatchOrderCoordinator.verifyBagColor(s, "ord-9999", BagColorTag.ORANGE), BatchError.UNKNOWN_ORDER)
    }

    @Test
    fun pickupWithoutColourVerification_isRejected() {
        var s = packBag(packBag(corridorBatch(), orangeId), tealId)
        s = batchRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp), BatchError.BAG_COLOR_NOT_VERIFIED)
        assertEquals(OrderStatus.AT_KITCHEN, status(s, orangeId))
        // Verifying the other bag does not unlock this one.
        s = ok(BatchOrderCoordinator.verifyBagColor(s, tealId, BagColorTag.TEAL))
        batchRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp), BatchError.BAG_COLOR_NOT_VERIFIED)
        s = ok(BatchOrderCoordinator.verifyBagColor(s, orangeId, BagColorTag.ORANGE))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp))
        assertEquals(OrderStatus.PICKED_UP, status(s, orangeId))
    }

    @Test
    fun pickupWithVerifiedColourButUncheckedBag_isMachineRejection() {
        var s = ok(BatchOrderCoordinator.apply(corridorBatch(), orangeId, DeliveryCommand.ReachKitchen))
        s = ok(BatchOrderCoordinator.verifyBagColor(s, orangeId, BagColorTag.ORANGE))
        deliveryRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp), DeliveryError.BAG_NOT_VERIFIED)
    }

    // ================================================================== batch: sequencing

    @Test
    fun arriveBeforeBothPickedUp_isPickupIncomplete() {
        var s = packBag(packBag(corridorBatch(), orangeId), tealId)
        s = ok(BatchOrderCoordinator.verifyBagColor(s, orangeId, BagColorTag.ORANGE))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp))
        s = batchRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Arrive), BatchError.PICKUP_INCOMPLETE)
        assertEquals(OrderStatus.PICKED_UP, status(s, orangeId))
        batchRejected(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Arrive), BatchError.PICKUP_INCOMPLETE)
    }

    @Test
    fun outOfSequenceDrop_thenSetNextDrop_resequences() {
        var s = bothPickedUp()
        s = batchRejected(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Arrive), BatchError.OUT_OF_SEQUENCE)
        batchRejected(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.EnterPin(pin)), BatchError.OUT_OF_SEQUENCE)
        batchRejected(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.AttachPhoto("content://x")), BatchError.OUT_OF_SEQUENCE)
        batchRejected(
            BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.CollectPayment(PaymentCollectedMode.PREPAID)),
            BatchError.OUT_OF_SEQUENCE,
        )
        batchRejected(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Complete), BatchError.OUT_OF_SEQUENCE)

        s = ok(BatchOrderCoordinator.setNextDrop(s, tealId))
        assertEquals(tealId, BatchOrderCoordinator.nextDropOrderId(s))
        assertEquals(1, s.slot(tealId)!!.slot.dropSequence)
        assertEquals(2, s.slot(orangeId)!!.slot.dropSequence)
        assertEquals(listOf(tealId, orangeId), s.slots.map { it.order.id })
        assertEquals(tealId, s.focusedOrderId) // on the road → focus the new next drop

        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Arrive))
        // Standing at a door: re-sequencing is locked.
        batchRejected(BatchOrderCoordinator.setNextDrop(s, orangeId), BatchError.OUT_OF_SEQUENCE)
        batchRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Arrive), BatchError.OUT_OF_SEQUENCE)

        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.EnterPin(pin)))
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Complete))
        assertEquals(orangeId, s.focusedOrderId)
        batchRejected(BatchOrderCoordinator.setNextDrop(s, tealId), BatchError.ALREADY_DELIVERED)
        // Re-asserting the only remaining drop is a harmless no-op.
        s = ok(BatchOrderCoordinator.setNextDrop(s, orangeId))
        assertEquals(orangeId, BatchOrderCoordinator.nextDropOrderId(s))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Arrive))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.AttachPhoto("content://proof.jpg")))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_UPI)))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Complete))
        assertTrue(s.allDelivered)
    }

    @Test
    fun setNextDrop_atKitchen_keepsFocus() {
        var s = corridorBatch()
        s = ok(BatchOrderCoordinator.setNextDrop(s, tealId))
        assertEquals(tealId, BatchOrderCoordinator.nextDropOrderId(s))
        assertEquals(orangeId, s.focusedOrderId)
        batchRejected(BatchOrderCoordinator.setNextDrop(s, "nope"), BatchError.UNKNOWN_ORDER)
    }

    @Test
    fun unknownOrder_isRejected_everywhere() {
        val s = corridorBatch()
        batchRejected(BatchOrderCoordinator.apply(s, "ord-0", DeliveryCommand.ReachKitchen), BatchError.UNKNOWN_ORDER)
        batchRejected(BatchOrderCoordinator.focus(s, "ord-0"), BatchError.UNKNOWN_ORDER)
        assertNull(s.slot("ord-0"))
    }

    @Test
    fun cancelledSlot_doesNotBlockTheOtherDrop() {
        var s = packBag(packBag(corridorBatch(), orangeId), tealId)
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.Cancel))
        assertEquals(OrderStatus.CANCELLED, status(s, orangeId))
        assertEquals(tealId, s.focusedOrderId) // focused slot cancelled → refocus
        assertEquals(tealId, BatchOrderCoordinator.nextDropOrderId(s))
        deliveryRejected(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.PickUp), DeliveryError.ORDER_CANCELLED)
        s = ok(BatchOrderCoordinator.verifyBagColor(s, tealId, BagColorTag.TEAL))
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.PickUp))
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Arrive))
        assertEquals(OrderStatus.ARRIVED_AT_DROP, status(s, tealId))
    }

    // ================================================================== batch: single / offer / update / remove

    @Test
    fun singleOrderWrapper() {
        val order = DemoFixturesV11.batchOrderTeal(now).copy(batchId = null, bagColor = null)
        var s = BatchOrderCoordinator.single(order)
        assertFalse(s.isBatched)
        assertEquals(order.id, s.batchId)
        assertEquals("Taramani", s.corridorName)
        assertEquals(BagColorTag.ORANGE, s.focused.slot.bagColorTag)
        assertEquals(1, s.focused.slot.dropSequence)
        assertEquals("#1043 ORANGE", s.focused.slot.bagLabel)
        assertTrue(s.focused.bagColorVerified)
        assertEquals(order.id, s.focusedOrderId)

        s = packBag(s, order.id)
        s = ok(BatchOrderCoordinator.apply(s, order.id, DeliveryCommand.PickUp)) // no colour step needed
        s = ok(BatchOrderCoordinator.apply(s, order.id, DeliveryCommand.Arrive))
        s = ok(BatchOrderCoordinator.apply(s, order.id, DeliveryCommand.EnterPin(pin)))
        s = ok(BatchOrderCoordinator.apply(s, order.id, DeliveryCommand.Complete))
        assertTrue(s.allDelivered)
        assertEquals(order.id, s.focusedOrderId)

        val withBatchId = BatchOrderCoordinator.single(DemoFixturesV11.batchOrderOrange(now))
        assertEquals(DemoFixturesV11.BATCH_ID, withBatchId.batchId)
    }

    @Test
    fun startSortsByDropSequence_andLoneSlotNeedsNoColourCheck() {
        val offer = DemoFixturesV11.corridorBatchOffer(now)
        val s = BatchOrderCoordinator.start("b", offer.batch.reversed())
        assertEquals(listOf(orangeId, tealId), s.slots.map { it.order.id })
        assertEquals(orangeId, s.focusedOrderId)

        var lone = BatchOrderCoordinator.start("b1", listOf(offer.batch[1]))
        assertFalse(lone.isBatched)
        lone = packBag(lone, tealId)
        ok(BatchOrderCoordinator.apply(lone, tealId, DeliveryCommand.PickUp))
    }

    @Test
    fun fromOffer_mergesAcceptedOrders() {
        val offer = DemoFixturesV11.corridorBatchOffer(now)
        val acceptedTeal = offer.batch[1].order.copy(kitchenStatus = KitchenStatus.READY, kitchenStage = "Ready")
        val s = BatchOrderCoordinator.fromOffer(offer, listOf(offer.batch[0].order, acceptedTeal))
        assertEquals(DemoFixturesV11.BATCH_ID, s.batchId)
        assertEquals(2, s.slots.size)
        assertEquals(KitchenStatus.READY, s.slot(tealId)!!.order.kitchenStatus)
        assertEquals(BagColorTag.TEAL, s.slot(tealId)!!.slot.bagColorTag)
        assertEquals(DemoFixturesV11.CORRIDOR_NAME, s.corridorName)

        // Accepted list missing one order: the offer's copy is kept.
        val partial = BatchOrderCoordinator.fromOffer(offer, listOf(acceptedTeal))
        assertEquals(KitchenStatus.PREPARING, partial.slot(orangeId)!!.order.kitchenStatus)
        assertEquals(KitchenStatus.READY, partial.slot(tealId)!!.order.kitchenStatus)

        // Single offer → single(accepted.first()).
        val order = DemoFixturesV11.batchOrderOrange(now)
        val single = BatchOrderCoordinator.fromOffer(
            DispatchOffer(offerId = "o1", order = order),
            listOf(order.copy(kitchenStatus = KitchenStatus.PACKING)),
        )
        assertFalse(single.isBatched)
        assertEquals(KitchenStatus.PACKING, single.focused.order.kitchenStatus)
        assertTrue(single.focused.bagColorVerified)

        // Single offer with nothing accepted falls back to the offer's order (never throws).
        val fallback = BatchOrderCoordinator.fromOffer(DispatchOffer(offerId = "o2", order = order), emptyList())
        assertEquals(orangeId, fallback.focusedOrderId)
    }

    @Test
    fun updateOrder_keepsDeliveryProgress() {
        var s = ok(BatchOrderCoordinator.apply(corridorBatch(), orangeId, DeliveryCommand.ReachKitchen))
        s = ok(BatchOrderCoordinator.apply(s, orangeId, DeliveryCommand.ToggleItem("$orangeId-1")))
        val before = s.slot(orangeId)!!.delivery
        val updated = s.slot(orangeId)!!.order.copy(kitchenStatus = KitchenStatus.READY, kitchenEtaSec = null)
        s = BatchOrderCoordinator.updateOrder(s, updated)
        assertEquals(KitchenStatus.READY, s.slot(orangeId)!!.order.kitchenStatus)
        assertEquals(before, s.slot(orangeId)!!.delivery)
        assertEquals(BagColorTag.ORANGE, s.slot(orangeId)!!.slot.bagColorTag)

        val stranger = updated.copy(id = "ord-7777")
        assertSame(s, BatchOrderCoordinator.updateOrder(s, stranger))
    }

    @Test
    fun remove_refocuses_andReturnsNullWhenEmpty() {
        var s = bothPickedUp()
        assertEquals(orangeId, s.focusedOrderId)
        val afterRemove = BatchOrderCoordinator.remove(s, listOf(orangeId))
        assertNotNull(afterRemove)
        s = afterRemove!!
        assertFalse(s.isBatched)
        assertEquals(tealId, s.focusedOrderId)
        assertEquals(tealId, BatchOrderCoordinator.nextDropOrderId(s))
        s = ok(BatchOrderCoordinator.apply(s, tealId, DeliveryCommand.Arrive))
        assertEquals(OrderStatus.ARRIVED_AT_DROP, status(s, tealId))

        // Removing a non-focused slot keeps focus; unknown ids are ignored.
        val full = corridorBatch()
        val kept = BatchOrderCoordinator.remove(full, listOf(tealId, "ghost"))!!
        assertEquals(orangeId, kept.focusedOrderId)
        assertEquals(1, kept.slots.size)

        assertNull(BatchOrderCoordinator.remove(full, listOf(orangeId, tealId)))
    }

    // ================================================================== wait-pay

    private fun waitAt(seconds: Long, pickedUpAfterSec: Long? = null, threshold: Int = 7, rate: Int = 2): WaitPayStatus =
        WaitPayCalculator.compute(
            arrivedAtKitchenAt = now,
            pickedUpAt = pickedUpAfterSec?.let { now + it * 1000 },
            nowMs = now + seconds * 1000,
            thresholdMins = threshold,
            ratePerMin = rate,
        )!!

    @Test
    fun waitPay_nullArrival_isNull() {
        assertNull(WaitPayCalculator.compute(null, null, now))
        assertNull(WaitPayCalculator.forOrder(DemoFixturesV11.batchOrderOrange(now), now))
    }

    @Test
    fun waitPay_boundaries() {
        val zero = waitAt(0)
        assertEquals(0L, zero.elapsedSec)
        assertEquals(420L, zero.freeWindowSec)
        assertEquals(0, zero.amount)
        assertFalse(zero.active)
        assertEquals(420L, zero.secondsUntilPaid)
        assertFalse(zero.stopped)

        val s659 = waitAt(6 * 60 + 59)
        assertEquals(0, s659.amount)
        assertEquals(0, s659.billableMinutes)
        assertFalse(s659.active)
        assertEquals(1L, s659.secondsUntilPaid)

        val s700 = waitAt(7 * 60)
        assertTrue(s700.active)
        assertEquals(1, s700.billableMinutes)
        assertEquals(2, s700.amount)
        assertEquals(0L, s700.secondsUntilPaid)

        assertEquals(2, waitAt(7 * 60 + 59).amount)
        assertEquals(4, waitAt(8 * 60).amount)

        val s815 = waitAt(8 * 60 + 15)
        assertEquals(495L, s815.elapsedSec)
        assertEquals(2, s815.billableMinutes)
        assertEquals(4, s815.amount)

        assertEquals(8, waitAt(10 * 60).amount)
    }

    @Test
    fun waitPay_subSecondTruncation() {
        val s = WaitPayCalculator.compute(now, null, now + 419_999)!!
        assertEquals(419L, s.elapsedSec)
        assertEquals(0, s.amount)
    }

    @Test
    fun waitPay_stopsAtPickup() {
        val s = waitAt(seconds = 20 * 60, pickedUpAfterSec = 8 * 60 + 15)
        assertTrue(s.stopped)
        assertEquals(495L, s.elapsedSec)
        assertEquals(4, s.amount)

        // Picked up before the free window ended: nothing accrues.
        val early = waitAt(seconds = 30 * 60, pickedUpAfterSec = 5 * 60)
        assertTrue(early.stopped)
        assertEquals(0, early.amount)
        assertFalse(early.active)

        // A pickup timestamp ahead of the device clock never inflates the wait.
        val skewed = waitAt(seconds = 8 * 60, pickedUpAfterSec = 15 * 60)
        assertEquals(480L, skewed.elapsedSec)
        assertEquals(4, skewed.amount)
    }

    @Test
    fun waitPay_customThresholdAndRate() {
        assertEquals(0, waitAt(4 * 60 + 59, threshold = 5, rate = 3).amount)
        assertEquals(3, waitAt(5 * 60, threshold = 5, rate = 3).amount)
        assertEquals(9, waitAt(7 * 60 + 30, threshold = 5, rate = 3).amount)

        val order = DemoFixturesV11.batchOrderOrange(now).copy(
            arrivedAtKitchenAt = now,
            payoutBreakdown = PayoutBreakdown(
                basePay = 30, distancePay = 20, guaranteedTotal = 50, distanceKm = 2.0,
                waitRatePerMin = 5, waitThresholdMins = 3,
            ),
        )
        val viaOrder = WaitPayCalculator.forOrder(order, now + (4 * 60 + 10) * 1000L)!!
        assertEquals(180L, viaOrder.freeWindowSec)
        assertEquals(2, viaOrder.billableMinutes)
        assertEquals(10, viaOrder.amount)

        // No breakdown → defaults (7 min, ₹2).
        val plain = order.copy(payoutBreakdown = null)
        assertEquals(4, WaitPayCalculator.forOrder(plain, now + (8 * 60 + 15) * 1000L)!!.amount)

        // Picked-up order stops via its own pickedUpAt.
        val picked = order.copy(pickedUpAt = now + 3 * 60 * 1000L)
        val stopped = WaitPayCalculator.forOrder(picked, now + 60 * 60 * 1000L)!!
        assertTrue(stopped.stopped)
        assertEquals(2 * 0 + 5, stopped.amount) // 3:00 exactly with a 3-min threshold → 1 billable minute
    }

    @Test
    fun waitPay_negativeClockAndInputs_areClamped() {
        val backwards = WaitPayCalculator.compute(now, null, now - 60_000)!!
        assertEquals(0L, backwards.elapsedSec)
        assertEquals(0, backwards.amount)
        assertFalse(backwards.active)
        assertEquals(420L, backwards.secondsUntilPaid)

        val negRate = waitAt(9 * 60, rate = -4)
        assertEquals(0, negRate.amount)
        val negThreshold = waitAt(30, threshold = -1)
        assertTrue(negThreshold.active)
        assertEquals(0L, negThreshold.freeWindowSec)
        assertEquals(2, negThreshold.amount)
    }

    @Test
    fun waitPay_tickerText_en_ta() {
        val active = waitAt(8 * 60 + 15)
        assertEquals("Waiting 8:15 · +₹4 wait-pay", WaitPayCalculator.tickerText(active, Lang.EN))
        assertEquals(RiderStrings.get(Lang.TA, S.WAIT_TIMER, "8:15", "₹4"), WaitPayCalculator.tickerText(active, Lang.TA))
        assertTrue(WaitPayCalculator.tickerText(active, Lang.TA).contains("8:15"))

        val free = waitAt(4 * 60 + 30)
        assertEquals("Free wait · 2:30 left", WaitPayCalculator.tickerText(free, Lang.EN))
        assertEquals(RiderStrings.get(Lang.TA, S.WAIT_FREE_LEFT, "2:30"), WaitPayCalculator.tickerText(free, Lang.TA))

        val start = waitAt(7 * 60)
        assertEquals("Waiting 7:00 · +₹2 wait-pay", WaitPayCalculator.tickerText(start, Lang.EN))
    }

    @Test
    fun waitPay_demoCounterWait_isFourRupees() {
        val s = WaitPayCalculator.compute(now - DemoFixturesV11.DEMO_COUNTER_WAIT_MS, null, now)!!
        assertEquals(4, s.amount)
    }

    // ================================================================== relay

    private fun relayOk(t: RelayTransition): RelayState {
        assertTrue("expected Ok but was $t", t is RelayTransition.Ok)
        return t.state
    }

    private fun relayRejected(t: RelayTransition, error: RelayError): RelayState {
        assertTrue("expected Rejected but was $t", t is RelayTransition.Rejected)
        assertEquals(error, (t as RelayTransition.Rejected).error)
        return t.state
    }

    private val ids = listOf(orangeId, tealId)

    private fun handover(code: String) = RelayHandover(
        relayId = "relay-77",
        orderId = orangeId,
        orderIds = listOf("server-renamed"),
        reason = BreakdownReason.FLAT_TIRE,
        handoverCode = code,
        incomingRiderName = DemoFixturesV11.RELAY_RIDER_NAME,
        incomingRiderPhone = DemoFixturesV11.RELAY_RIDER_PHONE,
        incomingRiderEtaMins = DemoFixturesV11.RELAY_RIDER_ETA_MINS,
        status = RelayStatus.RELAY_ASSIGNED,
    )

    private fun requested(random: Random = Random(7)): RelayState = relayOk(
        RelayHandoverEngine.reduce(
            RelayHandoverEngine.idle(),
            RelayCommand.Request(BreakdownReason.FLAT_TIRE, ids, codAmountInBag = 415),
            now,
            random,
        ),
    )

    @Test
    fun relay_happyPath() {
        val idle = RelayHandoverEngine.idle()
        assertEquals(RelayStatus.ACTIVE, idle.status)
        assertTrue(idle.orderIds.isEmpty())
        assertNull(idle.reason)
        assertFalse(idle.codLiabilityLocked)

        var s = requested()
        assertEquals(RelayStatus.REQUESTING_RELAY, s.status)
        assertEquals(ids, s.orderIds)
        assertEquals(BreakdownReason.FLAT_TIRE, s.reason)
        assertEquals(415, s.codAmountInBag)
        assertEquals(now, s.requestedAtEpochMs)
        assertTrue(RelayHandoverEngine.isAcceptableCode(s.handoverCode!!))
        assertFalse(s.codLiabilityLocked)

        s = relayOk(RelayHandoverEngine.reduce(s, RelayCommand.Assigned(handover("5831")), now + 60_000))
        assertEquals(RelayStatus.RELAY_ASSIGNED, s.status)
        assertEquals("relay-77", s.relayId)
        assertEquals("5831", s.handoverCode)
        assertEquals(DemoFixturesV11.RELAY_RIDER_NAME, s.incomingRiderName)
        assertEquals(DemoFixturesV11.RELAY_RIDER_PHONE, s.incomingRiderPhone)
        assertEquals(6, s.incomingRiderEtaMins)
        assertEquals(ids, s.orderIds) // customer continuity: ids never change
        assertFalse(s.codLiabilityLocked)

        val handedAt = now + 7 * 60_000
        s = relayOk(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover("5831"), handedAt))
        assertEquals(RelayStatus.HANDED_OVER, s.status)
        assertTrue(s.codLiabilityLocked)
        assertEquals(handedAt, s.handedOverAtEpochMs)
        assertEquals(now, s.requestedAtEpochMs)
        assertEquals(ids, s.orderIds)
        assertEquals(415, s.codAmountInBag)
    }

    @Test
    fun relay_noOrders() {
        val idle = RelayHandoverEngine.idle()
        val r = RelayHandoverEngine.reduce(idle, RelayCommand.Request(BreakdownReason.ACCIDENT, emptyList(), 0), now)
        assertSame(idle, relayRejected(r, RelayError.NO_ORDERS))
        relayRejected(
            RelayHandoverEngine.reduce(idle, RelayCommand.Request(BreakdownReason.ACCIDENT, listOf(" ", ""), 0), now),
            RelayError.NO_ORDERS,
        )
        // Duplicates collapse, negative COD clamps.
        val s = relayOk(
            RelayHandoverEngine.reduce(idle, RelayCommand.Request(BreakdownReason.RAIN_FLOOD, listOf("a", "a", "b"), -50), now),
        )
        assertEquals(listOf("a", "b"), s.orderIds)
        assertEquals(0, s.codAmountInBag)
    }

    @Test
    fun relay_wrongAndShortCodes() {
        var s = relayOk(RelayHandoverEngine.reduce(requested(), RelayCommand.Assigned(handover("5831")), now))
        s = relayRejected(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover("583"), now), RelayError.CODE_FORMAT)
        relayRejected(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover("58310"), now), RelayError.CODE_FORMAT)
        relayRejected(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover("58a1"), now), RelayError.CODE_FORMAT)
        relayRejected(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover(""), now), RelayError.CODE_FORMAT)
        s = relayRejected(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover("5832"), now), RelayError.CODE_MISMATCH)
        assertEquals(RelayStatus.RELAY_ASSIGNED, s.status)
        assertFalse(s.codLiabilityLocked)
        assertNull(s.handedOverAtEpochMs)
        // Stray whitespace from the keypad is tolerated.
        s = relayOk(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover(" 5831 "), now))
        assertEquals(RelayStatus.HANDED_OVER, s.status)
    }

    @Test
    fun relay_cancelPaths() {
        val fromRequesting = relayOk(RelayHandoverEngine.reduce(requested(), RelayCommand.Cancel, now))
        assertEquals(RelayStatus.CANCELLED, fromRequesting.status)
        assertEquals(ids, fromRequesting.orderIds)
        assertFalse(fromRequesting.codLiabilityLocked)

        val assigned = relayOk(RelayHandoverEngine.reduce(requested(), RelayCommand.Assigned(handover("5831")), now))
        val fromAssigned = relayOk(RelayHandoverEngine.reduce(assigned, RelayCommand.Cancel, now))
        assertEquals(RelayStatus.CANCELLED, fromAssigned.status)
        assertFalse(fromAssigned.codLiabilityLocked)

        relayRejected(RelayHandoverEngine.reduce(RelayHandoverEngine.idle(), RelayCommand.Cancel, now), RelayError.ILLEGAL_TRANSITION)
        relayRejected(RelayHandoverEngine.reduce(fromAssigned, RelayCommand.Cancel, now), RelayError.ILLEGAL_TRANSITION)
        val handed = relayOk(RelayHandoverEngine.reduce(assigned, RelayCommand.ConfirmHandover("5831"), now))
        val r = relayRejected(RelayHandoverEngine.reduce(handed, RelayCommand.Cancel, now), RelayError.ILLEGAL_TRANSITION)
        assertTrue(r.codLiabilityLocked) // a completed handover can't be undone
    }

    @Test
    fun relay_illegalTransitions() {
        val idle = RelayHandoverEngine.idle()
        relayRejected(RelayHandoverEngine.reduce(idle, RelayCommand.Assigned(handover("5831")), now), RelayError.ILLEGAL_TRANSITION)
        relayRejected(RelayHandoverEngine.reduce(idle, RelayCommand.ConfirmHandover("5831"), now), RelayError.ILLEGAL_TRANSITION)

        val req = requested()
        relayRejected(
            RelayHandoverEngine.reduce(req, RelayCommand.Request(BreakdownReason.ACCIDENT, ids, 0), now),
            RelayError.ILLEGAL_TRANSITION,
        )
        // Can't confirm before a rider is assigned, even with the right (local) code.
        relayRejected(RelayHandoverEngine.reduce(req, RelayCommand.ConfirmHandover(req.handoverCode!!), now), RelayError.ILLEGAL_TRANSITION)

        val assigned = relayOk(RelayHandoverEngine.reduce(req, RelayCommand.Assigned(handover("5831")), now))
        relayRejected(RelayHandoverEngine.reduce(assigned, RelayCommand.Assigned(handover("1111")), now), RelayError.ILLEGAL_TRANSITION)

        val handed = relayOk(RelayHandoverEngine.reduce(assigned, RelayCommand.ConfirmHandover("5831"), now))
        relayRejected(RelayHandoverEngine.reduce(handed, RelayCommand.ConfirmHandover("5831"), now), RelayError.ILLEGAL_TRANSITION)
        relayRejected(
            RelayHandoverEngine.reduce(handed, RelayCommand.Request(BreakdownReason.ACCIDENT, ids, 0), now),
            RelayError.ILLEGAL_TRANSITION,
        )
        val cancelled = relayOk(RelayHandoverEngine.reduce(requested(), RelayCommand.Cancel, now))
        relayRejected(
            RelayHandoverEngine.reduce(cancelled, RelayCommand.Assigned(handover("5831")), now),
            RelayError.ILLEGAL_TRANSITION,
        )
    }

    @Test
    fun relay_serverCodeAdoption() {
        val req = requested(Random(99))
        val local = req.handoverCode!!

        val adopted = relayOk(RelayHandoverEngine.reduce(req, RelayCommand.Assigned(handover("0472")), now))
        assertEquals("0472", adopted.handoverCode)

        for (bad in listOf("", "47", "04720", "abcd", "12 4")) {
            val kept = relayOk(RelayHandoverEngine.reduce(req, RelayCommand.Assigned(handover(bad)), now))
            assertEquals("server code '$bad' must not replace the local one", local, kept.handoverCode)
            relayOk(RelayHandoverEngine.reduce(kept, RelayCommand.ConfirmHandover(local), now))
        }
    }

    @Test
    fun relay_codeGenerator_constraintsOverManySeeds() {
        val seen = HashSet<String>()
        for (seed in 0 until 5_000) {
            val code = RelayHandoverEngine.generateCode(Random(seed))
            assertEquals(4, code.length)
            assertTrue(code, code.all { it in '0'..'9' })
            assertNotEquals("0000", code)
            assertNotEquals("1234", code)
            assertTrue("all-same digits: $code", code.toSet().size > 1)
            seen += code
        }
        assertTrue("codes should vary, got ${seen.size}", seen.size > 2_000)
        // Deterministic for a given seed.
        assertEquals(RelayHandoverEngine.generateCode(Random(42)), RelayHandoverEngine.generateCode(Random(42)))
    }

    @Test
    fun relay_codeGenerator_survivesPathologicalRandom() {
        fun constant(value: Int) = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextInt(until: Int): Int = value
        }
        for (v in listOf(0, 1234, 1111, 9999)) {
            val code = RelayHandoverEngine.generateCode(constant(v))
            assertTrue("$v → $code", RelayHandoverEngine.isAcceptableCode(code))
        }
    }

    @Test
    fun relay_liabilityLock_onlyOnHandover() {
        var s = requested()
        assertFalse(s.codLiabilityLocked)
        s = relayOk(RelayHandoverEngine.reduce(s, RelayCommand.Assigned(handover("5831")), now))
        assertFalse(s.codLiabilityLocked)
        s = relayRejected(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover("0000"), now), RelayError.CODE_MISMATCH)
        assertFalse(s.codLiabilityLocked)
        s = relayOk(RelayHandoverEngine.reduce(s, RelayCommand.ConfirmHandover("5831"), now + 1))
        assertTrue(s.codLiabilityLocked)
        assertEquals(now + 1, s.handedOverAtEpochMs)
    }

    @Test
    fun relay_requestCodeComesFromInjectedRandom() {
        val a = requested(Random(1234)).handoverCode
        val b = requested(Random(1234)).handoverCode
        assertEquals(a, b)
        assertEquals(RelayHandoverEngine.generateCode(Random(1234)), a)
    }

    // Unused-import guard for fixtures used only via helpers.
    @Suppress("unused")
    private fun touch(slot: BatchedOrderSlot, order: RiderOrder) = slot to order
}
