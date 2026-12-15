package dev.daemonlogic.alphapulse.ui.components

/**
 * The §74 Quant Strategy Board.
 *
 * Why this exists
 * ---------------
 * §3's library is only useful if its verdicts are visible. This board renders the seven
 * technical confluence screeners and the nine quantitative models evaluated on the same
 * bars the current snapshot already fetched, with each model's own entry, exit and
 * invalidation levels. A model with too little history renders as FLAT rather than
 * borrowing a level it did not compute.
 *
 * Spec Ref: §74 Auxiliary Confluence Screeners & Quantitative Strategy Models, Directive §3
 */

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.daemonlogic.alphapulse.domain.catalogue.CatalogueLedger
import dev.daemonlogic.alphapulse.domain.catalogue.CatalogueLedgerInfo
import dev.daemonlogic.alphapulse.domain.catalogue.TradeIdea
import dev.daemonlogic.alphapulse.domain.catalogue.TradeIdeasCatalog
import dev.daemonlogic.alphapulse.domain.presentation.StrategyClusters
import dev.daemonlogic.alphapulse.domain.presentation.StrategyConflicts
import dev.daemonlogic.alphapulse.domain.presentation.StrategyLevels
import dev.daemonlogic.alphapulse.domain.presentation.ZoneMetadata
import dev.daemonlogic.alphapulse.domain.strategy.ScreenerSignal
import dev.daemonlogic.alphapulse.domain.strategy.SignalDirection
import dev.daemonlogic.alphapulse.domain.strategy.StrategySignal
import dev.daemonlogic.alphapulse.ui.theme.BrandAccent
import dev.daemonlogic.alphapulse.ui.theme.BrandAmber
import dev.daemonlogic.alphapulse.ui.theme.BrandBearish
import dev.daemonlogic.alphapulse.ui.theme.BrandBorder
import dev.daemonlogic.alphapulse.ui.theme.BrandBullish
import dev.daemonlogic.alphapulse.ui.theme.BrandSurface
import java.util.Locale

private const val COLLAPSED_ROWS = 3

private fun directionColor(direction: SignalDirection): Color = when (direction) {
    SignalDirection.BULLISH -> BrandBullish
    SignalDirection.BEARISH -> BrandBearish
    SignalDirection.NEUTRAL -> Color(0xFF94A3B8)
}

private fun directionLabel(direction: SignalDirection): String = when (direction) {
    SignalDirection.BULLISH -> "LONG"
    SignalDirection.BEARISH -> "SHORT"
    SignalDirection.NEUTRAL -> "FLAT"
}

private fun level(value: Double?): String =
    if (value == null) "—" else String.format(Locale.US, "%.4f", value)

@Composable
fun QuantStrategyBoardSection(
    screenerSignals: List<ScreenerSignal>,
    strategySignals: List<StrategySignal>,
    /** `SHOW ALL` is off by default: FLAT setups are noise until the user asks. */
    initiallyShowAll: Boolean = false,
    /** C-66: the quant catalogue the board evaluates, shown from its info action. */
    catalogueIdeas: List<TradeIdea> = emptyList()
) {
    var showAll by remember { mutableStateOf(initiallyShowAll) }
    var catalogueOpen by remember { mutableStateOf(false) }
    val catalogue = catalogueIdeas.ifEmpty { TradeIdeasCatalog.all }
    // C-90: several rows are the same observation (SMA, MA alignment, MACD and Supertrend
    // are all trend reads). The collapsed board keeps three rows; SHOW ALL keeps the stack.
    val activeRows = strategySignals.filter { it.direction != SignalDirection.NEUTRAL }
    val visibleStrategies = if (showAll) {
        strategySignals
    } else {
        StrategyClusters.primaryRows(activeRows, limit = COLLAPSED_ROWS)
    }
    val clusterSummary = StrategyClusters.counts(activeRows).entries
        .joinToString("  ") { (cluster, count) -> "${cluster.label} $count" }

    if (catalogueOpen) {
        CatalogueInfoDialog(
            isOpen = true,
            ledger = CatalogueLedger.STRATEGY,
            ideas = CatalogueLedgerInfo.ideasFor(CatalogueLedger.STRATEGY, catalogue),
            onDismiss = { catalogueOpen = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(BrandSurface)
            .border(1.dp, BrandBorder, RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // C-81: name the bar the rules read, so a 10-second cycle updating an
            // hourly board does not read as a stalled engine.
            val barOpen = System.currentTimeMillis() /
                dev.daemonlogic.alphapulse.engine.QuantBoardFreshness.DEFAULT_INTERVAL_MS *
                dev.daemonlogic.alphapulse.engine.QuantBoardFreshness.DEFAULT_INTERVAL_MS
            val freshness = dev.daemonlogic.alphapulse.engine.QuantBoardFreshness.of(
                lastBarOpenMs = barOpen,
                nowMs = System.currentTimeMillis()
            )
            Column {
                Text(
                    text = "QUANT STRATEGY BOARD",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "${freshness.asOfLabel} · ${freshness.nextRefreshLabel}",
                    color = BrandAmber,
                    fontSize = 8.sp
                )
                if (clusterSummary.isNotBlank()) {
                    Text(
                        text = "CORRELATION: $clusterSummary",
                        color = BrandAccent,
                        fontSize = 7.sp,
                        modifier = Modifier.testTag("quant_cluster_summary")
                    )
                }
            }
            val active = strategySignals.count { it.isActive }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Trade ideas behind this ledger",
                    tint = BrandAccent,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable { catalogueOpen = true }
                        .testTag("ledger_info_button")
                )
                Text(
                    text = "$active / ${strategySignals.size} ACTIVE",
                    color = BrandAmber,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
                // Directive §3: FLAT strategies stay hidden until this is switched on.
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (showAll) BrandAccent.copy(alpha = 0.2f) else BrandBorder.copy(alpha = 0.25f))
                        .border(
                            1.dp,
                            if (showAll) BrandAccent else BrandBorder,
                            RoundedCornerShape(4.dp)
                        )
                        .clickable { showAll = !showAll }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "SHOW ALL",
                        color = if (showAll) BrandAccent else Color(0xFF94A3B8),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        HorizontalDivider(color = BrandBorder)

        if (screenerSignals.isEmpty() && strategySignals.isEmpty()) {
            Text(
                text = "Waiting for the first evaluation cycle…",
                color = Color(0xFF94A3B8),
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
            return@Column
        }

        // Confluence screeners: one compact chip per §3 screener.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            screenerSignals.forEach { screener ->
                Text(
                    text = "${screener.name}: ${directionLabel(screener.direction)}",
                    color = directionColor(screener.direction),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(BrandBorder.copy(alpha = 0.35f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        HorizontalDivider(color = BrandBorder)

        // D3: one direction leads; opposing setups are retained but tagged.
        val dominant = StrategyConflicts.dominantDirection(strategySignals)
        visibleStrategies.forEach { strategy ->
            StrategyRow(strategy, dominant)
        }

        if (visibleStrategies.isEmpty()) {
            Text(
                text = "All setups FLAT — SHOW ALL to review every model.",
                color = Color(0xFF94A3B8),
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun StrategyRow(strategy: StrategySignal, dominant: SignalDirection?) {
    val conflictTag = StrategyConflicts.tagOf(strategy, dominant)
    val conflictNote = StrategyConflicts.noteOf(strategy, dominant)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = strategy.name,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = StrategyClusters.of(strategy.name).label,
                    color = BrandAccent,
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold
                )
                conflictTag?.let { tag ->
                    val isConflict = tag.contains("CONFLICT")
                    Text(
                        text = tag,
                        color = if (isConflict) BrandAmber else BrandBullish,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (isConflict) BrandAmber.copy(alpha = 0.15f)
                                else BrandBullish.copy(alpha = 0.15f)
                            )
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = directionLabel(strategy.direction),
                color = directionColor(strategy.direction),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // §3 addition: a card with no trigger publishes no fake levels.
        val hasLevels = strategy.entry != null || strategy.exit != null || strategy.invalidation != null
        Text(
            text = if (hasLevels) {
                "ENTRY ${level(strategy.entry)}   EXIT ${level(strategy.exit)}   " +
                    "INVALID ${strategy.invalidation?.let { String.format(Locale.US, "%.4f", it) } ?: "--"}"
            } else {
                StrategyLevels.unavailableStatus()
            },
            color = Color(0xFF94A3B8),
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )

        if (hasLevels) {
            Text(
                text = StrategyLevels.invalidationLabel(strategy.invalidation),
                color = Color(0xFF64748B),
                fontSize = 8.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // §3 addition: structural metadata — how far the shelf is and whether it
        // has been tested already.
        Text(
            text = ZoneMetadata.format(strategy.distanceAtr, strategy.zoneTouches),
            color = Color(0xFF64748B),
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace
        )

        Text(
            text = conflictNote ?: strategy.detail,
            color = if (conflictNote != null) BrandAmber else Color(0xFF64748B),
            fontSize = 9.sp
        )
    }
}
