package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.daemonlogic.alphapulse.data.model.BoardRole
import dev.daemonlogic.alphapulse.data.model.Campaign
import dev.daemonlogic.alphapulse.data.model.CampaignFamily
import dev.daemonlogic.alphapulse.data.model.CampaignState
import dev.daemonlogic.alphapulse.data.model.LadderSlice
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import dev.daemonlogic.alphapulse.data.model.OrderType
import dev.daemonlogic.alphapulse.data.model.StopLogic
import dev.daemonlogic.alphapulse.data.model.TakeProfitTarget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * C-98 — a campaign card's header cannot paint over itself at phone width.
 *
 * The header is one `SpaceBetween` row holding an unbounded family title beside two
 * intrinsic badges (`PRIMARY`, `STAGED`). A long family name therefore measured at its
 * own width and pushed the badges past the card's edge, which is what an operator saw as
 * a card with its title or its status missing. This spec measures the rendered bounds
 * rather than the source: the title must never intersect a badge, and no header element
 * may leave the card.
 *
 * Spec Ref: §39 UI, §40 Primary Dashboard, C-85, C-98
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CampaignCardHeaderBddSpec {

    @get:Rule
    val compose = createComposeRule()

    private fun board(
        id: String = "SOLUSDT_RECLAIM_FADE_SHORT",
        family: CampaignFamily = CampaignFamily.RECLAIM_FADE_SHORT,
        state: CampaignState = CampaignState.STAGED
    ) = Campaign(
        id = id,
        asset = "SOLUSDT",
        family = family,
        regime = MarketRegime.TRANSITION,
        role = BoardRole.SECONDARY,
        priorityScore = 71.4,
        sizeBudgetUsd = 0.36,
        sizeMultiplier = 1.0,
        entryLadder = listOf(
            LadderSlice(1, 100.0, 0.002, 0.15, OrderType.PASSIVE_LIMIT),
            LadderSlice(2, 99.0, 0.002, 0.11, OrderType.PASSIVE_LIMIT)
        ),
        stopLogic = StopLogic(hardStopPrice = 97.0),
        targets = listOf(TakeProfitTarget("Target", 104.0, 100)),
        invalidationScore = 10,
        topReasons = emptyList(),
        status = state
    )

    private fun render(campaign: Campaign) {
        compose.setContent {
            CampaignCard(
                campaign = campaign,
                isSelected = false,
                onSelect = {},
                onOpenOverride = {},
                onSoftCancel = {},
                onHardFlatten = {}
            )
        }
    }

    private fun overlap(a: DpRect, b: DpRect): Boolean =
        a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    private fun DpRect.describe(): String = "($left, $top) -> ($right, $bottom)"

    /** Sub-pixel layout rounding is not a layout defect. */
    private val tolerance = 0.5.dp

    private fun assertHeaderIsSeparated(campaign: Campaign) {
        val title = compose.onNodeWithTag("campaign_title_${campaign.id}", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val role = compose.onNodeWithTag("campaign_role_${campaign.id}", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val status = compose.onNodeWithTag("campaign_status_${campaign.id}", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val card = compose.onNodeWithTag("campaign_card_${campaign.family.name}", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertFalse(
            "The family title ${title.describe()} overlaps the role badge ${role.describe()}",
            overlap(title, role)
        )
        assertFalse(
            "The family title ${title.describe()} overlaps the status badge ${status.describe()}",
            overlap(title, status)
        )
        listOf("role" to role, "status" to status, "title" to title).forEach { (name, bounds) ->
            assertTrue(
                "The $name ${bounds.describe()} leaves the card ${card.describe()}",
                bounds.left >= card.left - tolerance &&
                    bounds.right <= card.right + tolerance &&
                    bounds.top >= card.top - tolerance &&
                    bounds.bottom <= card.bottom + tolerance
            )
        }
    }

    @Test
    fun `given the longest family name at 360dp when the card renders then the title cannot reach a badge`() {
        val campaign = board()

        render(campaign)

        assertHeaderIsSeparated(campaign)
    }

    @Test
    @Config(sdk = [33], qualifiers = "w320dp-h640dp-xhdpi")
    fun `given a 320dp phone when the card renders then every header element stays inside the card`() {
        val campaign = board()

        render(campaign)

        assertHeaderIsSeparated(campaign)
    }

    @Test
    fun `given a suppressed board with a long family name when the card renders then the badges still read`() {
        val campaign = board(
            id = "SOLUSDT_RECLAIM_FADE_SHORT",
            family = CampaignFamily.RECLAIM_FADE_SHORT,
            state = CampaignState.SUPPRESSED
        )

        render(campaign)

        assertHeaderIsSeparated(campaign)
    }
}
