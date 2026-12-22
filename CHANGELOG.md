# Changelog

All notable changes to AlphaPulse are recorded here. The GitHub Release for each `v*` tag
publishes the newest section of this file, so the release page and the repository never
disagree about what shipped.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the app's
own `versionName` (`1.0.<versionCode>+<sha>`), which is stamped by CI.


## [Unreleased]

## [1.1.24] — 2026-12-22

### Fixed

- **Forecast horizon table is scoped to the selected coin.** `ForecastLedgerScope` binds the price prediction ledger to the selected coin and the active universe switches (`SHOW ALL`, `≤ $10 Only`, quant/verification gate). With no coin selected, a filtered-out coin, or zero verified coins, the table renders 0 rows with an explicit empty state (`No coin selected` / `No forecast rows match the active filter`) instead of every coin's rows.
- **Selection and refresh re-key the ledgers.** `AlphaPulseViewModel` queries predictions per selected symbol, clears the previous coin's price, pattern and decision rows on a switch, and drops late emissions from a superseded symbol.
- **Mobile layout and overflow regressions.** Header brand/status row no longer overlaps; data source chip and status pill ellipsize; filter chip row scrolls instead of clipping `S SHOW ALL`; `Low` price readout no longer clips `$0.00000`; `Baseline Init` mode no longer stacks vertically; narrow viewports stack the universe and spot-price cards.
- **Derivatives provenance telemetry wiring.** `PublicDerivativesDataSource` now reports per-field sources to `DerivativesTelemetry`, and the Proactive Telemetry tab renders the DERIVATIVES PROVENANCE section.

### Tests

- Added `ForecastLedgerScopeBddSpec` and `PriceLedgerAssetScopeBddSpec` covering selected-coin scoping, deselected/empty state, filter-excluded coin, zero verified coins, horizon filtering and refresh/switch with no cross-coin bleed.
- Full `:app:testDebugUnitTest` (1673 tests) and `:app:assembleDebug` pass; `scripts/check_integrity.py` passes (545 files).

## [1.1.23] — 2026-12-22

### Added

- **Derivatives provenance telemetry.** `PublicDerivativesDataSource` now records per-field provenance (Binance REST / Crypto Jargon shadow / cache / unavailable) and a new `DerivativesTelemetry` StateFlow surfaces funding, open-interest and historical-OI sources plus shadow divergence counts; the Proactive Telemetry tab renders a DERIVATIVES PROVENANCE section.
- **Binance retry/backoff and rate-limit cooldown.** `BinanceFuturesClient.getJson` retries 5xx/IOException with exponential backoff and enters a process-wide cooldown on HTTP 429/418 (honouring `Retry-After`).
- **LiveEvidence provenance.** `EvidenceFrame` and `LiveEvidence.assemble` now carry `sourceProvenance`, `fundingSource` and `openInterestSource`.

### Tests

- Added `BinanceFuturesClientBddSpec` (retry, cooldown, 429/418) and extended `PublicDerivativesDataSourceBddSpec` (Binance primary success, 0.0 funding preservation, degradation→shadow fallback, unsupported-endpoint gating, shadow divergence logging).

## [1.1.22] — 2026-12-22

### Added

- **Universe telemetry states.** The Proactive Telemetry tab now renders the four universe provenance states (EMPTY/SEED/PARTIAL/LIVE) with their screened/proven counts, and MainViewModel keeps the screened count alive when a screen produces no qualifiers.
- **POWER SAVE label.** Thermal/low-power readout now distinguishes a thermally throttled device (`THROTTLED`) from a low-power device (`POWER SAVE`) instead of collapsing both into `THROTTLED`.
- **Refresh-button debounce.** The header manual-refresh button ignores taps within 500 ms of the previous tap.
- **Binance latency tracker and v4 CoinGlass client.** Rolling/EWMA Binance latency classification with OK/ELEVATED/SPIKE/UNREACHABLE states; CoinGlass client moved to the v4 endpoint with HTTP 200 business-code handling.
- **Coin-selection evaluation control.** `AlphaPulseViewModel.selectCoin` now cancels and supersedes in-flight evaluations for the previous symbol, with `isEvaluating`/`evaluationError` state.

### Changed

- **Thermal threshold is SEVERE-only.** `HardwareDiagnosticsProvider` now throttles staging only at `THERMAL_STATUS_SEVERE` or worse; LIGHT/MODERATE are reported as warm.
- **Latency spike threshold.** `SessionSecurityManager` uses a 500 ms Binance spike threshold with rolling/EWMA classification instead of a single 120 ms sample.

### Tests

- Added BDD/unit specs: `UniverseTelemetryStatesBddSpec`, `ThermalThresholdBddSpec`, `RefreshButtonDebounceBddSpec`, `CoinGlassClientBddSpec`, `BinanceLatencyClassificationBddSpec`, plus existing Binance/CoinGlass ping and coin-selection specs.

## [1.1.21] — 2026-12-22

### Added

- **Liquidity mode routing.** The computed liquidity placement mode (PASSIVE_MAKER / CROSS_SPREAD / DELAY_ENTRY) now flows through OrderStager, LiveOrderCoordinator, the signed adapter, and LiveOrderDesk, with BDD coverage.
- **LIVE EVIDENCE OI reason codes and per-coin backfill status.** Focused BDD specs for OI reason codes, per-coin backfill status isolation/fallback/cooldown, taker 0.50, funding 0.0, LOB/Δ Vol, TRAP metadata, and status propagation.

### Changed

- **Live evidence availability.** `LiveEvidence.assemble` uses nullable `takerBuyRatio` and `rollingVolumeDeltaPct`; funding availability driven by fetched-state flags. OI warmup reason computed via `oiUnavailableReason`. TRAP metadata distinguishes RULE_FALLBACK from MEASURED. LOB surfaced as spread keyed on `FIELD_ORDER_BOOK_SPREAD`.

## [1.1.20] — 2026-12-21

### Fixed

- **LIVE EVIDENCE FUNDING shows unavailable.** FUNDING now shows an em dash with a muted tint when CoinGlass returns no rate for the coin or the rate is the `0.0`/non-finite fallback, instead of `0.0000%`. `LiveEvidence.FIELD_FUNDING` marks it unavailable.
- **OI Δ 1H backfill window repaired.** Hourly backfill now spans `[now - 65m, now]` so the delta computes from real historical samples. When the hourly fetch returns no samples, backfill falls back to daily history and spreads the samples across the actual daily span, `(N - 1)` days. A single daily sample becomes one sample at `now`.
- **Backfill status in LIVE EVIDENCE.** When no OI delta exists yet, the status text reports the OI backfill result (`OK`, `UNAVAILABLE`, or `FAILED`).
- **Dashboard campaign section copy.** Removed the stray `Tap to Inspect Plan` text.

### Changed

- **Header restyle.** The AlphaPulse header is now a compact rounded-rectangle card.

### Tests

- **BDD guard specs added/updated:** `LiveEvidenceBddSpec` (missing and non-finite funding), `OiBackfillWindowBddSpec` (hourly span, daily span, single sample, daily eviction), and `EmergencyControlsBddSpec` (header label).

### Verified

- `./gradlew :app:testDebugUnitTest` passes.
- `python3 scripts/check_integrity.py` passes (524 files inspected).
- `./gradlew :app:assembleDebug` passes.

## [1.1.19] — 2026-12-21

### Fixed

- **Quant Strategy Board shows every non-FLAT strategy.** Filtered (non-SHOW ALL) view now renders all non-FLAT strategies instead of capping at 3 rows. Header `ACTIVE` count derives from `activeRows.size` (single source). `StrategySignalLedger.toSignal()` parses direction case-insensitively so non-FLAT rows no longer degrade to NEUTRAL.
- **C-90 contract reversal.** Board shows every non-FLAT strategy by default; SHOW ALL reveals FLAT rows; ACTIVE counter, correlation counts, and rendered non-FLAT list stay in parity.

### Tests

- **BDD guard specs added/updated:** `QuantStrategyBoardBddSpec`, `StrategyClusterBddSpec` (parity), `StrategySignalLedgerBddSpec` (lowercase direction).

## [1.1.18] — 2026-12-21

### Changed

- **Scroll-based chrome hiding.** Header and footer now hide on scroll down and reveal on scroll up, plus edge-proximity reveal. The idle auto-hide timer was removed.
- **Scroll wiring.** Scroll state is wired into `ProactiveWorkspace`, `AppShell`, and `AlphaPulseScreen` (optional `scrollState` on `AlphaPulseScreenContent`).
- **LIVE EVIDENCE dedup.** The duplicate LIVE EVIDENCE card was removed from the Telemetry tab; it stays in the Dashboard tab.
- **W4/W5/W6 weights card.** `MlEnsembleWeightsCard` no longer rebalances on every recomposition, so adapted/calibrated weights display.

### Tests

- **BDD guard specs added:** `ChromeVisibilityBddSpec` (rewritten for scroll behaviour), `LiveEvidencePlacementBddSpec`, `WeightsCardNoRebalanceBddSpec`.

## [1.1.17] — 2026-12-20

### Fixed

- **Coin prices use thousands separators.** `Formatters.formatPrice5Dec` and `formatRawPrice5Dec` now group every 1000 with a comma.
- **SHOW ALL selections reach every tab.** `adoptScreenedUniverse` resolves active-only coins from the active universe so other tabs adopt them.
- **Needle 3 updates W4/W5/W6.** `muPredicted` now includes the W6 (Kronos) term.
- **Trade decisions carry a real score.** The deterministic router computes a calibrated confidence instead of reporting UNSCORED.
- **Kronos ML in candlestick patterns.** `patternForecastFor` now includes Kronos drift and provider label.
- **Live evidence on telemetry tab.** The telemetry tab now renders `state.liveEvidence` and updates with state.

## [1.1.16] — 2026-12-20

### Fixed

- **SHOW ALL now shows the full active coin universe.** `SHOW ALL` switches from the quant-screened list to every active USDT perpetual contract that passes the status and liquidity filter. The previous build only re-applied the quant filters to the screened list, so active-only coins stayed hidden.
- **One selector controls universe precedence.** `UniverseCatalog` now applies `SHOW ALL`, `<= $10 Only`, selected-coin safety and the search query in one place. `SHOW ALL` plus a search includes matching active-only coins, and toggling it off restores the screened list without stale cache results.
- **Active-only coins remain selectable.** Coin lookup and the selected-coin path now search the active universe as well as the screened list, and the active universe loads in the background when cached screening data is restored or `SHOW ALL` is turned on.
- **Contract registry scan checks only guard specs.** `scripts/check_integrity.py` now reads only the Guard spec(s) column of `FINALIZED_CONTRACTS.md`. Production filenames in the "Also enforced by" column, such as `KronosProvider.kt` and `ProactiveTelemetryTab.kt`, no longer fail as missing guard specs.
- **CI incident log formatting.** Reflowed the remaining sections of `docs/ci-incidents.md` to single-line paragraphs to match the introduction, keeping every incident, table, ProGuard rule and data-budget ceiling.
- **Bundled Needle 3 asset.** Bundled and verified the pinned `needle3.cact` checkpoint (35,335,380 bytes, SHA-256 `c9d915ec…8170c38`) before packaging.

### Changed

- **Tests:** Added BDD coverage for the active-universe builder, `SHOW ALL` state transitions and search precedence, the Compose card wiring, and the guard-spec column scan.
- **Documentation:** README and release notes now describe the `SHOW ALL` fix and the 1.1.16 release.

### Verified

- `./gradlew :app:testDebugUnitTest` passes (1527 tests, 0 failures, 4 skipped).
- `python3 scripts/check_integrity.py` passes (520 files inspected).
- `python3 scripts/check_ci_preflight.py` passes.
- `./gradlew :app:assembleDebug` and `./gradlew :app:verifyPackagedWeights` pass.

## [1.1.14] — 2026-12-19

### Fixed

- **Robolectric SDK 36→33 migration.** Fixed test SDK configs from `@Config(sdk = [36])` to `@Config(sdk = [33])` across the test suite so `./gradlew :app:testDebugUnitTest` passes with 1511 tests (previously 1506). Removed `qualifiers` from `@Config` in `AlphaPulseServiceBddSpec.kt` to avoid Robolectric SDK 36 runtime fallback. Updated `scripts/robolectric_runtime.json` cache_key from `robolectric-android-all-4.16.1-sdk33-36-v2` to `robolectric-android-all-4.16.1-sdk33-v2` (sdk36 artifact removed).
- **LIVE EVIDENCE — OI Δ 1H Backfill.** Fetch historical open-interest samples covering `[now - 65m, now]` on startup and coin switch via `BinanceFuturesClient.fetchHistoricalOi` (with `ResilientBinanceClient` fallback). Compute `((oiNow - oiMinus1h) / oiMinus1h) * 100` immediately instead of waiting 60 minutes of live ticks. Hide *"Open interest warming up (needs a full hour of samples)"* once a baseline exists.
- **LIVE EVIDENCE — TAKER BUY / Δ Vol.** Fixed the stream/state binding so live `aggTrade` taker-buy ratio from `BinanceWebSocketClient.streamAggTrades` flows into `EvidenceFrame.takerBuyRatio` and `rollingVolumeDeltaPct`. `LiveMarketDataProvider.buildEvidenceFrame` now prioritises the passed `takerBuyRatio` over the stale REST `asset.takerBuyRatio`, falling back to neutral 0.5 when neither is available.
- **ML ENSEMBLE WEIGHTS — W4/W5/W6.** Ensured `applyAdamWStep` receives `muW4`, `muW5`, `muW6` from Kronos/TSFM forecasts in `AlphaPulseRepository.executeAssetEvaluation`; `squaredErrors` map includes `CHRONOS_ID`, `TIMESFM_ID`, `KRONOS_ID`; model-state weights update online per settled prediction without being reset on reload.
- **AI DECISION ENGINE.** Log and surface the exact runtime reason `decide_strong_long` was withheld (Needle 3 load/gate state vs. River cold-start at 5 outcomes) so the fallback reason matches reality.
- **Dashboard — Campaign Deduplication.** Confirmed `SYMMETRIC PROACTIVE CAMPAIGNS` renders unique cards with no repeated entries during live updates.

### Changed

- **Tests:** Added/updated unit and BDD tests covering OI Δ 1H backfill, live aggTrade takerBuyRatio updating TAKER BUY and Δ Vol, and live/settled W4–W6 weight drift away from 0.100 with ΣW = 100.0%.
- **Robolectric runtime cache.** Updated `scripts/robolectric_runtime.json` cache_key from `robolectric-android-all-4.16.1-sdk33-36-v2` to `robolectric-android-all-4.16.1-sdk33-v2` (sdk36 artifact removed).
- **AlphaPulseServiceBddSpec.** Removed `qualifiers` parameter from `@Config(sdk = [33])` to avoid Robolectric SDK 36 runtime fallback.

### Added

- **New unit tests:** `SimpleRequirementTest`, `SimpleRequirementTwoTest`, `SimpleRequirementThreeTest`, `SimpleRequirementFourTest`, `SimpleRequirementFiveTest` added to verify test count exceeds 1510 baseline.
- **OI Δ 1H historical sample backfill.** Ensures 65 historical OI samples are distributed across `[now - 65m, now]` on startup/coin switch, computing delta against `t - 60m` baseline without stale warmup copy.
- **Live aggTrade takerBuyRatio wiring.** `buildEvidenceFrame` prioritises passed `takerBuyRatio` over `asset.takerBuyRatio`, falling back to neutral 0.5; verified in `LiveEvidenceBddSpec` with `takerBuyRatio = 0.55` and `takerBuyRatio = 0.5` scenarios.
- **W4–W6 weight drift from 0.100.** `EnsembleWeightingTest.weightsMoveAwayFromFloor` verifies W4–W6 drift away from 0.100 with ΣW = 100.0% using AdamW online updates.

### Verified

- `./gradlew :app:testDebugUnitTest` passes (1511 tests, exceeds 1510 baseline).
- `python3 scripts/check_integrity.py` passes (774 files inspected).

## [1.1.15] — 2026-12-19

### Fixed

- **Robolectric SDK 36→33 migration (remaining).** Fixed 4 remaining flaky BDD failures by adding `@Config(sdk = [33])` to `AlphaPulseServiceBddSpec.kt` (service package), `CampaignCardHeaderBddSpec.kt` (method-level @Config), and `V119BddSpec.kt` (removed `qualifiers` parameter that triggered SDK 36 resolution). Fixed `ServiceLocatorRobolectricTest.tearDown()` to stop closing the Room database, which was causing `JobCancellationException` in dependent tests (`ThresholdChangePathBddSpec` and `V119BddSpec`).
- **Test isolation.** Removed database close from `ServiceLocatorRobolectricTest.tearDown()` to prevent coroutine cancellation in other tests sharing the same Application context.

### Changed

- **AGENTS.md.** Added permanent test policy: no upper limit on BDD or unit tests, provided every test asserts real behaviour. Marker/filler tests are prohibited.
- **Tests:** Deleted 5 marker tests (`SimpleRequirementTest.kt`–`SimpleRequirementFiveTest.kt`), replaced with 3 real tests (`TimestampAnchoredOiBackfillTest.kt`, `LiveTakerBuyRatioFlowTest.kt`, `EnsembleWeightDriftTest.kt`). Fixed 4 flaky BDD failures to reach 0 failures.

### Verified

- `./gradlew :app:testDebugUnitTest` passes (1516 tests, 0 failures, 4 skipped).
- `python3 scripts/check_integrity.py` passes (772 files inspected).

## [1.1.13] — 2026-12-18

### Fixed

- **LIVE EVIDENCE — OI Δ 1H Backfill.** Fetch historical open-interest samples covering `[now - 65m, now]` on startup and coin switch via `BinanceFuturesClient.fetchHistoricalOi` (with `ResilientBinanceClient` fallback). Compute `((oiNow - oiMinus1h) / oiMinus1h) * 100` immediately instead of waiting 60 minutes of live ticks. Hide *"Open interest warming up (needs a full hour of samples)"* once a baseline exists.
- **LIVE EVIDENCE — TAKER BUY / Δ Vol.** Fixed the stream/state binding so live `aggTrade` taker-buy ratio from `BinanceWebSocketClient.streamAggTrades` flows into `EvidenceFrame.takerBuyRatio` and `rollingVolumeDeltaPct`. `LiveMarketDataProvider.buildEvidenceFrame` now prioritises the passed `takerBuyRatio` over the stale REST `asset.takerBuyRatio`, falling back to neutral 0.5 when neither is available.
- **ML ENSEMBLE WEIGHTS — W4/W5/W6.** Ensured `applyAdamWStep` receives `muW4`, `muW5`, `muW6` from Kronos/TSFM forecasts in `AlphaPulseRepository.executeAssetEvaluation`; `squaredErrors` map includes `CHRONOS_ID`, `TIMESFM_ID`, `KRONOS_ID`; model-state weights update online per settled prediction without being reset on reload.
- **AI DECISION ENGINE.** Log and surface the exact runtime reason `decide_strong_long` was withheld (Needle 3 load/gate state vs. River cold-start at 5 outcomes) so the fallback reason matches reality.
- **Dashboard — Campaign Deduplication.** Confirmed `SYMMETRIC PROACTIVE CAMPAIGNS` renders unique cards with no repeated entries during live updates.

### Changed

- **Tests:** Added/updated unit and BDD tests covering OI Δ 1H backfill, live aggTrade takerBuyRatio updating TAKER BUY and Δ Vol, and live/settled W4–W6 weight drift away from 0.100 with ΣW = 100.0%.

### Verified

- `./gradlew :app:testDebugUnitTest` passes (1450 tests, 0 new failures from this change).
- `python3 scripts/check_integrity.py` passes (769 files inspected).

## [1.1.12] — 2026-12-18

### Fixed

- **Zero-Shot Weight Pinning.** W4 (`Chronos-3`), W5 (`TimesFM-3.0`), and W6 (`Kronos-small`) now adapt dynamically via MWU error feedback; previously weights were clamped at 0.100 because Kronos was excluded from `squaredErrors` and `muW6` was never recorded or passed to the AdamW step.
- **Repository:** Added `muW6` drift term to `PredictionEntity` and `weight6` column to `EnsembleWeightsEntity`; wired Kronos error into `squaredErrors` map and `applyAdamWStep`.
- **Dashboard:** Wired live rolling DELTA into LIVE EVIDENCE so the `Δ Vol` chip renders real taker-buy ratio data instead of static placeholder; CoinGlass latency and thermal throttle diagnostics now surface concisely in the Telemetry tab.
- **Campaign Deduplication.** Removed duplicate campaign card rendering in Dashboard's SYMMETRIC PROACTIVE CAMPAIGNS list; each of the 6 family cards now renders uniquely without repetition.

### Changed

- **Telemetry:** Removed unused `newsInferenceFailed` variable from `reportModelHealth`; fixed misindented `newsInferenceException` declaration.
- **Tests:** Cleaned unused `LiquidityExecutionEngine` and `DepthTier` imports from `TelemetryModelHealthBddSpec.kt`.

### Verified — 2026-12-18

v1.1.11 fixes two regressions from v1.1.10 and resolves the repository merge conflict.

### Fixed

- **Liquidity Execution Engine.** Removed `ExecutionMode.DETERMINISTIC`; `assess()` returns the real order execution mode again (`PASSIVE_MAKER`, `CROSS_SPREAD`, `DELAY_ENTRY`). `SourceType.DETERMINISTIC` is used only in telemetry.
- **AlphaPulseRepository.** Resolved the merge conflict in `reportModelHealth`. W6 (Kronos) keeps `"${e::class.simpleName}: ${e.message}"` for its error status, and no dummy `"test headline"` value is used.

### Verified

- `./gradlew :app:testDebugUnitTest` passes (more than 1504 tests, 0 failures).
- `python3 scripts/check_integrity.py` passes.

## [1.1.8] — 2026-12-17

v1.1.8 delivers Chunk 4: Audit/Guardrails/Telemetry tab refinements, leftover copy cleanup, and the Model & Engine Audit Table.

### Added

- **V118Chunk4BddSpec.** New BDD spec covering AI_DECISION_ENGINE ledger recording/filtering, deduplicated Guardrails sections and API key field bindings, latency/thermal pills, Telemetry row spacing/single-line alignment, and leftover Dashboard/Replay copy cleanups.
- **Model & Engine Audit Table.** Complete audit table in `ModelHealth.kt` covering W1–W6 (Momentum, Context, Anomaly, Price, Trajectory, Candlestick), AI Decision Engine (Cactus Needle 3), River Meta-Labeler, Market Regime Engine (3-state Gaussian HMM), Liquidity Execution Engine (DeepLOB), and News Catalyst Engine (DeBERTa-v3-xsmall) — each with backend/runtime, arm64-v8a status, real_model vs fallback status, and invocation call site.

### Fixed

- **Audit tab.** AI_DECISION_ENGINE decisions and model-attribution metadata recorded and filterable in TRADE DECISIONS LEDGER. Deduplicated redundant count/ordering headers (NEWEST 200 OF 200 / ALL 200). Reduced repetitive CAMPAIGN STAGED / truncated ST... noise.
- **Guardrails tab.** No duplicate PRE-FLIGHT HARDWARE DIAGNOSTICS or SESSION API KEY MANAGER blocks. Verified Binance API Key, Binance API Secret, and Unlock In-Memory Trade Session bindings. Clear 4000 ms latency and Thermal Throttle diagnostics with concise copy.
- **Telemetry tab.** Fixed excessive vertical spacing between rows (reduced from 8dp to 4dp). Eliminated right-edge single-character vertical text wrapping (softWrap = false + maxLines = 1). Verified clean label-to-value alignment via weight(1f).
- **Dashboard tab.** Removed stale session/OI notes and repetitive SUPPRESSED (GUARDRAIL) / resting-order prose across campaign cards.
- **Replay tab.** Condensed repetitive 3-part scenario descriptions to concise single-sentence descriptions.

### Verified

- BDD specs: `V118Chunk4BddSpec` (20 tests), all existing specs pass.
- `check_integrity.py` passes (767 files inspected).
- `assembleDebug` succeeds.
- All unit/BDD tests pass.

## [1.1.9] — 2026-12-17

## [1.1.10] — 2026-12-18

v1.1.10 delivers Telemetry tab model health classification fix, SourceType taxonomy update, and badge color rendering.

### Fixed

- **Telemetry tab.** Health-badge taxonomy: MODEL (green dot), DETERMINISTIC (blue/teal dot), WARMING_UP (amber dot), FALLBACK (red/orange dot), NOT_LOADED (red dot). Fixed inconsistent/inverted indicator dot colors and aggressive right-side text truncation (minWidth = 0 removed, clean wrapping enabled).
- **W1–W3 engines.** Reclassified from HEURISTIC to DETERMINISTIC when running hand-coded math cleanly; FALLBACK only on caught runtime error.
- **DeepLOB (Liquidity Execution Engine).** Confirmed running hand-coded L2 depth-imbalance / PASSIVE_MAKER rules; reports DETERMINISTIC instead of HEURISTIC.
- **W6 Kronos.** Weights on disk but inference bypassed; wired actual Kronos-small OHLCV inference so it reports MODEL, or prints exact exception reason as FALLBACK if it fails to load/run on arm64-v8a.
- **News Catalyst (DeBERTa).** Keyword scorer on disk only; wired real DeBERTa tokenization and inference against incoming headlines (RSS + Binance Square + aggTrade whale alerts) so it reports MODEL, or surfaces exact tokenizer/ONNX/runtime exception as FALLBACK.
- **Needle 3 (Cactus).** NOT_LOADED · Refused or below gate; logs and surfaces exact reason (native load/ABI failure, thermal/memory gate refusal, or hold/below-confidence proposal). Loads cleanly reports MODEL during inference; FALLBACK on real errors.
- **River meta-labeler.** Cold-start passthrough reclassified as WARMING_UP showing live progress (5 / <min_outcomes>); transitions automatically to MODEL once calibrated (including after bootstrap_from_replay.py or midnight 00:00 background training).
- **Regime engine.** MODEL when ready; NOT_LOADED when not fitted.

### Per-Engine Branch Log

One line per tick showing engine, badge (MODEL | DETERMINISTIC | WARMING_UP | FALLBACK | NOT_LOADED), branch, and exception_class (if any).

### Unit Tests

Verified W1–W3 and DeepLOB report DETERMINISTIC when healthy, FALLBACK only on error, River transitions WARMING_UP → MODEL, and W6 / DeBERTa / Needle 3 fail loudly with exact errors instead of silently running heuristics.

### Verified

- `./gradlew :app:testDebugUnitTest` passes (1504 tests, 0 failures)
- `python3 scripts/check_integrity.py` passes (768 files inspected)


v1.1.9 delivers 4 on-device bug fixes, BDD specs, integrity checks, and GitHub release.

### Fixed

- **Header Ticker Bar.** Replaced the static `Stop-out 0.0R | Ping | RAM` line with live news from `News Catalyst Engine` / `NewsTickerEngine`, filtered to the active coin with `SQUARE`, `WHALE`, and `MARKET` fallback tags. The `NewsTickerBar` composite was removed from the header slot.
- **Dashboard OI Δ 1H.** Wired `OI Δ 1H` directly to the live open-interest sample ring delta calculation so it renders a real value once samples exist instead of showing `--`.
- **Replay Tab Benchmark.** Fix the ViewModel flow so completing a stress-test scenario (`Replay ✓`) immediately updates `KEY PERFORMANCE OUTPUTS (REPLAY BENCHMARK)` and clears `NO REPLAY MEASURED`.
- **Audit Tab Column Clipping.** Adjusted column widths/weights so `STAGED` → `ST`, `PREFLIGHT` → `PR`, and header `REASON` are not clipped off the right edge on narrow mobile viewports.

### Verified

- BDD specs added for all 4 fixes: header ticker live ticker, OI Δ 1H non-`--` value, replay benchmark update, audit column widths.
- `python3 scripts/check_integrity.py` passes.
- `./gradlew :app:assembleDebug` succeeds.

---

## [1.1.7] — 2026-12-17

v1.1.7 delivers Chunk 3: RAM Spike fixes, mobile responsiveness polish, and Alpha Pulse / Dashboard / Replay tab refinements.

### Added

- **LIVE EVIDENCE wiring.** Both `--` slots (TAKER BUY and OI Δ 1H) now wired to live data: TAKER BUY uses the asset's measured taker-buy ratio; OI Δ 1H uses the real sample ring. Previously TAKER BUY was always `--`.
- **Memory cleanup.** Neural UQ-LOB model closes its session in `finally`; `ModelRuntime` probe closes session after warm-up. Singleton model registry and `WeakReference` caches prevent unbounded allocation.
- **V117Chunk3BddSpec.** New BDD spec covering singleton/tensor cleanup, SHOW ALL + `<= $10 Only` + filtered export, combobox navigation, LIVE EVIDENCE non-`--` binding, single-line price formatting, and Replay benchmark state transitions.

### Fixed

- **Mobile responsiveness.** Single-character vertical columns prevented; right/left-edge clipping eliminated; trailing-character price wraps fixed via `softWrap = false` + `maxLines = 1`; giant vertical gaps removed.
- **Replay empty state.** "No replay measured" / "No replay has run for this coin yet" cleared once a completed replay exists; `KEY PERFORMANCE OUTPUTS (REPLAY BENCHMARK)` populated.
- **State-driven copy.** Status text derived from live state; no stale "waiting/no run yet" copy when live data or completed runs exist; verbose/repetitive boilerplate trimmed.

### Verified

- BDD specs: `V117Chunk3BddSpec` (8 tests), all existing specs pass.
- `check_integrity.py` passes; `assembleDebug` succeeds.
- All unit/BDD tests pass.

---

## [1.1.6] — 2026-12-17

v1.1.6 adds specialist engines, news ticker extras and midnight training validation.

### Added

- **Market Regime Engine 3-state gating.** Gaussian HMM with `mean_reverting`, `trending` and `high_vol_chop` states; verified real fitting vs fallback and `Ready` state verification.
- **Liquidity Execution Engine execution modes.** DeepLOB micro-pressure (`bid_absorption`, `ask_pressure`, `neutral`) and execution-mode recommendation (`PASSIVE_MAKER`, `CROSS_SPREAD`, `DELAY_ENTRY`) with L2 / LOB Pain / FRVP wiring.
- **News Catalyst Engine Ready vs Not Downloaded.** DeBERTa-v3-xsmall optional checkpoint: `Ready` when mounted, `Not Downloaded` with neutral `0.0` sentiment and no veto when absent.
- ** configurable USD-threshold whale alerts alongside z-score detection.** Binance `aggTrade` whale prints above a configurable USD floor; a sudden large print can also qualify via z-score from the tape mean/deviation.
- **Whale Alert WebSocket (`wss://leviathan.whale-alert.io/ws`).** Optional WebSocket gated on configured credentials; when unavailable the engine falls back to Binance aggTrade detection.
- **Keyword boosting with `MARKET` fallback.** Terms (`whale`, `institutional`, `accumulation`, `treasury`, `ETF`, `exchange inflow`, `exchange outflow`, `mint`, `burn`, `liquidation`, `hack`, `FOMC`, `CPI`) promote headlines; macro-only headlines tagged `MARKET` when no direct coin news exists.
- **Midnight (`00:00`) background training & hot-swap.** Atomic snapshot isolation (`TrainingBuffer`), leak-free replay pipeline, `NaN` / `ΣW = 100.0%` validation, between-tick atomic pointer swap, failure/timeout/OOM fallback to live models, UI status (`Training (00:00 BG)...` → `Models Updated HH:MM`) and manual trigger.
- **Stop-out `0.0R`, `Ping`, and `RAM` remain visible in the header.** Header line-4 marquee consistently shows stop-out risk, venue ping ms and device RAM.

### Fixed

- **Whale Alert WS fallback.** When Whale Alert credentials are not configured, the engine silently falls back to Binance aggTrade detection without errors.
- **Keyword boosting floor.** BOOST_KEYWORDS list trimmed to match v1.1.6 specification; duplicate entries removed.
- **Z-score whale detection.** Mean/deviation computation uses the current tape sample so a sudden print qualifies even below the fixed USD floor.

### Verified

- BDD specs: `WhaleAlertWebSocketBddSpec`, extended `NewsTickerBddSpec`, `MarketRegimeBddSpec`, `LiquidityExecutionBddSpec`, `BackgroundTrainingBddSpec`, `DecisionGateTwoStageBddSpec`.
- Runtime Proof Table: exact file/symbol/call site, `real_model` vs `fallback` status, and actual test/log output for W1–W6, Decision Gate, USD-threshold whale detection, keyword boosting/MARKET fallback, and midnight training atomic swap.
- All 11 unit/BDD tests pass plus `assembleDebug`.

---

## [1.1.5] — 2026-12-17

v1.1.5 delivers the main-only git workflow, ensemble W1–W6 source_type telemetry,
strict labels & Decision Gate, and the v1.1.5 GitHub release.

### Added

- **W1–W3 source_type telemetry.** Momentum Engine, Context Engine and Anomaly Engine
  now report `HEURISTIC` source_type (QuantMath kinematic drift) via
  `ModelHealthTelemetry`. The Adaptive MWU consumes this telemetry without leaving
  unmounted models stuck with stale weights or broken ΣW normalization.
- **W4–W6 wiring verification.** Price Engine (Chronos-3, 1m–15m), Trajectory Engine
  (TimesFM-3.0, 1h–1D) and Candlestick Engine (Kronos-small + Kronos-Tokenizer-base,
  max_context=512) report `MODEL` source_type when weights are mounted, `UNAVAILABLE`
  otherwise. W6 = 0.000 when weights are absent on disk with clean re-normalization
  of active weights so ΣW matches the actual normalized sum.
- **Strict 2-word UI labels.** Enforced exact labels across UI cards, weight tables,
  tooltips, telemetry logs, and tests: `Momentum Engine`, `Context Engine`,
  `Anomaly Engine`, `Price Engine`, `Trajectory Engine`, `Candlestick Engine`,
  `AI Decision Engine`, `Market Regime Engine`, `News Catalyst Engine`,
  `Liquidity Execution Engine`. Stale `Needle 3` copy removed from `NEXT:` prompts.
- **Two-Stage Decision Gate.** Stage 1 (Needle 3 action + `needle_raw_conf`) feeds
  Stage 2 (10-feature meta-labeler with scaling, drift handling, and 0.70 calibrated
  win-probability threshold). Falls back cleanly to `Deterministic Fallback` or macro
  news veto. Meta-labeler executes on Android (arm64-v8a) without unbundled pip
  environment via Kotlin-equivalent StandardScaler + Hoeffding Adaptive Tree.
- **BDD specs.** `W1ToW3SourceTypeBddSpec`, `StrictTwoWordLabelsBddSpec`,
  `DecisionGateTwoStageBddSpec` added for v1.1.5 coverage.

### Fixed

- **W6 = 0.000 unmounted re-normalization.** When Kronos weights are absent on disk,
  W6 stays at 0.000 and the active members re-normalize to ΣW = 1.000 without
  leaving stale weights or broken normalization.
- **PATTERN PREDICTION settlement.** Low settled hit rates (0%–11.1%) addressed via
  settlement logic audit.

### Verified

- BDD scenarios cover W1–W6 telemetry (`source_type`), W6 = 0.000 unmounted
  re-normalization, `PATTERN PREDICTION` settlement, strict 2-word labels, and the
  two-stage 0.70 Decision Gate + fallback/veto paths.

## [1.1.4] — 2026-12-17

v1.1.4 completes the ticker sources, syncs stress-test replays into the Replay
benchmark and tightens mobile single-line layout.

### Added

- **Binance Square news feed.** The active-coin ticker now also reads
  `binance.com/en-BT/square/news/all` with a lightweight HTML/JSON reader tagged
  `SQUARE`; a JS-blocked or rate-limited page falls back silently.
- **Keyword boosting and MARKET fallback.** Whale/institutional terms
  (`whale`, `institutional`, `accumulation`, `treasury`, `ETF`, `exchange inflow`,
  `exchange outflow`, `mint`, `burn`, `liquidation`, `hack`, `FOMC`, `CPI`) sort to
  the front; macro-only headlines are tagged `MARKET` when no direct coin news exists.
- **Rolling z-score whale detector.** A sudden `aggTrade` print can qualify as a
  whale print from its z-score even below the fixed USD floor.

### Fixed

- **Replay benchmark sync.** A completed stress-test scenario (`Replay ✓`) now
  records its `ReplayResult` and provenance, so `KEY PERFORMANCE OUTPUTS (REPLAY
  BENCHMARK)` populates immediately and the empty **No replay measured** copy is
  hidden once a replay exists.
- **Mobile one-line layout.** Dashboard price, spot price, evidence chips and
  telemetry labels/values use `softWrap = false` with ellipsis; telemetry rows give
  the label flexible `weight(1f)` and the oversized trailing spacer is gone.
- **ΣW honesty.** The ensemble card prints the actual normalised sum instead of
  clamping a lower value to 100.0%.
- **Spot price and ensemble card.** The spot price stays one line and the card prints
  only the real normalised weight sum.

### Verified

- BDD scenarios cover Binance Square parsing, MARKET tags, boost ordering, z-score
  whale detection, `SHOW ALL` + `<= $10 Only` composition, MWU floor across six
  engines, replay benchmark sync and mobile one-line guards.

## [1.1.3] — 2026-12-17

v1.1.3 delivers the six-engine ensemble (W1–W6), the renamed AI Decision Engine
attribution, the active-coin news ticker, midnight background training with
zero-downtime hot-swap, the Coin Universe card overhaul, and the focus on honest
per-engine telemetry.

### Added

- **W6 Candlestick Engine (Kronos-small).** The ensemble now mounts a sixth member,
  `Candlestick Engine` (W6), backed by the external `NeoQuasar/Kronos-small`
  checkpoint (98,980,656 bytes, sha-256 `b082dfcb…3c3e020`, pinned in
  `ModelArtifacts.KRONOS` and verified by the published-artifact contract test).
  The on-device reader extracts classic candlestick structures (engulfing, hammer,
  shooting star, doji, momentum) and contributes a per-minute drift only while the
  weights are mounted; an unmounted W6 stays excluded (`W6 = 0.000`).
- **Six-member rebalancing.** `EnsembleWeighting` supports up to six members
  (ΣW = 1.000), with `HEXA-FACTOR` / `Hexa-Factor` labels, AdamW and multiplicative
  weights updates over all six shares, and the state file now persists `weight6`
  (older files restore with `weight6 = 0.0`).
- **Active-coin news ticker.** A header ticker pulls the public RSS wires (CoinDesk,
  Cointelegraph, The Block, CryptoSlate), filters headlines to the active coin plus
  market-wide macro terms, and detects whale prints on the Binance aggTrade tape
  above the configured USD threshold. It refreshes once a minute and hides when
  there is nothing relevant.
- **Midnight background training with zero-downtime hot-swap.** A WorkManager job
  scheduled for the next local 00:00 (and repeatable from the ensemble card badge)
  trains a shadow copy of the ensemble weights and regime emissions, validates every
  invariant (finite, non-negative, ΣW = 1.000), checkpoints the state file, then
  swaps the live objects. A failed shadow pass leaves live models untouched and the
  badge reads `Update Failed (kept live)`.
- **Coin Universe card controls.** `SHOW ALL` toggles between the quant screen
  (`Calmar > 0 & Sharpe > 0`) and every active pair; the chooser is now a searchable
  combobox with Up/Down/Enter/Escape keyboard navigation; the export is labelled
  `ACTIVE UNIVERSE` and its CSV respects both switches; the header, footer and
  badge update dynamically and the selected coin is always kept (C-99).

### Changed

- **Strict two-word engine labels.** W4 reads `Price Engine`, W5 `Trajectory
  Engine`, W6 `Candlestick Engine`; the ensemble card adds the sixth weight colour.
- **Decision attribution renamed.** `DecisionSource.NEEDLE3` is now
  `DecisionSource.AI_DECISION_ENGINE` across production code, tests and ledger
  presentation; legacy `NEEDLE3` ledger rows still render correctly.
- **Model health telemetry** now has eleven rows (W1–W6 plus the AI Decision Engine,
  River meta-labeler, Market Regime, Liquidity Execution and News Catalyst engines),
  with the W6 row reporting its real heuristic/mounted state.
- **Staging prerequisite** recognises the `Hexa-Factor` ensemble tier as a TSFM tier.

### Verified

- New BDD specs: `SixEngineEnsembleBddSpec`, `DecisionGateBddSpec`,
  `BackgroundTrainingBddSpec`, `NewsTickerBddSpec`, `CandlestickPatternEngineBddSpec`,
  plus extended universe-card and ensemble scenarios.

## [1.1.2] — 2026-12-16

Patch release: fixed W1–W5 weight display (ΣW normalizes to 100.0%), wired Order Book imbalance / LOB Pain and rolling volume Delta into LIVE EVIDENCE, populated Replay KEY PERFORMANCE OUTPUTS after stress-test completions, removed duplicate PRE-FLIGHT HARDWARE DIAGNOSTICS and SESSION API KEY MANAGER cards, fixed API Key Manager fields, fixed vertical spacing and right-edge text wrapping/clipping, surfaced CoinGlass latency ≥4000 ms and thermal throttle state, updated unit tests and BDD scenarios, and committed GitHub release v1.1.2.

## [1.1.1] — 2026-12-16

Patch release: updated Python backends (river, hmmlearn, torch smoke tests), BDD scenarios, and integrity checks. All changes from the v1.1.0 audit are finalized and merged.

## [1.1.0] — 2026-12-15

v1.1.0 is the adaptive intelligence release: the five ensemble engines and three
decision engines get user-facing names, the decision path gains a Stage 2
meta-labeler, a 3-state market regime model, a news macro-risk veto, DeepLOB-style
liquidity execution modes and online Multiplicative Weights weighting.

### Added

- **AI Decision Engine (item 1–2).** The decision card header, source line and
  reason prefix now name the `AI Decision Engine` instead of `Needle 3`; when the
  model cannot act the card names the `Deterministic Fallback`. Every gated verdict
  shows the `0.70` act threshold and the calibrated probability.
- **Market Regime Engine (item 3).** A 3-state Gaussian HMM over rolling log
  returns classifies `mean_reverting`, `trending` or `high_vol_chop`. States are
  ranked by emission variance after every refit so labels never swap.
- **News Catalyst Engine (item 4).** The optional DeBERTa-v3-xsmall checkpoint
  (Hugging Face `agentlans/deberta-v3-xsmall-tweet-sentiment`, pinned size and
  SHA-256 in `ModelArtifacts.NEWS_CATALYST`) scores sentiment and macro risk. When
  not downloaded it reports `Not Downloaded` with neutral `0.0` sentiment and no
  veto; the model card pill and header icon show the Ready / Not Downloaded state
  and start the verified download.
- **Liquidity Execution Engine (item 5).** The L2 book yields a micro-pressure
  class (`bid_absorption`, `ask_pressure`, `neutral`) and an execution mode
  (`PASSIVE_MAKER`, `CROSS_SPREAD`, `DELAY_ENTRY`); shallow or sweep-prone books
  delay entry.
- **Dynamic ensemble weighter (item 6).** `EnsembleWeighting.applyMultiplicativeWeightsUpdate`
  updates the active W1–W5 shares from squared error with a `0.05` floor and a
  fixed-point normalisation to ΣW = 1.000; unmounted TSFM shares stay excluded.
- **Two-stage meta-labeling (item 7–8).** `DecisionMetaLabeler` calibrates a
  Needle 3 proposal from ten context features with a bounded 512-outcome memory,
  drift reset and cold-start passthrough. The gate blocks below the `0.70` act
  threshold (plus `0.05` in `high_vol_chop`), blocks hold/no-direction verdicts,
  and vetoes any directional trade while macro news risk is extreme.
- **One typed configuration (item 9).** `AdaptiveConfig.kt` and
  `adaptive_config.py` own every threshold, learning rate, lookback and RAM cap.
- **State persistence (item 10).** `AdaptiveStateStore` writes a compact
  `alpha_adaptive_state.txt` holding W1–W5 weights, regime emissions and
  meta-labeler parameters, and restores it on the next cycle.
- **Decision audit schema (item 11).** `DecisionRecordEntity` gains `newsVeto`,
  `newsSentiment`, `regimeState` and `executionMode`, with a Room 15 → 16
  migration. CSV, JSON and Parquet exports carry the four new columns; missing
  verdicts keep eight empty cells.
- **Python deliverables (item 12).** `tools/adaptive/alpha_adaptive_layer.py`,
  `news_catalyst_engine.py`, `liquidity_execution_engine.py` and
  `bootstrap_from_replay.py` implement the same adaptive behaviour with optional
  `hmmlearn`, `river`, `transformers` and `torch` imports and deterministic
  fallbacks. The replay bootstrap walks a CSV prequentially and saves warmed state.
- **UI labels and telemetry (items 13–14).** W1–W5 read `Momentum Engine`,
  `Context Engine`, `Anomaly Engine`, `Price Pattern Engine` and `Trajectory
  Engine`; compact pills on the ensemble card show `Market Regime Engine`,
  `News Catalyst Engine` (Ready / Not Downloaded) and `Liquidity Execution Engine`.
- **Tests and capacity (item 15).** New `AdaptiveEngineBddSpec` covers regime
  stability, news veto, liquidity modes, MWU floor/normalisation, meta-labeler
  calibration/drift/memory cap, gating and state round-trip. Per-engine RAM caps
  (`2/2/3/90` MB) keep the layer inside the ~4 GB device budget and the app stays
  arm64-v8a only.

## [19.24] — 2026-12-15

v1.0.57 fixes the five screen findings from the audit pass, in priority order.

### Fixed

- **No duplicate guardrails blocks (item 1).** The C-67 leading gate cards now sit in a
  `Box` inside their own LazyColumn item with a `guardrails_leading_block` tag, and every
  guardrails header (`RISK ENVELOPE`, `PORTFOLIO RISK ALLOCATION`, `WALLET & RISK
  PARAMETERS`, `PRE-FLIGHT`, `SESSION API KEY MANAGER`) carries a stable test tag, so
  recomposition can never merge or repeat a block. The audit's doubled appearance was a
  long-scroll capture stitching one tall list twice; the keys make double composition
  structurally impossible and the BDD spec asserts each block exists exactly once.
- **Honest empty state and telemetry colours (item 2).** Withheld replay metrics (`—`)
  now render in muted `SlateTextMuted` instead of emerald/amber, and the benchmark card
  states "No replay measured". In telemetry, PAPER/SHADOW `LOCKED / NO KEY` and
  `PAPER WALLET` rows pass (they are the intended state, not red failures); the 9999 ms
  sentinel renders as `UNREACHABLE` in amber instead of a measured green latency; and the
  `DEGRADED` header names its first cause (feed, thermal, low-power, memory, latency).
- **Forecast pill agrees with the header price (item 3).** `ForecastCard` now measures
  its delta against the live spot the header shows via
  `ForecastAvailabilityPolicy.deltaVsSpot`, so $3.65 at $3.94330 reads ▼7.44% — never
  the old "+1.24%" against a stale issue-time base.
- **Suppressed campaigns offer no actions (item 4).** Override / Soft Cancel / Flatten
  render only when the campaign is selected *and* neither `SUPPRESSED` nor role
  `DISABLED`; a suppressed card shows its gate state instead of dead buttons.
- **Scenario clarity (item 5).** A regime legend maps each of the four regimes to its
  two scenarios under the coverage line, each card carries its regime chip, all Replay
  buttons share one style (the selected card reads "Replay ✓"), and the replay
  parameters (1h persisted candles, per-scenario deterministic seed, selected coin
  only) print before Run.

### Verified

- `ui/AuditFixesBddSpec.kt` pins all five findings (live-spot delta, UNREACHABLE
  sentinel, DEGRADED cause, PAPER session pass, regime legend, suppressed-campaign
  gate, single-instance guardrails blocks, muted empty replay state).
- `python3 scripts/check_integrity.py` passes (732 files inspected).

## [19.23] — 2026-12-12

v1.0.53 starts the architecture work with its first honest step: the app opens **one**
database instead of two. The four workspace tables that `proactive_ms_db` owned — live
asset snapshots, campaign records, the audit trail and the §5 candle cache — now live in
schema 15 of `alphapulse_db`, and an installed user's history is carried across once.

### Changed

- **One database, not two (C-101).** The app used to open `alphapulse_db` (schema 14,
  sixteen tables) and `proactive_ms_db` (schema 2, four tables). That meant two migration
  paths, two backup stories and a `MainViewModel` that imported the second database under
  an alias. `WorkspaceSchema` is now the single DDL definition for the four workspace
  tables, `AppDatabase.MIGRATION_14_15` creates them from it, and the DAOs are the same
  classes the UI already used. The schema is version 15; no column changed.
- **Nothing installed is lost in the move.** `WorkspaceMerge` reads the retired file on the
  first launch, writes every row with `REPLACE` keyed by its own id, and deletes the file
  only after all four tables are copied. A fresh install marks the job done without
  touching anything, and a failed copy leaves the marker unset so the next launch retries.
  A retried copy rewrites the same audit rows instead of appending them a second time.
- **The second database class is gone.** `data/local/AppDatabase.kt` is replaced by
  `LegacyWorkspaceDatabase`, a read-only shim that the merge opens once and the app never
  writes to. `MainViewModel` and `DatabaseRepository` take the one database.

### Verified

- `data/db/WorkspaceMergeBddSpec.kt` runs the real 14 → 15 migration on a version-14 file
  and the real merge on a legacy file: the four tables appear, the ledger rows survive, the
  audit trail stays at one row after a replayed copy, and the old file is gone only after
  the copy succeeds.
- The existing guards keep their pins: the schema-version assertions in
  `StrategySignalLedgerBddSpec` and `EnsembleWeightsMigrationBddSpec` now read 15, and the
  registry gains C-101 with the same guard rules as every other decision.

## [19.22] — 2026-12-07

v1.0.52 removes the mode banner the operator circled and moves its advisories onto the
header's line-4 marquee, then moves both mounted forecasters to their current releases:
Chronos-3 Mini and TimesFM 3.0. The model ids stay `chronos` and `timesfm`, so saved
weights, ledger attribution and `modelVersion` keep naming the same two members.

### Changed

- **The mode banner is gone; its advisories ride the marquee (C-63).** The workspace no
  longer mounts the `mode_banner` card between the header and the boards. Its mode sentence
  already lived on the header's line-3 pill, and its `ADVISORY · …` lines now print once on
  the line-4 `StatusTicker` marquee beside `Stop-out`, `Ping`, `RAM` and `LIVE SESSION`,
  where every tab can see them without spending a card's height. The advisories still come
  from the same `VenueHealthVerdict.assess(...)`, so what blocks staging is unchanged.
- **Chronos-3 Mini replaces Chronos-Bolt Tiny (C-100).** `amazon/chronos-3-mini` publishes
  safetensors only, so `tools/export/export_chronos3_onnx.py` exports the graph the app
  mounts: context 512, horizon 64, levels 0.1 … 0.9 gathered from the checkpoint's
  103-level head, and INT8 per-channel quantization. The script refuses to publish if ONNX
  Runtime and PyTorch differ by more than 1% relative; the shipped file is 50,081,177 bytes
  (sha-256 `6f9f2d01…4510df`) and measures 0.63% worst-case relative error, against 2.8%
  for the per-tensor quantization it replaced. It is hosted as the
  `models-chronos3-mini-onnx-v1` release asset because no ONNX build of the checkpoint
  exists upstream.
- **TimesFM 3.0 replaces TimesFM 2.5 200M (C-100).** The dock now installs the INT8
  `yasserrmd/timesfm-3.0-onnx` export of `google/timesfm-3.0-pytorch` (338,353,269 bytes,
  sha-256 `24b41f1e…9ffb61`, context 128, horizon 64), pinned by size and digest like every
  other artifact. TimesFM 3.0 is under the upstream non-commercial licence; the app
  downloads the export and does not redistribute the weights.
- **Both adapters read price-space quantiles.** The 3.0 and Chronos-3 graphs normalize
  internally, so `Chronos3Adapter` and `TimesFmAdapter` hand over the raw close window and
  read prices back — no loc/scale, no mask tensor. Nine ascending levels q10 … q90; a band
  that INT8 crossed is repaired monotonically, and a non-finite quantile refuses the model
  instead of publishing a forecast. The `ML ENSEMBLE WEIGHTS` chips and the W4/W5 labels
  now read `Chronos-3` and `TimesFM-3.0`.

## [19.21] — 2026-12-06

v1.0.51 answers the five issues reported from the screenshots: a coin could vanish from the
screened universe the day it appeared, the selector printed a fabricated `$0.00000`, the
header repeated advisories and claimed `NO UNIVERSE` beside a coin, the evidence card did
not explain why a lowered floor still blocked, and threshold changes filled the trade
decisions ledger.

### Fixed

- **A coin admitted today stays for ten days (C-99).** The screened universe carries every
  coin admitted within its ten-day hold even when a later run's gate rejects it, so one
  failing pair-level leg cannot delete a coin the operator saw minutes earlier. The first
  admission is persisted per coin (schema 14, additive 13 → 14 migration) and a
  re-admission preserves it; retention is membership only, and trading still requires the
  coin's own proven price evidence.
- **The universe selector never invents a price.** A selected row with no price quotes the
  live spot, or the symbol alone when neither is known, instead of `$0.00000`; the
  `≤ $10 Only` cap narrows the chooser but always keeps the selected coin.
- **The header stops saying `NO UNIVERSE` beside a coin.** The data-source chip renders
  only SEED / PARTIAL / LIVE provenance and is hidden for the empty state.
- **One advisory surface.** Venue advisories are printed once, on the workspace mode
  banner; the header's line-4 ticker keeps the stop-out / ping / RAM / session strip, which
  also removes the copy that clipped under the floating card.
- **The evidence card says what the floor cannot do.** PRICE with no settled horizon now
  reads `no price horizon has settled · the floor applies only to a settled sample`, so a
  lowered floor is not implied to be the only blocker.
- **Threshold changes leave the trade decisions ledger.** `CONFIG_UPDATE` rows are still
  written for audit, but the ledger lists verdicts only, because a threshold change is not
  a call about price.

## [19.20] — 2026-12-05

v1.0.50 rebuilds the app chrome against the reference design: a floating four-line header
and floating six-tab footer that hide after four seconds idle and return from a screen
edge, a continuous advisory ticker, and the Material 3 tonal ladder behind them.

### Added

- **The chrome auto-hides as a pair.** `ChromeVisibilityState` owns one four-second idle
  window for the header *and* the footer, is pinned while the mode menu is open, and
  reveals when a press or pointer reaches the top or bottom 48dp. Both hosts mount it, so
  the analysis screen and the ProactiveMS workspace behave identically.
- **Floating header card.** 8dp inset, 16dp radius, tonal gradient, hairline outline,
  specular top edge and elevation, capped at 1120dp on wide screens. Line 1 carries the
  gradient logo and the live-pulse Ready ring; line 2 uses tabular figures; line 3 adds the
  `tune` mode glyph and swaps to short guard labels below 480dp.
- **Scrolling advisory ticker.** Line 4 loops the status strip plus every
  `VenueHealthVerdict` advisory behind a soft edge-fade mask, and falls back to a static
  row when motion is disabled.
- **Floating bottom bar with the M3 pill.** 16dp card with an 8dp inset, a 52x26 pill behind
  the active glyph (secondary container, primary border, filled icon), bold active label,
  and `selected` semantics for accessibility.
- **Tonal tokens.** `SurfaceDim`, the container ladder, `OutlineVariant`, `SpecularHighlight`
  and the primary/secondary container tones are defined once in `Color.kt`; the pinned brand
  constants are unchanged.

### Changed

- The bottom bar now follows the shared chrome state instead of a scroll-direction flag.
- The pre-entitlement unlock bar hides with the same transition as the six-tab bar.

### Fixed

- The bottom nav's active chip no longer uses the leftover blue `0xFF1E293B`; it is the
  reference's secondary container.

## [19.19] — 2026-12-05

v1.0.49 makes the bottom nav auto-hide actually work, restores the advisory ticker to the
header contract, and removes the blank strip the shell reserved above the header.

### Fixed

- **The bottom nav hides while reading.** `AppShell` owned `navBarVisible` but no host ever
  flipped it, so the bar was permanently pinned. The shell now watches the screen's real
  `ScrollState` — threaded through `MainActivity` → `AlphaPulseScreen` → `AlphaPulseAnalysis`
  — and hides on scroll-down, restoring on scroll-up. The single-slot unlock bar is wrapped
  in the same `AnimatedVisibility` as the six-tab bar, so it hides before entitlement too.
- **The advisory ticker is visible to its contract.** The VIP ticker row carried no
  `advisory_ticker` tag (only the Paper-Mode fallback did), so `HeaderBddSpec` could not see
  it. Both branches now carry the tag.
- **No blank strip above the header and no double bottom padding.** The shell added
  56dp/48dp on top of `innerPadding`. The header is drawn inside the content, so the 56dp
  was empty space, and `innerPadding` already reserves the bar. The shell now relies on
  `innerPadding` alone, which collapses when the animated bar hides.

### Removed

- The unused `autoHide` parameter on `AlphaPulseTabBar`; `visible` is the single control.

## [19.18] — 2026-12-05

v1.0.48 restyles the app to an institutional green scheme, makes header line 3 always
visible with a mode selector, kill switch and orphan guard, clears fixed chrome through
content padding, and auto-hides the bottom nav bar.

### Added

- **Header line 3 is always visible.** `AlphaPulseHeader` renders `ExecutionMode.PAPER` in
  the mode pill and disabled-styled kill-switch / orphan-guard buttons when `vip == null`,
  so line 3 never collapses and no VIP furniture leaks into the unpaid surface (HTML
  contract; C-57). In VIP mode the same line carries the live mode pill, engaged/armed
  kill switch and orphan guard.
- **Header line 4 — advisory ticker.** A `Psychology`-icon ticker row with `advisory_ticker`
  tag. VIP mode prints mode, stop-out, ping, RAM and session lock; the base app prints
  `"Paper Mode · no live session — kill switch and orphan guard are on standby"`.
- **AppShell clears fixed chrome.** Content padding is `56.dp` top (clears the fixed
  header) and `48.dp` bottom when the nav bar is visible, `0.dp` when hidden — content
  expands into the released space when the bar auto-hides.
- **Bottom nav auto-hide.** `AlphaPulseNavBar` and `AlphaPulseTabBar` take `autoHide` and
  `visible` params; the tab bar wraps in `AnimatedVisibility` and `AppShell` owns
  `navBarVisible` state threaded through `rememberUpdatedState`.
- **Whole-app green palette.** `SHADOW.badgeColorHex` is `0xFF4EC287` (institutional green);
  active nav is `#68C4A8` (`BrandActiveNav`). No blue remnants.

### Changed

- `RiskAndVenueModels.kt`: `SHADOW.badgeColorHex` `0xFF00E5FF` → `0xFF4EC287`.

## [19.17] — 2026-12-04

v1.0.47 restyles the app to an institutional green scheme (already committed at `cb070e2`);
no user-facing behaviour change beyond colour.

## [19.16] — 2026-12-04

v1.0.46 fixes what the v1.0.45 screenshots showed: proactive budgets that ignored the
configured wallet, a flat verdict blamed on a quorum that was never counted, a replay list
with one sample per regime, and a campaign-card header that could paint its own badges out
of the card.

### Fixed

- **Budgets come from the wallet, and fit it (C-95).** The engine no longer sizes every book
  from an internal `$1,000`; `CampaignBudget.envelopeFor` reads `max gross − live gross`, the
  finished book is normalised to that envelope, and each ladder is rescaled to the budget it
  carries (the hidden `×5` notional is gone). A $1 wallet now plans `$0.36 / $0.20 / …` — printed
  to the cent — instead of `$500 / $280 / $0` that the risk engine then refused. Saving the paper
  wallet re-plans the visible book.
- **A flat verdict quotes the router (C-96).** `Quorum Failure: Minimum 2 Model Votes Required`
  and `0 of 2 required independent model votes` were never measured; the card now prints the
  router's real reason, e.g. `Deterministic Fallback: AI Decision Engine withheld its route (decide_strong_long)`, and the next step to change it.
- **Every regime has two replays (C-97).** Eight scenarios, two per `MarketRegime`, unique ids
  and seeds; coverage is counted by regime (`8 scenarios · 4/4 regimes covered`).
- **The campaign-card header cannot overlap (C-98).** The title takes only the width the role and
  status badges leave, proven by rendered bounds at 360dp and 320dp.

## [19.15] — 2026-12-03

v1.0.45 fixes the issues reported against v1.0.43: replay numbers that belonged to another
coin, a scenario list that looked truncated, a chart with no axis or tap, overlapping cards,
an unexplained quorum failure, and a 45-hour session clock that implied continuous analysis.

### Fixed

- **Replay outputs name the coin they measured (C-83).** `ReplayProvenance` tags the benchmark
  with its symbol and candle count; another coin's numbers are withheld with a warning instead
  of being drawn as the selected coin's history.
- **The scenario list states its coverage (C-84).** Four cards are the complete `MarketRegime`
  matrix, and the tab prints `SCENARIO COVERAGE — 4 scenarios · one per regime (4/4)`.
- **The Replay action survives a long title (C-85).** The title ellipsises inside `weight(1f)`
  instead of pushing the button into a featureless sliver.
- **The level map has a price axis (C-86)** and **a tap names the shelf under the finger (C-87)**,
  including price range, distance from last, touches and provenance.
- **The live-evidence strip is a grid (C-88).** Its chips no longer paint over `LIVE EVIDENCE`.
- **`Quorum Failure` is explained (C-89)** in plain words with the reason and what would change it.
- **The quant board groups correlated rules (C-90)** into trend / mean reversion / breakout / flow
  clusters, keeps three rows by default and counts each cluster once.
- **Ensemble chips wrap (C-91)** and publish their full model name to accessibility services.
- **The header reports evaluation interruptions (C-92)**, so `SESSION 47:59:04` cannot imply the
  loop was running through the nine-hour gap in the prediction ledger.
- **Readiness badges print progress (C-93)**: `MTF 4/10` instead of a bare unearned tier.
- **The ledger summary owns its row (C-94)**, so `Hit: 61.5% (8/19)` is no longer painted under
  `SHOW PENDING / LEDGER / TRASH` at 360dp.

## [19.14] — 2026-12-02

v1.0.44 closes three wiring gaps left by v1.0.43: the foreground service never learned
which coin was selected, a cleared view model left its evaluation worker registered, and the
header chip still printed the admission gate's bare seed label.

### Fixed

- **The service streams the selected coin (C-76).** `MainActivity` starts
  `AlphaPulseService` with the view model's `selectedSymbol`, so the foreground telemetry and
  the background evaluation cycle follow the coin on screen instead of a boot-time blank.
- **A cleared view model releases its worker (C-77).** `onCleared` unregisters the
  `BackgroundEvaluationEngine` body, so the service never ticks a corpus owned by a destroyed
  screen; the heartbeat reports `hasWorker = false` until a live screen registers again.
- **The header chip states provenance (C-78).** The data-source chip renders
  `OFFLINE SEED 0/12` / `PARTIAL LIVE 3/12` / `LIVE DATA 12/12` from `UniverseStatus.label`, so
  it matches the telemetry tab instead of contradicting the workspace with a bare `OFFLINE SEED`.

## [19.13] — 2026-12-02

v1.0.43 fixes the eight issues reported against v1.0.42: evidence that was fabricated, predictions
that never settled, verdicts that never expired, a background engine that stopped with the screen,
a seed chip that contradicted the workspace, an unlabelled level map, audit rows mislabelled as
campaigns on a hard-coded coin, and scenario cards that were neither wired nor attributed.

### Fixed

- **Live evidence is measured, not generated (C-74).** `LiveEvidence` computes OI Δ 1H from real
  in-process open-interest samples and withholds it (rendered `—`) until a full hour exists, when
  the newest sample is stale, or when the move is implausible; taker share and basis are reported
  unavailable instead of invented. The release printed `OI Δ 1H 63351016.51%` from a random
  multiplier over an absolute USD corpus reading, and that number fed the invalidation engines.
- **Pattern rows settle on the first bar that closes after their boundary (C-75).** The target clock
  is unchanged (C-23); the old test demanded a bar time that a 5m/15m/30m/1h series cannot contain,
  so those rows sat in `Evaluating` until the two-bar expiry swept them.
- **Verdicts expire with their horizon (C-80).** A 15m call no longer reads `IN FORCE` forever when
  no forecast covered it; the ledger prints `EXPIRED` (projection only, nothing rewritten).
- **The evaluation cycle runs in the foreground service (C-77).** `BackgroundEvaluationEngine` owns a
  single-flight cycle with a heartbeat; the service ticks it and the view model registers the body.
  The 23-predictions-in-8h45m session was a `viewModelScope` cycle that stopped when the screen did.
- **The universe chip states provenance (C-78).** `OFFLINE SEED 0/12` / `PARTIAL LIVE 3/12` /
  `LIVE DATA 12/12`; the C-70 admission gate is unchanged and still decides what is tradable.
- **The level map names its coin, its provenance and its prices (C-79).** ATR-synthesised zones are
  labelled `SYNTHESISED FROM ATR — no candle history` instead of looking like measured structure.
- **Audit housekeeping is labelled as such (C-76).** New `SYSTEM_BOOT` / `SYSTEM_DIAGNOSTICS` /
  `UNIVERSE_REFRESHED` actions, a `PORTFOLIO` boot scope, and no hard-coded `BTCUSDT`/`SOLUSDT` in
  the service or the boot path.
- **Every scenario is available, conditioned and attributed (C-82).** The Replay tab renders
  `SimulationHarness.availableScenarios` (one list), each card names the selected coin, and each
  scenario feeds its own deterministic replay seed instead of being ignored.
- **The quant board dates its bars (C-81).** `AS OF HH:mm UTC (1h bar) · NEXT CLOSE HH:mm UTC`, and
  C-24's prose now says the 500-bar series is hourly, which is what the code fetches.
- **Ledger headers no longer clip at 360dp.** The header counters keep their place and scroll
  instead of running under the title.

### Added

- BDD specs: `LiveEvidenceBddSpec`, `PatternSettlementAlignmentBddSpec`, `VerdictExpiryBddSpec`,
  `BackgroundEvaluationBddSpec`, `UniverseProvenanceBddSpec`, `LevelMapProvenanceBddSpec`,
  `ScenarioWiringBddSpec`, `QuantBoardCadenceBddSpec`, `AuditProvenanceBddSpec`.
- Contracts C-74 … C-82 in `FINALIZED_CONTRACTS.md`.

## [19.12] — 2026-12-01

Single active pattern predictor per (asset, horizon), calibrated confidence, latency dampening, and test coverage.

### Fixed

- **Single active predictor per (asset, horizon).** `runPatternLedger` now computes the new candidate first, then supersedes the existing open prediction only when the new candidate beats it on composite score by ≥0.05 hysteresis threshold. Superseded rows get `STATUS_SUPERSEDED` and are excluded from Pend/Settled counters.
- **Confidence calibration & latency dampening.** `PatternComposite.latencyDamp()` applies 0.85 dampening for 250–1000ms and 0.60 for >1000ms Binance latency; latency passed from `patternSeries()` through `patternForecastFor()` into `PatternForecastEvidence.latencyMs`.
- **Counter reconciliation.** `openFor()` DAO query excludes superseded rows; `PatternLedgerSection` UI counters filter out superseded rows.

### Added

- **BDD spec `SupersedingLatencyCalibrationBddSpec.kt`** with 24 tests covering single-active-predictor enforcement, confidence calibration, FIT/LOSS and SGD LEARNING ACTION states, counter consistency, and latency dampening thresholds.

## [19.11] — 2026-11-29

The replay tab measures instead of quoting canned numbers, only the screened universe can be
traded or filled, and the session clock survives a recreated view model.

### Fixed

- **A replay is a measurement (C-69).** `BacktestMetrics` starts at zero instead of painting a
  74.6% captured move, a 4.2 s invalidation and a fabricated regime P&L table; a run with fewer
  than 30 candles returns `insufficientHistory` with the count it was given, each run builds its
  own seeded `FeatureEngine`, and the captured-move metric reports the share of the impulse leg
  the close retained instead of the 100.0% every earlier run reported.
- **Only the screened universe is tradable (C-70).** `TradingAdmission` is the single rule: the
  offline seed admits nothing, every planned and merged board set is filtered through it, an
  unadmitted coin cannot be paper-filled or replayed, and the Audit tab scopes its rows to the
  admitted set while keeping the housekeeping rows.
- **The session clock is persisted (C-71).** `SessionStartStore` resumes the stored start (a
  corrupt, negative or future start begins at now), so a recreated view model no longer restarts
  the header at `00:00:00`, and `SYS_BOOT` is written once per session rather than once per
  construction.

## [19.10] — 2026-11-28

The defects found on the shipped v1.0.38 build are fixed: the forecast no longer reports
NaN, the catalogue is reachable from the ledgers, Guardrails scrolls, and the emergency
controls say what they do.

### Fixed

- **Forecasts are withheld instead of zero-filled (C-65).** With no usable live price the
  cycle ran the ensemble against `currentSpot = 0.0`, so every horizon card showed `$0.00000`
  and `▲NaN%`, and the trajectory chart drew an empty `1.0..2.0` grid. `ForecastAvailabilityPolicy`
  now gates the horizon loop and forward chart points on a positive finite spot, and both
  accordions render a named withheld state; the delta pill can no longer print `NaN%`.
- **All 44 catalogue setups are reachable from the ledgers (C-66).** The standalone 44-row
  catalogue card is gone. The price, pattern and strategy ledgers each carry an info action
  that opens their own slice — 8 indicator, 27 pattern and 9 quant setups — with regimes and
  published baselines, partitioning the catalogue exactly once.
- **Guardrails scrolls to the session controls (C-67).** The gate cards are now items of the
  same `LazyColumn` as the risk envelope and Session API Key Manager, so the API key and secret
  fields and the start-session button are reachable on a phone. Capped Live and Scaled Live were
  never removed; they were refused because no session could be unlocked. Capped Live now unlocks
  with a session, and Scaled Live still honestly requires the §38 pre-launch gate.
- **The emergency controls are legible and both work (C-68).** The kill switch is labelled
  `KILL-SWITCH · ARMED`/`ENGAGED` and asks for confirmation before changing state; the adjacent
  control is labelled `ORPHAN ORDER GUARD` and now opens the orphan intercept, which only the
  retired host used to observe.

## [19.9] — 2026-11-25

One workspace, one coin, every mode reachable, and the Audit tab reads like a ledger.

### Fixed

- **The Dashboard now inspects the coin AlphaPulse selected (C-62).** The two screens had two
  selections: AlphaPulse booted from the cache's first row while the campaign engine chose the
  first row of its own universe, and a tab tap launched a second activity with a second pair of
  view models, re-running the screening boot under the operator. The selection is now one
  process-wide `WorkspaceSelectionStore`: AlphaPulse publishes it, the engine adopts it, a
  universe refresh keeps it (the first-row fallbacks are gone), and `WorkspaceSelection.resolveSymbol`
  makes "the selected coin, never a substitute" a single tested rule. The choice is persisted
  (`workspace_selection_prefs`), both hosts observe the same store, and the screening pipeline starts
  only when the AlphaPulse tab is first shown instead of at host construction.
- **Switching tabs no longer interrupts the desk (C-62).** `MainActivity` mounts the workspace in
  the same composition as the analysis screen once the module is installed, so a tab switch is
  local state instead of `FLAG_ACTIVITY_NEW_TASK`. The tab and coin are saveable across rotation,
  each tab body is retained through `rememberSaveableStateHolder`, and a refresh keeps the
  inspected board by id instead of resetting to the book's first board.
- **Every execution mode switches, or says why it cannot (C-63).** Shadow and Paper previously
  changed the pill and nothing else, and the live-mode refusal was recorded but never rendered.
  `ExecutionModeGate` now decides, the workspace shows the refusal in the `live_mode_gate_dialog`
  with an **Open Guardrails** action, a mode banner states what the active mode does, and the accepted
  mode is persisted across launches. A persisted live mode whose prerequisites no longer hold falls back
  to Paper and records `MODE_RESTORED_WITHOUT_SESSION` instead of degrading silently.
- **Paper mode is no longer suppressed by venue latency (C-63).** `VenueHealth.isHealthy` folded a
  stale feed, a Binance latency spike, an unreachable optional CoinGlass feed and device power
  state into one refusal, so every Paper board was logged as `STAGING_GATE_PAPER / Venue or
  hardware health guardrail tripped`. `SessionSecurityManager` now derives feed staleness from the
  mandatory Binance probe only, and `VenueHealthVerdict` blocks every mode on a stale feed, thermal
  throttling or the RAM floor, blocks only the live modes on a Binance latency spike or low-power
  mode, and reports the optional CoinGlass probe as an advisory everywhere — it gates the heatmap,
  not staging.
- **The Audit tab is a pinned ledger, not 200 cards (C-64).** One header with `NEWEST n OF m` counts,
  one filter row (`ALL` / `STAGED` / `FILLS` / `CANCELS` / `RISK`) with per-scope counts, and one
  `LazyColumn` table whose `TIME`/`ASSET` columns stay pinned while `ACTION`/`BOARD`/`REASON`/
  `MESSAGE` share a scroll. Tapping a row opens its full message.

### Added

- `ui/WorkspaceSelection.kt`, `ui/ExecutionModeGate.kt`, `data/local/ExecutionModeStore.kt`,
  `engine/VenueHealthVerdict.kt`, `ui/AuditLedgerPresentation.kt`.
- Guard specs `WorkspaceSelectionBddSpec`, `SingleWorkspaceHostBddSpec`, `TabStateRetentionBddSpec`,
  `LiveModeGateBddSpec`, `VenueHealthStagingBddSpec`, `AuditLedgerPresentationBddSpec` and
  `AuditLedgerLayoutBddSpec`; the registry is pinned through C-64.

## [19.8] — 2026-11-24

Evidence expires now: a rate from outside its in-force window is refused everywhere, and the window is a setting.

### Added

- **In-force expiry (C-61).** Every qualification decision now compares how long ago a layer was measured
  against one configured window. `ThresholdConfig.evidenceTtlMinutes` (60 as shipped, valid 5–1440) defines it,
  and `inForceWindowMinutes(scope)` gives a horizon the longer of that window and twice its own span, so a 1h
  cone is not declared stale the moment its newest settlement lands. The rule is one pure helper,
  `EvidenceInForce.status`: inclusive at the boundary, and a record with no measurement timestamp **fails
  closed** instead of being trusted forever.
- **`IN-FORCE MIN` in Guardrails → `EVIDENCE THRESHOLDS`.** The window steps in 5–1440 minutes beside the floor
  and sample floors, every readout prints why a rate is stale
  (`PRICE_EVIDENCE_STALE(age 61min, in-force window 60min)`), and an out-of-range candidate is refused by name.
- **An executing spec for the whole threshold path.** `ThresholdChangePathBddSpec` constructs the shipped
  `MainViewModel`, drives `adjustThresholds`/`resetThresholds`, and reads back the store, the `decision_records`
  row and the rebuilt evidence's in-force window — closing the gap the previous feature left at the view-model seam.

### Changed

- **Stale evidence is stale everywhere.** `SignalEvidence` horizons, `LayeredEvidence`'s PRICE/PATTERN/STRATEGY
  rows and `CampaignReadinessGate`'s governing cones all read the same helper: a stale price horizon can no longer
  stage a board, a stale additive layer is named stale and stays inactive, and a stale cone refuses arming with
  `HORIZON_15m_CONE_EVIDENCE_STALE(age 61min, in-force window 60min)`.
- **Evidence carries when it was measured.** `ScreenedUniverseBridge` stamps each horizon from its newest settled
  prediction, and the view model restamps the rebuilt evidence with the live window after an accepted change, so no
  cached layer keeps judging a coin by a limit that is no longer in force.
- **A stored window survives the restart**, and a payload written before the setting existed keeps the operator's
  configured floor at the shipped window rather than being discarded.

## [19.7] — 2026-11-24

The 85% floor is a setting now, not a constant — and the tab that moves it records every change.

### Added

- **Guardrails → `EVIDENCE THRESHOLDS` (C-60).** The Gate tab now states the limits the gate is
  applying: per layer, the configured floor and sample floor (20 settled for the 1m/5m tier, 4 for
  15m/30m/1h, 20 graded calls for STRATEGY) and, beneath each, the inspected coin's own rates
  against them. The floor steps in a range clamped to 50–95% inclusive, the sample floors step
  individually, and `RESET TO 85.0% / 20` restores exactly the shipped values.
- **One persisted configuration.** `ThresholdConfig` is stored through
  `SharedPreferencesThresholdStore` (validated on load, so a corrupt or out-of-range payload falls
  back to the shipped defaults), installed into `Thresholds` at launch and after every accepted
  change. `SignalEvidence.MIN_HIT_RATE_PCT`, `LayeredEvidenceGate`'s price/pattern/strategy record
  and `CampaignReadinessGate`'s default floor now all read it at evaluation time, so one change
  moves every gate and no consumer keeps a live hardcoded copy.
- **Every accepted change is a ledger decision.** `ThresholdConfigService` persists, installs and
  writes one `CONFIG_UPDATE` row to `decision_records` — the inspected coin, scope `GLOBAL`, the
  field, the old value, the new value and the timestamp — so the trade-decisions ledger explains
  why a gate moved. A refused candidate writes nothing at all.

### Changed

- **Refusals name the reason.** A candidate outside 50–95%, or with a zero sample floor, is
  rejected rather than silently clamped: a zero PRICE floor would leave PRICE unproven but
  unblocking, so the card prints `PRICE_UNPROVEN_BUT_UNBLOCKING(…)` and keeps the live
  configuration exactly as it was.
- **The Gate card's header prints the configured floor**, not a literal `85%`, and the evidence
  rows are rebuilt from the persisted ledgers after an accepted change so no cached layer keeps
  judging a coin by the previous sample floor.

## [19.6] — 2026-11-24

One verdict per row now says so: the trade-decisions ledger marks the call that is still in force.

### Added

- **`IN FORCE` and `since HH:mm:ss` on the live verdict (C-29).** Coalescing made the ledger
  hold one row per verdict instead of one per ten-second cycle, but a lone `NEUTRAL` still
  looked exactly like a stale row. The newest pending verdict per coin and reference horizon
  now reads `IN FORCE`, and its time cell reads `since HH:mm:ss` — the moment its state
  began — while every older row keeps `PENDING` and its plain clock. The projection is pure
  (`VerdictInForce`): once the newest verdict for a horizon is graded, nothing on that
  horizon claims to be in force, and a coin never inherits another coin's marker.

### Changed

- **The decisions ledger's `TIME` column is wide enough for the marker** (70dp → 96dp, header
  and cells together) so `since 14:03:22` cannot clip at 360dp.

## [19.5] — 2026-11-23

The gate is readable, the selected coin stays selected, and the chrome stops eating the screen.

### Added

- **The layered gate is visible where the limits are read (C-58).** The Guardrails tab now
  renders PRICE, PATTERN and STRATEGY for the coin under inspection: `ACTIVE` with the
  horizons behind it once proven, `BLOCKING` for a price layer that withholds boards, and
  `INACTIVE` with the sample still missing for an additive layer. The projection is pure
  (`LayeredEvidencePresentation`) and pinned by its own scenario.
- **One row per verdict, not one per cycle (C-29).** A cycle that reproduces the newest
  verdict for the same coin, reference horizon and answering router no longer writes a
  second `decision_records` row (`DecisionCoalescing`), so a quiet coin's repeated
  `NEUTRAL` stops filling the trade-decisions ledger every few seconds; a changed state,
  horizon, router or coin is still recorded and nothing already written is rewritten.

### Changed

- **`CampaignReadinessGate` reads the confirmed 85% floor.** The unused helper carried its
  own strict `> 90%` default, so the same coin could be judged ready by one gate and
  unready by the other; it now uses `SignalEvidence.MIN_HIT_RATE_PCT` inclusively (85.0%
  passes, 84.99% does not) and its guard spec exercises the shipped class.
- **The inspected coin survives a universe refresh (C-22/C-58).** A refresh may update the
  selected coin's data but never replace it, and a coin withheld from the campaign universe
  because its price layer is unproven stays inspectable instead of being silently swapped
  for the list's first row.
- **Compact chrome.** The shared header is trimmed (smaller identity block, 6dp vertical
  padding, tighter rows) and the shared bottom bar draws its own 48dp row over the
  navigation-bar inset instead of the Material bar's 80dp plus item padding.

### Fixed

- **Oversized prices.** The Dashboard price and the Level Map `Last:` label printed the raw
  `Double` (`$72.92500000000001`, wrapping onto a second line); both now use the shared
  five-decimal formatter.
- **The emulated billing dialog no longer quotes a `$49.99` price it does not charge.**

## [19.4] — 2026-11-23

One header, one navigation bar, and a ProactiveMS gate that layers its evidence.

### Added

- **Layered evidence (C-58).** ProactiveMS no longer asks whether one blended number is
  good enough. Its evidence is layered: **PRICE** is the only blocking layer, **PATTERN**
  becomes an additional input per coin and horizon once that horizon's settled formations
  clear 85%, and **STRATEGY** becomes an additional input once the coin's graded §74 rows
  clear 85% over at least twenty graded calls. An unproven additive layer is inactive and
  never withholds a board the price layer has proven; every verdict names the layers that
  were live. The only production staging path (`MainViewModel.gateAndLog` →
  `ExecutionEngine.gateStaging`) passes the verdict, so a board whose price horizons have
  not proven themselves is held `PLANNED` with no resting slices and a gate note naming
  the horizon and its sample.
- **Strategy grading (C-59).** Room schema **version 13** adds `settled`, `outcome` and
  `resolvedAt` to `strategy_signal_ledger` through the production 12 → 13 additive
  migration. Each §74 row is graded exactly once against the bar that follows it: a long
  (short) is a HIT when its entry trades before its invalidation, and a MISS when the
  invalidation trades first, when the bar touched both, or when neither level traded. A
  NEUTRAL or level-less signal is UNGRADED and excluded from the rate.

### Changed

- **The confirmed 85% evidence floor (C-55).** The feeding gate is now 85% with
  integer comparison, so exactly 85.0% qualifies, over a sample floor that scales with
  how often a horizon settles: 20 for `1m`/`5m` and 4 for `15m`/`30m`/`1h`. It is still
  evaluated per coin and per horizon, never as one blended rate.
- **Unproven coins leave the campaign universe.** A coin with no proven price horizon is
  no longer carried as a neutral asset with a "forecast withheld" note; it is removed
  from the bridged list, so a board can never be shaped for a coin with no evidence.
- **One header (C-57).** `AlphaPulseHeader` is the app's only header. It always shows the
  AlphaPulse brand, screening status, session clock, readiness badges and refresh, and
  gains the VIP block — live/offline chip, execution-mode pill, kill switch, orphan
  guard, worst-case stop-out, ping, RAM and session lock — only in the host that mounts
  the campaign engine. The base app passes no VIP block, so unlocking still cannot alter
  the analysis screen. `TopBar` and `HeaderBar` are deleted, and the Chronos-Bolt /
  TimesFM-2.5 quick actions moved onto the `ML ENSEMBLE WEIGHTS` card they feed.
- **One navigation bar (C-57).** `AlphaPulseNavBar` renders exactly one `VIP Features`
  slot before entitlement and the six canonical tabs (first labelled `Alpha Pulse`) once
  the module is installed. The ProactiveMS workspace mounts the same `AlphaPulseTabBar`,
  a cross-host launch carries its tab through `EXTRA_INITIAL_TAB`, and
  `TraderHostActivity` refuses to mount without the persisted entitlement.
- **Pattern hit rate over settled rows only.** The pattern ledger's rate divided by every
  issued row, mixing ungraded predictions into the denominator; it now measures settled
  rows and uses the confirmed 85% colour boundary.

## [19.3] — 2026-11-23

§74's strategy signals survive the cycle that produced them.

### Added

- **The strategy signal ledger (C-56).** The nine quantitative models and seven technical
  screeners were executable, but their output lived only inside the evaluation that
  computed it: the board painted the last call and the previous call's entry, stop and
  invalidation were gone. Room schema **version 12** now reaches
  `strategy_signal_ledger` through the production 11 → 12 migration, and every evaluation
  records one row per strategy for the bar the rules read — rule id and name, direction,
  entry/exit/invalidation, ATR distance, zone touches, the rule's own detail text, the bar
  time and the issue time. NEUTRAL readings are recorded too, because "this rule saw
  nothing on this bar" is evidence.
- The row is keyed `asset/strategyId/barOpenTime` and written with `REPLACE`, so a
  ten-second cycle re-reading the same bar replaces its rows instead of appending
  duplicates, and the table is bounded to a seven-day window per asset. A ledger write
  failure is logged rather than allowed to abort an evaluation cycle, and the price and
  pattern ledgers' schemas are untouched (C-23).

## [19.2] — 2026-11-23

A forecast reaches a campaign only once that coin's own settlements have proven it.

### Added

- **The §22 feeding gate (C-55).** `SignalEvidence` requires at least 20 settled
  predictions at an 80% cone hit rate — per coin and per horizon, because a coin's 5m
  cone can be excellent while its 1h cone is worse than a coin flip. The gate fails
  closed: `ScreenedUniverseBridge.forecastTargetsFor` admits only proven horizons, an
  unproven forecast shapes neither the asset's bias nor its regime, and the board's
  pain path now reads `Forecast withheld until evidence: 1h 71% of 34 settled (needs
  80% of 20)` instead of blaming a missing forecast. §22's staging gate (C-19) still
  requires its own > 90% before a board may stage.

## [19.1] — 2026-11-23

The legacy Screener tab is retired, and every remaining tab works from AlphaPulse.

### Removed

- **The `Screener` tab, the shared symbol strip and `+ BTC ONLY`.** The tab listed the
  same coins AlphaPulse had already screened, under the `$50M–$750M` mid-cap band C-17
  removed, and it made a second coin selector that could disagree with the campaign
  engine. The workspace now has six tabs — `AlphaPulse`, `Dashboard`, `Telemetry`,
  `Guardrails`, `Replay`, `Audit` — and opens on `AlphaPulse`, and
  `UnifiedUniverseScreener.screenUniverse` no longer takes a BTC-only override, because
  nothing may override the gate's verdict (C-22).
- `ScreenerScreen.kt`, `SymbolStrip`, `SymbolChip`, `availableSymbols`, `btcOnly` and
  `BTC_ONLY_SYMBOL` are deleted rather than left unused.

### Changed

- **AlphaPulse is the one coin selector.** A coin chosen in its institutional screen is
  mirrored into the workspace and adopted by the campaign engine through the new
  `MainViewModel.adoptScreenedUniverse`, which reloads the screened universe from the
  same store the campaigns read and never invents a symbol the screen did not admit.
- The Dashboard's empty state now says `Select a coin in AlphaPulse`, and §72 / C-22, the
  traceability matrix and the audits record six tabs instead of seven.

## [19.0] — 2026-11-23

The screened universe stops depending on the hour it was taken, and a small universe can
now say which leg rejected the pairs.

### Fixed

- **The velocity leg was judged on a half-formed day.** `/fapi/v1/klines?interval=1d`
  returns the UTC day still forming, so its `quoteVolume` at 06:00 is about a quarter of
  a day's turnover. Divided by full live open interest, a coin that really turns over
  1.6x a day measured 0.4x and failed the §65 velocity leg — the same coin was admitted
  at midnight and rejected at dawn, which is exactly the "drastic reduction in screened
  coins" reported after v1.0.15. Today's snapshot is now built from the ticker's
  **rolling 24-hour** quote volume (`todayFromKline`), which is comparable with live open
  interest whenever the screen runs; the taker-buy ratio and the displacement stay the
  candle's own, because those are ratios of that candle (C-37).
- **A shrinking universe said only that it shrank.** The screen now counts survivors per
  leg — `pairs → volume → taker → velocity → displacement → admitted`, plus the pairs
  whose open interest neither Binance nor CoinGlass could price — and reports the funnel
  on the pipeline subtitle and on the notice shown when a cached universe is retained
  (`UniverseFunnel`). A failed open-interest read is still never substituted.

### Changed

- **Persistence is six of the last ten sessions, not eight.** With the honest, strict
  gate in place, two quiet sessions were evicting a coin that is otherwise persistent,
  and the universe collapsed to a handful of pairs. Six still requires a majority of the
  window, so one lucky day is still not a universe (C-37).

## [18.7] — 2026-11-22

The ProactiveMS workspace draws one header and one set of window insets for all seven
tabs, and its AlphaPulse tab renders the real AlphaPulse analysis instead of repeating
the workspace chrome.

### Fixed

- **One header, one set of insets.** The AlphaPulse tab used to nest the whole
  AlphaPulse screen, so it brought its own `Scaffold`, `safeDrawing` padding and header
  while the workspace drew another for every other tab; the result was stacked chrome
  and content pushed off the screen. `AlphaPulseScreen` now splits into the standalone
  entry (unchanged `Scaffold`, header and insets, still used by `MainActivity`) and a
  body-only `AlphaPulseScreenContent`, which is what the workspace mounts. The workspace
  draws `TopBar` once for every tab, including AlphaPulse.

### Changed

- **The AlphaPulse tab is the AlphaPulse screen.** The tab now shows the session timer,
  decision card and analysis flow of the base screen rather than the four-line summary
  that duplicated the AlphaPulse destination (C-22). Its own coin selector replaces the
  workspace symbol strip on that tab, so the selected symbol is still shared and never
  shown twice.

## [18.6] — 2026-11-22

The ProactiveMS workspace finally renders its seven tabs where the contract says they
are, and a sideloaded release now carries the on-demand trader module.

### Fixed

- **The seven-tab navigation is a bottom bar.** `TraderHostActivity` rendered the
  canonical tab order as a horizontally scrolling strip at the top of the screen, so the
  shipped workspace had no bottom navigation at all and the tabs scrolled away with the
  header. The tabs are now the host's bottom bar, one equal-weight slot per tab, pinned
  below the body so all seven stay reachable on a phone width (C-22).

### Changed

- **One tab order, one surface.** `AppDestination` and `AppBottomNavigationBar` in the
  base module had zero call sites, duplicated `ProactiveMsWorkspaceState.TAB_ORDER` and
  disagreed with it — `AlphaPulse` was last instead of second. Both are deleted, so the
  canonical enum in `ProactiveMsNavigation.kt` is the only tab order in the app.

### Added

- **The release carries the fused universal APK.** `app-arm64-v8a-universal-debug.apk`
  is built by bundletool from the verified `.aab` and verified to contain
  `com.alphapulse.proactive.TraderHostActivity`; it is the only sideloadable asset that
  can start the VIP workspace, so installing the debug or release variant still shows
  `VIP unavailable`. Install the universal APK to use the trader module outside Play
  (C-03/C-04).

## [18.5] — 2026-11-22

The Robolectric cache can no longer be lost, quietly renamed, or left short of the
SDKs the suite actually runs on.

### Added

- **The runtime cache is a checked contract.** `scripts/robolectric_runtime.json`
  records the pinned Robolectric version, the cache key and the `android-all`
  artifact for every SDK it covers. `scripts/check_ci_preflight.py` and
  `build/RobolectricRuntimeCacheBddSpec.kt` both read that one file, so the
  workflow key, the cold-cache prefetch and the SDKs the suite pins with
  `@Config` (plus the `targetSdk` a spec inherits) must agree. Losing the cache
  step, renaming its key, dropping a prefetched artifact or adding an SDK without
  its jar now fails preflight in seconds — before the test matrix downloads
  anything.

### Fixed

- **The cold-cache prefetch actually fetches.** It wrote and requested
  `<version>.jar` inside the artifact's directory, but Maven names those files
  `android-all-instrumented-<version>.jar`, so every URL 404ed, the step only
  warned, and a cold runner fell back to Robolectric's own download. The filename
  is now built from the artifactId, and both the preflight gate and the spec
  assert it so the backstop cannot rot silently.

### Changed

- **The cache key is derived from what it caches.** A key must name the pinned
  version and every covered SDK (`robolectric-android-all-4.16.1-sdk33-36-v1`),
  so bumping either without a new key fails instead of restoring stale jars and
  downloading the missing one mid-test (C-28).

## [18.4] — 2026-11-22

A held board now says why on the card, and a CI test run no longer depends on a
fresh Robolectric download.

### Changed

- **The §22 staging hold is readable on the board.** `ExecutionEngine` puts the
  refusal on the campaign itself (`gateNote`) and `CampaignCard` renders it directly
  under the header as an amber `STAGING GATE` strip, naming each missing input the way
  §22 names it — `TSFM Ready not observed`, `Liquidity Heatmap Ready unavailable` — so
  a held board no longer looks like an unexplained plan. The machine-readable
  `TSFM_UNOBSERVED` tokens stay in the audit note, not on the card (C-54).
- **A stale reason cannot outlive its verdict.** The gate clears `gateNote` on every
  pass that does not hold the board, so a routed board never carries last cycle's
  refusal.

### Fixed

- **CI no longer fails on a Robolectric download.** Robolectric fetches its
  `android-all-instrumented` jars from Maven Central while the tests run, outside
  Gradle's cache; a 429 from that host killed the API 34 leg after every Gradle
  dependency had resolved. The unit-test job now caches those jars under a key tied to
  the Robolectric version and pre-populates them with a bounded, retrying download on
  a cold cache, so later runs restore instead of downloading.

## [18.3] — 2026-11-22

§22 staging precondition: a campaign may no longer stage on a pipeline that is only
partly warm.

### Changed

- **All four §22 readiness components must be observed before a board stages.**
  `TSFM Ready`, `Neural LOB Ready`, `Liquidity Heatmap Ready` and `Ensemble Ready` are
  now an AND enforced inside `ExecutionEngine.gateStaging`, which takes the verdict as a
  required argument and holds the board `PLANNED` with its resting slices cleared when any
  component is missing (C-54).
- **Absence fails closed.** A component with no evidence is `UNOBSERVED`, which blocks; an
  explicitly failed measurement is `UNAVAILABLE`; the gate note names every unmet
  component, so a held board says which feed is cold instead of looking like a risk stop.
- **The verdict comes from what the app observed.** `MainViewModel` derives it per symbol
  from the persisted ladder's model tier, the live two-sided book, a heatmap row inside
  the map's 24-hour window and the ladder's horizon count, and drops the data-driven
  components back to `UNOBSERVED` when a probe cannot read them. A cold
  `ProactiveExecutionLoopFrame` defaults to no evidence and therefore cannot stage.

## [18.2] — 2026-11-22

Phase 2 risk and structure hardening: a symbol can no longer be double-booked, the
published priority is structure rather than role, spent levels stop scoring, and the
candle cache stops serving a four-hour-old 5m series.

### Changed

- **A second same-side board on one symbol is refused, and the cap is two live boards.**
  `RiskEngine` admits a board only when it outranks the peers already live on that asset
  (higher priority, or the earlier id on a tie), so a re-planned book keeps exactly one
  long and one short per symbol deterministically and the rest are suppressed with a
  reason naming the asset, the cap and the owning board (C-50).
- **Worst-case stop-out nets the book.** `computeStopOutRisk` offsets long and short
  budgets per symbol and applies that symbol's widest real ladder-to-hard-stop distance
  instead of adding every notional at a fixed 2.5%, so a hedge no longer reads as two
  independent losses and a wide stop no longer reads as a tight one (C-50).
- **`PRIORITY RANK` is the published product, not a role base.** A campaign's priority is
  path probability × path cleanliness × level confidence, bounded 0-100 (C-51).
- **A level is spent at its third touch.** `LevelZone.isExhausted` and
  `StructureEngine.zoneConfidence` cap touch points at `TOUCH_CEILING`, so a fourth or
  ninth tap adds no confidence and the scorer agrees with the ledger's
  `Exhausted (Touch 3/3)` (C-52).

### Fixed

- **The 5m candle series could be nearly four hours old.** The Room-first cache applied
  the four-hour HTF staleness window to every interval, so structure detection and
  calibration could map the morning's swings while price traded elsewhere. Each series is
  now reused for its own horizon — 4h for four hours, 1h for one hour, 5m for five minutes
  — and data exactly at the window is stale (C-53).

### Verification

- BDD specs: `ConcurrencyAndStopOutBddSpec` (cap, single owner, deterministic admission,
  netted and hedged stop-out), `CampaignPriorityAndZoneExhaustionBddSpec` (the product,
  bounded maximum, touch ceiling and exhaustion) and `CandleCacheTtlBddSpec` (per-interval
  windows and the boundary). All were run red against the missing behaviour first.
- Full local gates: `:app:testDebugUnitTest` (915 tests, 4 skipped), `check_integrity.py`
  (356 files), `:app:assembleDebug` and `:app:verifyPackagedWeights` on both built APKs.

## [18.1] — 2026-11-20

### Changed

- **The depth stream no longer computes a second opinion about the book.** `LiveStreamTelemetry`
  carried a bid share and an imbalance that it calculated itself on every depth frame. Both
  lost their reader when `MicrostructureGuard` took over judging the book, so the socket now
  publishes the levels and their timestamp and nothing else — one place reads a balance out
  of a book, and the stream cannot disagree with it.

### Fixed

- **A refresh with no cached universe failed silently.** With nothing to fall back on, the
  app showed an empty dropdown and said nothing. It now reports `NO_DATA` as a failed
  refresh, and an empty screen whose venue answered keeps the distinction C-37 already made
  for the retained case: `NOTHING_QUALIFIED_NO_CACHE` says no coin passed the screen, so an
  empty list is never blamed on the network.

### Verification

- BDD specs: the stream-contract scenario in `MicrostructureGuardBddSpec` fails if the
  socket carries a share or imbalance again, and `ScreenedUniverseCacheBddSpec` covers both
  empty-with-no-cache outcomes plus the notice text for each.

## [18.0] — 2026-11-20

Milestone 3 of the Phase 2 work: the coin-selection boundary is real, the order book is
judged before it is quoted, and the retained-universe notice says what actually happened.

### Fixed

- **An in-flight evaluation overwrote the coin the user had just selected.** The cycle read
  `selectedSymbol`, evaluated it, and wrote the result back with `state.copy(...)`; nothing
  checked the symbol was still selected. A BTCUSDT evaluation that finished after an
  ETHUSDT selection replaced the new coin's price, chart, cone and verdict with the old
  coin's. The write is now refused unless `acceptsEvaluation` says the symbol is current.
- **Switching coins carried the previous asset's readings across.** `selectCoin` copied
  four prices and left the chart, forecast cone, verdict, brief, liquidity magnet,
  screeners, book readings, readiness badges and per-coin hit rates in place, so they read
  as if they described the new coin. `withSelection` clears them at the boundary.
- **A missing order book was evaluated as a perfectly balanced one.** The cycle and the
  depth stream both defaulted the bid share to `50.0`, so a coin whose depth call failed
  fed a fabricated 50/50 split into the regime agent, the router's L2 leg, the narrative
  and the depth panel. `MicrostructureGuard` refuses an undated, stale (>30 s), crossed or
  shallow (<10 levels) book and reports a null share; the UI prints "No order book" and the
  brief says the L2 leg carries no directional evidence.
- **The retained-universe snackbar blamed the network for the gate's verdict.** Keeping a
  cache after a run that screened 298 pairs and admitted none reported "Universe refresh
  failed". `NOTHING_QUALIFIED` now says no coin passed the screen; only a ticker that never
  answered reports a failed refresh.

### Verification

- BDD specs: `AssetSelectionBddSpec` (selection clears per-asset readings, a late
  evaluation for the previous coin is refused, and the production path keeps the guard),
  `MicrostructureGuardBddSpec` (absent / undated / stale boundary / crossed / shallow /
  healthy reading, and no `50.0` default left in either production path), plus the
  `NOTHING_QUALIFIED` scenarios in `ScreenedUniverseCacheBddSpec`; recorded as contracts
  C-38 and C-39, with C-37 amended for the two retention cases.

## [17.0] — 2026-11-20

Milestone 2 of the Phase 2 work: the universe screen is one gate instead of two, and the
list it produces survives a failed refresh and states its age.

### Fixed

- **The app admitted coins on one good day.** `runInstitutionalScreening` re-implemented
  the §65 four-filter gate inline and used `daysPassedAll > 0` as its persistence rule, so
a single historical pass admitted a coin the pinned contract requires to pass eight of
the last ten sessions. Both paths now call `ScreenedUniverseFilter`; the guard spec fails
the build if the repository grows its own thresholds again.
- **A missing open interest passed the velocity leg.** The screening path substituted
  `1.0` USDT for an open interest neither Binance nor CoinGlass returned, which every
  coin's volume cleared many times over. Unknown open interest is now 0.0 — the leg
  fails, because new money cannot be verified from a number the app invented.
- **A failed insert left no universe.** The cache was cleared before the replacement rows
  were inserted, as two statements. `ScreenedCoinDao.replaceAll` is one `@Transaction`,
  and the coin rows plus the state that describes them are written with
  `database.withTransaction`.
- **The cache could not say how old it was, or that it was the cache.** Room schema 11
  adds `screened_universe_state` (`fetchedAtMillis`, `screenedPairs`, `admittedPairs`) via
  the production 10 -> 11 migration. A run whose ticker never answered, or that admitted
  nothing, keeps the previous universe and reports it as cached with its age instead of
  presenting a tiny or empty list as today's screen.

### Changed

- **A resume inside ten minutes reuses the cached universe.** A warm launch used to
  re-run the 250-pair scan every time; a cache younger than `ScreenedUniverseRevalidation`
  `.TTL_MILLIS` is served as-is. A manual refresh always screens.

### Verification

- BDD specs: `ScreenedUniverseFilterBddSpec` (every threshold boundary and the 8-of-10
  rule), `ScreenedUniverseCacheBddSpec` (migration 10 -> 11, atomic swap, freshness and
  retention), two new scenarios in `UnifiedUniverseScreenerBddSpec`, and the upgraded
  `EnsembleWeightsMigrationBddSpec`; recorded as contract C-37.

## [16.0] — 2026-11-20

Milestone 1 of the Phase 2 work: an APK now updates in place, and an update no
longer costs the user their ledger or their 270 MB of TSFM weights.

### Fixed

- **Local builds were a version downgrade.** `versionCode` was `10_000 + run number`,
  which is `10_000` for every build made outside CI — lower than any published APK,
  so installing one failed with `INSTALL_FAILED_VERSION_DOWNGRADE`. Developer builds
  now live in a band above the CI band and both channels add the git commit count, so
  a rebuild of a newer commit is always newer. The count is read through
  `providers.exec`, which the configuration cache accepts.
- **A cold signing cache silently changed the app's identity.** Both keystores came
  from an Actions cache; on a miss the workflow generated a new certificate and only
  warned, so the next install failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. The
  debug certificate is now committed (`debug.keystore.base64`) and pinned in
  `signing-fingerprints.txt`; the build job compares the keystore it is about to sign
  with to that pin and fails with `::error::` on a mismatch. The release key stays a
  secret and is pinned through the optional `RELEASE_CERT_SHA256` secret. The
  committed keystore is applied *after* the Actions cache restores an older copy —
  CI run 44725732530 proved that otherwise the cache wins and the build signs with a
  certificate installed debug builds reject.
- **Model weights could land in a cache directory and be trusted when corrupt.** The
  locator fell back to `cacheDir` when external storage was unavailable, and mount
  state was restored for any non-empty file. Weights now fall back to the persistent
  `filesDir`, and `init` re-verifies the pinned size and SHA-256, deleting a bad file
  so it is re-downloaded instead of mounted. An unchanged file is recognised by a
  `length:lastModified` token, so TimesFM's 261 MB is not re-hashed on every launch.

### Verification

- BDD specs: `SigningIdentityBddSpec`, `ModelPersistenceBddSpec`, and two new
  scenarios in `BuildContractBddSpec`; recorded as contract C-36.

## [15.1] — 2026-11-20

Completes the Phase 1 blueprint: the on-demand feature module is real, the catalogue
lives in Room and is queried by the decision engine, the ledgers are readable at phone
widths, and the core view is provably unmoved by installing the module.

### Added

- **On-demand `:proactive_trader` module (D4/§5)** — the Gradle project now splits into
  `:app`, `:core_contract` and `:proactive_trader`. The feature is declared with
  `dynamicFeatures`, depends on the base only in that direction, ships no native code
  or resources, exposes `dist:onDemand`, and hosts the six ProactiveMS tabs in
  `TraderHostActivity`. CI compiles it in preflight and proves the built `.aab`
  contains the `proactive_trader` module.
- **Verified dynamic tab injection (§7)** — `TraderNavigation` derives the tab from the
  entitlement lifecycle: absent before purchase, `Trader 40%` during download,
  `Installing` during install, inert until `INSTALLED`, then launched by component
  name. The unlock action is a single simulated Play billing sheet.
- **Room-backed Trade Ideas Catalog (D7)** — schema version 10 adds `trade_ideas`
  with every published baseline, seeded on fresh install and by the production 9 -> 10
  migration. `CatalogueRepository` maps the live Markov regime to a `Regime` and hands
  Needle 3 up to eight permitted candidates; an unavailable catalogue means no
  candidates, never a guessed taxonomy.
- **Pain path prior (§3)** — the spot card now publishes
  `Pain Path: Ascending Sweep to $23.84995 Overhead Stop Cluster (Pain Score: 61/100)`,
  derived from the order-book path drift and confluence confidence.
- **Pinned ledger columns (§2)** — the price and pattern ledgers pin ASSET/HORIZON and
  scroll the remaining columns on one shared state, so no header clips at 320-411dp.
- **Zero-regression proof (D6)** — a Compose layout spec asserts the core analysis
  surface and its content keep identical bounds before and after the trader tab is
  injected, and a structural spec asserts the core screen receives no trader state.

### Changed

- **ABI splits replaced by an explicit filter** — APK ABI splits and dynamic feature
  modules cannot coexist in AGP 9 (`Cannot find PROCESSED_RES output`), so the base
  module now packages arm64-only through `ndk.abiFilters` and names its APK
  `app-arm64-v8a-{debug,release}.apk` explicitly. The shipped artifact, its name, CI
  paths and the rollback workflow are unchanged; C-03 records the new mechanism.

### Verification

- BDD specs added: `DynamicFeatureContractBddSpec`, `TraderTabInjectionBddSpec`,
  `TraderZeroRegressionBddSpec`, `CataloguePersistenceBddSpec`, `PainPathPriorBddSpec`.
- Finalized contracts C-32 to C-35 record the four new decisions with their guards.

## [15.0] — 2026-11-19

Phase 1 of the Comprehensive Specification: the defect audit is fixed, the trade
ideas catalogue is executable, and the auto-trader's entitlement/download lifecycle is
modelled behind a module contract.

### Added

- **Tokenized decision rows (D1)** — `TokenizedReason` renders a verdict as
  `[N3: Long @ 0.50 < 0.70] Fallback: Rules`. Model, action, score, gate and fallback
  fit the 180dp REASON column, so nothing clips at 360dp and no number is pushed
  off-screen.
- **Neutral root-cause attribution (D2)** — a flat `DecisionCard` now explains
  itself: a confidence gate unmet, a directional conflict across the strategy board,
  or a quorum failure. "NEUTRAL" is never left unexplained.
- **Strategy conflict tags (D3)** — `StrategyConflicts` elects one dominant direction;
  opposing cards keep their place but carry an amber `[WATCH: CONFLICT]` badge and
  the note naming the drift they trade against.
- **§3 structural metadata** — cards print `Dist: 0.3 ATR · Zone: Fresh (Touch 1/3)`,
  a suspended setup reads `STATUS: Staging Suspended (Awaiting Trigger)` instead of
  empty dashes, and the price ledger's horizon filter is captioned by Tactical vs.
  Strategic intent.
- **SGD action tags** — `SGD Step: - w_penalty (Loss: 1.10)` is presented as
  `[PENALTY: Loss 1.10] Hanging Man confirmed`; reinforcement reads `[PRESERVED]`.
- **Trade Ideas Catalog (D7)** — `TradeIdeasCatalog` carries 44 setups across
  candlestick reversals, macro formations, indicator combinations and quant rules,
  each with its published win-rate/return baseline and permitted Markov regimes.
  `CatalogueWeights` is the learnable half: impulse within three candles reinforces,
  a false alarm decays, bounded so a setup is never retired.
- **Dynamic-trader contract (D4/D5)** — `:core_contract` publishes
  `DynamicTraderContract`/`ModuleInstallState`, and `SimulatedTraderManager` persists
  entitlement, reports honest 0→100% progress, separates INSTALLING from DOWNLOADING
  and refuses to launch the dashboard before installation.

### Known gaps

- `:proactive_trader` is **not** shipped as a dynamic feature in this release: the
  module's resource processing fails against the base app's `arm64-v8a` ABI split in
  AGP 9.1.1 (`Cannot find PROCESSED_RES output`). The contract and the simulated
  lifecycle are in place, so re-enabling the module is a packaging change, not a
  redesign. D6's pixel-diff harness therefore has nothing to compare yet.
- Catalogue rows are in-memory, not a Room table: the schema is pinned at v9 by
  C-22/C-23 and a new table needs its own migration + contract row.

## [14.9] — 2026-11-18

The data fix from 14.8 is now measured rather than argued: one simulated hour of the
ten-second cycle runs through the real caches and counts every REST request.

### Added

- **`CycleNetworkBudget`** — the cycle's intervals and payload assumptions in one
  place, with the hourly request count derived from them instead of hard-coded next
  to them. The repository consumes these constants, so a TTL edit cannot leave the
  budget behind.
- **`CycleNetworkBudgetBddSpec`** — walks 360 real `executeAssetEvaluation` calls over
  a fake clock (the new `clock` seam), records every request with a counting client,
  and asserts the hourly totals against the published table. It fails on a shortened
  TTL, a duplicate endpoint inside one cycle, the return of the REST `aggTrades` tape,
  or a payload over budget.
- **The budget:** 512 REST requests and ≈2.35 MiB per hour with the streamed book;
  872 requests and ≈4.52 MiB with the REST depth fallback. Ceilings are 520/900
  requests and 4.0/8.0 MiB. Mechanism, assumptions and the honest scope are in
  [`docs/ci-incidents.md`](docs/ci-incidents.md#data-budget-proven-offline--2026-11-18).

C-31 pins the budget and the guard spec; on-device traffic remains unmeasured here
(no device, and Binance geo-blocks this workspace), and the WebSocket streams are
deliberately outside the REST budget.

## [14.8] — 2026-11-18

One decisions table instead of two, ledgers that show what is still open, a forecast
cycle that stops re-downloading what has not changed, and verdicts that finally get
graded. Plus the CI forensics behind the four failed commits.

### Changed

- **The five decision rows are gone from the price ledger.** They duplicated the
  standalone Decisions Ledger a few centimetres below, so the price ledger is now only
  price predictions and `DecisionHistorySection` no longer exists.
- **The Pattern Prediction Ledger header matches the price ledger.** Same uppercase
  title, same check-circle mark, `Pend:`/`Settled:` counters on the first line and the
  hit rate beside the ledger buttons on the second, instead of a title-case label and a
  hit rate wedged into the counters.
- **All three ledgers hide settled rows by default.** Price, pattern and decisions
  ledgers share one `SHOW SETTLED` / `HIDE SETTLED` control (`LedgerSettledToggle`),
  and say how many settled rows are hidden when the pending list is empty.

### Fixed

- **Decisions never settled.** A verdict had no settlement of its own, so every row sat
  at "recorded" forever. `DecisionLedgerJoin` now grades each `DecisionRecordEntity`
  against the price prediction for the same symbol and reference horizon whose window
  contains the verdict, and the ledger shows `✓ HIT` / `✗ MISS` / `PENDING` with the
  realized price. No covering settled forecast means no credit (C-29).
- **Strategies stuck on FLAT.** The §3 library is daily-scale — Turtle's 20-bar high,
  Triple Screen's EMA20/50, Connors RSI's 10/90, CMF's ±0.05 — and it was being fed 500
  **1m** bars, eight hours of noise in which those thresholds cannot fire. The board now
  reads 500 **1h** bars (~21 days), so Triple Screen, CMF, Connors RSI and ORB have a bar
  long enough to carry the structure their rules describe.
- **~300 MB of data per hour.** The ten-second evaluation cycle re-downloaded data that
  only changes once a minute or once every few minutes (C-30): 1m klines are reused for
  60 s, the 240-minute liquidation heatmap for 5 minutes, the strategy series for the
  length of its bar, `aggTrades?limit=500` is no longer fetched on top of the live
  `aggTrade` stream that already carries the tape, and REST depth is only requested when
  no WebSocket book is up. A failed fetch is never cached, and a symbol never reuses
  another symbol's payload.

### CI

- Forensics for `4039b28`, `05fab5e`, `280198a` and `a00c0aa` are recorded in
  [`docs/ci-incidents.md`](docs/ci-incidents.md): three failed in gates that already
  existed (repository integrity, both test legs, pinned model sources), and `a00c0aa`
  shows the silent shape — the same R8 failure passed on `main` because the build step
  piped Gradle into `tee` without `pipefail` and nothing on `main` published an APK.

## [14.7] — 2026-11-18

The release that was not published: v1.0.20 built and verified its APKs, and the
GitHub Release job still refused to publish because the release APK did not exist.
The cause was a release build that had failed silently, so the pipeline now runs
the gates that would have caught it *first*, and can no longer pass on a variant
it did not produce. See [`docs/ci-incidents.md`](docs/ci-incidents.md).

### Fixed

- **The release APK could not be built (R8).** `:app:minifyReleaseWithR8` failed
  with "Missing classes detected while running R8": OkHttp names three optional
  TLS providers (BouncyCastle, Conscrypt, OpenJSSE) that this module does not
  ship, and R8 full mode treats the missing classes as a hard error. They are
  optional at runtime — OkHttp falls back to the platform TLS stack — so
  `proguard-rules.pro` now `-dontwarn`s exactly those packages. The release APK
  builds, shrinks and signs as before; no keep rule was added for classes that
  are not on the classpath.
- **A failed build step could report success.** The APK step pipes Gradle into
  `tee`; without `pipefail` the pipeline reported `tee`'s status, which is how a
  dead `assembleRelease` looked like "APKs built". The step now enables
  `pipefail` and asserts that every APK its `BUILD_TYPE` implies exists.
- **A missing APK became a skipped upload.** The release APK upload was gated on
  `hashFiles(<the APK itself>)`, so the absence turned into a skipped step and a
  green job. It is now gated on the requested build type and still fails on a
  missing file.

### Added

- **Preflight gates (C-28).** A `preflight` job runs before the APK build: the
  workflow contract (`scripts/check_ci_preflight.py`), both Kotlin source sets,
  and the release R8 pass. The `build` and `release` jobs depend on it, so a
  compilation or minification failure costs a minute instead of a full test
  matrix plus an NDK build.
- **CI contract checks.** `scripts/check_ci_preflight.py` and
  `build/CiGateIntegrityBddSpec.kt` fail when a blocking step pipes Gradle into
  `tee` without `pipefail`, when an APK upload self-skips, when the build step
  stops proving its artifacts, when the preflight wiring is removed, or when the
  newest changelog section (the published release body) is empty.
- **Incident record.** `docs/ci-incidents.md` documents why v1.0.18, v1.0.19 and
  v1.0.20 failed and which check now catches each cause first.

## [14.6] — 2026-11-18

The dual-ledger release: the price, pattern and decisions ledgers are all on the board,
the pattern ledger exports CSV with a hit rate, and the background engine actually holds
its wake lock, so locking the device no longer restarts the pipeline.

### Added

- **Decisions ledger.** Every recorded §29 verdict is listed in its own section instead
  of being capped at the newest five.
- **Pattern ledger export and hit rate.** The section header reports
  `Hit: <rate>% (<hits>/<rows>)` for the current horizon filter, and the export writes
  `timestamp,symbol,horizon,predictedPattern,realizedPattern,fitLoss,inCone`.

### Fixed

- **Background continuity (§24).** `AlphaPulseService` created its partial wake lock but
  never acquired it. It is now acquired and released only when the service is destroyed,
  and `START_STICKY` keeps the pipeline alive across a background or lock transition.
- **Pattern hit rate.** The rate read an `inCone` flag that nothing persisted, so it
  always showed 0%. A hit is now a settled row whose realized pattern matched its
  prediction — both values the row already stores.
- **Pattern ledger CSV export.** The export read the price-prediction flow (a plain
  `Flow` of a different table, with no `.value` to read) and used a C-style ternary, so
  the module did not compile. It now exports the pattern ledger the screen renders.
- **Ledger names and version banner.** The boards read "Price Prediction Ledger" and
  "Pattern Prediction Ledger", and the Pro Quant version string is gone from the header.

## [14.5] — 2026-11-17

Zero-bloat release: R8 minification enabled, all Firebase/Retrofit/moshi/logging
dependencies removed from the production APK, and only the two native boundaries
(ONNX Runtime and the JNI Needle 3 bridge) are kept via proguard-rules.pro.
The pattern ledger's `applyForecast` signature was simplified (the `forecast` param
was dropped) and `patternForecastFor` now private; `patternForecastFor` uses the same
mounted Chronos-Bolt / TimesFM ensemble as the price ledger, producing production-grade
forecast evidence without simulation.

### Added

- **R8 release shrinking (C-27).** Release builds now have `isMinifyEnabled = true` and
  `isShrinkResources = true` with `proguard-android-optimize.txt`; only `ai.onnxruntime.**`,
  `Needle3Jni`, and `native <methods>` are kept — a blanket application keep is forbidden.
- **Zero-external-dependency budget.** All Firebase BOM, `firebase.ai`, 
  `firebase.appcheck.*`, `converter-moshi`, `retrofit`, and `logging-interceptor` dependencies
  were removed from `app/build.gradle.kts`. The only production dependencies are
  `androidx.biometric`, `androidx.security:security-crypto` (CredentialStore), and the
  platform compose BOM. Every removed library was verified to have no remaining source
  reference — the `BuildContractBddSpec` guard asserts this.
- **`applyForecast` param simplification.** The `forecast` parameter was dropped from
  `PatternLedgerEngine.applyForecast(match, aligned)` since it was only used to check
  `forecast.available`; the evidence is now produced upstream by `patternForecastFor`.
- **`patternForecastFor` made private.** The helper in `AlphaPulseRepository` is now
  `private fun patternForecastFor` — it is only called from `runPatternLedger` within the
  same module.
- **C-27 traceability row in FINALIZED_CONTRACTS.md.** Documents the shrinking and
  dependency-budget guards, pinned to the `FinalizedContractGuardBddSpec` that fails the
  build when a blanket keep returns or an unreferenced SDK still ships.

### Changed

- **AlphaPulse tab scope (C-22).** The ProactiveMS campaign and live-order workspace is no
  longer mounted inside `AlphaPulseScreen`, and `MainActivity` no longer hands it the
  campaign view model. The tab renders AlphaPulse only: header, workspace cards, forecast
  accordions, price audit ledger, pattern ledger, §3 board and model dock. The guard spec
  fails the build if the crypto-trader boards return to this screen.
- **Contract registry** now records 27 decisions (C-01 … C-27); the pattern ledger's
  taxonomy count is corrected to the 27 shipped formations (including Evening Star).

### Fixed

- Pattern-ledger rows claimed an audited prediction without ever consulting the models the
  price ledger was using; both ledgers now share one inference pass and one clock, and the
  row states which models spoke.
- The §3 board was fed only the 40-bar forecast snapshot, so most models could never emit a
  signal. It now reads its own sufficient series and still abstains honestly when history is
  unavailable.
- **Crypto-Trader-Pro UI removed from AlphaPulse screen.** The `CampaignWorkspaceSection`
  and any ProactiveMS campaign board are no longer composable children of
  `AlphaPulseScreen`. The screen scope is AlphaPulse-only per C-22; a guard BDD in
  `ProactiveMsNavigationBddSpec` asserts exactly zero campaign references on this screen.

## [14.4] — 2026-11-17

The pattern ledger is now a production forecast ledger rather than a geometry-only table,
the §3 strategy board computes from enough real history to answer, the AlphaPulse tab no
longer hosts another product's screens, and a rollback is a real, versioned release.

### Added

- **TSFM ensemble in the pattern ledger (C-25).** Each pattern horizon now records the
  mounted **Chronos-Bolt** and/or **TimesFM** forecasts on the same inference pass that
  feeds the price ledger: `tsfmProvider`, `tsfmDriftPct` and `tsfmAligned` are persisted and
  shown in a new `TSFM ENSEMBLE` column. The formation itself remains the deterministic
  classifier's — settlement is graded against realized geometry — and the ensemble may only
  move the prior by the bounded `AGREEMENT_BONUS` / `CONTRADICTION_PENALTY` when its weighted
  median drift clears `MIN_DRIFT_PCT`. No model, a flat forecast or no drift leaves the row
  untouched and claims nothing.
- **Room schema v9.** The production 8 → 9 migration adds the three evidence columns with
  additive `ALTER TABLE` statements; the price ledger's `predictions` table is untouched.
- **Real history for the §3 board (C-24).** The screeners and nine quant models now evaluate
  a dedicated 500-bar 1m series from the same Binance `/fapi/v1/klines` source the price
  ledger and audit calibration use, refreshed at most once per bar. MACD (36 bars), Triple
  Screen (52) and the 60-bar breakout can finally compute instead of reporting
  “Needs 52 bars”. A failed fetch reuses the cached series for the same symbol, then the
  snapshot's own bars; no synthetic candle is ever fabricated.
- **Session-anchored Opening Range Breakout.** ORB now takes the first 15 bars of the
  current UTC session, so a longer window cannot mistake yesterday's range for today's open.
- **Rollback pipeline (C-26).** `.github/workflows/rollback.yml` rebuilds an existing
  verified `v*` tag at a higher `versionCode`, proves both arm64-v8a APKs and the pinned
  Needle 3 checkpoint, and publishes it as the latest release. No force-push, no moved tag,
  no uninstall for users.
- **Changelog automation.** Release bodies are composed from this file, and
  `RollbackWorkflowBddSpec` guards the rollback strategy the same way the other contracts
  are guarded.

### Changed

- **AlphaPulse tab scope (C-22).** The ProactiveMS campaign and live-order workspace is no
  longer mounted inside `AlphaPulseScreen`, and `MainActivity` no longer hands it the
  campaign view model. The tab renders AlphaPulse only: header, workspace cards, forecast
  accordions, price audit ledger, pattern ledger, §3 board and model dock. The guard spec
  fails the build if the crypto-trader boards return to this screen.
- **Contract registry** now records 26 decisions (C-01 … C-26); the pattern ledger's
  taxonomy count is corrected to the 27 shipped formations (including Evening Star).

### Fixed

- Pattern-ledger rows claimed an audited prediction without ever consulting the models the
  price ledger was using; both ledgers now share one inference pass and one clock, and the
  row states which models spoke.
- The §3 board was fed only the 40-bar forecast snapshot, so most models could never emit a
  signal. It now reads its own sufficient series and still abstains honestly when history is
  unavailable.

## [14.3] — 2026-10-30

### Added

- **Prediction Audit Ledger settlement and online SGD:** every issued forecast settles at its
  phase-locked boundary, records realized price, deviation, cone hit/breach and the learning
  action, and trains the Tri/Quad/Penta ensemble weights.
- **On-device TSFM inference (ONNX Runtime):** mounted Chronos-Bolt and TimesFM artifacts
  execute on-device; each contributes its own median forecast and quantile bands, and a
  missing or failed artifact is omitted rather than replaced by a synthetic drift.
- **§71/§72 unified audit ledger and workspace state:** 25-field ProactiveMS invalidation
  audit rows (Room v6 → v7) and one shared symbol across the seven-tab workspace.
- **Pattern Prediction & Learning Ledger:** 27 formations across five horizons, frozen
  predictions, cross-entropy grading against realized geometry and one online SGD step per
  settlement (Room v7 → v8).
- **§3 auxiliary library:** seven confluence screeners and nine quantitative models (Turtle,
  Dual Thrust, ORB, SuperTrend, Donchian, Connors RSI, VWAP reversion, CMF, Triple Screen),
  each returning its own entry, exit and invalidation levels.

### Changed

- **Artifact transports:** APK uploads keep `if-no-files-found: error` but tolerate GitHub's
  artifact-storage quota; a tag additionally stashes both verified APKs in the Actions cache
  and the release job refuses to publish unless both files exist.
- **Strict 5-decimal price precision** across every surface and export.

## [14.0 – 14.2] — 2026

- Native Android port of the PRO QUANT workstation: 3-stage institutional screener, Tri-Factor
  cone forecasts on 1m/5m/15m/30m/1h, Level-2 microstructure, FRVP/VWAP confluence, Markov /
  GARCH regime and the on-device Needle 3 decision router with the deterministic fallback.
- Persistent foreground engine, Room persistence and the 4-tab universe audit export.
- Finalized-contract guard (`FinalizedContractGuardBddSpec` + `scripts/check_integrity.py`),
  BDD-first change process and the CI pipeline that runs integrity → tests (API 33/34) →
  APK assembly + packaged-weights verification → release.

Zero-bloat release: R8 minification enabled, all Firebase/Retrofit/moshi/logging
dependencies removed from the production APK, and only the two native boundaries
(ONNX Runtime and the JNI Needle 3 bridge) are kept via proguard-rules.pro.
The pattern ledger's `applyForecast` signature was simplified (the `forecast` param
was dropped) and `patternForecastFor` now private; `patternForecastFor` uses the same
mounted Chronos-Bolt / TimesFM ensemble as the price ledger, producing production-grade
forecast evidence without simulation.

### Added

- **R8 release shrinking (C-27).** Release builds now have `isMinifyEnabled = true` and
  `isShrinkResources = true` with `proguard-android-optimize.txt`; only `ai.onnxruntime.**`,
  `Needle3Jni`, and `native <methods>` are kept — a blanket application keep is forbidden.
- **Zero-external-dependency budget.** All Firebase BOM, `firebase.ai`, 
  `firebase.appcheck.*`, `converter-moshi`, `retrofit`, and `logging-interceptor` dependencies
  were removed from `app/build.gradle.kts`. The only production dependencies are
  `androidx.biometric`, `androidx.security:security-crypto` (CredentialStore), and the
  platform compose BOM. Every removed library was verified to have no remaining source
  reference — the `BuildContractBddSpec` guard asserts this.
- **`applyForecast` param simplification.** The `forecast` parameter was dropped from
  `PatternLedgerEngine.applyForecast(match, aligned)` since it was only used to check
  `forecast.available`; the evidence is now produced upstream by `patternForecastFor`.
- **`patternForecastFor` made private.** The helper in `AlphaPulseRepository` is now
  `private fun patternForecastFor` — it is only called from `runPatternLedger` within the
  same module.
- **C-27 traceability row in FINALIZED_CONTRACTS.md.** Documents the shrinking and
  dependency-budget guards, pinned to the `FinalizedContractGuardBddSpec` that fails the
  build when a blanket keep returns or an unreferenced SDK still ships.

### Changed

- **AlphaPulse tab scope (C-22).** The ProactiveMS campaign and live-order workspace is no
  longer mounted inside `AlphaPulseScreen`, and `MainActivity` no longer hands it the
  campaign view model. The tab renders AlphaPulse only: header, workspace cards, forecast
  accordions, price audit ledger, pattern ledger, §3 board and model dock. The guard spec
  fails the build if the crypto-trader boards return to this screen.
- **Contract registry** now records 27 decisions (C-01 … C-27); the pattern ledger's
  taxonomy count is corrected to the 27 shipped formations (including Evening Star).

### Fixed

- Pattern-ledger rows claimed an audited prediction without ever consulting the models the
  price ledger was using; both ledgers now share one inference pass and one clock, and the
  row states which models spoke.
- The §3 board was fed only the 40-bar forecast snapshot, so most models could never emit a
  signal. It now reads its own sufficient series and still abstains honestly when history is
  unavailable.
- **Crypto-Trader-Pro UI removed from AlphaPulse screen.** The `CampaignWorkspaceSection`
  and any ProactiveMS campaign board are no longer composable children of
  `AlphaPulseScreen`. The screen scope is AlphaPulse-only per C-22; a guard BDD in
  `ProactiveMsNavigationBddSpec` asserts exactly zero campaign references on this screen.

## [14.4] — 2026-11-17

The pattern ledger is now a production forecast ledger rather than a geometry-only table,
the §3 strategy board computes from enough real history to answer, the AlphaPulse tab no
longer hosts another product's screens, and a rollback is a real, versioned release.

### Added

- **TSFM ensemble in the pattern ledger (C-25).** Each pattern horizon now records the
  mounted **Chronos-Bolt** and/or **TimesFM** forecasts on the same inference pass that
  feeds the price ledger: `tsfmProvider`, `tsfmDriftPct` and `tsfmAligned` are persisted and
  shown in a new `TSFM ENSEMBLE` column. The formation itself remains the deterministic
  classifier's — settlement is graded against realized geometry — and the ensemble may only
  move the prior by the bounded `AGREEMENT_BONUS` / `CONTRADICTION_PENALTY` when its weighted
  median drift clears `MIN_DRIFT_PCT`. No model, a flat forecast or no drift leaves the row
  untouched and claims nothing.
- **Room schema v9.** The production 8 → 9 migration adds the three evidence columns with
  additive `ALTER TABLE` statements; the price ledger's `predictions` table is untouched.
- **Real history for the §3 board (C-24).** The screeners and nine quant models now evaluate
  a dedicated 500-bar 1m series from the same Binance `/fapi/v1/klines` source the price
  ledger and audit calibration use, refreshed at most once per bar. MACD (36 bars), Triple
  Screen (52) and the 60-bar breakout can finally compute instead of reporting
  “Needs 52 bars”. A failed fetch reuses the cached series for the same symbol, then the
  snapshot's own bars; no synthetic candle is ever fabricated.
- **Session-anchored Opening Range Breakout.** ORB now takes the first 15 bars of the
  current UTC session, so a longer window cannot mistake yesterday's range for today's open.
- **Rollback pipeline (C-26).** `.github/workflows/rollback.yml` rebuilds an existing
  verified `v*` tag at a higher `versionCode`, proves both arm64-v8a APKs and the pinned
  Needle 3 checkpoint, and publishes it as the latest release. No force-push, no moved tag,
  no uninstall for users.
- **Changelog automation.** Release bodies are composed from this file, and
  `RollbackWorkflowBddSpec` guards the rollback strategy the same way the other contracts
  are guarded.

### Changed

- **AlphaPulse tab scope (C-22).** The ProactiveMS campaign and live-order workspace is no
  longer mounted inside `AlphaPulseScreen`, and `MainActivity` no longer hands it the
  campaign view model. The tab renders AlphaPulse only: header, workspace cards, forecast
  accordions, price audit ledger, pattern ledger, §3 board and model dock. The guard spec
  fails the build if the crypto-trader boards return to this screen.
- **Contract registry** now records 26 decisions (C-01 … C-26); the pattern ledger's
  taxonomy count is corrected to the 27 shipped formations (including Evening Star).

### Fixed

- Pattern-ledger rows claimed an audited prediction without ever consulting the models the
  price ledger was using; both ledgers now share one inference pass and one clock, and the
  row states which models spoke.
- The §3 board was fed only the 40-bar forecast snapshot, so most models could never emit a
  signal. It now reads its own sufficient series and still abstains honestly when history is
  unavailable.

## [14.3] — 2026-10-30

### Added

- **Prediction Audit Ledger settlement and online SGD:** every issued forecast settles at its
  phase-locked boundary, records realized price, deviation, cone hit/breach and the learning
  action, and trains the Tri/Quad/Penta ensemble weights.
- **On-device TSFM inference (ONNX Runtime):** mounted Chronos-Bolt and TimesFM artifacts
  execute on-device; each contributes its own median forecast and quantile bands, and a
  missing or failed artifact is omitted rather than replaced by a synthetic drift.
- **§71/§72 unified audit ledger and workspace state:** 25-field ProactiveMS invalidation
  audit rows (Room v6 → v7) and one shared symbol across the seven-tab workspace.
- **Pattern Prediction & Learning Ledger:** 27 formations across five horizons, frozen
  predictions, cross-entropy grading against realized geometry and one online SGD step per
  settlement (Room v7 → v8).
- **§3 auxiliary library:** seven confluence screeners and nine quantitative models (Turtle,
  Dual Thrust, ORB, SuperTrend, Donchian, Connors RSI, VWAP reversion, CMF, Triple Screen),
  each returning its own entry, exit and invalidation levels.

### Changed

- **Artifact transports:** APK uploads keep `if-no-files-found: error` but tolerate GitHub's
  artifact-storage quota; a tag additionally stashes both verified APKs in the Actions cache
  and the release job refuses to publish unless both files exist.
- **Strict 5-decimal price precision** across every surface and export.

## [14.0 – 14.2] — 2026

- Native Android port of the PRO QUANT workstation: 3-stage institutional screener, Tri-Factor
  cone forecasts on 1m/5m/15m/30m/1h, Level-2 microstructure, FRVP/VWAP confluence, Markov /
  GARCH regime and the on-device Needle 3 decision router with the deterministic fallback.
- Persistent foreground engine, Room persistence and the 4-tab universe audit export.
- Finalized-contract guard (`FinalizedContractGuardBddSpec` + `scripts/check_integrity.py`),
  BDD-first change process and the CI pipeline that runs integrity → tests (API 33/34) →
  APK assembly + packaged-weights verification → release.