package dev.daemonlogic.alphapulse.ui

/**
 * The one auto-hide state machine behind both pieces of fixed chrome.
 *
 * v1.0.48 shipped `navBarVisible` that nothing ever flipped, and v1.0.49 replaced it with
 * a scroll-direction rule that only ever hid the bottom bar. The reference design hides
 * **both** the header and the footer after four seconds of no interaction and reveals them
 * again when a pointer or a finger reaches the top or bottom 48dp of the screen. Pinning
 * (an open mode menu, focus inside the chrome) keeps them on screen.
 *
 * The state is plain Compose state so a host can create one, hand it to both pieces of
 * chrome, and drive it from a test without any timing games.
 *
 * Spec Ref: §39 User Interface, C-57
 */

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest

/** Off in compose specs so a perpetual ticker animation cannot keep the test clock busy. */
val LocalChromeMotionEnabled = staticCompositionLocalOf { true }

/** The host's chrome state, so a screen mounted inside it can read the same visibility. */
val LocalChromeVisibility = staticCompositionLocalOf<ChromeVisibilityState?> { null }

object ChromeVisibilityDefaults {
    /** Five seconds of no interaction, as in the reference chrome. */
    const val IDLE_MILLIS = 5_000L

    /** After 2 minutes of no interaction, first touch anywhere shows the chrome. */
    const val INACTIVE_MILLIS = 120_000L

    /** Touching this close to the top or bottom edge brings the chrome back. */
    val PROXIMITY = 48.dp
}

@Stable
class ChromeVisibilityState {

    /** Whether the header and footer are drawn. Starts visible on every launch. */
    var visible by mutableStateOf(true)
        private set

    /** While pinned the chrome never hides — an open menu or focused control needs it. */
    var pinned by mutableStateOf(false)
        private set

    /**
     * Bumped by every interaction so the idle window restarts. A `StateFlow` rather than
     * `snapshotFlow`: the idle rule must also run in a plain unit test, where nothing
     * sends snapshot apply notifications and `snapshotFlow` would never re-emit.
     */
    internal val interaction = MutableStateFlow(0)

    /** Timestamp of the last user interaction, in milliseconds since epoch. */
    internal val lastInteraction = mutableStateOf(System.currentTimeMillis())

    /** 2 minutes of user inactivity after which the first touch reveals the chrome. */
    internal val inactiveMillis = 120_000L

    /** Bring the chrome back and restart the idle window. */
    fun reveal() {
        visible = true
        interaction.value++
        lastInteraction.value = System.currentTimeMillis()
    }

    /** Restart the idle window without forcing the chrome back on screen. */
    fun noteInteraction() {
        interaction.value++
        lastInteraction.value = System.currentTimeMillis()
    }

    /** Pin the chrome (menu open, focus inside) or release it. */
    fun pin(value: Boolean) {
        pinned = value
        if (value) visible = true else interaction.value++
    }

    /** Test/edge-triggered hide; the idle timer uses the same transition. */
    fun hideInstantly() {
        visible = false
    }

    /**
     * Hides the chrome after [idleMillis] without interaction, restarts the window on
     * every interaction, and never hides while pinned.
     * After 2 minutes of inactivity, the first touch anywhere shows the chrome.
     */
    suspend fun monitorIdle(idleMillis: Long) {
        interaction.collectLatest {
            if (pinned) {
                visible = true
                awaitCancellation()
            }
            delay(idleMillis)
            // A pin that arrived during the window keeps the chrome on screen without
            // restarting the clock; releasing it bumps `interaction`.]
            if (!pinned) visible = false
        }
    }

    /**
     * Returns true if the last interaction was more than [inactiveMillis] ago.
     */
    private fun hasBeenInactive(): Boolean =
        System.currentTimeMillis() - lastInteraction.value > inactiveMillis

    /**
     * Resets the idle window when the user interacts after a period of inactivity.
     * If the user has been inactive for more than 2 minutes, the first touch shows
     * the chrome; otherwise it just restarts the idle window.
     */
    fun onUserTouch() {
        if (hasBeenInactive()) {
            visible = true
        }
        interaction.value++
        lastInteraction.value = System.currentTimeMillis()
    }

    /**
     * Checks whether the idle window should be considered expired based on pure
     * idle time, independent of the 2-minute inactivity reveal.
     */
    fun isIdleExpired(): Boolean {
        val elapsed = System.currentTimeMillis() - lastInteraction.value
        return elapsed > inactiveMillis
    }
}

@Composable
fun rememberChromeVisibility(
    idleMillis: Long = ChromeVisibilityDefaults.IDLE_MILLIS
): ChromeVisibilityState {
    val state = remember { ChromeVisibilityState() }
    LaunchedEffect(state, idleMillis) { state.monitorIdle(idleMillis) }
    return state
}

/** True when [y] sits within [proximity] of the top or bottom edge of a [height] surface. */
fun isWithinEdgeProximity(y: Float, height: Float, proximity: Float): Boolean =
    y <= proximity || y >= height - proximity

/**
 * Reveals the chrome when a press or pointer move reaches either edge, and always
 * updates the interaction timer so the 2-minute inactivity logic works.
 * Installed on the host's root so the strip is not a sibling that would steal touches from the content.
 */
fun Modifier.chromeEdgeProximityReveal(
    state: ChromeVisibilityState,
    proximity: Dp = ChromeVisibilityDefaults.PROXIMITY
): Modifier = pointerInput(state, proximity) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Press && event.type != PointerEventType.Move) continue
            val y = event.changes.firstOrNull()?.position?.y ?: continue
            state.onUserTouch()
            if (isWithinEdgeProximity(y, size.height.toFloat(), proximity.toPx())) {
                state.reveal()
            }
        }
    }
}
