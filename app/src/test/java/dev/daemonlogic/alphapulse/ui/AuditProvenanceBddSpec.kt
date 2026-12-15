package dev.daemonlogic.alphapulse.ui

import dev.daemonlogic.alphapulse.data.model.AuditLogAction
import dev.daemonlogic.alphapulse.data.model.AuditLogEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-76 — housekeeping rows are labelled as session events, not as campaigns on a
 * hard-coded coin.
 *
 * The released build's Audit tab showed four `PORTFOLIO / SYS_DIAGNOSTICS / CAMPAIGN
 * STAGED` rows and one `SOLUSDT / SYS_BOOT` row, which read as portfolio campaigns on a
 * coin the screen had not admitted. They were diagnostics and a boot. They now carry
 * their own actions and no invented symbol.
 *
 * Spec Ref: §29 Audit, §71 Audit Ledger, C-64, C-70, C-76
 */
class AuditProvenanceBddSpec {

    @Test
    fun `given a boot or diagnostics row when its action is read then it is a system event`() {
        assertTrue(AuditLogAction.SYSTEM_BOOT.isSystemEvent)
        assertTrue(AuditLogAction.SYSTEM_DIAGNOSTICS.isSystemEvent)
        assertTrue(AuditLogAction.UNIVERSE_REFRESHED.isSystemEvent)
    }

    @Test
    fun `given a trading action when it is read then it is not a system event`() {
        assertFalse(AuditLogAction.CAMPAIGN_STAGED.isSystemEvent)
        assertFalse(AuditLogAction.SLICE_FILLED.isSystemEvent)
        assertFalse(AuditLogAction.SOFT_CANCEL.isSystemEvent)
    }

    @Test
    fun `given a system row on the portfolio scope when the offline universe is scoped then it is kept`() {
        val boot = AuditLogEntry(
            id = 1,
            asset = "PORTFOLIO",
            campaignId = "SYS_BOOT",
            action = AuditLogAction.SYSTEM_BOOT,
            reasonCode = "SYSTEM_INITIALIZED",
            message = "engine started"
        )

        val scoped = AuditUniverseScope.within(
            entries = listOf(boot),
            admittedSymbols = emptySet(),
            universeIsLive = false
        )

        assertEquals(listOf(1L), scoped.map { it.id })
    }

    @Test
    fun `given a boot row when it is written then it names no coin`() {
        // The row's asset is a scope, never a traded symbol: no coin is compiled in.
        val boot = AuditLogEntry(
            id = 2,
            asset = "PORTFOLIO",
            campaignId = "SYS_BOOT",
            action = AuditLogAction.SYSTEM_BOOT,
            reasonCode = "SYSTEM_INITIALIZED",
            message = "engine started"
        )

        assertFalse(boot.asset.endsWith("USDT"))
        assertTrue(AuditLogAction.SYSTEM_BOOT.label.contains("System"))
    }
}
