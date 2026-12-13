package com.sandos.rider.domain

import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.BatchedOrderSlot
import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.RiderOrder

/** One order of a (possibly single-order) batch together with its own, independent delivery lifecycle. */
data class BatchSlotState(
    val slot: BatchedOrderSlot,
    val delivery: DeliveryContext,
    /** The rider confirmed this order's food sits in the bag with [BatchedOrderSlot.bagColorTag]. */
    val bagColorVerified: Boolean = false,
) {
    val order: RiderOrder get() = slot.order
    val isDelivered: Boolean get() = delivery.status == OrderStatus.DELIVERED
    val isCancelled: Boolean get() = delivery.status == OrderStatus.CANCELLED

    /** Delivered or cancelled: nothing left to do for this slot. */
    val isClosed: Boolean get() = isDelivered || isCancelled

    /** Food is on the bike (or the slot no longer needs a pickup). */
    val isPickedUpOrClosed: Boolean
        get() = when (delivery.status) {
            OrderStatus.PICKED_UP, OrderStatus.ARRIVED_AT_DROP, OrderStatus.DELIVERED, OrderStatus.CANCELLED -> true
            OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN -> false
        }
}

/** A 1..2 order same-corridor run. [slots] are always kept sorted by drop sequence. */
data class BatchState(
    val batchId: String,
    val corridorName: String,
    val slots: List<BatchSlotState>,
    val focusedOrderId: String,
) {
    /** Slot with [focusedOrderId] (falls back to the first slot if the id is stale). */
    val focused: BatchSlotState get() = slots.firstOrNull { it.order.id == focusedOrderId } ?: slots.first()
    val isBatched: Boolean get() = slots.size > 1
    val deliveredCount: Int get() = slots.count { it.isDelivered }
    val allDelivered: Boolean get() = slots.isNotEmpty() && slots.all { it.isDelivered }

    /** Every non-cancelled order is on the bike (or already delivered). */
    val pickupComplete: Boolean get() = slots.all { it.isPickedUpOrClosed }

    fun slot(orderId: String): BatchSlotState? = slots.firstOrNull { it.order.id == orderId }
}

enum class BatchError { UNKNOWN_ORDER, WRONG_BAG, BAG_COLOR_NOT_VERIFIED, OUT_OF_SEQUENCE, PICKUP_INCOMPLETE, ALREADY_DELIVERED }

sealed interface BatchResult {
    val state: BatchState

    data class Ok(override val state: BatchState) : BatchResult

    /** Exactly one of batchError / deliveryError is non-null. */
    data class Rejected(
        override val state: BatchState,
        val batchError: BatchError? = null,
        val deliveryError: DeliveryError? = null,
    ) : BatchResult
}

/**
 * Coordinates a colour-coded 2-order corridor batch (ORANGE bag vs TEAL bag) on top of the per-order
 * [DeliveryStateMachine]. Each slot keeps its own [DeliveryContext]; this object only adds the batch rules:
 * bag-colour verification before pickup, both orders on the bike before the first drop, and doorstep steps
 * only for the next drop in sequence. Pure; never throws on bad input (except [start] with no slots).
 */
object BatchOrderCoordinator {

    /** A lone order wrapped as a batch of one: ORANGE bag, drop #1, nothing to mix up. */
    fun single(order: RiderOrder): BatchState {
        val color = BagColorTag.ORANGE
        val slot = BatchedOrderSlot(
            order = order,
            bagColorTag = color,
            bagLabel = bagLabel(order, color),
            dropSequence = 1,
            corridorName = order.drop.area,
        )
        return BatchState(
            batchId = order.batchId ?: order.id,
            corridorName = order.drop.area,
            slots = listOf(BatchSlotState(slot, DeliveryStateMachine.start(order), bagColorVerified = true)),
            focusedOrderId = order.id,
        )
    }

    /** Starts a batch from server slots (sorted by drop sequence, first slot focused). Requires ≥ 1 slot. */
    fun start(batchId: String, slots: List<BatchedOrderSlot>): BatchState {
        require(slots.isNotEmpty()) { "A batch needs at least one order" }
        val sorted = slots.distinctBy { it.order.id }.sortedBy { it.dropSequence }
        val lone = sorted.size == 1
        val states = sorted.map { slot ->
            val ctx = DeliveryStateMachine.start(slot.order)
            val pastKitchen = ctx.status != OrderStatus.ASSIGNED && ctx.status != OrderStatus.AT_KITCHEN
            BatchSlotState(slot, ctx, bagColorVerified = lone || pastKitchen)
        }
        val corridor = sorted.firstOrNull { it.corridorName.isNotBlank() }?.corridorName ?: sorted.first().order.drop.area
        val firstOpen = states.firstOrNull { !it.isClosed } ?: states.first()
        return BatchState(batchId = batchId, corridorName = corridor, slots = states, focusedOrderId = firstOpen.order.id)
    }

    /**
     * Builds the run after accepting [offer]. With a batch offer the slot orders are replaced by the
     * accepted (server-confirmed) orders with the same id; otherwise a single-order run.
     */
    fun fromOffer(offer: DispatchOffer, accepted: List<RiderOrder>): BatchState {
        if (offer.batch.isEmpty()) {
            val order = (accepted.firstOrNull { it.id == offer.order.id } ?: accepted.firstOrNull() ?: offer.order)
                .preserveCodFrom(offer.order)
            return single(order)
        }
        val byId = accepted.associateBy { it.id }
        val merged = offer.batch.map { slot ->
            byId[slot.order.id]?.let { server -> slot.copy(order = server.preserveCodFrom(slot.order)) } ?: slot
        }
        val batchId = merged.firstNotNullOfOrNull { it.order.batchId } ?: offer.offerId
        return start(batchId, merged)
    }

    fun focus(state: BatchState, orderId: String): BatchResult {
        val slot = state.slot(orderId) ?: return reject(state, BatchError.UNKNOWN_ORDER)
        if (slot.isDelivered) return reject(state, BatchError.ALREADY_DELIVERED)
        return BatchResult.Ok(state.copy(focusedOrderId = orderId))
    }

    /** Rider confirms which coloured bag holds [orderId]. A mismatch is refused and changes nothing. */
    fun verifyBagColor(state: BatchState, orderId: String, color: BagColorTag): BatchResult {
        val slot = state.slot(orderId) ?: return reject(state, BatchError.UNKNOWN_ORDER)
        if (slot.slot.bagColorTag != color) return reject(state, BatchError.WRONG_BAG)
        return BatchResult.Ok(state.replace(slot.copy(bagColorVerified = true)))
    }

    /** Applies [command] to the order [orderId], enforcing batch rules before the per-order state machine. */
    fun apply(state: BatchState, orderId: String, command: DeliveryCommand): BatchResult {
        val slot = state.slot(orderId) ?: return reject(state, BatchError.UNKNOWN_ORDER)
        if (slot.isDelivered) return reject(state, BatchError.ALREADY_DELIVERED)

        // A cancelled slot goes straight to the machine, which reports ORDER_CANCELLED.
        if (!slot.isCancelled) {
            batchRuleViolation(state, slot, command)?.let { return reject(state, it) }
        }

        return when (val t = DeliveryStateMachine.reduce(slot.delivery, command)) {
            is Transition.Rejected -> BatchResult.Rejected(
                state = state.replace(slot.copy(delivery = t.context)),
                deliveryError = t.error,
            )
            is Transition.Ok -> {
                val updated = state.replace(slot.copy(delivery = t.context))
                BatchResult.Ok(refocusAfter(updated, orderId, command))
            }
        }
    }

    /** Lowest drop sequence that is neither delivered nor cancelled; null when the run is finished. */
    fun nextDropOrderId(state: BatchState): String? =
        state.slots.sortedBy { it.slot.dropSequence }.firstOrNull { !it.isClosed }?.order?.id

    /**
     * Re-sequences the remaining drops so [orderId] is delivered next. Refused once the rider is standing
     * at a door (any slot ARRIVED_AT_DROP).
     */
    fun setNextDrop(state: BatchState, orderId: String): BatchResult {
        val target = state.slot(orderId) ?: return reject(state, BatchError.UNKNOWN_ORDER)
        if (target.isClosed) return reject(state, BatchError.ALREADY_DELIVERED)
        if (state.slots.any { it.delivery.status == OrderStatus.ARRIVED_AT_DROP }) {
            return reject(state, BatchError.OUT_OF_SEQUENCE)
        }
        val ordered = state.slots.sortedBy { it.slot.dropSequence }
        val closed = ordered.filter { it.isClosed }
        val open = ordered.filter { !it.isClosed && it.order.id != orderId }
        val resequenced = (closed + target + open).mapIndexed { index, s ->
            s.copy(slot = s.slot.copy(dropSequence = index + 1))
        }
        val focus = if (resequenced.all { it.isPickedUpOrClosed }) orderId else state.focusedOrderId
        return BatchResult.Ok(state.copy(slots = resequenced, focusedOrderId = focus))
    }

    /** Replaces a slot's order (kitchen status, ETA, address fix...) keeping its delivery progress and syncing payment state. */
    fun updateOrder(state: BatchState, order: RiderOrder): BatchState {
        val slot = state.slot(order.id) ?: return state
        val resolvedOrder = order.preserveCodFrom(slot.order)
        val syncedDelivery = DeliveryStateMachine.syncOrderPayment(slot.delivery, resolvedOrder)
        return state.replace(slot.copy(slot = slot.slot.copy(order = resolvedOrder), delivery = syncedDelivery))
    }

    /** Updates the delivery state-machine context for [orderId] without altering other batch slots. */
    fun updateDelivery(state: BatchState, orderId: String, delivery: DeliveryContext): BatchState {
        val slot = state.slot(orderId) ?: return state
        return state.replace(slot.copy(delivery = delivery))
    }

    /** Drops orders (cancelled / handed to a relay rider). Null when nothing is left. */
    fun remove(state: BatchState, orderIds: Collection<String>): BatchState? {
        val ids = orderIds.toSet()
        val remaining = state.slots.filter { it.order.id !in ids }
        if (remaining.isEmpty()) return null
        val trimmed = state.copy(slots = remaining)
        if (remaining.any { it.order.id == state.focusedOrderId }) return trimmed
        val focus = nextDropOrderId(trimmed) ?: remaining.first().order.id
        return trimmed.copy(focusedOrderId = focus)
    }

    // ------------------------------------------------------------------ internals

    private fun batchRuleViolation(state: BatchState, slot: BatchSlotState, command: DeliveryCommand): BatchError? =
        when (command) {
            DeliveryCommand.PickUp ->
                if (state.isBatched && !slot.bagColorVerified) BatchError.BAG_COLOR_NOT_VERIFIED else null
            DeliveryCommand.Arrive -> when {
                !state.pickupComplete -> BatchError.PICKUP_INCOMPLETE
                nextDropOrderId(state) != slot.order.id -> BatchError.OUT_OF_SEQUENCE
                else -> null
            }
            is DeliveryCommand.EnterPin,
            DeliveryCommand.ClearPin,
            is DeliveryCommand.AttachPhoto,
            is DeliveryCommand.CollectPayment,
            DeliveryCommand.Complete ->
                if (nextDropOrderId(state) != slot.order.id) BatchError.OUT_OF_SEQUENCE else null
            DeliveryCommand.ReachKitchen,
            is DeliveryCommand.ToggleItem,
            DeliveryCommand.ConfirmBag,
            DeliveryCommand.Cancel -> null
        }

    private fun refocusAfter(state: BatchState, orderId: String, command: DeliveryCommand): BatchState = when (command) {
        DeliveryCommand.Complete -> nextDropOrderId(state)?.let { state.copy(focusedOrderId = it) } ?: state
        DeliveryCommand.Cancel -> {
            val next = nextDropOrderId(state)
            if (state.focusedOrderId == orderId && next != null) state.copy(focusedOrderId = next) else state
        }
        DeliveryCommand.PickUp -> {
            val next = nextDropOrderId(state)
            if (state.pickupComplete && next != null) state.copy(focusedOrderId = next) else state
        }
        else -> state
    }

    private fun BatchState.replace(updated: BatchSlotState): BatchState =
        copy(slots = slots.map { if (it.order.id == updated.order.id) updated else it }.sortedBy { it.slot.dropSequence })

    private fun reject(state: BatchState, error: BatchError): BatchResult = BatchResult.Rejected(state, batchError = error)

    /** "#1042 ORANGE" from order number "SND-1042". */
    private fun bagLabel(order: RiderOrder, color: BagColorTag): String {
        val short = order.orderNumber.substringAfterLast('-').ifBlank { order.orderNumber }
        return "#$short ${color.name}"
    }
}
