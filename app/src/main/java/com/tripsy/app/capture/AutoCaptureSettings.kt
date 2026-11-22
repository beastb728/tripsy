package com.tripsy.app.capture

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The one trip that payment notifications get offered to. Stored on the phone only. */
data class ActiveTrip(val id: String, val name: String)

class AutoCaptureSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("auto_capture", Context.MODE_PRIVATE)

    private val _activeTrip = MutableStateFlow(read())
    val activeTrip: StateFlow<ActiveTrip?> = _activeTrip.asStateFlow()

    fun enable(tripId: String, tripName: String) {
        prefs.edit().putString("trip_id", tripId).putString("trip_name", tripName).apply()
        _activeTrip.value = ActiveTrip(tripId, tripName)
    }

    fun disable() {
        prefs.edit().remove("trip_id").remove("trip_name").apply()
        _activeTrip.value = null
    }

    /** Keeps the stored name in sync if the trip gets renamed. */
    fun refreshName(tripId: String, name: String) {
        if (_activeTrip.value?.id == tripId && _activeTrip.value?.name != name) enable(tripId, name)
    }

    fun hasNotificationAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /**
     * The same payment shows up more than once: the UPI app and the bank SMS both announce it, and
     * messaging apps re-post older notifications whenever a new SMS arrives.
     * [sourceKey] identifies one specific notification (app + its original post time), so a re-post
     * of something already offered is always ignored. Different sources reporting the same amount
     * within 5 minutes are treated as the same payment.
     */
    @Synchronized
    fun isDuplicate(amountPaise: Long, sourceKey: String, now: Long = System.currentTimeMillis()): Boolean {
        val recent = prefs.getString("recent", "").orEmpty().lines()
            .mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size != 3) null else Triple(parts[0], parts[1].toLongOrNull() ?: 0, parts[2].toLongOrNull() ?: 0)
            }
            .filter { now - it.third < 6 * 60 * 60_000 } // remember for 6 hours

        val duplicate = recent.any { (key, amount, at) ->
            key == sourceKey || (amount == amountPaise && now - at < 5 * 60_000)
        }
        val updated = (recent + Triple(sourceKey, amountPaise, now)).takeLast(50)
        prefs.edit().putString("recent", updated.joinToString("\n") { "${it.first}|${it.second}|${it.third}" }).apply()
        return duplicate
    }

    private fun read(): ActiveTrip? {
        val id = prefs.getString("trip_id", null) ?: return null
        return ActiveTrip(id, prefs.getString("trip_name", null) ?: "your trip")
    }
}
