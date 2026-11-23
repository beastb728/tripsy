package com.tripsy.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.tripsy.app.model.Comment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Reactions and comments on expenses:
 *   trips/{id}/reactions/{expenseId}_{uid}   expenseId, from, emoji   (one per person per expense)
 *   trips/{id}/comments/{cid}                expenseId, from, text, createdAt
 * Kept outside the expense docs so reacting never touches the money (and works on locked trips).
 */
class SocialRepository(private val db: FirebaseFirestore) {
    private fun col(tripId: String, name: String) = db.collection("trips").document(tripId).collection(name)

    /** expenseId → (uid → emoji). */
    fun observeReactions(tripId: String): Flow<Map<String, Map<String, String>>> =
        col(tripId, "reactions").snapshots().map { s ->
            s.documents.mapNotNull { d ->
                val expenseId = d.getString("expenseId") ?: return@mapNotNull null
                val from = d.getString("from") ?: return@mapNotNull null
                val emoji = d.getString("emoji") ?: return@mapNotNull null
                Triple(expenseId, from, emoji)
            }.groupBy({ it.first }, { it.second to it.third }).mapValues { (_, v) -> v.toMap() }
        }

    /** Sets my reaction, or removes it when [emoji] is null (tapping the same one again). */
    fun react(tripId: String, expenseId: String, uid: String, emoji: String?) {
        val doc = col(tripId, "reactions").document("${expenseId}_$uid")
        if (emoji == null) doc.delete()
        else doc.set(mapOf("expenseId" to expenseId, "from" to uid, "emoji" to emoji))
    }

    /** expenseId → comments, oldest first. */
    fun observeComments(tripId: String): Flow<Map<String, List<Comment>>> =
        col(tripId, "comments").snapshots().map { s ->
            s.documents.mapNotNull { d ->
                Comment(
                    id = d.id,
                    expenseId = d.getString("expenseId") ?: return@mapNotNull null,
                    from = d.getString("from") ?: return@mapNotNull null,
                    text = d.getString("text") ?: return@mapNotNull null,
                    createdAt = d.millis("createdAt"),
                )
            }.sortedBy { it.createdAt }.groupBy { it.expenseId }
        }

    fun comment(tripId: String, expenseId: String, uid: String, text: String) {
        col(tripId, "comments").document().set(
            mapOf("expenseId" to expenseId, "from" to uid, "text" to text.trim().take(300), "createdAt" to FieldValue.serverTimestamp()),
        )
    }

    fun deleteComment(tripId: String, commentId: String) {
        col(tripId, "comments").document(commentId).delete()
    }
}

private fun DocumentSnapshot.millis(field: String): Long =
    getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
