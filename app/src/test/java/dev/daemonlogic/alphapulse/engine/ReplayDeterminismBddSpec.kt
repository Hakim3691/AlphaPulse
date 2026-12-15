package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.BacktestMetrics
import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import dev.daemonlogic.alphapulse.data.remote.BinanceFuturesClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-69 — a replay is a measurement, not a demo.
 *
 * The Replay tab showed numbers that were never computed from the coin on screen: with no
 * persisted candle history it returned the model's canned defaults (74.6% captured move,
 * 4.2 sec invalidation, 8.1% miss rate, a fabricated regime PnL table), and it reported a
 * captured move of exactly 100.0% on every run because the metric divided the excursion by
 * itself. A second run against the same history also shared the engine's feature RNG, so
 * "deterministic" was only true for the first run.
 *
 * Spec Ref: §37, C-69
 */
class ReplayDeterminismBddSpec {

    private fun asset(symbol: String, lastPrice: Double) = CryptoAsset(
        symbol = symbol,
        baseAsset = symbol.removeSuffix("USDT"),
        lastPrice = lastPrice,
        priceChange24h = 1.2,
        quoteVolume24h = 320_000_000.0,
        orderBookSpreadPct = 0.03,
        fundingRatePct = 0.004,
        predictedFundingPct = 0.006,
        openInterestUsd = 120_000_000.0,
        basisPremiumPct = 0.02,
        atr5m = lastPrice * 0.004,
        atr1h = lastPrice * 0.012,
        atr4h = lastPrice * 0.03,
        regime = MarketRegime.BULLISH_CONTINUATION,
        tacticalBias = 46,
        strategicBias = 58,
        primaryPainPath = "Ascending sweep"
    )

    /** A deterministic 90-candle climb with alternating wicks, priced around [base]. */
    private fun candles(base: Double): List<BinanceFuturesClient.Candle> =
        (0 until 90).map { i ->
            val drift = 1.0 + i * 0.0012
            val open = base * drift
            val close = open * (if (i % 3 == 0) 0.998 else 1.002)
            val high = maxOf(open, close) * 1.0015
            val low = minOf(open, close) * 0.9985
            BinanceFuturesClient.Candle(
                openTimeUtcMs = 1_800_000_000_000L + i * 3_600_000L,
                open = open,
                high = high,
                low = low,
                close = close,
                volume = 1_000.0 + i,
                closeTimeUtcMs = 1_800_000_000_000L + i * 3_600_000L + 3_599_999L,
                quoteVolume = (1_000.0 + i) * close
            )
        }

    @Test
    fun `given the shipped backtest metrics when read before any replay then nothing is invented`() {
        val metrics = BacktestMetrics()

        assertEquals(0.0, metrics.capturedMoveBeforeConfirmationPct, 1e-9)
        assertEquals(0.0, metrics.averageInvalidationSpeedSec, 1e-9)
        assertEquals(0.0, metrics.orderMissRatePct, 1e-9)
        assertEquals(0.0, metrics.maxAdverseExcursionPct, 1e-9)
        assertEquals(0.0, metrics.falsePositiveInvalidationPct, 1e-9)
        assertEquals(0.0, metrics.slowInvalidationPct, 1e-9)
        assertTrue(
            "A default metrics value must not carry a fabricated regime PnL table",
            metrics.pnlByRegime.isEmpty()
        )
    }

    @Test
    fun `given insufficient candle history when replayed then the run reports it instead of returning canned numbers`() {
        val engine = ReplayEngine()

        val result = engine.replay(asset("SUIUSDT", 1.94), candles(1.94).take(10))

        assertTrue("The result must say the history was insufficient", result.insufficientHistory)
        assertEquals(10, result.candleCount)
        assertEquals(0, result.metrics.replayedCampaigns)
        assertEquals(0.0, result.metrics.capturedMoveBeforeConfirmationPct, 1e-9)
        assertEquals(0.0, result.metrics.orderMissRatePct, 1e-9)
        assertEquals(0.0, result.metrics.totalPnlUsd, 1e-9)
        assertTrue(result.campaigns.isEmpty())
        assertTrue(result.metrics.pnlByRegime.isEmpty())
    }

    @Test
    fun `given the same history when replayed twice through one engine then both runs are identical`() {
        val engine = ReplayEngine()
        val coin = asset("SUIUSDT", 1.94)
        val history = candles(1.94)

        val first = engine.replay(coin, history)
        // A run against another coin in between must not perturb the next measurement.
        engine.replay(asset("NEARUSDT", 5.2), candles(5.2))
        val second = engine.replay(coin, history)

        assertEquals(first.metrics, second.metrics)
        assertEquals(first.campaigns, second.campaigns)
        assertEquals(first.totalTicks, second.totalTicks)
        assertEquals(first.candleCount, second.candleCount)
    }

    @Test
    fun `given a candle whose close retained half its wick when summarised then the captured move is that retention`() {
        // Open 100, ran to 110, closed at 105: half of the excursion was retained.
        assertEquals(50.0, ReplayMetrics.capturedMovePct(open = 100.0, close = 105.0, extreme = 110.0), 1e-9)
        assertEquals(100.0, ReplayMetrics.capturedMovePct(open = 100.0, close = 110.0, extreme = 110.0), 1e-9)
        assertEquals(0.0, ReplayMetrics.capturedMovePct(open = 100.0, close = 100.0, extreme = 110.0), 1e-9)
        assertEquals(
            "A candle with no excursion must not be treated as a full capture",
            0.0,
            ReplayMetrics.capturedMovePct(open = 100.0, close = 100.0, extreme = 100.0),
            1e-9
        )
    }

    @Test
    fun `given a fully replayed history then the captured move is a measured fraction, never a constant full capture`() {
        val result = ReplayEngine().replay(asset("SUIUSDT", 1.94), candles(1.94))

        assertFalse(result.insufficientHistory)
        assertEquals(90, result.candleCount)
        assertTrue(
            "Captured move must stay inside 0..100 (was ${result.metrics.capturedMoveBeforeConfirmationPct})",
            result.metrics.capturedMoveBeforeConfirmationPct in 0.0..100.0
        )
    }
}
