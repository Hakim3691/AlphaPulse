package dev.daemonlogic.alphapulse.domain.presentation

import dev.daemonlogic.alphapulse.data.db.PredictionEntity
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import dev.daemonlogic.alphapulse.domain.screener.UniverseCatalog

/**
 * Single source of truth for which rows the forecast horizon table may show.
 *
 * The price prediction ledger used to display whatever the prediction flow emitted. When
 * no coin was selected it showed every coin's rows at once (BANK, ARK, ANT, ... across all
 * horizons), and a filter that excluded the inspected coin left that coin's rows on screen.
 * The scope below binds the table to the selected coin and to the same universe switches the
 * coin selector uses ([UniverseCatalog.candidates]: SHOW ALL, <= $10 Only and the quant /
 * verification gate). If no coin is selected, the selected row no longer exists, the
 * selected coin fails the active filter, or the strict verified list is empty, the result
 * has zero rows and an explicit empty message - never rows from another coin.
 *
 * Spec Ref: §21 Prediction Audit Ledger, §2 Screening & Universe Discovery, C-99
 */
enum class ForecastScopeState {
    /** Selected coin exists, passes the active filters and owns the returned rows. */
    SCOPED,
    /** No coin is selected, or the selected symbol has no coin row in the universe. */
    NO_COIN_SELECTED,
    /** The active filter set has zero candidates (for example 0 verified coins). */
    NO_VERIFIED_COINS,
    /** The selected coin is excluded by the active filter or verification gate. */
    FILTERED_OUT
}

data class ForecastScopeResult(
    /** The symbol the rows are scoped to, or blank when no coin is selected. */
    val symbol: String,
    /** Rows for [symbol] only, after the horizon filter. Empty unless state is SCOPED. */
    val rows: List<PredictionEntity>,
    val state: ForecastScopeState,
    /** Explicit message to render when [rows] is empty. */
    val emptyMessage: String
) {
    val isEmpty: Boolean get() = rows.isEmpty()
}

object ForecastLedgerScope {

    const val NO_COIN_SELECTED_MESSAGE: String = "No coin selected"
    const val NO_MATCH_MESSAGE: String = "No forecast rows match the active filter"

    fun resolve(
        predictions: List<PredictionEntity>,
        selectedSymbol: String,
        screenedCoins: List<ScreenedCoin>,
        activeCoins: List<ScreenedCoin> = emptyList(),
        showAllActive: Boolean = false,
        under10Only: Boolean = false,
        horizonFilter: String = "ALL"
    ): ForecastScopeResult {
        val symbol = selectedSymbol.trim()
        if (symbol.isBlank()) {
            return ForecastScopeResult(
                symbol = "",
                rows = emptyList(),
                state = ForecastScopeState.NO_COIN_SELECTED,
                emptyMessage = NO_COIN_SELECTED_MESSAGE
            )
        }
        // The selected coin must still exist in one of the universe snapshots. A stale
        // symbol left behind by a screening refresh has no coin row and is not selectable.
        val selectedCoin = screenedCoins.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
            ?: activeCoins.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
        if (selectedCoin == null) {
            return ForecastScopeResult(
                symbol = symbol,
                rows = emptyList(),
                state = ForecastScopeState.NO_COIN_SELECTED,
                emptyMessage = NO_COIN_SELECTED_MESSAGE
            )
        }
        // Same filter composition the coin selector renders: SHOW ALL, <= $10 Only and the
        // quant / verification screen (Calmar > 0 and Sharpe > 0 when SHOW ALL is off).
        val candidates = UniverseCatalog.candidates(
            screenedCoins = screenedCoins,
            activeCoins = activeCoins,
            showAllActive = showAllActive,
            under10Only = under10Only
        )
        if (candidates.isEmpty()) {
            // Zero verified candidates can still be the selected coin's own filter failure:
            // the ten-dollar cap rejected its price, or the quant gate rejected its ratios.
            val failedUnder10 = under10Only && selectedCoin.lastPrice > 10.0
            val failedQuant = !showAllActive && screenedCoins.none {
                it.symbol.equals(symbol, ignoreCase = true) &&
                    it.calmarRatio > 0.0 && it.sharpeRatio > 0.0
            }
            val filteredOut = failedUnder10 || (screenedCoins.isNotEmpty() && failedQuant)
            return ForecastScopeResult(
                symbol = symbol,
                rows = emptyList(),
                state = if (filteredOut) ForecastScopeState.FILTERED_OUT else ForecastScopeState.NO_VERIFIED_COINS,
                emptyMessage = NO_MATCH_MESSAGE
            )
        }
        if (candidates.none { it.symbol.equals(symbol, ignoreCase = true) }) {
            return ForecastScopeResult(
                symbol = symbol,
                rows = emptyList(),
                state = ForecastScopeState.FILTERED_OUT,
                emptyMessage = NO_MATCH_MESSAGE
            )
        }
        val rows = predictions
            .filter { it.symbol.equals(symbol, ignoreCase = true) }
            .filter { horizonFilter == "ALL" || it.horizonId == horizonFilter }
        return ForecastScopeResult(
            symbol = symbol,
            rows = rows,
            state = ForecastScopeState.SCOPED,
            emptyMessage = if (rows.isEmpty()) NO_MATCH_MESSAGE else ""
        )
    }
}
