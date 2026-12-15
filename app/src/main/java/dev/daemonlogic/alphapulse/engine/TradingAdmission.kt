package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset

/**
 * C-70 — only the screened universe may be traded.
 *
 * The offline seed exists to paint a first frame; it is not a universe. Campaign planning,
 * paper fills and replays all read this one rule, so a seed row can never be staged,
 * filled or replayed while the institutional screen has not admitted it. A universe that
 * did not come from the live screen admits nothing.
 *
 * Spec Ref: §4, §36, C-70
 */
object TradingAdmission {

    /** The symbols the screen admitted. An offline seed admits none. */
    fun admittedSymbols(universe: List<CryptoAsset>, universeIsLive: Boolean): Set<String> {
        if (!universeIsLive) return emptySet()
        return universe.mapNotNull { asset ->
            asset.symbol.trim().takeIf { it.isNotEmpty() }
        }.toSet()
    }

    /** Whether [symbol] may be staged, filled or replayed in this universe. */
    fun admits(symbol: String, universe: List<CryptoAsset>, universeIsLive: Boolean): Boolean {
        val trimmed = symbol.trim()
        if (trimmed.isEmpty()) return false
        return admittedSymbols(universe, universeIsLive).contains(trimmed)
    }

    /** [items] whose symbol is admitted, in their original order. */
    fun <T> admitting(
        items: List<T>,
        symbolOf: (T) -> String,
        universe: List<CryptoAsset>,
        universeIsLive: Boolean
    ): List<T> {
        val admitted = admittedSymbols(universe, universeIsLive)
        if (admitted.isEmpty()) return emptyList()
        return items.filter { admitted.contains(symbolOf(it).trim()) }
    }
}
