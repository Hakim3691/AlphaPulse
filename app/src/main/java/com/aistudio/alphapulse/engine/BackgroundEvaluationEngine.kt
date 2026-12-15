package dev.daemonlogic.alphapulse.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * C-77 — the evaluation cycle is owned by a process-wide engine, not by a screen.
 *
 * Why this exists
 * ---------------
 * `AlphaPulseViewModel.startAssetCycle()` was the only caller of
 * `executeAssetEvaluation`, and it runs in `viewModelScope`. The cycle therefore stopped
 * the moment the view model was cleared (app backgrounded, activity recreated), which is
 * why a session that had been open for 8h45m held only 23 price predictions: the engine
 * had run for about twenty minutes. The ledger then showed verdicts that never expired,
 * because nothing was evaluating in the background to settle them.
 *
 * This engine is the one owner of "run a cycle": the foreground service ticks it while
 * the app is alive, the view model registers the same worker, and the single-flight guard
 * means two clocks can never evaluate the same coin at the same time. A tick with no
 * registered worker reports `hasWorker = false` instead of pretending to run.
 *
 * Spec Ref: §24 Persistent Background Engine, C-77
 */
object BackgroundEvaluationEngine {

    /** What the UI can honestly say about the loop. */
    data class Heartbeat(
        val cycleCount: Long = 0,
        val lastCycleAtMs: Long = 0,
        val lastError: String? = null,
        val hasWorker: Boolean = false,
        val inFlight: Boolean = false,
        /** C-92: the last interruption longer than [EvaluationContinuity.GAP_THRESHOLD_MS]. */
        val lastGapMs: Long = 0,
        val lastGapEndedAtMs: Long = 0
    ) {
        val hasRun: Boolean get() = cycleCount > 0
    }

    private val lock = Any()
    private val _heartbeat = MutableStateFlow(Heartbeat())
    val heartbeat: StateFlow<Heartbeat> = _heartbeat.asStateFlow()

    private var inFlight = false

    @Volatile
    private var worker: (suspend () -> Unit)? = null

    /** Registers the evaluation body the service and the view model share. */
    fun register(evaluation: suspend () -> Unit) {
        worker = evaluation
        _heartbeat.value = _heartbeat.value.copy(hasWorker = true)
    }

    /** The worker's owner is gone; ticks now report that nothing is registered. */
    fun unregister() {
        worker = null
        _heartbeat.value = _heartbeat.value.copy(hasWorker = false)
    }

    /**
     * Runs one cycle, or refuses when one is already running.
     *
     * Given: a registered worker.
     * When:  two clocks tick at the same moment.
     * Then:  exactly one evaluation runs; the other returns false without doing work.
     */
    suspend fun tick(nowMs: Long = System.currentTimeMillis()): Boolean {
        val work = synchronized(lock) {
            if (inFlight) return false
            inFlight = true
            worker
        }
        if (work == null) {
            synchronized(lock) { inFlight = false }
            _heartbeat.value = _heartbeat.value.copy(inFlight = false, hasWorker = false)
            return false
        }

        val previous = _heartbeat.value
        val gapMs = if (previous.lastCycleAtMs > 0L && nowMs > previous.lastCycleAtMs) {
            nowMs - previous.lastCycleAtMs
        } else {
            0L
        }
        val interrupted = gapMs >= EvaluationContinuity.GAP_THRESHOLD_MS

        _heartbeat.value = _heartbeat.value.copy(inFlight = true, hasWorker = true)
        return try {
            work()
            _heartbeat.value = Heartbeat(
                cycleCount = _heartbeat.value.cycleCount + 1,
                lastCycleAtMs = nowMs,
                lastError = null,
                hasWorker = true,
                inFlight = false,
                lastGapMs = if (interrupted) gapMs else previous.lastGapMs,
                lastGapEndedAtMs = if (interrupted) nowMs else previous.lastGapEndedAtMs
            )
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            _heartbeat.value = _heartbeat.value.copy(
                lastError = error.message ?: error.javaClass.simpleName,
                hasWorker = true,
                inFlight = false
            )
            false
        } finally {
            synchronized(lock) { inFlight = false }
        }
    }

    /** Test seam: restores the object to its freshly-loaded state. */
    fun resetForTest() {
        synchronized(lock) { inFlight = false }
        worker = null
        _heartbeat.value = Heartbeat()
    }
}
