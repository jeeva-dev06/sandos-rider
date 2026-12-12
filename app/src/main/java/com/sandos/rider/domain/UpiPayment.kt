package com.sandos.rider.domain

import java.net.URLEncoder

/** Builds NPCI-standard `upi://pay` deep links for the Doorstep UPI QR. */
object UpiPayment {
    fun buildUri(vpa: String, payeeName: String, amount: Int, orderNumber: String): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return buildString {
            append("upi://pay?pa=").append(enc(vpa))
            append("&pn=").append(enc(payeeName))
            append("&am=").append(amount).append(".00")
            append("&cu=INR")
            append("&tr=").append(enc(orderNumber))
            append("&tn=").append(enc("Sandos order $orderNumber"))
        }
    }
}
