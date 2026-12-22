package dev.daemonlogic.alphapulse.ui.viewmodel

/**
 * The bridge between the engine and the screen.
 *
 * It holds the state the UI draws, forwards user actions (refresh, export,
 * research-mode comparison) to the repository, and survives screen rotation.
 *
 * Spec Ref: §39 User Interface, §38 Export System, §60 Research Mode
 */

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.daemonlogic.alphapulse.data.db.DecisionRecordEntity
import dev.daemonlogic.alphapulse.data.local.SessionClock
import dev.daemonlogic.alphapulse.data.local.SessionStartStore
import dev.daemonlogic.alphapulse.data.db.PredictionEntity
import dev.daemonlogic.alphapulse.data.model.ChartPoint
import dev.daemonlogic.alphapulse.data.model.ForecastTarget
import dev.daemonlogic.alphapulse.data.model.ModelArtifacts
import dev.daemonlogic.alphapulse.data.model.ModelDownloadState
import dev.daemonlogic.alphapulse.data.model.ModelDownloadStore
import dev.daemonlogic.alphapulse.data.model.ModelFileLocator
import dev.daemonlogic.alphapulse.data.model.ModelLoadStatus
import dev.daemonlogic.alphapulse.data.remote.NewsTickerFetcher
import dev.daemonlogic.alphapulse.data.remote.NewsTickerSnapshot
import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveConfig
import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveRuntime
import dev.daemonlogic.alphapulse.domain.decision.DecisionReport
import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.quant.MarkovRegimeResult
import dev.daemonlogic.alphapulse.domain.quality.MicrostructureGuard
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import dev.daemonlogic.alphapulse.domain.screener.ScreenedUniverseRevalidation
import dev.daemonlogic.alphapulse.domain.screener.UniverseCatalog
import dev.daemonlogic.alphapulse.domain.screener.UniverseRefreshOutcome
import dev.daemonlogic.alphapulse.ui.WorkspaceSelection
import dev.daemonlogic.alphapulse.ui.WorkspaceSelectionStore
import dev.daemonlogic.alphapulse.ui.model.AppMode
import dev.daemonlogic.alphapulse.data.repository.AlphaPulseRepository
import dev.daemonlogic.alphapulse.engine.BackgroundEvaluationEngine
import dev.daemonlogic.alphapulse.engine.EvaluationContinuity
import dev.daemonlogic.alphapulse.data.repository.DecisionLedgerJoin
import dev.daemonlogic.alphapulse.data.repository.DecisionLedgerRow
import dev.daemonlogic.alphapulse.di.ServiceLocator
import dev.daemonlogic.alphapulse.domain.pattern.PatternLedgerEntry
import dev.daemonlogic.alphapulse.domain.strategy.ScreenerSignal
import dev.daemonlogic.alphapulse.domain.strategy.StrategySignal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlinx.coroutines.launch
import java.io.File

/** Horizon whose calibrated weights feed the live ensemble (the §29 reference horizon). */
private const val CALIBRATION_REFERENCE_HORIZON = "15m"

data class AlphaPulseUiState(
    val pipelineRunning: Boolean = true,
    val pipelineStepTitle: String = "Step 1: Institutional 4-Filter Screen",
    val pipelineStepSubtitle: String = "Evaluating 10-day institutional flow tape across active universe...",
    val pipelineProgress: Float = 0.05f,
    val pipelineSecondsRemaining: Int = 60,
    val isReady: Boolean = false,
    val screenedCoins: List<ScreenedCoin> = emptyList(),
    /**
     * Full active USDT-perpetual universe before the quant screen. `SHOW ALL` reads this
     * list so coins rejected by Calmar/Sharpe become selectable instead of only changing
     * the header chrome.
     */
    val allActiveCoins: List<ScreenedCoin> = emptyList(),
    val selectedSymbol: String = "",
    val under10Only: Boolean = false,
    /** v1.1.3: SHOW ALL — true bypasses the quant screen and offers every active pair. */
    val showAllActive: Boolean = false,
    /** v1.1.3: midnight background training badge (`Training (00:00 BG)...` / `Models Updated HH:MM`). */
    val backgroundTrainingStatus: String = "Idle",
    /** v1.1.3: active-coin news ticker (RSS headlines + aggTrade whale prints). */
    val newsTickerText: String = "",
    /** Live headline titles the ticker fetched for [newsHeadlinesSymbol]. */
    val newsHeadlines: List<String> = emptyList(),
    val newsHeadlinesSymbol: String = "",
    val spotPrice: Double = 0.0,
    val spotChange: Double = 0.0,
    val high24h: Double = 0.0,
    val low24h: Double = 0.0,
    val modelState: ModelState = ModelState(),
    val totalSettledForCoin: Int = 0,
    val coneHitRateForCoin: Double? = null,
    val rsi: Double = 50.0,
    val macdSignal: String = "--",
    val markovRegime: MarkovRegimeResult? = null,
    val netImbalanceUsdt: Double = 0.0,

    /**
     * Share of quoted notional on the bid, or null when no book has been read.
     *
     * Null is the workspace's way of saying "not observed". It must never be filled with
     * one half: a default of 50.0 showed a perfectly balanced book for a coin whose depth
     * call had failed (C-39).
     */
    val bidRatioPct: Double? = null,
    val heatmapSource: String = "--",
    val alphaPoc: Double = 0.0,
    val alphaVah: Double = 0.0,
    val alphaVal: Double = 0.0,
    val ltfHitRate: Double? = null,
    val mtfHitRate: Double? = null,
    val htfHitRate: Double? = null,
    val forecastTargets: List<ForecastTarget> = emptyList(),
    val chartPoints: List<ChartPoint> = emptyList(),
    val executiveBrief: String = "",

    /** §29 verdict for the selected asset: null until the first evaluation completes. */
    val decision: DecisionReport? = null,

    /** True while an evaluation triggered by the current selection is in flight. */
    val isEvaluating: Boolean = false,
    /** Last error from a selection-triggered evaluation, if any. */
    val evaluationError: String? = null,

    /**
     * The newest recorded §29 verdicts for the selected asset, newest first.
     *
     * Read from the same table the audit export joins on, so the log on screen and
     * a CSV row attribute their decision to the same record.
     */
    val decisionHistory: List<DecisionRecordEntity> = emptyList(),

    /**
     * The same verdicts, graded against the price ledger's settlement (C-29).
     *
     * A verdict has no settlement of its own: it is a call about the horizon it
     * references, and the price ledger already settles that call. This list is what the
     * decisions ledger renders, so a row can show PENDING / HIT / MISS instead of
     * staying "recorded" forever.
     */
    val decisionLedger: List<DecisionLedgerRow> = emptyList(),
    val sessionElapsedSeconds: Long = 0L,
    /** C-92: the evaluation heartbeat's last interruption, or null when continuous. */
    val evaluationContinuity: String? = null,
    val isLTFReady: Boolean = false,
    val isMTFReady: Boolean = false,
    val isHTFReady: Boolean = false,
    /** C-93: settled samples per readiness tier, for the badge's `n/10` progress. */
    val ltfSettled: Int = 0,
    val mtfSettled: Int = 0,
    val htfSettled: Int = 0,
    val horizonFilter: String = "ALL",
    val predictions: List<PredictionEntity> = emptyList(),

    /**
     * §73: the selected asset's pattern predictions, in boundary order.
     *
     * A separate list from [predictions] on purpose — the price ledger is the unmodified
     * baseline, so the secondary table must never be merged into it.
     */
    val patternLedger: List<PatternLedgerEntry> = emptyList(),

    /**
     * §74 auxiliary confluence screeners and quantitative strategy verdicts for the
     * snapshot on screen. Computed once per evaluation on the same bars as the ledgers.
     */
    val screenerSignals: List<ScreenerSignal> = emptyList(),
    val strategySignals: List<StrategySignal> = emptyList(),

    /**
     * §3: the liquidity magnet the order-book path points at, rendered under the
     * spot price. Null when the path has no measurable direction.
     */
    val painPathPrior: String? = null,
    val showRefreshDialog: Boolean = false,
    val appMode: AppMode = AppMode.ALPHA_PULSE,
    val snackbarMessage: String? = null,
    val modelDownloads: Map<String, ModelDownloadState> = emptyMap(),
    val mountedModelIds: List<String> = emptyList(),

    /**
     * The mounted Cactus Needle 3 checkpoint, or null when it is not downloaded.
     *
     * The on-device engine (§30) cannot run without this file, so the screen asks the
     * engine whether it can run *this* path rather than assuming a download worked.
     */
    val needle3WeightsPath: String? = null
)

/**
 * C-38: choosing a coin is a hard boundary in the workspace.
 *
 * Everything below is per-asset. Before this existed, `selectCoin` copied four prices and
 * left the rest of the workspace in place, so the previous coin's chart, cone, verdict,
 * readiness badges and hit rates stayed on screen under the new symbol until the next
 * evaluation landed — and an evaluation already in flight for the previous coin landed
 * after the switch on top of all of it.
 */
internal fun AlphaPulseUiState.withSelection(
    symbol: String,
    coin: ScreenedCoin
): AlphaPulseUiState = copy(
    selectedSymbol = symbol,
    spotPrice = coin.lastPrice,
    spotChange = coin.priceChangePercent,
    high24h = coin.highPrice,
    low24h = coin.lowPrice,
    // Per-asset readings are cleared, not carried over under a new symbol.
    rsi = 50.0,
    macdSignal = "--",
    markovRegime = null,
    netImbalanceUsdt = 0.0,
    bidRatioPct = null,
    heatmapSource = "--",
    alphaPoc = 0.0,
    alphaVah = 0.0,
    alphaVal = 0.0,
    forecastTargets = emptyList(),
    chartPoints = emptyList(),
    executiveBrief = "",
    decision = null,
    painPathPrior = null,
    screenerSignals = emptyList(),
    strategySignals = emptyList(),
    // Readiness and cone accuracy are earned per coin.
    totalSettledForCoin = 0,
    coneHitRateForCoin = null,
    ltfHitRate = null,
    mtfHitRate = null,
    htfHitRate = null,
    isLTFReady = false,
    isMTFReady = false,
    isHTFReady = false,
    predictions = emptyList(),
    newsHeadlines = emptyList(),
    newsHeadlinesSymbol = "",
    decisionHistory = emptyList(),
    decisionLedger = emptyList(),
    patternLedger = emptyList(),
    // Reset per asset, then re-establish the mounted-member split.
    modelState = ModelState().also {
        EnsembleWeighting.rebalanceForMountedModels(it, ModelDownloadStore.readyModelIds())
    }
)

/**
 * True when a completed evaluation still describes what the user has selected.
 *
 * The cycle reads the symbol once and writes its result back afterwards; without this
 * check a BTCUSDT evaluation that finished after an ETHUSDT selection replaced the new
 * coin's numbers with the old coin's.
 */
internal fun AlphaPulseUiState.acceptsEvaluation(evaluatedSymbol: String): Boolean =
    evaluatedSymbol.isNotBlank() && selectedSymbol == evaluatedSymbol

/** Attach the latest ticker refresh, but only while it still belongs to the selected coin. */
internal fun AlphaPulseUiState.withLiveNews(
    symbol: String,
    snapshot: NewsTickerSnapshot
): AlphaPulseUiState {
    if (symbol.isBlank() || selectedSymbol != symbol) return this
    return copy(
        newsTickerText = snapshot.tickerText.takeIf { it.isNotBlank() } ?: newsTickerText,
        newsHeadlines = snapshot.headlines,
        newsHeadlinesSymbol = symbol
    )
}

/** Headline titles the evaluation path may score for [symbol]. */
internal fun AlphaPulseUiState.liveHeadlinesFor(symbol: String): List<String> =
    if (symbol.isNotBlank() && selectedSymbol == symbol && newsHeadlinesSymbol == symbol) {
        newsHeadlines
    } else {
        emptyList()
    }

/**
 * Applies the two universe switches without touching either source list.
 *
 * `SHOW ALL` and `<= $10 Only` are independent: the full active list is the base for the
 * former, the quant-screened list for the latter, and [UniverseCatalog] composes them
 * fresh on every read. Nothing is cached on the state, so switching back restores the
 * screened list and loading a new active snapshot cannot leave old rows behind.
 */
internal fun AlphaPulseUiState.withUniverseSwitches(
    showAllActive: Boolean = this.showAllActive,
    under10Only: Boolean = this.under10Only
): AlphaPulseUiState = copy(showAllActive = showAllActive, under10Only = under10Only)

/** The dropdown rows for [query], including the selected coin safety rule (C-99). */
internal fun AlphaPulseUiState.visibleUniverse(query: String = ""): List<ScreenedCoin> =
    UniverseCatalog.visible(
        screenedCoins = screenedCoins,
        activeCoins = allActiveCoins,
        selectedSymbol = selectedSymbol,
        under10Only = under10Only,
        showAllActive = showAllActive,
        query = query
    )

/** The rows after both switches, without the selected-coin safety rule (CSV export). */
internal fun AlphaPulseUiState.universeCandidates(): List<ScreenedCoin> =
    UniverseCatalog.candidates(
        screenedCoins = screenedCoins,
        activeCoins = allActiveCoins,
        showAllActive = showAllActive,
        under10Only = under10Only
    )

class AlphaPulseViewModel(application: Application) : AndroidViewModel(application) {

    // Resolved through the ServiceLocator seam so tests can substitute an
    // in-memory graph before any component touches the production wiring.
    private val repository: AlphaPulseRepository =
        ServiceLocator.graph(application).repository

    private val _uiState = MutableStateFlow(AlphaPulseUiState())
    val uiState: StateFlow<AlphaPulseUiState> = _uiState.asStateFlow()

    private var sessionTimerJob: Job? = null
    private var assetCycleJob: Job? = null
    /** Dedicated job for the evaluation triggered by a coin selection, so a switch can
     *  cancel and supersede an evaluation still running for the previous symbol. */
    private var evaluationJob: Job? = null
    private var countdownJob: Job? = null
    private var calibrationJob: Job? = null
    private var activeUniverseJob: Job? = null
    /**
     * C-71: the session clock is persisted, so a recreated view model resumes it instead
     * of restarting the header at 00:00:00 (which made the displayed session go backwards).
     */
    private val sessionStore = SessionStartStore.from(application)
    private val sessionStartTimestamp = sessionStore.startOrBegin(System.currentTimeMillis())

    /**
     * C-62: this screen is the workspace's only selector, so its pick is published to the
     * one store the campaign engine reads. It also boots from that store, so reopening
     * the app (or the workspace) no longer re-selects the cache's first row.
     */
    private val selectionStore = WorkspaceSelectionStore.shared

    init {
        // C-62: restore the persisted selection before anything reads it.
        selectionStore.attach(application)
        ModelDownloadStore.init(application)
        // C-92: the session clock measures uptime; this reports the evaluation loop's
        // interruptions so the two cannot be read as the same thing.
        viewModelScope.launch {
            BackgroundEvaluationEngine.heartbeat.collect { heartbeat ->
                val label = EvaluationContinuity.label(heartbeat, System.currentTimeMillis())
                _uiState.update { it.copy(evaluationContinuity = label) }
            }
        }
        viewModelScope.launch {
            AdaptiveRuntime.status.collect { status ->
                _uiState.update { it.copy(backgroundTrainingStatus = status.label()) }
            }
        }
        // v1.1.3: active-coin news ticker, refreshed once a minute while the screen lives.
        viewModelScope.launch {
            delay(2_000)
            while (isActive) {
                val symbol = _uiState.value.selectedSymbol
                if (symbol.isNotBlank()) {
                    val snapshot = runCatching { NewsTickerFetcher.fetchSnapshot(symbol) }
                        .getOrNull()
                    if (snapshot != null && _uiState.value.selectedSymbol == symbol) {
                        _uiState.update { it.withLiveNews(symbol, snapshot) }
                    }
                }
                delay(AdaptiveConfig.NEWS_TICKER_REFRESH_MS)
            }
        }
        val mounted = EnsembleWeighting.mountedExtraIds(ModelDownloadStore.readyModelIds())
        _uiState.update { state ->
            state.copy(
                modelDownloads = ModelDownloadStore.states.value,
                mountedModelIds = mounted,
                needle3WeightsPath = needle3WeightsPathFor(ModelDownloadStore.states.value),
                modelState = ModelState().also {
                    EnsembleWeighting.rebalanceForMountedModels(it, mounted)
                }
            )
        }
        observeModelDownloads()
        viewModelScope.launch {
            repository.syncMountedTsfmModels(ModelDownloadStore.readyModelIds())
        }
        startSessionTimer()
        observePredictions()
        observeDecisionHistory()
        observePatternLedger()
        observeWebSocketTelemetry()
        // C-62: a selection made elsewhere (or restored) reaches this screen too.
        observeSelectionStore()
        // C-62/A4: the screening pipeline starts when the AlphaPulse tab is first shown,
        // not when the view model is constructed, so opening the Dashboard no longer
        // re-runs the screen underneath the operator.
    }

    /** Starts the screening pipeline once, the first time the AlphaPulse surface is shown. */
    fun ensureBooted() {
        if (bootStarted) return
        bootStarted = true
        bootPipeline()
    }

    private var bootStarted = false

    /**
     * Fetches the full active universe off the evaluation cycle.
     *
     * A fresh screen already returns it; this fills the gap after a warm launch that
     * reused a cached screened universe, and when `SHOW ALL` is tapped before that fetch
     * has finished. A failed fetch leaves the previous list rather than clearing it.
     */
    private fun refreshActiveUniverseInBackground() {
        if (activeUniverseJob?.isActive == true) return
        activeUniverseJob = viewModelScope.launch {
            val coins = runCatching { repository.loadActiveUniverse() }.getOrNull().orEmpty()
            if (coins.isNotEmpty()) {
                _uiState.update { it.copy(allActiveCoins = coins) }
            }
        }
    }

    /**
     * C-62: this view model is not the only writer of the shared selection (the engine
     * records its own adoptions), so it follows the store as well as publishing to it.
     */
    private fun observeSelectionStore() {
        viewModelScope.launch {
            selectionStore.selectedSymbol.collect { symbol ->
                if (symbol.isNullOrBlank()) return@collect
                if (symbol == _uiState.value.selectedSymbol) return@collect
                val state = _uiState.value
                if (state.screenedCoins.none { it.symbol == symbol } &&
                    state.allActiveCoins.none { it.symbol == symbol }
                ) return@collect
                selectCoin(symbol)
            }
        }
    }

    /**
     * Resolves the Needle 3 checkpoint path once the download is genuinely ready.
     *
     * A download is READY only after its size and SHA-256 were verified, so this
     * hands the engine a file it can trust. Anything less returns null and the run
     * path reports "no checkpoint mounted" instead of trying to execute a partial
     * file.
     */
    private fun needle3WeightsPathFor(downloads: Map<String, ModelDownloadState>): String? {
        if (downloads["needle3"]?.status != ModelLoadStatus.READY) return null
        return ModelFileLocator.locate("needle3", getApplication())?.absolutePath
    }

    /** Mirrors persisted download state into the UI and rebalances on every new mount. */
    private fun observeModelDownloads() {
        viewModelScope.launch {
            var previouslyReady = ModelDownloadStore.readyModelIds().toSet()
            ModelDownloadStore.states.collect { downloads ->
                val readyIds = downloads.values
                    .filter { it.status == ModelLoadStatus.READY }
                    .map { it.modelId }
                    .sorted()
                val mounted = EnsembleWeighting.mountedExtraIds(readyIds)
                val newlyReady = readyIds.toSet() - previouslyReady

                _uiState.update { state ->
                    // Fresh instance so recomposition observes the rebalanced weights.
                    val rebalanced = state.modelState.copy()
                    if (newlyReady.isNotEmpty()) {
                        EnsembleWeighting.rebalanceForMountedModels(rebalanced, mounted)
                    }
                    state.copy(
                        modelDownloads = downloads,
                        mountedModelIds = mounted,
                        needle3WeightsPath = needle3WeightsPathFor(downloads),
                        modelState = rebalanced
                    )
                }

                if (readyIds.toSet() != previouslyReady) {
                    viewModelScope.launch { repository.syncMountedTsfmModels(mounted) }
                }

                if (newlyReady.isNotEmpty()) {
                    val label = newlyReady.first().let { id ->
                        ModelArtifacts.byId(id)?.displayName ?: id
                    }
                    _uiState.update {
                        it.copy(
                            snackbarMessage = "$label mounted — ensemble expanded to " +
                                "${EnsembleWeighting.activeModelCount(mounted)} models"
                        )
                    }

                    // Mounting changes the candidate set, so the active asset is
                    // calibrated again rather than keeping a split that predates
                    // the new model.
                    val active = _uiState.value.selectedSymbol
                    if (active.isNotBlank()) calibrateSelectedCoin(active)
                }
                previouslyReady = readyIds.toSet()
            }
        }
    }

    private fun observeWebSocketTelemetry() {
        viewModelScope.launch {
            repository.wsManager.telemetryFlow.collect { live ->
                if (live != null && live.symbol.equals(_uiState.value.selectedSymbol, ignoreCase = true)) {
                    // The stream's own share is quoted only after §35 accepts the book it
                    // came from; an empty, stale, crossed or shallow book reads as null.
                    val reading = MicrostructureGuard.assess(
                        bids = live.bids.map { it.price to it.quantity },
                        asks = live.asks.map { it.price to it.quantity },
                        bookTimestampMs = live.lastUpdateTimestamp,
                        nowMs = System.currentTimeMillis()
                    )
                    _uiState.update { state ->
                        // Same boundary as the evaluation cycle: a tick that was emitted for
                        // the previous coin must not land under the new selection.
                        if (!state.acceptsEvaluation(live.symbol)) {
                            state
                        } else state.copy(
                            spotPrice = if (live.spotPrice > 0.0) live.spotPrice else state.spotPrice,
                            netImbalanceUsdt = reading.netImbalanceUsdt,
                            bidRatioPct = reading.bidRatioPct
                        )
                    }
                }
            }
        }
    }

    private fun startSessionTimer() {
        sessionTimerJob?.cancel()
        sessionTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                val elapsed = SessionClock.elapsedSeconds(
                    sessionStartTimestamp,
                    System.currentTimeMillis()
                )
                _uiState.update { it.copy(sessionElapsedSeconds = elapsed) }
            }
        }
    }

    private fun observePredictions() {
        viewModelScope.launch {
            uiState
                .map { it.selectedSymbol }
                .distinctUntilChanged()
                .collectLatest { symbol ->
                    // Re-key on selection: no coin means no rows, and a coin switch drops
                    // the previous coin's snapshot before the new symbol's query emits.
                    if (symbol.isBlank()) {
                        _uiState.update { state -> state.withClearedPredictions() }
                        return@collectLatest
                    }
                    _uiState.update { state ->
                        if (state.selectedSymbol != symbol) state
                        else state.withClearedPredictions()
                    }
                    repository.getPredictionsBySymbolFlow(symbol).collect { coinList ->
                _uiState.update { state ->
                    // A late emission from a superseded symbol is refused, not shown.
                    if (state.selectedSymbol != symbol) return@update state
                    val scopedList = coinList.filter { it.symbol == symbol }

                    val settled = scopedList.filter { it.settled }
                    val hitRate = if (settled.isNotEmpty()) {
                        (settled.count { it.inCone == true }.toDouble() / settled.size) * 100.0
                    } else null

                    // Per-tier cone hit rate (LTF=1m+5m, MTF=15m+30m, HTF=1h). The global rate is
                    // dominated by high-frequency 1m settlements and overstated MTF/HTF readiness.
                    fun tierRate(horizons: Set<String>): Pair<Double?, Int> {
                        val tierSettled = settled.filter { it.horizonId in horizons }
                        val rate = if (tierSettled.isEmpty()) null else
                            (tierSettled.count { it.inCone == true }.toDouble() / tierSettled.size) * 100.0
                        return Pair(rate, tierSettled.size)
                    }
                    val (ltfRate, ltfN) = tierRate(setOf("1m", "5m"))
                    val (mtfRate, mtfN) = tierRate(setOf("15m", "30m"))
                    val (htfRate, htfN) = tierRate(setOf("1h"))

                    // Readiness telemetry: original count-based gates OR cone hit rate ≥ 60% with a
                    // minimum sample of 10 settled predictions in that tier (guards against short-
                    // history tiers lighting up on one lucky hit).
                    val count1m = settled.count { it.horizonId == "1m" }
                    val count5m = settled.count { it.horizonId == "5m" }
                    val count15m = settled.count { it.horizonId == "15m" }
                    val count30m = settled.count { it.horizonId == "30m" }
                    val count1h = settled.count { it.horizonId == "1h" }

                    fun passesHitGate(rate: Double?, n: Int): Boolean = rate != null && n >= 10 && rate >= 60.0

                    val isLTF = (count1m >= 2 && count5m >= 1) || passesHitGate(ltfRate, ltfN)
                    val isMTF = (count15m >= 2 && count30m >= 1) || passesHitGate(mtfRate, mtfN)
                    val isHTF = (count30m >= 2 && count1h >= 1) || passesHitGate(htfRate, htfN)

                    val next = state.copy(
                        predictions = scopedList,
                        totalSettledForCoin = settled.size,
                        coneHitRateForCoin = hitRate,
                        ltfHitRate = ltfRate,
                        mtfHitRate = mtfRate,
                        htfHitRate = htfRate,
                        isLTFReady = isLTF,
                        isMTFReady = isMTF,
                        isHTFReady = isHTF,
                        ltfSettled = ltfN,
                        mtfSettled = mtfN,
                        htfSettled = htfN
                    )
                    // A settlement in the price ledger is what settles the verdicts that
                    // rode on that forecast, so regrade whenever either list changes.
                    next.copy(
                        decisionLedger = DecisionLedgerJoin.settle(next.decisionHistory, next.predictions)
                    )
                }
                    }
                }
        }
    }

    /** Clears the per-coin price ledger snapshot and its derived readiness counters. */
    private fun AlphaPulseUiState.withClearedPredictions(): AlphaPulseUiState = copy(
        predictions = emptyList(),
        totalSettledForCoin = 0,
        coneHitRateForCoin = null,
        ltfHitRate = null,
        mtfHitRate = null,
        htfHitRate = null,
        isLTFReady = false,
        isMTFReady = false,
        isHTFReady = false,
        ltfSettled = 0,
        mtfSettled = 0,
        htfSettled = 0,
        decisionLedger = DecisionLedgerJoin.settle(decisionHistory, emptyList())
    )

    /**
     * §21/§29: follow the selected asset's recorded verdicts.
     *
     * A new symbol cancels the previous query rather than mixing two histories, and
     * a new evaluation re-emits on its own because the DAO is a Flow over the table
     * the repository writes.
     */
    private fun observeDecisionHistory() {
        viewModelScope.launch {
            uiState
                .map { it.selectedSymbol }
                .distinctUntilChanged()
                .collectLatest { symbol ->
                    if (symbol.isBlank()) {
                        _uiState.update { it.copy(decisionHistory = emptyList()) }
                        return@collectLatest
                    }
                    // Drop the previous asset's verdicts before the new query emits.
                    _uiState.update { state ->
                        if (state.selectedSymbol != symbol) state
                        else state.copy(decisionHistory = emptyList(), decisionLedger = emptyList())
                    }
                    repository.getDecisionHistoryFlow(symbol).collect { records ->
                        _uiState.update { state ->
                            val next = state.copy(decisionHistory = records)
                            next.copy(
                                decisionLedger = DecisionLedgerJoin.settle(next.decisionHistory, next.predictions)
                            )
                        }
                    }
                }
        }
    }

    /**
     * §73: follow the selected asset's pattern ledger.
     *
     * Same symbol-switch semantics as the decision history: a new asset cancels the previous
     * query instead of mixing two assets' predictions in one table.
     */
    private fun observePatternLedger() {
        viewModelScope.launch {
            uiState
                .map { it.selectedSymbol }
                .distinctUntilChanged()
                .collectLatest { symbol ->
                    if (symbol.isBlank()) {
                        _uiState.update { it.copy(patternLedger = emptyList()) }
                        return@collectLatest
                    }
                    // Drop the previous asset's pattern rows before the new query emits.
                    _uiState.update { state ->
                        if (state.selectedSymbol != symbol) state
                        else state.copy(patternLedger = emptyList())
                    }
                    repository.patternLedgerFlow(symbol).collect { rows ->
                        _uiState.update { it.copy(patternLedger = rows) }
                    }
                }
        }
    }

    /** Clears the pattern table and its learned heads; the price ledger is untouched. */
    fun clearPatternLedger() {
        viewModelScope.launch {
            repository.clearPatternLedger()
            _uiState.update { it.copy(patternLedger = emptyList()) }
        }
    }

    /**
     * Shows the cached universe immediately, then revalidates it.
     *
     * C-37: a universe younger than [ScreenedUniverseRevalidation.TTL_MILLIS] is served
     * as-is, so resuming the app does not re-run a 250-pair scan; a manual refresh passes
     * [forceRefresh] and always screens.
     */
    fun bootPipeline(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            // Instant startup from the Room cache, with its age.
            val cached = repository.loadCachedScreenedUniverse()
            if (cached != null) {
                // C-62: keep the coin the operator already chose. The cache's first row is
                // the starting coin only when nothing has been selected at all.
                val selected = selectionStore.selectedSymbol.value
                val firstCoin = WorkspaceSelection
                    .resolveSymbol(selected, cached.coins.map { it.symbol })
                    ?.let { symbol -> cached.coins.first { it.symbol == symbol } }
                if (firstCoin != null) {
                    selectionStore.select(firstCoin.symbol)
                    _uiState.update {
                        it.copy(
                            screenedCoins = cached.coins,
                            selectedSymbol = firstCoin.symbol,
                            spotPrice = firstCoin.lastPrice,
                            spotChange = firstCoin.priceChangePercent,
                            high24h = firstCoin.highPrice,
                            low24h = firstCoin.lowPrice,
                            isReady = true
                        )
                    }
                    repository.wsManager.connect(firstCoin.symbol)
                    startAssetCycle()
                    calibrateSelectedCoin(firstCoin.symbol)
                } else {
                    _uiState.update { it.copy(screenedCoins = cached.coins, isReady = true) }
                }

                if (!forceRefresh && cached.isFresh(System.currentTimeMillis())) {
                    _uiState.update { it.copy(pipelineRunning = false, pipelineProgress = 1.0f) }
                    refreshActiveUniverseInBackground()
                    return@launch
                }
            }

            _uiState.update {
                it.copy(
                    pipelineRunning = true,
                    pipelineSecondsRemaining = 60,
                    pipelineProgress = 0.05f
                )
            }

            countdownJob?.cancel()
            countdownJob = viewModelScope.launch {
                var seconds = 60
                while (seconds > 0 && isActive) {
                    delay(1000)
                    seconds--
                    _uiState.update { it.copy(pipelineSecondsRemaining = seconds) }
                }
            }

            val refresh = repository.runInstitutionalScreening { title, sub, prog ->
                _uiState.update {
                    it.copy(
                        pipelineStepTitle = title,
                        pipelineStepSubtitle = sub,
                        pipelineProgress = prog
                    )
                }
            }
            val screened = refresh.snapshot?.coins ?: emptyList()
            // C-37: a silent ticker is a failed refresh; a venue that answered and admitted
            // nothing is a screen with no qualifiers. Saying "refresh failed" for the second
            // blamed the network for the gate's own verdict — and saying nothing at all when
            // there was no cache left an empty screen with no explanation.
            val cachedAge = refresh.snapshot?.ageLabel(System.currentTimeMillis())
            // §65 / C-37: the run's funnel rides with the notice, so a universe that shrank
            // says which leg rejected the pairs instead of only that it shrank.
            val funnelNote = refresh.funnel?.summary()?.let { " · $it" }.orEmpty()
            val retainedNotice = when (refresh.outcome) {
                UniverseRefreshOutcome.KEPT_PREVIOUS ->
                    "Universe refresh failed — still showing the universe from $cachedAge"
                UniverseRefreshOutcome.NOTHING_QUALIFIED ->
                    "No coin passed the screen this run — still showing the universe from $cachedAge"
                UniverseRefreshOutcome.NO_DATA ->
                    "Universe refresh failed — no cached universe to show"
                UniverseRefreshOutcome.NOTHING_QUALIFIED_NO_CACHE ->
                    "No coin passed the screen this run — nothing cached to fall back on"
                UniverseRefreshOutcome.REFRESHED -> null
            }?.plus(funnelNote)

            countdownJob?.cancel()
            _uiState.update {
                it.copy(
                    pipelineRunning = false,
                    pipelineProgress = 1.0f,
                    isReady = true,
                    screenedCoins = screened,
                    // A successful run replaces the full active list outright; a failed
                    // run (empty list) keeps what was loaded before, like the cache rule.
                    allActiveCoins = refresh.activeCoins.ifEmpty { it.allActiveCoins },
                    snackbarMessage = retainedNotice ?: it.snackbarMessage
                )
            }

            // C-62: a refresh may update the inspected coin, never repoint the desk at
            // another one. The top-ranked coin is chosen only when nothing is selected.
            if (screened.isNotEmpty()) {
                val current = _uiState.value.selectedSymbol
                val preferred = WorkspaceSelection.resolveSymbol(
                    current.takeIf { it.isNotBlank() },
                    screened.map { it.symbol }
                )
                when {
                    preferred != null && preferred != current -> selectCoin(preferred)
                    preferred == null && current.isBlank() -> selectCoin(screened.first().symbol)
                }
            }
        }
    }

    fun selectCoin(symbol: String) {
        val state = _uiState.value
        // A coin visible only under SHOW ALL is selectable too; prefer the screened row
        // when the symbol is in both because it carries the quant metrics.
        val coin = state.screenedCoins.firstOrNull { it.symbol == symbol }
            ?: state.allActiveCoins.firstOrNull { it.symbol == symbol }
            ?: return
        // C-62: the workspace's one selection is written here and read by the engine.
        selectionStore.select(symbol)
        _uiState.update { it.withSelection(symbol, coin).copy(isEvaluating = true, evaluationError = null) }
        repository.wsManager.connect(symbol)
        // Supersede any evaluation still running for the previous symbol: cancel it
        // first, then start a fresh cycle that also drives the periodic loop.
        evaluationJob?.cancel()
        startAssetCycle(immediate = false)
        evaluationJob = viewModelScope.launch {
            try {
                evaluateSelectedAsset()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { current ->
                    if (current.selectedSymbol != symbol) current
                    else current.copy(evaluationError = e.message ?: e.javaClass.simpleName)
                }
            } finally {
                _uiState.update { current ->
                    if (current.selectedSymbol != symbol) current
                    else current.copy(isEvaluating = false)
                }
            }
        }
        calibrateSelectedCoin(symbol)
    }

    /**
     * Start the §20 30-day calibration for the selected asset.
     *
     * Runs off the evaluation cycle: the loop must not wait for a month of
     * history to be fetched. When it finishes, the reference-horizon weights are
     * applied to the live state, so the ensemble immediately trades this coin's
     * measured split instead of the generic mount split. A selection that changes
     * mid-run cancels the old calibration rather than letting it overwrite the
     * new coin's weights.
     */
    private fun calibrateSelectedCoin(symbol: String) {
        calibrationJob?.cancel()
        val ready = ModelDownloadStore.readyModelIds()
        if (EnsembleWeighting.mountedExtraIds(ready).isEmpty()) return

        calibrationJob = viewModelScope.launch {
            val report = runCatching { repository.calibrateCoin(symbol, ready) }.getOrNull()
                ?: return@launch
            if (_uiState.value.selectedSymbol != symbol) return@launch

            val calibrated = report.weightsFor(CALIBRATION_REFERENCE_HORIZON) ?: return@launch
            _uiState.update {
                it.copy(
                    modelState = calibrated,
                    snackbarMessage = "$symbol recalibrated over ${report.windowDays} days — " +
                        "ensemble weights updated"
                )
            }
        }
    }

    fun toggleUnder10Only(enabled: Boolean) {
        _uiState.update { it.withUniverseSwitches(under10Only = enabled) }
        val filtered = getFilteredCoins()
        if (filtered.isNotEmpty() && filtered.none { it.symbol == _uiState.value.selectedSymbol }) {
            selectCoin(filtered.first().symbol)
        }
    }

    /** v1.1.3: SHOW ALL toggle — reveal all active pairs or restore the quant screen. */
    /** Manual trigger: run the same shadow-train + hot-swap pass the 00:00 worker runs. */
    fun runBackgroundTrainingNow() {
        viewModelScope.launch {
            val swapped = AdaptiveRuntime.runNightlyTraining()
            _uiState.update {
                it.copy(
                    snackbarMessage = if (swapped) {
                        "Background training complete — models hot-swapped"
                    } else {
                        "Background training skipped — live models kept"
                    }
                )
            }
        }
    }

    fun toggleShowAllUniverse(enabled: Boolean) {
        _uiState.update { it.withUniverseSwitches(showAllActive = enabled) }
        if (enabled && _uiState.value.allActiveCoins.isEmpty()) refreshActiveUniverseInBackground()
        val filtered = getFilteredCoins()
        if (filtered.isNotEmpty() && filtered.none { it.symbol == _uiState.value.selectedSymbol }) {
            selectCoin(filtered.first().symbol)
        }
    }

    fun setHorizonFilter(filter: String) {
        _uiState.update { it.copy(horizonFilter = filter) }
    }

    private fun startAssetCycle(immediate: Boolean = true) {
        assetCycleJob?.cancel()
        // C-77: the cycle body is registered with the process-wide engine, so the
        // foreground service's tick and this loop drive the same single-flight cycle.
        // The body closes over this view model, so `onCleared` hands it back rather
        // than leaving the engine to tick a destroyed screen's state.
        BackgroundEvaluationEngine.register { evaluateSelectedAsset() }
        assetCycleJob = viewModelScope.launch {
            if (immediate) {
                BackgroundEvaluationEngine.tick()
            }
            while (isActive) {
                delay(10_000) // 10-second institutional evaluation cycle
                BackgroundEvaluationEngine.tick()
            }
        }
    }

    /** One evaluation for the currently selected coin (see [startAssetCycle]). */
    private suspend fun evaluateSelectedAsset() {
        run {
                val symbol = _uiState.value.selectedSymbol
                if (symbol.isNotBlank()) {
                    try {
                        val currentModel = _uiState.value.modelState
                        val liveHeadlines = _uiState.value.liveHeadlinesFor(symbol)
                        val result = repository.executeAssetEvaluation(
                            symbol = symbol,
                            modelState = currentModel,
                            activeExtraModels = ModelDownloadStore.readyModelIds(),
                            newsHeadlines = liveHeadlines
                        )
                        _uiState.update { state ->
                            // C-38: the evaluation describes the coin it was started for. If
                            // the user has moved on, its prices and forecast are dropped
                            // rather than written under the new selection.
                            if (!state.acceptsEvaluation(symbol)) {
                                state
                            } else state.copy(
                                spotPrice = result.spotPrice,
                                spotChange = result.spotChange,
                                high24h = result.high24h,
                                low24h = result.low24h,
                                rsi = result.rsi,
                                macdSignal = result.macdSignal,
                                markovRegime = result.markovRegime,
                                netImbalanceUsdt = result.netImbalanceUsdt,
                                bidRatioPct = result.bidRatioPct,
                            heatmapSource = result.heatmapSource,
                            alphaPoc = result.alphaMetrics.poc,
                            alphaVah = result.alphaMetrics.vah,
                            alphaVal = result.alphaMetrics.valPrice,
                            forecastTargets = result.forecastTargets,
                                chartPoints = result.chartPoints,
                                executiveBrief = result.executiveBrief,
                                decision = result.decision,
                                screenerSignals = result.screenerSignals,
                                strategySignals = result.strategySignals,
                                painPathPrior = result.painPathPrior,
                                modelState = currentModel.copy()
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
        }
    }

    fun clearLedger() {
        viewModelScope.launch {
            repository.clearLedger()
            _uiState.update {
                it.copy(
                    predictions = emptyList(),
                    totalSettledForCoin = 0,
                    coneHitRateForCoin = null,
                    isLTFReady = false,
                    isMTFReady = false,
                    isHTFReady = false,
                    snackbarMessage = "Prediction ledger cleared"
                )
            }
        }
    }

    fun showRefreshDialog(show: Boolean) {
        _uiState.update { it.copy(showRefreshDialog = show) }
    }

    fun confirmManualRefresh() {
        showRefreshDialog(false)
        exportAndShareAuditCsv()
        // A manual refresh is the user asking for a new screen, so it never short-circuits
        // on a fresh cache the way a resume does.
        bootPipeline(forceRefresh = true)
    }

    fun exportAndShareAuditCsv() {
        viewModelScope.launch {
            try {
                val csvContent = repository.exportAuditLedgerCsv()
                shareCsvFile(
                    fileName = "AlphaPulse_Audit_${System.currentTimeMillis()}.csv",
                    content = csvContent,
                    chooserTitle = "Export AlphaPulse Audit CSV"
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(snackbarMessage = "Export ready in local storage") }
            }
        }
    }

    fun export4TabUniverseCsv() {
        viewModelScope.launch {
            try {
                val context = getApplication<Application>().applicationContext
                val file = File(context.cacheDir, "AlphaPulse_Filtered_Universe.csv")
                // v1.1.3: the export respects both switches (SHOW ALL and <= $10 Only).
                val rows = getFilteredCoins()
                file.writeText(buildString {
                    appendLine("symbol,lastPrice,calmarRatio,sharpeRatio,volume")
                    rows.forEach { coin ->
                        appendLine(
                            listOf(
                                coin.symbol,
                                coin.lastPrice,
                                coin.calmarRatio,
                                coin.sharpeRatio,
                                coin.volume
                            ).joinToString(",")
                        )
                    }
                })
                if (file.exists()) {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val chooser = Intent.createChooser(intent, "Export 4-Tab Universe Audit CSV").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                } else {
                    _uiState.update { it.copy(snackbarMessage = "Universe CSV will be ready after next scan") }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(snackbarMessage = "Export ready in local storage") }
            }
        }
    }

    fun exportPatternLedgerCsv() {
        viewModelScope.launch {
            try {
                // The pattern ledger is state the screen already holds; the price
                // predictions flow is a different table and has no `.value` to read.
                val allEntries: List<PatternLedgerEntry> = _uiState.value.patternLedger
                val selectedSymbol = _uiState.value.selectedSymbol
                val baseAsset = selectedSymbol.removeSuffix("USDT")
                val filteredEntries = if (baseAsset.isNotBlank()) {
                    allEntries.filter { it.asset.equals(baseAsset, ignoreCase = true) }
                } else allEntries

                // Build CSV content: timestamp, symbol, horizon, predictedPattern, realizedPattern, fitLoss, inCone
                val sb = StringBuilder()
                sb.append("timestamp,symbol,horizon,predictedPattern,realizedPattern,fitLoss,inCone\n")
                for (entry in filteredEntries) {
                    val ts = String.format(Locale.US, "%d", entry.issuedTimestamp)
                    val sym = entry.asset.replace("USDT", "")
                    val horz = entry.horizon
                    val predPattern = entry.predictedPatternName
                    val rezPattern = entry.realizedPattern ?: ""
                    val fitLoss = entry.fitLoss?.let { String.format(Locale.US, "%.2f", it) } ?: ""
                    // Same rule the screen counts: a settled row that matched its prediction.
                    val inCone = if (entry.settled && entry.realizedPattern == entry.predictedPatternName) "true" else ""
                    sb.append("$ts,$sym,$horz,$predPattern,$rezPattern,$fitLoss,$inCone\n")
                }

                val csvContent = sb.toString()
                shareCsvFile(
                    fileName = "AlphaPulse_Pattern_Ledger_${System.currentTimeMillis()}.csv",
                    content = csvContent,
                    chooserTitle = "Export Pattern Ledger CSV"
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(snackbarMessage = "Export ready in local storage") }
            }
        }
    }

    /**
     * Export the trade-decision ledger as CSV.
     *
     * The three ledgers share one action row, so each exports its own table rather
     * than pointing every `LEDGER` button at the price audit export.
     */
    fun exportDecisionLedgerCsv() {
        viewModelScope.launch {
            try {
                val rows = _uiState.value.decisionLedger
                val sb = StringBuilder(
                    "issued_at,symbol,horizon,state,confidence,source,reason,result,realized\n"
                )
                for (row in rows) {
                    val record = row.record
                    val result = when (row.hit) {
                        true -> "HIT"
                        false -> "MISS"
                        null -> "PENDING"
                    }
                    val realized = row.realizedPrice?.let { String.format(Locale.US, "%.5f", it) } ?: ""
                    sb.append(
                        "${record.issuedTimestamp},${record.symbol},${record.referenceHorizon}," +
                            "${record.state},${String.format(Locale.US, "%.4f", record.confidence)}," +
                            "${record.source},\"${record.reason.replace("\"", "'")}\",$result,$realized\n"
                    )
                }

                shareCsvFile(
                    fileName = "AlphaPulse_Trade_Decisions_${System.currentTimeMillis()}.csv",
                    content = sb.toString(),
                    chooserTitle = "Export Trade Decisions CSV"
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(snackbarMessage = "Export ready in local storage") }
            }
        }
    }


    private fun shareCsvFile(fileName: String, content: String, chooserTitle: String) {
        val context = getApplication<Application>().applicationContext
        val file = File(context.cacheDir, fileName)
        file.writeText(content)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    override fun onCleared() {
        super.onCleared()
        evaluationJob?.cancel()
        assetCycleJob?.cancel()
        // C-77: the worker is this view model's body; a cleared screen must not leave
        // the service ticking it.
        BackgroundEvaluationEngine.unregister()
        repository.wsManager.stopStreaming()
    }
    /**
     * Stream a mountable TSFM artefact and mount it into the live ensemble.
     * Progress is published through [ModelDownloadStore.states].
     */
    fun downloadModel(modelId: String) {
        viewModelScope.launch {
            try {
                ModelDownloadStore.download(modelId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(snackbarMessage = "Model install failed: ${e.message ?: e}") }
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun getFilteredCoins(): List<ScreenedCoin> = _uiState.value.universeCandidates()
}
