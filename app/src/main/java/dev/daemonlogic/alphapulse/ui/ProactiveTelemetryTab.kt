package dev.daemonlogic.alphapulse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.domain.adaptive.ModelHealthTelemetry
import dev.daemonlogic.alphapulse.domain.adaptive.SourceType
import dev.daemonlogic.alphapulse.engine.DerivativesTelemetry
import dev.daemonlogic.alphapulse.engine.HardwareDiagnosticsProvider
import dev.daemonlogic.alphapulse.ui.theme.AmberWarning
import dev.daemonlogic.alphapulse.ui.theme.CardBackground
import dev.daemonlogic.alphapulse.ui.theme.CardBorder
import dev.daemonlogic.alphapulse.ui.theme.CrimsonBear
import dev.daemonlogic.alphapulse.ui.theme.CyanAccent
import dev.daemonlogic.alphapulse.ui.theme.EmeraldBull
import dev.daemonlogic.alphapulse.ui.theme.SlateTextMuted
import dev.daemonlogic.alphapulse.ui.theme.SlateTextPrimary
import dev.daemonlogic.alphapulse.ui.theme.SlateTextSecondary
import java.util.Locale

/**
 * ProactiveMS Telemetry — the venue, feed and envelope readout behind the desk.
 *
 * It replaces the four-line text block the old host printed for this tab: every value is a
 * measurement from the live [MainUiState] (latency, freshness, rejects, exposure), laid out
 * in the same cards and typography as the AlphaPulse workspace so the two screens read as
 * one product. Nothing here is invented: a quiet feed shows its real age, not zero.
 *
 * Spec Ref: Phase 2 §32, §56, §72
 */
@Composable
fun ProactiveTelemetryTab(state: MainUiState, modifier: Modifier = Modifier) {
    val health = state.venueHealth
    val risk = state.riskEnvelope

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(14.dp)
            .testTag("proactive_telemetry_tab"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            TelemetryHeader(health = health, isLiveUniverse = state.isLiveUniverse)
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                SectionTitle("VENUE & FEED TELEMETRY")
                MetricRow(
                    Metric("BINANCE PING", pingLabel(health.binancePingMs), pingColor(health.binancePingMs, health.isLatencySpike)),
                    Metric("COINGLASS PING", pingLabel(health.coinglassPingMs), pingColor(health.coinglassPingMs, health.isLatencySpike)),
                    Metric("BOOK SPREAD", String.format(Locale.US, "%.2f bps", health.spreadBps), CyanAccent)
                )
                Spacer(modifier = Modifier.height(6.dp))
                MetricRow(
                    Metric(
                        "FEED AGE",
                        "${health.feedStalenessSec}s",
                        if (health.isFeedStale) AmberWarning else EmeraldBull
                    ),
                    Metric(
                        "REJECT RATE",
                        String.format(Locale.US, "%.2f%%", health.orderRejectRatePct),
                        if (health.orderRejectRatePct > 1.0) AmberWarning else SlateTextPrimary
                    ),
                    Metric("RAM", "${health.availableRamMb} MB", if (health.isRamConstrained) AmberWarning else SlateTextPrimary)
                )
                Spacer(modifier = Modifier.height(6.dp))
                MetricRow(
                    // C-78: provenance, with the proven/screened count — not a bare
                    // SEED/LIVE that contradicts three active strategies.
                    Metric(
                        "UNIVERSE",
                        state.universeStatus.label,
                        if (state.universeStatus.admitsTrading) EmeraldBull else AmberWarning
                    ),
                    Metric("CAMPAIGNS", "${state.campaigns.size}", SlateTextPrimary),
                    Metric("AUDIT ROWS", "${state.auditLogs.size}", SlateTextPrimary)
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                SectionTitle("VENUE HEALTH CHECKS")
                HealthRow("Price feed stream", if (health.isFeedStale) "STALE" else "LIVE", !health.isFeedStale)
                HealthRow(
                    "Exchange latency",
                    if (health.isLatencySpike) "SPIKE" else "${health.binancePingMs} ms",
                    !health.isLatencySpike
                )
                HealthRow(
                    "Device memory",
                    if (health.isRamConstrained) "CONSTRAINED" else "${health.availableRamMb} MB free",
                    !health.isRamConstrained
                )
                HealthRow(
                    "Thermal / low power",
                    when {
                        health.isThermallyThrottled -> "THROTTLED"
                        health.isLowPowerMode -> "POWER SAVE"
                        else -> "NOMINAL"
                    },
                    !health.isLowPowerMode && !health.isThermallyThrottled
                )
            }
        }

        item {
            val modelHealth by ModelHealthTelemetry.entries.collectAsState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
                    .testTag("telemetry_model_health")
            ) {
                SectionTitle("MODEL HEALTH · ${ModelHealthTelemetry.ABI}")
                ModelHealthTelemetry.snapshot().forEach { base ->
                    val row = modelHealth[base.id] ?: base
                    healthBadgeRow(row.sourceType, "${row.label}", row.status)
                }
            }
        }

        item {
            val derivatives by DerivativesTelemetry.state.collectAsState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
                    .testTag("telemetry_derivatives_provenance")
            ) {
                SectionTitle("DERIVATIVES PROVENANCE")
                HealthRow("Funding", derivatives.fundingSource, derivatives.fundingSource == "BINANCE_REST")
                HealthRow("Open interest", derivatives.openInterestSource, derivatives.openInterestSource == "BINANCE_REST" || derivatives.openInterestSource == "CACHE")
                HealthRow("Historical OI", derivatives.historicalOiSource, derivatives.historicalOiSource != "UNAVAILABLE")
                HealthRow("Shadow divergences", derivatives.shadowDivergenceCount.toString(), derivatives.shadowDivergenceCount == 0)
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                SectionTitle("RISK ENVELOPE")
                MetricRow(
                    Metric("ACCOUNT EQUITY", "$${risk.accountEquityUsd.toInt()}", SlateTextPrimary),
                    Metric(
                        "GROSS EXPOSURE",
                        "$${risk.currentGrossExposureUsd.toInt()} / $${risk.maxGrossExposureUsd.toInt()}",
                        CyanAccent
                    ),
                    Metric(
                        "DAILY PNL",
                        String.format(
                            Locale.US,
                            "%s$%.2f",
                            if (risk.dailyPnLUsd >= 0.0) "+" else "-",
                            kotlin.math.abs(risk.dailyPnLUsd)
                        ),
                        if (risk.dailyPnLUsd >= 0.0) EmeraldBull else CrimsonBear
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                MetricRow(
                    Metric("DAILY STOP", "${risk.dailyLossLimitR}R", AmberWarning),
                    Metric(
                        "WORST-CASE STOP-OUT",
                        String.format(Locale.US, "%.2fR", risk.worstCaseStopOutR),
                        if (risk.worstCaseStopOutR > 1.2) CrimsonBear else CyanAccent
                    ),
                    Metric(
                        "KILL SWITCH",
                        if (risk.isKillSwitchEngaged) "ENGAGED" else "STANDBY",
                        if (risk.isKillSwitchEngaged) CrimsonBear else EmeraldBull
                    )
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                    .padding(12.dp)
            ) {
                SectionTitle("SESSION")
                HealthRow("Execution mode", state.executionMode.displayName.uppercase(), true)
                val planOnlyMode = state.executionMode == ExecutionMode.PAPER || state.executionMode == ExecutionMode.SHADOW
                HealthRow(
                    "In-memory API session",
                    if (state.isSessionActive) "ACTIVE (RAM)" else "LOCKED / NO KEY",
                    isSessionPass(state.isSessionActive, planOnlyMode)
                )
                HealthRow(
                    "Real futures wallet",
                    state.liveWalletUsd?.let { String.format(Locale.US, "%.2f USDT", it) } ?: "PAPER WALLET",
                    isWalletPass(state.liveWalletUsd != null, planOnlyMode)
                )
            }
        }

    }
}

@Composable
private fun TelemetryHeader(health: VenueHealth, isLiveUniverse: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBackground, RoundedCornerShape(10.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "SYSTEM TELEMETRY",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = CyanAccent,
                        letterSpacing = 0.5.sp
                    )
                )
                Text(
                    text = "Venue, feed and envelope readout for the running workspace",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                        color = SlateTextMuted,
                        fontSize = 10.sp
                    ),
                    modifier = Modifier.padding(top = 3.dp)
                )
                if (!health.isHealthy) {
                    Text(
                        text = "First cause: ${degradedCause(health)}",
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                            color = AmberWarning,
                            fontSize = 9.sp
                        ),
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .testTag("telemetry_degraded_cause")
                    )
                }
            }
            StatusPill(
                label = when {
                    !health.isHealthy -> "DEGRADED"
                    !isLiveUniverse -> "OFFLINE SEED"
                    else -> "HEALTHY"
                },
                tint = when {
                    !health.isHealthy -> CrimsonBear
                    !isLiveUniverse -> AmberWarning
                    else -> EmeraldBull
                }
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = SlateTextSecondary,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

private data class Metric(val label: String, val value: String, val tint: Color)

@Composable
private fun MetricRow(vararg metrics: Metric) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        metrics.forEach { metric ->
            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(Color(0xFF0D1526), RoundedCornerShape(6.dp))
                    .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = metric.label,
                    color = SlateTextMuted,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = metric.value,
                    color = metric.tint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

@Composable
/** Maps SourceType to the badge dot color for the Telemetry tab. */
private fun SourceType.badgeColor(): Color = when (this) {
    SourceType.MODEL -> EmeraldBull
    SourceType.DETERMINISTIC -> CyanAccent
    SourceType.WARMING_UP -> AmberWarning
    SourceType.FALLBACK -> CrimsonBear
    SourceType.NOT_LOADED -> CrimsonBear
}

@Composable
private fun healthBadgeRow(sourceType: SourceType, label: String, status: String) {
    val tint = sourceType.badgeColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = SlateTextPrimary,
                fontSize = 10.sp,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = status,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HealthRow(label: String, value: String, isPass: Boolean) {
    val tint = if (isPass) EmeraldBull else CrimsonBear
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                color = SlateTextPrimary,
                fontSize = 10.sp,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = value,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatusPill(label: String, tint: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.15f))
            .border(1.dp, tint.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

/** v1.0.57 (item 2): sentinel latencies are never measured latencies. */
private fun pingLabel(ms: Long): String = when (ms) {
    HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS -> "UNREACHABLE"
    HardwareDiagnosticsProvider.AUTH_ERROR_LATENCY_MS -> "AUTH_ERROR"
    HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS -> "RATE_LIMITED"
    else -> "$ms ms"
}

private fun pingColor(ms: Long, spike: Boolean): Color = when {
    ms == HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS -> AmberWarning
    ms == HardwareDiagnosticsProvider.AUTH_ERROR_LATENCY_MS -> AmberWarning
    ms == HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS -> AmberWarning
    spike -> CrimsonBear
    else -> EmeraldBull
}

/** In PAPER/SHADOW a locked session (no live key) is the intended state, not a failure. */
private fun isSessionPass(isActive: Boolean, planOnlyMode: Boolean): Boolean =
    planOnlyMode || isActive

/** In PAPER/SHADOW the paper wallet label is the intended state, not a missing wallet. */
private fun isWalletPass(hasLiveWallet: Boolean, planOnlyMode: Boolean): Boolean =
    planOnlyMode || hasLiveWallet

/** First degraded cause, in check order, so the DEGRADED pill names its reason. */
private fun degradedCause(health: VenueHealth): String {
    val causes = buildList {
        if (health.isFeedStale) add("Feed stale (${health.feedStalenessSec}s)")
        if (health.isThermallyThrottled) add("Thermal throttling")
        if (health.isLowPowerMode) add("Low-power mode")
        if (health.isRamConstrained) add("Memory constrained (${health.availableRamMb} MB free)")
        if (health.isLatencySpike) add("Binance latency spike (${health.binancePingMs} ms)")
    }
    return causes.firstOrNull() ?: "Healthy"
}
