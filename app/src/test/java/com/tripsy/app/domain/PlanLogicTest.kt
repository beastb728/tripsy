package com.tripsy.app.domain

import com.tripsy.app.model.PackItem
import com.tripsy.app.model.PlanItem
import com.tripsy.app.model.Poll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlanLogicTest {
    @Test
    fun `poll tally and leaders`() {
        val p = Poll("p", "Dinner?", listOf("Thalassa", "Britto's", "Fisherman's Wharf"), mapOf("a" to 0, "b" to 1, "c" to 0, "d" to 9), "a", false, 0)
        val t = Polls.tally(p)
        assertEquals(listOf(2, 1, 0), t.counts)
        assertEquals(3, t.total) // the out-of-range vote is ignored
        assertEquals(setOf(0), t.leaders)
        assertEquals(setOf(0, 1), Polls.tally(p.copy(votes = mapOf("a" to 0, "b" to 1))).leaders)
        assertEquals(emptySet<Int>(), Polls.tally(p.copy(votes = emptyMap())).leaders)
    }

    @Test
    fun `poll options are cleaned`() {
        assertEquals(listOf("Beach", "Fort"), Polls.cleanOptions(listOf(" Beach ", "", "beach", "Fort")))
        assertEquals(6, Polls.cleanOptions((1..10).map { "Option $it" }).size)
    }

    @Test
    fun `itinerary groups by day and sorts by time`() {
        fun item(id: String, day: String, time: String, at: Long, cost: Long? = null) = PlanItem(id, day, time, id, cost, "a", at)
        val items = listOf(
            item("dinner", "Day 1", "8 pm", 1, 150000),
            item("breakfast", "Day 1", "8:30 am", 2),
            item("fort", "Day 2", "10:00", 3, 5000),
            item("sunset", "Day 1", "6.15 pm", 4),
            item("shopping", "Day 1", "sometime", 5),
        )
        val days = Itinerary.byDay(items)
        assertEquals(listOf("Day 1", "Day 2"), days.map { it.first })
        assertEquals(listOf("breakfast", "sunset", "dinner", "shopping"), days[0].second.map { it.id })
        assertEquals(155000L, Itinerary.totalEstimate(items))
    }

    @Test
    fun `time parsing`() {
        assertEquals(7 * 60 + 30, Itinerary.minutesOf("7:30"))
        assertEquals(19 * 60 + 30, Itinerary.minutesOf("7.30 pm"))
        assertEquals(6 * 60, Itinerary.minutesOf("6 AM"))
        assertEquals(30, Itinerary.minutesOf("12:30 am"))
        assertEquals(12 * 60, Itinerary.minutesOf("12 pm"))
        assertNull(Itinerary.minutesOf("7"))
        assertNull(Itinerary.minutesOf("evening"))
        assertNull(Itinerary.minutesOf("25:00"))
    }

    @Test
    fun `packing progress and order`() {
        val items = listOf(
            PackItem("speaker", "Speaker", "amit", false, 1),
            PackItem("charger", "Charger", null, false, 2),
            PackItem("sunscreen", "Sunscreen", "neha", true, 3),
        )
        assertEquals(Packing.Progress(done = 1, total = 3, unassigned = 1), Packing.progress(items))
        assertEquals(listOf("charger", "speaker", "sunscreen"), Packing.sorted(items).map { it.id })
    }
}
