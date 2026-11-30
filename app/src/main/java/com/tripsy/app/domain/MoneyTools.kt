package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.SplitMode
import com.tripsy.app.model.Trip

/**
 * "Who should pay next?" If whoever is furthest behind picks up the next bill, balances even out
 * during the trip and the final settle-up shrinks to almost nothing.
 */
object PayNext {
    /** Below this, nobody is meaningfully behind. */
    const val THRESHOLD_PAISE = 5_000L // ₹50

    data class Suggestion(val uid: String, val behindPaise: Long)

    fun suggest(balances: Map<String, Long>, candidates: Collection<String>): Suggestion? {
        if (candidates.size < 2) return null
        val (uid, balance) = candidates.map { it to (balances[it] ?: 0L) }
            .minWithOrNull(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first }) ?: return null
        return if (-balance >= THRESHOLD_PAISE) Suggestion(uid, -balance) else null
    }
}

enum class Category(val label: String, val emoji: String) {
    FOOD("Food", "🍛"),
    DRINKS("Drinks", "🍺"),
    ROAD("Fuel & road", "⛽"),
    TRAVEL("Travel", "🚕"),
    STAY("Stay", "🏨"),
    FUN("Fun & tickets", "🎟️"),
    SHOPPING("Shopping", "🛒"),
    OTHER("Other", "🧾"),
}

/** Guesses a category from the description or payee name ("Sharma Dhaba" → Food). */
object Categories {
    private val KEYWORDS: List<Pair<Category, List<String>>> = listOf(
        Category.DRINKS to listOf("drinks", "beer", "bar", "pub", "wine", "liquor", "theka", "brewery", "brewpub", "whisky", "rum"),
        Category.ROAD to listOf(
            "fuel", "petrol", "diesel", "cng", "indian oil", "indianoil", "iocl", "hpcl", "bharat petroleum", "bpcl",
            "shell", "pump", "toll", "fastag", "parking",
        ),
        Category.STAY to listOf("stay", "hotel", "hostel", "airbnb", "oyo", "room", "resort", "homestay", "camp", "lodge", "villa", "zostel"),
        Category.TRAVEL to listOf(
            "travel", "cab", "taxi", "uber", "ola", "rapido", "auto", "bus", "train", "irctc", "flight", "metro", "ferry",
            "scooty", "rental", "bike", "redbus", "makemytrip", "goibibo", "indigo", "ticket counter",
        ),
        Category.FUN to listOf(
            "tickets", "ticket", "entry", "museum", "park", "rafting", "trek", "paragliding", "activity", "adventure",
            "show", "movie", "club", "scuba", "boating", "fort", "zoo", "bookmyshow",
        ),
        Category.SHOPPING to listOf("shopping", "market", "store", "mart", "dmart", "souvenir", "clothes", "amazon", "flipkart", "bazaar", "emporium"),
        Category.FOOD to listOf(
            "food", "dhaba", "restaurant", "cafe", "café", "chai", "coffee", "tea", "lunch", "dinner", "breakfast", "snack",
            "maggi", "pizza", "swiggy", "zomato", "biryani", "juice", "ice cream", "icecream", "dosa", "thali", "bakery",
            "sweets", "kitchen", "canteen", "momos", "burger", "kfc", "mcdonald", "dominos", "chaiwala", "rasoi", "bhojanalaya",
        ),
    )

    fun of(description: String): Category {
        val text = description.lowercase()
        for ((category, words) in KEYWORDS) {
            if (words.any { matches(text, it) }) return category
        }
        return Category.OTHER
    }

    /**
     * Short words (bar, cab, oyo…) must stand alone so "Sharma Dhaba" isn't a bar; longer ones
     * may sit inside a run-together payee name ("Sharmadhaba", "Chaiwala").
     */
    private fun matches(text: String, word: String): Boolean =
        if (word.length <= 3) Regex("""(^|[^a-z])${Regex.escape(word)}($|[^a-z])""").containsMatchIn(text)
        else text.contains(word)

    /** Total per category, biggest first. Includes split-later payments (money was spent either way). */
    fun breakdown(expenses: List<Expense>): List<Pair<Category, Long>> =
        expenses.groupBy { of(it.description) }
            .map { (c, list) -> c to list.sumOf { it.amountPaise } }
            .sortedByDescending { it.second }
}

/** A plain spreadsheet of the whole trip, for sharing or keeping. */
object CsvExport {
    fun build(trip: Trip, expenses: List<Expense>, settlements: List<Settlement>, balances: Map<String, Long>): String {
        fun name(uid: String) = trip.member(uid).name
        fun cell(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
        fun rupees(p: Long) = Money.toDecimalString(p).let { if (p < 0) "-" + Money.toDecimalString(-p) else it }
        val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)

        val out = StringBuilder()
        out.appendLine("Trip,${cell(trip.name)}")
        out.appendLine()
        out.appendLine("Expenses")
        out.appendLine("Date,Description,Category,Amount (INR),Paid by,Split between,Status")
        for (e in expenses.sortedBy { it.createdAt }) {
            out.appendLine(
                listOf(
                    if (e.createdAt > 0) date.format(java.util.Date(e.createdAt)) else "",
                    cell(e.description),
                    Categories.of(e.description).label,
                    Money.toDecimalString(e.amountPaise),
                    cell(name(e.paidBy)),
                    cell(
                        if (e.splitMode == SplitMode.EQUAL || e.needsSplit) {
                            e.splitAmong.joinToString("; ") { name(it) }
                        } else {
                            Ledger.sharesOf(e).let { sh -> e.splitAmong.joinToString("; ") { "${name(it)} ${Money.toDecimalString(sh[it] ?: 0L)}" } }
                        },
                    ),
                    if (e.needsSplit) "Needs splitting" else "",
                ).joinToString(","),
            )
        }
        if (settlements.isNotEmpty()) {
            out.appendLine()
            out.appendLine("Repayments")
            out.appendLine("Date,From,To,Amount (INR),Status")
            for (s in settlements.sortedBy { it.createdAt }) {
                out.appendLine(
                    listOf(
                        if (s.createdAt > 0) date.format(java.util.Date(s.createdAt)) else "",
                        cell(name(s.from)), cell(name(s.to)), Money.toDecimalString(s.amountPaise),
                        if (s.confirmed) "Confirmed" else "Waiting for confirmation",
                    ).joinToString(","),
                )
            }
        }
        out.appendLine()
        out.appendLine("Balances")
        out.appendLine("Person,Spent (their share),Balance (INR),Meaning")
        for (m in trip.orderedMembers) {
            val b = balances[m.uid] ?: 0
            out.appendLine(
                listOf(
                    cell(m.name),
                    Money.toDecimalString(Ledger.spentBy(m.uid, expenses)),
                    rupees(b),
                    when {
                        b > 0 -> "gets back"
                        b < 0 -> "owes"
                        else -> "settled"
                    },
                ).joinToString(","),
            )
        }
        return out.toString()
    }
}
