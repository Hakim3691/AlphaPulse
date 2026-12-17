package dev.daemonlogic.alphapulse.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.daemonlogic.alphapulse.data.model.BacktestMetrics
import dev.daemonlogic.alphapulse.engine.ReplayProvenance
import dev.daemonlogic.alphapulse.engine.ReplayProvenancePolicy
import dev.daemonlogic.alphapulse.engine.SimulationHarness
import dev.daemonlogic.alphapulse.engine.SimulationScenario
import dev.daemonlogic.alphapulse.ui.theme.AmberWarning
import dev.daemonlogic.alphapulse.engine.ReplayEngine.ReplayResult
import dev.daemonlogic.alphapulse.ui.ReplayPresentation
import dev.daemonlogic.alphapulse.ui.theme.CardBackground
import dev.daemonlogic.alphapulse.ui.theme.CardBorder
import dev.daemonlogic.alphapulse.ui.theme.CrimsonBear
import dev.daemonlogic.alphapulse.ui.theme.CyanAccent
import dev.daemonlogic.alphapulse.ui.theme.EmeraldBull
import dev.daemonlogic.alphapulse.ui.theme.SlateTextMuted
import dev.daemonlogic.alphapulse.ui.theme.SlateTextPrimary
import dev.daemonlogic.alphapulse.ui.theme.SlateTextSecondary

@Composable
fun SimulationScreen(
    metrics: BacktestMetrics,
    selectedScenario: SimulationScenario?,
    onRunScenario: (SimulationScenario) -> Unit,
    lastReplay: ReplayResult? = null,
    isReplayRunning: Boolean = false,
    onRunReplay: (Boolean) -> Unit = {},
    /** C-69: why the last replay could not measure this coin, when it could not. */
    replayNotice: String? = null,
    /** C-82: the coin every card will replay, named on the card itself. */
    selectedSymbol: String? = null,
    /** C-83: which coin the benchmark numbers were measured on. */
    provenance: ReplayProvenance? = null,
    modifier: Modifier = Modifier
) {
    // C-82: the harness is the one scenario list. A second copy in this screen is how
    // the cards and the replay drifted apart.
    val harness = SimulationHarness()
    val scenarios = harness.availableScenarios
    // C-83: a benchmark belongs to the coin it ran on. Another coin's numbers are withheld.
    val replayView = ReplayProvenancePolicy.view(provenance, selectedSymbol)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp)
            .testTag("simulation_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "HISTORICAL REPLAY & BACKTEST HARNESS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = CyanAccent,
                        letterSpacing = 0.5.sp
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Testing proactive asymmetry vs symmetric baseline across volatile market regimes",
                    style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 10.sp)
                )
            }
        }

        // Key Backtest Outputs Table (Section 37)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "KEY PERFORMANCE OUTPUTS (REPLAY BENCHMARK)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = SlateTextSecondary,
                        fontSize = 10.sp
                    )
                )

                // C-97: determine the measured coin symbol from provenance or lastReplay.
                // If provenance is available but symbols don't match the current selection,
                // use the coin that was actually measured.
                val effectiveSelectedSymbol = if (provenance?.symbol != null || lastReplay != null) {
                    provenance?.symbol?.trim()?.uppercase()
                        .orElse(lastReplay?.coin?.symbol?.trim()?.uppercase() ?: selectedSymbol?.trim()?.uppercase())
                } else {
                    selectedSymbol?.trim()?.uppercase()
                }

                val effectiveProvenance = if (provenance == null && lastReplay != null) {
                    ReplayProvenance(
                        symbol = lastReplay.coin.symbol,
                        candleCount = lastReplay.candleCount,
                        measuredAtMs = lastReplay.measuredAtMs
                    )
                } else {
                    provenance
                }

                val effectiveReplayView = ReplayProvenancePolicy.view(effectiveProvenance, effectiveSelectedSymbol)

                Text(
                    text = effectiveReplayView.heading,
                    color = if (effectiveReplayView.showsValues) EmeraldBull else AmberWarning,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .testTag("replay_provenance")
                )

                effectiveReplayView.warning?.let { warning ->
                    Text(
                        text = warning,
                        color = AmberWarning,
                        fontSize = 9.sp,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .testTag("replay_provenance_warning")
                    )
                }

                if (!effectiveReplayView.showsValues && lastReplay == null) {
                    Text(
                        text = "No replay measured — run Replay History to populate these metrics.",
                        color = SlateTextMuted,
                        fontSize = 9.sp,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .testTag("replay_benchmark_empty")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                MetricItem(
                    title = "Captured Move Before Confirmation",
                    value = if (replayView.showsValues) {
                        ReplayPresentation.percent(metrics.capturedMoveBeforeConfirmationPct)
                    } else "\u2014",
                    explanation = "Edge metric: validates proactive staging enters ahead of crowd",
                    valueColor = if (replayView.showsValues) EmeraldBull else SlateTextMuted
                )
                MetricItem(
                    title = "Avg Invalidation Speed",
                    value = if (replayView.showsValues) {
                        ReplayPresentation.seconds(metrics.averageInvalidationSpeedSec)
                    } else "\u2014",
                    explanation = "Speed cutting bad ideas before adverse momentum expands",
                    valueColor = if (replayView.showsValues) CyanAccent else SlateTextMuted
                )
                MetricItem(
                    title = "Order Miss Rate",
                    value = if (replayView.showsValues) {
                        ReplayPresentation.percent(metrics.orderMissRatePct)
                    } else "\u2014",
                    explanation = "Passive limit orders missed due to frontrunning or fast cancels",
                    valueColor = SlateTextMuted
                )
                MetricItem(
                    title = "Max Adverse Excursion (MAE)",
                    value = if (replayView.showsValues) {
                        ReplayPresentation.percent(metrics.maxAdverseExcursionPct)
                    } else "\u2014",
                    explanation = "Max unrealized heat absorbed across active campaign slices",
                    valueColor = if (replayView.showsValues) AmberWarning else SlateTextMuted
                )
                MetricItem(
                    title = "False Positive Invalidation Rate",
                    value = if (replayView.showsValues) {
                        ReplayPresentation.percent(metrics.falsePositiveInvalidationPct)
                    } else "\u2014",
                    explanation = "Premature cancellations before original target was reached",
                    valueColor = SlateTextMuted
                )
            }
        }

        // §37 historical replay runner (Phase 5)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "DETERMINISTIC HISTORICAL REPLAY (PHASE 5)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = CyanAccent,
                        fontSize = 10.sp
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Replay parameters: 1h candles · persisted kline history · deterministic seed per scenario. " +
                        "History replays the selected coin only.",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = SlateTextMuted,
                        fontSize = 9.sp
                    ),
                    modifier = Modifier.testTag("replay_parameters")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onRunReplay(false) },
                        enabled = !isReplayRunning && replayNotice == null,
                        modifier = Modifier.height(30.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isReplayRunning) Color(0xFF1E293B) else EmeraldBull,
                            contentColor = Color.Black
                        )
                    ) {
                        Text(
                            if (isReplayRunning) "Replaying…" else "Replay History",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(
                        onClick = { onRunReplay(true) },
                        enabled = !isReplayRunning && replayNotice == null,
                        modifier = Modifier.height(30.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1E293B),
                            contentColor = CyanAccent
                        )
                    ) {
                        Text("Run Symmetric Baseline", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (replayNotice != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = replayNotice,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = AmberWarning,
                            fontSize = 9.sp
                        ),
                        modifier = Modifier.testTag("replay_notice")
                    )
                } else if (lastReplay == null && !isReplayRunning) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No replay has run for this coin yet. Replay History measures it over " +
                            "the persisted 1h candles.",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = SlateTextMuted,
                            fontSize = 9.sp
                        ),
                        modifier = Modifier.testTag("replay_empty")
                    )
                }
                lastReplay?.takeIf { !it.insufficientHistory }?.let { replay ->
                    Spacer(modifier = Modifier.height(10.dp))
                    ReplayStatRow(
                        label = "Replayed boards",
                        value = "${replay.metrics.replayedCampaigns}"
                    )
                    ReplayStatRow(
                        label = "Filled slices",
                        value = "${replay.metrics.filledSliceCount}"
                    )
                    ReplayStatRow(
                        label = "Replay PnL",
                        value = ReplayPresentation.usd(replay.metrics.totalPnlUsd)
                    )
                    ReplayStatRow(
                        label = "Miss rate / Max adverse excursion",
                        value = ReplayPresentation.percent(replay.metrics.orderMissRatePct) +
                            " / " + ReplayPresentation.percent(replay.metrics.maxAdverseExcursionPct)
                    )
                    ReplayStatRow(
                        label = "False-positive / slow invalidations",
                        value =
                            ReplayPresentation.percent(replay.metrics.falsePositiveInvalidationPct) +
                                " / " + ReplayPresentation.percent(replay.metrics.slowInvalidationPct)
                    )
                    ReplayStatRow(
                        label = "Replay candles",
                        value = "${replay.candleCount}"
                    )
                    if (replay.degradedFeeds) {
                        Text(
                            text = "Crowding/liquidity feeds absent: run degraded toward neutral posture (§37)",
                            style = MaterialTheme.typography.labelSmall.copy(color = AmberWarning, fontSize = 9.sp)
                        )
                    }
                }
            }
        }

        // C-83: a regime table is a replay output; without a measurement for this coin it
        // is withheld rather than relabelled as the selected coin's history.
        if (replayView.showsValues) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "CUMULATIVE PNL BY REGIME BUCKET",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = SlateTextSecondary,
                        fontSize = 10.sp
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                metrics.pnlByRegime.forEach { (regimeName, pnl) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = regimeName,
                            style = MaterialTheme.typography.labelSmall.copy(color = SlateTextPrimary, fontSize = 10.sp)
                        )
                        Text(
                            text = "${ReplayPresentation.usd(pnl)} USD",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = if (pnl < 0) CrimsonBear else EmeraldBull,
                                fontSize = 10.sp
                            )
                        )
                    }
                }
            }
        }

        }

        // Stress-Test Scenarios Runner
        item {
            Text(
                text = "SELECT STRESS-TEST SCENARIO TO REPLAY",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = CyanAccent,
                    fontSize = 10.sp
                )
            )
            // C-84/C-97: every regime has a continuation and an exhaustion scenario, and
            // coverage is counted by regime rather than by card.
            Text(
                text = "SCENARIO COVERAGE \u2014 ${harness.coverageLabel()}",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = SlateTextMuted,
                    fontSize = 9.sp
                ),
                modifier = Modifier.testTag("scenario_coverage")
            )
            Text(
                text = harness.regimeLegend(),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = SlateTextMuted,
                    fontSize = 9.sp
                ),
                modifier = Modifier
                    .padding(top = 4.dp)
                    .testTag("scenario_regime_legend")
            )
        }

        items(scenarios, key = { it.id }) { scenario ->
            val isSelected = scenario.id == selectedScenario?.id
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardBackground)
                    .border(
                        1.dp,
                        if (isSelected) CyanAccent else CardBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onRunScenario(scenario) }
                    .padding(12.dp)
                    .testTag("scenario_card_${scenario.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = harness.cardTitle(scenario, selectedSymbol),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = SlateTextPrimary
                        ),
                        // C-85: an unbounded title pushed the Replay action out of the row.
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Button(
                        onClick = { onRunScenario(scenario) },
                        modifier = Modifier
                            .height(30.dp)
                            .testTag("scenario_replay_${scenario.id}"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1E293B),
                            contentColor = CyanAccent
                        )
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Replay ${scenario.name}",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isSelected) "Replay ✓" else "Replay", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = scenario.regime.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = CyanAccent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = Modifier.testTag("scenario_regime_${scenario.id}")
                )

                Text(
                    text = scenario.description,
                    style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 10.sp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Expected Proactive Reaction: ${scenario.expectedBehavior}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = Color(0xFF81D4FA),
                        fontSize = 9.sp
                    )
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun MetricItem(title: String, value: String, explanation: String, valueColor: Color) {
    // v1.0.57 audit fix (item 2): dashes are placeholders, not measurements. Never
    // paint a placeholder emerald/amber — mute it so the empty state reads as empty.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(color = SlateTextPrimary, fontSize = 10.sp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = valueColor,
                    fontSize = 11.sp
                )
            )
        }
        Text(
            text = explanation,
            style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 9.sp)
        )
    }
}

@Composable
private fun ReplayStatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = SlateTextPrimary, fontSize = 10.sp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = SlateTextSecondary,
                fontSize = 10.sp
            )
        )
    }
}
