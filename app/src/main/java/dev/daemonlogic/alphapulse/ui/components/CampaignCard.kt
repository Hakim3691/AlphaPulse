package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import dev.daemonlogic.alphapulse.data.model.BoardRole
import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.CampaignState
import dev.daemonlogic.alphapulse.engine.CampaignBudget
import dev.daemonlogic.alphapulse.ui.CampaignLiveView
import dev.daemonlogic.alphapulse.ui.LiveOrderStatus
import dev.daemonlogic.alphapulse.ui.LiveOrderView
import dev.daemonlogic.alphapulse.ui.theme.AmberWarning
import dev.daemonlogic.alphapulse.ui.theme.BrandSurface
import dev.daemonlogic.alphapulse.ui.theme.CardBackground
import dev.daemonlogic.alphapulse.ui.theme.CardBorder
import dev.daemonlogic.alphapulse.ui.theme.CrimsonBear
import dev.daemonlogic.alphapulse.ui.theme.CyanAccent
import dev.daemonlogic.alphapulse.ui.theme.EmeraldBull
import dev.daemonlogic.alphapulse.ui.theme.SlateTextMuted
import dev.daemonlogic.alphapulse.ui.theme.SlateTextPrimary
import dev.daemonlogic.alphapulse.ui.theme.SlateTextSecondary
import dev.daemonlogic.alphapulse.ui.theme.VioletAccent

@Composable
fun CampaignCard(
    campaign: Campaign,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onOpenOverride: () -> Unit,
    onSoftCancel: () -> Unit,
    onHardFlatten: () -> Unit,
    liveView: CampaignLiveView? = null,
    onCancelLiveOrder: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val roleColor = when (campaign.role) {
        BoardRole.PRIMARY -> CyanAccent
        BoardRole.SECONDARY -> VioletAccent
        BoardRole.DEFENSIVE -> AmberWarning
        BoardRole.DISABLED -> SlateTextMuted
    }

    val statusColor = when (campaign.status) {
        CampaignState.STAGED -> CyanAccent
        CampaignState.ACTIVE -> EmeraldBull
        CampaignState.PARTIALLY_FILLED -> AmberWarning
        CampaignState.REDUCED -> AmberWarning
        CampaignState.CANCELLED -> CrimsonBear
        CampaignState.COMPLETED -> EmeraldBull
        CampaignState.SUPPRESSED -> SlateTextMuted
        CampaignState.PLANNED -> AmberWarning
    }

    val dirColor = if (campaign.isLong) EmeraldBull else CrimsonBear

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CardBackground)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) CyanAccent else CardBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { onSelect() }
            .padding(12.dp)
            .testTag("campaign_card_${campaign.family.name}")
    ) {
        // Top row: Family name, Direction, and Board Role badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                // C-98: the title may only take the space the badges leave, so a long
                // family name cannot push them out of the card at phone width.
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dirColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = campaign.family.displayName,
                    modifier = Modifier.testTag("campaign_title_${campaign.id}"),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = SlateTextPrimary
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Board Role Badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(roleColor.copy(alpha = 0.15f))
                        .border(1.dp, roleColor.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("campaign_role_${campaign.id}")
                ) {
                    Text(
                        text = campaign.role.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = roleColor,
                            fontSize = 9.sp
                        )
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Status Badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(statusColor.copy(alpha = 0.15f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("campaign_status_${campaign.id}")
                ) {
                    Text(
                        text = campaign.status.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            fontSize = 9.sp
                        )
                    )
                }
            }
        }

        // §22 / C-54: the reason the staging gate held this board. It sits directly under
        // the header because a held board is a state the trader must read before the
        // numbers, and it names the missing input instead of pointing at a log.
        val gateNote = campaign.gateNote
        if (gateNote != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(AmberWarning.copy(alpha = 0.10f))
                    .border(1.dp, AmberWarning.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("gate_note_${campaign.id}")
            ) {
                Text(
                    text = "STAGING GATE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = AmberWarning,
                        fontSize = 9.sp,
                        letterSpacing = 0.5.sp
                    )
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = gateNote,
                    modifier = Modifier.testTag("gate_note_text_${campaign.id}"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = SlateTextPrimary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Structural description
        Text(
            text = campaign.family.structuralDescription,
            style = MaterialTheme.typography.labelSmall.copy(
                color = SlateTextMuted,
                fontSize = 10.sp
            )
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Priority, Size budget & Invalidation score
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "SIZE BUDGET",
                    style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 9.sp)
                )
                Text(
                    // C-95: a $1 wallet printed `$0` here; below $10 the budget now
                    // prints to the cent.
                    text = CampaignBudget.label(campaign.sizeBudgetUsd),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = SlateTextPrimary
                    )
                )
            }

            Column {
                Text(
                    text = "PRIORITY RANK",
                    style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 9.sp)
                )
                Text(
                    text = "${campaign.priorityScore.toInt()} pts",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = CyanAccent
                    )
                )
            }

            Column {
                Text(
                    text = "HARD STOP",
                    style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 9.sp)
                )
                Text(
                    text = "$${campaign.stopLogic.hardStopPrice}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = CrimsonBear
                    )
                )
            }

            Column {
                Text(
                    text = "INVALIDATION",
                    style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 9.sp)
                )
                Text(
                    text = "${campaign.invalidationScore}/100",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (campaign.isSoftInvalidated) CrimsonBear else EmeraldBull
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Entry Ladder summary slices
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BrandSurface, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            campaign.entryLadder.forEach { slice ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (slice.isFilled) EmeraldBull
                                else if (slice.isResting) AmberWarning
                                else SlateTextMuted
                            )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "S${slice.sliceIndex}: $${slice.price}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (slice.isFilled) EmeraldBull else SlateTextSecondary
                        )
                    )
                }
            }
        }

        if (!isSelected && liveView != null && liveView.cancellable.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${liveView.cancellable.size} live order(s) resting at venue — tap to inspect or cancel",
                style = MaterialTheme.typography.labelSmall.copy(color = AmberWarning, fontSize = 9.sp)
            )
        }

        if (isSelected && campaign.status != CampaignState.SUPPRESSED && campaign.role != BoardRole.DISABLED) {
            Spacer(modifier = Modifier.height(10.dp))
            if (liveView != null) {
                LiveOrdersBlock(view = liveView, onCancelLiveOrder = onCancelLiveOrder)
                Spacer(modifier = Modifier.height(10.dp))
            }
            // Action buttons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = onOpenOverride,
                    modifier = Modifier.height(32.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanAccent)
                ) {
                    Text("Override", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onSoftCancel,
                    modifier = Modifier.height(32.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AmberWarning)
                ) {
                    Text("Soft Cancel", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onHardFlatten,
                    modifier = Modifier.height(32.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonBear)
                ) {
                    Text("Flatten", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Per-slice live order rows: the entry and take-profit client id, its venue status,
 * the rejection reason when there is one, and a cancel action for anything the
 * venue is still holding. §22 / §27 / §33.
 */
@Composable
private fun LiveOrdersBlock(
    view: CampaignLiveView,
    onCancelLiveOrder: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(BrandSurface, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("live_orders_${view.campaignId}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "LIVE ORDERS — ${view.status.label.uppercase()}",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                color = CyanAccent,
                fontSize = 9.sp
            )
        )
        view.slices.forEach { slice ->
            LiveOrderRow(order = slice.entry, onCancelLiveOrder = onCancelLiveOrder)
            LiveOrderRow(order = slice.takeProfit, onCancelLiveOrder = onCancelLiveOrder)
        }
    }
}

@Composable
private fun LiveOrderRow(order: LiveOrderView, onCancelLiveOrder: (String) -> Unit) {
    val color = liveStatusColor(order.status)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_order_${order.clientOrderId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = order.leg.label,
            style = MaterialTheme.typography.labelSmall.copy(color = SlateTextMuted, fontSize = 9.sp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = order.clientOrderId,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = SlateTextPrimary
            )
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = order.status.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                color = color
            )
        )
        if (order.reason != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "· ${order.reason}",
                style = MaterialTheme.typography.labelSmall.copy(color = AmberWarning, fontSize = 9.sp)
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (order.isCancellable) {
            OutlinedButton(
                onClick = { onCancelLiveOrder(order.clientOrderId) },
                modifier = Modifier
                    .height(24.dp)
                    .testTag("cancel_${order.clientOrderId}"),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonBear)
            ) {
                Text("Cancel", fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun liveStatusColor(status: LiveOrderStatus): Color = when (status) {
    LiveOrderStatus.NOT_STAGED -> SlateTextMuted
    LiveOrderStatus.STAGED, LiveOrderStatus.RESTING, LiveOrderStatus.DEFERRED -> AmberWarning
    LiveOrderStatus.FILLED, LiveOrderStatus.CLOSED_AT_TARGET -> EmeraldBull
    LiveOrderStatus.CANCELLED, LiveOrderStatus.VANISHED -> SlateTextSecondary
    LiveOrderStatus.CANCEL_FAILED, LiveOrderStatus.REJECTED -> CrimsonBear
}
