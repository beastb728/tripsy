package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.SplitMode
import kotlin.math.abs

/** Where one person stands on one expense. */
enum class ShareStatus {
    /** Not in the split (or it's still waiting to be split). */
    NOT_INVOLVED,
    /** They paid it, added it, or tapped "Yes". */
    CONFIRMED,
    /** Nobody objected within [ShareCheck.AUTO_ACCEPT_MS], so it counts as agreed. */
    AUTO_ACCEPTED,
    /** Waiting for them to say "Yes" or "Not me". */
    PENDING,
}

/**
 * Share check-ins: everyone in a split gets asked "is this yours?" so mistakes surface the same
 * day, while people still remember, rather than at the final settle-up. Shares count toward
 * balances either way; silence for a few hours means yes.
 */
object ShareCheck {
    const val AUTO_ACCEPT_MS = 6 * 60 * 60 * 1000L

    fun status(e: Expense, uid: String, now: Long): ShareStatus = when {
        e.needsSplit || uid !in e.splitAmong -> ShareStatus.NOT_INVOLVED
        uid == e.paidBy || uid == e.createdBy || uid in e.confirmedBy -> ShareStatus.CONFIRMED
        e.createdAt > 0 && now - e.createdAt >= AUTO_ACCEPT_MS -> ShareStatus.AUTO_ACCEPTED
        else -> ShareStatus.PENDING
    }

    fun pending(uid: String, expenses: List<Expense>, now: Long): List<Expense> =
        expenses.filter { status(it, uid, now) == ShareStatus.PENDING }
}

/** Catches the same payment logged twice (two people both added the dhaba bill). */
object Duplicates {
    const val WINDOW_MS = 30 * 60 * 1000L

    /** An existing expense that looks like the one about to be saved, if any. */
    fun likelyDuplicateOf(amountPaise: Long, at: Long, existing: List<Expense>, ignoreId: String? = null): Expense? =
        existing.firstOrNull {
            it.id != ignoreId && it.amountPaise == amountPaise && it.createdAt > 0 && abs(it.createdAt - at) <= WINDOW_MS
        }

    /** Ids of expenses in the feed that look like duplicates of another one. */
    fun flagged(expenses: List<Expense>): Set<String> {
        val out = mutableSetOf<String>()
        val sorted = expenses.filter { it.createdAt > 0 }.sortedBy { it.createdAt }
        for (i in sorted.indices) {
            for (j in i + 1 until sorted.size) {
                if (sorted[j].createdAt - sorted[i].createdAt > WINDOW_MS) break
                if (sorted[i].amountPaise == sorted[j].amountPaise) {
                    out += sorted[i].id
                    out += sorted[j].id
                }
            }
        }
        return out
    }
}

/** Plain-language summary of an edit, for the trip history. */
object ExpenseDiff {
    fun describe(
        old: Expense,
        newAmountPaise: Long,
        newPaidBy: String,
        newSplit: List<String>,
        newDescription: String,
        newMode: SplitMode = SplitMode.EQUAL,
        newShares: Map<String, Long> = emptyMap(),
        nameOf: (String) -> String,
    ): String? {
        val changes = mutableListOf<String>()
        if (old.amountPaise != newAmountPaise) {
            changes += "${Money.format(old.amountPaise)} → ${Money.format(newAmountPaise)}"
        }
        if (old.paidBy != newPaidBy) changes += "paid by ${nameOf(newPaidBy)} (was ${nameOf(old.paidBy)})"
        if (!old.needsSplit) {
            val added = newSplit.filter { it !in old.splitAmong }
            val removed = old.splitAmong.filter { it !in newSplit }
            if (added.isNotEmpty()) changes += "added " + added.joinToString(", ", transform = nameOf)
            if (removed.isNotEmpty()) changes += "removed " + removed.joinToString(", ", transform = nameOf)
            if (old.splitMode != newMode || (newMode != SplitMode.EQUAL && old.customShares != newShares)) {
                changes += when (newMode) {
                    SplitMode.EQUAL -> "split it equally"
                    SplitMode.SHARES -> "changed the shares"
                    SplitMode.EXACT -> "changed who pays what"
                }
            }
        } else {
            changes += "split it between " + newSplit.joinToString(", ", transform = nameOf)
        }
        if (old.description.trim() != newDescription.trim() && newDescription.isNotBlank()) {
            changes += "renamed to \"${newDescription.trim()}\""
        }
        if (changes.isEmpty()) return null
        return "edited ${label(old)}: " + changes.joinToString("; ")
    }

    /** "Sharma Dhaba (₹300)". */
    fun label(e: Expense) = "${e.description.ifBlank { "an expense" }} (${Money.format(e.amountPaise)})"
}
