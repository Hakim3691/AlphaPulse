package dev.daemonlogic.alphapulse.ui

import dev.daemonlogic.alphapulse.engine.UniverseProvenance
import dev.daemonlogic.alphapulse.engine.UniverseProvenancePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Universe telemetry states — the four provenance labels the Proactive Telemetry tab
 * renders for the on-screen universe, plus the MainViewModel wiring that keeps the
 * screened count alive when a screen produces no qualifiers.
 *
 * Spec Ref: C-78, C-37
 */
class UniverseTelemetryStatesBddSpec {

    private fun source(relative: String): String =
        RepoFiles.of("app/src/main/java/dev/daemonlogic/alphapulse/$relative").readText()

    // ---- Pure policy: every provenance state is reachable and labelled ----

    @Test
    fun `given no screened coins when assessed then the universe telemetry state is EMPTY`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 0, provenCount = 0, universeIsLive = false)

        assertEquals(UniverseProvenance.EMPTY, status.provenance)
        assertEquals("NO UNIVERSE", status.label)
        assertFalse(status.admitsTrading)
    }

    @Test
    fun `given screened coins none of which proved when assessed then the state is SEED`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 12, provenCount = 0, universeIsLive = false)

        assertEquals(UniverseProvenance.SEED, status.provenance)
        assertEquals("OFFLINE SEED 0/12", status.label)
        assertFalse(status.admitsTrading)
    }

    @Test
    fun `given some screened coins proved when assessed then the state is PARTIAL`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 12, provenCount = 5, universeIsLive = true)

        assertEquals(UniverseProvenance.PARTIAL, status.provenance)
        assertEquals("PARTIAL LIVE 5/12", status.label)
        assertTrue(status.admitsTrading)
    }

    @Test
    fun `given all screened coins proved when assessed then the state is LIVE`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 12, provenCount = 12, universeIsLive = true)

        assertEquals(UniverseProvenance.LIVE, status.provenance)
        assertEquals("LIVE DATA 12/12", status.label)
        assertTrue(status.admitsTrading)
    }

    @Test
    fun `given a screened count with zero proven but a live flag when assessed then it stays SEED`() {
        // A live flag without proof must never relabel the seed as live.
        val status = UniverseProvenancePolicy.assess(screenedCount = 8, provenCount = 0, universeIsLive = true)

        assertEquals(UniverseProvenance.SEED, status.provenance)
        assertFalse(status.admitsTrading)
    }

    // ---- Telemetry rendering: the tab surfaces the universe status ----

    @Test
    fun `given the telemetry tab source when read then it renders the universe status label`() {
        val tab = source("ui/ProactiveTelemetryTab.kt")

        assertTrue(
            "Telemetry must render state.universeStatus.label",
            tab.contains("state.universeStatus.label")
        )
        assertTrue(
            "Telemetry universe metric must key off admitsTrading for colour",
            tab.contains("state.universeStatus.admitsTrading")
        )
    }

    @Test
    fun `given the telemetry header source when read then it exposes DEGRADED OFFLINE SEED and HEALTHY pills`() {
        val tab = source("ui/ProactiveTelemetryTab.kt")

        assertTrue(tab.contains("\"DEGRADED\""))
        assertTrue(tab.contains("\"OFFLINE SEED\""))
        assertTrue(tab.contains("\"HEALTHY\""))
    }

    // ---- MainViewModel: keep the screened count alive for telemetry ----

    @Test
    fun `given MainViewModel source when read then it tracks lastScreenedCount`() {
        val model = source("ui/MainViewModel.kt")

        assertTrue(model.contains("lastScreenedCount"))
        assertTrue(model.contains("lastScreenedCount = screened.size"))
    }

    @Test
    fun `given MainViewModel source when read then universeStatus assessment uses lastScreenedCount`() {
        val model = source("ui/MainViewModel.kt")

        assertTrue(
            "Apply path must prefer lastScreenedCount over the possibly-empty universe",
            model.contains("screenedCount = if (lastScreenedCount > 0) lastScreenedCount else universe.size")
        )
    }

    @Test
    fun `given MainViewModel source when read then empty-screen state still assesses universeStatus`() {
        val model = source("ui/MainViewModel.kt")

        assertTrue(model.contains("universeStatus = UniverseProvenancePolicy.assess("))
    }
}