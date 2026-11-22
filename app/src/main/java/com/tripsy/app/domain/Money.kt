package com.tripsy.app.domain

import kotlin.math.abs

object Money {

    /** 123456789 paise → "₹12,34,567.89"; whole rupees drop the decimals → "₹300". */
    fun format(paise: Long, showSign: Boolean = false): String {
        val sign = when {
            paise < 0 -> "-"
            showSign && paise > 0 -> "+"
            else -> ""
        }
        val absolute = abs(paise)
        val rupees = absolute / 100
        val rest = absolute % 100
        val decimals = if (rest == 0L) "" else "." + rest.toString().padStart(2, '0')
        return "$sign₹${indianGrouping(rupees)}$decimals"
    }

    /** Indian digit grouping: last three digits, then pairs (1,00,000 = one lakh). */
    private fun indianGrouping(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val head = s.dropLast(3)
        val pairs = head.reversed().chunked(2).joinToString(",").reversed()
        return "$pairs,$last3"
    }

    /** "250" → 25000, "99.5" → 9950, "12.345" / "" / "abc" → null. */
    fun parseToPaise(input: String): Long? {
        val s = input.trim()
        if (s.isEmpty() || !Regex("""^\d{1,9}(\.\d{0,2})?$""").matches(s)) return null
        val parts = s.split('.')
        val rupees = parts[0].toLong()
        val paise = parts.getOrNull(1)?.padEnd(2, '0')?.takeIf { it.isNotEmpty() }?.toLong() ?: 0L
        return rupees * 100 + paise
    }

    /** Paise → "250.00" for UPI links, which always want two decimals. */
    fun toDecimalString(paise: Long): String =
        "${paise / 100}.${(paise % 100).toString().padStart(2, '0')}"
}
