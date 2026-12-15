package dev.daemonlogic.alphapulse.ui.components

import dev.daemonlogic.alphapulse.data.model.LevelMap
import dev.daemonlogic.alphapulse.data.model.LevelZone
import dev.daemonlogic.alphapulse.data.model.ZoneType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-86 — the level map has a price axis, and a tap resolves to a shelf.
 *
 * The chart drew coloured bands with no price labels, and the "INTERACTIVE" heading had no
 * gesture behind it. This pins the scale and the hit-testing as pure functions so the
 * canvas cannot drift from them.
 *
 * Spec Ref: §8 Structure, §39 UI, C-79, C-86
 */
class LevelMapAxisBddSpec {

    private fun zone(id: String, low: Double, high: Double, type: ZoneType = ZoneType.LTF_PIVOT) =
        LevelZone(
            id = id,
            zoneType = type,
            priceLow = low,
            priceHigh = high,
            timeframe = "1h",
            confidence = 60,
            touches = 1,
            freshnessScore = 50
        )

    private val map = LevelMap(
        asset = "BTWUSDT",
        zones = listOf(zone("high", 108.0, 110.0), zone("low", 100.0, 102.0)),
        dominantPivot = 105.0,
        damageScore = 10,
        confidenceSummary = 60,
        timestamp = 0L
    )

    @Test
    fun `given a level map when its scale is derived then the last price is inside it`() {
        val min = LevelMapAxis.minPrice(map, lastPrice = 105.0)
        val max = LevelMapAxis.maxPrice(map, lastPrice = 105.0)

        assertTrue(min < 100.0)
        assertTrue(max > 110.0)
        assertTrue(LevelMapAxis.priceAt(0.5f, min, max) in min..max)
    }

    @Test
    fun `given a scale when its ticks are read then they run from the top price to the bottom`() {
        val ticks = LevelMapAxis.ticks(minPrice = 90.0, maxPrice = 110.0, count = 3)

        assertEquals(3, ticks.size)
        assertEquals(110.0, ticks.first().price, 1e-9)
        assertEquals(90.0, ticks.last().price, 1e-9)
        assertEquals(0f, ticks.first().fromTopFraction, 1e-6f)
        assertEquals(1f, ticks.last().fromTopFraction, 1e-6f)
        assertTrue(ticks.zipWithNext().all { (a, b) -> b.price < a.price })
    }

    @Test
    fun `given a tap inside a shelf when the axis resolves it then that shelf is selected`() {
        val min = LevelMapAxis.minPrice(map, lastPrice = 105.0)
        val max = LevelMapAxis.maxPrice(map, lastPrice = 105.0)
        val highMidFraction = 1f - ((109.0 - min) / (max - min)).toFloat()

        val hit = LevelMapAxis.nearestZone(map.zones, highMidFraction, min, max)

        assertNotNull(hit)
        assertEquals("high", hit!!.id)
    }

    @Test
    fun `given a tap between shelves when the axis resolves it then the nearest shelf is named`() {
        val min = LevelMapAxis.minPrice(map, lastPrice = 105.0)
        val max = LevelMapAxis.maxPrice(map, lastPrice = 105.0)
        val betweenFraction = 1f - ((105.0 - min) / (max - min)).toFloat()

        val hit = LevelMapAxis.nearestZone(map.zones, betweenFraction, min, max)

        assertNotNull("a tap must always resolve to the nearest shelf", hit)
    }

    @Test
    fun `given no zones when a tap is resolved then nothing is selected`() {
        assertNull(LevelMapAxis.nearestZone(emptyList(), 0.5f, 90.0, 110.0))
    }
}
