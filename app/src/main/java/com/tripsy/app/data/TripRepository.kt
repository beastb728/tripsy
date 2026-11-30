package com.tripsy.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.tripsy.app.domain.ExpenseDiff
import com.tripsy.app.domain.JoinCode
import com.tripsy.app.domain.Money
import com.tripsy.app.model.Activity
import com.tripsy.app.model.Expense
import com.tripsy.app.model.Member
import com.tripsy.app.model.MeetPoint
import com.tripsy.app.model.MemberLocation
import com.tripsy.app.model.Settlement
import com.tripsy.app.model.SplitMode
import com.tripsy.app.model.Trip
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Firestore layout:
 *   trips/{tripId}                      name, createdBy, joinCode, locked, budgetPaise, memberIds[], members{uid: {name, photoUrl, upiId, away}}
 *   trips/{tripId}/expenses/{id}        description, amountPaise, paidBy, splitAmong[], splitMode, shares{uid: weight or paise}, needsSplit, confirmedBy[], createdBy, createdAt
 *   trips/{tripId}/settlements/{id}     from, to, amountPaise, confirmed, createdAt
 *   trips/{tripId}/activity/{id}        actor, text, createdAt  (append-only history)
 *   trips/{tripId}/locations/{uid}      lat, lng, accuracy, battery, sharing, sos, sosAt, updatedAt (own doc only)
 *   joinCodes/{CODE}                    tripId
 */
class TripRepository(private val db: FirebaseFirestore) {

    private val trips get() = db.collection("trips")
    private fun expenses(tripId: String) = trips.document(tripId).collection("expenses")
    private fun settlements(tripId: String) = trips.document(tripId).collection("settlements")
    private fun activity(tripId: String) = trips.document(tripId).collection("activity")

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

    /** One-off reads for background work (the nightly recap). */
    suspend fun getMyTrips(uid: String): List<Trip> =
        trips.whereArrayContains("memberIds", uid).get().await().documents.mapNotNull { it.toTrip() }

    suspend fun getExpenses(tripId: String): List<Expense> =
        expenses(tripId).get().await().documents.mapNotNull { it.toExpense() }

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
        splitMode: SplitMode = SplitMode.EQUAL,
        customShares: Map<String, Long> = emptyMap(),
    ) {
        require(amountPaise > 0) { "Amount must be more than zero" }
        require(splitAmong.isNotEmpty()) { "Pick at least one person to split with" }
        val shares = if (splitMode == SplitMode.EQUAL) emptyMap() else customShares.filterKeys { it in splitAmong }
        if (splitMode == SplitMode.EXACT) {
            require(shares.values.sum() == amountPaise) { "The amounts need to add up to ${Money.format(amountPaise)}" }
        }
        val data = mutableMapOf<String, Any>(
            "description" to description.trim(),
            "amountPaise" to amountPaise,
            "paidBy" to paidBy,
            "splitAmong" to splitAmong.distinct(),
            "splitMode" to splitMode.key,
            "shares" to shares,
            "needsSplit" to needsSplit,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (expenseId == null) {
            data["createdBy"] = createdBy
            data["createdAt"] = FieldValue.serverTimestamp()
            data["confirmedBy"] = emptyList<String>()
            expenses(tripId).document().set(data)
        } else {
            // An edit changes what people agreed to, so everyone checks their share again.
            data["confirmedBy"] = listOf(createdBy)
            expenses(tripId).document(expenseId).update(data)
        }
    }

    /** [actor] is who deleted it; the deletion stays visible in the trip history. */
    fun deleteExpense(tripId: String, expense: Expense, actor: String) {
        expenses(tripId).document(expense.id).delete()
        logActivity(tripId, actor, "deleted ${ExpenseDiff.label(expense)}")
    }

    // ---- Share check-ins ----

    /** "Yes, that's mine." */
    fun confirmShare(tripId: String, expenseId: String, uid: String) {
        expenses(tripId).document(expenseId).update("confirmedBy", FieldValue.arrayUnion(uid))
    }

    /** "I was there too": add yourself to someone else's split. */
    fun joinSplit(tripId: String, expense: Expense, uid: String) {
        require(expense.splitMode != SplitMode.EXACT) { EXACT_SELF_CHANGE }
        val update = mutableMapOf<String, Any>(
            "splitAmong" to FieldValue.arrayUnion(uid),
            "confirmedBy" to FieldValue.arrayUnion(uid),
        )
        if (expense.splitMode == SplitMode.SHARES) update["shares.$uid"] = 1L
        expenses(tripId).document(expense.id).update(update)
        logActivity(tripId, uid, "joined the split for ${ExpenseDiff.label(expense)}")
    }

    /** "Not me": take yourself out of a split. Not allowed if you'd be the last one in it. */
    fun leaveSplit(tripId: String, expense: Expense, uid: String) {
        require(expense.splitAmong.any { it != uid }) { "You're the only one in this split. Delete it instead." }
        require(expense.splitMode != SplitMode.EXACT) { EXACT_SELF_CHANGE }
        val update = mutableMapOf<String, Any>(
            "splitAmong" to FieldValue.arrayRemove(uid),
            "confirmedBy" to FieldValue.arrayRemove(uid),
        )
        if (expense.splitMode == SplitMode.SHARES) update["shares.$uid"] = FieldValue.delete()
        expenses(tripId).document(expense.id).update(update)
        logActivity(tripId, uid, "left the split for ${ExpenseDiff.label(expense)}")
    }

    // ---- History ----

    fun logActivity(tripId: String, actor: String, text: String) {
        activity(tripId).document().set(
            mapOf("actor" to actor, "text" to text, "createdAt" to FieldValue.serverTimestamp()),
        ).addOnFailureListener { android.util.Log.w("Tripsy", "Couldn't write trip history", it) }
    }

    fun observeActivity(tripId: String): Flow<List<Activity>> =
        activity(tripId).snapshots().map { snap ->
            snap.documents.mapNotNull { d ->
                Activity(
                    id = d.id,
                    actor = d.getString("actor") ?: return@mapNotNull null,
                    text = d.getString("text") ?: return@mapNotNull null,
                    createdAt = d.millis("createdAt"),
                )
            }
        }

    // ---- Budget ----

    /** Per-person budget for the trip; null removes it. Logged so everyone sees who changed it. */
    fun setBudget(tripId: String, budgetPaise: Long?, actor: String) {
        trips.document(tripId).update("budgetPaise", budgetPaise)
        logActivity(
            tripId, actor,
            if (budgetPaise == null) "removed the trip budget" else "set the budget to ${Money.format(budgetPaise)} per person",
        )
    }

    // ---- Live map ----

    private fun locations(tripId: String) = trips.document(tripId).collection("locations")

    fun observeLocations(tripId: String): Flow<List<MemberLocation>> =
        locations(tripId).snapshots().map { snap ->
            snap.documents.mapNotNull { d ->
                MemberLocation(
                    uid = d.id,
                    lat = d.getDouble("lat") ?: return@mapNotNull null,
                    lng = d.getDouble("lng") ?: return@mapNotNull null,
                    accuracyMeters = d.getDouble("accuracy")?.toFloat(),
                    battery = d.getLong("battery")?.toInt(),
                    updatedAt = d.millis("updatedAt"),
                    sharing = d.getBoolean("sharing") ?: false,
                    sos = d.getBoolean("sos") ?: false,
                    sosAt = d.millis("sosAt"),
                )
            }
        }

    fun updateMyLocation(tripId: String, uid: String, lat: Double, lng: Double, accuracy: Float?, battery: Int?) {
        locations(tripId).document(uid).set(
            mapOf(
                "lat" to lat,
                "lng" to lng,
                "accuracy" to accuracy?.toDouble(),
                "battery" to battery,
                "sharing" to true,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            SetOptions.merge(),
        )
    }

    /** Stops showing you as live. Your last spot stays (greyed out) so friends know where you were. */
    fun stopSharing(tripId: String, uid: String) {
        locations(tripId).document(uid).set(mapOf("sharing" to false), SetOptions.merge())
    }

    fun setSos(tripId: String, uid: String, on: Boolean) {
        locations(tripId).document(uid).set(
            mapOf("sos" to on, "sosAt" to FieldValue.serverTimestamp()),
            SetOptions.merge(),
        )
        logActivity(tripId, uid, if (on) "pressed SOS 🆘" else "is OK now ✅")
    }

    fun setMeetPoint(tripId: String, lat: Double, lng: Double, actor: String) {
        trips.document(tripId).update("meetPoint", mapOf("lat" to lat, "lng" to lng, "setBy" to actor))
        logActivity(tripId, actor, "dropped a regroup pin 📍")
    }

    fun clearMeetPoint(tripId: String, actor: String) {
        trips.document(tripId).update("meetPoint", null)
        logActivity(tripId, actor, "removed the regroup pin")
    }

    // ---- Lock ----

    /** Trip creator only (enforced by the security rules). */
    fun setLocked(tripId: String, locked: Boolean, actor: String) {
        trips.document(tripId).update("locked", locked)
        logActivity(tripId, actor, if (locked) "locked the trip 🔒 Expenses are final." else "unlocked the trip 🔓")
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
        locked = getBoolean("locked") ?: false,
        budgetPaise = getLong("budgetPaise")?.takeIf { it > 0 },
        meetPoint = (get("meetPoint") as? Map<*, *>)?.let { m ->
            val lat = (m["lat"] as? Number)?.toDouble()
            val lng = (m["lng"] as? Number)?.toDouble()
            if (lat == null || lng == null) null else MeetPoint(lat, lng, m["setBy"] as? String ?: "")
        },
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
        confirmedBy = stringList("confirmedBy"),
        splitMode = SplitMode.from(getString("splitMode")),
        customShares = (get("shares") as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) ->
            val id = k as? String ?: return@mapNotNull null
            val n = (v as? Number)?.toLong() ?: return@mapNotNull null
            id to n
        }.toMap(),
    )
}

/** Adding or removing yourself would break amounts that have to add up, so it goes through Edit. */
private const val EXACT_SELF_CHANGE = "This one is split by exact amounts. Tap Edit to change who pays what."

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
