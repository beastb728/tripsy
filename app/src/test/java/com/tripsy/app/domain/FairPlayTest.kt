package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FairPlayTest {
    private val hour = 60 * 60 * 1000L
    private val now = 100 * hour

    private fun expense(
        id: String = "e",
        amount: Long = 30000,
        paidBy: String = "rahul",
        split: List<String> = listOf("rahul", "amit", "priya"),
        at: Long = now,
        description: String = "Sharma Dhaba",
    ) = Expense(id, description, amount, paidBy, split, createdBy = paidBy, createdAt = at)

    @Test
    fun `share status`() {
        val e = expense(at = now - hour)
        assertEquals(ShareStatus.CONFIRMED, ShareCheck.status(e, "rahul", now)) // payer
        assertEquals(ShareStatus.PENDING, ShareCheck.status(e, "amit", now))
        assertEquals(ShareStatus.CONFIRMED, ShareCheck.status(e.copy(confirmedBy = listOf("amit")), "amit", now))
        assertEquals(ShareStatus.NOT_INVOLVED, ShareCheck.status(e, "neha", now))
        assertEquals(ShareStatus.NOT_INVOLVED, ShareCheck.status(e.copy(needsSplit = true), "amit", now))
        assertEquals(ShareStatus.AUTO_ACCEPTED, ShareCheck.status(expense(at = now - 7 * hour), "amit", now))
        // Logged by someone else: the payer and the person who logged it both count as confirmed.
        val loggedByPriya = e.copy(createdBy = "priya")
        assertEquals(ShareStatus.CONFIRMED, ShareCheck.status(loggedByPriya, "rahul", now))
        assertEquals(ShareStatus.CONFIRMED, ShareCheck.status(loggedByPriya, "priya", now))
        assertEquals(ShareStatus.PENDING, ShareCheck.status(loggedByPriya, "amit", now))
    }

    @Test
    fun `pending lists only my unanswered shares`() {
        val list = listOf(
            expense(id = "a", at = now - hour),
            expense(id = "b", at = now - hour, split = listOf("rahul", "priya")),
            expense(id = "c", at = now - 8 * hour),
        )
        assertEquals(listOf("a"), ShareCheck.pending("amit", list, now).map { it.id })
    }

    @Test
    fun `duplicate catcher`() {
        val existing = listOf(
            expense(id = "a", amount = 30000, at = now - 10 * 60_000),
            expense(id = "b", amount = 45000, at = now - 2 * hour),
        )
        assertEquals("a", Duplicates.likelyDuplicateOf(30000, now, existing)?.id)
        assertNull(Duplicates.likelyDuplicateOf(30000, now, existing, ignoreId = "a"))
        assertNull(Duplicates.likelyDuplicateOf(45000, now, existing)) // too long ago
        assertNull(Duplicates.likelyDuplicateOf(12000, now, existing))

        val feed = existing + expense(id = "c", amount = 30000, at = now)
        assertEquals(setOf("a", "c"), Duplicates.flagged(feed))
    }

    @Test
    fun `edit descriptions`() {
        val names = mapOf("rahul" to "Rahul", "amit" to "Amit", "priya" to "Priya", "neha" to "Neha")
        val old = expense()
        assertNull(ExpenseDiff.describe(old, 30000, "rahul", old.splitAmong, "Sharma Dhaba") { names[it]!! })
        assertEquals(
            "edited Sharma Dhaba (₹300): ₹300 → ₹350; added Neha; removed Priya",
            ExpenseDiff.describe(old, 35000, "rahul", listOf("rahul", "amit", "neha"), "Sharma Dhaba") { names[it]!! },
        )
        assertEquals(
            "edited Sharma Dhaba (₹300): paid by Amit (was Rahul); renamed to \"Dinner\"",
            ExpenseDiff.describe(old, 30000, "amit", old.splitAmong, "Dinner") { names[it]!! },
        )
        val later = old.copy(needsSplit = true)
        assertTrue(
            ExpenseDiff.describe(later, 30000, "rahul", listOf("rahul", "amit"), "Sharma Dhaba") { names[it]!! }!!
                .endsWith("split it between Rahul, Amit"),
        )
    }
}
