package dev.daemonlogic.alphapulse.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.daemonlogic.alphapulse.data.db.AppDatabase
import dev.daemonlogic.alphapulse.data.db.DecisionRecordEntity
import dev.daemonlogic.alphapulse.data.network.BinanceWebSocketManager
import dev.daemonlogic.alphapulse.data.network.ResilientBinanceClient
import dev.daemonlogic.alphapulse.domain.adaptive.NewsTickerEngine
import dev.daemonlogic.alphapulse.domain.decision.DecisionSource
import dev.daemonlogic.alphapulse.domain.decision.DecisionState
import dev.daemonlogic.alphapulse.domain.decision.FakeNeedle3Bridge
import dev.daemonlogic.alphapulse.domain.decision.Needle3DecisionRouter
import dev.daemonlogic.alphapulse.domain.decision.Needle3Engine
import dev.daemonlogic.alphapulse.domain.ml.TsfmInput
import dev.daemonlogic.alphapulse.domain.ml.onnx.TsfmForecast
import dev.daemonlogic.alphapulse.domain.ml.onnx.TsfmForecaster
import dev.daemonlogic.alphapulse.domain.quant.DepthSnapshot
import dev.daemonlogic.alphapulse.domain.quant.DepthTier
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The live evaluate-and-record path, specified Given/When/Then.
 *
 * `DecisionRecordDaoBddSpec` proves the table can store a verdict it is handed;
 * this spec proves the *producer*: [AlphaPulseRepository.executeAssetEvaluation]
 * — the method the 10-second loop calls — takes a market snapshot, routes it and
 * writes the verdict, all the way into real Room storage.
 *
 * Exchange data comes from [FixtureClient], a [ResilientBinanceClient] whose
 * "network" is JSON literals, and [OfflineStreamManager] which never opens a
 * socket. No checkpoint is mounted, so the router must record a
 * `DETERMINISTIC` verdict; nothing here exercises the on-device model.
 *
 * Spec Ref: §21 Prediction Audit Ledger, §29 Quantitative Decision Router,
 * §37 Room Database, §52 Testing Requirements
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AssetEvaluationDecisionRecordBddSpec {

    private lateinit var db: AppDatabase
    private lateinit var repository: AlphaPulseRepository

    private val referenceHorizon = "15m"

    /**
     * A checkpoint path the engine is told about and never opens: the scripted
     * bridge answers instead, so these cases exercise the router's attribution
     * rather than the NDK.
     */
    private val checkpointPath =
        "/data/user/0/dev/daemonlogic/alphapulse/files/models/needle3/needle3.cact"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AlphaPulseRepository(
            client = FixtureClient(),
            database = db,
            wsManager = OfflineStreamManager(),
            tsfmForecaster = NoTsfmForecaster()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    /** The one call the asset cycle makes. */
    private suspend fun evaluate(symbol: String) =
        repository.executeAssetEvaluation(symbol = symbol, modelState = ModelState())

    // ------------------------------------------------------- one row per cycle

    @Test
    fun `given a live snapshot when one evaluation runs then exactly one verdict is recorded with the expected fields`() = runBlocking {
        val result = evaluate("BTCUSDT")

        // The fixture really did supply a snapshot; otherwise NO_TRADE would prove
        // nothing about the recording path.
        assertTrue("The fixture must produce a spot price: ${result.spotPrice}", result.spotPrice > 0.0)
        assertEquals("All five horizons must be forecast", 5, result.forecastTargets.size)

        val rows = db.decisionRecordDao().getAllDecisionRecords()
        assertEquals("One evaluation must record exactly one verdict", 1, rows.size)

        val row = rows.single()
        assertEquals("BTCUSDT", row.symbol)
        assertEquals(referenceHorizon, row.referenceHorizon)
        // No checkpoint is mounted here, so the rules must be credited, not the model.
        assertEquals(DecisionSource.DETERMINISTIC.name, row.source)
        assertEquals("The rules carry no calibrated score", 0.4, row.confidence, 1e-9)
        assertEquals(
            "The stored verdict must be the one the caller was shown",
            result.decision.state.name,
            row.state
        )
        assertTrue(
            "The state must be one of the six §29 outcomes: ${row.state}",
            row.state in DecisionState.values().map { it.name }
        )
        assertEquals("The router's reason is stored verbatim", result.decision.reason, row.reason)
        assertTrue("A verdict must explain itself", row.reason.isNotBlank())
        assertEquals(DecisionSource.DETERMINISTIC, result.decision.source)
    }

    // ------------------------------------------ the flow the UI actually reads

    @Test
    fun `given a subscribed history flow when an evaluation runs then the new verdict arrives without a re-subscription`() = runBlocking {
        // The UI collects this exact flow. Subscribing once and then writing must be
        // enough: a fresh query afterwards would hide a broken Flow wiring.
        val emissions = Channel<List<DecisionRecordEntity>>(Channel.UNLIMITED)
        val collector = launch {
            repository.getDecisionHistoryFlow("BTCUSDT", limit = 5).collect { emissions.send(it) }
        }

        val initial = withTimeout(10_000) { emissions.receive() }
        assertTrue("The ledger starts empty: $initial", initial.isEmpty())

        evaluate("BTCUSDT")

        val updated = withTimeout(10_000) { emissions.receive() }
        assertEquals("The subscription must emit the new verdict on its own", 1, updated.size)
        assertEquals("BTCUSDT", updated.single().symbol)
        assertEquals(referenceHorizon, updated.single().referenceHorizon)
        collector.cancel()
    }

    // ------------------------------------------------ no cross-symbol leakage

    @Test
    fun `given two assets evaluated in one run when each history is read then neither sees the other's verdict`() = runBlocking {
        evaluate("BTCUSDT")
        evaluate("ETHUSDT")

        val btc = repository.getDecisionHistoryFlow("BTCUSDT", limit = 10).first()
        val eth = repository.getDecisionHistoryFlow("ETHUSDT", limit = 10).first()

        assertEquals(1, btc.size)
        assertEquals(1, eth.size)
        assertTrue("BTC history leaked: $btc", btc.all { it.symbol == "BTCUSDT" })
        assertTrue("ETH history leaked: $eth", eth.all { it.symbol == "ETHUSDT" })
        assertNotEquals(
            "Each asset must get its own record, not a shared one",
            btc.single().id,
            eth.single().id
        )
    }

    // -------------------------------- one row per verdict, not per cycle (C-29)

    @Test
    fun `given an asset already evaluated when the same verdict is produced again then the log keeps one row`() = runBlocking {
        evaluate("BTCUSDT")
        val first = repository.getDecisionHistoryFlow("BTCUSDT", limit = 10).first().single()

        evaluate("BTCUSDT")

        val rows = repository.getDecisionHistoryFlow("BTCUSDT", limit = 10).first()
        assertEquals(
            "A cycle that repeats the recorded verdict is not a new decision",
            1,
            rows.size
        )
        assertEquals(
            "The recorded verdict keeps the timestamp at which it was first made",
            first.issuedTimestamp,
            rows.single().issuedTimestamp
        )
        assertEquals(DecisionSource.DETERMINISTIC.name, rows.single().source)
    }

    @Test
    fun `given a recorded verdict when the router changes its answer then the new verdict is appended`() = runBlocking {
        evaluate("BTCUSDT")
        val first = repository.getDecisionHistoryFlow("BTCUSDT", limit = 10).first().single()

        // Same store and same cycle path, but a different answering router: both the
        // state and the source change, so this is a decision the log must keep.
        modelBackedRepository(tool = "decide_strong_long", confidence = 0.83)
            .executeAssetEvaluation(symbol = "BTCUSDT", modelState = ModelState())

        val rows = repository.getDecisionHistoryFlow("BTCUSDT", limit = 10).first()
        assertEquals("A changed verdict appends rather than replacing", 2, rows.size)
        assertNotEquals("The two verdicts must not collide on one id", first.id, rows.first().id)
        assertEquals("The earlier verdict is still there", first.id, rows.last().id)
        assertTrue(
            "Newest first: ${rows.map { it.issuedTimestamp }}",
            rows.first().issuedTimestamp >= rows.last().issuedTimestamp
        )
        assertEquals(DecisionSource.AI_DECISION_ENGINE.name, rows.first().source)
        assertTrue(
            "Every stored state must be a real §29 outcome",
            rows.all { it.state in DecisionState.values().map { state -> state.name } }
        )
    }

    // ------------------------------------- a checkpoint-backed producer (§29)

    @Test
    fun `given a mounted checkpoint when the model routes a snapshot then the stored row keeps the model source and score`() = runBlocking {
        val modelBacked = modelBackedRepository(
            tool = "decide_strong_long",
            confidence = 0.83,
            reasoning = "both legs point the same way"
        )

        val result = modelBacked.executeAssetEvaluation(symbol = "BTCUSDT", modelState = ModelState())

        // Read the verdict back from Room: the persisted row, not the caller's object,
        // is what an audit will see.
        val row = db.decisionRecordDao().getAllDecisionRecords().single()
        assertEquals("A model-backed route must not be downgraded", DecisionSource.AI_DECISION_ENGINE.name, row.source)
        assertEquals("The engine's own score must be stored, not zeroed", 0.83, row.confidence, 1e-12)
        assertEquals("The model's route is the stored verdict", "STRONG_LONG", row.state)
        assertEquals(referenceHorizon, row.referenceHorizon)
        assertEquals("BTCUSDT", row.symbol)
        assertTrue(
            "The model's derivation is kept: ${row.reason}",
            row.reason.contains("decide_strong_long") && row.reason.contains("both legs")
        )
        assertEquals(DecisionSource.AI_DECISION_ENGINE, result.decision.source)
        assertEquals(0.83, result.decision.confidence, 1e-12)
    }

    @Test
    fun `given a subscribed history flow when the model routes a snapshot then the UI receives the model source`() = runBlocking {
        val modelBacked = modelBackedRepository(tool = "decide_neutral", confidence = 0.74)
        val emissions = Channel<List<DecisionRecordEntity>>(Channel.UNLIMITED)
        val collector = launch {
            modelBacked.getDecisionHistoryFlow("BTCUSDT", limit = 5).collect { emissions.send(it) }
        }

        assertTrue("The ledger starts empty", withTimeout(10_000) { emissions.receive() }.isEmpty())

        modelBacked.executeAssetEvaluation(symbol = "BTCUSDT", modelState = ModelState())

        val updated = withTimeout(10_000) { emissions.receive() }
        assertEquals(1, updated.size)
        assertEquals(
            "The log must show the model as the author, not the rules",
            DecisionSource.AI_DECISION_ENGINE.name,
            updated.single().source
        )
        assertEquals(0.74, updated.single().confidence, 1e-12)
        collector.cancel()
    }

    @Test
    fun `given two assets with different provenance when each history is read then neither borrows the other's source`() = runBlocking {
        val modelBacked = modelBackedRepository(tool = "decide_short", confidence = 0.77)
        val rulesOnly = AlphaPulseRepository(
            client = FixtureClient(),
            database = db,
            wsManager = OfflineStreamManager(),
            tsfmForecaster = NoTsfmForecaster(),
            // The real router, with nothing mounted: the documented §44 fallback.
            decisionRouterProvider = { Needle3DecisionRouter(weightsPathProvider = { null }) }
        )

        modelBacked.executeAssetEvaluation(symbol = "BTCUSDT", modelState = ModelState())
        rulesOnly.executeAssetEvaluation(symbol = "ETHUSDT", modelState = ModelState())

        val btc = repository.getDecisionHistoryFlow("BTCUSDT", limit = 10).first()
        val eth = repository.getDecisionHistoryFlow("ETHUSDT", limit = 10).first()

        assertEquals(1, btc.size)
        assertEquals(1, eth.size)
        assertEquals(DecisionSource.AI_DECISION_ENGINE.name, btc.single().source)
        assertEquals(0.77, btc.single().confidence, 1e-12)
        assertEquals(DecisionSource.DETERMINISTIC.name, eth.single().source)
        assertEquals("The rules carry no calibrated score", 0.4, eth.single().confidence, 1e-9)
        assertTrue("BTC history leaked: $btc", btc.all { it.symbol == "BTCUSDT" })
        assertTrue("ETH history leaked: $eth", eth.all { it.symbol == "ETHUSDT" })
    }

    // ------------------------------------------- live ticker -> news veto path

    @Test
    fun `given a macro headline from the ticker when an evaluation runs then the news veto reaches the stored decision`() = runBlocking {
        val rss = """
            <rss><channel>
              <item><title>FOMC emergency rate hike after exchange hack and liquidation cascade</title></item>
            </channel></rss>
        """.trimIndent()
        val tickerHeadlines = NewsTickerEngine.headlinesForSymbol(
            NewsTickerEngine.parseRss(rss, "CoinDesk"),
            "BTCUSDT"
        ).map { it.title }
        assertTrue("The ticker must keep the macro headline: $tickerHeadlines", tickerHeadlines.isNotEmpty())

        val newsReady = modelBackedRepository(tool = "decide_strong_long", confidence = 0.83, newsReady = true)
        val result = newsReady.executeAssetEvaluation(
            symbol = "BTCUSDT",
            modelState = ModelState(),
            newsHeadlines = tickerHeadlines
        )

        assertTrue("The macro headline must veto the directional route", result.decision.newsVeto)
        assertEquals(DecisionState.NEUTRAL, result.decision.state)
        assertEquals(DecisionSource.DETERMINISTIC, result.decision.source)
        assertTrue(
            "The reason must name the News Catalyst Engine veto: ${result.decision.reason}",
            result.decision.reason.contains("News Catalyst Engine macro risk veto")
        )
        val row = db.decisionRecordDao().getAllDecisionRecords().single()
        assertTrue("The stored decision must record the veto", row.newsVeto)
        assertTrue("The macro headline must score negative sentiment", row.newsSentiment < 0.0)
        assertEquals(DecisionState.NEUTRAL.name, row.state)
    }

    // ---------------------------------------------------------------- fixtures

    /**
     * A repository whose real [Needle3DecisionRouter] is backed by a scripted engine.
     *
     * Only the bridge is fake: the router's tool mapping, confidence gate and
     * attribution are the production code paths.
     */
    private fun modelBackedRepository(
        tool: String,
        confidence: Double,
        reasoning: String = "both legs agree",
        newsReady: Boolean = false
    ): AlphaPulseRepository {
        val answer = "{\"function_calls\":[{\"name\":\"$tool\",\"arguments\":{}}]," +
            "\"suppressed_calls\":[],\"reasoning\":\"$reasoning\"," +
            "\"confidence\":$confidence}"
        val engine = Needle3Engine(FakeNeedle3Bridge(answer = answer))
        return AlphaPulseRepository(
            client = FixtureClient(),
            database = db,
            wsManager = OfflineStreamManager(),
            tsfmForecaster = NoTsfmForecaster(),
            decisionRouterProvider = {
                Needle3DecisionRouter(engine = engine, weightsPathProvider = { checkpointPath })
            },
            newsModelReadyProvider = { newsReady }
        )
    }

    /**
     * A client whose exchange is JSON literals.
     *
     * Each 1m candle closes 0.1% above its open, so the snapshot has a direction,
     * and the book is quoted either side of spot so depth-driven inputs are real.
     */
    private class FixtureClient(
        private val lastPrice: Double = 60_000.0,
        private val klineCount: Int = 40
    ) : ResilientBinanceClient() {

        override suspend fun getJsonObject(path: String): JSONObject {
            require(path.contains("ticker/24hr")) { "Unexpected object path: $path" }
            return JSONObject(
                """
                {"lastPrice":"$lastPrice","priceChangePercent":"0.85",
                 "highPrice":"60500.00","lowPrice":"59200.00"}
                """.trimIndent()
            )
        }

        override suspend fun getJsonArray(path: String): JSONArray {
            require(path.contains("klines")) { "Unexpected array path: $path" }
            val candles = JSONArray()
            var close = lastPrice * 0.98
            repeat(klineCount) { index ->
                val open = close
                close = open * 1.001
                val openTime = 1_700_000_000_000L + index * 60_000L
                candles.put(
                    JSONArray().apply {
                        put(openTime)
                        put(open)
                        put(close * 1.0005)
                        put(open * 0.9995)
                        put(close)
                        put(120.0)
                        put(openTime + 59_999L)
                        put(7_200_000.0)
                        put(300)
                        put(60.0)
                        put(3_600_000.0)
                        put(0.0)
                    }
                )
            }
            return candles
        }

        override suspend fun fetchDepth(symbol: String, limit: Int): DepthSnapshot = DepthSnapshot(
            bids = (0 until 10).map { DepthTier(price = lastPrice - it * 5.0, quantity = 2.0) },
            asks = (0 until 10).map { DepthTier(price = lastPrice + 5.0 + it * 5.0, quantity = 2.0) }
        )

        override suspend fun fetchAggTrades(symbol: String, limit: Int): List<Double> = emptyList()

        override suspend fun fetchLiquidityHeatmap(
            symbol: String,
            spotPrice: Double
        ): Pair<Double, Double>? = null
    }

    /** Never opens a WebSocket, so no test reaches the exchange. */
    private class OfflineStreamManager : BinanceWebSocketManager() {
        override fun startStreaming(symbol: String) = Unit
    }

    /** No model is mounted in this spec, so the ensemble stays kinematic. */
    private class NoTsfmForecaster : TsfmForecaster {
        override suspend fun syncMountedModels(modelIds: List<String>) = Unit
        override suspend fun forecast(
            modelId: String,
            tfmInput: TsfmInput,
            closes: DoubleArray,
            steps: Int
        ): TsfmForecast? = null
    }
}
