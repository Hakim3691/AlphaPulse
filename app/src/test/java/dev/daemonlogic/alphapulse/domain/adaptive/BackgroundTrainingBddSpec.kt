package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.data.model.WorkManagerScheduler
import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Calendar

/**
 * v1.1.3 midnight background training with zero-downtime hot-swap.
 */
class BackgroundTrainingBddSpec {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun features() = MetaFeatures(
        needleActionSign = 1.0,
        needleRawConf = 0.8,
        ensembleAlignment = 0.9,
        coneWidthPct = 0.2,
        lobPain = 0.1,
        dispersion = 0.1,
        microPressureScore = 0.4,
        newsSentiment = 0.2,
        isTrending = 1.0,
        isChop = 0.0
    )

    @Test
    fun `given a running training status when the badge is built then it reads Training at 00 00 BG`() {
        val status = BackgroundTrainingStatus(TrainingPhase.RUNNING)

        assertEquals("Training (00:00 BG)...", status.label())
    }

    @Test
    fun `given an updated status when the badge is built then it reads Models Updated with the local time`() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val status = BackgroundTrainingStatus(TrainingPhase.UPDATED, cal.timeInMillis)

        assertEquals("Models Updated 00:05", status.label())
    }

    @Test
    fun `given an afternoon timestamp when the midnight delay is computed then it targets the next local midnight`() {
        val noon = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val delay = WorkManagerScheduler.millisUntilNextMidnight(noon)

        assertEquals(12L * 60L * 60L * 1000L, delay)
    }

    @Test
    fun `given a registered live state when nightly training runs then the shadow weights are swapped and the state is saved`() {
        AdaptiveRuntime.resetForTest()
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm", "kronos"))
        val regime = MarketRegimeEngine()
        val meta = DecisionMetaLabeler()
        repeat(20) { meta.learn(features(), success = it % 2 == 0) }
        val stateFile = File(tempFolder.root, AdaptiveStateStore.FILE_NAME)
        AdaptiveRuntime.registerLive(
            modelState = state,
            regime = regime,
            metaLabeler = meta,
            stateFile = stateFile,
            logReturns = (0..59).map { if (it == 59) 0.0 else 0.0002 * kotlin.math.sin(it * 1.7) },
            squaredErrors = mapOf(
                EnsembleWeighting.MOMENTUM_ID to 9.0,
                EnsembleWeighting.TRANSFORMER_ID to 0.01,
                EnsembleWeighting.ALPHA_ID to 0.01,
                EnsembleWeighting.CHRONOS_ID to 0.01,
                EnsembleWeighting.TIMESFM_ID to 0.01,
                EnsembleWeighting.KRONOS_ID to 0.01
            )
        )

        val swapped = AdaptiveRuntime.runNightlyTraining(1_700_000_000_000L)

        assertTrue(swapped)
        assertEquals(TrainingPhase.UPDATED, AdaptiveRuntime.status.value.phase)
        assertEquals("Nightly Trained", state.mode)
        assertTrue("The state file must be checkpointed", stateFile.isFile)
        val weights = listOf(state.weightK, state.weightP, state.weightAlpha, state.weight4, state.weight5, state.weight6)
        assertEquals(1.0, weights.sum(), 1e-6)
        assertTrue("W1 must keep the MWU floor", state.weightK >= AdaptiveConfig.ENSEMBLE_MIN_WEIGHT - 1e-9)
        AdaptiveRuntime.resetForTest()
    }

    @Test
    fun `given invalid shadow weights when the hot-swap is validated then it is rejected and live state stays untouched`() {
        val candidate = ShadowCandidate(
            weights = doubleArrayOf(0.5, 0.5, 0.5, 0.0, 0.0, 0.0),
            regimeMeans = doubleArrayOf(0.0, 0.0, 0.0),
            regimeVariances = doubleArrayOf(1e-4, 1e-3, 1e-2),
            meta = DecisionMetaLabeler().exportSnapshot(),
            trainedMembers = 3
        )
        val state = ModelState()
        val regime = MarketRegimeEngine()
        val meta = DecisionMetaLabeler()

        assertFalse(ModelHotSwapManager.validate(candidate))
        assertFalse(ModelHotSwapManager.swap(candidate, state, regime, meta, null))
        assertEquals("Baseline Init", state.mode)
        assertEquals(1.0, state.weightK + state.weightP + state.weightAlpha, 1e-9)
    }

    @Test
    fun `given no registered live state when nightly training is requested then it fails closed without touching anything`() {
        AdaptiveRuntime.resetForTest()

        assertFalse(AdaptiveRuntime.runNightlyTraining())
        assertEquals(TrainingPhase.FAILED, AdaptiveRuntime.status.value.phase)
    }
}
