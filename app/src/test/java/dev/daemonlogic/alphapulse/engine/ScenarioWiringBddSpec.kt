package dev.daemonlogic.alphapulse.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-82 — every stress scenario is available, conditioned and attributed.
 *
 * The Replay tab rendered a second copy of the scenario list instead of the harness's,
 * and `runSimulationScenario` accepted the scenario while ignoring it, so the cards were
 * interchangeable and did not name the coin they would replay.
 *
 * Spec Ref: §37 Replay Harness, C-69, C-82
 */
class ScenarioWiringBddSpec {

    private val harness = SimulationHarness()

    @Test
    fun `given the harness when the cards are listed then every scenario is available`() {
        assertEquals(8, harness.availableScenarios.size)
        assertEquals(
            harness.availableScenarios.size,
            harness.availableScenarios.map { it.id }.distinct().size
        )
    }

    @Test
    fun `given a scenario and a selected coin when the card is titled then it names the coin`() {
        val scenario = harness.availableScenarios.first()

        assertTrue(SimulationHarness().cardTitle(scenario, "SOLUSDT").contains("SOLUSDT"))
        assertTrue(
            SimulationHarness().cardTitle(scenario, null).contains("no coin selected")
        )
    }

    @Test
    fun `given two different scenarios when their replay seeds are derived then they differ`() {
        val ids = harness.availableScenarios.map { it.id }
        val seeds = ids.map { harness.seedFor(it) }

        assertEquals(seeds.size, seeds.distinct().size)
        assertNotEquals(harness.seedFor(ids.first()), harness.seedFor(ids.last()))
    }

    @Test
    fun `given the same scenario when its seed is derived twice then it is deterministic`() {
        val id = "SCENARIO_BREAKOUT_TRAP"

        assertEquals(harness.seedFor(id), harness.seedFor(id))
    }
}
