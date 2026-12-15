package dev.daemonlogic.alphapulse.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * C-93 — an unearned readiness badge states how many settlements it still needs.
 *
 * The header showed only `LTF Ready` and grey MTF/HTF after 45 hours. The tiers were not
 * broken: they had fewer than the ten required settled forecasts, and the badge never said
 * so.
 *
 * Spec Ref: §22 Per-Horizon Readiness, C-93
 */
class ReadinessProgressBddSpec {

    @Test
    fun `given a ready tier when its badge is read then it keeps the earned wording`() {
        assertEquals("MTF Ready", ReadinessProgress.badge("MTF", ready = true, settled = 12))
    }

    @Test
    fun `given an unready tier when its badge is read then it prints its settled count`() {
        assertEquals("MTF 4/10", ReadinessProgress.badge("MTF", ready = false, settled = 4))
    }

    @Test
    fun `given more settlements than required when unready then the count is capped`() {
        assertEquals("HTF 10/10", ReadinessProgress.badge("HTF", ready = false, settled = 15))
    }
}
