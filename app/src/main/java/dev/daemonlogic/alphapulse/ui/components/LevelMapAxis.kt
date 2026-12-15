package dev.daemonlogic.alphapulse.ui.components

import dev.daemonlogic.alphapulse.data.model.LevelMap
import dev.daemonlogic.alphapulse.data.model.LevelZone
import kotlin.math.abs

/**
 * C-86 / C-87 — the level map's price scale and its hit-testing.
 *
 * The canvas drew coloured bands with no price labels and its heading promised interaction
 * that did not exist. Both behaviours live here as pure functions so the drawing, the axis
 * and the tap cannot disagree.
 *
 * Spec Ref: §8 Structure, §39 UI, C-79, C-86, C-87
 */
data class PriceTick(
    /** The price this tick prints. */
    val price: Double,
    /** 0 at the top of the canvas, 1 at the bottom. */
    val fromTopFraction: Float
)

object LevelMapAxis {

    fun minPrice(map: LevelMap, lastPrice: Double): Double {
        val low = map.zones.minOfOrNull { it.priceLow } ?: (lastPrice * 0.94)
        return low * 0.99
    }

    fun maxPrice(map: LevelMap, lastPrice: Double): Double {
        val high = map.zones.maxOfOrNull { it.priceHigh } ?: (lastPrice * 1.06)
        return high * 1.01
    }

    /** Equal-price ticks from the top of the canvas to the bottom. */
    fun ticks(minPrice: Double, maxPrice: Double, count: Int = 3): List<PriceTick> {
        val steps = count.coerceAtLeast(2)
        val span = maxOf(0.01, maxPrice - minPrice)
        return (0 until steps).map { index ->
            val fraction = index.toFloat() / (steps - 1).toFloat()
            PriceTick(
                price = maxPrice - fraction * span,
                fromTopFraction = fraction
            )
        }
    }

    /** The price under a vertical fraction of the canvas. */
    fun priceAt(fraction: Float, minPrice: Double, maxPrice: Double): Double {
        val clamped = fraction.coerceIn(0f, 1f)
        return maxPrice - clamped * maxOf(0.01, maxPrice - minPrice)
    }

    /** The shelf a tap lands in, or the nearest one. Null only when there are no zones. */
    fun nearestZone(
        zones: List<LevelZone>,
        tapFraction: Float,
        minPrice: Double,
        maxPrice: Double
    ): LevelZone? {
        if (zones.isEmpty()) return null
        val price = priceAt(tapFraction, minPrice, maxPrice)
        return zones.firstOrNull { price in it.priceLow..it.priceHigh }
            ?: zones.minByOrNull { abs(it.center - price) }
    }

    /** Distance from the last price to a shelf centre, in percent. */
    fun distancePct(price: Double, lastPrice: Double): Double =
        if (lastPrice == 0.0) 0.0 else (price - lastPrice) / lastPrice * 100.0
}
