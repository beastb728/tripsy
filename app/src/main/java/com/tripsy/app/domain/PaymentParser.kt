package com.tripsy.app.domain

/** A payment the user just made, read from a UPI app notification or a bank SMS. */
data class CapturedPayment(
    val amountPaise: Long,
    /** Who was paid ("Sharma Dhaba"), or null if the message didn't say. */
    val payee: String?,
    /** Where it was seen ("Google Pay", "Bank SMS"). */
    val source: String,
)

/**
 * Recognises outgoing payments in notification text. Deliberately conservative: anything that
 * looks like money coming in, a request, a reminder, an OTP or a failed payment is ignored,
 * because a wrong "Add to trip?" prompt is more annoying than a missed one.
 */
object PaymentParser {

    val PAYMENT_APPS = mapOf(
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "com.phonepe.app" to "PhonePe",
        "net.one97.paytm" to "Paytm",
        "in.org.npci.upiapp" to "BHIM",
        "in.amazon.mShop.android.shopping" to "Amazon Pay",
        "com.dreamplug.androidapp" to "CRED",
        "com.mobikwik_new" to "MobiKwik",
        "money.super.payments" to "super.money",
        "com.naviapp" to "Navi",
    )

    val SMS_APPS = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.android.messaging",
        "com.oneplus.mms",
        "com.truecaller",
    )

    private val IGNORE = RegexOption.IGNORE_CASE
    private val AMOUNT = Regex("""(?:₹|\bRs\.?|\bINR)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", IGNORE)
    private val OUTGOING = Regex("""\b(paid|sent|debited|payment of|transferred|spent|paying|payment to)\b""", IGNORE)
    private val INCOMING = Regex("""\b(received|credited|refund|refunded|cashback|reversed|added to your)\b""", IGNORE)
    private val NOT_DONE = Regex(
        """\b(request|requested|requesting|collect|failed|declined|unsuccessful|pending|otp|one time password|""" +
            """reminder|due|will be debited|to be debited|scheduled|mandate|autopay|expires|expiring|offer)\b""",
        IGNORE,
    )
    private val STOP = """(?=\s+(?:on|via|using|from|ref|refno|reference|txn|utr|rrn|upi|for|is|was|has|successful|successfully|at\s+\d|a/c|avl)\b|[.,!(\n]|$)"""
    private val PAYEE_PATTERNS = listOf(
        Regex("""\bto\s+(?:VPA\s+)?([a-z0-9._-]+)@[a-z][a-z0-9.-]*""", IGNORE),
        Regex("""\bto\s+(.+?)$STOP""", IGNORE),
        Regex("""\bat\s+([a-z].+?)$STOP""", IGNORE),
    )
    private val NOT_A_NAME = Regex("""^(a/?c|ac|acct|account|your|you|xx|\*|\d|bank|upi|vpa|mobile|number|beneficiary)""", IGNORE)

    fun parse(packageName: String, title: String, text: String): CapturedPayment? {
        val source = PAYMENT_APPS[packageName] ?: if (packageName in SMS_APPS) "Bank SMS" else return null
        val full = "$title\n$text"
        if (NOT_DONE.containsMatchIn(full)) return null
        val debited = Regex("""\bdebited\b""", IGNORE).containsMatchIn(full)
        // Debit SMS often also says "credited to <payee>", so "debited" wins over incoming words.
        if (!debited && INCOMING.containsMatchIn(full)) return null
        if (!OUTGOING.containsMatchIn(full)) return null
        if (source == "Bank SMS" && !debited && !full.contains("upi", ignoreCase = true)) return null

        val amountText = AMOUNT.find(full)?.groupValues?.get(1)?.replace(",", "") ?: return null
        val amount = Money.parseToPaise(amountText)?.takeIf { it > 0 } ?: return null

        val payee = findPayee(text) ?: findPayee(title)
            ?: title.takeIf { source != "Bank SMS" && looksLikeName(it) }?.let(::tidy)
        return CapturedPayment(amount, payee, source)
    }

    private fun findPayee(s: String): String? {
        for (pattern in PAYEE_PATTERNS) {
            for (m in pattern.findAll(s)) {
                val candidate = tidy(m.groupValues[1])
                if (candidate.length >= 2 && !NOT_A_NAME.containsMatchIn(candidate)) return candidate
            }
        }
        return null
    }

    private fun looksLikeName(s: String): Boolean {
        val t = s.trim()
        return t.length in 2..40 && !t.any { it.isDigit() } && !OUTGOING.containsMatchIn(t) &&
            !Regex("""\b(payment|transaction|successful|success|completed|alert|bank)\b""", IGNORE).containsMatchIn(t)
    }

    /** "SHARMA  DHABA." → "Sharma Dhaba"; "sharma.dhaba" (from a UPI ID) → "Sharma Dhaba". */
    private fun tidy(raw: String): String {
        var s = raw.trim().trimEnd('.', ',', '!', ':', '-').replace(Regex("""\s+"""), " ")
        if (!s.contains(' ') && Regex("""[._]""").containsMatchIn(s)) s = s.replace(Regex("""[._]+"""), " ").trim()
        if (s == s.uppercase() || s == s.lowercase()) {
            s = s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
        }
        return s.take(40)
    }
}
