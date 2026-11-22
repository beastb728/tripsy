package com.tripsy.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.tripsy.app.domain.JoinCode
import com.tripsy.app.model.Expense
import com.tripsy.app.model.Member
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.Trip
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Firestore layout:
 *   trips/{tripId}                      name, createdBy, joinCode, memberIds[], members{uid: {name, photoUrl, upiId}}
 *   trips/{tripId}/expenses/{id}        description, amountPaise, paidBy, splitAmong[], createdBy, createdAt
 *   trips/{tripId}/settlements/{id}     from, to, amountPaise, confirmed, createdAt
 *   joinCodes/{CODE}                    tripId
 */
class TripRepository(private val db: FirebaseFirestore) {

    private val trips get() = db.collection("trips")
    private fun expenses(tripId: String) = trips.document(tripId).collection("expenses")
    private fun settlements(tripId: String) = trips.document(tripId).collection("settlements")

    // ---- Reading ----

    fun observeMyTrips(uid: String): Flow<List<Trip>> =
        trips.whereArrayContains("memberIds", uid).snapshots().map { snap ->
            snap.documents.mapNotNull { it.toTrip() }.sortedByDescending { it.createdAt }
        }

    fun observeTrip(tripId: String): Flow<Trip?> =
        trips.document(tripId).snapshots().map { it.toTrip() }

    fun observeExpenses(tripId: String): Flow<List<Expense>> =
        expenses(tripId).orderBy("createdAt", Query.Direction.DESCENDING).snapshots().map { snap ->
            snap.documents.mapNotNull { it.toExpense() }
        }

    fun observeSettlements(tripId: String): Flow<List<Settlement>> =
        settlements(tripId).snapshots().map { snap ->
            snap.documents.mapNotNull { it.toSettlement() }
        }

    suspend fun getTrip(tripId: String): Trip? =
        trips.document(tripId).get().await().toTrip()

    suspend fun getExpense(tripId: String, expenseId: String): Expense? =
        expenses(tripId).document(expenseId).get().await().toExpense()

    // ---- Trips ----

    suspend fun createTrip(name: String, me: Member): String {
        // A batch creating a join code that already exists is rejected by the rules, so retry with a new one.
        repeat(5) {
            val code = JoinCode.generate()
            val tripRef = trips.document()
            val batch = db.batch()
            batch.set(
                tripRef,
                mapOf(
                    "name" to name.trim(),
                    "createdBy" to me.uid,
                    "joinCode" to code,
                    "memberIds" to listOf(me.uid),
                    "members" to mapOf(me.uid to me.toMap()),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(db.collection("joinCodes").document(code), mapOf("tripId" to tripRef.id))
            val ok = runCatching { batch.commit().await() }.isSuccess
            if (ok) return tripRef.id
        }
        error("Couldn't create the trip. Check your connection and try again.")
    }

    /** Returns the trip id that was joined. */
    suspend fun joinByCode(code: String, me: Member): String {
        val normalized = JoinCode.normalize(code) ?: error("That doesn't look like a trip code")
        val codeDoc = db.collection("joinCodes").document(normalized).get().await()
        val tripId = codeDoc.getString("tripId") ?: error("No trip found for code $normalized")
        // No read of the trip first: non-members aren't allowed to read it until they're in.
        trips.document(tripId).update(
            mapOf(
                "memberIds" to FieldValue.arrayUnion(me.uid),
                "members.${me.uid}" to me.toMap(),
            ),
        ).await()
        return tripId
    }

    /** "I'm away": you're left out of new splits by default until you switch it back. */
    fun setAway(tripId: String, uid: String, away: Boolean) {
        trips.document(tripId).update("members.$uid.away", away)
    }

    suspend fun renameTrip(tripId: String, name: String) {
        trips.document(tripId).update("name", name.trim()).await()
    }

    // ---- Expenses ----

    /**
     * Writes are not awaited: Firestore applies them to the local cache instantly and syncs when
     * there's signal, so logging works on a mountain road with no network.
     */
    fun saveExpense(
        tripId: String,
        expenseId: String?,
        description: String,
        amountPaise: Long,
        paidBy: String,
        splitAmong: List<String>,
        createdBy: String,
        needsSplit: Boolean = false,
    ) {
        require(amountPaise > 0) { "Amount must be more than zero" }
        require(splitAmong.isNotEmpty()) { "Pick at least one person to split with" }
        val data = mutableMapOf<String, Any>(
            "description" to description.trim(),
            "amountPaise" to amountPaise,
            "paidBy" to paidBy,
            "splitAmong" to splitAmong.distinct(),
            "needsSplit" to needsSplit,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (expenseId == null) {
            data["createdBy"] = createdBy
            data["createdAt"] = FieldValue.serverTimestamp()
            expenses(tripId).document().set(data)
        } else {
            expenses(tripId).document(expenseId).update(data)
        }
    }

    fun deleteExpense(tripId: String, expenseId: String) {
        expenses(tripId).document(expenseId).delete()
    }

    // ---- Settlements ----

    /** The payer says "I paid" (pending until the receiver confirms), or the receiver says "I got it" (confirmed). */
    fun recordSettlement(tripId: String, from: String, to: String, amountPaise: Long, confirmed: Boolean) {
        settlements(tripId).document().set(
            mapOf(
                "from" to from,
                "to" to to,
                "amountPaise" to amountPaise,
                "confirmed" to confirmed,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    fun confirmSettlement(tripId: String, settlementId: String) {
        settlements(tripId).document(settlementId).update("confirmed", true)
    }

    fun deleteSettlement(tripId: String, settlementId: String) {
        settlements(tripId).document(settlementId).delete()
    }
}

// ---- Mapping (manual, so a malformed document can't crash the app) ----

private fun Member.toMap() = mapOf("name" to name, "photoUrl" to photoUrl, "upiId" to upiId, "away" to away)

private fun DocumentSnapshot.millis(field: String): Long =
    getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L

private fun DocumentSnapshot.stringList(field: String): List<String> =
    (get(field) as? List<*>)?.filterIsInstance<String>().orEmpty()

private fun DocumentSnapshot.toTrip(): Trip? {
    if (!exists()) return null
    val rawMembers = get("members") as? Map<*, *> ?: emptyMap<Any, Any>()
    val members = rawMembers.entries.mapNotNull { (key, value) ->
        val uid = key as? String ?: return@mapNotNull null
        val m = value as? Map<*, *> ?: return@mapNotNull null
        uid to Member(
            uid = uid,
            name = m["name"] as? String ?: "Friend",
            photoUrl = m["photoUrl"] as? String,
            upiId = (m["upiId"] as? String)?.takeIf { it.isNotBlank() },
            away = m["away"] as? Boolean ?: false,
        )
    }.toMap()
    return Trip(
        id = id,
        name = getString("name") ?: "Trip",
        createdBy = getString("createdBy").orEmpty(),
        joinCode = getString("joinCode").orEmpty(),
        memberIds = stringList("memberIds"),
        members = members,
        createdAt = millis("createdAt"),
    )
}

private fun DocumentSnapshot.toExpense(): Expense? {
    if (!exists()) return null
    val amount = getLong("amountPaise") ?: return null
    val paidBy = getString("paidBy") ?: return null
    return Expense(
        id = id,
        description = getString("description").orEmpty(),
        amountPaise = amount,
        paidBy = paidBy,
        splitAmong = stringList("splitAmong"),
        createdBy = getString("createdBy").orEmpty(),
        createdAt = millis("createdAt"),
        needsSplit = getBoolean("needsSplit") ?: false,
    )
}

private fun DocumentSnapshot.toSettlement(): Settlement? {
    if (!exists()) return null
    return Settlement(
        id = id,
        from = getString("from") ?: return null,
        to = getString("to") ?: return null,
        amountPaise = getLong("amountPaise") ?: return null,
        confirmed = getBoolean("confirmed") ?: false,
        createdAt = millis("createdAt"),
    )
}
