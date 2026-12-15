package dev.daemonlogic.alphapulse.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-78 — the header says where the universe came from, and why.
 *
 * The released build showed `OFFLINE SEED` beside `Ready` and three active strategies
 * because the chip reused the trading-admission gate. The gate is unchanged (C-70); this
 * label answers the different question of how many screened coins proved themselves.
 *
 * Spec Ref: §4 Honesty, §22 Readiness, C-57, C-70, C-78
 */
class UniverseProvenanceBddSpec {

    @Test
    fun `given an empty screen when assessed then there is no universe to label`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 0, provenCount = 0, universeIsLive = false)

        assertEquals(UniverseProvenance.EMPTY, status.provenance)
        assertFalse(status.admitsTrading)
    }

    @Test
    fun `given a screen where nothing proved itself when assessed then the seed is labelled with its count`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 12, provenCount = 0, universeIsLive = false)

        assertEquals(UniverseProvenance.SEED, status.provenance)
        assertEquals("OFFLINE SEED 0/12", status.label)
        assertFalse(status.admitsTrading)
        assertTrue(status.reason.contains("0 of 12"))
    }

    @Test
    fun `given a screen where some coins proved themselves when assessed then it is partial live`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 12, provenCount = 3, universeIsLive = true)

        assertEquals(UniverseProvenance.PARTIAL, status.provenance)
        assertEquals("PARTIAL LIVE 3/12", status.label)
        assertTrue(status.admitsTrading)
    }

    @Test
    fun `given a fully proven screen when assessed then it is live`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 12, provenCount = 12, universeIsLive = true)

        assertEquals(UniverseProvenance.LIVE, status.provenance)
        assertEquals("LIVE DATA 12/12", status.label)
    }

    @Test
    fun `given more proven coins than screened when assessed then the count is clamped`() {
        val status = UniverseProvenancePolicy.assess(screenedCount = 4, provenCount = 9, universeIsLive = true)

        assertEquals(4, status.provenance.let { status.provenCount })
        assertEquals(4, status.screenedCount)
    }
}
