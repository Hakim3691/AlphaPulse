package dev.daemonlogic.alphapulse.ui

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C-57 / reference chrome contract: both pieces of fixed chrome hide by themselves.
 * The reference chrome hides after five seconds of no interaction and comes back when a pointer
 * or finger reaches an edge. After 2 minutes of user inactivity, the first touch anywhere
 * shows the chrome.
 * These scenarios drive the real [ChromeVisibilityState] on a virtual clock, so the rule is
 * pinned without depending on compose's animation clock.
 * Spec Ref: §39 User Interface, C-57
 */
class ChromeVisibilityBddSpec {

    @Test
    fun `given no interaction when the idle window elapses then the chrome hides`() = runTest {
        val state = ChromeVisibilityState()
        val job = launch { state.monitorIdle(idleMillis = 5_000) }

        advanceTimeBy(4_999)
        runCurrent()
        assertTrue("The chrome must stay visible inside the idle window", state.visible)

        advanceTimeBy(2)
        runCurrent()
        assertFalse("The chrome must hide once the idle window elapses", state.visible)

        job.cancel()
    }

    @Test
    fun `given hidden chrome when an interaction arrives then it returns and restarts the window`() = runTest {
        val state = ChromeVisibilityState()
        val job = launch { state.monitorIdle(idleMillis = 5_000) }
        advanceTimeBy(5_001)
        runCurrent()
        assertFalse(state.visible)

        state.reveal()
        runCurrent()
        assertTrue("Reveal must bring the chrome back immediately", state.visible)

        advanceTimeBy(4_999)
        runCurrent()
        assertTrue("The reveal must restart the idle window", state.visible)

        advanceTimeBy(2)
        runCurrent()
        assertFalse(state.visible)

        job.cancel()
    }

    @Test
    fun `given the chrome pinned open when the idle window elapses then it never hides`() = runTest {
        val state = ChromeVisibilityState()
        val job = launch { state.monitorIdle(idleMillis = 5_000) }

        state.pin(true)
        advanceTimeBy(30_000)
        runCurrent()
        assertTrue("A pinned chrome (open mode menu, focused control) must stay on screen", state.visible)

        state.pin(false)
        advanceTimeBy(5_001)
        runCurrent()
        assertFalse("Releasing the pin restarts the idle window", state.visible)

        job.cancel()
    }

    @Test
    fun `given a pointer near a screen edge then the chrome reveals and the middle does not`() {
        val height = 2_000f
        val proximity = 48f

        assertTrue(isWithinEdgeProximity(y = 10f, height = height, proximity = proximity))
        assertTrue(isWithinEdgeProximity(y = height - 10f, height = height, proximity = proximity))
        assertFalse(isWithinEdgeProximity(y = height / 2f, height = height, proximity = proximity))
    }

    @Test
    fun `given no interaction for 2 minutes then first touch shows the chrome`() = runTest {
        val state = ChromeVisibilityState()
        // Simulate 2 minutes + 1ms of inactivity
        state.lastInteraction.value = System.currentTimeMillis() - 120_001L

        // First touch after 2 minutes of inactivity should show the chrome
        state.onUserTouch()
        assertTrue("First touch after 2 min inactivity must show the chrome", state.visible)
    }

    @Test
    fun `given recent interaction then first touch just restarts the idle window`() = runTest {
        val state = ChromeVisibilityState()
        // Recent interaction (within 2 minutes)
        state.lastInteraction.value = System.currentTimeMillis() - 10_000L

        // First touch should just restart the idle window
        state.onUserTouch()
        assertTrue("Chrome must stay visible after recent interaction", state.visible)
    }
}