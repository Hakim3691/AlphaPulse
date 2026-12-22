package dev.daemonlogic.alphapulse.ui.components

/**
 * The one header AlphaPulse and the ProactiveMS workspace share.
 *
 * Restyled as a compact rounded-rectangle card: dark forest-green surface, a thin green
 * border, minimal padding. Four compact rows — brand/global status, session & timeframe
 * health, primary controls, and a news ticker.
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
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

class VipHeaderState(
    val executionMode: ExecutionMode,
    val riskEnvelope: RiskEnvelope,
    val venueHealth: VenueHealth,
    val isSessionActive: Boolean,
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
    ltfProgress: String? = null,
    mtfProgress: String? = null,
    htfProgress: String? = null,
    evaluationContinuity: String? = null,
    onMenuOpenChange: (Boolean) -> Unit = {},
    vip: VipHeaderState? = null,
    advisories: List<String> = emptyList(),
    newsTicker: String = "",
    /** C-92 passthrough kept for API compatibility. */
    orphanCount: Int = 0
) {
    val hrs = sessionElapsedSeconds / 3600
    val mins = (sessionElapsedSeconds % 3600) / 60
    val secs = sessionElapsedSeconds % 60
    val timerStr = String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)

    val cardShape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 1120.dp)
                .fillMaxWidth()
                .clip(cardShape)
                .background(Color(0xFF0E1F17))
                .border(1.dp, Color(0xFF1F3A2A), cardShape)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("alpha_pulse_header"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1 — Brand & Global Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1B3A28))
                            .border(1.dp, Color(0xFF2E6B4A), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "AlphaPulse Logo",
                            tint = Color(0xFF4EC287),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "AlphaPulse",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)
                ) {
                    vip?.let {
                        DataSourceChip(
                            status = it.universeStatus,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    HeaderStatusPill(
                        pipelineRunning,
                        pipelineSecondsRemaining,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val lastRefreshTapMs = remember { mutableStateOf(0L) }
                    IconButton(
                        onClick = {
                            val now = System.currentTimeMillis()
                            if (now - lastRefreshTapMs.value >= 500L) {
                                lastRefreshTapMs.value = now
                                onRefreshClick()
                            }
                        },
                        modifier = Modifier
                            .testTag("manual_refresh_button")
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1B3A28))
                            .border(1.dp, Color(0xFF2E6B4A), RoundedCornerShape(8.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Manual Refresh",
                            tint = Color(0xFF4EC287),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Row 2 — Session & Timeframe Health
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Session pill (left)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1B3A28))
                        .border(1.dp, Color(0xFF2E6B4A), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = "Session Timer",
                            tint = Color(0xFF4EC287),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "SESSION: $timerStr",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // 3 readiness pills (right), equal weight
                ReadinessPill(
                    progress = ltfProgress,
                    isReady = isLTFReady,
                    tierColor = Color(0xFF4EC287),
                    barColor = Color(0xFF4EC287),
                    modifier = Modifier.weight(1f)
                )
                ReadinessPill(
                    progress = mtfProgress,
                    isReady = isMTFReady,
                    tierColor = Color(0xFFFFB74D),
                    barColor = Color(0xFFFFB74D),
                    modifier = Modifier.weight(1f)
                )
                ReadinessPill(
                    progress = htfProgress,
                    isReady = isHTFReady,
                    tierColor = Color(0xFFFF6B6B),
                    barColor = Color(0xFFFF6B6B),
                    modifier = Modifier.weight(1f)
                )
            }

            evaluationContinuity?.let { continuity ->
                Text(
                    text = continuity,
                    color = Color(0xFFFFB74D),
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("evaluation_continuity")
                )
            }

            // Row 3 — Primary Controls
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val compact = maxWidth < 480.dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeSelectorPill(
                        executionMode = vip?.executionMode ?: ExecutionMode.PAPER,
                        onModeChange = vip?.onModeChange ?: { },
                        onExpandedChange = onMenuOpenChange,
                        modifier = Modifier.weight(1f)
                    )
                    KillSwitchButton(
                        engaged = vip?.riskEnvelope?.isKillSwitchEngaged == true,
                        onClick = vip?.onToggleKillSwitch ?: { },
                        enabled = vip != null,
                        compactLabel = compact,
                        modifier = Modifier.weight(1f)
                    )
                    OrphanWarningButton(
                        orphanCount = orphanCount,
                        onClick = vip?.onOpenOrphanWarning ?: { },
                        enabled = vip != null,
                        compactLabel = compact,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Row 4 — News Ticker
            StatusTicker(vip = vip, advisories = advisories, newsTicker = newsTicker)
        }
    }
}

@Composable
private fun ReadinessPill(
    progress: String?,
    isReady: Boolean,
    tierColor: Color,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val display = progress ?: if (isReady) "Ready" else "0/10"
    // parse ratio for bar fill
    val ratio = rememberRatio(progress, isReady)
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1B3A28))
            .border(1.dp, Color(0xFF2E6B4A), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(tierColor)
                )
                Text(
                    text = display,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            // slim bottom progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF0E1F17))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(barColor)
                )
            }
        }
    }
}

@Composable
private fun rememberRatio(progress: String?, isReady: Boolean): Float {
    if (isReady) return 1f
    if (progress == null) return 0f
    // progress like "LTF 4/10" or "LTF Ready"
    val slash = progress.indexOf('/')
    if (slash < 0) {
        return if (progress.contains("Ready", ignoreCase = true)) 1f else 0f
    }
    val before = progress.substring(0, slash).trim()
    val after = progress.substring(slash + 1).trim()
    val numStr = before.takeLastWhile { it.isDigit() }
    val denStr = after.takeWhile { it.isDigit() }
    val num = numStr.toIntOrNull() ?: 0
    val den = denStr.toIntOrNull() ?: 1
    return if (den <= 0) 0f else (num.toFloat() / den.toFloat()).coerceIn(0f, 1f)
}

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
            .background(Color(0xFF1B3A28))
            .border(1.dp, Color(0xFF2E6B4A), RoundedCornerShape(9.dp))
            .padding(horizontal = 8.dp)
            .then(if (motion) Modifier.tickerEdgeFade() else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // NEWS & INTEL badge
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0E1F17))
                .border(1.dp, Color(0xFF2E6B4A), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Public,
                    contentDescription = "News & Intel",
                    tint = Color(0xFF4EC287),
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = "NEWS & INTEL",
                    color = Color(0xFF4EC287),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            modifier = Modifier.weight(1f).then(track).testTag("advisory_ticker"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (vip != null) {
                if (vip.isSessionActive) TickerText("LIVE SESSION")
            } else {
                TickerText("Paper Mode · no live session — kill switch and orphan guard are on standby")
            }
            if (newsTicker.isNotBlank()) {
                TickerText(newsTicker)
            }
            advisories.forEach { advisory -> TickerText("ADVISORY · $advisory") }
        }
    }
}

@Composable
private fun TickerText(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 9.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        maxLines = 1
    )
}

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

@Composable
private fun DataSourceChip(status: UniverseStatus, modifier: Modifier = Modifier) {
    if (status.provenance == UniverseProvenance.EMPTY) return
    val tone = when (status.provenance) {
        UniverseProvenance.LIVE -> Color(0xFF4EC287)
        UniverseProvenance.PARTIAL -> Color(0xFF00E5FF)
        UniverseProvenance.SEED, UniverseProvenance.EMPTY -> Color(0xFFFFB74D)
    }
    Box(
        modifier = modifier
            .testTag("data_source_chip")
            .clip(RoundedCornerShape(10.dp))
            .background(tone.copy(alpha = 0.15f))
            .border(1.dp, tone.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = status.label,
            color = tone,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ModeSelectorPill(
    executionMode: ExecutionMode,
    onModeChange: (ExecutionMode) -> Unit,
    onExpandedChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val tone = Color(executionMode.badgeColorHex)

    fun setExpanded(value: Boolean) {
        expanded = value
        onExpandedChange(value)
    }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .testTag("mode_selector_pill")
                .clip(RoundedCornerShape(9.dp))
                .background(Color(0xFF1B3A28))
                .border(1.dp, tone.copy(alpha = 0.5f), RoundedCornerShape(9.dp))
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
            .background(if (engaged) Color(0xFF3A1519) else Color(0xFF2A1519))
            .border(1.dp, Color(0xFFFF6B6B), RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.PowerSettingsNew,
            contentDescription = if (engaged) {
                "Emergency kill switch engaged — tap to review reset"
            } else {
                "Emergency kill switch armed — tap to engage"
            },
            tint = if (enabled) Color(0xFFFF6B6B) else Color(0xFF808080),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (enabled) Color(0xFFFF6B6B) else Color(0xFF808080),
            fontSize = 7.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun OrphanWarningButton(
    orphanCount: Int = 0,
    onClick: () -> Unit,
    enabled: Boolean = true,
    compactLabel: Boolean = false,
    modifier: Modifier = Modifier
) {
    val label = if (compactLabel) "ORPHAN GUARD" else if (orphanCount == 0) "ORPHAN GUARD · 0 ORPHANS" else "ORPHAN GUARD · $orphanCount ORPHANS"
    Row(
        modifier = modifier
            .testTag("orphan_warning_button")
            .height(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFF2D2512))
            .border(1.dp, Color(0xFFFFB74D), RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.LinkOff,
            contentDescription = "Orphaned order guard — open the intercept",
            tint = if (enabled) Color(0xFFFFB74D) else Color(0xFF808080),
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (enabled) Color(0xFFFFB74D) else Color(0xFF808080),
            fontSize = 7.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun HeaderStatusPill(
    pipelineRunning: Boolean,
    pipelineSecondsRemaining: Int,
    modifier: Modifier = Modifier
) {
    val tone = if (pipelineRunning) Color(0xFFFFB74D) else Color(0xFF4EC287)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(tone.copy(alpha = 0.15f))
            .border(1.dp, tone.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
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
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}