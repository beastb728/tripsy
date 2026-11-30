package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.SplitMode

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
     * Splits [amountPaise] in proportion to [weights] (uid → whole-number weight). Each person gets
     * the rounded-down exact share; the leftover paise go to the largest fractions first (ties in
     * uid order), so the shares always add up to the total and every phone agrees.
     */
    fun weightedShares(amountPaise: Long, weights: Map<String, Long>): Map<String, Long> {
        val w = weights.filterValues { it > 0 }
        val total = w.values.sum()
        if (w.isEmpty() || amountPaise <= 0) return emptyMap()
        val base = w.mapValues { (_, weight) -> amountPaise * weight / total }
        var leftover = amountPaise - base.values.sum()
        val byFraction = w.keys.sortedWith(
            compareByDescending<String> { (amountPaise * w.getValue(it)) % total }.thenBy { it },
        )
        val out = base.toMutableMap()
        for (id in byFraction) {
            if (leftover == 0L) break
            out[id] = out.getValue(id) + 1
            leftover--
        }
        return out
    }

    /**
     * What each person in [e]'s split owes for it. Always adds up to the expense amount: a broken
     * custom split (exact amounts that don't add up, weights for nobody) falls back to equal shares
     * so balances still sum to zero.
     */
    fun sharesOf(e: Expense): Map<String, Long> {
        val people = e.splitAmong.distinct()
        val custom = e.customShares.filterKeys { it in people }
        return when (e.splitMode) {
            SplitMode.EQUAL -> splitShares(e.amountPaise, people)
            SplitMode.SHARES -> {
                // Anyone added without a weight (e.g. "Add me" from an older phone) counts as 1.
                val weights = people.associateWith { custom[it] ?: 1L }
                weightedShares(e.amountPaise, weights).ifEmpty { splitShares(e.amountPaise, people) }
            }
            SplitMode.EXACT ->
                if (custom.keys == people.toSet() && custom.values.all { it >= 0 } && custom.values.sum() == e.amountPaise) {
                    custom.filterValues { it > 0 }
                } else {
                    splitShares(e.amountPaise, people)
                }
        }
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
            val shares = sharesOf(e)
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
        expenses.filterNot { it.needsSplit }.sumOf { sharesOf(it)[uid] ?: 0L }
}
