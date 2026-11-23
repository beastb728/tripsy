package com.tripsy.app.domain

import com.tripsy.app.model.Expense
import com.tripsy.app.model.Trip
import java.util.Calendar
import java.util.TimeZone

data class Personality(val emoji: String, val title: String, val reason: String)

/** Everything Trip Wrapped shows. Amounts in paise. */
data class WrappedStats(
    val totalPaise: Long,
    val expenseCount: Int,
    val days: Int,
    val perPersonPaise: Long,
    /** Who paid the most money out of pocket. */
    val topFunder: Pair<String, Long>?,
    /** Whose shares added up to the most. */
    val biggestSpender: Pair<String, Long>?,
    val priciest: Expense?,
    val topCategory: Pair<Category, Long>?,
    val chaiCount: Int,
    /** "Sat 23 Nov" → total that day. */
    val busiestDay: Pair<String, Long>?,
    val personalities: Map<String, Personality>,
)

object WrappedMaker {
    private val CHAI = Regex("""\b(chai|tea|chaiwala|chaiwalla)\b|chai""", RegexOption.IGNORE_CASE)

    fun make(trip: Trip, expenses: List<Expense>, tz: TimeZone = TimeZone.getDefault()): WrappedStats {
        val real = expenses.filter { it.amountPaise > 0 }
        val total = real.sumOf { it.amountPaise }
        val members = trip.memberIds

        val paid = members.associateWith { uid -> real.filter { it.paidBy == uid }.sumOf { it.amountPaise } }
        val spent = members.associateWith { uid -> Ledger.spentBy(uid, real) }

        val dayKeys = real.filter { it.createdAt > 0 }.groupBy { dayLabel(it.createdAt, tz) }
        val busiest = dayKeys.mapValues { (_, list) -> list.sumOf { it.amountPaise } }.maxByOrNull { it.value }?.toPair()

        return WrappedStats(
            totalPaise = total,
            expenseCount = real.size,
            days = dayKeys.size.coerceAtLeast(if (real.isEmpty()) 0 else 1),
            perPersonPaise = if (members.isEmpty()) 0 else total / members.size,
            topFunder = paid.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.toPair(),
            biggestSpender = spent.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.toPair(),
            priciest = real.maxByOrNull { it.amountPaise },
            topCategory = Categories.breakdown(real).firstOrNull { it.first != Category.OTHER } ?: Categories.breakdown(real).firstOrNull(),
            chaiCount = real.count { CHAI.containsMatchIn(it.description) },
            busiestDay = busiest,
            personalities = personalities(members, real, paid, spent, tz),
        )
    }

    /**
     * One title per person, each title given to whoever fits it best and nobody gets two.
     * Order matters: the most flattering/funny titles are handed out first.
     */
    fun personalities(
        members: List<String>,
        expenses: List<Expense>,
        paid: Map<String, Long>,
        spent: Map<String, Long>,
        tz: TimeZone = TimeZone.getDefault(),
    ): Map<String, Personality> {
        fun involved(uid: String) = expenses.filter { !it.needsSplit && uid in it.splitAmong }
        val food = members.associateWith { uid ->
            val mine = spent[uid] ?: 0L
            if (mine == 0L) 0.0 else involved(uid).filter { Categories.of(it.description) in setOf(Category.FOOD, Category.DRINKS) }
                .sumOf { Ledger.splitShares(it.amountPaise, it.splitAmong)[uid] ?: 0L }.toDouble() / mine
        }
        val chai = members.associateWith { uid -> involved(uid).count { CHAI.containsMatchIn(it.description) } }
        // Ties (everyone shared the chai) go to whoever kept paying for it.
        val chaiPaid = members.associateWith { uid -> expenses.count { it.paidBy == uid && CHAI.containsMatchIn(it.description) } }
        val night = members.associateWith { uid -> involved(uid).count { it.createdAt > 0 && hourOf(it.createdAt, tz).let { h -> h >= 22 || h < 4 } } }
        val logged = members.associateWith { uid -> expenses.count { it.createdBy == uid } }

        data class Rule(val p: (String) -> Personality, val score: (String) -> Double, val minimum: Double)
        val rules = listOf(
            Rule({ Personality("🏦", "The Banker", "paid ${Money.format(paid[it] ?: 0)} up front") }, { (paid[it] ?: 0).toDouble() }, 1.0),
            Rule({ Personality("☕", "The Chai Addict", "in on ${chai[it]} chai stops") }, { (chai[it] ?: 0) + (chaiPaid[it] ?: 0) * 0.1 }, 3.0),
            Rule({ Personality("🍛", "The Foodie", "${((food[it] ?: 0.0) * 100).toInt()}% of their spend was food & drinks") }, { food[it] ?: 0.0 }, 0.4),
            Rule({ Personality("🦉", "The Night Owl", "${night[it]} expenses after 10 PM") }, { (night[it] ?: 0).toDouble() }, 2.0),
            Rule({ Personality("🧾", "The Accountant", "logged ${logged[it]} expenses") }, { (logged[it] ?: 0).toDouble() }, 3.0),
        )
        val out = linkedMapOf<String, Personality>()
        for (rule in rules) {
            val best = members.filter { it !in out }.maxWithOrNull(compareBy<String> { rule.score(it) }.thenBy { it }) ?: break
            if (rule.score(best) >= rule.minimum) out[best] = rule.p(best)
        }
        for (uid in members) out.getOrPut(uid) { Personality("😎", "The Chill One", "just vibed and paid their share") }
        return out
    }

    private fun cal(millis: Long, tz: TimeZone) = Calendar.getInstance(tz).apply { timeInMillis = millis }
    private fun hourOf(millis: Long, tz: TimeZone) = cal(millis, tz).get(Calendar.HOUR_OF_DAY)

    fun dayLabel(millis: Long, tz: TimeZone): String {
        val f = java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.ENGLISH)
        f.timeZone = tz
        return f.format(java.util.Date(millis))
    }
}

/** The 9 PM "Today in Goa" notification text. */
object DailyRecap {
    fun summary(trip: Trip, today: List<Expense>): String? {
        val real = today.filter { it.amountPaise > 0 }
        if (real.isEmpty()) return null
        val total = real.sumOf { it.amountPaise }
        val topPayer = real.groupBy { it.paidBy }.mapValues { (_, l) -> l.sumOf { it.amountPaise } }.maxByOrNull { it.value }
        val chai = real.count { Regex("chai|\\btea\\b", RegexOption.IGNORE_CASE).containsMatchIn(it.description) }
        val parts = mutableListOf(Money.format(total) + " spent")
        topPayer?.let { parts += "top payer ${trip.member(it.key).name.substringBefore(' ')}" }
        if (chai > 0) parts += "$chai chai ☕"
        parts += "${real.size} ${if (real.size == 1) "expense" else "expenses"}"
        return parts.joinToString(" · ")
    }

    /** Expenses created between local midnight and [now]. */
    fun todays(expenses: List<Expense>, now: Long, tz: TimeZone = TimeZone.getDefault()): List<Expense> {
        val start = Calendar.getInstance(tz).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return expenses.filter { it.createdAt in start..now }
    }
}

/** Reactions on an expense: emoji → count, most popular first. */
object Reactions {
    val EMOJIS = listOf("😂", "🔥", "💀", "😍", "🙏")

    fun tally(byUser: Map<String, String>): List<Pair<String, Int>> =
        byUser.values.groupingBy { it }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { EMOJIS.indexOf(it.first) })
}
