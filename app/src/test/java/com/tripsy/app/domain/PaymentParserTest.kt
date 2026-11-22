package com.tripsy.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PaymentParserTest {
    private val gpay = "com.google.android.apps.nbu.paisa.user"
    private val phonepe = "com.phonepe.app"
    private val paytm = "net.one97.paytm"
    private val sms = "com.google.android.apps.messaging"

    private fun parse(pkg: String, title: String, text: String) = PaymentParser.parse(pkg, title, text)

    @Test
    fun `upi app payments`() {
        assertEquals(
            CapturedPayment(30000, "Sharma Dhaba", "Google Pay"),
            parse(gpay, "Payment successful", "You paid ₹300.00 to Sharma Dhaba"),
        )
        assertEquals(
            CapturedPayment(125050, "Hotel Sea View", "PhonePe"),
            parse(phonepe, "Paid ₹1,250.50 to HOTEL SEA VIEW", "Payment successful"),
        )
        assertEquals(
            CapturedPayment(4000, "Chai Point", "Paytm"),
            parse(paytm, "Paid Rs.40 to Chai Point", "Transaction ID 12345"),
        )
    }

    @Test
    fun `payee falls back to the notification title`() {
        assertEquals(CapturedPayment(25000, "Ramu Kaka", "Google Pay"), parse(gpay, "Ramu Kaka", "You paid ₹250"))
    }

    @Test
    fun `bank debit sms`() {
        assertEquals(
            CapturedPayment(30000, "Sharmadhaba", "Bank SMS"),
            parse(sms, "AX-HDFCBK", "Rs.300.00 debited from A/c XX1234 on 23-11-26 to VPA sharmadhaba@okaxis (UPI Ref No 432112). Not you? Call 18002586161"),
        )
        assertEquals(
            CapturedPayment(50000, "Indian Oil Petrol Pump", "Bank SMS"),
            parse(sms, "VM-SBIUPI", "Dear UPI user A/C X1234 debited by 500.0 on date 23Nov26 trf to INDIAN OIL PETROL PUMP Refno 1234. INR 500 If not u? call 1800111109"),
        )
        assertEquals(
            CapturedPayment(9900, "Ravi Kumar", "Bank SMS"),
            parse(sms, "JD-ICICIT", "Sent Rs.99.00 from ICICI Bank AC XX123 to ravi.kumar@ybl on 23-Nov-26. UPI:432145"),
        )
    }

    @Test
    fun `ignores money coming in, requests, otps, failures and reminders`() {
        assertNull(parse(gpay, "Amit sent you ₹200", "Received ₹200 from Amit"))
        assertNull(parse(sms, "AX-HDFCBK", "Rs.500 credited to A/c XX1234 by VPA amit@ybl"))
        assertNull(parse(phonepe, "Rahul requested ₹300", "Pay now"))
        assertNull(parse(sms, "AX-HDFCBK", "OTP for payment of Rs.300 at AMAZON is 123456"))
        assertNull(parse(paytm, "Payment failed", "Your payment of Rs.300 to X failed"))
        assertNull(parse(sms, "AX-HDFCBK", "Rs.999 will be debited on 25-11-26 for your Netflix mandate"))
        assertNull(parse(gpay, "Cashback won!", "You got ₹10 cashback"))
    }

    @Test
    fun `ignores other apps and messages without an amount`() {
        assertNull(parse("com.whatsapp", "Rahul", "I paid ₹300 at the dhaba"))
        assertNull(parse(gpay, "Payment successful", "You paid Rahul"))
        assertNull(parse(sms, "Mom", "Sent you the money for the trip, Rs 500"))
    }
}
