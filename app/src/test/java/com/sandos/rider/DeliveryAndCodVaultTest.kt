package com.sandos.rider

import com.sandos.rider.data.api.Branch
import com.sandos.rider.data.api.CashShift
import com.sandos.rider.data.api.CodLedgerEntry
import com.sandos.rider.data.api.Customer
import com.sandos.rider.data.api.DropAddress
import com.sandos.rider.data.api.OrderItem
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.CodVaultCalculator
import com.sandos.rider.domain.DeliveryCommand
import com.sandos.rider.domain.DeliveryContext
import com.sandos.rider.domain.DeliveryError
import com.sandos.rider.domain.DeliveryPinHash
import com.sandos.rider.domain.DeliveryStateMachine
import com.sandos.rider.domain.Transition
import com.sandos.rider.domain.VaultLevel
import com.sandos.rider.domain.toStringKey
import com.sandos.rider.i18n.S
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryAndCodVaultTest {

    // ------------------------------------------------------------------ fixtures

    private val branch = Branch(id = "br1", name = "Sandos TPK", area = "OMR", lat = 12.9, lng = 80.2)

    private fun order(
        id: String = "ord-1",
        paymentMode: PaymentMode = PaymentMode.COD,
        codAmount: Int = if (paymentMode == PaymentMode.COD) 540 else 0,
        status: OrderStatus = OrderStatus.ASSIGNED,
        contactless: Boolean = false,
        pinHash: String? = DeliveryPinHash.hash(id, "4829"),
    ) = RiderOrder(
        id = id,
        orderNumber = "SD-1001",
        status = status,
        branch = branch,
        customer = Customer("Priya", "+910000000000"),
        drop = DropAddress(line1 = "12 Main Rd", area = "Thoraipakkam", lat = 12.94, lng = 80.23),
        items = listOf(OrderItem("a", "Shawarma", 2), OrderItem("b", "Lime soda")),
        paymentMode = paymentMode,
        codAmount = codAmount,
        orderTotal = 540,
        distanceKm = 2.1,
        payout = 45,
        contactlessAllowed = contactless,
        deliveryPinSha256 = pinHash,
    )

    private fun ok(t: Transition): DeliveryContext {
        assertTrue("expected Ok but was $t", t is Transition.Ok)
        return t.context
    }

    private fun rejected(t: Transition, error: DeliveryError): DeliveryContext {
        assertTrue("expected Rejected($error) but was $t", t is Transition.Rejected)
        assertEquals(error, (t as Transition.Rejected).error)
        return t.context
    }

    private fun DeliveryContext.run(vararg cmds: DeliveryCommand): DeliveryContext =
        cmds.fold(this) { ctx, cmd -> ok(DeliveryStateMachine.reduce(ctx, cmd)) }

    private fun atKitchenVerified(o: RiderOrder = order()) = DeliveryStateMachine.start(o).run(
        DeliveryCommand.ReachKitchen,
        DeliveryCommand.ToggleItem("a"),
        DeliveryCommand.ToggleItem("b"),
        DeliveryCommand.ConfirmBag,
    )

    private fun atDrop(o: RiderOrder = order()) =
        atKitchenVerified(o).run(DeliveryCommand.PickUp, DeliveryCommand.Arrive)

    private fun entry(id: String, amount: Int, mode: PaymentCollectedMode, at: Long = 1L) =
        CodLedgerEntry(id, "SD-$id", "Customer $id", amount, mode, at)

    private fun shift(ledger: List<CodLedgerEntry> = emptyList(), cash: Int = 0) = CashShift(
        shiftId = "sh-1",
        startedAt = 0L,
        cashInHand = cash,
        ledger = ledger,
        settlementCode = "TPK-4F7Q",
    )

    // ------------------------------------------------------------------ start

    @Test
    fun startCodOrderHasNoCollectedMode() {
        val ctx = DeliveryStateMachine.start(order())
        assertEquals(OrderStatus.ASSIGNED, ctx.status)
        assertEquals(listOf("a", "b"), ctx.itemIds)
        assertEquals(540, ctx.codAmount)
        assertNull(ctx.collectedMode)
        assertFalse(ctx.bagVerified)
        assertFalse(ctx.allItemsChecked)
    }

    @Test
    fun startPrepaidOrderIsPreCollected() {
        val ctx = DeliveryStateMachine.start(order(paymentMode = PaymentMode.PREPAID))
        assertEquals(PaymentCollectedMode.PREPAID, ctx.collectedMode)
    }

    @Test
    fun startResumedAfterPickupKeepsBagVerified() {
        val ctx = DeliveryStateMachine.start(order(status = OrderStatus.ARRIVED_AT_DROP))
        assertEquals(OrderStatus.ARRIVED_AT_DROP, ctx.status)
        assertTrue(ctx.bagVerified)
        assertTrue(ctx.allItemsChecked)
    }

    // ------------------------------------------------------------------ legal paths

    @Test
    fun codFullPathWithPinAndCash() {
        val ctx = atDrop().run(
            DeliveryCommand.EnterPin("4829"),
            DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_CASH),
        )
        assertTrue(DeliveryStateMachine.canComplete(ctx))
        val done = ok(DeliveryStateMachine.reduce(ctx, DeliveryCommand.Complete))
        assertEquals(OrderStatus.DELIVERED, done.status)
        assertEquals("4829", done.enteredPin)
        assertEquals(PaymentCollectedMode.COD_CASH, done.collectedMode)
    }

    @Test
    fun codFullPathWithPhotoAndUpi() {
        val o = order(contactless = true)
        val done = atDrop(o).run(
            DeliveryCommand.AttachPhoto("content://proof/1.jpg"),
            DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_UPI),
            DeliveryCommand.Complete,
        )
        assertEquals(OrderStatus.DELIVERED, done.status)
        assertEquals("content://proof/1.jpg", done.proofPhotoUri)
        assertFalse(done.pinVerified)
    }

    @Test
    fun prepaidFullPathNeedsNoPayment() {
        val o = order(paymentMode = PaymentMode.PREPAID)
        val done = atDrop(o).run(DeliveryCommand.EnterPin("4829"), DeliveryCommand.Complete)
        assertEquals(OrderStatus.DELIVERED, done.status)
        assertEquals(PaymentCollectedMode.PREPAID, done.collectedMode)
    }

    @Test
    fun prepaidExplicitPrepaidCollectionAccepted() {
        val o = order(paymentMode = PaymentMode.PREPAID)
        val ctx = atDrop(o).run(DeliveryCommand.CollectPayment(PaymentCollectedMode.PREPAID))
        assertEquals(PaymentCollectedMode.PREPAID, ctx.collectedMode)
    }

    @Test
    fun itemsMayBeTickedBeforeReachingKitchen() {
        val ctx = DeliveryStateMachine.start(order()).run(
            DeliveryCommand.ToggleItem("a"),
            DeliveryCommand.ToggleItem("b"),
            DeliveryCommand.ReachKitchen,
            DeliveryCommand.ConfirmBag,
            DeliveryCommand.PickUp,
        )
        assertEquals(OrderStatus.PICKED_UP, ctx.status)
    }

    @Test
    fun cancelFromEveryNonTerminalState() {
        val states = listOf(
            DeliveryStateMachine.start(order()),
            atKitchenVerified(),
            atKitchenVerified().run(DeliveryCommand.PickUp),
            atDrop(),
        )
        for (ctx in states) {
            val cancelled = ok(DeliveryStateMachine.reduce(ctx, DeliveryCommand.Cancel))
            assertEquals(OrderStatus.CANCELLED, cancelled.status)
        }
    }

    @Test
    fun isLegalMatrix() {
        val chain = listOf(
            OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN, OrderStatus.PICKED_UP,
            OrderStatus.ARRIVED_AT_DROP, OrderStatus.DELIVERED,
        )
        for (from in OrderStatus.values()) for (to in OrderStatus.values()) {
            val terminal = from == OrderStatus.DELIVERED || from == OrderStatus.CANCELLED
            val i = chain.indexOf(from)
            val expected = !terminal && (to == OrderStatus.CANCELLED || (i >= 0 && i + 1 < chain.size && chain[i + 1] == to))
            assertEquals("$from -> $to", expected, DeliveryStateMachine.isLegal(from, to))
        }
    }

    // ------------------------------------------------------------------ illegal jumps

    @Test
    fun assignedCannotPickUp() {
        val ctx = DeliveryStateMachine.start(order())
        assertSame(ctx, rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.PickUp), DeliveryError.ILLEGAL_TRANSITION))
    }

    @Test
    fun atKitchenCannotArrive() {
        val ctx = atKitchenVerified()
        assertSame(ctx, rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.Arrive), DeliveryError.ILLEGAL_TRANSITION))
    }

    @Test
    fun reachKitchenOnlyFromAssigned() {
        val ctx = atKitchenVerified()
        rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.ReachKitchen), DeliveryError.ILLEGAL_TRANSITION)
    }

    @Test
    fun completeBeforeArrivalRejected() {
        val picked = atKitchenVerified().run(DeliveryCommand.PickUp)
        rejected(DeliveryStateMachine.reduce(picked, DeliveryCommand.Complete), DeliveryError.ILLEGAL_TRANSITION)
        val assigned = DeliveryStateMachine.start(order())
        rejected(DeliveryStateMachine.reduce(assigned, DeliveryCommand.Complete), DeliveryError.ILLEGAL_TRANSITION)
    }

    @Test
    fun doorstepCommandsOnlyAtDrop() {
        val picked = atKitchenVerified(order(contactless = true)).run(DeliveryCommand.PickUp)
        rejected(DeliveryStateMachine.reduce(picked, DeliveryCommand.EnterPin("4829")), DeliveryError.ILLEGAL_TRANSITION)
        rejected(DeliveryStateMachine.reduce(picked, DeliveryCommand.AttachPhoto("content://p")), DeliveryError.ILLEGAL_TRANSITION)
        rejected(
            DeliveryStateMachine.reduce(picked, DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_CASH)),
            DeliveryError.ILLEGAL_TRANSITION,
        )
    }

    @Test
    fun toggleItemAfterPickupRejected() {
        val picked = atKitchenVerified().run(DeliveryCommand.PickUp)
        rejected(DeliveryStateMachine.reduce(picked, DeliveryCommand.ToggleItem("a")), DeliveryError.ILLEGAL_TRANSITION)
    }

    @Test
    fun everyCommandAfterDeliveredIsIllegal() {
        val done = atDrop().run(
            DeliveryCommand.EnterPin("4829"),
            DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_CASH),
            DeliveryCommand.Complete,
        )
        for (cmd in allCommands()) {
            val after = rejected(DeliveryStateMachine.reduce(done, cmd), DeliveryError.ILLEGAL_TRANSITION)
            assertSame(done, after)
        }
    }

    @Test
    fun everyCommandAfterCancelledReportsCancelled() {
        val cancelled = ok(DeliveryStateMachine.reduce(atDrop(), DeliveryCommand.Cancel))
        for (cmd in allCommands()) {
            val after = rejected(DeliveryStateMachine.reduce(cancelled, cmd), DeliveryError.ORDER_CANCELLED)
            assertSame(cancelled, after)
        }
        assertEquals(DeliveryError.ORDER_CANCELLED, DeliveryStateMachine.completionBlocker(cancelled))
    }

    private fun allCommands(): List<DeliveryCommand> = listOf(
        DeliveryCommand.ReachKitchen,
        DeliveryCommand.ToggleItem("a"),
        DeliveryCommand.ConfirmBag,
        DeliveryCommand.PickUp,
        DeliveryCommand.Arrive,
        DeliveryCommand.EnterPin("4829"),
        DeliveryCommand.AttachPhoto("content://p"),
        DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_CASH),
        DeliveryCommand.Complete,
        DeliveryCommand.Cancel,
    )

    // ------------------------------------------------------------------ bag check

    @Test
    fun confirmBagRequiresAllItems() {
        val ctx = DeliveryStateMachine.start(order()).run(DeliveryCommand.ReachKitchen, DeliveryCommand.ToggleItem("a"))
        assertSame(ctx, rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.ConfirmBag), DeliveryError.ITEMS_NOT_CHECKED))
    }

    @Test
    fun confirmBagOnlyAtKitchen() {
        val ctx = DeliveryStateMachine.start(order()).run(DeliveryCommand.ToggleItem("a"), DeliveryCommand.ToggleItem("b"))
        rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.ConfirmBag), DeliveryError.ILLEGAL_TRANSITION)
    }

    @Test
    fun pickUpWithoutBagVerifiedRejected() {
        val ctx = DeliveryStateMachine.start(order()).run(
            DeliveryCommand.ReachKitchen,
            DeliveryCommand.ToggleItem("a"),
            DeliveryCommand.ToggleItem("b"),
        )
        rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.PickUp), DeliveryError.BAG_NOT_VERIFIED)
    }

    @Test
    fun uncheckingClearsBagVerified() {
        val verified = atKitchenVerified()
        assertTrue(verified.bagVerified)
        val unchecked = ok(DeliveryStateMachine.reduce(verified, DeliveryCommand.ToggleItem("b")))
        assertFalse(unchecked.bagVerified)
        assertEquals(setOf("a"), unchecked.checkedItemIds)
        rejected(DeliveryStateMachine.reduce(unchecked, DeliveryCommand.PickUp), DeliveryError.BAG_NOT_VERIFIED)
        val rechecked = ok(DeliveryStateMachine.reduce(unchecked, DeliveryCommand.ToggleItem("b")))
        assertTrue(rechecked.allItemsChecked)
        assertFalse(rechecked.bagVerified)
    }

    @Test
    fun unknownItemRejected() {
        val ctx = DeliveryStateMachine.start(order()).run(DeliveryCommand.ReachKitchen)
        assertSame(ctx, rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.ToggleItem("zz")), DeliveryError.ILLEGAL_TRANSITION))
    }

    // ------------------------------------------------------------------ PIN

    @Test
    fun pinFormatRejected() {
        val ctx = atDrop()
        for (bad in listOf("", "123", "12345", "12a4", "١٢٣٤", " 482")) {
            assertSame(ctx, rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.EnterPin(bad)), DeliveryError.PIN_FORMAT))
        }
    }

    @Test
    fun pinMatchesHash() {
        val ctx = ok(DeliveryStateMachine.reduce(atDrop(), DeliveryCommand.EnterPin("4829")))
        assertTrue(ctx.pinVerified)
        assertEquals("4829", ctx.enteredPin)
    }

    @Test
    fun pinMismatchClearsPin() {
        val verified = ok(DeliveryStateMachine.reduce(atDrop(), DeliveryCommand.EnterPin("4829")))
        val after = rejected(DeliveryStateMachine.reduce(verified, DeliveryCommand.EnterPin("1111")), DeliveryError.PIN_MISMATCH)
        assertNull(after.enteredPin)
        assertFalse(after.pinVerified)
        assertEquals(DeliveryError.PIN_OR_PHOTO_REQUIRED, DeliveryStateMachine.completionBlocker(after))
    }

    @Test
    fun pinServerVerifiedWhenNoHash() {
        val ctx = ok(DeliveryStateMachine.reduce(atDrop(order(pinHash = null)), DeliveryCommand.EnterPin("0000")))
        assertTrue(ctx.pinVerified)
        assertEquals("0000", ctx.enteredPin)
    }

    // ------------------------------------------------------------------ photo

    @Test
    fun photoAllowedWhenContactless() {
        val ctx = ok(DeliveryStateMachine.reduce(atDrop(order(contactless = true)), DeliveryCommand.AttachPhoto("content://p")))
        assertEquals("content://p", ctx.proofPhotoUri)
    }

    @Test
    fun photoNotAllowedWithoutContactless() {
        val ctx = atDrop(order(contactless = false))
        assertSame(ctx, rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.AttachPhoto("content://p")), DeliveryError.PHOTO_NOT_ALLOWED))
    }

    // ------------------------------------------------------------------ payment

    @Test
    fun codRequiresPaymentBeforeComplete() {
        val ctx = atDrop().run(DeliveryCommand.EnterPin("4829"))
        assertSame(ctx, rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.Complete), DeliveryError.PAYMENT_NOT_RECORDED))
    }

    @Test
    fun codRejectsPrepaidMode() {
        val ctx = atDrop()
        assertSame(
            ctx,
            rejected(
                DeliveryStateMachine.reduce(ctx, DeliveryCommand.CollectPayment(PaymentCollectedMode.PREPAID)),
                DeliveryError.PAYMENT_MODE_INVALID,
            ),
        )
    }

    @Test
    fun prepaidRejectsCodModes() {
        val ctx = atDrop(order(paymentMode = PaymentMode.PREPAID))
        for (mode in listOf(PaymentCollectedMode.COD_CASH, PaymentCollectedMode.COD_UPI)) {
            rejected(DeliveryStateMachine.reduce(ctx, DeliveryCommand.CollectPayment(mode)), DeliveryError.PAYMENT_MODE_INVALID)
        }
    }

    @Test
    fun codPaymentCanBeSwitchedBeforeComplete() {
        val ctx = atDrop().run(
            DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_CASH),
            DeliveryCommand.CollectPayment(PaymentCollectedMode.COD_UPI),
        )
        assertEquals(PaymentCollectedMode.COD_UPI, ctx.collectedMode)
    }

    // ------------------------------------------------------------------ completion blocker precedence

    @Test
    fun completionBlockerPrecedence() {
        val base = DeliveryContext(
            orderId = "x",
            status = OrderStatus.PICKED_UP,
            paymentMode = PaymentMode.COD,
            codAmount = 300,
            contactlessAllowed = true,
            pinSha256 = null,
            itemIds = listOf("a"),
        )
        assertEquals(DeliveryError.ILLEGAL_TRANSITION, DeliveryStateMachine.completionBlocker(base))
        val atDrop = base.copy(status = OrderStatus.ARRIVED_AT_DROP)
        assertEquals(DeliveryError.BAG_NOT_VERIFIED, DeliveryStateMachine.completionBlocker(atDrop))
        val bagged = atDrop.copy(bagVerified = true)
        assertEquals(DeliveryError.PIN_OR_PHOTO_REQUIRED, DeliveryStateMachine.completionBlocker(bagged))
        val proven = bagged.copy(proofPhotoUri = "content://p")
        assertEquals(DeliveryError.PAYMENT_NOT_RECORDED, DeliveryStateMachine.completionBlocker(proven))
        val wrongMode = proven.copy(collectedMode = PaymentCollectedMode.PREPAID)
        assertEquals(DeliveryError.PAYMENT_NOT_RECORDED, DeliveryStateMachine.completionBlocker(wrongMode))
        val paid = proven.copy(collectedMode = PaymentCollectedMode.COD_CASH)
        assertNull(DeliveryStateMachine.completionBlocker(paid))
        assertTrue(DeliveryStateMachine.canComplete(paid))
        assertFalse(DeliveryStateMachine.canComplete(proven))
        val prepaid = bagged.copy(paymentMode = PaymentMode.PREPAID, pinVerified = true)
        assertNull(DeliveryStateMachine.completionBlocker(prepaid))
    }

    // ------------------------------------------------------------------ error -> string key

    @Test
    fun toStringKeyCoversAllErrors() {
        val expected = mapOf(
            DeliveryError.ILLEGAL_TRANSITION to S.ERR_ILLEGAL_STEP,
            DeliveryError.ITEMS_NOT_CHECKED to S.ERR_BAG_NOT_VERIFIED,
            DeliveryError.BAG_NOT_VERIFIED to S.ERR_BAG_NOT_VERIFIED,
            DeliveryError.PIN_FORMAT to S.ERR_PIN_FORMAT,
            DeliveryError.PIN_MISMATCH to S.PIN_WRONG,
            DeliveryError.PIN_OR_PHOTO_REQUIRED to S.ERR_PIN_OR_PHOTO,
            DeliveryError.PHOTO_NOT_ALLOWED to S.ERR_PHOTO_NOT_ALLOWED,
            DeliveryError.PAYMENT_NOT_RECORDED to S.ERR_PAYMENT_NOT_RECORDED,
            DeliveryError.PAYMENT_MODE_INVALID to S.ERR_PAYMENT_NOT_RECORDED,
            DeliveryError.ORDER_CANCELLED to S.ERR_ORDER_CANCELLED,
        )
        assertEquals(DeliveryError.values().toSet(), expected.keys)
        for ((error, key) in expected) assertEquals(error.name, key, error.toStringKey())
    }

    // ------------------------------------------------------------------ COD vault

    @Test
    fun summarizeLevelsAtBoundaries() {
        fun level(cash: Int) = CodVaultCalculator.summarize(listOf(entry("1", cash, PaymentCollectedMode.COD_CASH)))
        assertEquals(VaultLevel.SAFE, level(1500).level)
        assertEquals(0.75f, level(1500).fillFraction, 0.0001f)
        assertEquals(VaultLevel.NEAR_LIMIT, level(1600).level)
        assertEquals(VaultLevel.NEAR_LIMIT, level(2000).level)
        assertEquals(1f, level(2000).fillFraction, 0.0001f)
        assertEquals(VaultLevel.OVER_LIMIT, level(2001).level)
        assertEquals(1f, level(2001).fillFraction, 0.0001f)
        assertEquals(VaultLevel.SAFE, CodVaultCalculator.summarize(emptyList()).level)
        assertEquals(0f, CodVaultCalculator.summarize(emptyList()).fillFraction, 0.0001f)
    }

    @Test
    fun summarizeTotalsAndCounts() {
        val ledger = listOf(
            entry("1", 640, PaymentCollectedMode.COD_CASH),
            entry("2", 455, PaymentCollectedMode.COD_UPI),
            entry("3", 820, PaymentCollectedMode.COD_CASH),
            entry("4", 999, PaymentCollectedMode.PREPAID),
        )
        val s = CodVaultCalculator.summarize(ledger, threshold = 3000)
        assertEquals(1460, s.cashInHand)
        assertEquals(455, s.upiCollected)
        assertEquals(2, s.cashOrders)
        assertEquals(1, s.upiOrders)
        assertEquals(1915, s.totalCollected)
        assertEquals(3000, s.threshold)
        assertEquals(VaultLevel.SAFE, s.level)
    }

    @Test
    fun recordIsIdempotentByOrderId() {
        val first = CodVaultCalculator.record(emptyList(), entry("1", 500, PaymentCollectedMode.COD_CASH))
        val second = CodVaultCalculator.record(first, entry("2", 300, PaymentCollectedMode.COD_UPI))
        val again = CodVaultCalculator.record(second, entry("1", 500, PaymentCollectedMode.COD_CASH))
        assertEquals(second, again)
        val replaced = CodVaultCalculator.record(second, entry("1", 520, PaymentCollectedMode.COD_UPI))
        assertEquals(listOf("1", "2"), replaced.map { it.orderId })
        assertEquals(520, replaced[0].amount)
        assertEquals(PaymentCollectedMode.COD_UPI, replaced[0].mode)
    }

    @Test
    fun recordIgnoresPrepaid() {
        val ledger = listOf(entry("1", 500, PaymentCollectedMode.COD_CASH))
        assertEquals(ledger, CodVaultCalculator.record(ledger, entry("9", 700, PaymentCollectedMode.PREPAID)))
    }

    @Test
    fun flipCashToUpiAndBackPreservesTotals() {
        val ledger = listOf(
            entry("1", 640, PaymentCollectedMode.COD_CASH),
            entry("2", 455, PaymentCollectedMode.COD_UPI),
        )
        val before = CodVaultCalculator.summarize(ledger)
        val flipped = CodVaultCalculator.flip(ledger, "1", PaymentCollectedMode.COD_UPI)
        val after = CodVaultCalculator.summarize(flipped)
        assertEquals(before.cashInHand - 640, after.cashInHand)
        assertEquals(before.upiCollected + 640, after.upiCollected)
        assertEquals(before.totalCollected, after.totalCollected)
        assertEquals(0, after.cashOrders)
        assertEquals(2, after.upiOrders)

        val back = CodVaultCalculator.flip(flipped, "1", PaymentCollectedMode.COD_CASH)
        assertEquals(ledger, back)
    }

    @Test
    fun flipIgnoresInvalidRequests() {
        val ledger = listOf(
            entry("1", 640, PaymentCollectedMode.COD_CASH),
            entry("p", 300, PaymentCollectedMode.PREPAID),
        )
        assertEquals(ledger, CodVaultCalculator.flip(ledger, "1", PaymentCollectedMode.PREPAID))
        assertEquals(ledger, CodVaultCalculator.flip(ledger, "missing", PaymentCollectedMode.COD_UPI))
        assertEquals(ledger, CodVaultCalculator.flip(ledger, "p", PaymentCollectedMode.COD_CASH))
        assertEquals(ledger, CodVaultCalculator.flip(ledger, "1", PaymentCollectedMode.COD_CASH))
    }

    @Test
    fun applyToShiftRecomputesTotals() {
        val ledger = listOf(
            entry("1", 640, PaymentCollectedMode.COD_CASH),
            entry("2", 455, PaymentCollectedMode.COD_UPI),
        )
        val updated = CodVaultCalculator.applyToShift(shift(cash = 9999), ledger)
        assertEquals(ledger, updated.ledger)
        assertEquals(640, updated.cashInHand)
        assertEquals(455, updated.upiCollected)
        assertEquals("sh-1", updated.shiftId)
        assertEquals("TPK-4F7Q", updated.settlementCode)
    }

    @Test
    fun settlementPayloadContainsEncodedFields() {
        val s = shift(cash = 1460).copy(shiftId = "sh 1/A", settlementCode = "TPK-4F7Q")
        val payload = CodVaultCalculator.settlementPayload(s, "rider&7")
        assertTrue(payload.startsWith("sandos://cash-settle?"))
        assertEquals(
            "sandos://cash-settle?shift=sh%201%2FA&rider=rider%267&code=TPK-4F7Q&amount=1460",
            payload,
        )
    }

    @Test
    fun clearPinResetsEnteredPinAndServerVerifyRemainsFalseBeforeDelivery() {
        val noHashOrder = order(paymentMode = PaymentMode.PREPAID).copy(deliveryPinSha256 = null)
        val atDoor = atDrop(noHashOrder)
        val withPin = (DeliveryStateMachine.reduce(atDoor, DeliveryCommand.EnterPin("1234")) as Transition.Ok).context
        assertEquals("1234", withPin.enteredPin)
        assertTrue(withPin.pinVerified)
        assertFalse(withPin.pinVerifiedByBackend)
        assertTrue(DeliveryStateMachine.canComplete(withPin))

        val cleared = (DeliveryStateMachine.reduce(withPin, DeliveryCommand.ClearPin) as Transition.Ok).context
        assertNull(cleared.enteredPin)
        assertFalse(cleared.pinVerified)
        assertFalse(cleared.pinVerifiedByBackend)
        assertFalse(DeliveryStateMachine.canComplete(cleared))
    }

    @Test
    fun codAmountResolvesFromPrimaryAlternateWalletAndHidesWhenPrepaid() {
        val primary = order(paymentMode = PaymentMode.COD, codAmount = 351)
        assertEquals(351, primary.effectiveCodAmount)
        assertTrue(primary.hasCodDue)

        val altDue = primary.copy(codAmount = 0, amountDue = 351, orderTotal = 500)
        assertEquals(351, altDue.effectiveCodAmount)
        assertTrue(altDue.hasCodDue)

        val walletFallback = primary.copy(codAmount = 0, orderTotal = 451, walletAmountUsed = 100)
        assertEquals(351, walletFallback.effectiveCodAmount)
        assertTrue(walletFallback.hasCodDue)

        val prepaid = primary.copy(paymentMode = PaymentMode.PREPAID, codAmount = 351)
        assertEquals(0, prepaid.effectiveCodAmount)
        assertFalse(prepaid.hasCodDue)

        val explicitlyZero = primary.copy(codAmount = 0, amountDue = 0, orderTotal = 351)
        assertEquals(0, explicitlyZero.effectiveCodAmount)
        assertFalse(explicitlyZero.hasCodDue)

        val ctxPrepaid = DeliveryStateMachine.syncOrderPayment(
            DeliveryStateMachine.start(primary),
            prepaid,
        )
        assertEquals(PaymentMode.PREPAID, ctxPrepaid.paymentMode)
        assertEquals(0, ctxPrepaid.codAmount)
        assertEquals(PaymentCollectedMode.PREPAID, ctxPrepaid.collectedMode)
    }
}
