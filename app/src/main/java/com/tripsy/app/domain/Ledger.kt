package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.Settlement

/** One suggested repayment: [from] pays [to]. */
data class Transfer(val from: String, val to: String, val amountPaise: Long)

object Ledger {

    /**
     * Splits [amountPaise] equally. Leftover paise (₹100 between 3 = 3333 + 3333 + 3334) go to
     * people in uid order, so every phone computes exactly the same shares.
     */
    fun splitShares(amountPaise: Long, people: Collection<String>): Map<String, Long> {
        val ids = people.distinct().sorted()
        if (ids.isEmpty() || amountPaise <= 0) return emptyMap()
        val base = amountPaise / ids.size
        val remainder = amountPaise % ids.size
        return ids.mapIndexed { i, id -> id to base + if (i < remainder) 1 else 0 }.toMap()
    }

    /**
     * Net balance per person: positive = the group owes them, negative = they owe the group.
     * Only confirmed settlements count. Always sums to zero.
     */
    fun balances(
        memberIds: Collection<String>,
        expenses: List<Expense>,
        settlements: List<Settlement>,
    ): Map<String, Long> {
        val balance = memberIds.associateWith { 0L }.toMutableMap()
        for (e in expenses) {
            if (e.needsSplit) continue
            val shares = splitShares(e.amountPaise, e.splitAmong)
            if (shares.isEmpty()) continue
            balance.merge(e.paidBy, e.amountPaise, Long::plus)
            shares.forEach { (id, share) -> balance.merge(id, -share, Long::plus) }
        }
        for (s in settlements) {
            if (!s.confirmed || s.amountPaise <= 0) continue
            balance.merge(s.from, s.amountPaise, Long::plus)
            balance.merge(s.to, -s.amountPaise, Long::plus)
        }
        return balance
    }

    /**
     * Fewest-ish transfers to settle everyone: repeatedly match the biggest debtor with the biggest
     * creditor. Each step clears at least one person, so n people need at most n-1 transfers.
     */
    fun settleUp(balances: Map<String, Long>): List<Transfer> {
        val remaining = balances.filterValues { it != 0L }.toMutableMap()
        val transfers = mutableListOf<Transfer>()
        while (true) {
            val creditor = remaining.entries.filter { it.value > 0 }
                .sortedWith(compareBy({ -it.value }, { it.key })).firstOrNull() ?: break
            val debtor = remaining.entries.filter { it.value < 0 }
                .sortedWith(compareBy({ it.value }, { it.key })).firstOrNull() ?: break
            val creditorId = creditor.key
            val creditorBalance = creditor.value
            val debtorId = debtor.key
            val debtorBalance = debtor.value

            val amount = minOf(creditorBalance, -debtorBalance)
            transfers += Transfer(from = debtorId, to = creditorId, amountPaise = amount)
            remaining[creditorId] = creditorBalance - amount
            remaining[debtorId] = debtorBalance + amount
        }
        return transfers
    }

    /** How much [uid] has consumed in total (their shares), regardless of who paid. */
    fun spentBy(uid: String, expenses: List<Expense>): Long =
        expenses.filterNot { it.needsSplit }.sumOf { splitShares(it.amountPaise, it.splitAmong)[uid] ?: 0L }
}
