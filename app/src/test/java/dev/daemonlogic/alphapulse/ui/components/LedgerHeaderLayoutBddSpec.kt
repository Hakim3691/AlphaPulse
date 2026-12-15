package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C-94 — the ledger summary and its actions cannot share one line at phone width.
 *
 * On the released build `Hit: 61.5% (8/19)` was painted underneath `SHOW PENDING / LEDGER /
 * TRASH`. The summary now owns its own row and the actions sit below it.
 *
 * Spec Ref: §21 Prediction Audit Ledger, Directive §2, C-94
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class LedgerHeaderLayoutBddSpec {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `given the ledger header at 360dp when it renders then the summary ends above the actions`() {
        compose.setContent {
            LedgerHeader(
                title = "TRADE DECISIONS",
                pendingCount = 0,
                settledCount = 19,
                summary = "Hit: 61.5% (8/13)",
                summaryColor = Color.White,
                showSettled = true,
                onToggleSettled = {},
                onExportClick = {},
                onClearClick = {}
            )
        }

        val summary = compose.onNodeWithTag("ledger_summary").getUnclippedBoundsInRoot()
        val actions = compose.onNodeWithTag("ledger_actions").getUnclippedBoundsInRoot()

        assertTrue(
            "summary must not run under the actions (summary=$summary actions=$actions)",
            summary.bottom <= actions.top
        )
    }
}
