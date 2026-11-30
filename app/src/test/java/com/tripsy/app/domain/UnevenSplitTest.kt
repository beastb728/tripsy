package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.SplitMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnevenSplitTest {

    private fun expense(
        amount: Long,
        paidBy: String,
        split: List<String>,
        mode: SplitMode,
        custom: Map<String, Long> = emptyMap(),
    ) = Expense("e", "", amount, paidBy, split, paidBy, 0, splitMode = mode, customShares = custom)

    @Test
    fun `two shares pay twice as much as one`() {
        // ₹400 dinner: Amit had 2 plates, Neha and Rahul one each.
        val e = expense(40000, "rahul", listOf("amit", "neha", "rahul"), SplitMode.SHARES, mapOf("amit" to 2L, "neha" to 1L, "rahul" to 1L))
        assertEquals(mapOf("amit" to 20000L, "neha" to 10000L, "rahul" to 10000L), Ledger.sharesOf(e))
    }

    @Test
    fun `weighted leftover paise go to the biggest fractions and always add up`() {
        // ₹100 by 1:1:1 → 3333.33 each; one leftover paisa goes to "a" (tie → uid order).
        assertEquals(mapOf("a" to 3334L, "b" to 3333L, "c" to 3333L), Ledger.weightedShares(10000, mapOf("c" to 1L, "b" to 1L, "a" to 1L)))
        // ₹1 by 2:1 → 66.67 and 33.33; the leftover paisa goes to the 0.67 fraction.
        assertEquals(mapOf("x" to 67L, "y" to 33L), Ledger.weightedShares(100, mapOf("x" to 2L, "y" to 1L)))
        for (amount in listOf(1L, 7L, 999L, 12345L, 100001L)) {
            val shares = Ledger.weightedShares(amount, mapOf("a" to 3L, "b" to 5L, "c" to 7L, "d" to 1L))
            assertEquals(amount, shares.values.sum())
        }
    }

    @Test
    fun `someone added without a weight counts as one share`() {
        val e = expense(30000, "a", listOf("a", "b", "c"), SplitMode.SHARES, mapOf("a" to 1L, "b" to 1L))
        assertEquals(mapOf("a" to 10000L, "b" to 10000L, "c" to 10000L), Ledger.sharesOf(e))
    }

    @Test
    fun `exact amounts are used as typed`() {
        val e = expense(50000, "neha", listOf("amit", "neha"), SplitMode.EXACT, mapOf("amit" to 35000L, "neha" to 15000L))
        assertEquals(mapOf("amit" to 35000L, "neha" to 15000L), Ledger.sharesOf(e))
        val b = Ledger.balances(listOf("amit", "neha"), listOf(e), emptyList())
        assertEquals(-35000L, b["amit"])
        assertEquals(35000L, b["neha"])
    }

    @Test
    fun `exact amounts that don't add up fall back to equal so balances stay at zero`() {
        val e = expense(30000, "a", listOf("a", "b"), SplitMode.EXACT, mapOf("a" to 10000L, "b" to 10000L))
        assertEquals(mapOf("a" to 15000L, "b" to 15000L), Ledger.sharesOf(e))
        // Someone in the split with no amount (e.g. added by an older phone) also falls back.
        val missing = expense(30000, "a", listOf("a", "b", "c"), SplitMode.EXACT, mapOf("a" to 10000L, "b" to 20000L))
        assertEquals(30000L, Ledger.sharesOf(missing).values.sum())
        assertEquals(3, Ledger.sharesOf(missing).size)
    }

    @Test
    fun `paid for someone else puts the whole amount on them`() {
        // Priya paid ₹250 for Karan's ticket; she isn't in the split.
        val e = expense(25000, "priya", listOf("karan"), SplitMode.EXACT, mapOf("karan" to 25000L))
        val b = Ledger.balances(listOf("priya", "karan"), listOf(e), emptyList())
        assertEquals(25000L, b["priya"])
        assertEquals(-25000L, b["karan"])
    }

    @Test
    fun `a zero exact share leaves that person out of what they owe`() {
        val e = expense(20000, "a", listOf("a", "b"), SplitMode.EXACT, mapOf("a" to 20000L, "b" to 0L))
        assertEquals(mapOf("a" to 20000L), Ledger.sharesOf(e))
        assertEquals(0L, Ledger.spentBy("b", listOf(e)))
    }

    @Test
    fun `mixed trip of equal and uneven expenses settles to zero`() {
        val people = listOf("a", "b", "c")
        val expenses = listOf(
            expense(30000, "a", people, SplitMode.EQUAL),
            expense(70001, "b", people, SplitMode.SHARES, mapOf("a" to 3L, "b" to 2L, "c" to 1L)),
            expense(12000, "c", listOf("a", "c"), SplitMode.EXACT, mapOf("a" to 2000L, "c" to 10000L)),
        )
        val b = Ledger.balances(people, expenses, emptyList())
        assertEquals(0L, b.values.sum())
        val transfers = Ledger.settleUp(b)
        assertTrue(transfers.size <= 2)
    }

    @Test
    fun `edit history says when the split changes`() {
        val old = expense(30000, "a", listOf("a", "b"), SplitMode.EQUAL)
        val text = ExpenseDiff.describe(old, 30000, "a", listOf("a", "b"), "", SplitMode.SHARES, mapOf("a" to 2L, "b" to 1L)) { it }
        assertEquals("edited an expense (₹300): changed the shares", text)
    }
}
