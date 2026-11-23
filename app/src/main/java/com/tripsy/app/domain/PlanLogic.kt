package com.tripsy.app.domain

import com.tripsy.app.model.PackItem
import com.tripsy.app.model.PlanItem
import com.tripsy.app.model.Poll

object Polls {
    data class Tally(val counts: List<Int>, val total: Int, val leaders: Set<Int>)

    fun tally(p: Poll): Tally {
        val counts = MutableList(p.options.size) { 0 }
        p.votes.values.forEach { i -> if (i in counts.indices) counts[i]++ }
        val max = counts.maxOrNull() ?: 0
        val leaders = if (max == 0) emptySet() else counts.indices.filter { counts[it] == max }.toSet()
        return Tally(counts, counts.sum(), leaders)
    }

    /** Trims, drops blanks and duplicates (case-insensitive), max 6 options. */
    fun cleanOptions(raw: List<String>): List<String> =
        raw.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(6)
}

object Itinerary {
    /**
     * Groups by day in the order days were first added (so "Day 1, Day 2" or real dates both stay
     * in the order the group typed them), and sorts each day by time where times look like times.
     */
    fun byDay(items: List<PlanItem>): List<Pair<String, List<PlanItem>>> {
        val dayOrder = items.sortedBy { it.createdAt }.map { it.day.trim().ifEmpty { "Anytime" } }.distinct()
        val grouped = items.groupBy { it.day.trim().ifEmpty { "Anytime" } }
        return dayOrder.map { day ->
            day to grouped.getValue(day).sortedWith(compareBy<PlanItem>({ minutesOf(it.time) ?: Int.MAX_VALUE }, { it.createdAt }))
        }
    }

    fun totalEstimate(items: List<PlanItem>): Long = items.sumOf { it.estimatePaise ?: 0L }

    /** "7:30", "07:30", "7.30 pm", "19:30", "6 am" → minutes after midnight; anything else → null. */
    fun minutesOf(time: String): Int? {
        val m = Regex("""^\s*(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)?\s*$""", RegexOption.IGNORE_CASE).find(time) ?: return null
        var h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "0" }.toInt()
        val ampm = m.groupValues[3].lowercase()
        if (ampm.isEmpty() && m.groupValues[2].isEmpty()) return null // a bare "7" is ambiguous
        if (ampm == "pm" && h < 12) h += 12
        if (ampm == "am" && h == 12) h = 0
        if (h > 23 || min > 59) return null
        return h * 60 + min
    }
}

object Packing {
    data class Progress(val done: Int, val total: Int, val unassigned: Int)

    fun progress(items: List<PackItem>) =
        Progress(items.count { it.done }, items.size, items.count { it.bringer == null && !it.done })

    /** Not packed yet first, then unassigned before assigned, then oldest first. */
    fun sorted(items: List<PackItem>) = items.sortedWith(compareBy({ it.done }, { it.bringer != null }, { it.createdAt }))
}

object Signals {
    /** kind → label. Kept short: they're tapped one-handed on a bike stop. */
    val KINDS = linkedMapOf(
        "fuel" to "⛽ Fuel stop",
        "food" to "🍛 Food break",
        "wait" to "✋ Wait for me",
        "slow" to "⚠️ Slow down",
        "reached" to "✅ Reached",
    )

    fun label(kind: String) = KINDS[kind] ?: "📣 $kind"
}
