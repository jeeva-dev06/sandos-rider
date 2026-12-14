package com.sandos.rider.domain

/** Builds NPCI-standard `upi://pay` deep links for the Doorstep UPI QR. */
object UpiPayment {
    fun buildUri(vpa: String, payeeName: String, amount: Int, orderNumber: String): String {
        val enc = ::percentEncodeQueryValue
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

/** RFC 3986 / form-compatible UTF-8 query value encoder using `%20` for spaces. */
internal fun percentEncodeQueryValue(value: String): String {
    val bytes = value.encodeToByteArray()
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val ch = b.toInt() and 0xFF
        val isUnreserved = (ch in 'a'.code..'z'.code) ||
            (ch in 'A'.code..'Z'.code) ||
            (ch in '0'.code..'9'.code) ||
            ch == '-'.code || ch == '_'.code || ch == '.'.code || ch == '*'.code
        if (isUnreserved) {
            sb.append(ch.toChar())
        } else if (ch == ' '.code) {
            sb.append("%20")
        } else {
            sb.append('%')
            sb.append(HEX_CHARS[(ch ushr 4) and 0x0F])
            sb.append(HEX_CHARS[ch and 0x0F])
        }
    }
    return sb.toString()
}

private const val HEX_CHARS = "0123456789ABCDEF"
