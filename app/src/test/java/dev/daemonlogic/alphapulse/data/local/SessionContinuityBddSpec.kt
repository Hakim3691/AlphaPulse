package dev.daemonlogic.alphapulse.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C-71 — the session clock survives the app's own lifecycle.
 *
 * The header showed `SESSION: 00:02:04`, then `00:07:49`, then `00:06:53` for one sitting:
 * every recreated `AlphaPulseViewModel` started its own clock from `System.currentTimeMillis()`,
 * so the session went backwards. The start instant is now persisted, a clock that reports a
 * start in the future (device time moved back) resumes at "now" instead of a negative
 * elapsed time, and the `SYS_BOOT` ledger row is written once per session rather than once
 * per view-model construction.
 *
 * Spec Ref: §2, §29, C-71
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SessionContinuityBddSpec {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `given a session started two hours ago when a new view model resumes then the same start and elapsed time are restored`() {
        val now = 1_800_000_000_000L
        val started = now - 2 * 60 * 60 * 1000L
        val store = SessionStartStore.from(context)
        store.begin(started)

        // A fresh instance stands in for a recreated view model.
        val resumed = SessionStartStore.from(context).startOrBegin(now)

        assertEquals(started, resumed)
        assertEquals(2 * 60 * 60L, SessionClock.elapsedSeconds(resumed, now))
    }

    @Test
    fun `given no stored session when the clock is asked then it begins now`() {
        val now = 1_800_000_000_000L
        assertEquals(now, SessionStartStore.from(context).startOrBegin(now))
        assertEquals(now, SessionStartStore.from(context).startOrBegin(now))
    }

    @Test
    fun `given a start in the future when the clock is asked then it resumes at now instead of counting backwards`() {
        val now = 1_800_000_000_000L
        val future = now + 60_000L

        assertEquals(now, SessionClock.startFor(future, now))
        assertEquals(0L, SessionClock.elapsedSeconds(now, now))
    }

    @Test
    fun `given a corrupt start value when the clock is asked then it begins now`() {
        val now = 1_800_000_000_000L
        context.getSharedPreferences(SessionStartStore.PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(SessionStartStore.KEY_START_MS, -5L)
            .apply()

        assertEquals(now, SessionStartStore.from(context).startOrBegin(now))
    }

    @Test
    fun `given one session when the boot row is claimed twice then only the first claim writes it`() {
        val now = 1_800_000_000_000L
        val first = SessionStartStore.from(context)

        assertTrue(first.claimBoot(now))
        assertFalse(SessionStartStore.from(context).claimBoot(now + 1_000L))

        // A genuinely new session (the stored start was cleared) logs its boot again.
        first.clear()
        assertTrue(SessionStartStore.from(context).claimBoot(now + 5_000L))
    }

    @Test
    fun `given the shipped view models when read then both use the persisted session start`() {
        val alphaPulse = dev.daemonlogic.alphapulse.ui.RepoFiles
            .of("app/src/main/java/dev/daemonlogic/alphapulse/ui/viewmodel/AlphaPulseViewModel.kt")
            .readText()
        val engine = dev.daemonlogic.alphapulse.ui.RepoFiles
            .of("app/src/main/java/dev/daemonlogic/alphapulse/ui/MainViewModel.kt")
            .readText()

        assertTrue(
            "AlphaPulseViewModel must resume the persisted session start, not a construction-time timestamp",
            alphaPulse.contains("SessionStartStore")
        )
        assertTrue(
            "The engine must consult the same session store before writing SYS_BOOT",
            engine.contains("SessionStartStore")
        )
        assertTrue(
            "SYS_BOOT must be claimed once per session, not once per view model",
            engine.contains("claimBoot(")
        )
    }
}
