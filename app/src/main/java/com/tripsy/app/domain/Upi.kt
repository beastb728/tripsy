package com.tripsy.app.domain

import java.net.URLEncoder

/**
 * Builds standard UPI deep links (NPCI spec). Opening one shows the installed UPI apps
 * (GPay, PhonePe, Paytm…) with the payee and amount already filled in.
 */
object Upi {

    private val VPA = Regex("""^[a-zA-Z0-9._-]{2,256}@[a-zA-Z][a-zA-Z0-9.-]{1,64}$""")

    fun isValidVpa(vpa: String): Boolean = VPA.matches(vpa.trim())

    fun payUri(vpa: String, payeeName: String, amountPaise: Long, note: String): String {
        require(isValidVpa(vpa)) { "Invalid UPI ID" }
        require(amountPaise > 0) { "Amount must be positive" }
        return buildString {
            append("upi://pay?pa=").append(encode(vpa.trim()))
            append("&pn=").append(encode(payeeName))
            append("&am=").append(Money.toDecimalString(amountPaise))
            append("&cu=INR")
            append("&tn=").append(encode(note.take(50)))
        }
    }

    // URLEncoder does form-encoding (space → '+'); UPI apps expect %20.
    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
