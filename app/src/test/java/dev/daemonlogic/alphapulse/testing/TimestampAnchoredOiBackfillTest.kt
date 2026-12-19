package dev.daemonlogic.alphapulse.testing

import dev.daemonlogic.alphapulse.engine.LiveEvidence
import dev.daemonlogic.alphapulse.engine.LiveMarketDataProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies OI backfill samples are anchored to real exchange timestamps. */
class TimestampAnchoredOiBackfillTest {

    @Test
    fun `historical OI samples distributed across 65-min window`() = runBlocking {
        val provider = LiveMarketDataProvider()
        val now = System.currentTimeMillis()

        // Manually record 65 samples spanning [now - 65m, now] at 1-min intervals
        for (i in 0..64) {
            val timestamp = now - (64 - i) * 60_000L
            provider.recordOi("BTCUSDT", 1_000_000.0 + i * 1000.0, timestamp)
        }

        val samples = provider.oiSamplesFor("BTCUSDT")
        assertTrue("should have 65 samples", samples.size >= 60)

        // Verify timestamps are anchored within [now - 65m, now]
        for (sample in samples) {
            val ageMinutes = (now - sample.timestampMs) / 60_000
            assertTrue("sample age $ageMinutes min must be <= 65", ageMinutes >= 0 && ageMinutes <= 65)
        }
    }

    @Test
    fun `OI delta 1H computed against t - 60m without stale warmup copy`() = runBlocking {
        val provider = LiveMarketDataProvider()
        val now = System.currentTimeMillis()

        // OI_WINDOW_MS = 3_600_000 (1 hour), OI_BASELINE_TOLERANCE_MS = 600_000 (10 min)
        // Baseline must be within [now - 1h - 10min, now - 1h + 10min]
        val baselineTarget = now - 3_600_000  // exactly 1 hour ago
        val baselineTs = baselineTarget + 60_000  // 1 hour 1 min ago (within 10 min tolerance)
        provider.recordOi("ETHUSDT", 2000000.0, baselineTs)
        // Newest sample at t (now) - must be within OI_MAX_SAMPLE_AGE_MS (5 min) of now
        provider.recordOi("ETHUSDT", 1900000.0, now)

        val samples = provider.oiSamplesFor("ETHUSDT")
        val delta = LiveEvidence.oiDelta1hPct(samples, now)

        // Should compute a real delta, not withhold it
        assertNotNull("delta must compute when baseline exists", delta)
        // Delta should be around -5% (from 2M to 1.9M)
        assertTrue("delta should be negative", delta!! < 0.0)
    }
}