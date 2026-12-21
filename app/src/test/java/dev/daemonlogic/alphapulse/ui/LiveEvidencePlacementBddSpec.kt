package dev.daemonlogic.alphapulse.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Live evidence must be shown in exactly one tab: the dashboard. */
class LiveEvidencePlacementBddSpec {

    private fun source(relative: String): String {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/java/dev/daemonlogic/alphapulse/$relative")
            if (candidate.exists()) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("Missing source: $relative")
    }

    @Test
    fun `given the telemetry tab when rendered then it does not duplicate the dashboard LIVE EVIDENCE section`() {
        val telemetry = source("ui/ProactiveTelemetryTab.kt")
        assertTrue(
            "Telemetry tab must not render its own LIVE EVIDENCE section",
            !telemetry.contains("SectionTitle(\"LIVE EVIDENCE\")") &&
                !telemetry.contains("EvidenceItemRow(")
        )
    }

    @Test
    fun `given the dashboard when rendered then it keeps the LIVE EVIDENCE section`() {
        val dashboard = source("ui/screens/DashboardScreen.kt")
        assertTrue(
            "Dashboard must still render LIVE EVIDENCE",
            dashboard.contains("EvidenceItemRow(evidence = liveEvidence)")
        )
    }
}