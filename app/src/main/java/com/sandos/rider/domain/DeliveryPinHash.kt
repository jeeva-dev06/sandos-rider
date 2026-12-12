package com.sandos.rider.domain

import java.security.MessageDigest

/** Offline-verifiable delivery PIN: sha256("$orderId:$pin") as lowercase hex. */
object DeliveryPinHash {
    fun hash(orderId: String, pin: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("$orderId:$pin".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun isWellFormed(pin: String): Boolean = pin.length == 4 && pin.all { it in '0'..'9' }
}
