package com.sandos.rider.domain

import com.sandos.rider.data.api.RiderOrder

/**
 * The order types of backend v4.6.1 kitchen scheduling as the rider sees them.
 *
 * The rider order view does not always carry `order_type`: a delivery booked for a later business day is
 * recognised by its pre-order token (`P-0042`, shown as `#P-0042`), and a slot booked for later the same day
 * by a promised time well past the usual cooking + delivery window.
 */
enum class OrderKind {
    STANDARD,
    SCHEDULED,
    BULK,
    ;

    companion object {
        const val PREORDER_PREFIX = "P-"

        /** A promise further out than this after placing is a booked slot, not an ASAP order. */
        const val SCHEDULED_LEAD_MS = 90 * 60_000L

        /**
         * The server's explicit `order_type` wins (backend bcaf553 always sends it). Only an older server that omits
         * it falls back to the `#P-` pre-order token, a `scheduled_for` slot, or a promise far past the ASAP window.
         */
        fun of(order: RiderOrder): OrderKind {
            when ((order.orderTypeSnake ?: order.orderTypeCamel)?.trim()?.uppercase()) {
                "BULK" -> return BULK
                "SCHEDULED" -> return SCHEDULED
                "STANDARD" -> return STANDARD
            }
            if (isPreOrderToken(order.orderNumber)) return SCHEDULED
            if ((order.scheduledFor ?: 0L) > 0L) return SCHEDULED
            val lead = order.promisedBy - order.placedAt
            return if (order.placedAt > 0 && order.promisedBy > 0 && lead > SCHEDULED_LEAD_MS) SCHEDULED else STANDARD
        }

        fun isPreOrderToken(orderNumber: String): Boolean =
            orderNumber.trim().trimStart('#').uppercase().startsWith(PREORDER_PREFIX)

        /** Exactly one leading "#", no surrounding blanks. */
        fun displayToken(orderNumber: String): String {
            val bare = orderNumber.trim().trimStart('#').trim()
            return if (bare.isEmpty()) "#" else "#$bare"
        }

        /**
         * The short bag / notification number: "SND-1042" -> "1042", but a pre-order keeps its series
         * ("#P-0042" -> "P-0042") so it can never be mistaken for today's order 0042.
         */
        fun shortToken(orderNumber: String): String {
            val bare = orderNumber.trim().trimStart('#').trim()
            if (bare.uppercase().startsWith(PREORDER_PREFIX)) return PREORDER_PREFIX + bare.drop(PREORDER_PREFIX.length)
            return bare.substringAfterLast('-').ifBlank { bare }
        }
    }
}
