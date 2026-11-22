package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.Settlement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTest {

    private fun expense(amount: Long, paidBy: String, vararg split: String) =
        Expense("e", "", amount, paidBy, split.toList(), paidBy, 0)

    private val five = listOf("amit", "karan", "neha", "priya", "rahul")

    @Test
    fun `equal split puts leftover paise on the first people by uid`() {
        val shares = Ledger.splitShares(10000, listOf("c", "a", "b"))
        assertEquals(mapOf("a" to 3334L, "b" to 3333L, "c" to 3333L), shares)
        assertEquals(10000L, shares.values.sum())
    }

    @Test
    fun `duplicates and empty splits are handled`() {
        assertEquals(mapOf("a" to 500L), Ledger.splitShares(500, listOf("a", "a")))
        assertTrue(Ledger.splitShares(500, emptyList()).isEmpty())
        assertTrue(Ledger.splitShares(0, listOf("a")).isEmpty())
    }

    @Test
    fun `only the three who ate pay for the dhaba`() {
        // Rahul pays ₹300 for himself, Amit and Priya. Karan and Neha weren't there.
        val b = Ledger.balances(five, listOf(expense(30000, "rahul", "rahul", "amit", "priya")), emptyList())
        assertEquals(20000L, b["rahul"])
        assertEquals(-10000L, b["amit"])
        assertEquals(-10000L, b["priya"])
        assertEquals(0L, b["karan"])
        assertEquals(0L, b["neha"])
        assertEquals(0L, b.values.sum())
    }

    @Test
    fun `payer who is not part of the split is fully owed`() {
        // Rahul buys Neha a parcel she asked for.
        val b = Ledger.balances(five, listOf(expense(15000, "rahul", "neha")), emptyList())
        assertEquals(15000L, b["rahul"])
        assertEquals(-15000L, b["neha"])
    }

    @Test
    fun `only confirmed settlements count`() {
        val expenses = listOf(expense(30000, "rahul", "rahul", "amit", "priya"))
        val pending = Settlement("s1", "amit", "rahul", 10000, confirmed = false, createdAt = 0)
        val confirmed = pending.copy(id = "s2", confirmed = true)

        assertEquals(-10000L, Ledger.balances(five, expenses, listOf(pending))["amit"])
        val after = Ledger.balances(five, expenses, listOf(confirmed))
        assertEquals(0L, after["amit"])
        assertEquals(10000L, after["rahul"])
    }

    @Test
    fun `settle up uses at most n-1 transfers and clears everyone`() {
        val expenses = listOf(
            expense(500000, "rahul", *five.toTypedArray()), // hotel ₹5000, everyone
            expense(120000, "amit", "amit", "karan", "rahul"), // fuel for car 1
            expense(30000, "priya", "priya", "neha"), // snacks
            expense(9000, "karan", *five.toTypedArray()), // chai
        )
        val balances = Ledger.balances(five, expenses, emptyList())
        val transfers = Ledger.settleUp(balances)

        assertTrue(transfers.size <= five.size - 1)
        assertTrue(transfers.all { it.amountPaise > 0 && it.from != it.to })

        val after = balances.toMutableMap()
        transfers.forEach {
            after.merge(it.from, it.amountPaise, Long::plus)
            after.merge(it.to, -it.amountPaise, Long::plus)
        }
        assertTrue("Everyone should be at zero: $after", after.values.all { it == 0L })
    }

    @Test
    fun `settle up of a simple chain is one transfer each`() {
        val transfers = Ledger.settleUp(mapOf("a" to 300L, "b" to -100L, "c" to -200L))
        assertEquals(listOf(Transfer("c", "a", 200), Transfer("b", "a", 100)), transfers)
    }

    @Test
    fun `nothing to settle when everyone is even`() {
        assertTrue(Ledger.settleUp(mapOf("a" to 0L, "b" to 0L)).isEmpty())
    }

    @Test
    fun `split-later expenses stay out of balances until split`() {
        val later = expense(60000, "rahul", "rahul").copy(needsSplit = true)
        val b = Ledger.balances(five, listOf(later), emptyList())
        assertTrue(b.values.all { it == 0L })
        assertEquals(0L, Ledger.spentBy("rahul", listOf(later)))

        val split = later.copy(needsSplit = false, splitAmong = listOf("rahul", "amit", "priya"))
        assertEquals(-20000L, Ledger.balances(five, listOf(split), emptyList())["amit"])
    }

    @Test
    fun `away members are left out of the default split`() {
        val trip = com.tripsy.app.model.Trip(
            id = "t", name = "Goa", createdBy = "rahul", joinCode = "ABC234",
            memberIds = listOf("rahul", "amit", "neha"),
            members = mapOf(
                "rahul" to com.tripsy.app.model.Member("rahul", "Rahul"),
                "amit" to com.tripsy.app.model.Member("amit", "Amit"),
                "neha" to com.tripsy.app.model.Member("neha", "Neha", away = true),
            ),
            createdAt = 0,
        )
        assertEquals(listOf("rahul", "amit"), trip.presentIds)
        val everyoneAway = trip.copy(members = trip.members.mapValues { it.value.copy(away = true) })
        assertEquals(trip.memberIds, everyoneAway.presentIds)
    }

    @Test
    fun `spentBy sums a person's shares`() {
        val expenses = listOf(
            expense(30000, "rahul", "rahul", "amit", "priya"),
            expense(10000, "amit", "amit", "neha"),
        )
        assertEquals(15000L, Ledger.spentBy("amit", expenses))
        assertEquals(0L, Ledger.spentBy("karan", expenses))
    }
}
