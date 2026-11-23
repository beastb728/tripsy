package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.Member
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyToolsTest {

    @Test
    fun `whoever is furthest behind pays next`() {
        val balances = mapOf("rahul" to 120000L, "amit" to -80000L, "priya" to -40000L)
        assertEquals(PayNext.Suggestion("amit", 80000), PayNext.suggest(balances, balances.keys))
        // Amit is away: next furthest behind among the people present.
        assertEquals("priya", PayNext.suggest(balances, listOf("rahul", "priya"))?.uid)
        // Nobody meaningfully behind.
        assertNull(PayNext.suggest(mapOf("a" to 2000L, "b" to -2000L), listOf("a", "b")))
        assertNull(PayNext.suggest(mapOf("a" to -90000L), listOf("a")))
    }

    @Test
    fun `categories from descriptions and payee names`() {
        assertEquals(Category.FOOD, Categories.of("Sharma Dhaba"))
        assertEquals(Category.FOOD, Categories.of("Sharmadhaba"))
        assertEquals(Category.FOOD, Categories.of("🍛 Food"))
        assertEquals(Category.FOOD, Categories.of("Chaiwala"))
        assertEquals(Category.ROAD, Categories.of("Indian Oil Petrol Pump"))
        assertEquals(Category.ROAD, Categories.of("Parking"))
        assertEquals(Category.STAY, Categories.of("Hotel Seaview"))
        assertEquals(Category.TRAVEL, Categories.of("Scootyrental"))
        assertEquals(Category.TRAVEL, Categories.of("Ola cab to airport"))
        assertEquals(Category.DRINKS, Categories.of("Beach bar"))
        assertEquals(Category.FUN, Categories.of("Rafting tickets"))
        assertEquals(Category.OTHER, Categories.of(""))
        assertEquals(Category.OTHER, Categories.of("Ramu Kaka"))
        // Short keywords only match whole words.
        assertEquals(Category.OTHER, Categories.of("Barbara"))
    }

    @Test
    fun `category breakdown sums and sorts`() {
        val expenses = listOf(
            Expense("1", "Hotel", 400000, "a", listOf("a"), "a", 1),
            Expense("2", "Dhaba", 30000, "a", listOf("a"), "a", 2),
            Expense("3", "Chai", 4000, "a", listOf("a"), "a", 3),
        )
        assertEquals(listOf(Category.STAY to 400000L, Category.FOOD to 34000L), Categories.breakdown(expenses))
    }

    @Test
    fun `csv export`() {
        val trip = Trip(
            "t", "Goa, 2026", "rahul", "ABC234", listOf("rahul", "amit"),
            mapOf("rahul" to Member("rahul", "Rahul Sharma"), "amit" to Member("amit", "Amit \"Bunty\" Rao")),
            createdAt = 0,
        )
        val expenses = listOf(Expense("1", "Dinner, beach", 60000, "rahul", listOf("rahul", "amit"), "rahul", 0))
        val settlements = listOf(Settlement("s", "amit", "rahul", 10000, confirmed = true, createdAt = 0))
        val balances = Ledger.balances(trip.memberIds, expenses, settlements)
        val csv = CsvExport.build(trip, expenses, settlements, balances)

        assertTrue(csv, csv.startsWith("Trip,\"Goa, 2026\"\n"))
        assertTrue(csv, csv.contains(",\"Dinner, beach\",Food,600.00,Rahul Sharma,\"Rahul Sharma; Amit \"\"Bunty\"\" Rao\","))
        assertTrue(csv, csv.contains(",\"Amit \"\"Bunty\"\" Rao\",Rahul Sharma,100.00,Confirmed"))
        assertTrue(csv, csv.contains("Rahul Sharma,300.00,200.00,gets back"))
        assertTrue(csv, csv.contains("\"Amit \"\"Bunty\"\" Rao\",300.00,-200.00,owes"))
    }
}
