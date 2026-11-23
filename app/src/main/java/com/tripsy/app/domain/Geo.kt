package com.tripsy.app.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLng(val lat: Double, val lng: Double)

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0

    /** Straight-line distance in metres (haversine). Plenty accurate for "how far is Rahul". */
    fun distanceMeters(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** "80 m", "950 m", "1.2 km", "34 km". */
    fun formatDistance(meters: Double): String = when {
        meters < 1000 -> "${(meters / 10).roundToInt() * 10} m"
        meters < 10_000 -> "${"%.1f".format(java.util.Locale.US, meters / 1000)} km"
        else -> "${(meters / 1000).roundToInt()} km"
    }

    /** "just now", "4 min ago", "2 h ago", "3 days ago". */
    fun lastSeen(updatedAt: Long, now: Long): String {
        val min = ((now - updatedAt) / 60_000).coerceAtLeast(0)
        return when {
            min < 1 -> "just now"
            min < 60 -> "$min min ago"
            min < 48 * 60 -> "${min / 60} h ago"
            else -> "${min / (24 * 60)} days ago"
        }
    }

    /** A location older than this is shown greyed out ("last seen …"). */
    const val STALE_MS = 15 * 60_000L

    /** Middle of the group (simple average; fine at trip scale). */
    fun centre(points: Collection<LatLng>): LatLng? {
        if (points.isEmpty()) return null
        return LatLng(points.sumOf { it.lat } / points.size, points.sumOf { it.lng } / points.size)
    }

    /**
     * People who fell behind (bikers, hikers), with how far they are from the group.
     * The "group" is the biggest bunch of people within [thresholdMeters] of one another; anyone
     * further than that from every member of it is a stray. Unlike an average position, one
     * straggler can't drag the group towards themselves.
     */
    fun strays(positions: Map<String, LatLng>, thresholdMeters: Double = 2_000.0): Map<String, Double> {
        if (positions.size < 2) return emptyMap()
        if (positions.size == 2) {
            // Two people: no "group" to fall behind, so if they're far apart, both hear about it.
            val (a, b) = positions.entries.toList()
            val d = distanceMeters(a.value, b.value)
            return if (d > thresholdMeters) mapOf(a.key to d, b.key to d) else emptyMap()
        }
        val ids = positions.keys.sorted()
        fun near(a: String, b: String) = distanceMeters(positions.getValue(a), positions.getValue(b)) <= thresholdMeters
        val anchor = ids.maxWith(compareBy<String> { a -> ids.count { b -> near(a, b) } }.thenByDescending { it })
        val group = ids.filter { near(anchor, it) }.toSet()
        return ids.filter { it !in group }.associateWith { stray ->
            group.minOf { distanceMeters(positions.getValue(stray), positions.getValue(it)) }
        }
    }
}
