package dev.daemonlogic.alphapulse.ui

import dev.daemonlogic.alphapulse.data.model.AuditLogAction
import dev.daemonlogic.alphapulse.data.model.AuditLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-70 — the ledger shows the universe the desk is actually trading.
 *
 * Rows for a coin outside the filtered screen (the seed's SOLUSDT) made the audit tab look
 * like the engine had traded a coin it had never admitted. Housekeeping rows describe the
 * app, not a coin, so they are always kept; a coin row survives only when that coin is
 * admitted. When no universe is admitted yet (offline seed) only housekeeping rows show.
 *
 * Spec Ref: §29, §71, C-64, C-70
 */
class AuditUniverseScopeBddSpec {

    private fun row(
        id: Long,
        asset: String,
        campaign: String,
        reason: String = "PAPER_FILL",
        action: AuditLogAction = AuditLogAction.SLICE_FILLED
    ) = AuditLogEntry(
        id = id,
        timestamp = 1_800_000_000_000L + id * 1_000,
        asset = asset,
        campaignId = campaign,
        action = action,
        reasonCode = reason,
        message = "Row $id"
    )

    private val rows = listOf(
        row(6, "NEARUSDT", "BOARD_NEAR"),
        row(5, "SUIUSDT", "BOARD_SUI"),
        row(4, "PORTFOLIO", "SYS_DIAGNOSTICS", "PREFLIGHT_PASSED", AuditLogAction.CAMPAIGN_STAGED),
        row(3, "SOLUSDT", "SYS_BOOT", "SYSTEM_INITIALIZED", AuditLogAction.CAMPAIGN_STAGED),
        row(2, "ALL", "MODE_SWITCH", "MODE_RESTORED", AuditLogAction.CAMPAIGN_STAGED),
        row(1, "RENDERUSDT", "BOARD_RENDER")
    )

    @Test
    fun `given an admitted universe when the ledger is scoped then coin rows outside it are hidden`() {
        val scoped = AuditUniverseScope.within(
            rows,
            admittedSymbols = setOf("SUIUSDT", "RENDERUSDT"),
            universeIsLive = true
        )

        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), scoped.map { it.id })
    }

    @Test
    fun `given an admitted universe when the ledger is scoped then housekeeping rows survive`() {
        val scoped = AuditUniverseScope.within(
            rows,
            admittedSymbols = setOf("SUIUSDT"),
            universeIsLive = true
        )

        assertEquals(listOf(5L, 4L, 3L, 2L), scoped.map { it.id })
    }

    @Test
    fun `given the offline seed with no admitted coin when scoped then no coin row is shown but housekeeping stays`() {
        val scoped = AuditUniverseScope.within(
            rows,
            admittedSymbols = emptySet(),
            universeIsLive = false
        )

        assertEquals(listOf(4L, 3L, 2L), scoped.map { it.id })
        assertTrue(
            "An unfiltered ledger must never show a seed coin's fill",
            scoped.none { it.reasonCode == "PAPER_FILL" }
        )
    }

    @Test
    fun `given an unscoped ledger request when the universe is not live then nothing is claimed to be admitted`() {
        assertTrue(
            AuditUniverseScope.within(rows, admittedSymbols = setOf("SUIUSDT"), universeIsLive = false)
                .none { it.asset == "SUIUSDT" }
        )
    }

    @Test
    fun `given the audit tab when read then it renders only the scoped rows`() {
        val source = RepoFiles.of(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/ProactiveAuditTab.kt"
        ).readText()

        assertTrue(
            "The audit tab must scope its rows to the admitted universe before grouping them",
            source.contains("AuditUniverseScope.within(")
        )
    }
}
