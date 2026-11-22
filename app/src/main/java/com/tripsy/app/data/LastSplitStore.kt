package com.tripsy.app.data

import android.content.Context

/**
 * Remembers who you last split with in each trip (on this phone only), so the next expense can
 * default to "the same group as last time": usually the people you're out with right now.
 */
class LastSplitStore(context: Context) {
    private val prefs = context.getSharedPreferences("last_split", Context.MODE_PRIVATE)

    fun get(tripId: String): Set<String>? =
        prefs.getString(tripId, null)?.split(',')?.filter { it.isNotBlank() }?.toSet()?.takeIf { it.isNotEmpty() }

    fun set(tripId: String, people: Collection<String>) {
        prefs.edit().putString(tripId, people.joinToString(",")).apply()
    }
}
