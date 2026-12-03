package com.aistudio.alphapulse.engine

import com.aistudio.alphapulse.data.model.MarketRegime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-84 — the Replay tab says what its scenario list covers.
 *
 * Four cards read as an incomplete harness. They are the complete regime matrix: one
 * scenario per [MarketRegime]. The board now states that coverage instead of leaving the
 * operator to wonder what is missing.
 *
 * Spec Ref: §37 Historical Replay, C-82, C-84
 */
class ScenarioCoverageBddSpec {

    private val harness = SimulationHarness()

    @Test
    fun `given the harness when its coverage is read then every market regime is covered exactly once`() {
        val coverage = harness.regimeCoverage

        assertEquals(MarketRegime.entries.toSet(), coverage.keys)
        assertEquals(
            harness.availableScenarios.size,
            coverage.values.map { it.id }.distinct().size
        )
    }

    @Test
    fun `given the harness when its coverage label is read then it states the count and the matrix`() {
        val label = harness.coverageLabel()

        assertTrue(label.contains("4"))
        assertTrue(label.contains("regime"))
        assertTrue("the label must show the matrix is complete: $label", label.contains("4/4"))
    }
}
