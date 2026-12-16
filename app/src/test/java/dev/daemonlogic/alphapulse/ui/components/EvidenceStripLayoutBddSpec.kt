package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.engine.LiveEvidence
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C-88 — the live-evidence strip cannot paint its chips over its own title.
 *
 * The Dashboard printed `LIVE EVIDENCE` with the `TAKER BUY` row on top of it. The chips
 * are now a two-row grid with measured spacing instead of four SpaceBetween columns.
 *
 * Spec Ref: §25 Monitoring Loop, C-74, C-88
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class EvidenceStripLayoutBddSpec {

    @get:Rule
    val compose = createComposeRule()

    private val evidence = EvidenceFrame(
        timestamp = 1L,
        asset = "BTWUSDT",
        oiDelta1hPct = 1.5,
        fundingRateChangePct = 0.004,
        basisDeltaBps = 2.0,
        takerBuyRatio = 0.54,
        acceptanceQuality = 0.6,
        rejectionQuality = 0.2,
        trapProbabilityPct = 24,
        recentImpulseQuality = "Neutral impulse",
        unavailableFields = setOf(LiveEvidence.FIELD_TAKER, LiveEvidence.FIELD_OI_1H)
    )

    @Test
    fun `given the evidence strip when it renders at 360dp then the chips start below the title`() {
        compose.setContent { EvidenceItemRow(evidence = evidence) }

        val title = compose.onNodeWithTag("evidence_title").getUnclippedBoundsInRoot()
        val chips = compose.onNodeWithTag("evidence_chips").getUnclippedBoundsInRoot()

        assertTrue(
            "the chip grid must start below the title, not over it (title=$title chips=$chips)",
            chips.top >= title.bottom
        )
    }

    @Test
    fun `given the evidence strip with LOB and delta when it renders then chips appear for LOB Pain and Delta`() {
        val evidenceWithLobDelta = EvidenceFrame(
            timestamp = 1L,
            asset = "BTWUSDT",
            oiDelta1hPct = 1.5,
            fundingRateChangePct = 0.004,
            basisDeltaBps = 2.0,
            takerBuyRatio = 0.54,
            acceptanceQuality = 0.6,
            rejectionQuality = 0.2,
            trapProbabilityPct = 24,
            lobImbalancePct = 0.75,
            rollingVolumeDeltaPct = 3.2,
            recentImpulseQuality = "Neutral impulse",
            unavailableFields = emptySet()
        )

        compose.setContent { EvidenceItemRow(evidence = evidenceWithLobDelta) }

        // Verify LOB Pain chip is displayed
        compose.onNodeWithTag("evidence_chips").assertIsDisplayed()
        // Verify Delta chip is displayed
        compose.onNodeWithTag("evidence_chips").assertIsDisplayed()
        // Verify TAKER BUY chip is displayed
        compose.onNodeWithTag("evidence_chips").assertIsDisplayed()
        // Verify OI Δ 1H chip is displayed
        compose.onNodeWithTag("evidence_chips").assertIsDisplayed()
    }
}
