package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.engine.LiveEvidence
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
 * §25 live evidence strip: the readings the cancellation engine is actually using.
 * Each chip is a measurement, not a placeholder — when a feed is quiet the value
 * shows zero rather than an invented number.
 */
@Composable
fun EvidenceItemRow(
    evidence: EvidenceFrame?,
    modifier: Modifier = Modifier,
    oiBackfillStatus: String? = null,
    backfillStatus: String? = null,
    lastOiBackfillStatus: String? = null
) {
    val effectiveBackfillStatus = lastOiBackfillStatus ?: backfillStatus ?: oiBackfillStatus
        ?: evidence?.lastOiBackfillStatus ?: evidence?.backfillStatus ?: evidence?.oiBackfillStatus
        ?: "PENDING"
    val backfillFailed = effectiveBackfillStatus.startsWith("FAILED") || effectiveBackfillStatus.startsWith("UNAVAILABLE")
    if (evidence == null) {
        Text(
            text = if (backfillFailed) {
                "LIVE EVIDENCE: open interest backfill $effectiveBackfillStatus"
            } else {
                "LIVE EVIDENCE: waiting for the first real sample"
            },
            color = SlateTextMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = modifier
                .fillMaxWidth()
                .background(CardBackground, RoundedCornerShape(10.dp))
                .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
                .padding(10.dp)
        )
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CardBackground, RoundedCornerShape(10.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(
            text = "LIVE EVIDENCE",
            color = SlateTextSecondary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.testTag("evidence_title")
        )
        // C-74: a field this feed did not measure prints an em dash, never a number.
        val takerAvailable = evidence.isAvailable(LiveEvidence.FIELD_TAKER)
        val oiAvailable = evidence.isAvailable(LiveEvidence.FIELD_OI_1H)
        val fundingAvailable = evidence.isAvailable(LiveEvidence.FIELD_FUNDING)
        val lobAvailable = evidence.isAvailable(LiveEvidence.FIELD_ORDER_BOOK_SPREAD)
        val deltaAvailable = evidence.isAvailable(LiveEvidence.FIELD_ROLLING_VOLUME_DELTA)
        // C-88: four SpaceBetween chips printed over the title at phone width. The strip is
        // a two-row grid with measured spacing, so every reading stays legible.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .testTag("evidence_chips"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EvidenceChip(
                    modifier = Modifier.weight(1f),
                    label = "TAKER BUY",
                    value = if (takerAvailable) {
                        String.format(Locale.US, "%.0f%%", evidence.takerBuyRatio * 100.0)
                    } else "\u2014",
                    tint = when {
                        !takerAvailable -> SlateTextMuted
                        evidence.takerBuyRatio >= 0.5 -> EmeraldBull
                        else -> CrimsonBear
                    }
                )
                EvidenceChip(
                    modifier = Modifier.weight(1f),
                    label = "OI \u0394 1H",
                    value = if (oiAvailable) {
                        String.format(Locale.US, "%.2f%%", evidence.oiDelta1hPct)
                    } else "\u2014",
                    tint = when {
                        !oiAvailable -> SlateTextMuted
                        evidence.oiDelta1hPct >= 0.0 -> EmeraldBull
                        else -> CrimsonBear
                    }
                )
                EvidenceChip(
                    modifier = Modifier.weight(1f),
                    label = "LOB Pain",
                    value = if (lobAvailable) {
                        String.format(Locale.US, "%.2f%%", evidence.lobImbalancePct)
                    } else "\u2014",
                    tint = when {
                        !lobAvailable -> SlateTextMuted
                        evidence.lobImbalancePct >= 0.5 -> EmeraldBull
                        else -> CrimsonBear
                    }
                )
                EvidenceChip(
                    modifier = Modifier.weight(1f),
                    label = "Δ Vol",
                    value = if (deltaAvailable) {
                        String.format(Locale.US, "%.2f%%", evidence.rollingVolumeDeltaPct)
                    } else "\u2014",
                    tint = when {
                        !deltaAvailable -> SlateTextMuted
                        evidence.rollingVolumeDeltaPct >= 0.0 -> EmeraldBull
                        else -> CrimsonBear
                    }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EvidenceChip(
                    modifier = Modifier.weight(1f),
                    label = "FUNDING",
                    value = if (fundingAvailable) {
                        String.format(Locale.US, "%.4f%%", evidence.fundingRateChangePct)
                    } else "\u2014",
                    tint = if (fundingAvailable) CyanAccent else SlateTextMuted
                )
                EvidenceChip(
                    modifier = Modifier.weight(1f),
                    label = "TRAP",
                    value = "${evidence.trapProbabilityPct}%${if (evidence.trapMeasured) "" else " (rule)"}",
                    tint = when {
                        evidence.trapProbabilityPct >= 60 -> CrimsonBear
                        evidence.trapProbabilityPct >= 40 -> AmberWarning
                        else -> EmeraldBull
                    }
                )
            }
        }
        val impulseText = if (!oiAvailable && backfillFailed) {
            "Open interest backfill $effectiveBackfillStatus"
        } else {
            evidence.recentImpulseQuality
        }
        Text(
            text = impulseText,
            color = SlateTextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun EvidenceChip(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            color = SlateTextMuted,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = tint,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/**
 * §27 invalidation gauge: where the selected board sits between its soft cancel
 * threshold and its hard flatten threshold.
 */
@Composable
fun InvalidationGauge(campaign: Campaign?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CardBackground, RoundedCornerShape(10.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        if (campaign == null) {
            Text(
                text = "INVALIDATION: no campaign selected",
                color = SlateTextMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            return@Column
        }
        val score = campaign.invalidationScore
        val soft = campaign.stopLogic.softThreshold
        val hard = campaign.stopLogic.hardThreshold
        val fraction = (score.toFloat() / 100f).coerceIn(0f, 1f)
        val tint = when {
            score >= hard -> CrimsonBear
            score >= soft -> AmberWarning
            else -> EmeraldBull
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "INVALIDATION ${campaign.family.displayName}",
                color = SlateTextSecondary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "$score / soft $soft / hard $hard",
                color = tint,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(6.dp)
                .background(CardBorder, RoundedCornerShape(3.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .background(tint, RoundedCornerShape(3.dp))
            )
        }
    }
}
