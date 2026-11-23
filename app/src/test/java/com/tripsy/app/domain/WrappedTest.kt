package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.Member
import com.tripsy.app.model.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WrappedTest {
    private val ist = TimeZone.getTimeZone("Asia/Kolkata")
    private val trip = Trip(
        "t", "Goa", "rahul", "ABC234", listOf("rahul", "amit", "priya"),
        mapOf("rahul" to Member("rahul", "Rahul Sharma"), "amit" to Member("amit", "Amit Rao"), "priya" to Member("priya", "Priya K")),
        createdAt = 0,
    )
    private val all = trip.memberIds

    private fun at(day: Int, hour: Int): Long = Calendar.getInstance(ist).apply {
        set(2026, Calendar.NOVEMBER, day, hour, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private var n = 0
    private fun e(desc: String, amount: Long, paidBy: String, split: List<String>, time: Long, by: String = paidBy) =
        Expense("e${n++}", desc, amount, paidBy, split, by, time)

    private val expenses = listOf(
        e("Hotel Seaview", 600000, "rahul", all, at(21, 14)),
        e("Chai", 6000, "amit", all, at(21, 17)),
        e("Chai", 6000, "amit", all, at(22, 8)),
        e("Chaiwala", 6000, "amit", all, at(22, 17)),
        e("Beach bar", 150000, "priya", listOf("priya", "amit"), at(22, 23)),
        e("Late Maggi", 30000, "priya", listOf("priya", "amit"), at(22, 23)),
        e("Fuel", 200000, "rahul", listOf("rahul", "amit"), at(23, 10), by = "amit"),
    )

    @Test
    fun `headline stats`() {
        val w = WrappedMaker.make(trip, expenses, ist)
        assertEquals(998000L, w.totalPaise)
        assertEquals(7, w.expenseCount)
        assertEquals(3, w.days)
        assertEquals("rahul" to 800000L, w.topFunder)
        assertEquals("Hotel Seaview", w.priciest?.description)
        assertEquals(Category.STAY, w.topCategory?.first)
        assertEquals(3, w.chaiCount)
        assertEquals("Sat 21 Nov" to 606000L, w.busiestDay) // the hotel night
    }

    @Test
    fun `everyone gets one distinct personality`() {
        val p = WrappedMaker.make(trip, expenses, ist).personalities
        assertEquals(setOf("rahul", "amit", "priya"), p.keys)
        assertEquals("The Banker", p["rahul"]?.title)
        assertEquals("The Chai Addict", p["amit"]?.title)
        // Only 32% of Priya's spend was food & drinks (Foodie needs 40%), but both her buys were at 11 PM.
        assertEquals("The Night Owl", p["priya"]?.title)
        assertEquals(3, p.values.map { it.title }.toSet().size)
    }

    @Test
    fun `empty trip`() {
        val w = WrappedMaker.make(trip, emptyList(), ist)
        assertEquals(0, w.days)
        assertNull(w.topFunder)
        assertTrue(w.personalities.values.all { it.title == "The Chill One" })
    }

    @Test
    fun `nightly recap`() {
        val now = at(22, 21)
        val today = DailyRecap.todays(expenses, now, ist)
        // At 9 PM on the 22nd: the 8 AM chai and 5 PM chaiwala; the 11 PM bar hasn't happened yet.
        assertEquals(2, today.size)
        assertEquals("₹120 spent · top payer Amit · 2 chai ☕ · 2 expenses", DailyRecap.summary(trip, today))
        assertNull(DailyRecap.summary(trip, emptyList()))
    }

    @Test
    fun `reaction tally`() {
        assertEquals(listOf("😂" to 2, "🔥" to 1), Reactions.tally(mapOf("a" to "😂", "b" to "🔥", "c" to "😂")))
    }
}
