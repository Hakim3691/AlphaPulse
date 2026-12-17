package dev.daemonlogic.alphapulse.ui.components

/**
 * The one header AlphaPulse and the ProactiveMS workspace share.
 *
 * Why this exists
 * ---------------
 * The app used to draw two different headers on two different bars: `HeaderBar` owned
 * the AlphaPulse analysis screen, and `TopBar` owned the ProactiveMS workspace. That
 * meant the brand, the session timer, the readiness badges and the TSFM quick actions
 * disappeared the moment an operator opened the VIP workspace, and the workspace's live
 * data / mode / kill-switch / stop-out / hardware controls were invisible on the analysis
 * screen. Those are not two products with two identities; they are one app.
 *
 * There is now **one** header composable and `TopBar` is deleted. The AlphaPulse chrome
 * (brand, screening status, session timer, readiness badges, refresh) is always present.
 * The VIP block is passed as [VipHeaderState] only by the host that actually mounts the
 * campaign engine (`TraderHostActivity`); the base app passes `null`, so installing or
 * unlocking the feature still cannot add furniture to the analysis screen (C-33).
 *
 * The block is four compact rows rather than one, because the workspace controls do not
 * fit beside the brand on a 360dp phone (~379dp usable) and squeezing them made every
 * label truncate. Each row groups controls that are read together.
 *
 * v1.0.50 restyles this as the reference chrome: a floating 16dp card inset 8dp from the
 * edges, a tonal gradient with a specular top hairline, a continuous advisory marquee on
 * line 4, and responsive guard labels so a 360dp phone keeps both emergency controls
 * legible.
 *
 * The Chronos-3 / TimesFM quick actions moved out of this header into the
 * `ML ENSEMBLE WEIGHTS` card, where the weights they produce are already shown.
 *
 * Spec Ref: §40 Primary Dashboard, §22 Per-Horizon Readiness, Directive §3, C-57
 */

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.engine.UniverseProvenance
import dev.daemonlogic.alphapulse.engine.UniverseStatus
import dev.daemonlogic.alphapulse.ui.LocalChromeMotionEnabled
import dev.daemonlogic.alphapulse.ui.theme.*
import java.util.Locale

/**
 * The VIP chrome the ProactiveMS host adds to the shared header.
 *
 * It is a value object rather than eight more parameters so the base app can pass
 * `null` and get the unchanged AlphaPulse header. Every field is the same engine state
 * the workspace already renders; nothing here is owned by this composable.
 */
class VipHeaderState(
    val executionMode: ExecutionMode,
    val riskEnvelope: RiskEnvelope,
    val venueHealth: VenueHealth,
    val isSessionActive: Boolean,
    /** C-78: where the on-screen universe came from (never the admission gate). */
    val universeStatus: UniverseStatus,
    val onModeChange: (ExecutionMode) -> Unit,
    val onToggleKillSwitch: () -> Unit,
    val onOpenOrphanWarning: () -> Unit
)

@Composable
fun AlphaPulseHeader(
    sessionElapsedSeconds: Long,
    isLTFReady: Boolean,
    isMTFReady: Boolean,
    isHTFReady: Boolean,
    pipelineRunning: Boolean,
    pipelineSecondsRemaining: Int,
    onRefreshClick: () -> Unit,
    /** C-93: `MTF 4/10` while the tier is unearned; null keeps the plain label. */
    ltfProgress: String? = null,
    mtfProgress: String? = null,
    htfProgress: String? = null,
    /** C-92: the evaluation heartbeat's last interruption, when it had one. */
    evaluationContinuity: String? = null,
    /** Pins the chrome while the execution-mode menu is open. */
    onMenuOpenChange: (Boolean) -> Unit = {},
    vip: VipHeaderState? = null,
    /** C-63: the venue advisories in force, printed once on line 4's marquee. */
    advisories: List<String> = emptyList(),
    /** v1.1.3: active-coin news ticker; hidden when blank. */
    newsTicker: String = ""
) {
    val hrs = sessionElapsedSeconds / 3600
    val mins = (sessionElapsedSeconds % 3600) / 60
    val secs = sessionElapsedSeconds % 60
    val timerStr = String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)

    Box(
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 1120.dp)
                .fillMaxWidth()
                .shadow(10.dp, shape)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xF0192A23), Color(0xFA13211B))
                    )
                )
                .border(1.dp, OutlineVariant, shape)
                .drawWithContent {
                    drawContent()
                    // The reference's single top-edge specular hairline.
                    drawLine(
                        color = SpecularHighlight,
                        start = Offset(0f, 1f),
                        end = Offset(size.width, 1f),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("alpha_pulse_header"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Line 1 — identity, honesty chip, pipeline state.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(PrimaryContainerTone, Color(0xFF113B28))
                                )
                            )
                            .border(
                                1.dp,
                                BrandAccent.copy(alpha = 0.38f),
                                RoundedCornerShape(8.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "AlphaPulse Logo",
                            tint = OnPrimaryContainerTone,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "AlphaPulse",
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        letterSpacing = (-0.3).sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    vip?.let { DataSourceChip(status = it.universeStatus) }
                    HeaderStatusPill(pipelineRunning, pipelineSecondsRemaining)
                }
            }

            // Line 2 — session clock, per-horizon readiness, manual refresh.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceContainerHigh)
                        .border(1.dp, OutlineVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = "Session Timer",
                            tint = BrandAccent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "SESSION:",
                            color = TextTertiary,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = timerStr,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            // Tabular figures stop the clock from jittering every second.
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ReadinessBadge(label = "LTF Ready", isReady = isLTFReady, progress = ltfProgress)
                    ReadinessBadge(label = "MTF Ready", isReady = isMTFReady, progress = mtfProgress)
                    ReadinessBadge(label = "HTF Ready", isReady = isHTFReady, progress = htfProgress)
                }

                IconButton(
                    onClick = onRefreshClick,
                    modifier = Modifier
                        .testTag("manual_refresh_button")
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceContainerHigh)
                        .border(1.dp, OutlineVariant, RoundedCornerShape(8.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Manual Refresh",
                        tint = BrandAccent,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // C-92: uptime is not continuity. When the cycle loop was interrupted, the header
            // says how long for instead of letting the session timer imply continuous work.
            evaluationContinuity?.let { continuity ->
                Text(
                    text = continuity,
                    color = AmberWarning,
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("evaluation_continuity")
                )
            }

            // Line 3 — mode selector + kill switch + orphan guard, always visible.
            // When vip == null the mode pill shows Paper Mode and both guards render
            // disabled-styled so line 3 never collapses (HTML contract).
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                // The reference swaps to short guard labels under 480dp so neither
                // emergency control truncates on a phone.
                val compact = maxWidth < 480.dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeSelectorPill(
                        executionMode = vip?.executionMode ?: ExecutionMode.PAPER,
                        onModeChange = vip?.onModeChange ?: { },
                        onExpandedChange = onMenuOpenChange
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        KillSwitchButton(
                            engaged = vip?.riskEnvelope?.isKillSwitchEngaged == true,
                            onClick = vip?.onToggleKillSwitch ?: { },
                            enabled = vip != null,
                            compactLabel = compact,
                            modifier = Modifier.weight(1f)
                        )
                        OrphanWarningButton(
                            onClick = vip?.onOpenOrphanWarning ?: { },
                            enabled = vip != null,
                            compactLabel = compact,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Line 4 — the status ticker: one scrolling track carrying live news from the\n            // News Catalyst Engine / NewsTickerEngine, venue advisories, and session state.\n            // The static Stop-out / Ping / RAM line has been replaced with live ticker text.\n            StatusTicker(vip = vip, advisories = advisories, newsTicker = newsTicker)
        }
    }
}

/**
 * Line 4: the status strip plus every venue advisory in force.
 *
 * The reference loops a duplicated track behind a soft edge mask. `basicMarquee` gives the
 * same continuous motion without a hand-rolled infinite animation, and the motion gate
 * keeps the compose specs idle.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StatusTicker(vip: VipHeaderState?, advisories: List<String>, newsTicker: String) {
    val motion = LocalChromeMotionEnabled.current
    val track = if (motion) {
        Modifier.basicMarquee(initialDelayMillis = 1_200, repeatDelayMillis = 1_600)
    } else {
        Modifier
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, OutlineVariant, RoundedCornerShape(9.dp))
            .padding(horizontal = 10.dp)
            .then(if (motion) Modifier.tickerEdgeFade() else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Psychology,
            contentDescription = "Advisory ticker",
            tint = BrandAccent,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            modifier = Modifier.weight(1f).then(track).testTag("advisory_ticker"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (vip != null) {
                TickerText("Stop-out ${vip.riskEnvelope.worstCaseStopOutR}R")
                TickerText("Ping: ${vip.venueHealth.binancePingMs}ms")
                TickerText("RAM: ${vip.venueHealth.availableRamMB}MB")
                if (vip.isSessionActive) TickerText("LIVE SESSION")
            } else {
                TickerText("Paper Mode · no live session — kill switch and orphan guard are on standby")
            }
            // C-63: the advisories are printed once, on this track. The workspace banner
            // that used to repeat them is gone.
            advisories.forEach { advisory -> TickerText("ADVISORY · $advisory") }
            // v1.1.9: live news ticker from NewsTickerEngine, filtered to the active coin
            // with SQUARE, WHALE, and MARKET fallback tags.
            if (newsTicker.isNotBlank()) {
                TickerText(newsTicker)
            }
        }
    }
}

@Composable
private fun TickerText(text: String) {
    Text(
        text = text,
        color = TextSecondary,
        fontSize = 9.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        maxLines = 1
    )
}

/** Soft transparent edges so the marquee's loop point is invisible. */
private fun Modifier.tickerEdgeFade(): Modifier = drawWithContent {
    drawContent()
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.04f to Color.Black,
            0.96f to Color.Black,
            1f to Color.Transparent
        ),
        blendMode = BlendMode.DstIn
    )
}

private val MaterialThemeLabel = androidx.compose.ui.text.TextStyle(
    fontSize = 10.sp,
    fontFamily = FontFamily.Monospace
)

/** The §4 honesty chip: where the universe came from, with its proven count (C-78). */
@Composable
private fun DataSourceChip(status: UniverseStatus) {
    // C-78: the empty state has nothing to report. Rendering "NO UNIVERSE" beside a
    // coin the operator is inspecting read as a contradiction, so the chip is hidden.
    if (status.provenance == UniverseProvenance.EMPTY) return
    val tone = when (status.provenance) {
        UniverseProvenance.LIVE -> EmeraldBull
        UniverseProvenance.PARTIAL -> CyanAccent
        UniverseProvenance.SEED, UniverseProvenance.EMPTY -> AmberWarning
    }
    Box(
        modifier = Modifier
            .testTag("data_source_chip")
            .clip(RoundedCornerShape(10.dp))
            .background(tone.copy(alpha = 0.15f))
            .border(1.dp, tone.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = status.label,
            style = MaterialThemeLabel,
            color = tone,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun ModeSelectorPill(
    executionMode: ExecutionMode,
    onModeChange: (ExecutionMode) -> Unit,
    onExpandedChange: (Boolean) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    val tone = Color(executionMode.badgeColorHex)

    fun setExpanded(value: Boolean) {
        expanded = value
        onExpandedChange(value)
    }

    Box {
        Row(
            modifier = Modifier
                .testTag("mode_selector_pill")
                .clip(RoundedCornerShape(9.dp))
                .background(tone.copy(alpha = 0.14f))
                .border(1.dp, tone.copy(alpha = 0.38f), RoundedCornerShape(9.dp))
                .clickable { setExpanded(true) }
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = executionMode.displayName.uppercase(),
                color = tone,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = "Switch execution mode",
                tint = tone,
                modifier = Modifier.size(16.dp)
            )
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { setExpanded(false) }) {
            ExecutionMode.values().forEach { mode ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = mode.displayName,
                            color = Color(mode.badgeColorHex),
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    onClick = {
                        onModeChange(mode)
                        setExpanded(false)
                    }
                )
            }
        }
    }
}

@Composable
private fun KillSwitchButton(
    engaged: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    compactLabel: Boolean = false,
    modifier: Modifier = Modifier
) {
    // C-68: the engaged state is always named, even when the label is shortened.
    val label = when {
        engaged -> "KILL-SWITCH · ENGAGED"
        compactLabel -> "KILL-SWITCH"
        else -> "KILL-SWITCH · ARMED"
    }
    Row(
        modifier = modifier
            .testTag("kill_switch_button")
            .height(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (engaged) CrimsonBear else if (enabled) Color(0xFF2A1519) else SlateTextMuted.copy(alpha = 0.3f))
            .border(1.dp, if (enabled) CrimsonBear else SlateTextMuted.copy(alpha = 0.3f), RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (engaged) Icons.Default.Shield else Icons.Default.Dangerous,
            contentDescription = if (engaged) {
                "Emergency kill switch engaged — tap to review reset"
            } else {
                "Emergency kill switch armed — tap to engage"
            },
            tint = if (engaged) Color.White else if (enabled) CrimsonBear else SlateTextMuted.copy(alpha = 0.5f),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (engaged) Color.White else if (enabled) CrimsonBear else SlateTextMuted.copy(alpha = 0.5f),
            fontSize = 7.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun OrphanWarningButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    compactLabel: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .testTag("orphan_warning_button")
            .height(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (enabled) Color(0xFF2D2512) else SlateTextMuted.copy(alpha = 0.3f))
            .border(1.dp, if (enabled) AmberWarning else SlateTextMuted.copy(alpha = 0.3f), RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = "Orphaned order guard — open the intercept",
            tint = if (enabled) AmberWarning else SlateTextMuted.copy(alpha = 0.5f),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = if (compactLabel) "ORPHAN GUARD" else "ORPHAN ORDER GUARD",
            color = if (enabled) AmberWarning else SlateTextMuted.copy(alpha = 0.5f),
            fontSize = 7.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun HeaderStatusPill(pipelineRunning: Boolean, pipelineSecondsRemaining: Int) {
    val tone = if (pipelineRunning) BrandAmber else BrandBullish
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(tone.copy(alpha = 0.15f))
            .border(1.dp, tone.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // The reference's live-pulse ring: a solid dot inside a soft halo.
            Box(modifier = Modifier.size(13.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .border(2.dp, tone.copy(alpha = 0.2f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(tone)
                )
            }
            Text(
                text = if (pipelineRunning) {
                    "Screening (${pipelineSecondsRemaining}s)"
                } else {
                    "Ready"
                },
                color = tone,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ReadinessBadge(label: String, isReady: Boolean, progress: String? = null) {
    val bg = if (isReady) BrandBullish.copy(alpha = 0.2f) else SurfaceContainerHigh
    val border = if (isReady) BrandBullish.copy(alpha = 0.5f) else OutlineVariant
    val text = if (isReady) BrandBullish else TextTertiary

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Text(
            // C-93: an unearned tier prints the settlements it still needs.
            text = if (!isReady && progress != null) progress else label,
            color = text,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
    }
}
