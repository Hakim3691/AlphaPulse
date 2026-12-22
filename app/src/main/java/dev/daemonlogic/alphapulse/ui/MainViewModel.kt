package dev.daemonlogic.alphapulse.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.daemonlogic.alphapulse.BuildConfig
import dev.daemonlogic.alphapulse.data.local.AssetEntity
import dev.daemonlogic.alphapulse.data.local.CampaignEntity
import dev.daemonlogic.alphapulse.data.db.AppDatabase as AlphaDatabase
import dev.daemonlogic.alphapulse.data.db.ScreenedCoinEntity
import dev.daemonlogic.alphapulse.data.local.DatabaseRepository
import dev.daemonlogic.alphapulse.data.local.ExecutionModeStore
import dev.daemonlogic.alphapulse.data.local.SessionStartStore
import dev.daemonlogic.alphapulse.data.local.WorkspaceMerge
import dev.daemonlogic.alphapulse.data.model.AuditLogAction
import dev.daemonlogic.alphapulse.data.model.AuditLogEntry
import dev.daemonlogic.alphapulse.data.model.BacktestMetrics
import dev.daemonlogic.alphapulse.data.model.BoardRole
import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.CampaignState
import dev.daemonlogic.alphapulse.data.model.CandidatePath
import dev.daemonlogic.alphapulse.data.model.CoinCalibration
import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.ForecastTarget
import dev.daemonlogic.alphapulse.data.model.LevelMap
import dev.daemonlogic.alphapulse.data.model.OrderType
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.data.remote.BinanceFuturesClient
import dev.daemonlogic.alphapulse.data.remote.BinanceSignedClient
import dev.daemonlogic.alphapulse.data.remote.BinanceUserDataClient
import dev.daemonlogic.alphapulse.data.remote.CoinGlassClient
import dev.daemonlogic.alphapulse.data.remote.NewsTickerFetcher
import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveConfig
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityExecutionEngine
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityExecutionPolicy
import dev.daemonlogic.alphapulse.domain.quant.DepthTier
import dev.daemonlogic.alphapulse.engine.CampaignBudget
import dev.daemonlogic.alphapulse.engine.CampaignEngine
import dev.daemonlogic.alphapulse.engine.BinanceSignedOrderPort
import dev.daemonlogic.alphapulse.engine.ClientOrderIds
import dev.daemonlogic.alphapulse.engine.LiveOrderCoordinator
import dev.daemonlogic.alphapulse.engine.LiveOrderDesk
import dev.daemonlogic.alphapulse.engine.OrderStager
import dev.daemonlogic.alphapulse.engine.ReplayProvenance
import dev.daemonlogic.alphapulse.engine.TradingAdmission
import dev.daemonlogic.alphapulse.engine.UniverseProvenancePolicy
import dev.daemonlogic.alphapulse.engine.UniverseStatus
import dev.daemonlogic.alphapulse.engine.ExecutionEngine
import dev.daemonlogic.alphapulse.engine.ExecutionGuardrails
import dev.daemonlogic.alphapulse.engine.FeatureEngine
import dev.daemonlogic.alphapulse.engine.HardwareDiagnosticsProvider
import dev.daemonlogic.alphapulse.engine.InvalidationAction
import dev.daemonlogic.alphapulse.engine.InvalidationEngine
import dev.daemonlogic.alphapulse.engine.ListenKeySession
import dev.daemonlogic.alphapulse.engine.LiveMarketDataProvider
import dev.daemonlogic.alphapulse.engine.MarketDataRepository
import dev.daemonlogic.alphapulse.engine.OrphanInterceptDecision
import dev.daemonlogic.alphapulse.engine.OrphanInterceptPolicy
import dev.daemonlogic.alphapulse.engine.OrderBookSnapshot
import dev.daemonlogic.alphapulse.domain.campaign.LayerEvidence
import dev.daemonlogic.alphapulse.domain.campaign.LayeredEvidenceGate
import dev.daemonlogic.alphapulse.domain.campaign.LayeredEvidenceVerdict
import dev.daemonlogic.alphapulse.domain.campaign.ThresholdConfig
import dev.daemonlogic.alphapulse.domain.campaign.ThresholdField
import dev.daemonlogic.alphapulse.domain.campaign.Thresholds
import dev.daemonlogic.alphapulse.domain.strategy.StrategyOutcome
import dev.daemonlogic.alphapulse.domain.campaign.StagingObservations
import dev.daemonlogic.alphapulse.domain.campaign.StagingPrecondition
import dev.daemonlogic.alphapulse.domain.campaign.StagingPreconditionVerdict
import dev.daemonlogic.alphapulse.engine.PaperPnl
import dev.daemonlogic.alphapulse.engine.OverrideWarning
import dev.daemonlogic.alphapulse.engine.PathEngine
import dev.daemonlogic.alphapulse.engine.proactive.PreLaunchVerdict
import dev.daemonlogic.alphapulse.engine.proactive.ProactiveAuditRecorder
import dev.daemonlogic.alphapulse.engine.proactive.ProductionExecutionConfig
import dev.daemonlogic.alphapulse.engine.proactive.ProactiveEvidenceRuntime
import dev.daemonlogic.alphapulse.engine.proactive.ProactiveLoopFrame
import dev.daemonlogic.alphapulse.engine.proactive.ProactiveLoopResult
import dev.daemonlogic.alphapulse.data.local.SharedPreferencesPaperTrialEvidenceStore
import dev.daemonlogic.alphapulse.data.local.SharedPreferencesThresholdStore
import dev.daemonlogic.alphapulse.data.repository.ThresholdConfigService
import dev.daemonlogic.alphapulse.engine.ReplayEngine
import dev.daemonlogic.alphapulse.engine.ReplayEngine.ReplayResult
import dev.daemonlogic.alphapulse.engine.RiskEngine
import dev.daemonlogic.alphapulse.engine.ScreenedUniverseBridge
import dev.daemonlogic.alphapulse.engine.SessionSecurityManager
import dev.daemonlogic.alphapulse.engine.SimulationHarness
import dev.daemonlogic.alphapulse.engine.SimulationScenario
import dev.daemonlogic.alphapulse.engine.UniverseScreener
import dev.daemonlogic.alphapulse.engine.UniverseSelection
import dev.daemonlogic.alphapulse.engine.UserDataOrderUpdate
import dev.daemonlogic.alphapulse.engine.UserDataStreamLoop
import dev.daemonlogic.alphapulse.engine.UniverseSnapshot
import dev.daemonlogic.alphapulse.engine.StructureEngine
import dev.daemonlogic.alphapulse.engine.TakerTrade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Arrays

/** Raised for a -1125 frame so the stream loop re-creates the listen key. */

data class MainUiState(
    val assets: List<CryptoAsset> = emptyList(),
    val selectedAsset: CryptoAsset? = null,
    val levelMap: LevelMap? = null,
    /** §10 live per-coin calibration for the selected asset (null until candles load). */
    val calibration: CoinCalibration? = null,
    val paths: List<CandidatePath> = emptyList(),
    val campaigns: List<Campaign> = emptyList(),
    val selectedCampaign: Campaign? = null,
    val liveEvidence: EvidenceFrame? = null,
    /** C-58: the layered PRICE/PATTERN/STRATEGY verdict for the inspected coin. */
    val layeredEvidence: LayeredEvidenceVerdict? = null,
    /** C-60: the configured floor and sample floors every gate reads. */
    val thresholds: ThresholdConfig = ThresholdConfig.DEFAULT,
    /** C-60: why the last attempted threshold change was refused, when it was. */
    val thresholdRejection: String? = null,
    val orderBook: OrderBookSnapshot? = null,
    val takerTrades: List<TakerTrade> = emptyList(),
    val riskEnvelope: RiskEnvelope = RiskEnvelope(),
    val venueHealth: VenueHealth = VenueHealth(),
    val executionMode: ExecutionMode = ExecutionMode.PAPER,
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val backtestMetrics: BacktestMetrics = BacktestMetrics(),
    /** Phase 5 (§37): result of the latest historical replay, null until one runs. */
    val lastReplay: ReplayResult? = null,
    /** True while the §37 replay is computing. */
    val isReplayRunning: Boolean = false,
    /** C-69: why the last replay could not measure the coin, when it could not. */
    val replayNotice: String? = null,
    /** C-83: the coin and candle count the benchmark numbers were measured on. */
    val replayProvenance: ReplayProvenance? = null,
    /** C-70: the symbols the screen admitted; null means an unfiltered preview / test ledger. */
    val admittedSymbols: Set<String>? = null,
    val selectedScenario: SimulationScenario? = null,
    val isSessionActive: Boolean = false,
    val isOrphanedOrderWarningOpen: Boolean = false,
    val isOverrideDialogOpen: Boolean = false,
    val overrideWarnings: List<OverrideWarning> = emptyList(),
    /** True while a pre-flight hardware/network diagnostics sample is being taken (Spec §2). */
    val isDiagnosticsRunning: Boolean = false,
    /** True once a real diagnostics sample has populated venueHealth (vs. built-in defaults). */
    val hasLiveDiagnostics: Boolean = false,
    /** True when the current universe came from live exchange discovery (vs offline seed). */
    val isLiveUniverse: Boolean = false,
    /** C-78: where the on-screen universe came from, in words (never an admission gate). */
    val universeStatus: UniverseStatus = UniverseProvenancePolicy.assess(0, 0, false),
    /** §36: user tapped a live mode while no API session is unlocked — show the gate dialog. */
    val isLiveModeBlocked: Boolean = false,
    /**
     * C-63: why the last mode switch was refused, or null when it was accepted. This is
     * the sentence the workspace dialog renders — the refusal used to be recorded and
     * never shown, which made every mode but Paper look dead.
     */
    val modeRefusal: String? = null,
    /** Real Binance futures wallet (USDT) once a live session is unlocked; null in paper. */
    val liveWalletUsd: Double? = null,
    /** Per-client-order display records reported by the live coordinator. */
    val liveOrderRecords: Map<String, LiveOrderRecord> = emptyMap(),
    /** Client order ids the venue currently holds, as last reconciled. */
    val liveOpenClientIds: Set<String> = emptySet(),

    /** C-102: advisories already shown on any tab, to avoid duplication. */
    val shownAdvisories: Set<String> = emptySet(),
    /** Outcome of the most recent REST reconcile, so a stream gap stays visible. */
    val lastReconcile: ReconcileOutcome? = null,
    /** v1.1.9: active-coin live news ticker shared with the VIP workspace header. */
    val newsTickerText: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    /**
     * C-101: one database. The workspace tables (assets, campaigns, audit trail and the
     * candle cache) live in the same Room database as the predictions and the ledgers, so
     * there is one schema to migrate and one backup story. The retired `proactive_ms_db`
     * is read once in [init] and then deleted.
     */
    private val db = AlphaDatabase.getDatabase(application)
    private val repository = DatabaseRepository(db)

    /**
     * C-60: the one persisted threshold configuration. Every gate reads it through
     * [Thresholds], and every change goes through [thresholdService], which validates,
     * persists, installs and records it in the trade-decisions ledger.
     */
    private val thresholdStore = SharedPreferencesThresholdStore(application)
    private val thresholdService = ThresholdConfigService(
        store = thresholdStore,
        writeLedger = { record ->
            AlphaDatabase.getDatabase(application).decisionRecordDao().insert(record)
        }
    )

    /** Paper-wallet config persistence (non-sensitive numbers only; Spec §5). */
    private val paperPrefs = application.getSharedPreferences("paper_wallet_prefs", Context.MODE_PRIVATE)

    /** C-63: the one persisted execution mode; a restart restores what was chosen. */
    private val executionModeStore = ExecutionModeStore.from(application)

    /** C-71: the one persisted session start, shared with the AlphaPulse header. */
    private val sessionStore = SessionStartStore.from(application)

    /** C-62: AlphaPulse's selection, shared with this engine instead of re-chosen here. */
    private val selectionStore = WorkspaceSelectionStore.shared

    private val marketDataRepo = MarketDataRepository()
    private val universeScreener = UniverseScreener(db.candleDao())
    private val liveProvider = LiveMarketDataProvider()

    /**
     * AlphaPulse's screened universe and per-horizon forecasts are the campaign
     * engine's only coin source. Crypto Trader Pro's own Binance discovery is gone.
     */
    private val universeBridge = ScreenedUniverseBridge()
    private var lastScreenedCount: Int = 0

    /** Latest forecast ladder per symbol, refreshed with each universe load. */
    @Volatile
    private var forecastsBySymbol: Map<String, List<ForecastTarget>> = emptyMap()

    /**
     * C-57: the PRICE layer per symbol, derived from the same persisted prediction rows
     * the forecast ladder is derived from, so the two can never disagree.
     */
    @Volatile
    private var priceEvidenceBySymbol: Map<String, List<LayerEvidence>> = emptyMap()

    /**
     * C-57: PATTERN and STRATEGY evidence for the inspected coin only, recomputed on the
     * evaluation cycle. They are additive and never withhold a board the price layer has
     * proven, so only the coin the user is examining needs them.
     */
    @Volatile
    private var additiveEvidenceBySymbol:
        Map<String, Pair<List<LayerEvidence>, LayerEvidence?>> = emptyMap()

    /** §22 Liquidity Heatmap Ready: newest observed heatmap timestamp per symbol. */
    @Volatile
    private var heatmapObservedAt: Map<String, Long> = emptyMap()
    private var lastHeatmapProbeMs = 0L
    private val featureEngine = FeatureEngine()
    private val structureEngine = StructureEngine()
    private val pathEngine = PathEngine(featureEngine)
    private val campaignEngine = CampaignEngine()
    private val invalidationEngine = InvalidationEngine()
    private val riskEngine = RiskEngine()
    private val sessionManager = SessionSecurityManager()
    private val simulationHarness = SimulationHarness()
    private val replayEngine = ReplayEngine()

    /** Phase 4 (§36): execution gate + live order routing state. */
    private val executionEngine = ExecutionEngine(riskEngine)

    /**
     * §31/§38: the automation loop runs on every live delta, and the process-wide runner
     * records the paper-trial evidence (durably, and shared with the base-view producer
     * in MainActivity) that the Scaled Live gate requires.
     */
    private val proactiveCycle = ProactiveEvidenceRuntime.runner(
        SharedPreferencesPaperTrialEvidenceStore(application)
    )

    /** §22/§27 live path: guardrail-gated staging plus cancel and reconcile. */
    private val orderStager = OrderStager(riskEngine)
    private val liveOrders = LiveOrderCoordinator(BinanceSignedOrderPort)
    private val consecutiveRejectsBySymbol = mutableMapOf<String, Int>()
    /** Latest live L2 execution policy per symbol, produced from the streamed book. */
    private val liquidityPolicies = java.util.concurrent.ConcurrentHashMap<String, LiquidityExecutionPolicy>()
    private var userDataJob: Job? = null
    private var lastPositionCheckMs = 0L

    /**
     * §22/§27 live wiring: staging, cancels and the records they produce. The desk owns
     * the per-session order bookkeeping, so the venue path is drivable without one.
     */
    private val liveDesk = LiveOrderDesk(
        coordinator = liveOrders,
        stager = orderStager,
        hasActiveSession = { sessionManager.hasValidActiveSession() },
        credentials = { sessionManager.copyCredentials() },
        campaignsOf = { _uiState.value.campaigns },
        applyCampaign = { updated ->
            _uiState.value = _uiState.value.copy(
                campaigns = _uiState.value.campaigns.map { if (it.id == updated.id) updated else it },
                selectedCampaign = if (_uiState.value.selectedCampaign?.id == updated.id) {
                    updated
                } else {
                    _uiState.value.selectedCampaign
                }
            )
        },
        note = { campaignId, code, message -> logLiveNote(campaignId, code, message) },
        onRejectStreak = { symbol, rejects ->
            consecutiveRejectsBySymbol[symbol] =
                if (rejects > 0) (consecutiveRejectsBySymbol[symbol] ?: 0) + rejects else 0
        },
        publish = { publishLiveOrderRecords() },
        scope = viewModelScope,
        liquidityPolicyFor = { symbol -> liquidityPolicies[symbol] },
        riskEnvelopeFor = { _uiState.value.riskEnvelope },
        venueHealthFor = { _uiState.value.venueHealth }
    )

    /** Client order ids the venue holds, as last reconciled. */
    private val routedClientIds: MutableSet<String> get() = liveDesk.routedClientIds

    /** Display records for staged orders, keyed by client order id (§22). */
    private val liveOrderRecords: MutableMap<String, LiveOrderRecord> get() = liveDesk.liveOrderRecords

    /** Phase 1 (Spec §2): real OS diagnostics; no-arg constructor stays test-friendly. */
    private val diagnosticsProvider: HardwareDiagnosticsProvider? =
        runCatching { HardwareDiagnosticsProvider(application) }.getOrNull()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    /** C-102: mark advisories as already shown, so no tab shows them again. */
    fun markAdvisoriesShown(advisories: List<String>) {
        if (advisories.isEmpty()) return
        _uiState.value = _uiState.value.copy(
            shownAdvisories = _uiState.value.shownAdvisories + advisories.toSet()
        )
    }

    private var activeDeltaJob: Job? = null
    private var orderBookJob: Job? = null
    private var takerFlowJob: Job? = null
    private var liveWalletJob: Job? = null
    private var newsTickerJob: Job? = null

    /** §5 Paper wallet: cumulative realized PnL today (USD), booked at flatten events. */
    private var paperRealizedPnlUsd = 0.0

    init {
        // C-62: the persisted selection is live before the first universe load.
        selectionStore.attach(application)
        // Optional CoinGlass key from the secrets-managed environment (never persisted).
        runCatching {
            CoinGlassClient.apiKey = BuildConfig.COINGLASS_API_KEY
        }
        // C-60: the configured floor is live before the first evaluation, so no gate ever
        // runs on a default the operator has already changed in a previous session.
        Thresholds.install(thresholdStore.load())
        // C-63: restore the persisted mode, but never restore a live mode whose
        // prerequisites no longer hold — that is a silent refusal the operator cannot see.
        val restoredMode = executionModeStore.load()
        val restoredDecision = ExecutionModeGate.evaluate(
            restoredMode,
            hasActiveSession = sessionManager.hasValidActiveSession(),
            preLaunchUnlocked = proactiveCycle.preLaunchVerdict().unlocked
        )
        _uiState.value = _uiState.value.copy(
            thresholds = Thresholds.current(),
            executionMode = if (restoredDecision.allowed) restoredMode else ExecutionMode.PAPER
        )
        // C-63: a live preference that cannot be restored is not silently dropped; it is
        // recorded so the ledger explains why the desk came back in Paper.
        if (!restoredDecision.allowed && restoredMode != ExecutionMode.PAPER) {
            viewModelScope.launch {
                repository.logAction(
                    asset = "ALL",
                    campaignId = "MODE_SWITCH",
                    action = AuditLogAction.CAMPAIGN_STAGED,
                    reasonCode = "MODE_RESTORED_WITHOUT_SESSION",
                    message = "${restoredMode.displayName} could not be restored: " +
                        (restoredDecision.refusal ?: "its prerequisites are not met") +
                        " Running Paper instead."
                )
            }
        }
        // C-101: carry an installed user's workspace into the one database before the
        // audit trail is observed, so the first paint shows the history it already had.
        viewModelScope.launch {
            runCatching { WorkspaceMerge.copyOnce(application, db) }
        }
        applyStoredPaperWallet()
        loadInitialData()
        observeAuditLogs()
        observeWorkspaceSelection()
        runPreFlightDiagnostics()
        startDormantUniversePolling()
        startDiagnosticsPolling()
        startNewsTickerPolling()
    }

    /**
     * C-62: follow AlphaPulse's one selection.
     *
     * The workspace no longer mirrors two competing sources: AlphaPulse publishes the
     * coin its institutional screen selected and this engine adopts exactly that coin.
     */
    private fun observeWorkspaceSelection() {
        viewModelScope.launch {
            selectionStore.selectedSymbol.collect { symbol ->
                if (symbol.isNullOrBlank()) return@collect
                if (_uiState.value.selectedAsset?.symbol == symbol) return@collect
                adoptScreenedUniverse(symbol)
            }
        }
    }

    /**
     * AlphaPulse's final filtered coin list plus its forecast ladder, read from the
     * shared store. This replaces Crypto Trader Pro's own Binance discovery as the
     * campaign engine's universe source.
     */
    private suspend fun alphaPulseUniverseSnapshot(): UniverseSnapshot {
        val alphaDb = db
        val screened = runCatching { alphaDb.screenedCoinDao().getAllScreenedCoins() }
            .getOrDefault(emptyList())
        lastScreenedCount = screened.size
        if (screened.isEmpty()) {
            lastScreenedCount = 0
            // No AlphaPulse screen yet: show the labelled seed placeholder instead of
            // inventing a universe.
            return UniverseSnapshot(marketDataRepo.getInitialUniverse(), isLive = false)
        }
        val forecasts = runCatching {
            screened.associate { row ->
                row.symbol to alphaDb.predictionDao().getPredictionsBySymbol(row.symbol)
            }
        }.getOrDefault(emptyMap())
        forecastsBySymbol = forecasts.mapValues { (_, rows) -> universeBridge.forecastTargetsFor(rows) }
                    priceEvidenceBySymbol = forecasts.mapValues { (_, rows) ->
                universeBridge.evidenceFor(rows).map {
                    LayeredEvidenceGate.price(
                        it.horizonId, it.settled, it.hits, measuredAt = it.measuredAt
                    )
                }
            }
            _uiState.value.selectedAsset?.symbol?.let { refreshAdditiveEvidence(it) }
        val snapshot = liveProvider.universeFrom(screened, forecasts)
        // Wire Binance Futures public funding so FUNDING availability reflects a fetched
        // sample, including a legitimate 0.0 rate. Crypto Jargon is a non-blocking shadow.
        val fundingRates = runCatching {
            BinanceFuturesClient.fetchPremiumIndexes().associate { it.symbol to it.lastFundingRate }
        }.getOrDefault(emptyMap())
        val enriched = snapshot.assets.map { asset ->
            val rate = fundingRates[asset.symbol]
            if (rate != null) asset.copy(fundingRatePct = rate, fundingFetched = true) else asset
        }
        if (enriched.isNotEmpty()) liveProvider.updateLastUniverse(enriched)
        return snapshot.copy(assets = enriched, isLive = snapshot.isLive)
    }

    private fun loadInitialData() {
        // §5 Heavy Data: pull the real (or cached) universe in the background, but paint
        // the UI immediately from the offline seed so first frame is never blank.
        val initialAssets = marketDataRepo.getInitialUniverse()
        // C-62: paint and settle on the operator's coin, not on the seed's first row.
        val selectedNow = selectionStore.selectedSymbol.value
        val defaultAsset = WorkspaceSelection.resolveSymbol(selectedNow, initialAssets.map { it.symbol })
            ?.let { symbol -> initialAssets.first { it.symbol == symbol } }
            ?: initialAssets.first()

        viewModelScope.launch {
            // Fetch and record historical OI samples covering the last ~65 minutes so
            // OI Δ 1H renders immediately on first frame and coin switch.
            liveProvider.fetchAndRecordHistoricalOi(defaultAsset.symbol)
            val snapshot = runCatching { liveProvider.loadUniverseOnce { alphaPulseUniverseSnapshot() } }
                .getOrDefault(UniverseSnapshot(initialAssets, isLive = false))
            val wanted = selectionStore.selectedSymbol.value
            val chosen = if (wanted == null) {
                snapshot.assets.firstOrNull() ?: defaultAsset
            } else {
                snapshot.assets.firstOrNull { it.symbol == wanted }
            }
            // The selected coin is not in this universe yet (it is screened but has not
            // been admitted, or the universe has not loaded). Reload it rather than
            // repointing the desk at another coin.
            if (chosen == null) {
                _uiState.value = _uiState.value.copy(
                    universeStatus = UniverseProvenancePolicy.assess(
                        screenedCount = initialAssets.size,
                        provenCount = 0,
                        universeIsLive = false
                    )
                )
                adoptScreenedUniverse(wanted ?: return@launch)
                return@launch
            }
            applyUniverseAndRecompute(snapshot.assets, chosen, snapshot.isLive)
        }

        val map = structureEngine.buildLevelMap(defaultAsset)
        val candidatePaths = pathEngine.rankCandidatePaths(defaultAsset, map)
        // C-70: the offline seed is a first-frame placeholder, not an admitted universe.
        // Planning (and therefore staging and paper-filling) its rows is what traded a
        // coin the screen had never admitted, so the seed paints no boards at all.
        val initialCampaigns = emptyList<Campaign>()
        // §4: deterministic evidence even for the seed placeholder — no Random values
        // are ever painted as if they were market data.
        val initialEvidence = liveProvider.buildEvidenceFrame(defaultAsset)

        _uiState.value = _uiState.value.copy(
            assets = initialAssets,
            selectedAsset = defaultAsset,
            levelMap = map,
            paths = candidatePaths,
            campaigns = initialCampaigns,
            selectedCampaign = null,
            liveEvidence = initialEvidence,
            selectedScenario = simulationHarness.availableScenarios.first(),
            admittedSymbols = TradingAdmission.admittedSymbols(initialAssets, universeIsLive = false),
            universeStatus = UniverseProvenancePolicy.assess(
                screenedCount = initialAssets.size,
                provenCount = 0,
                universeIsLive = false
            )
        )

        // Sync with local Room persistence
        viewModelScope.launch {
            val entities = initialAssets.map {
                AssetEntity(
                    symbol = it.symbol,
                    baseAsset = it.baseAsset,
                    lastPrice = it.lastPrice,
                    priceChange24h = it.priceChange24h,
                    quoteVolume24h = it.quoteVolume24h,
                    orderBookSpreadPct = it.orderBookSpreadPct,
                    fundingRatePct = it.fundingRatePct,
                    openInterestUsd = it.openInterestUsd,
                    basisPremiumPct = it.basisPremiumPct,
                    atr5m = it.atr5m,
                    regime = it.regime.name,
                    tacticalBias = it.tacticalBias,
                    strategicBias = it.strategicBias,
                    primaryPainPath = it.primaryPainPath
                )
            }
            repository.saveAssets(entities)

            // C-71: one boot row per session, not one per recreated view model.
            if (sessionStore.claimBoot(System.currentTimeMillis())) {
                repository.logAction(
                    // C-76: a boot is a session event, not a campaign on a hard-coded coin.
                    asset = "PORTFOLIO",
                    campaignId = "SYS_BOOT",
                    action = AuditLogAction.SYSTEM_BOOT,
                    reasonCode = "SYSTEM_INITIALIZED",
                    message = "Proactive Market Structure Engine initialized in " +
                        "${_uiState.value.executionMode.displayName} mode"
                )
            }
        }

        startActiveDeltaMode(defaultAsset)
    }

    /** Applies a freshly-screened universe and recomputes analytics for the chosen symbol. */
    private suspend fun applyUniverseAndRecompute(
        universe: List<CryptoAsset>,
        chosen: CryptoAsset,
        isLive: Boolean
    ) {
        // §22: the liquidation heatmap is a staged-order precondition, so its
        // availability is probed from the persisted map rather than assumed.
        refreshHeatmapObservation(chosen.symbol)

        // §8: build the level map from real swing structure when candle history exists;
        // fall back to the ATR-offset synthesis only when no candles are available.
        val timeframes = runCatching { universeScreener.loadTimeframes(chosen.symbol) }.getOrNull()
        val map = if (timeframes != null && timeframes.candles1h.isNotEmpty()) {
            structureEngine.buildLevelMap(
                chosen,
                timeframes.candles4h,
                timeframes.candles1h,
                timeframes.candles5m
            )
        } else {
            structureEngine.buildLevelMap(chosen)
        }
        val candidatePaths = pathEngine.rankCandidatePaths(chosen, map)
        // §10: live per-coin calibration from real 1h/5m history.
        val calibration = runCatching { universeScreener.loadCalibration(chosen) }.getOrNull()
        val planned = campaignEngine.planCampaigns(
            chosen,
            map,
            candidatePaths,
            // C-95: the operator's wallet sizes the book, not an engine literal.
            envelopeUsd = CampaignBudget.envelopeFor(_uiState.value.riskEnvelope),
            calibration = calibration,
            forecasts = forecastsBySymbol[chosen.symbol].orEmpty()
        )
        viewModelScope.launch { liveProvider.fetchAndRecordHistoricalOi(chosen.symbol) }
        val evidence = liveProvider.buildEvidenceFrame(chosen)
        // Phase 4: preserve reconciled fills, then run the staging gate (§22 step 7, §36).
        // C-70: only admitted coins reach the gate; an offline seed stages nothing.
        val admitted = TradingAdmission.admittedSymbols(universe, isLive)
        val merged = mergeFillState(planned, _uiState.value.campaigns)
        val gatedCampaigns = gateAndLog(
            TradingAdmission.admitting(merged, symbolOf = { it.asset }, universe = universe, universeIsLive = isLive)
        )
        // C-62: a refresh may re-plan the book; it must not close the board the operator
        // was inspecting. The selection is kept by id, falling back to the leading board
        // only when that board no longer exists.
        val inspectedBoardId = WorkspaceSelection.keepCampaign(
            _uiState.value.selectedCampaign?.id,
            gatedCampaigns.map { it.id }
        )
        _uiState.value = _uiState.value.copy(
            assets = universe,
            selectedAsset = chosen,
            levelMap = map,
            paths = candidatePaths,
            campaigns = gatedCampaigns,
            selectedCampaign = gatedCampaigns.firstOrNull { it.id == inspectedBoardId },
            liveEvidence = evidence,
            calibration = calibration,
            isLiveUniverse = isLive,
            universeStatus = UniverseProvenancePolicy.assess(
                screenedCount = if (lastScreenedCount > 0) lastScreenedCount else universe.size,
                provenCount = admitted.size,
                universeIsLive = isLive
            ),
            admittedSymbols = admitted,
            layeredEvidence = layeredEvidenceFor(chosen.symbol)
        )
        routeLiveBoards(gatedCampaigns)
        startUserDataStreamIfNeeded()
        startActiveDeltaMode(chosen)
    }

    private fun observeAuditLogs() {
        viewModelScope.launch {
            repository.latestAuditLogs.collect { logs ->
                _uiState.value = _uiState.value.copy(auditLogs = logs)
            }
        }
        viewModelScope.launch {
            sessionManager.venueHealth.collect { health ->
                _uiState.value = _uiState.value.copy(venueHealth = health)
            }
        }
        viewModelScope.launch {
            sessionManager.isSessionActive.collect { active ->
                _uiState.value = _uiState.value.copy(isSessionActive = active)
            }
        }
    }

    /**
     * Phase 1 (Spec §2): sample real device state and mandatory-feed latency, then feed
     * the authoritative thresholds in SessionSecurityManager. Safe no-op if the provider
     * is unavailable (e.g. unit-test environments without Android framework bindings).
     */
    fun runPreFlightDiagnostics() {
        val provider = diagnosticsProvider ?: return
        if (_uiState.value.isDiagnosticsRunning) return

        _uiState.value = _uiState.value.copy(isDiagnosticsRunning = true)
        viewModelScope.launch {
            try {
                val sample = provider.sample()
                sessionManager.updateHardwareDiagnostics(
                    pingBinance = sample.binancePingMs,
                    pingCoinGlass = sample.coinglassPingMs,
                    isLowPower = sample.isLowPowerMode,
                    isThrottled = sample.isThermallyThrottled,
                    availableRamMb = sample.availableRamMb
                )
                _uiState.value = _uiState.value.copy(
                    isDiagnosticsRunning = false,
                    hasLiveDiagnostics = true
                )
                repository.logAction(
                    asset = "PORTFOLIO",
                    campaignId = "SYS_DIAGNOSTICS",
                    action = AuditLogAction.SYSTEM_DIAGNOSTICS,
                    reasonCode = if (sessionManager.venueHealth.value.isHealthy)
                        "PREFLIGHT_PASSED" else "PREFLIGHT_GUARDRAIL_TRIPPED",
                    message = "Pre-flight diagnostics: Binance ${sample.binancePingMs}ms, CoinGlass ${sample.coinglassPingMs}ms, " +
                        "RAM ${sample.availableRamMb}MB, battery ${sample.batteryLevelPct}%"
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isDiagnosticsRunning = false)
                repository.logAction(
                    asset = "PORTFOLIO",
                    campaignId = "SYS_DIAGNOSTICS",
                    action = AuditLogAction.SYSTEM_DIAGNOSTICS,
                    reasonCode = "PREFLIGHT_ERROR",
                    message = "Pre-flight diagnostics failed: ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    fun selectAsset(symbol: String) {
        val asset = _uiState.value.assets.find { it.symbol == symbol } ?: return
        val map = structureEngine.buildLevelMap(asset)
        val candidatePaths = pathEngine.rankCandidatePaths(asset, map)
        val planned = campaignEngine.planCampaigns(
            asset,
            map,
            candidatePaths,
            // C-95: the operator's wallet sizes the book, not an engine literal.
            envelopeUsd = CampaignBudget.envelopeFor(_uiState.value.riskEnvelope),
            forecasts = forecastsBySymbol[asset.symbol].orEmpty()
        )
        val evidence = liveProvider.buildEvidenceFrame(asset)
        // C-70: a seed row is inspectable but never staged.
        val gatedPlanned = gateAndLog(
            TradingAdmission.admitting(
                items = mergeFillState(planned, _uiState.value.campaigns),
                symbolOf = { it.asset },
                universe = _uiState.value.assets,
                universeIsLive = _uiState.value.isLiveUniverse
            )
        )

        // C-62: the engine's own selection is a selection too, recorded in the one store.
        selectionStore.select(asset.symbol)

        _uiState.value = _uiState.value.copy(
            selectedAsset = asset,
            levelMap = map,
            paths = candidatePaths,
            campaigns = gatedPlanned,
            selectedCampaign = gatedPlanned.firstOrNull(),
            liveEvidence = evidence,
            newsTickerText = ""
        )

        startActiveDeltaMode(asset)
        viewModelScope.launch { liveProvider.fetchAndRecordHistoricalOi(asset.symbol) }

        // Phase 3 (§8/§10): upgrade to the candle-driven level map + coin calibration
        // once loaded; the synchronous paint above keeps first response instant.
        viewModelScope.launch {
            if (_uiState.value.selectedAsset?.symbol == asset.symbol) {
                applyUniverseAndRecompute(_uiState.value.assets, asset, _uiState.value.isLiveUniverse)
            }
        }

        viewModelScope.launch {
            repository.logAction(
                asset = asset.symbol,
                campaignId = "ACTIVE_SWITCH",
                action = AuditLogAction.CAMPAIGN_STAGED,
                reasonCode = "SYMBOL_SELECTED",
                message = "Active delta stream routed to ${asset.symbol} (Regime: ${asset.regime.label})"
            )
        }
    }

    /**
     * §72 / C-22: adopt the coin AlphaPulse's institutional screen selected.
     *
     * AlphaPulse is the workspace's only coin selector, so the campaign engine must
     * follow it. A coin already in the current universe is a plain selection; one the
     * engine has not seen yet means the screened universe moved on, so this reloads it
     * from the same store the campaign universe comes from and adopts the coin only if
     * the screen actually admitted it — a symbol with no screened row is never invented.
     */
    fun adoptScreenedUniverse(symbol: String, activeCoins: List<ScreenedCoin> = emptyList()) {
        if (symbol.isBlank()) return
        selectionStore.select(symbol)
        if (_uiState.value.assets.any { it.symbol == symbol }) {
            selectAsset(symbol)
            return
        }
        viewModelScope.launch {
            val snapshot = runCatching { alphaPulseUniverseSnapshot() }.getOrNull() ?: return@launch
            // C-58: an unproven coin is absent from the campaign universe, but the operator
            // selected it and C-22 makes that selection the workspace's coin. It is still a
            // real screened row, so it is inspected with its boards held rather than
            // silently replaced by another coin.
            val chosen = snapshot.assets.find { it.symbol == symbol }
                ?: activeCoinAsset(symbol, activeCoins)
                ?: inspectedAssetFor(symbol)
                ?: return@launch
            if (_uiState.value.selectedAsset?.symbol == symbol) return@launch
            viewModelScope.launch { liveProvider.fetchAndRecordHistoricalOi(symbol) }
            val assets = if (snapshot.assets.any { it.symbol == symbol }) snapshot.assets else snapshot.assets + chosen
            applyUniverseAndRecompute(assets, chosen, snapshot.isLive)
        }
    }

    /**
     * The inspected coin as the engine's asset shape, even when C-58 has withheld it from
     * the campaign universe.
     *
     * Removing an unproven coin from the *campaign* universe must not make it
     * un-inspectable: the AlphaPulse screen is the only selector (C-22), and the guardrail
     * tab has to be able to say which of its layers are still waiting. Built from the same
     * screen row and prediction ladder the universe bridge reads, so nothing is invented.
     */
    private fun activeCoinAsset(symbol: String, activeCoins: List<ScreenedCoin>): CryptoAsset? {
        val coin = activeCoins.find { it.symbol == symbol } ?: return null
        val entity = ScreenedCoinEntity(
            symbol = coin.symbol,
            lastPrice = coin.lastPrice,
            highPrice = coin.highPrice,
            lowPrice = coin.lowPrice,
            openPrice = coin.openPrice,
            volume = coin.volume,
            realTakerBuyRatio = coin.realTakerBuyRatio,
            displacement = coin.displacement,
            exactOI = coin.exactOI,
            volToOiRatio = coin.volToOiRatio,
            priceChangePercent = coin.priceChangePercent,
            calmarRatio = coin.calmarRatio,
            sharpeRatio = coin.sharpeRatio,
            annualizedVol = coin.annualizedVol,
            maxDrawdown = coin.maxDrawdown,
            daysPassedAll = coin.daysPassedAll,
            passedTodayAll = coin.passedTodayAll,
            passed10DRule = coin.passed10DRule,
            filter1Passed = coin.filter1.passed,
            filter1Val = coin.filter1.valueStr,
            filter2Passed = coin.filter2.passed,
            filter2Val = coin.filter2.valueStr,
            filter3Passed = coin.filter3.passed,
            filter3Val = coin.filter3.valueStr,
            filter4Passed = coin.filter4.passed,
            filter4Val = coin.filter4.valueStr,
            rank = 0,
            firstAdmittedAtMillis = coin.firstAdmittedAtMillis
        )
        return universeBridge.toCryptoAsset(entity, emptyList())
    }

    private suspend fun inspectedAssetFor(symbol: String): CryptoAsset? {
        val alphaDb = AlphaDatabase.getDatabase(getApplication())
        val entity = runCatching { alphaDb.screenedCoinDao().getAllScreenedCoins() }
            .getOrDefault(emptyList())
            .find { it.symbol == symbol } ?: return null
        val predictions = runCatching { alphaDb.predictionDao().getPredictionsBySymbol(symbol) }
            .getOrDefault(emptyList())
        return universeBridge.toCryptoAsset(entity, predictions)
    }

    /** §5 Dormant Polling: refresh the screener universe on a light REST cadence. */
    private fun startDormantUniversePolling() {
        dormantPollingJob?.cancel()
        dormantPollingJob = viewModelScope.launch {
            liveProvider.dormantUniversePolling(load = { alphaPulseUniverseSnapshot() }).collect { snapshot ->
                // C-22/C-58: a refresh may update the inspected coin, never replace it.
                // The old `?: snapshot.assets.firstOrNull()` fallback is what swapped the
                // operator's USDBRLUSDT for SOLUSDT on the next poll once unproven coins
                // stopped entering the campaign universe.
                val chosen = UniverseSelection.keepInspected(_uiState.value.selectedAsset, snapshot.assets)
                if (chosen != null) {
                    applyUniverseAndRecompute(snapshot.assets, chosen, snapshot.isLive)
                }
            }
        }
    }

    private var dormantPollingJob: Job? = null

    /**
     * v1.1.9: refresh the active coin's live news ticker for the shared header.
     * The AlphaPulse base screen already runs this loop for its own header; the VIP
     * workspace mounts the same header, so the workspace state carries the same text.
     */
    private fun startNewsTickerPolling() {
        newsTickerJob?.cancel()
        newsTickerJob = viewModelScope.launch {
            delay(2_000)
            while (isActive) {
                val symbol = _uiState.value.selectedAsset?.symbol
                if (!symbol.isNullOrBlank()) {
                    val text = runCatching { NewsTickerFetcher.fetchTicker(symbol) }.getOrDefault("")
                    if (_uiState.value.selectedAsset?.symbol == symbol) {
                        _uiState.value = _uiState.value.copy(newsTickerText = text)
                    }
                }
                delay(AdaptiveConfig.NEWS_TICKER_REFRESH_MS)
            }
        }
    }

    fun selectCampaign(campaign: Campaign) {        _uiState.value = _uiState.value.copy(selectedCampaign = campaign)
    }

    fun dismissLiveModeGate() {
        _uiState.value = _uiState.value.copy(isLiveModeBlocked = false, modeRefusal = null)
    }

    /**
     * §38: the durable-evidence verdict [gateAndLog] hands to `gateStaging`.
     *
     * Exposed because Scaled Live is a decision surface, not a hidden side effect:
     * the auto-trader screen and its BDD scenario read the exact object the staging
     * call uses instead of constructing a second verdict from the same fields.
     */
    fun preLaunchVerdict(): PreLaunchVerdict = proactiveCycle.preLaunchVerdict()

    /**
     * §38: run the shipped staging gate over [campaigns] in the current mode, exactly
     * as the live delta loop does. This is the single path from persisted paper
     * evidence to Scaled Live routing.
     */
    fun stageCampaigns(campaigns: List<Campaign>): List<Campaign> = gateAndLog(campaigns)

    fun setExecutionMode(mode: ExecutionMode) {
        val isLiveMode = mode == ExecutionMode.CAPPED_LIVE || mode == ExecutionMode.SCALED_LIVE
        // §36/§38: one gate decides and one sentence explains. The refusal used to be
        // stored in `isLiveModeBlocked` and never rendered, so every mode but Paper
        // looked like it did nothing.
        val preLaunch = preLaunchVerdict()
        val decision = ExecutionModeGate.evaluate(
            mode = mode,
            hasActiveSession = sessionManager.hasValidActiveSession(),
            preLaunchUnlocked = preLaunch.unlocked
        )
        // The plan asks the Scaled refusal to name the exact unmet §38 criteria, not just
        // the name of the gate; the verdict already formats them.
        val refusal = if (mode == ExecutionMode.SCALED_LIVE &&
            !decision.allowed &&
            sessionManager.hasValidActiveSession()
        ) {
            "${decision.refusal} ${preLaunch.summary}"
        } else {
            decision.refusal
        }
        if (!decision.allowed) {
            _uiState.value = _uiState.value.copy(
                isLiveModeBlocked = true,
                modeRefusal = refusal
            )
            viewModelScope.launch {
                repository.logAction(
                    asset = _uiState.value.selectedAsset?.symbol ?: "ALL",
                    campaignId = "MODE_SWITCH",
                    action = AuditLogAction.CAMPAIGN_STAGED,
                    reasonCode = "LIVE_MODE_GATE",
                    message = refusal ?: "${mode.displayName} is not available"
                )
            }
            return
        }
        // C-63: a mode that was accepted is a setting, not a process variable.
        executionModeStore.save(mode)
        _uiState.value = _uiState.value.copy(
            executionMode = mode,
            isLiveModeBlocked = false,
            modeRefusal = null
        )
        if (isLiveMode) startLiveWalletPolling()
        viewModelScope.launch {
            repository.logAction(
                asset = _uiState.value.selectedAsset?.symbol ?: "ALL",
                campaignId = "MODE_SWITCH",
                action = AuditLogAction.CAMPAIGN_STAGED,
                reasonCode = "MODE_CHANGED",
                message = "Operational mode changed to ${mode.displayName}"
            )
            // §36: re-gate boards under the new mode and adjust live plumbing.
            val regated = gateAndLog(_uiState.value.campaigns)
            _uiState.value = _uiState.value.copy(campaigns = regated)
            if (mode == ExecutionMode.CAPPED_LIVE || mode == ExecutionMode.SCALED_LIVE) {
                routeLiveBoards(regated)
                startUserDataStreamIfNeeded()
            } else {
                liveDesk.cancelPending(reason = "Operational mode changed to ${mode.displayName}")
                userDataJob?.cancel()
                userDataJob = null
            }
        }
    }

    fun toggleKillSwitch() {
        val current = _uiState.value.riskEnvelope.isKillSwitchEngaged
        val updated = !current
        _uiState.value = _uiState.value.copy(
            riskEnvelope = _uiState.value.riskEnvelope.copy(isKillSwitchEngaged = updated),
            campaigns = if (updated) {
                // Flatten and suppress all active campaigns. §5 Paper mode: the kill
                // switch also closes open paper positions at the last traded price.
                val flattenPrice = _uiState.value.selectedAsset?.lastPrice ?: 0.0
                _uiState.value.campaigns.map { c ->
                    // §22/§27: engagement halts staging, so no slice may keep reading as
                    // resting — the venue sweep below cancels every order that exists.
                    var flattened = c.copy(
                        status = CampaignState.CANCELLED,
                        entryLadder = c.entryLadder.map { it.copy(isResting = false) }
                    )
                    if (_uiState.value.executionMode == ExecutionMode.PAPER &&
                        c.entryLadder.any { slice -> slice.isFilled }
                    ) {
                        paperRealizedPnlUsd += PaperPnl.realizedPnlAtFlatten(c, flattenPrice)
                        proactiveCycle.recordCompletedPaperTrade()
                        flattened = flattened.copy(
                            entryLadder = c.entryLadder.map { slice ->
                                slice.copy(isFilled = false, isResting = false)
                            }
                        )
                    }
                    flattened
                }
            } else _uiState.value.campaigns
        )
        if (updated) {
            // Purge DEFERRED timers before any venue cancel so no timer can fire into the kill.
            liveDesk.cancelPending(reason = "Kill-Switch engaged")
            // §22/§27: engagement is not just local — pull every venue order too, and
            // record what each cancel did, so no board keeps claiming an order rests.
            viewModelScope.launch {
                val creds = sessionManager.copyCredentials()
                if (creds != null) {
                    try {
                        for (asset in _uiState.value.campaigns.map { it.asset }.distinct()) {
                            val ids = routedClientIds.filter { it.startsWith(asset) }
                            if (ids.isNotEmpty()) {
                                liveOrderRecords.putAll(
                                    LiveOrderViewState.cancelAll(
                                        coordinator = liveOrders,
                                        symbol = asset,
                                        clientOrderIds = ids,
                                        apiKey = creds.first,
                                        secret = creds.second
                                    )
                                )
                            }
                            // Anything we did not stage ourselves still leaves the book.
                            liveOrders.cancelSymbol(asset, creds.first, creds.second)
                        }
                    } finally {
                        Arrays.fill(creds.first, '\u0000')
                        Arrays.fill(creds.second, '\u0000')
                    }
                }
                userDataJob?.cancel()
                userDataJob = null
                routedClientIds.clear()
                publishLiveOrderRecords()
            }
        }

        viewModelScope.launch {
            repository.logAction(
                asset = "PORTFOLIO",
                campaignId = "GLOBAL_KILL",
                action = AuditLogAction.EMERGENCY_KILL,
                reasonCode = if (updated) "KILL_SWITCH_ENGAGED" else "KILL_SWITCH_RESET",
                message = if (updated) "EMERGENCY KILL-SWITCH ENGAGED. All resting orders cancelled & staging halted."
                else "Kill-Switch disengaged. Normal supervisor rules restored."
            )
        }
    }

    fun triggerSoftCancel(campaignId: String) {
        val currentCampaigns = _uiState.value.campaigns.toMutableList()
        val index = currentCampaigns.indexOfFirst { it.id == campaignId }
        if (index != -1) {
            val c = currentCampaigns[index]
            val updated = c.copy(
                status = CampaignState.CANCELLED,
                entryLadder = c.entryLadder.map { it.copy(isResting = false) },
                invalidationScore = maxOf(48, c.invalidationScore)
            )
            currentCampaigns[index] = updated
            _uiState.value = _uiState.value.copy(
                campaigns = currentCampaigns,
                selectedCampaign = if (_uiState.value.selectedCampaign?.id == campaignId) updated else _uiState.value.selectedCampaign
            )

            viewModelScope.launch { cancelStagedOrders(c) }
            viewModelScope.launch {
                repository.logAction(
                    asset = c.asset,
                    campaignId = c.id,
                    action = AuditLogAction.SOFT_CANCEL,
                    reasonCode = "OPERATOR_SOFT_CANCEL",
                    message = "Unfilled resting slices cancelled for ${c.family.displayName} (Soft threshold hit)"
                )
            }
        }
    }

    fun triggerHardFlatten(campaignId: String) {
        val currentCampaigns = _uiState.value.campaigns.toMutableList()
        val index = currentCampaigns.indexOfFirst { it.id == campaignId }
        if (index != -1) {
            val c = currentCampaigns[index]
            // §5 Paper mode: an operator flatten closes the paper position — book
            // realized PnL at the hard stop before the fills are cleared below.
            if (_uiState.value.executionMode == ExecutionMode.PAPER &&
                c.entryLadder.any { it.isFilled }
            ) {
                val realized = PaperPnl.realizedPnlAtFlatten(c, c.stopLogic.hardStopPrice)
                paperRealizedPnlUsd += realized
                proactiveCycle.recordCompletedPaperTrade()
                viewModelScope.launch {
                    repository.logAction(
                        asset = c.asset,
                        campaignId = c.id,
                        action = AuditLogAction.HARD_FLATTEN,
                        reasonCode = "PAPER_FLATTEN",
                        message = "${c.family.displayName}: operator flatten booked realized PnL $${"%.2f".format(realized)}"
                    )
                }
            }
            val updated = c.copy(
                status = CampaignState.CANCELLED,
                entryLadder = c.entryLadder.map { it.copy(isResting = false, isFilled = false) },
                invalidationScore = 85,
                cooldownUntilTs = invalidationEngine.cooldownDeadline(System.currentTimeMillis())
            )
            liveDesk.cancelPending(campaignId = campaignId, reason = "Hard flatten ${c.family.displayName}")
            currentCampaigns[index] = updated
            _uiState.value = _uiState.value.copy(
                campaigns = currentCampaigns,
                selectedCampaign = if (_uiState.value.selectedCampaign?.id == campaignId) updated else _uiState.value.selectedCampaign
            )

            viewModelScope.launch {
                repository.logAction(
                    asset = c.asset,
                    campaignId = c.id,
                    action = AuditLogAction.HARD_FLATTEN,
                    reasonCode = "OPERATOR_HARD_FLATTEN",
                    message = "Campaign ${c.family.displayName} flattened immediately. Cooldown lockout armed (15m)."
                )
            }
        }
    }

    fun openManualOverrideDialog(campaign: Campaign) {
        _uiState.value = _uiState.value.copy(
            selectedCampaign = campaign,
            isOverrideDialogOpen = true,
            overrideWarnings = emptyList()
        )
    }

    fun closeManualOverrideDialog() {
        _uiState.value = _uiState.value.copy(
            isOverrideDialogOpen = false,
            overrideWarnings = emptyList()
        )
    }

    fun applyManualOverride(campaignId: String, newStopPrice: Double, newSizeBudget: Double) {
        val c = _uiState.value.campaigns.find { it.id == campaignId } ?: return

        // Evaluate guardrails
        val warnings = riskEngine.checkManualOverrideGuardrails(
            engineCalculatedStop = c.stopLogic.hardStopPrice,
            userStopPrice = newStopPrice,
            isLong = c.isLong,
            engineCalculatedSize = c.sizeBudgetUsd,
            userSizeBudget = newSizeBudget
        )

        val updated = c.copy(
            sizeBudgetUsd = newSizeBudget,
            stopLogic = c.stopLogic.copy(hardStopPrice = newStopPrice)
        )

        val updatedCampaigns = _uiState.value.campaigns.map { if (it.id == campaignId) updated else it }

        _uiState.value = _uiState.value.copy(
            campaigns = updatedCampaigns,
            selectedCampaign = updated,
            overrideWarnings = warnings,
            isOverrideDialogOpen = warnings.isNotEmpty() // keep open if persistent warnings need displaying
        )

        viewModelScope.launch {
            repository.logAction(
                asset = c.asset,
                campaignId = c.id,
                action = AuditLogAction.MANUAL_OVERRIDE,
                reasonCode = if (warnings.isNotEmpty()) "GUARDRAIL_OVERRIDE_WARNED" else "OVERRIDE_ACCEPTED",
                message = "Parameters manually overridden for ${c.family.displayName}: Stop=$newStopPrice, Size=$$newSizeBudget. Warnings: ${warnings.size}"
            )
        }
    }

    fun openOrphanedOrderWarning() {
        _uiState.value = _uiState.value.copy(isOrphanedOrderWarningOpen = true)
    }

    fun dismissOrphanedOrderWarning() {
        _uiState.value = _uiState.value.copy(isOrphanedOrderWarningOpen = false)
        // §38: an intercept that was dismissed without warning or wiping is tested,
        // but it cannot be credited toward the pre-launch gate.
        proactiveCycle.recordMinimizeEvent(warnedAndWiped = false)
    }

    fun acknowledgeOrphanedOrderWarning() {
        _uiState.value = _uiState.value.copy(isOrphanedOrderWarningOpen = false)
        liveDesk.cancelPending(reason = "Suspension wipe")
        // Suspension wipe: immediately wipe API keys from RAM
        sessionManager.terminateSessionAndWipeRam()
        proactiveCycle.recordMinimizeEvent(warnedAndWiped = true)
        viewModelScope.launch {
            repository.logAction(
                asset = _uiState.value.selectedAsset?.symbol ?: "PORTFOLIO",
                campaignId = "SYS_SECURITY",
                action = AuditLogAction.ORPHANED_ALERT,
                reasonCode = "SUSPENSION_WIPE",
                message = "App lifecycle suspended. API keys securely wiped from RAM per Zero-Persistence mandate."
            )
        }
    }

    /**
     * Phase 1 (Spec §3 Orphaned Order OS Intercept): invoked by MainActivity's lifecycle
     * observer when the app is leaving the foreground with live API credentials.
     *
     * Decision logic is delegated to [OrphanInterceptPolicy] (pure, unit-tested):
     *  - No active session → nothing to orphan; no action.
     *  - Session active but no resting orders → wipe keys immediately (§3 suspension policy).
     *  - Session active with resting orders → full-screen intercept is mandatory.
     */
    fun onAppBackgrounded() {
        when (
            OrphanInterceptPolicy.decide(
                hasActiveSession = sessionManager.hasValidActiveSession(),
                hasRestingOrders = OrphanInterceptPolicy.hasRestingOrLiveOrders(_uiState.value.campaigns)
            )
        ) {
            OrphanInterceptDecision.SHOW_INTERCEPT -> openOrphanedOrderWarning()
            OrphanInterceptDecision.WIPE_ONLY -> {
                liveDesk.cancelPending(reason = "App backgrounded")
                sessionManager.terminateSessionAndWipeRam()
                // §38: RAM was wiped, but no intercept warned the operator.
                proactiveCycle.recordMinimizeEvent(warnedAndWiped = false)
                viewModelScope.launch {
                    repository.logAction(
                        asset = "PORTFOLIO",
                        campaignId = "SYS_SECURITY",
                        action = AuditLogAction.ORPHANED_ALERT,
                        reasonCode = "SUSPENSION_WIPE",
                        message = "App backgrounded without resting orders. Session keys wiped from RAM."
                    )
                }
            }
            OrphanInterceptDecision.NO_ACTION -> Unit
        }
    }

    fun startApiSession(key: String, secret: String) {
        sessionManager.startSession(key, secret)
        // Real Binance wallet becomes visible as soon as a session is unlocked.
        startLiveWalletPolling()
        viewModelScope.launch {
            repository.logAction(
                asset = "PORTFOLIO",
                campaignId = "AUTH_SESSION",
                action = AuditLogAction.CAMPAIGN_STAGED,
                reasonCode = "SESSION_STARTED",
                message = "Encrypted in-memory trade session unlocked. Zero disk persistence confirmed."
            )
        }
    }

    fun terminateApiSession() {
        liveDesk.cancelPending(reason = "API session terminated")
        liveWalletJob?.cancel()
        liveWalletJob = null
        sessionManager.terminateSessionAndWipeRam()
        _uiState.value = _uiState.value.copy(liveWalletUsd = null)
        viewModelScope.launch {
            repository.logAction(
                asset = "PORTFOLIO",
                campaignId = "AUTH_SESSION",
                action = AuditLogAction.CAMPAIGN_STAGED,
                reasonCode = "SESSION_TERMINATED",
                message = "API credentials expunged from memory."
            )
        }
    }

    /**
     * §37: scenario runs are derived from real candle history through the deterministic
     * ReplayEngine — never from invented literals. When persisted history is
     * insufficient the run degrades to the scenario's documented posture and says so;
     * it never fabricates a live reading.
     */
    fun runSimulationScenario(scenario: SimulationScenario) {
        if (_uiState.value.isReplayRunning) return
        _uiState.value = _uiState.value.copy(selectedScenario = scenario, isReplayRunning = true)
        viewModelScope.launch {
            try {
                val asset = _uiState.value.selectedAsset
                val candles = asset?.let {
                    runCatching { universeScreener.loadTimeframes(it.symbol).candles1h }.getOrDefault(emptyList())
                }.orEmpty()
                val hadHistory = asset != null && candles.size >= MIN_SCENARIO_CANDLES
                val coin = asset?.symbol ?: "no coin selected"
                val replayResult = if (hadHistory && asset != null) {
                    val calibration = runCatching { universeScreener.loadCalibration(asset) }.getOrNull()
                    replayEngine.replay(
                        asset = asset,
                        candles = candles,
                        fundingRatePct = asset.fundingRatePct,
                        spreadPct = asset.orderBookSpreadPct,
                        calibration = calibration,
                        // C-80: the card's scenario conditions the run, so two scenarios
                        // over the same candles cannot report the same measurement.
                        seed = simulationHarness.seedFor(scenario.id),
                        envelopeUsd = CampaignBudget.envelopeFor(_uiState.value.riskEnvelope)
                    )
                } else {
                    null
                }
                // §37 honest degradation: no persisted history → no invented numbers.
                // The audit trail records exactly why the metrics stay neutral.
                val metrics = replayResult?.metrics ?: BacktestMetrics()
                val scenarioNotice = if (hadHistory) null else {
                    ReplayPresentation.notice(
                        symbol = asset?.symbol ?: scenario.id,
                        insufficientHistory = true,
                        candleCount = candles.size,
                        minimumCandles = MIN_SCENARIO_CANDLES,
                        symbolAdmitted = true
                    )
                }
                // v1.1.4: a completed stress-test replay feeds the same benchmark block as
                // Replay History, so Replay ✓ and KEY PERFORMANCE OUTPUTS stay in sync.
                _uiState.value = _uiState.value.copy(
                    backtestMetrics = metrics,
                    lastReplay = replayResult,
                    replayProvenance = if (replayResult != null && asset != null) {
                        ReplayProvenance(
                            symbol = asset.symbol,
                            candleCount = candles.size,
                            measuredAtMs = System.currentTimeMillis()
                        )
                    } else {
                        null
                    },
                    isReplayRunning = false,
                    replayNotice = scenarioNotice
                )
                repository.logAction(
                    asset = _uiState.value.selectedAsset?.symbol ?: "SIMULATION",
                    campaignId = scenario.id,
                    action = AuditLogAction.CAMPAIGN_STAGED,
                    reasonCode = if (hadHistory) "SCENARIO_EXECUTED" else "SCENARIO_DEGRADED",
                    message = if (hadHistory) {
                            "Scenario replayed over ${candles.size} persisted 1h candles for $coin: ${scenario.name}. " +
                                "Captured move: ${metrics.capturedMoveBeforeConfirmationPct}%"
                        } else {
                            "Scenario ${scenario.name} had insufficient candle history " +
                                "(${candles.size} < $MIN_SCENARIO_CANDLES); metrics stayed neutral " +
                                "instead of inventing numbers (§37)"
                        }
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isReplayRunning = false)
                logLiveNote(
                    scenario.id,
                    "SCENARIO_FAILED",
                    "Scenario replay failed: ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    /**
     * §2/§33: hardware + mandatory-feed latency are re-sampled on a fixed cadence so
     * stale-feed, latency, RAM, thermal and low-power guardrails always act on live
     * health instead of a startup-only snapshot. feedStaleness is derived from the
     * latest probes inside SessionSecurityManager.
     */
    private fun startDiagnosticsPolling() {
        viewModelScope.launch {
            while (true) {
                delay(DIAGNOSTICS_RE_SAMPLE_MS)
                runPreFlightDiagnostics()
            }
        }
    }

    private fun startActiveDeltaMode(asset: CryptoAsset) {
        activeDeltaJob?.cancel()
        orderBookJob?.cancel()
        takerFlowJob?.cancel()

        // 1. Live price and micro-delta updates (real WS with simulated fallback)
        activeDeltaJob = viewModelScope.launch {
            liveProvider.activeDeltaStream(asset).collect { updatedAsset ->
              try {
                val previousCampaigns = _uiState.value.campaigns
                val currentLevelMap = _uiState.value.levelMap ?: structureEngine.buildLevelMap(updatedAsset)
                val recentTrades = _uiState.value.takerTrades
                val liveTakerBuyRatio = if (recentTrades.isNotEmpty()) {
                    recentTrades.count { !it.isBuyerMaker }.toDouble() / recentTrades.size.toDouble()
                } else null
                val evidence = liveProvider.buildEvidenceFrame(updatedAsset, takerBuyRatio = liveTakerBuyRatio)

                // C-57: the inspected coin's pattern and strategy layers are recomputed
                // on the evaluation cycle, which is also the cadence their ledgers move on.
                refreshAdditiveEvidence(updatedAsset.symbol)

                // §31/§25: the automation loop owns the monitoring cadences (score,
                // survival, capital routing). The base app still plans and risk-gates
                // its own boards, so the loop is asked not to append new campaigns.
                val loopFrame = ProactiveLoopFrame(
                    nowMillis = System.currentTimeMillis(),
                    asset = updatedAsset,
                    levelMap = currentLevelMap,
                    paths = _uiState.value.paths,
                    evidence = evidence,
                    campaigns = previousCampaigns,
                    envelope = _uiState.value.riskEnvelope,
                    venueHealth = _uiState.value.venueHealth,
                    mode = _uiState.value.executionMode,
                    hasActiveSession = sessionManager.hasValidActiveSession(),
                    oneMinuteCandleClosed = true,
                    fiveMinuteCandleClosed = true,
                    allowNewStaging = false,
                    stagingPrecondition = stagingPreconditionFor(updatedAsset.symbol)
                )
                val loopResult = proactiveCycle.run(
                    loopFrame,
                    paperMode = _uiState.value.executionMode == ExecutionMode.PAPER
                )
                logLoopActions(previousCampaigns, loopResult)

                // Run live invalidation evaluations across all staged/active campaigns
                val updatedCampaigns = loopResult.campaigns.map { campaign ->
                    val result = invalidationEngine.evaluateCampaign(
                        campaign,
                        updatedAsset,
                        evidence,
                        currentLevelMap
                    )
                    if (result.triggerAction != InvalidationAction.NO_ACTION) {
                        // §71/C-22: every invalidation decision writes the 25-field ledger.
                        persistProactiveAudit(
                            result.updatedCampaign,
                            updatedAsset,
                            result.triggerAction
                        )
                        repository.logAction(
                            asset = updatedAsset.symbol,
                            campaignId = campaign.id,
                            action = if (result.triggerAction == InvalidationAction.HARD_FLATTEN_COOLDOWN)
                                AuditLogAction.HARD_FLATTEN else AuditLogAction.SOFT_CANCEL,
                            reasonCode = result.triggerAction.name,
                            message = "${campaign.family.displayName}: ${result.primaryReason}"
                        )
                    }
                    result.updatedCampaign
                }

                // §36 Paper mode: internal fill simulation of resting slices vs live price.
                var working = updatedCampaigns
                if (_uiState.value.executionMode == ExecutionMode.PAPER) {
                    val paperUniverse = _uiState.value.assets
                    val paperUniverseIsLive = _uiState.value.isLiveUniverse
                    working = working.map { c ->
                        // C-70: never simulate a fill for a coin the screen has not admitted.
                        if (!TradingAdmission.admits(c.asset, paperUniverse, paperUniverseIsLive)) {
                            return@map c
                        }
                        val filled = executionEngine.simulatePaperFills(c, updatedAsset.lastPrice)
                        if (filled != c) {
                            repository.logAction(
                                asset = c.asset,
                                campaignId = c.id,
                                action = AuditLogAction.SLICE_FILLED,
                                reasonCode = "PAPER_FILL",
                                message = "${c.family.displayName}: slice filled internally at ${updatedAsset.lastPrice}"
                            )
                        }
                        filled
                    }

                    // §5 Paper wallet accounting: a board that just went CANCELLED while
                    // still holding fills was hard-flattened by the invalidation engine —
                    // book realized PnL at the hard stop and release its exposure. The
                    // realized R total feeds the daily-loss stop (currentRealizedLossR).
                    working = working.map { c ->
                        val before = previousCampaigns.find { it.id == c.id }
                        val hadFills = before?.entryLadder?.any { it.isFilled } == true
                        if (hadFills && c.status == CampaignState.CANCELLED &&
                            c.entryLadder.any { it.isFilled }
                        ) {
                            val realized = PaperPnl.realizedPnlAtFlatten(c, c.stopLogic.hardStopPrice)
                            paperRealizedPnlUsd += realized
                            proactiveCycle.recordCompletedPaperTrade()
                            repository.logAction(
                                asset = c.asset,
                                campaignId = c.id,
                                action = AuditLogAction.HARD_FLATTEN,
                                reasonCode = "PAPER_FLATTEN",
                                message = "${c.family.displayName}: paper position flattened at stop ${c.stopLogic.hardStopPrice}; realized PnL $${"%.2f".format(realized)}"
                            )
                            c.copy(entryLadder = c.entryLadder.map { it.copy(isFilled = false, isResting = false) })
                        } else c
                    }
                }

                // §26 Board promotion: a dead primary upgrades healthy secondaries.
                val primaryDied = previousCampaigns.any { prior ->
                    prior.role == BoardRole.PRIMARY &&
                        prior.status != CampaignState.CANCELLED &&
                        working.find { it.id == prior.id }?.status == CampaignState.CANCELLED
                }
                if (primaryDied) {
                    working = working.map { c ->
                        val promoted = invalidationEngine.checkBoardPromotion(c, isPrimaryDead = true)
                        if (promoted != c) {
                            repository.logAction(
                                asset = c.asset,
                                campaignId = c.id,
                                action = AuditLogAction.BOARD_PROMOTED,
                                reasonCode = "SECONDARY_PROMOTED",
                                message = "${c.family.displayName} promoted to Primary after primary board decayed"
                            )
                        }
                        promoted
                    }
                }

                // §26 Rearm: cooldown lapsed and the level still exists -> re-arm.
                val envelopeAllowsRearm = !_uiState.value.riskEnvelope.isKillSwitchEngaged &&
                    !_uiState.value.riskEnvelope.isDailyLossExceeded
                if (envelopeAllowsRearm) {
                    working = working.map { c ->
                        val rearm = invalidationEngine.evaluateRearm(c, currentLevelMap, updatedAsset)
                        if (rearm.triggerAction == InvalidationAction.REARM_CAMPAIGN) {
                            repository.logAction(
                                asset = c.asset,
                                campaignId = c.id,
                                action = AuditLogAction.CAMPAIGN_STAGED,
                                reasonCode = "REARM_CAMPAIGN",
                                message = "${c.family.displayName}: ${rearm.primaryReason}"
                            )
                        }
                        rearm.updatedCampaign
                    }
                }

                // §28 Mirror activation: a hard-invalidated board wakes its suppressed mirror.
                working = working.map { c ->
                    val mirrorId = c.mirrorCampaignId ?: return@map c
                    val mirror = working.find { it.id == mirrorId } ?: return@map c
                    val activated = invalidationEngine.activateMirrorOnTrap(c, mirror) ?: return@map c
                    repository.logAction(
                        asset = activated.asset,
                        campaignId = activated.id,
                        action = AuditLogAction.DEFENSIVE_SCALED,
                        reasonCode = "MIRROR_ACTIVATED",
                        message = "${activated.family.displayName} activated defensively after mirror hard invalidation"
                    )
                    activated
                }

                val worstCaseR = riskEngine.computeWorstCaseStopOutR(
                    working,
                    _uiState.value.riskEnvelope.accountEquityUsd
                )

                // §5 Paper wallet: exposure + PnL derived from the actual ladder fills
                // (never invented). Realized losses convert to R against the configured
                // per-campaign risk budget so the daily-loss stop (isDailyLossExceeded)
                // becomes a live gate in paper mode.
                val envelope = _uiState.value.riskEnvelope
                val updatedEnvelope = if (_uiState.value.executionMode == ExecutionMode.PAPER) {
                    val realizedR = PaperPnl.pnlToR(
                        paperRealizedPnlUsd,
                        envelope.accountEquityUsd,
                        envelope.riskPerCampaignPct
                    )
                    envelope.copy(
                        currentGrossExposureUsd = PaperPnl.openExposureUsd(working),
                        dailyPnLUsd = paperRealizedPnlUsd +
                            PaperPnl.unrealizedPnlUsd(working, updatedAsset.lastPrice),
                        currentRealizedLossR = Math.round(minOf(0.0, realizedR) * 100.0) / 100.0,
                        worstCaseStopOutR = worstCaseR
                    )
                } else {
                    envelope.copy(worstCaseStopOutR = worstCaseR)
                }

                _uiState.value = _uiState.value.copy(
                    selectedAsset = updatedAsset,
                    liveEvidence = evidence,
                    campaigns = working,
                    selectedCampaign = working.find { it.id == _uiState.value.selectedCampaign?.id } ?: working.firstOrNull(),
                    riskEnvelope = updatedEnvelope
                )

                // §22/§33: push cancellations to the venue and reconcile the live position.
                handleLiveExecution(previousCampaigns, updatedAsset)
              } catch (cancellation: CancellationException) {
                  // Coroutine cancellation is not a paper-trade failure.
                  throw cancellation
              } catch (failure: Throwable) {
                  // §38: an unhandled cycle failure restarts the exception-free streak
                  // instead of killing the stream silently.
                  proactiveCycle.recordUnhandledException()
                  repository.logAction(
                      asset = _uiState.value.selectedAsset?.symbol ?: "PORTFOLIO",
                      campaignId = "PROACTIVE_CYCLE",
                      action = AuditLogAction.CAMPAIGN_STAGED,
                      reasonCode = "CYCLE_EXCEPTION",
                      message = "Evaluation cycle failed: ${
                          failure.message ?: failure.javaClass.simpleName
                      }. Paper-trade evidence streak reset."
                  )
              }
            }
        }

        // 2. Order book stream (real best bid/ask with synthesized depth ladder)
        orderBookJob = viewModelScope.launch {
            liveProvider.orderBookStream(asset).collect { ob ->
                val currentAsset = _uiState.value.selectedAsset?.takeIf { it.symbol == asset.symbol }
                liquidityPolicies[asset.symbol] = LiquidityExecutionEngine.policy(
                    symbol = asset.symbol,
                    bids = ob.bids.map { DepthTier(price = it.price, quantity = it.size) },
                    asks = ob.asks.map { DepthTier(price = it.price, quantity = it.size) },
                    nowMs = System.currentTimeMillis(),
                    observedAtMs = ob.observedAtMs,
                    referencePrice = currentAsset?.lastPrice,
                    fundingRatePct = currentAsset?.fundingRatePct
                )
                _uiState.value = _uiState.value.copy(orderBook = ob)
            }
        }

        // 3. Taker trades stream (real aggTrade tape with simulated fallback)
        takerFlowJob = viewModelScope.launch {
            val list = mutableListOf<TakerTrade>()
            liveProvider.takerTradeStream(asset).collect { trade ->
                list.add(0, trade)
                if (list.size > 20) list.removeAt(list.size - 1)
                _uiState.value = _uiState.value.copy(takerTrades = list.toList())
            }
        }
    }

    // ------------------------------------------------------------- Phase 4 execution

    /** §31: records the loop's own cancellations so the audit trail names the loop. */
    /**
     * §71/C-22: append the decision to the 25-field audit ledger. A storage failure is
     * contained so it cannot take down the live evaluation cycle; the eight-field log the
     * same branch writes remains the operational trace when Room is unavailable.
     */
    private suspend fun persistProactiveAudit(
        campaign: Campaign,
        asset: CryptoAsset,
        action: InvalidationAction
    ) {
        runCatching {
            AlphaDatabase.getDatabase(getApplication())
                .proactiveAuditLedgerDao()
                .insert(
                    ProactiveAuditRecorder.record(
                        campaign = campaign,
                        asset = asset,
                        action = action,
                        config = ProductionExecutionConfig.PRODUCTION
                    )
                )
        }
    }

    private suspend fun logLoopActions(
        previous: List<Campaign>,
        result: ProactiveLoopResult
    ) {
        result.campaigns.forEach { campaign ->
            val prior = previous.find { it.id == campaign.id } ?: return@forEach
            if (prior.status == CampaignState.CANCELLED ||
                campaign.status != CampaignState.CANCELLED
            ) {
                return@forEach
            }
            val hard = campaign.invalidationScore >= campaign.stopLogic.hardThreshold
            repository.logAction(
                asset = campaign.asset,
                campaignId = campaign.id,
                action = if (hard) AuditLogAction.HARD_FLATTEN else AuditLogAction.SOFT_CANCEL,
                reasonCode = if (hard) "PROACTIVE_LOOP_HARD" else "PROACTIVE_LOOP_SOFT",
                message = "${campaign.family.displayName}: ${
                    campaign.topReasons.firstOrNull()?.explanation
                        ?: "monitoring cadence cancelled the board"
                }"
            )
        }
    }

    /** Runs the staging gate (risk validation + ExecutionMode + §33 rejects), logging notes. */
    private fun gateAndLog(campaigns: List<Campaign>): List<Campaign> {
        val state = _uiState.value
        // §22/§23: admission is per symbol, and so is the four-component readiness
        // verdict, so each asset's boards are gated against their own evidence.
        val gated = campaigns.groupBy { it.asset }.flatMap { (asset, boards) ->
            executionEngine.gateStaging(
                boards,
                state.executionMode,
                state.riskEnvelope,
                state.venueHealth,
                sessionManager.hasValidActiveSession(),
                stagingPrecondition = stagingPreconditionFor(asset),
                preLaunchAcceptance = proactiveCycle.preLaunchVerdict(),
                layeredEvidence = layeredEvidenceFor(asset).takeIf { it.price.isNotEmpty() }
            )
        }
        val feedStale = ExecutionGuardrails.staleFeedAction(state.venueHealth) ==
            ExecutionGuardrails.StaleFeedAction.SUPPRESS_AND_TRIM
        val latencySpike = state.venueHealth.isLatencySpike
        val spreadBlown = state.selectedAsset?.let { ExecutionGuardrails.isSpreadBlowout(it) } == true
        return gated.map { g ->
            var campaign = g.campaign
            var note = g.note
            // §33: order-reject threshold pauses staging for that asset.
            if (ExecutionGuardrails.shouldPauseVenue(consecutiveRejectsBySymbol[campaign.asset] ?: 0)) {
                campaign = campaign.copy(status = CampaignState.SUPPRESSED)
                note = "Venue paused for ${campaign.asset}: order-reject threshold exceeded"
            }
            // §33: stale feed suppresses staging and cancels nonessential resting orders.
            if (feedStale && campaign.status == CampaignState.STAGED) {
                campaign = ExecutionGuardrails.trimNonessentialRestingOrders(listOf(campaign)).first()
                note = "Data feed stale: staging suppressed, nonessential resting orders trimmed"
            }
            // §33: exchange latency spike pauses stop-entry arming (stop ladders stay down).
            if (latencySpike && campaign.status == CampaignState.STAGED &&
                campaign.entryLadder.any { it.orderType != OrderType.PASSIVE_LIMIT }
            ) {
                campaign = campaign.copy(status = CampaignState.SUPPRESSED)
                note = "Exchange latency spike: stop-entry arming paused"
            }
            // §33: spread above the volatility-adjusted limit disables passive staging.
            if (spreadBlown && campaign.status == CampaignState.STAGED &&
                campaign.entryLadder.isNotEmpty() &&
                campaign.entryLadder.all { it.orderType == OrderType.PASSIVE_LIMIT }
            ) {
                campaign = campaign.copy(status = CampaignState.SUPPRESSED)
                note = "Spread exceeds volatility-adjusted limit: passive staging disabled"
            }
            if (note != null) {
                viewModelScope.launch {
                    repository.logAction(
                        asset = campaign.asset,
                        campaignId = campaign.id,
                        action = AuditLogAction.CAMPAIGN_STAGED,
                        reasonCode = "STAGING_GATE_${state.executionMode.name}",
                        message = "${campaign.family.displayName}: $note"
                    )
                }
            }
            campaign
        }
    }

    /**
     * §22's four-component staging precondition, from what the shipped pipeline has
     * actually observed for [symbol]:
     *
     *  - `TSFM` — the persisted forecast ladder was produced by a TSFM-carrying tier
     *    (`Quad-Factor`/`Penta-Factor`);
     *  - `NEURAL_LOB` — the live L2 stream has a two-sided book for this symbol, not a
     *    synthesized or empty one;
     *  - `LIQUIDITY_HEATMAP` — a liquidation-heatmap row for this symbol was observed
     *    inside the 24-hour window the map describes;
     *  - `ENSEMBLE` — the ladder covers at least the tri-factor minimum of three
     *    horizons.
     *
     * Anything not observed is `UNOBSERVED`, which blocks staging rather than passing.
     */
    /**
     * C-57: the layered verdict for [symbol].
     *
     * PRICE comes from the persisted prediction rows (the same source as the forecast
     * ladder), PATTERN from the settled §73 rows and STRATEGY from the graded §74 rows.
     * Price is the only blocking layer; the other two merely state whether they are now
     * an additional input.
     */
    fun layeredEvidenceFor(symbol: String): LayeredEvidenceVerdict {
        val price = priceEvidenceBySymbol[symbol].orEmpty()
        val (pattern, strategy) = additiveEvidenceBySymbol[symbol]
            ?: (emptyList<LayerEvidence>() to null)
        return LayeredEvidenceGate.assess(
            price, pattern, strategy,
            nowMs = System.currentTimeMillis()
        )
    }

    /**
     * C-60: steps one configured threshold through the one audited path.
     *
     * The candidate is clamped by the stepper (floor to 50–95%) and then validated: a
     * candidate that would leave PRICE unproven but unblocking is refused, its reason is
     * published, and the live configuration is left exactly as it was.
     */
    fun adjustThresholds(field: ThresholdField, delta: Int) {
        viewModelScope.launch { applyThresholdChange(field, delta) }
    }

    /** C-60: back to exactly 85.0% floor and 20 settled samples. */
    fun resetThresholds() {
        viewModelScope.launch { applyThresholdChange(ThresholdField.RESET, 0) }
    }

    private suspend fun applyThresholdChange(field: ThresholdField, delta: Int) {
        val current = Thresholds.current()
        val candidate = when (field) {
            ThresholdField.FLOOR ->
                current.copy(floorPct = ThresholdConfig.clampFloor(current.floorPct + delta))
            ThresholdField.FAST_SAMPLES -> current.copy(
                minSettledFast = (current.minSettledFast + delta).coerceIn(0, MAX_SAMPLE_FLOOR)
            )
            ThresholdField.SLOW_SAMPLES -> current.copy(
                minSettledSlow = (current.minSettledSlow + delta).coerceIn(0, MAX_SAMPLE_FLOOR)
            )
            ThresholdField.STRATEGY_SAMPLES -> current.copy(
                minSettledStrategy = (current.minSettledStrategy + delta)
                    .coerceIn(0, MAX_SAMPLE_FLOOR)
            )
            ThresholdField.IN_FORCE_MINUTES -> current.copy(
                evidenceTtlMinutes = ThresholdConfig.clampInForceMinutes(
                    current.evidenceTtlMinutes + delta
                )
            )
            ThresholdField.RESET -> ThresholdConfig.DEFAULT
        }
        val symbol = _uiState.value.selectedAsset?.symbol ?: THRESHOLDS_SCOPE
        val outcome = thresholdService.apply(
            candidate = candidate,
            field = field,
            scope = THRESHOLDS_SCOPE,
            symbol = symbol
        )
        _uiState.value = _uiState.value.copy(
            thresholds = outcome.config,
            thresholdRejection = outcome.rejection
        )
        if (outcome.accepted) rebuildEvidenceForThresholds()
    }

    /**
     * C-60: the cached `LayerEvidence` rows carry the sample floor they were built with, so
     * a configuration change rebuilds them from the same persisted ledgers — no gate ever
     * reads a limit that is no longer configured.
     */
    private suspend fun rebuildEvidenceForThresholds() {
        val alphaDb = AlphaDatabase.getDatabase(getApplication())
        val screened = runCatching { alphaDb.screenedCoinDao().getAllScreenedCoins() }
            .getOrDefault(emptyList())
        if (screened.isNotEmpty()) {
            val forecasts = runCatching {
                screened.associate { row ->
                    row.symbol to alphaDb.predictionDao().getPredictionsBySymbol(row.symbol)
                }
            }.getOrDefault(emptyMap())
            forecastsBySymbol = forecasts.mapValues { (_, rows) ->
                universeBridge.forecastTargetsFor(rows)
            }
            priceEvidenceBySymbol = forecasts.mapValues { (_, rows) ->
                universeBridge.evidenceFor(rows).map {
                    LayeredEvidenceGate.price(
                        it.horizonId, it.settled, it.hits, measuredAt = it.measuredAt
                    )
                }
            }
        }
        val symbol = _uiState.value.selectedAsset?.symbol
        if (symbol != null) refreshAdditiveEvidence(symbol)
        _uiState.value = _uiState.value.copy(
            thresholds = Thresholds.current(),
            layeredEvidence = symbol?.let { layeredEvidenceFor(it) }
        )
    }

    /**
     * Recomputes the two additive layers for the inspected coin from the ledgers that
     * already hold their outcomes. Called from the evaluation cycle, never from a
     * render, so a screen recomposition never touches Room.
     */
    private suspend fun refreshAdditiveEvidence(symbol: String) {
        val db = AlphaDatabase.getDatabase(getApplication())
        val patterns = runCatching { db.patternLedgerDao().forAsset(symbol) }
            .getOrDefault(emptyList())
        val patternLayers = patterns.asSequence()
            .filter { it.settled }
            .groupBy { it.horizon }
            .map { (horizon, rows) ->
                LayeredEvidenceGate.pattern(
                    horizonId = horizon,
                    settled = rows.size,
                    hits = rows.count { it.realizedPattern == it.predictedPatternName },
                    measuredAt = rows.maxOf { it.issuedTimestamp }
                )
            }
            .sortedBy { it.scope }

        // C-58: only graded calls count. UNGRADED rows are read (they are settled) but
        // credited to neither side of the rate.
        val strategyRows = runCatching { db.strategySignalLedgerDao().graded(symbol) }
            .getOrDefault(emptyList())
            .filter {
                it.outcome == StrategyOutcome.HIT.name || it.outcome == StrategyOutcome.MISS.name
            }
        val strategy = if (strategyRows.isNotEmpty()) {
            LayeredEvidenceGate.strategy(
                symbol = symbol,
                settled = strategyRows.size,
                hits = strategyRows.count { it.outcome == StrategyOutcome.HIT.name },
                measuredAt = strategyRows.maxOf { it.issuedTimestamp }
            )
        } else {
            null
        }
        additiveEvidenceBySymbol = additiveEvidenceBySymbol + (symbol to (patternLayers to strategy))
        // C-58: the Guardrails readout reacts to the cycle, so the inspected coin's verdict
        // is republished whenever one of its layers is recomputed.
        if (_uiState.value.selectedAsset?.symbol == symbol) {
            _uiState.value = _uiState.value.copy(layeredEvidence = layeredEvidenceFor(symbol))
        }
    }

    fun stagingPreconditionFor(symbol: String): StagingPreconditionVerdict {
        val forecasts = forecastsBySymbol[symbol].orEmpty()
        val book = _uiState.value.orderBook
        val bookSides = if (book != null && book.asset == symbol) {
            listOf(book.bids, book.asks).count { it.isNotEmpty() }
        } else {
            0
        }

        return StagingPrecondition.fromObservations(
            observations = StagingObservations(
                forecastModelTypes = forecasts.map { it.modelType },
                forecastHorizons = forecasts.map { it.horizonId }.toSet(),
                bookSides = bookSides,
                heatmapObservedAtMs = heatmapObservedAt[symbol]
            ),
            nowMs = System.currentTimeMillis()
        )
    }

    /** Reads the newest persisted liquidation-heatmap row, throttled per symbol. */
    private suspend fun refreshHeatmapObservation(symbol: String) {
        val now = System.currentTimeMillis()
        if (now - lastHeatmapProbeMs < HEATMAP_PROBE_INTERVAL_MS) return
        lastHeatmapProbeMs = now
        val latest = runCatching {
            AlphaDatabase.getDatabase(getApplication<Application>())
                .liquidationHeatmapDao()
                .getLatestLiquidationHeat(symbol, 1)
                .firstOrNull()
        }.getOrNull()
        if (latest != null) {
            heatmapObservedAt = heatmapObservedAt + (symbol to latest.timestamp)
        }
    }

    /** Preserves exchange/paper-reconciled fill state across level-map recomputes (§33). */
    private fun mergeFillState(fresh: List<Campaign>, previous: List<Campaign>): List<Campaign> =
        fresh.map { c ->
            val prior = previous.find { it.id == c.id }
            if (prior == null || prior.entryLadder.none { it.isFilled }) {
                c
            } else {
                val mergedLadder = c.entryLadder.map { slice ->
                    val priorSlice = prior.entryLadder.find { it.sliceIndex == slice.sliceIndex }
                    if (priorSlice != null && priorSlice.isFilled) {
                        slice.copy(isFilled = true, isResting = false)
                    } else slice
                }
                val anyFilled = mergedLadder.any { it.isFilled }
                c.copy(
                    entryLadder = mergedLadder,
                    status = if (anyFilled) executionEngine.statusAfterFills(mergedLadder) else c.status
                )
            }
        }

    /**
     * §22/§36: stages and routes resting slices for live modes with a valid session.
     *
     * The decisions and their bookkeeping live in [LiveOrderDesk], where a spec drives
     * them against a signed-order port fake instead of only compiling them.
     */
    private suspend fun routeLiveBoards(campaigns: List<Campaign>) {
        val state = _uiState.value
        liveDesk.route(
            boards = campaigns,
            mode = state.executionMode,
            envelope = state.riskEnvelope,
            venueHealth = state.venueHealth
        )
    }

    /** §27: cancels this campaign's staged orders, resolving the fill-beats-cancel race. */
    private suspend fun cancelStagedOrders(campaign: Campaign) = liveDesk.cancelStaged(campaign)

    /**
     * §27: operator cancel for one staged order from the campaign card.
     *
     * A cancel that loses the race to a fill is booked as a fill, not as a cancellation
     * or an error.
     */
    fun cancelLiveOrder(clientOrderId: String) {
        viewModelScope.launch { liveDesk.cancelLiveOrder(clientOrderId) }
    }

    /** Publishes the coordinator records the campaign card renders (idempotent). */
    private fun publishLiveOrderRecords() {
        _uiState.value = _uiState.value.copy(
            liveOrderRecords = liveOrderRecords.toMap(),
            liveOpenClientIds = routedClientIds.toSet()
        )
    }

    /**
     * §25: operator-triggered reconcile, so venue state is recoverable on demand and
     * not only after the user-data stream drops.
     */
    fun resyncLiveOrders() {
        val mode = _uiState.value.executionMode
        if (mode != ExecutionMode.CAPPED_LIVE && mode != ExecutionMode.SCALED_LIVE) return
        viewModelScope.launch { reconcileAllLiveSymbols() }
    }

    /** §25: recovers order state from REST after a listen-key gap or ambiguous cancel. */
    private suspend fun reconcileStagedOrders(symbol: String) {
        if (!sessionManager.hasValidActiveSession()) return
        val creds = sessionManager.copyCredentials() ?: return
        try {
            val result = liveOrders.reconcile(
                symbol = symbol,
                campaigns = _uiState.value.campaigns,
                apiKey = creds.first,
                secret = creds.second,
                staged = routedClientIds.toSet()
            )
            routedClientIds.clear()
            routedClientIds.addAll(result.openClientOrderIds)
            liveOrderRecords.putAll(LiveOrderViewState.reconcileRecords(result))
            _uiState.value = _uiState.value.copy(
                lastReconcile = ReconcileOutcome(
                    symbol = symbol,
                    openCount = result.openClientOrderIds.size,
                    vanishedCount = result.vanishedClientOrderIds.size,
                    closedAtTargetCount = result.closedClientOrderIds.size,
                    atMillis = System.currentTimeMillis()
                )
            )
            if (result.closedClientOrderIds.isNotEmpty()) {
                logLiveNote(
                    symbol,
                    "TAKE_PROFIT_FILLED",
                    "${result.closedClientOrderIds.size} take-profit(s) closed at target after stream gap"
                )
            }
            _uiState.value = _uiState.value.copy(campaigns = result.campaigns)
            if (result.vanishedClientOrderIds.isNotEmpty()) {
                logLiveNote(
                    symbol,
                    "ORDER_STATE_RECONCILED",
                    "${result.vanishedClientOrderIds.size} order(s) no longer resting after stream gap"
                )
            }
            publishLiveOrderRecords()
        } finally {
            Arrays.fill(creds.first, '\u0000')
            Arrays.fill(creds.second, '\u0000')
        }
    }

    /** §25: opens the user-data stream so exchange fills reach the resync reconcile path. */
    private fun startUserDataStreamIfNeeded() {
        val mode = _uiState.value.executionMode
        if (mode != ExecutionMode.CAPPED_LIVE && mode != ExecutionMode.SCALED_LIVE) return
        if (!sessionManager.hasValidActiveSession()) return
        if (userDataJob != null) return
        userDataJob = viewModelScope.launch {
            val loop = UserDataStreamLoop(
                orders = liveOrders,
                stream = { listenKey -> BinanceUserDataClient.streamUserEvents(listenKey) },
                shouldRun = {
                    val current = _uiState.value.executionMode
                    (current == ExecutionMode.CAPPED_LIVE || current == ExecutionMode.SCALED_LIVE) &&
                        sessionManager.hasValidActiveSession()
                },
                credentials = { sessionManager.copyCredentials() },
                reconcileSymbol = { symbol -> reconcileStagedOrders(symbol) },
                reconcileAll = { reconcileAllLiveSymbols() },
                note = { code, message -> logLiveNote("PORTFOLIO", code, message) }
            )
            try {
                loop.run()
            } finally {
                // §25: a mode change, a sign-out or a teardown stops the stream, so the
                // venue-side key is released here instead of being left to expire.
                withContext(NonCancellable) { loop.releaseKey() }
            }
        }
    }

    /** §25: REST reconcile over every symbol the boards touch; stream gaps and resync share it. */
    private suspend fun reconcileAllLiveSymbols() {
        _uiState.value.campaigns.map { it.asset }.distinct().forEach { symbol ->
            reconcileStagedOrders(symbol)
        }
    }

    /** §22/§33: venue cancels for newly-dead boards + throttled position reconciliation. */
    private suspend fun handleLiveExecution(previous: List<Campaign>, asset: CryptoAsset) {
        val mode = _uiState.value.executionMode
        if (mode != ExecutionMode.CAPPED_LIVE && mode != ExecutionMode.SCALED_LIVE) return
        if (!sessionManager.hasValidActiveSession()) return

        for (c in _uiState.value.campaigns) {
            val prior = previous.find { it.id == c.id } ?: continue
            val wasLive = prior.status == CampaignState.STAGED ||
                prior.status == CampaignState.PARTIALLY_FILLED ||
                prior.status == CampaignState.ACTIVE
            val nowDead = c.status == CampaignState.CANCELLED || c.status == CampaignState.SUPPRESSED
            if (nowDead) {
                liveDesk.cancelPending(campaignId = c.id, reason = "Campaign became ${c.status.name}")
            }
            if (wasLive && nowDead && prior.entryLadder.any { it.isResting && !it.isFilled }) {
                val creds = sessionManager.copyCredentials() ?: continue
                val cancelled = BinanceSignedClient.cancelAllOpenOrders(c.asset, creds.first, creds.second)
                Arrays.fill(creds.first, '\u0000')
                Arrays.fill(creds.second, '\u0000')
                logLiveNote(
                    c.id,
                    if (cancelled) "VENUE_CANCELLED" else "VENUE_CANCEL_FAILED",
                    "${c.family.displayName}: resting orders ${if (cancelled) "cancelled at venue" else "cancel failed at venue"}"
                )
            }
        }

        // §33: unexpected position mismatch check, throttled to one poll per 30 s.
        val now = System.currentTimeMillis()
        if (now - lastPositionCheckMs > 30_000) {
            lastPositionCheckMs = now
            val creds = sessionManager.copyCredentials()
            if (creds != null) {
                val exchange = BinanceSignedClient.fetchPositionRisk(asset.symbol, creds.first, creds.second)
                Arrays.fill(creds.first, '\u0000')
                Arrays.fill(creds.second, '\u0000')
                if (exchange != null) {
                    val expected = ExecutionGuardrails.expectedPositionQty(_uiState.value.campaigns, asset.lastPrice)
                    if (ExecutionGuardrails.positionMismatchAction(expected, exchange.positionAmt) ==
                        ExecutionGuardrails.PositionMismatchAction.FLATTEN_AND_LOCK
                    ) {
                        flattenAndLock(asset, expected, exchange.positionAmt)
                    }
                }
            }
        }
    }

    /** §33: unexpected position mismatch — flatten symbol, lock until reconciliation. */
    private suspend fun flattenAndLock(asset: CryptoAsset, expectedQty: Double, exchangeQty: Double) {
        val creds = sessionManager.copyCredentials()
        if (creds != null) {
            BinanceSignedClient.cancelAllOpenOrders(asset.symbol, creds.first, creds.second)
            Arrays.fill(creds.first, '\u0000')
            Arrays.fill(creds.second, '\u0000')
        }
        _uiState.value = _uiState.value.copy(
            riskEnvelope = _uiState.value.riskEnvelope.copy(isKillSwitchEngaged = true),
            campaigns = _uiState.value.campaigns.map { campaign ->
                if (campaign.asset == asset.symbol) {
                    campaign.copy(
                        status = CampaignState.CANCELLED,
                        entryLadder = campaign.entryLadder.map { it.copy(isResting = false) }
                    )
                } else campaign
            }
        )
        repository.logAction(
            asset = asset.symbol,
            campaignId = "POSITION_GUARD",
            action = AuditLogAction.EMERGENCY_KILL,
            reasonCode = "POSITION_MISMATCH_LOCK",
            message = "Unexpected position mismatch (expected $expectedQty, exchange $exchangeQty). Symbol flattened and locked until reconciliation."
        )
    }

    /**
     * Phase 5 (§37): deterministic replay of the proactive pipeline over persisted
     * candle history for the selected asset. `baseline = true` reruns it with the
     * asymmetric overlay disabled to quantify the proactive edge.
     */
    fun runReplay(baseline: Boolean = false) {
        val asset = _uiState.value.selectedAsset ?: return
        val symbol = asset.symbol
        if (_uiState.value.isReplayRunning) return
        // C-70: replaying the offline seed was how the audit tab showed a coin the screen
        // never admitted. Refuse it, and say so on the tab instead of doing nothing.
        if (!TradingAdmission.admits(symbol, _uiState.value.assets, _uiState.value.isLiveUniverse)) {
            _uiState.value = _uiState.value.copy(
                isReplayRunning = false,
                replayNotice = ReplayPresentation.notice(
                    symbol = symbol,
                    insufficientHistory = false,
                    candleCount = 0,
                    minimumCandles = ReplayEngine.MIN_HISTORY_CANDLES,
                    symbolAdmitted = false
                )
            )
            viewModelScope.launch {
                logLiveNote(
                    "REPLAY",
                    "REPLAY_SYMBOL_NOT_ADMITTED",
                    "$symbol is not in the admitted universe; replay held until the screen admits it"
                )
            }
            return
        }
        _uiState.value = _uiState.value.copy(isReplayRunning = true, replayNotice = null)
        viewModelScope.launch {
            try {
                val timeframes = runCatching { universeScreener.loadTimeframes(asset.symbol) }.getOrNull()
                val candles = timeframes?.candles1h.orEmpty()
                if (candles.size < ReplayEngine.MIN_HISTORY_CANDLES) {
                    logLiveNote(
                        "REPLAY",
                        "REPLAY_INSUFFICIENT_DATA",
                        "Replay needs >=${ReplayEngine.MIN_HISTORY_CANDLES} persisted 1h candles " +
                            "for ${asset.symbol}; found ${candles.size}"
                    )
                    _uiState.value = _uiState.value.copy(
                        isReplayRunning = false,
                        lastReplay = null,
                        replayNotice = ReplayPresentation.notice(
                            symbol = symbol,
                            insufficientHistory = true,
                            candleCount = candles.size,
                            minimumCandles = ReplayEngine.MIN_HISTORY_CANDLES,
                            symbolAdmitted = true
                        )
                    )
                    return@launch
                }
                val calibration = runCatching { universeScreener.loadCalibration(asset) }.getOrNull()
                var result = replayEngine.replay(
                    asset = asset,
                    candles = candles,
                    fundingRatePct = asset.fundingRatePct,
                    spreadPct = asset.orderBookSpreadPct,
                    calibration = calibration,
                    baselineMode = baseline,
                    envelopeUsd = CampaignBudget.envelopeFor(_uiState.value.riskEnvelope)
                )
                // §37: quantify the proactive edge against the symmetric-only baseline.
                if (!baseline) {
                    val symmetric = replayEngine.replay(
                        asset = asset,
                        candles = candles,
                        fundingRatePct = asset.fundingRatePct,
                        spreadPct = asset.orderBookSpreadPct,
                        calibration = calibration,
                        baselineMode = true,
                        envelopeUsd = CampaignBudget.envelopeFor(_uiState.value.riskEnvelope)
                    )
                    val base = symmetric.metrics.totalPnlUsd
                    val edge = if (Math.abs(base) > 0.01) {
                        (result.metrics.totalPnlUsd - base) / Math.abs(base) * 100.0
                    } else 0.0
                    result = result.copy(
                        metrics = result.metrics.copy(proactiveEdgeVsBaselinePct = Math.round(edge * 10.0) / 10.0)
                    )
                }
                _uiState.value = _uiState.value.copy(
                    lastReplay = result,
                    backtestMetrics = result.metrics,
                    isReplayRunning = false,
                    replayNotice = null,
                    // C-83: the benchmark belongs to this coin and this candle window.
                    replayProvenance = ReplayProvenance(
                        symbol = asset.symbol,
                        candleCount = candles.size,
                        measuredAtMs = System.currentTimeMillis()
                    )
                )
                repository.logAction(
                    asset = asset.symbol,
                    campaignId = if (baseline) "REPLAY_BASELINE" else "REPLAY",
                    action = AuditLogAction.CAMPAIGN_STAGED,
                    reasonCode = "REPLAY_EXECUTED",
                    message = "Historical replay over ${candles.size} 1h candles: ${result.metrics.replayedCampaigns} boards, " +
                        "PnL $${result.metrics.totalPnlUsd}, miss rate ${result.metrics.orderMissRatePct}%"
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isReplayRunning = false,
                    replayNotice = "Replay failed for $symbol: ${e.message ?: e.javaClass.simpleName}"
                )
                logLiveNote(
                    "REPLAY",
                    "REPLAY_FAILED",
                    "Replay failed: ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    // ------------------------------------------------------- paper wallet & live wallet

    /** Loads the persisted paper-wallet config; resets the fake demo PnL/exposure to zero. */
    private fun applyStoredPaperWallet() {
        _uiState.value = _uiState.value.copy(
            riskEnvelope = RiskEnvelope(
                accountEquityUsd = paperPrefs.getFloat(KEY_PAPER_EQUITY, 50_000f).toDouble(),
                riskPerCampaignPct = paperPrefs.getFloat(KEY_PAPER_RISK_PCT, 0.5f).toDouble(),
                maxGrossExposureUsd = paperPrefs.getFloat(KEY_PAPER_MAX_GROSS, 100_000f).toDouble(),
                dailyLossLimitR = paperPrefs.getFloat(KEY_PAPER_DAILY_LOSS_R, 2.0f).toDouble(),
                // No invented demo exposure/PnL — the paper wallet starts clean.
                currentGrossExposureUsd = 0.0,
                dailyPnLUsd = 0.0,
                currentRealizedLossR = 0.0,
                worstCaseStopOutR = 0.0
            )
        )
    }

    /**
     * §5 paper mode: the user-configured wallet drives sizing and worst-case stop-out
     * math while trade outcomes stay simulated. Values persist across app restarts.
     */
    fun updatePaperWallet(
        equityUsd: Double,
        riskPerCampaignPct: Double,
        maxGrossExposureUsd: Double,
        dailyLossLimitR: Double
    ) {
        if (equityUsd <= 0.0) return
        val risk = riskPerCampaignPct.coerceIn(0.05, 1.0)
        val lossLimit = dailyLossLimitR.coerceIn(0.5, 5.0)
        paperPrefs.edit()
            .putFloat(KEY_PAPER_EQUITY, equityUsd.toFloat())
            .putFloat(KEY_PAPER_RISK_PCT, risk.toFloat())
            .putFloat(KEY_PAPER_MAX_GROSS, maxGrossExposureUsd.coerceAtLeast(0.0).toFloat())
            .putFloat(KEY_PAPER_DAILY_LOSS_R, lossLimit.toFloat())
            .apply()
        _uiState.value = _uiState.value.copy(
            riskEnvelope = _uiState.value.riskEnvelope.copy(
                accountEquityUsd = equityUsd,
                riskPerCampaignPct = risk,
                maxGrossExposureUsd = maxGrossExposureUsd.coerceAtLeast(0.0),
                dailyLossLimitR = lossLimit
            )
        )
        viewModelScope.launch {
            repository.logAction(
                asset = "PORTFOLIO",
                campaignId = "PAPER_WALLET",
                action = AuditLogAction.CAMPAIGN_STAGED,
                                    reasonCode = "PAPER_WALLET_UPDATED",
                    message = "Paper wallet set: equity $${equityUsd.toInt()}, risk $risk%/campaign, maxGross $${maxGrossExposureUsd.toInt()}, daily stop ${lossLimit}R"
                )
            // C-95: the boards on screen were sized from the previous wallet, so they are
            // re-planned now rather than waiting for the next universe refresh.
            replanBookForWallet()
        }
    }

    /** C-95: re-size the visible book after the operator changes the paper wallet. */
    private suspend fun replanBookForWallet() {
        val state = _uiState.value
        val asset = state.selectedAsset ?: return
        val map = state.levelMap ?: return
        val replanned = campaignEngine.planCampaigns(
            asset,
            map,
            state.paths,
            envelopeUsd = CampaignBudget.envelopeFor(state.riskEnvelope),
            calibration = state.calibration,
            forecasts = forecastsBySymbol[asset.symbol].orEmpty()
        )
        val gated = gateAndLog(
            TradingAdmission.admitting(
                items = mergeFillState(replanned, state.campaigns),
                symbolOf = { it.asset },
                universe = state.assets,
                universeIsLive = state.isLiveUniverse
            )
        )
        _uiState.value = _uiState.value.copy(
            campaigns = gated,
            selectedCampaign = gated.firstOrNull { it.id == state.selectedCampaign?.id }
                ?: gated.firstOrNull()
        )
    }

    /** §36 live mode: poll the real Binance futures wallet while the session is unlocked. */
    private fun startLiveWalletPolling() {
        if (!sessionManager.hasValidActiveSession()) return
        liveWalletJob?.cancel()
        liveWalletJob = viewModelScope.launch {
            while (true) {
                refreshLiveWallet()
                delay(60_000)
            }
        }
    }

    private suspend fun refreshLiveWallet() {
        val creds = sessionManager.copyCredentials() ?: return
        try {
            val balance = BinanceSignedClient.fetchWalletBalance(creds.first, creds.second)
            if (balance != null) {
                _uiState.value = _uiState.value.copy(liveWalletUsd = balance)
            }
        } finally {
            Arrays.fill(creds.first, '\u0000')
            Arrays.fill(creds.second, '\u0000')
        }
    }

    private suspend fun logLiveNote(campaignId: String, reasonCode: String, message: String) {
        repository.logAction(
            asset = _uiState.value.selectedAsset?.symbol ?: "PORTFOLIO",
            campaignId = campaignId,
            action = AuditLogAction.CAMPAIGN_STAGED,
            reasonCode = reasonCode,
            message = message
        )
    }

    override fun onCleared() {
        super.onCleared()
        liveDesk.cancelPending(reason = "ViewModel cleared")
        activeDeltaJob?.cancel()
        orderBookJob?.cancel()
        takerFlowJob?.cancel()
        dormantPollingJob?.cancel()
        userDataJob?.cancel()
        liveWalletJob?.cancel()
        sessionManager.terminateSessionAndWipeRam()
    }

    private companion object {
        const val KEY_PAPER_EQUITY = "paper_equity_usd"
        const val KEY_PAPER_RISK_PCT = "paper_risk_pct"
        const val KEY_PAPER_MAX_GROSS = "paper_max_gross_usd"
        const val KEY_PAPER_DAILY_LOSS_R = "paper_daily_loss_r"
        /** Minimum persisted 1h candles a scenario replay needs to count as history-driven. */
        const val MIN_SCENARIO_CANDLES = 30
        /** C-60: the scope every threshold change is recorded under; one global config. */
        const val THRESHOLDS_SCOPE = "GLOBAL"
        /** C-60: an upper bound on a stepper, so a held button cannot walk off the table. */
        const val MAX_SAMPLE_FLOOR = 999
        /** §2/§33 diagnostics cadence: re-sample hardware + feed latency every minute. */
        const val DIAGNOSTICS_RE_SAMPLE_MS = 60_000L

        /** Reading the newest heatmap row per symbol no more than once a minute. */
        const val HEATMAP_PROBE_INTERVAL_MS = 60_000L
    }
}
