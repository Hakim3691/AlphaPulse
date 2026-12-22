package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.LiquidationContext
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused BddSpec for the LIVE EVIDENCE OI reason codes, per-coin backfill status,
 * and honest availability of TAKER BUY / FUNDING / LOB / Δ Vol / TRAP.
 */
class OiReasonCodesAndPerCoinStatusBddSpec {

    private val now = 1_800_000_000_000L
    private val windowMs = LiveEvidence.OI_WINDOW_MS

    private fun asset(
        symbol: String = "SOLUSDT",
        oi: Double = 1_000_000.0,
        funding: Double = 0.0001,
        fundingFetched: Boolean = false,
        taker: Double = 0.0,
        takerFetched: Boolean = false,
        tacticalBias: Int = 10
    ) = CryptoAsset(
        symbol = symbol, baseAsset = symbol.removeSuffix("USDT"), lastPrice = 100.0,
        priceChange24h = 1.0, quoteVolume24h = 1_000_000_000.0, orderBookSpreadPct = 0.02,
        takerBuyRatio = taker, takerBuyFetched = takerFetched,
        fundingRatePct = funding, fundingFetched = fundingFetched,
        predictedFundingPct = funding, openInterestUsd = oi,
        basisPremiumPct = 0.0, atr5m = 0.1, atr1h = 0.2, atr4h = 0.4,
        regime = MarketRegime.BALANCE, tacticalBias = tacticalBias, strategicBias = 10,
        primaryPainPath = "", liquidationContext = LiquidationContext.EMPTY
    )

    // ---------- OI reason codes ----------

    @Test
    fun `given no samples when oiUnavailableReason then missing samples`() {
        assertEquals("Missing samples for the selected coin",
            LiveEvidence.oiUnavailableReason(emptyList(), now))
    }

    @Test
    fun `given stale newest sample when oiUnavailableReason then latest sample stale`() {
        val samples = listOf(OiSample(now - LiveEvidence.OI_WINDOW_MS, 1_000_000.0))
        // newest is older than 5 min
        assertEquals("Latest sample stale",
            LiveEvidence.oiUnavailableReason(samples, now))
    }

    @Test
    fun `given samples spanning less than half the window when oiUnavailableReason then genuine warmup`() {
        val samples = listOf(
            OiSample(now - 5 * 60_000L, 1_000_000.0),
            OiSample(now, 1_010_000.0)
        )
        assertEquals("Genuine warmup / insufficient history",
            LiveEvidence.oiUnavailableReason(samples, now))
    }

    @Test
    fun `given daily fallback span with no one hour baseline when oiUnavailableReason then daily fallback only`() {
        // span >= half window (>= 2 samples over >= 30 min) but baseline not within tolerance
        val samples = listOf(
            OiSample(now - 40 * 60_000L, 1_000_000.0),
            OiSample(now - 20 * 60_000L, 1_020_000.0),
            OiSample(now, 1_040_000.0)
        )
        // baseline tolerance check: windowStart = now-60min; nearest sample is 40min ago -> 20min off -> not within 5min
        assertEquals("Daily fallback only (cannot satisfy the ±5 min 1-hour baseline)",
            LiveEvidence.oiUnavailableReason(samples, now))
    }

    @Test
    fun `given implausible delta when oiUnavailableReason then delta outside plausibility`() {
        val samples = listOf(
            OiSample(now - windowMs, 1.0),
            OiSample(now, 1_000_000.0)
        )
        assertEquals("Delta outside plausibility bounds (>25% cap)",
            LiveEvidence.oiUnavailableReason(samples, now))
    }

    @Test
    fun `given each reason code when oiDelta1hPct then null`() {
        val cases = listOf(
            emptyList<OiSample>(),
            listOf(OiSample(now - windowMs, 1_000_000.0)), // stale newest
            listOf(OiSample(now - 5 * 60_000L, 1_000_000.0), OiSample(now, 1_010_000.0)), // warmup
            listOf(OiSample(now - windowMs, 1.0), OiSample(now, 1_000_000.0)) // implausible
        )
        cases.forEach { assertNull(LiveEvidence.oiDelta1hPct(it, now)) }
    }

    // ---------- per-coin backfill status ----------

    @Test
    fun `given blank symbol when fetchAndRecordHistoricalOi then global status is blank`() {
        val provider = LiveMarketDataProvider()
        kotlinx.coroutines.runBlocking { provider.fetchAndRecordHistoricalOi("") }
        assertEquals("UNAVAILABLE:blank symbol", provider.lastOiBackfillStatusGlobal)
    }

    @Test
    fun `given per coin status map when two symbols set then each isolated`() {
        val provider = LiveMarketDataProvider()
        provider.lastOiBackfillStatus["SOLUSDT"] = "OK:3 samples"
        provider.lastOiBackfillStatus["BTCUSDT"] = "FAILED:IOException"
        assertEquals("OK:3 samples", provider.lastOiBackfillStatus("SOLUSDT"))
        assertEquals("FAILED:IOException", provider.lastOiBackfillStatus("BTCUSDT"))
        assertEquals("OK:3 samples", provider.oiBackfillStatusFor("SOLUSDT"))
        assertEquals("FAILED:IOException", provider.backfillStatusFor("BTCUSDT"))
    }

    @Test
    fun `given a symbol with no status when queried then falls back to global`() {
        val provider = LiveMarketDataProvider()
        assertEquals("PENDING", provider.lastOiBackfillStatus("NEVERSETUSDT"))
    }

    @Test
    fun `given helper lastOiBackfillStatus symbol overload when called then matches map`() {
        val provider = LiveMarketDataProvider()
        provider.lastOiBackfillStatus["XRPUSDT"] = "OK:5 samples"
        assertEquals("OK:5 samples", provider.lastOiBackfillStatus("XRPUSDT"))
    }

    @Test
    fun `given cooldown when fetch called twice quickly then second is deduped`() {
        val provider = LiveMarketDataProvider()
        // first call attempts network (may fail in unit env) but sets a status
        kotlinx.coroutines.runBlocking { provider.fetchAndRecordHistoricalOi("ADAUSDT") }
        val first = provider.lastOiBackfillStatus("ADAUSDT")
        // immediate second call within cooldown should not change status
        kotlinx.coroutines.runBlocking { provider.fetchAndRecordHistoricalOi("ADAUSDT") }
        assertEquals(first, provider.lastOiBackfillStatus("ADAUSDT"))
    }

    @Test
    fun `given force true when fetch called then cooldown bypassed without crash`() {
        val provider = LiveMarketDataProvider()
        kotlinx.coroutines.runBlocking { provider.fetchAndRecordHistoricalOi("ADAUSDT", force = true) }
        // status is set (some value), no crash
        assertTrue(provider.lastOiBackfillStatus("ADAUSDT").isNotBlank())
    }

    // ---------- taker buy 0.50 honesty ----------

    @Test
    fun `given takerBuyRatio 0_50 when assembled then available with value 0_50`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now, takerBuyRatio = 0.50)
        assertTrue(frame.isAvailable(LiveEvidence.FIELD_TAKER))
        assertEquals(0.50, frame.takerBuyRatio, 1e-9)
    }

    @Test
    fun `given no taker data when assembled then taker unavailable and neutral 0_50`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now)
        assertFalse(frame.isAvailable(LiveEvidence.FIELD_TAKER))
        assertEquals(0.5, frame.takerBuyRatio, 0.0)
    }

    @Test
    fun `given asset takerBuyFetched true but ratio default when assembled then taker available`() {
        val a = asset(takerFetched = true)
        val frame = LiveEvidence.assemble(a, emptyList(), now)
        assertTrue(frame.isAvailable(LiveEvidence.FIELD_TAKER))
    }

    // ---------- funding 0.0 honesty ----------

    @Test
    fun `given fundingFetched true with rate 0_0 when assembled then funding available`() {
        val a = asset(funding = 0.0, fundingFetched = true)
        val frame = LiveEvidence.assemble(a, emptyList(), now)
        assertTrue(frame.isAvailable(LiveEvidence.FIELD_FUNDING))
        assertEquals(0.0, frame.fundingRateChangePct, 1e-9)
    }

    @Test
    fun `given funding not fetched and rate 0_0 when assembled then funding unavailable`() {
        val a = asset(funding = 0.0, fundingFetched = false)
        val frame = LiveEvidence.assemble(a, emptyList(), now)
        assertFalse(frame.isAvailable(LiveEvidence.FIELD_FUNDING))
    }

    // ---------- LOB and delta vol ----------

    @Test
    fun `given any frame when lob spread field checked then available`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now)
        assertTrue(frame.isAvailable(LiveEvidence.FIELD_ORDER_BOOK_SPREAD))
    }

    @Test
    fun `given no rolling volume delta when assembled then delta vol unavailable`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now)
        assertFalse(frame.isAvailable(LiveEvidence.FIELD_ROLLING_VOLUME_DELTA))
    }

    @Test
    fun `given rollingVolumeDeltaPct provided when assembled then delta vol available`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now, rollingVolumeDeltaPct = 1.23)
        assertTrue(frame.isAvailable(LiveEvidence.FIELD_ROLLING_VOLUME_DELTA))
        assertEquals(1.23, frame.rollingVolumeDeltaPct, 1e-9)
    }

    // ---------- TRAP metadata ----------

    @Test
    fun `given tacticalBias below 20 when assembled then trap source is RULE_FALLBACK and not measured`() {
        val a = asset(tacticalBias = 10)
        val frame = LiveEvidence.assemble(a, emptyList(), now)
        assertEquals("RULE_FALLBACK", frame.trapProbabilitySource)
        assertEquals("RULE_FALLBACK", frame.trapSource)
        assertFalse(frame.trapMeasured)
        assertFalse(frame.isTrapMeasured)
        assertFalse(frame.trapProbabilityMeasured)
    }

    @Test
    fun `given tacticalBias above 20 when assembled then trap source is MEASURED`() {
        val a = asset(tacticalBias = 50)
        val frame = LiveEvidence.assemble(a, emptyList(), now)
        assertEquals("MEASURED", frame.trapProbabilitySource)
        assertEquals("MEASURED", frame.trapSource)
        assertTrue(frame.trapMeasured)
    }

    // ---------- per-coin status exposed in frame ----------

    @Test
    fun `given oiBackfillStatus passed when assembled then frame carries it`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now, lastOiBackfillStatus = "OK:3 samples")
        assertEquals("OK:3 samples", frame.lastOiBackfillStatus)
        assertEquals("OK:3 samples", frame.oiBackfillStatus)
    }
}
