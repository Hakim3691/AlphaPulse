package dev.daemonlogic.alphapulse.domain.screener

import dev.daemonlogic.alphapulse.data.model.FilterBadgeData
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-99 — a coin admitted today cannot be filtered out today.
 *
 * The screenshot showed a coin that had just appeared disappearing from the universe when
 * the next screen ran. C-37's snapshot swap was working as written (a usable run replaces
 * the cache outright), but that made a single pair-level leg able to delete a coin the
 * operator had been told would hold for at least ten days. These scenarios pin the hold.
 */
class ScreenedUniverseRetentionBddSpec {

    private val now = 1_700_000_000_000L

    @Test
    fun `given a coin admitted today when the next screen rejects it then it is carried for its ten day hold`() {
        val admittedToday = coin("BTWUSDT", firstAdmittedAt = now - DAY)
        val run = listOf(coin("ETHUSDT", firstAdmittedAt = now))

        val carried = ScreenedUniverseRetention.carried(
            previous = listOf(admittedToday, coin("OLDUSDT", firstAdmittedAt = now - 11 * DAY)),
            admitted = run,
            nowMs = now
        )

        assertEquals(listOf("BTWUSDT"), carried.map { it.symbol })
    }

    @Test
    fun `given a coin whose ten days have elapsed when the next screen rejects it then it is not carried`() {
        val carried = ScreenedUniverseRetention.carried(
            previous = listOf(coin("OLDUSDT", firstAdmittedAt = now - 10 * DAY)),
            admitted = emptyList(),
            nowMs = now
        )

        assertTrue("the hold ends exactly at ten days", carried.isEmpty())
    }

    @Test
    fun `given a coin already in the cache when it is admitted again then its first admission is preserved`() {
        val first = now - 3 * DAY

        val preserved = ScreenedUniverseRetention.admittedAt(
            previous = listOf(coin("BTWUSDT", firstAdmittedAt = first)),
            symbol = "BTWUSDT",
            nowMs = now
        )
        val fresh = ScreenedUniverseRetention.admittedAt(
            previous = emptyList(),
            symbol = "NEWUSDT",
            nowMs = now
        )

        assertEquals("a re-admission must not restart the hold", first, preserved)
        assertEquals(now, fresh)
    }

    private fun coin(symbol: String, firstAdmittedAt: Long) = ScreenedCoin(
        symbol = symbol,
        lastPrice = 3.0,
        highPrice = 0.0,
        lowPrice = 0.0,
        openPrice = 0.0,
        volume = 0.0,
        realTakerBuyRatio = 0.0,
        displacement = 0.0,
        exactOI = 0.0,
        volToOiRatio = 0.0,
        priceChangePercent = 0.0,
        calmarRatio = 0.0,
        sharpeRatio = 0.0,
        annualizedVol = 0.0,
        maxDrawdown = 0.0,
        daysPassedAll = 0,
        passedTodayAll = true,
        passed10DRule = false,
        filter1 = FilterBadgeData(true, ""),
        filter2 = FilterBadgeData(true, ""),
        filter3 = FilterBadgeData(true, ""),
        filter4 = FilterBadgeData(true, ""),
        firstAdmittedAtMillis = firstAdmittedAt
    )

    private companion object {
        const val DAY = 24L * 60L * 60L * 1000L
    }
}
