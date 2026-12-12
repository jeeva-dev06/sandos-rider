package com.sandos.rider.domain

import com.sandos.rider.data.api.DispatchOffer
import com.sandos.rider.data.api.ItemFlag
import com.sandos.rider.data.api.PaymentMode
import kotlin.math.roundToInt

/** Rider intelligence metrics computed for an incoming dispatch offer. */
data class SmartOfferMetrics(
    val guaranteedPayout: Int,
    val totalDistanceKm: Double,
    val payoutPerKm: Int,
    val estimatedFuelCost: Int,
    val netAfterFuel: Int,
    val totalItems: Int,
    val hasFreeOffer: Boolean,
    val totalCodAmount: Int,
    val isBatch: Boolean,
)

object SmartOfferCalculator {

    fun analyze(
        offer: DispatchOffer,
        fuelRatePerKm: Double = NetProfitCalculator.DEFAULT_FUEL_RATE,
    ): SmartOfferMetrics {
        val orders = offer.allOrders
        val breakdown = offer.payoutBreakdown
        val guaranteed = breakdown?.guaranteedTotal
            ?: orders.sumOf { it.payout }.takeIf { it > 0 }
            ?: offer.order.payout
        val distKm = (breakdown?.distanceKm?.takeIf { it > 0.0 }
            ?: orders.sumOf { it.distanceKm }.takeIf { it > 0.0 }
            ?: offer.order.distanceKm)
            .coerceAtLeast(0.0)
        val perKm = if (distKm > 0.05) (guaranteed / distKm).roundToInt() else guaranteed
        val netProfit = NetProfitCalculator.compute(
            gross = guaranteed,
            kmRidden = distKm,
            fuelRatePerKm = fuelRatePerKm,
        )
        val items = orders.sumOf { o -> o.items.sumOf { it.qty } }
        val hasFree = orders.any { o -> o.items.any { ItemFlag.FREE_OFFER in it.flags } }
        val cod = orders.sumOf { o -> if (o.paymentMode == PaymentMode.COD) o.codAmount else 0 }

        return SmartOfferMetrics(
            guaranteedPayout = guaranteed,
            totalDistanceKm = distKm,
            payoutPerKm = perKm,
            estimatedFuelCost = netProfit.fuelCost,
            netAfterFuel = netProfit.net,
            totalItems = items,
            hasFreeOffer = hasFree,
            totalCodAmount = cod,
            isBatch = offer.isBatch,
        )
    }
}
