package com.sandos.rider.domain

import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentCollectedMode
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.i18n.S

/** Reasons the delivery state machine refuses a command. */
enum class DeliveryError {
    ILLEGAL_TRANSITION,
    ITEMS_NOT_CHECKED,
    BAG_NOT_VERIFIED,
    PIN_FORMAT,
    PIN_MISMATCH,
    PIN_OR_PHOTO_REQUIRED,
    PHOTO_NOT_ALLOWED,
    PAYMENT_NOT_RECORDED,
    PAYMENT_MODE_INVALID,
    ORDER_CANCELLED,
}

/**
 * Everything the device knows about the delivery in progress.
 * Immutable: every [DeliveryCommand] yields a new copy through [DeliveryStateMachine.reduce].
 */
data class DeliveryContext(
    val orderId: String,
    val status: OrderStatus,
    val paymentMode: PaymentMode,
    val codAmount: Int,
    val contactlessAllowed: Boolean,
    val pinSha256: String?,
    val itemIds: List<String>,
    val checkedItemIds: Set<String> = emptySet(),
    val bagVerified: Boolean = false,
    val enteredPin: String? = null,
    val pinVerified: Boolean = false,
    /** True only after the backend confirms the delivery PIN on `/deliver`. */
    val pinVerifiedByBackend: Boolean = false,
    val proofPhotoUri: String? = null,
    val collectedMode: PaymentCollectedMode? = null,
) {
    /** True when every bag item has been ticked off. */
    val allItemsChecked: Boolean get() = checkedItemIds.containsAll(itemIds)
}

/** Rider intents fed into [DeliveryStateMachine.reduce]. */
sealed interface DeliveryCommand {
    data object ReachKitchen : DeliveryCommand
    data class ToggleItem(val itemId: String) : DeliveryCommand
    data object ConfirmBag : DeliveryCommand
    data object PickUp : DeliveryCommand
    data object Arrive : DeliveryCommand
    data class EnterPin(val pin: String) : DeliveryCommand
    data object ClearPin : DeliveryCommand
    data class AttachPhoto(val uri: String) : DeliveryCommand
    data class CollectPayment(val mode: PaymentCollectedMode) : DeliveryCommand
    data object Complete : DeliveryCommand
    data object Cancel : DeliveryCommand
}

/** Result of applying a command. [Rejected] carries the (normally unchanged) context. */
sealed interface Transition {
    val context: DeliveryContext

    data class Ok(override val context: DeliveryContext) : Transition
    data class Rejected(val error: DeliveryError, override val context: DeliveryContext) : Transition
}

/**
 * Pure, side-effect-free delivery lifecycle:
 * ASSIGNED → AT_KITCHEN → PICKED_UP → ARRIVED_AT_DROP → DELIVERED, with any non-terminal state → CANCELLED.
 * Never throws; every refusal is a [Transition.Rejected].
 */
object DeliveryStateMachine {

    private val chain = listOf(
        OrderStatus.ASSIGNED,
        OrderStatus.AT_KITCHEN,
        OrderStatus.PICKED_UP,
        OrderStatus.ARRIVED_AT_DROP,
        OrderStatus.DELIVERED,
    )

    private val codModes = setOf(PaymentCollectedMode.COD_CASH, PaymentCollectedMode.COD_UPI)

    /**
     * Builds the initial context for [order]. PREPAID orders start with `collectedMode = PREPAID`.
     * Orders resumed after pickup (e.g. reloaded after an app restart) already passed the bag check
     * server-side, so they start with every item checked and the bag verified.
     */
    fun start(order: RiderOrder): DeliveryContext {
        val itemIds = order.items.map { it.id }
        val pastPickup = order.status == OrderStatus.PICKED_UP ||
            order.status == OrderStatus.ARRIVED_AT_DROP ||
            order.status == OrderStatus.DELIVERED
        val due = order.effectiveCodAmount
        val mode = if (order.paymentMode == PaymentMode.COD && due > 0) PaymentMode.COD else PaymentMode.PREPAID
        return DeliveryContext(
            orderId = order.id,
            status = order.status,
            paymentMode = mode,
            codAmount = due,
            contactlessAllowed = order.contactlessAllowed,
            pinSha256 = order.deliveryPinSha256,
            itemIds = itemIds,
            checkedItemIds = if (pastPickup) itemIds.toSet() else emptySet(),
            bagVerified = pastPickup,
            collectedMode = if (mode == PaymentMode.PREPAID) PaymentCollectedMode.PREPAID else null,
        )
    }

    /** Resolves doorstep COD due from [order] and any previously held [ctx] for the same order. */
    fun resolvedCodDue(order: RiderOrder, ctx: DeliveryContext? = null): Int {
        if (order.paymentMode == PaymentMode.PREPAID) return 0
        val fromOrder = order.effectiveCodAmount
        if (fromOrder > 0) return fromOrder
        return ctx?.takeIf { it.orderId == order.id && it.paymentMode == PaymentMode.COD }?.codAmount?.coerceAtLeast(0) ?: 0
    }

    /** Synchronizes payment mode, COD amount, and collected mode on [ctx] from [order]. */
    fun syncOrderPayment(ctx: DeliveryContext, order: RiderOrder): DeliveryContext {
        val due = resolvedCodDue(order, ctx)
        val effectiveMode = if (order.paymentMode == PaymentMode.COD && due > 0) PaymentMode.COD else PaymentMode.PREPAID
        val syncedCollected = when (effectiveMode) {
            PaymentMode.PREPAID -> PaymentCollectedMode.PREPAID
            PaymentMode.COD -> ctx.collectedMode?.takeIf { it in codModes }
        }
        return ctx.copy(
            paymentMode = effectiveMode,
            codAmount = due,
            collectedMode = syncedCollected,
        )
    }

    /** Whether [from] → [to] is a single legal lifecycle step. */
    fun isLegal(from: OrderStatus, to: OrderStatus): Boolean {
        if (isTerminal(from)) return false
        if (to == OrderStatus.CANCELLED) return true
        val i = chain.indexOf(from)
        return i >= 0 && i + 1 < chain.size && chain[i + 1] == to
    }

    /** First reason [DeliveryCommand.Complete] would be rejected, or null when it would succeed. */
    fun completionBlocker(ctx: DeliveryContext): DeliveryError? = when {
        ctx.status == OrderStatus.CANCELLED -> DeliveryError.ORDER_CANCELLED
        ctx.status != OrderStatus.ARRIVED_AT_DROP -> DeliveryError.ILLEGAL_TRANSITION
        !ctx.bagVerified -> DeliveryError.BAG_NOT_VERIFIED
        !(ctx.pinVerified || ctx.proofPhotoUri != null) -> DeliveryError.PIN_OR_PHOTO_REQUIRED
        ctx.paymentMode == PaymentMode.COD && ctx.collectedMode !in codModes -> DeliveryError.PAYMENT_NOT_RECORDED
        else -> null
    }

    fun canComplete(ctx: DeliveryContext): Boolean = completionBlocker(ctx) == null

    /** Applies [cmd] to [ctx]. Pure; never throws. */
    fun reduce(ctx: DeliveryContext, cmd: DeliveryCommand): Transition {
        if (ctx.status == OrderStatus.CANCELLED) return reject(DeliveryError.ORDER_CANCELLED, ctx)
        if (ctx.status == OrderStatus.DELIVERED) return reject(DeliveryError.ILLEGAL_TRANSITION, ctx)

        return when (cmd) {
            DeliveryCommand.ReachKitchen -> advance(ctx, OrderStatus.ASSIGNED, OrderStatus.AT_KITCHEN)

            is DeliveryCommand.ToggleItem -> toggleItem(ctx, cmd.itemId)

            DeliveryCommand.ConfirmBag -> when {
                ctx.status != OrderStatus.AT_KITCHEN -> reject(DeliveryError.ILLEGAL_TRANSITION, ctx)
                !ctx.allItemsChecked -> reject(DeliveryError.ITEMS_NOT_CHECKED, ctx)
                else -> Transition.Ok(ctx.copy(bagVerified = true))
            }

            DeliveryCommand.PickUp -> when {
                ctx.status != OrderStatus.AT_KITCHEN -> reject(DeliveryError.ILLEGAL_TRANSITION, ctx)
                !ctx.bagVerified -> reject(DeliveryError.BAG_NOT_VERIFIED, ctx)
                else -> Transition.Ok(ctx.copy(status = OrderStatus.PICKED_UP))
            }

            DeliveryCommand.Arrive -> advance(ctx, OrderStatus.PICKED_UP, OrderStatus.ARRIVED_AT_DROP)

            is DeliveryCommand.EnterPin -> enterPin(ctx, cmd.pin)

            DeliveryCommand.ClearPin -> Transition.Ok(
                ctx.copy(enteredPin = null, pinVerified = false, pinVerifiedByBackend = false),
            )

            is DeliveryCommand.AttachPhoto -> when {
                ctx.status != OrderStatus.ARRIVED_AT_DROP -> reject(DeliveryError.ILLEGAL_TRANSITION, ctx)
                !ctx.contactlessAllowed -> reject(DeliveryError.PHOTO_NOT_ALLOWED, ctx)
                cmd.uri.isBlank() -> reject(DeliveryError.PIN_OR_PHOTO_REQUIRED, ctx)
                else -> Transition.Ok(ctx.copy(proofPhotoUri = cmd.uri))
            }

            is DeliveryCommand.CollectPayment -> {
                val accepted = when (ctx.paymentMode) {
                    PaymentMode.COD -> cmd.mode in codModes
                    PaymentMode.PREPAID -> cmd.mode == PaymentCollectedMode.PREPAID
                }
                when {
                    ctx.status != OrderStatus.ARRIVED_AT_DROP -> reject(DeliveryError.ILLEGAL_TRANSITION, ctx)
                    !accepted -> reject(DeliveryError.PAYMENT_MODE_INVALID, ctx)
                    else -> Transition.Ok(ctx.copy(collectedMode = cmd.mode))
                }
            }

            DeliveryCommand.Complete -> {
                val blocker = completionBlocker(ctx)
                if (blocker != null) reject(blocker, ctx)
                else Transition.Ok(ctx.copy(status = OrderStatus.DELIVERED))
            }

            DeliveryCommand.Cancel -> Transition.Ok(ctx.copy(status = OrderStatus.CANCELLED))
        }
    }

    private fun isTerminal(status: OrderStatus): Boolean =
        status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED

    private fun advance(ctx: DeliveryContext, from: OrderStatus, to: OrderStatus): Transition =
        if (ctx.status == from && isLegal(from, to)) Transition.Ok(ctx.copy(status = to))
        else reject(DeliveryError.ILLEGAL_TRANSITION, ctx)

    private fun toggleItem(ctx: DeliveryContext, itemId: String): Transition {
        if (ctx.status != OrderStatus.ASSIGNED && ctx.status != OrderStatus.AT_KITCHEN) {
            return reject(DeliveryError.ILLEGAL_TRANSITION, ctx)
        }
        if (itemId !in ctx.itemIds) return reject(DeliveryError.ILLEGAL_TRANSITION, ctx)
        return if (itemId in ctx.checkedItemIds) {
            Transition.Ok(ctx.copy(checkedItemIds = ctx.checkedItemIds - itemId, bagVerified = false))
        } else {
            Transition.Ok(ctx.copy(checkedItemIds = ctx.checkedItemIds + itemId))
        }
    }

    private fun enterPin(ctx: DeliveryContext, pin: String): Transition {
        if (ctx.status != OrderStatus.ARRIVED_AT_DROP) return reject(DeliveryError.ILLEGAL_TRANSITION, ctx)
        if (!DeliveryPinHash.isWellFormed(pin)) return reject(DeliveryError.PIN_FORMAT, ctx)
        val expected = ctx.pinSha256
        if (expected != null && !DeliveryPinHash.hash(ctx.orderId, pin).equals(expected, ignoreCase = true)) {
            return reject(DeliveryError.PIN_MISMATCH, ctx.copy(enteredPin = null, pinVerified = false, pinVerifiedByBackend = false))
        }
        return Transition.Ok(ctx.copy(enteredPin = pin, pinVerified = true, pinVerifiedByBackend = false))
    }

    private fun reject(error: DeliveryError, ctx: DeliveryContext): Transition = Transition.Rejected(error, ctx)
}

/** Maps a state-machine refusal to its bilingual rider-facing message key. */
fun DeliveryError.toStringKey(): S = when (this) {
    DeliveryError.ILLEGAL_TRANSITION -> S.ERR_ILLEGAL_STEP
    DeliveryError.ITEMS_NOT_CHECKED -> S.ERR_BAG_NOT_VERIFIED
    DeliveryError.BAG_NOT_VERIFIED -> S.ERR_BAG_NOT_VERIFIED
    DeliveryError.PIN_FORMAT -> S.ERR_PIN_FORMAT
    DeliveryError.PIN_MISMATCH -> S.PIN_WRONG
    DeliveryError.PIN_OR_PHOTO_REQUIRED -> S.ERR_PIN_OR_PHOTO
    DeliveryError.PHOTO_NOT_ALLOWED -> S.ERR_PHOTO_NOT_ALLOWED
    DeliveryError.PAYMENT_NOT_RECORDED -> S.ERR_PAYMENT_NOT_RECORDED
    DeliveryError.PAYMENT_MODE_INVALID -> S.ERR_PAYMENT_NOT_RECORDED
    DeliveryError.ORDER_CANCELLED -> S.ERR_ORDER_CANCELLED
}
