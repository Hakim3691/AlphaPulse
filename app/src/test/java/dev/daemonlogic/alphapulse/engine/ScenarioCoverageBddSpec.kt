package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.MarketRegime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-84 / C-97 — the Replay tab says what its scenario list covers.
 *
 * Eight cards cover every [MarketRegime] twice: a continuation reading and an exhaustion
 * reading for each regime. The board states that coverage by regime, so the list can be
 * read neither as truncated nor as padded.
 *
 * Spec Ref: §37 Historical Replay, C-82, C-84, C-97
 */
class ScenarioCoverageBddSpec {

    private val harness = SimulationHarness()

    @Test
    fun `given the harness when its coverage is read then every market regime is covered`() {
        val coverage = harness.regimeCoverage

        assertEquals(MarketRegime.entries.toSet(), coverage.keys)
        assertTrue(
            "every regime needs at least two scenarios: ${coverage.mapValues { it.value.size }}",
            coverage.values.all { it.size >= 2 }
        )
        assertEquals(
            harness.availableScenarios.size,
            coverage.values.flatten().map { it.id }.distinct().size
        )
    }

    @Test
    fun `given the harness when its coverage label is read then it counts scenarios and regimes`() {
        val label = harness.coverageLabel()

        assertTrue("the label must count the scenarios: $label", label.contains("8"))
        assertTrue(label.contains("regime"))
        assertTrue("the label must show the whole matrix is covered: $label", label.contains("4/4"))
    }
}
