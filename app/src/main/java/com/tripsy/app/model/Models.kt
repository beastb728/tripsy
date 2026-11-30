package com.tripsy.app.model

/** A person in a trip. Copied into the trip doc so the whole group can see names, photos and UPI IDs. */
data class Member(
    val uid: String,
    val name: String,
    val photoUrl: String? = null,
    val upiId: String? = null,
    /** Flipped by the member themselves ("I'm away"): left out of new splits by default. */
    val away: Boolean = false,
)

data class Trip(
    val id: String,
    val name: String,
    val createdBy: String,
    val joinCode: String,
    val memberIds: List<String>,
    val members: Map<String, Member>,
    val createdAt: Long,
    /** Locked by the trip creator once everyone agrees: no more expense changes, settle-up still works. */
    val locked: Boolean = false,
    /** Per-person budget anyone in the trip can set; null = no budget. */
    val budgetPaise: Long? = null,
    /** "Regroup here" pin anyone can drop on the map. */
    val meetPoint: MeetPoint? = null,
) {
    /** Members in join order, with a fallback for anyone whose profile entry is missing. */
    val orderedMembers: List<Member>
        get() = memberIds.map { members[it] ?: Member(it, "Friend") }

    fun member(uid: String): Member = members[uid] ?: Member(uid, "Friend")

    /** Everyone who hasn't marked themselves away: the default people to split with. */
    val presentIds: List<String>
        get() = memberIds.filterNot { members[it]?.away == true }.ifEmpty { memberIds }
}

/** All money is stored as whole paise (₹1 = 100) so splits never hit floating-point errors. */
data class Expense(
    val id: String,
    val description: String,
    val amountPaise: Long,
    val paidBy: String,
    val splitAmong: List<String>,
    val createdBy: String,
    val createdAt: Long,
    /** Saved with "Split later": kept out of balances until someone picks who it was for. */
    val needsSplit: Boolean = false,
    /** People who tapped "Yes, that's mine" on their share. */
    val confirmedBy: List<String> = emptyList(),
    /** How [amountPaise] is divided between [splitAmong]. */
    val splitMode: SplitMode = SplitMode.EQUAL,
    /**
     * uid → weight for [SplitMode.SHARES] ("Amit had 2 plates" = 2), or uid → paise for
     * [SplitMode.EXACT]. Empty for an equal split. Use Ledger.sharesOf to get what each person owes.
     */
    val customShares: Map<String, Long> = emptyMap(),
)

enum class SplitMode(val key: String) {
    /** Same amount for everyone in the split. */
    EQUAL("equal"),
    /** Proportional to a whole-number weight per person (2 shares pays twice as much as 1). */
    SHARES("shares"),
    /** Each person's amount typed in; must add up to the total. */
    EXACT("exact");

    companion object {
        fun from(key: String?): SplitMode = entries.firstOrNull { it.key == key } ?: EQUAL
    }
}

/** A line in the trip's history: edits, deletions, people joining or leaving a split, locking. */
data class Activity(
    val id: String,
    val actor: String,
    /** Reads after the actor's name: "left the split for Sharma Dhaba (₹300)". */
    val text: String,
    val createdAt: Long,
)

/** A repayment between two people. Only counts toward balances once the receiver confirms it. */
data class Settlement(
    val id: String,
    val from: String,
    val to: String,
    val amountPaise: Long,
    val confirmed: Boolean,
    val createdAt: Long,
)

data class UserProfile(
    val uid: String,
    val name: String,
    val photoUrl: String?,
    val upiId: String?,
) {
    fun asMember() = Member(uid, name, photoUrl, upiId)
}

data class MeetPoint(val lat: Double, val lng: Double, val setBy: String)

/** One person's live location, shared only while they have "Share my location" on. */
data class MemberLocation(
    val uid: String,
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float?,
    val battery: Int?,
    val updatedAt: Long,
    val sharing: Boolean,
    val sos: Boolean,
    val sosAt: Long,
)

// ---- Planning ----

/** "Where for dinner?" Each member has at most one vote; they can change it until it's closed. */
data class Poll(
    val id: String,
    val question: String,
    val options: List<String>,
    /** uid → index into [options]. */
    val votes: Map<String, Int>,
    val createdBy: String,
    val closed: Boolean,
    val createdAt: Long,
)

/** One stop on the itinerary. [day] is free text ("Day 1", "Sat 23 Nov") so it fits any trip. */
data class PlanItem(
    val id: String,
    val day: String,
    val time: String,
    val title: String,
    val estimatePaise: Long?,
    val createdBy: String,
    val createdAt: Long,
)

/** Shared packing / to-do list: "Speaker", brought by Amit. */
data class PackItem(
    val id: String,
    val text: String,
    val bringer: String?,
    val done: Boolean,
    val createdAt: Long,
)

/** Booking vault: train PNRs, hotel confirmation numbers, tickets (text only). */
data class Booking(
    val id: String,
    val title: String,
    val reference: String,
    val notes: String,
    val createdBy: String,
    val createdAt: Long,
)

/** Convoy quick signal: "⛽ Fuel stop", "✋ Wait for me"… */
data class Signal(val id: String, val from: String, val kind: String, val createdAt: Long)

/** A comment on an expense ("₹900 on Maggi??"). */
data class Comment(val id: String, val expenseId: String, val from: String, val text: String, val createdAt: Long)
