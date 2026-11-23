package com.tripsy.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.tripsy.app.model.Booking
import com.tripsy.app.model.PackItem
import com.tripsy.app.model.PlanItem
import com.tripsy.app.model.Poll
import com.tripsy.app.model.Signal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Group planning, all under the trip:
 *   trips/{id}/polls/{pid}      question, options[], votes{uid: index}, createdBy, closed, createdAt
 *   trips/{id}/itinerary/{iid}  day, time, title, estimatePaise, createdBy, createdAt
 *   trips/{id}/packing/{kid}    text, bringer, done, createdAt
 *   trips/{id}/bookings/{bid}   title, reference, notes, createdBy, createdAt
 *   trips/{id}/signals/{sid}    from, kind, createdAt   (convoy quick signals)
 * Writes aren't awaited, so everything works offline and syncs later.
 */
class PlanRepository(private val db: FirebaseFirestore) {

    private fun col(tripId: String, name: String) = db.collection("trips").document(tripId).collection(name)

    // ---- Polls ----

    fun observePolls(tripId: String): Flow<List<Poll>> = col(tripId, "polls").snapshots().map { s ->
        s.documents.mapNotNull { d ->
            Poll(
                id = d.id,
                question = d.getString("question") ?: return@mapNotNull null,
                options = d.strings("options"),
                votes = (d.get("votes") as? Map<*, *>).orEmpty().entries.mapNotNull { (k, v) ->
                    val uid = k as? String ?: return@mapNotNull null
                    val idx = (v as? Number)?.toInt() ?: return@mapNotNull null
                    uid to idx
                }.toMap(),
                createdBy = d.getString("createdBy").orEmpty(),
                closed = d.getBoolean("closed") ?: false,
                createdAt = d.millis("createdAt"),
            )
        }.sortedByDescending { it.createdAt }
    }

    fun createPoll(tripId: String, question: String, options: List<String>, uid: String) {
        col(tripId, "polls").document().set(
            mapOf(
                "question" to question.trim(),
                "options" to options,
                "votes" to emptyMap<String, Int>(),
                "createdBy" to uid,
                "closed" to false,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    /** Votes for [option], or clears my vote when [option] is null. */
    fun vote(tripId: String, pollId: String, uid: String, option: Int?) {
        col(tripId, "polls").document(pollId).update("votes.$uid", option ?: FieldValue.delete())
    }

    fun closePoll(tripId: String, pollId: String, closed: Boolean) {
        col(tripId, "polls").document(pollId).update("closed", closed)
    }

    fun deletePoll(tripId: String, pollId: String) {
        col(tripId, "polls").document(pollId).delete()
    }

    // ---- Itinerary ----

    fun observeItinerary(tripId: String): Flow<List<PlanItem>> = col(tripId, "itinerary").snapshots().map { s ->
        s.documents.mapNotNull { d ->
            PlanItem(
                id = d.id,
                day = d.getString("day").orEmpty(),
                time = d.getString("time").orEmpty(),
                title = d.getString("title") ?: return@mapNotNull null,
                estimatePaise = d.getLong("estimatePaise")?.takeIf { it > 0 },
                createdBy = d.getString("createdBy").orEmpty(),
                createdAt = d.millis("createdAt"),
            )
        }
    }

    fun addPlanItem(tripId: String, day: String, time: String, title: String, estimatePaise: Long?, uid: String) {
        col(tripId, "itinerary").document().set(
            mapOf(
                "day" to day.trim(),
                "time" to time.trim(),
                "title" to title.trim(),
                "estimatePaise" to estimatePaise,
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    fun deletePlanItem(tripId: String, id: String) {
        col(tripId, "itinerary").document(id).delete()
    }

    // ---- Packing ----

    fun observePacking(tripId: String): Flow<List<PackItem>> = col(tripId, "packing").snapshots().map { s ->
        s.documents.mapNotNull { d ->
            PackItem(
                id = d.id,
                text = d.getString("text") ?: return@mapNotNull null,
                bringer = d.getString("bringer"),
                done = d.getBoolean("done") ?: false,
                createdAt = d.millis("createdAt"),
            )
        }
    }

    fun addPackItem(tripId: String, text: String) {
        col(tripId, "packing").document().set(
            mapOf("text" to text.trim(), "bringer" to null, "done" to false, "createdAt" to FieldValue.serverTimestamp()),
        )
    }

    fun setBringer(tripId: String, id: String, uid: String?) {
        col(tripId, "packing").document(id).update("bringer", uid)
    }

    fun setPacked(tripId: String, id: String, done: Boolean) {
        col(tripId, "packing").document(id).update("done", done)
    }

    fun deletePackItem(tripId: String, id: String) {
        col(tripId, "packing").document(id).delete()
    }

    // ---- Booking vault ----

    fun observeBookings(tripId: String): Flow<List<Booking>> = col(tripId, "bookings").snapshots().map { s ->
        s.documents.mapNotNull { d ->
            Booking(
                id = d.id,
                title = d.getString("title") ?: return@mapNotNull null,
                reference = d.getString("reference").orEmpty(),
                notes = d.getString("notes").orEmpty(),
                createdBy = d.getString("createdBy").orEmpty(),
                createdAt = d.millis("createdAt"),
            )
        }.sortedBy { it.createdAt }
    }

    fun addBooking(tripId: String, title: String, reference: String, notes: String, uid: String) {
        col(tripId, "bookings").document().set(
            mapOf(
                "title" to title.trim(),
                "reference" to reference.trim(),
                "notes" to notes.trim(),
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    fun deleteBooking(tripId: String, id: String) {
        col(tripId, "bookings").document(id).delete()
    }

    // ---- Convoy signals ----

    /** Recent signals only: older ones are history, not news. */
    fun observeSignals(tripId: String, sinceMillis: Long): Flow<List<Signal>> =
        col(tripId, "signals").whereGreaterThan("createdAt", com.google.firebase.Timestamp(java.util.Date(sinceMillis)))
            .snapshots().map { s ->
                s.documents.mapNotNull { d ->
                    Signal(
                        id = d.id,
                        from = d.getString("from") ?: return@mapNotNull null,
                        kind = d.getString("kind") ?: return@mapNotNull null,
                        createdAt = d.millis("createdAt"),
                    )
                }.sortedByDescending { it.createdAt }
            }

    fun sendSignal(tripId: String, uid: String, kind: String) {
        col(tripId, "signals").document().set(
            mapOf("from" to uid, "kind" to kind, "createdAt" to FieldValue.serverTimestamp()),
        )
    }
}

private fun DocumentSnapshot.millis(field: String): Long =
    getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L

private fun DocumentSnapshot.strings(field: String): List<String> =
    (get(field) as? List<*>)?.filterIsInstance<String>().orEmpty()
