package com.sandos.rider.location

import com.sandos.rider.domain.OrderKind
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.WaitPayCalculator
import com.sandos.rider.domain.WaitPayStatus
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.util.Format

/** Pure, cross-platform text spec for the active-delivery ongoing notification / Live Banner. */
data class LiveDeliveryNotificationSpec(
    val title: String,
    val body: String,
)

object LiveNotificationSpecBuilder {
    fun buildSpec(
        order: RiderOrder,
        bagColor: BagColorTag?,
        waitPay: WaitPayStatus?,
        lang: Lang,
    ): LiveDeliveryNotificationSpec {
        val shortNum = OrderKind.shortToken(order.orderNumber)
        val bagTag = (bagColor ?: order.bagColor)?.name
        val orderHeader = if (bagTag != null) "#$shortNum $bagTag" else "#$shortNum"
        val dist = Format.distance(order.distanceKm)
        val pay = if (order.hasCodDue) {
            "COD ${Format.rupees(order.effectiveCodAmount)}"
        } else {
            RiderStrings.get(lang, S.PREPAID)
        }
        val title = "$orderHeader · $dist · $pay"

        val body = when {
            waitPay != null && !waitPay.stopped && (order.status == OrderStatus.AT_KITCHEN || order.status == OrderStatus.ASSIGNED) ->
                WaitPayCalculator.tickerText(waitPay, lang)
            order.status == OrderStatus.ASSIGNED || order.status == OrderStatus.AT_KITCHEN ->
                "${order.branch.name} · ${order.customer.name}"
            order.status == OrderStatus.ARRIVED_AT_DROP ->
                "${order.drop.area} · ${RiderStrings.get(lang, S.PIN_HINT)}"
            else ->
                "${order.drop.area} · ${order.customer.name}"
        }
        return LiveDeliveryNotificationSpec(title = title, body = body)
    }
}
