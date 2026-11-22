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
