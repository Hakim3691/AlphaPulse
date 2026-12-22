package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.decision.DecisionSource
import dev.daemonlogic.alphapulse.domain.decision.DecisionState
import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.quant.DepthTier
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Behaviour of the v1.1.0 adaptive engines, specified Given/When/Then.
 *
 * Covers the Market Regime Engine (3-state Gaussian HMM equivalent), the News
 * Catalyst Engine (graceful Not Downloaded), the Liquidity Execution Engine
 * (micro-pressure + execution mode), the Multiplicative Weights Update, the
 * Stage 2 meta-labeler (calibration, bounded memory, drift), the AI Decision
 * Engine gate (0.70 act threshold + high_vol_chop penalty + news veto) and the
 * compact state persistence.
 *
 * Spec Ref: v1.1.0 adaptive architecture
 */
class AdaptiveEngineBddSpec {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ------------------------------------------------------------ regime

    private fun calmReturns(size: Int) = (0 until size).map { i ->
        if (i == size - 1) 0.0 else 0.0002 * kotlin.math.sin(i * 1.7)
    }

    private fun wildReturns(size: Int) = (0 until size).map { i ->
        if (i == size - 1) -0.25 else 0.25 * kotlin.math.sin(i * 1.7)
    }

    @Test
    fun `given a quiet return series when the regime is fitted then the calm state is mean reverting`() {
        val regime = MarketRegimeEngine()

        val state = regime.fit(calmReturns(60))

        assertEquals(MarketRegimeState.MEAN_REVERTING, state)
        assertEquals(
            listOf(
                MarketRegimeState.MEAN_REVERTING,
                MarketRegimeState.TRENDING,
                MarketRegimeState.HIGH_VOL_CHOP
            ),
            regime.labelByRank
        )
        assertEquals(1, regime.refits)
        assertTrue("Regime reports Ready only after a valid fit", regime.isReady)
        assertEquals("Ready", regime.statusLabel)
        assertEquals("Not Fitted", MarketRegimeEngine().statusLabel)
    }

    @Test
    fun `given a fit is repeated when emission variances change then state labels never swap`() {
        val regime = MarketRegimeEngine()
        regime.fit(calmReturns(40))
        val calmer = regime.stateVariances
        regime.fit(wildReturns(40))
        val wilder = regime.stateVariances

        assertEquals(calmer.sorted(), calmer)
        assertEquals(wilder.sorted(), wilder)
        assertEquals(regime.labelByRank, listOf(
            MarketRegimeState.MEAN_REVERTING,
            MarketRegimeState.TRENDING,
            MarketRegimeState.HIGH_VOL_CHOP
        ))
        assertEquals(MarketRegimeState.HIGH_VOL_CHOP, regime.fit(wildReturns(40)))
    }

    @Test
    fun `given a flat price series when log returns are built then no synthetic returns appear`() {
        val regime = MarketRegimeEngine()

        assertEquals(listOf(0.0, 0.0), regime.logReturnsFrom(listOf(100.0, 100.0, 100.0)))
        assertEquals(emptyList<Double>(), regime.logReturnsFrom(listOf(0.0, 100.0)))
        val returns = regime.logReturnsFrom(listOf(100.0, 110.0, 99.0))
        assertEquals(2, returns.size)
        assertTrue(returns[0] > 0.0 && returns[1] < 0.0)
        assertEquals(0.0, regime.realizedVolatility(listOf(0.01, 0.01)), 1e-12)
    }

    // ------------------------------------------------------------- news

    @Test
    fun `given the DeBERTa checkpoint is not downloaded when news is scored then it is neutral and never vetoes`() {
        val assessment = NewsCatalystEngine.evaluate(
            listOf("Exchange hacked, liquidation cascade feared"),
            modelReady = false
        )

        assertFalse(assessment.modelReady)
        assertEquals("Not Downloaded", assessment.status)
        assertEquals(0.0, assessment.sentiment, 1e-12)
        assertEquals(0.0, assessment.severity, 1e-12)
        assertFalse(assessment.macroRiskVeto)
        assertEquals(NewsCatalystEngine.STATUS_READY, NewsCatalystEngine.statusOf(true))
        assertEquals(NewsCatalystEngine.STATUS_NOT_DOWNLOADED, NewsCatalystEngine.statusOf(false))
    }

    @Test
    fun `given the checkpoint is ready when a macro shock headline arrives then the engine vetoes and scores negative sentiment`() {
        val shock = NewsCatalystEngine.evaluate(
            listOf("FOMC emergency rate hike after exchange hack and liquidation cascade"),
            modelReady = true
        )

        assertTrue(shock.modelReady)
        assertEquals("Ready", shock.status)
        assertTrue("Severe macro risk must veto", shock.macroRiskVeto)
        assertTrue("Risk headlines must read negative", shock.sentiment < 0.0)
        assertTrue(shock.severity >= AdaptiveConfig.NEWS_MACRO_SEVERITY_THRESHOLD)
    }

    @Test
    fun `given the checkpoint is ready when only bullish or no headlines arrive then there is no veto`() {
        val bullish = NewsCatalystEngine.evaluate(
            listOf("ETF approval drives record high and institutional inflow"),
            modelReady = true
        )
        val empty = NewsCatalystEngine.evaluate(emptyList(), modelReady = true)

        assertFalse(bullish.macroRiskVeto)
        assertTrue(bullish.sentiment > 0.0)
        assertEquals(0.0, empty.sentiment, 1e-12)
        assertFalse(empty.macroRiskVeto)
        assertEquals(NewsCatalystEngine.STATUS_NO_HEADLINES, empty.status)
    }

    // -------------------------------------------------------- liquidity

    private fun levels(quantity: Double, price: Double = 100.0) =
        (1..12).map { DepthTier(price + it * 0.1, quantity) }

    @Test
    fun `given an empty or shallow book when liquidity is assessed then entry is delayed`() {
        val empty = LiquidityExecutionEngine.assess(emptyList(), emptyList())
        val shallow = LiquidityExecutionEngine.assess(
            listOf(DepthTier(100.0, 5.0), DepthTier(99.9, 4.0)),
            listOf(DepthTier(100.1, 4.0), DepthTier(100.2, 5.0))
        )

        assertEquals(ExecutionMode.DELAY_ENTRY, empty.executionMode)
        assertEquals(MicroPressure.NEUTRAL, empty.pressure)
        assertEquals(1.0, empty.sweepRisk, 1e-12)
        assertEquals(ExecutionMode.DELAY_ENTRY, shallow.executionMode)
    }

    @Test
    fun `given a one-sided deep bid book when liquidity is assessed then bid absorption recommends passive maker`() {
        val assessment = LiquidityExecutionEngine.assess(
            bids = levels(quantity = 10.0),
            asks = levels(quantity = 1.0)
        )

        assertEquals(MicroPressure.BID_ABSORPTION, assessment.pressure)
        assertTrue(assessment.pressureScore >= AdaptiveConfig.L2_IMBALANCE_THRESHOLD)
        assertEquals(ExecutionMode.PASSIVE_MAKER, assessment.executionMode)
    }

    @Test
    fun `given a balanced deep book when liquidity is assessed then no side dominates and crossing is recommended`() {
        val assessment = LiquidityExecutionEngine.assess(levels(5.0), levels(5.0))

        assertEquals(MicroPressure.NEUTRAL, assessment.pressure)
        assertEquals(0.0, assessment.pressureScore, 1e-12)
        assertEquals(ExecutionMode.CROSS_SPREAD, assessment.executionMode)
    }

    @Test
    fun `given an extreme imbalance when sweep risk crosses the limit then entry is delayed instead of chased`() {
        val assessment = LiquidityExecutionEngine.assess(
            bids = levels(quantity = 100.0),
            asks = levels(quantity = 1.0)
        )

        assertEquals(MicroPressure.BID_ABSORPTION, assessment.pressure)
        assertTrue(assessment.sweepRisk >= AdaptiveConfig.L2_SWEEP_RISK_THRESHOLD)
        assertEquals(ExecutionMode.DELAY_ENTRY, assessment.executionMode)
    }

    // -------------------------------------------------------------- MWU

    @Test
    fun `given active ensemble weights when an MWU step runs then the sum stays one and the floor holds`() {
        val state = ModelState(
            weightK = 0.45,
            weightP = 0.30,
            weightAlpha = 0.25,
            weight4 = 0.0,
            weight5 = 0.0
        )

        EnsembleWeighting.applyMultiplicativeWeightsUpdate(
            state = state,
            squaredErrors = mapOf(
                EnsembleWeighting.MOMENTUM_ID to 9.0,
                EnsembleWeighting.TRANSFORMER_ID to 0.01,
                EnsembleWeighting.ALPHA_ID to 0.01,
                EnsembleWeighting.CHRONOS_ID to 0.0,
                EnsembleWeighting.TIMESFM_ID to 0.0
            )
        )

        val total = state.weightK + state.weightP + state.weightAlpha
        assertEquals(1.0, total, 1e-9)
        assertTrue("Momentum must keep the floor", state.weightK >= AdaptiveConfig.ENSEMBLE_MIN_WEIGHT - 1e-12)
        assertTrue("Cheaper members gain share", state.weightP > 0.30)
        assertEquals("Unmounted W4 stays excluded", 0.0, state.weight4, 1e-12)
        assertEquals("Unmounted W5 stays excluded", 0.0, state.weight5, 1e-12)
        assertEquals("Adaptive MWU Active", state.mode)
    }

    @Test
    fun `given repeated large momentum errors when MWU keeps updating then the floor is never crossed`() {
        val state = ModelState(weightK = 0.9, weightP = 0.05, weightAlpha = 0.05, weight4 = 0.0, weight5 = 0.0)
        val errors = mapOf(
            EnsembleWeighting.MOMENTUM_ID to 50.0,
            EnsembleWeighting.TRANSFORMER_ID to 0.0,
            EnsembleWeighting.ALPHA_ID to 1.0
        )

        repeat(20) { EnsembleWeighting.applyMultiplicativeWeightsUpdate(state, errors) }

        assertTrue(state.weightK >= AdaptiveConfig.ENSEMBLE_MIN_WEIGHT - 1e-12)
        assertTrue(state.weightP >= AdaptiveConfig.ENSEMBLE_MIN_WEIGHT - 1e-12)
        assertTrue(state.weightAlpha >= AdaptiveConfig.ENSEMBLE_MIN_WEIGHT - 1e-12)
        assertEquals(1.0, state.weightK + state.weightP + state.weightAlpha, 1e-9)
    }

    @Test
    fun `given the ensemble labels when read then the six engines and auxiliaries use the v1_1_3 names`() {
        val labels = EnsembleWeighting.weightVector(
            ModelState(),
            listOf("chronos", "timesfm", "kronos")
        ).map { it.member.modelLabel }

        assertEquals(
            listOf(
                "Momentum Engine",
                "Context Engine",
                "Anomaly Engine",
                "Price Engine",
                "Trajectory Engine",
                "Candlestick Engine"
            ),
            labels
        )
        assertEquals("AI Decision Engine", EnsembleWeighting.AI_DECISION_ENGINE)
        assertEquals("Deterministic Fallback", EnsembleWeighting.DETERMINISTIC_FALLBACK)
        assertEquals("Market Regime Engine", EnsembleWeighting.MARKET_REGIME_ENGINE)
        assertEquals("News Catalyst Engine", EnsembleWeighting.NEWS_CATALYST_ENGINE)
        assertEquals("Liquidity Execution Engine", EnsembleWeighting.LIQUIDITY_EXECUTION_ENGINE)
    }

    // ------------------------------------------------------ meta-labeler

    private fun bullishFeatures(rawConfidence: Double = 0.80) = MetaFeatures(
        needleActionSign = 1.0,
        needleRawConf = rawConfidence,
        ensembleAlignment = 0.9,
        coneWidthPct = 0.2,
        lobPain = 0.1,
        dispersion = 0.1,
        microPressureScore = 0.5,
        newsSentiment = 0.3,
        isTrending = 1.0,
        isChop = 0.0
    )

    private fun bearishFeatures(rawConfidence: Double = 0.80) = MetaFeatures(
        needleActionSign = -1.0,
        needleRawConf = rawConfidence,
        ensembleAlignment = 0.2,
        coneWidthPct = 0.7,
        lobPain = 0.8,
        dispersion = 0.8,
        microPressureScore = -0.5,
        newsSentiment = -0.4,
        isTrending = 0.0,
        isChop = 1.0
    )

    @Test
    fun `given no settled outcomes when the meta-labeler is asked then it stays in cold start passthrough`() {
        val labeler = DecisionMetaLabeler()

        assertTrue(labeler.isColdStart)
        assertEquals(0L, labeler.sampleCount)
        assertEquals(AdaptiveConfig.META_LABELER_FEATURE_COUNT, labeler.featureWidth)
        assertEquals(AdaptiveConfig.META_LABELER_MEMORY_CAP, AdaptiveConfig.META_LABELER_MEMORY_CAP)
    }

    @Test
    fun `given repeated winning outcomes when the meta-labeler learns then the calibrated probability rises above the raw score`() {
        val labeler = DecisionMetaLabeler()
        repeat(40) { labeler.learn(bullishFeatures(rawConfidence = 0.80), success = true) }

        assertFalse(labeler.isColdStart)
        assertEquals(40L, labeler.sampleCount)
        val probability = labeler.probability(bullishFeatures(rawConfidence = 0.80))
        assertTrue("Winning context must calibrate high: $probability", probability > 0.80)
    }

    @Test
    fun `given the runtime health registry when populated then every audited model reports its source type`() {
        ModelHealthTelemetry.reset()
        ModelHealthTelemetry.report(
            ModelHealthTelemetry.W4_ID,
            SourceType.MODEL,
            "ONNX Chronos-3 Mini inference",
            "None"
        )

        val rows = ModelHealthTelemetry.snapshot().associateBy { it.id }
        assertEquals(11, rows.size)
        assertEquals(SourceType.DETERMINISTIC, rows.getValue(ModelHealthTelemetry.W1_ID).sourceType)
        assertEquals(SourceType.MODEL, rows.getValue(ModelHealthTelemetry.W4_ID).sourceType)
        assertEquals("arm64-v8a", rows.getValue(ModelHealthTelemetry.NEEDLE3_ID).abi)
        ModelHealthTelemetry.reset()
    }

    @Test
    fun `given repeated losing outcomes when the meta-labeler learns then it calibrates below the act threshold`() {
        val labeler = DecisionMetaLabeler()
        repeat(60) { labeler.learn(bearishFeatures(rawConfidence = 0.85), success = false) }

        val probability = labeler.probability(bearishFeatures(rawConfidence = 0.85))
        assertTrue("Losing context must calibrate low: $probability", probability < AdaptiveConfig.ACT_THRESHOLD)
    }

    @Test
    fun `given a capped memory window when many outcomes arrive then stored outcomes never exceed the cap`() {
        val labeler = DecisionMetaLabeler(memoryCap = 8, driftMinSamples = 32)

        repeat(40) { index ->
            labeler.learn(bullishFeatures(), success = index % 2 == 0)
        }

        assertTrue("Memory cap must hold: ${labeler.storedOutcomes}", labeler.storedOutcomes <= 8)
        assertEquals(40L, labeler.sampleCount)
    }

    @Test
    fun `given a distribution shift when the drift check runs then the model decays and records the drift event`() {
        val labeler = DecisionMetaLabeler(
            learningRate = 0.05,
            memoryCap = 64,
            driftMinSamples = 16
        )
        repeat(16) { labeler.learn(bullishFeatures(), success = true) }
        val beforeDrift = labeler.driftEvents
        repeat(16) { labeler.learn(bullishFeatures(), success = false) }

        assertTrue("A success-rate shift must be detected", labeler.driftEvents > beforeDrift)
    }

    // ------------------------------------------------- adaptive gating

    private val fallback = DecisionProposal(
        state = DecisionState.NEUTRAL,
        confidence = 0.0,
        reason = "Deterministic router: rule-based evaluation",
        source = DecisionSource.DETERMINISTIC
    )

    private fun proposal(
        state: DecisionState = DecisionState.LONG,
        confidence: Double = 0.74,
        source: DecisionSource = DecisionSource.AI_DECISION_ENGINE,
        reason: String = "AI Decision Engine: decide_long (confidence 74%)"
    ) = DecisionProposal(state, confidence, reason, source)

    private fun decide(
        proposal: DecisionProposal,
        regime: MarketRegimeState = MarketRegimeState.TRENDING,
        newsVeto: Boolean = false,
        metaLabeler: DecisionMetaLabeler = DecisionMetaLabeler(),
        features: MetaFeatures = bullishFeatures(),
        executionMode: ExecutionMode = ExecutionMode.PASSIVE_MAKER
    ) = AdaptiveDecisionEngine.evaluate(
        proposal = proposal,
        features = features,
        metaLabeler = metaLabeler,
        regime = regime,
        newsVeto = newsVeto,
        executionMode = executionMode,
        fallback = fallback
    )

    @Test
    fun `given a cold meta-labeler when the model is confident above the act threshold then the verdict passes through`() {
        val decision = decide(proposal(confidence = 0.83))

        assertEquals(DecisionState.LONG, decision.state)
        assertEquals(DecisionSource.AI_DECISION_ENGINE, decision.source)
        assertEquals(0.83, decision.confidence, 1e-12)
        assertEquals(0.83, decision.calibratedProbability, 1e-12)
        assertEquals(0.70, decision.threshold, 1e-12)
        assertFalse(decision.newsVeto)
        assertTrue(decision.reason.contains("AI Decision Engine"))
    }

    @Test
    fun `given a cold meta-labeler when confidence is below 0_70 then the deterministic fallback answers`() {
        val decision = decide(proposal(confidence = 0.68))

        assertEquals(DecisionState.NEUTRAL, decision.state)
        assertEquals(DecisionSource.DETERMINISTIC, decision.source)
        assertTrue(decision.reason.contains("Deterministic Fallback"))
    }

    @Test
    fun `given a high vol chop regime when confidence sits between 0_70 and 0_75 then the raised threshold blocks it`() {
        val trending = decide(proposal(confidence = 0.72), regime = MarketRegimeState.TRENDING)
        val chop = decide(proposal(confidence = 0.72), regime = MarketRegimeState.HIGH_VOL_CHOP)

        assertEquals(0.75, chop.threshold, 1e-12)
        assertEquals(0.70, trending.threshold, 1e-12)
        assertEquals(DecisionState.LONG, trending.state)
        assertEquals(DecisionSource.AI_DECISION_ENGINE, trending.source)
        assertEquals(DecisionState.NEUTRAL, chop.state)
        assertEquals(DecisionSource.DETERMINISTIC, chop.source)
        assertEquals("high_vol_chop", chop.regimeState)
    }

    @Test
    fun `given an active news macro veto when a directional proposal arrives then the trade is vetoed to neutral`() {
        val decision = decide(proposal(state = DecisionState.SHORT, confidence = 0.90), newsVeto = true)

        assertEquals(DecisionState.NEUTRAL, decision.state)
        assertEquals(0.0, decision.confidence, 1e-12)
        assertEquals(DecisionSource.DETERMINISTIC, decision.source)
        assertTrue(decision.newsVeto)
        assertTrue(decision.reason.contains("News Catalyst Engine macro risk veto"))
    }

    @Test
    fun `given the model answered hold when the adaptive gate runs then no directional trade is invented`() {
        val decision = decide(proposal(state = DecisionState.NEUTRAL, confidence = 0.0))

        assertEquals(DecisionState.NEUTRAL, decision.state)
        assertEquals(DecisionSource.AI_DECISION_ENGINE, decision.source)
        assertEquals(0.0, decision.confidence, 1e-12)
    }

    @Test
    fun `given the deterministic rules answered when the adaptive gate runs then the rules are never overridden`() {
        val rules = DecisionProposal(
            state = DecisionState.LONG,
            confidence = 0.0,
            reason = "Deterministic router: rule-based evaluation",
            source = DecisionSource.DETERMINISTIC
        )

        val decision = decide(rules)

        assertEquals(DecisionState.LONG, decision.state)
        assertEquals(DecisionSource.DETERMINISTIC, decision.source)
        assertEquals("Deterministic router: rule-based evaluation", decision.reason)
    }

    @Test
    fun `given a warmed meta-labeler when the calibrated probability fails the gate then a confident raw score is still blocked`() {
        val labeler = DecisionMetaLabeler()
        repeat(60) { labeler.learn(bearishFeatures(rawConfidence = 0.85), success = false) }
        val decision = decide(
            proposal = proposal(state = DecisionState.LONG, confidence = 0.95),
            metaLabeler = labeler,
            features = bearishFeatures(rawConfidence = 0.95)
        )

        assertTrue(decision.calibratedProbability < AdaptiveConfig.ACT_THRESHOLD)
        assertEquals(DecisionState.NEUTRAL, decision.state)
        assertEquals(DecisionSource.DETERMINISTIC, decision.source)
        assertEquals(ExecutionMode.PASSIVE_MAKER.label, decision.executionMode)
    }

    @Test
    fun `given execution mode when a verdict is produced then the execution recommendation travels with it`() {
        val decision = decide(proposal(), executionMode = ExecutionMode.DELAY_ENTRY)

        assertEquals("DELAY_ENTRY", decision.executionMode)
        assertEquals("trending", decision.regimeState)
    }

    // ---------------------------------------------------- state store

    @Test
    fun `given adaptive state when it is saved and reloaded then weights regime and meta parameters are restored`() {
        val file = File(tempFolder.root, AdaptiveStateStore.FILE_NAME)
        val savedState = ModelState(
            weightK = 0.31,
            weightP = 0.27,
            weightAlpha = 0.22,
            weight4 = 0.12,
            weight5 = 0.08,
            mode = "Adaptive MWU Active"
        )
        val regime = MarketRegimeEngine()
        regime.fit(wildReturns(40))
        val meta = DecisionMetaLabeler()
        repeat(20) { meta.learn(bullishFeatures(), success = it % 3 != 0) }
        val expectedProbability = meta.probability(bullishFeatures())

        AdaptiveStateStore.save(file, savedState, regime, meta)

        val restoredState = ModelState()
        val restoredRegime = MarketRegimeEngine()
        val restoredMeta = DecisionMetaLabeler()
        val applied = AdaptiveStateStore.restore(file, restoredState, restoredRegime, restoredMeta)

        assertTrue(applied)
        assertEquals(0.31, restoredState.weightK, 1e-9)
        assertEquals(0.27, restoredState.weightP, 1e-9)
        assertEquals(0.22, restoredState.weightAlpha, 1e-9)
        assertEquals(0.12, restoredState.weight4, 1e-9)
        assertEquals(0.08, restoredState.weight5, 1e-9)
        assertEquals("Adaptive MWU Active", restoredState.mode)
        regime.exportMeans().indices.forEach { index ->
            assertEquals(regime.exportMeans()[index], restoredRegime.exportMeans()[index], 1e-9)
            assertEquals(regime.exportVariances()[index], restoredRegime.exportVariances()[index], 1e-9)
        }
        assertEquals(20L, restoredMeta.sampleCount)
        assertEquals(expectedProbability, restoredMeta.probability(bullishFeatures()), 1e-9)
    }

    @Test
    fun `given no state file when restore runs then it reports nothing loaded and leaves the objects untouched`() {
        val file = File(tempFolder.root, "absent.txt")
        val state = ModelState()
        val regime = MarketRegimeEngine()
        val meta = DecisionMetaLabeler()

        assertNull(AdaptiveStateStore.load(file))
        assertFalse(AdaptiveStateStore.restore(file, state, regime, meta))
        assertEquals(0, regime.refits)
        assertNotNull(state)
    }
}
