package com.tripsy.app.live

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which trip (if any) this phone is sharing its location with. One trip at a time. */
class LiveShareSettings(context: Context) {
    private val prefs = context.getSharedPreferences("live_share", Context.MODE_PRIVATE)
    private val _sharingTripId = MutableStateFlow(prefs.getString("trip_id", null))
    val sharingTripId: StateFlow<String?> = _sharingTripId.asStateFlow()

    internal fun set(tripId: String?) {
        prefs.edit().putString("trip_id", tripId).apply()
        _sharingTripId.value = tripId
    }
}
