package com.tripsy.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyTest {
    @Test
    fun `formats with indian grouping`() {
        assertEquals("₹0", Money.format(0))
        assertEquals("₹300", Money.format(30000))
        assertEquals("₹99.50", Money.format(9950))
        assertEquals("₹1,000", Money.format(100000))
        assertEquals("₹1,00,000", Money.format(10000000))
        assertEquals("₹12,34,567.89", Money.format(123456789))
        assertEquals("-₹20", Money.format(-2000))
        assertEquals("+₹20", Money.format(2000, showSign = true))
    }

    @Test
    fun `parses typed amounts`() {
        assertEquals(25000L, Money.parseToPaise("250"))
        assertEquals(9950L, Money.parseToPaise("99.5"))
        assertEquals(9905L, Money.parseToPaise("99.05"))
        assertEquals(9900L, Money.parseToPaise("99."))
        assertNull(Money.parseToPaise(""))
        assertNull(Money.parseToPaise("12.345"))
        assertNull(Money.parseToPaise("abc"))
        assertNull(Money.parseToPaise("-5"))
    }
}

class UpiTest {
    @Test
    fun `validates upi ids`() {
        assertTrue(Upi.isValidVpa("rahul.sharma@okaxis"))
        assertTrue(Upi.isValidVpa("9876543210@ybl"))
        assertFalse(Upi.isValidVpa("rahul"))
        assertFalse(Upi.isValidVpa("@okaxis"))
        assertFalse(Upi.isValidVpa("rahul@"))
    }

    @Test
    fun `builds a prefilled pay link`() {
        val uri = Upi.payUri("rahul@okaxis", "Rahul Sharma", 34050, "Goa Trip")
        assertEquals("upi://pay?pa=rahul%40okaxis&pn=Rahul%20Sharma&am=340.50&cu=INR&tn=Goa%20Trip", uri)
    }
}

class JoinCodeTest {
    @Test
    fun `generated codes are valid`() {
        repeat(100) {
            val code = JoinCode.generate()
            assertEquals(code, JoinCode.normalize(code))
        }
    }

    @Test
    fun `reads codes from links, messages and sloppy typing`() {
        assertEquals("ABC234", JoinCode.normalize("abc 234"))
        assertEquals("ABC234", JoinCode.normalize("tripsy://join/ABC234"))
        assertEquals("ABC234", JoinCode.normalize("Join Goa Trip on Tripsy 👉 tripsy://join/ABC234 (code ABC234)"))
        assertNull(JoinCode.normalize("ABC"))
        assertNull(JoinCode.normalize("ABC10O")) // ambiguous characters are never generated
    }
}
