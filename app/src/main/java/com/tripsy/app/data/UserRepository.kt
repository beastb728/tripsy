package com.tripsy.app.data

import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.tripsy.app.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class UserRepository(private val db: FirebaseFirestore) {

    private fun doc(uid: String) = db.collection("users").document(uid)

    suspend fun ensureProfile(user: FirebaseUser) {
        doc(user.uid).set(
            mapOf(
                "name" to (user.displayName ?: "Traveller"),
                "photoUrl" to user.photoUrl?.toString(),
            ),
            SetOptions.merge(),
        ).await()
    }

    fun observe(uid: String): Flow<UserProfile> = doc(uid).snapshots().map { snap ->
        UserProfile(
            uid = uid,
            name = snap.getString("name") ?: "Traveller",
            photoUrl = snap.getString("photoUrl"),
            upiId = snap.getString("upiId")?.takeIf { it.isNotBlank() },
        )
    }

    /** Saves the UPI ID on the profile and copies it into every trip, so friends can pay you there. */
    suspend fun setUpiId(uid: String, upiId: String?, tripIds: List<String>) {
        val batch = db.batch()
        batch.set(doc(uid), mapOf("upiId" to upiId), SetOptions.merge())
        tripIds.forEach { tripId ->
            batch.update(db.collection("trips").document(tripId), "members.$uid.upiId", upiId)
        }
        batch.commit().await()
    }
}
