package dev.daemonlogic.alphapulse.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1.4 — mobile single-line guards for prices, badges and telemetry rows.
 *
 * Given the rendered sources, when a price or telemetry value is shown on a narrow
 * phone, then the text stays on one line with ellipsis and flexible rows take weight.
 */
class MobileResponsivenessBddSpec {

    private fun source(relative: String): String =
        RepoFiles.of("app/src/main/java/dev/daemonlogic/alphapulse/$relative").readText()

    @Test
    fun `given the dashboard price and evidence values when rendered then they are single line with ellipsis`() {
        val dashboard = source("ui/screens/DashboardScreen.kt")
        val evidence = source("ui/components/EvidenceComponents.kt")
        val cards = source("ui/components/TopWorkspaceCards.kt")

        assertTrue("Dashboard price must not wrap", dashboard.contains("softWrap = false"))
        assertTrue("Evidence values must not wrap", evidence.contains("softWrap = false"))
        assertTrue("Spot price must not wrap", cards.contains("softWrap = false"))
        assertTrue("Spot price must stay one line", cards.contains("maxLines = 1"))
    }

    @Test
    fun `given telemetry rows when rendered on a phone then label and value stay one line and labels take weight`() {
        val telemetry = source("ui/ProactiveTelemetryTab.kt")

        assertTrue("Telemetry values must stay one line", telemetry.contains("softWrap = false"))
        assertTrue("Telemetry labels must take the remaining width", telemetry.contains("modifier = Modifier.weight(1f)"))
        assertFalse("The largest trailing blank spacer must be gone", telemetry.contains("Spacer(modifier = Modifier.height(16.dp))"))
    }
}
