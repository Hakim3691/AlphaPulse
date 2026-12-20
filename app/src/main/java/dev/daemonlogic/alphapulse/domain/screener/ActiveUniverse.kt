package dev.daemonlogic.alphapulse.domain.screener

import dev.daemonlogic.alphapulse.data.model.FilterBadgeData
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin

/**
 * The full active USDT-perpetual universe, before the institutional quant screen runs.
 *
 * Why this exists
 * ---------------
 * `SHOW ALL` used to flip only the header/toggle chrome: both the ViewModel and the
 * dropdown read [dev.daemonlogic.alphapulse.ui.viewmodel.AlphaPulseUiState.screenedCoins],
 * which already contains only coins that cleared the quant screen. Re-applying the
 * Calmar/Sharpe test to an already-filtered list can never reveal a coin the screen
 * rejected, so the list stayed identical (BR/BTW in the reported screenshots).
 *
 * This type carries the universe that entered Step 1 of the screen: every USDT pair the
 * venue reports with trading status `TRADING` and enough rolling quote volume. The quant
 * screen may narrow the default view, but `SHOW ALL` reads this list instead, so active
 * coins the screen rejected become selectable again. Active-status and volume gates are
 * still applied here; only the quant screen is bypassed.
 *
 * Spec Ref: §2 Screening & Universe Discovery, §65, C-17, C-37
 */
object ActiveUniverse {

    const val QUOTE_SUFFIX = "USDT"
    const val STATUS_TRADING = "TRADING"

    /** Lower bound the active-pair universe has always used before the four-filter screen. */
    const val MIN_QUOTE_VOLUME_USD = 1_000_000.0

    data class Ticker(
        val symbol: String,
        val lastPrice: Double,
        val highPrice: Double,
        val lowPrice: Double,
        val openPrice: Double,
        val quoteVolume: Double,
        val priceChangePercent: Double
    )

    /**
     * The pairs that belong to the active universe.
     *
     * `statuses` is the venue's symbol -> status map. A symbol the venue marks with a
     * status other than `TRADING` is excluded; a symbol missing from a partial/spot
     * fallback map is kept (the ticker's own presence and volume floor still apply) so a
     * degraded exchange-info response cannot empty the futures universe.
     */
    fun eligible(
        tickers: List<Ticker>,
        statuses: Map<String, String>? = null
    ): List<Ticker> = tickers
        .distinctBy { it.symbol }
        .filter { it.symbol.endsWith(QUOTE_SUFFIX) }
        .filter { it.quoteVolume > MIN_QUOTE_VOLUME_USD }
        .filter { t -> statuses == null || (statuses[t.symbol] ?: STATUS_TRADING) == STATUS_TRADING }

    /**
     * Full active coins as display/selection rows.
     *
     * Quant metrics are deliberately zero/absent: these coins did not pass the screen.
     * Keeping them as [ScreenedCoin] lets the existing dropdown, price formatter and
     * selection boundary consume them without a second model; trading admission still
     * uses the screened universe (C-70), so showing a coin here never admits it to a
     * campaign by itself.
     */
    fun fromTickers(
        tickers: List<Ticker>,
        statuses: Map<String, String>? = null
    ): List<ScreenedCoin> = eligible(tickers, statuses).map { ticker ->
        ScreenedCoin(
            symbol = ticker.symbol,
            lastPrice = ticker.lastPrice,
            highPrice = ticker.highPrice,
            lowPrice = ticker.lowPrice,
            openPrice = ticker.openPrice,
            volume = ticker.quoteVolume,
            realTakerBuyRatio = 0.0,
            displacement = 0.0,
            exactOI = 0.0,
            volToOiRatio = 0.0,
            priceChangePercent = ticker.priceChangePercent,
            calmarRatio = 0.0,
            sharpeRatio = 0.0,
            annualizedVol = 0.0,
            maxDrawdown = 0.0,
            daysPassedAll = 0,
            passedTodayAll = false,
            passed10DRule = false,
            filter1 = FilterBadgeData(false, ""),
            filter2 = FilterBadgeData(false, ""),
            filter3 = FilterBadgeData(false, ""),
            filter4 = FilterBadgeData(false, "")
        )
    }
}
