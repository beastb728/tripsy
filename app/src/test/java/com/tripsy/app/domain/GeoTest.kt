package com.tripsy.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    // Baga Beach and Calangute in Goa are about 2 km apart.
    private val baga = LatLng(15.5553, 73.7517)
    private val calangute = LatLng(15.5439, 73.7553)
    private val panaji = LatLng(15.4909, 73.8278)

    @Test
    fun `distances are sensible`() {
        val d = Geo.distanceMeters(baga, calangute)
        assertTrue("$d", d in 1_200.0..1_400.0)
        assertEquals(0.0, Geo.distanceMeters(baga, baga), 0.001)
        val far = Geo.distanceMeters(baga, panaji)
        assertTrue("$far", far in 10_000.0..12_000.0)
    }

    @Test
    fun `formatting`() {
        assertEquals("80 m", Geo.formatDistance(78.0))
        assertEquals("950 m", Geo.formatDistance(951.0))
        assertEquals("1.2 km", Geo.formatDistance(1_234.0))
        assertEquals("34 km", Geo.formatDistance(34_400.0))
        val now = 10 * 24 * 3_600_000L
        assertEquals("just now", Geo.lastSeen(now - 20_000, now))
        assertEquals("4 min ago", Geo.lastSeen(now - 4 * 60_000, now))
        assertEquals("2 h ago", Geo.lastSeen(now - 130 * 60_000, now))
        assertEquals("3 days ago", Geo.lastSeen(now - 3 * 24 * 3_600_000L, now))
    }

    @Test
    fun `finds whoever fell behind`() {
        val group = mapOf(
            "rahul" to baga,
            "amit" to LatLng(15.5556, 73.7520),
            "priya" to LatLng(15.5550, 73.7514),
            "neha" to panaji, // took the wrong turn
        )
        assertEquals(setOf("neha"), Geo.strays(group).keys)
        assertTrue(Geo.strays(group - "neha").isEmpty())
        // Two people far apart: both flagged with the gap.
        assertEquals(setOf("rahul", "neha"), Geo.strays(mapOf("rahul" to baga, "neha" to panaji)).keys)
        assertTrue(Geo.strays(mapOf("rahul" to baga)).isEmpty())
    }
}
