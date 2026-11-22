package com.tripsy.app.domain

import java.security.SecureRandom

object JoinCode {
    // No 0/O, 1/I/L: easy to read out loud or type from a screenshot.
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 6
    private val random = SecureRandom()

    fun generate(): String = (1..LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    fun link(code: String) = "tripsy://join/$code"

    /**
     * Accepts a bare code ("abc 123"), an invite link ("tripsy://join/ABC123") or a pasted
     * WhatsApp message containing one. Returns the clean code or null.
     */
    fun normalize(input: String): String? {
        val fromLink = Regex("""join/([A-Za-z0-9]{$LENGTH})""").find(input)?.groupValues?.get(1)
        val candidate = (fromLink ?: input).uppercase().filter { it.isLetterOrDigit() }
        return candidate.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }
}
