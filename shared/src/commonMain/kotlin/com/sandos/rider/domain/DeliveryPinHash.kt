package com.sandos.rider.domain

import com.sandos.rider.Sha256

/** Offline-verifiable delivery PIN: sha256("$orderId:$pin") as lowercase hex. */
object DeliveryPinHash {
    fun hash(orderId: String, pin: String): String = Sha256.hex("$orderId:$pin")

    fun isWellFormed(pin: String): Boolean = pin.length == 4 && pin.all { it in '0'..'9' }
}
