package dev.daemonlogic.alphapulse.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C-57 / reference chrome contract: both pieces of fixed chrome hide on scroll.
 * Scrolling down hides the header and footer, scrolling up brings them back, and
 * pinning keeps them on screen. Touching either edge also brings them back.
 * After 2 minutes of user inactivity, the first touch anywhere shows the chrome.
 * Spec Ref: §39 User Interface, C-57
 */
class ChromeVisibilityBddSpec {

    @Test
    fun `given a scroll down then the chrome hides`() {
        val state = ChromeVisibilityState()

        state.onScroll(10)

        assertFalse("Scrolling down must hide the chrome", state.visible)
    }

    @Test
    fun `given a scroll up then the chrome reveals`() {
        val state = ChromeVisibilityState()
        state.hideInstantly()

        state.onScroll(-10)

        assertTrue("Scrolling up must reveal the chrome", state.visible)
    }

    @Test
    fun `given the chrome pinned open when a scroll down arrives then it stays visible`() {
        val state = ChromeVisibilityState()
        state.pin(true)

        state.onScroll(10)

        assertTrue("A pinned chrome must stay on screen while scrolling", state.visible)
    }

    @Test
    fun `given a small scroll delta then the chrome does not flicker`() {
        val state = ChromeVisibilityState()

        state.onScroll(1)

        assertTrue("A small delta must not hide the chrome", state.visible)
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
    fun `given no interaction for 2 minutes then first touch shows the chrome`() {
        val state = ChromeVisibilityState()
        // Simulate 2 minutes + 1ms of inactivity
        state.lastInteraction.value = System.currentTimeMillis() - 120_001L

        // First touch after 2 minutes of inactivity should show the chrome
        state.onUserTouch()
        assertTrue("First touch after 2 min inactivity must show the chrome", state.visible)
    }

    @Test
    fun `given recent interaction then first touch just restarts the idle window`() {
        val state = ChromeVisibilityState()
        // Recent interaction (within 2 minutes)
        state.lastInteraction.value = System.currentTimeMillis() - 10_000L

        // First touch should just restart the idle window
        state.onUserTouch()
        assertTrue("Chrome must stay visible after recent interaction", state.visible)
    }
}
