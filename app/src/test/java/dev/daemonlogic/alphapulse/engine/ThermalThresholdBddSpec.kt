package dev.daemonlogic.alphapulse.engine

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.createComposeRule
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.ui.MainUiState
import dev.daemonlogic.alphapulse.ui.theme.MyApplicationTheme
import dev.daemonlogic.alphapulse.ui.ProactiveTelemetryTab
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SEVERE-only thermal threshold and POWER SAVE label.
 *
 * The thermal guard must trip only at SEVERE or worse; LIGHT/MODERATE are warm,
 * not throttled. The telemetry tab must distinguish a thermally throttled device
 * ("THROTTLED") from a low-power device ("POWER SAVE").
 *
 * Spec Ref: §2 Pre-Flight Diagnostics
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThermalThresholdBddSpec {

    private fun source(relative: String): String =
        dev.daemonlogic.alphapulse.ui.RepoFiles.of("app/src/main/java/dev/daemonlogic/alphapulse/$relative").readText()

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `given HardwareDiagnosticsProvider source when read then thermal threshold is SEVERE not MODERATE`() {
        val src = source("engine/HardwareDiagnosticsProvider.kt")

        assertTrue(
            "Threshold must be SEVERE",
            src.contains("THERMAL_THROTTLE_THRESHOLD = PowerManager.THERMAL_STATUS_SEVERE")
        )
        assertTrue(
            "MODERATE must no longer be the threshold",
            !src.contains("THERMAL_THROTTLE_THRESHOLD = PowerManager.THERMAL_STATUS_MODERATE")
        )
    }

    @Test
    fun `given HardwareDiagnosticsProvider source when read then LIGHT and MODERATE are reported as warm`() {
        val src = source("engine/HardwareDiagnosticsProvider.kt")

        assertTrue(src.contains("LIGHT/MODERATE are reported as warm, not throttled"))
    }

    @Test
    fun `given HardwareDiagnosticsProvider source when read then isDeviceThermallyThrottled compares against the threshold`() {
        val src = source("engine/HardwareDiagnosticsProvider.kt")

        assertTrue(src.contains("powerManager.currentThermalStatus >= THERMAL_THROTTLE_THRESHOLD"))
    }

    @Test
    fun `given the telemetry tab source when read then THROTTLED and POWER SAVE labels exist`() {
        val src = source("ui/ProactiveTelemetryTab.kt")

        assertTrue(src.contains("health.isThermallyThrottled -> \"THROTTLED\""))
        assertTrue(src.contains("health.isLowPowerMode -> \"POWER SAVE\""))
        assertTrue(src.contains("else -> \"NOMINAL\""))
    }

    @Test
    fun `given a low-power non-throttled device when the telemetry tab renders then it shows POWER SAVE`() {
        compose.setContent {
            MyApplicationTheme {
                ProactiveTelemetryTab(
                    state = MainUiState(
                        venueHealth = VenueHealth(isLowPowerMode = true, isThermallyThrottled = false)
                    )
                )
            }
        }
        compose.onNodeWithText("POWER SAVE").assertExists()
    }

    @Test
    fun `given a thermally throttled device when the telemetry tab renders then it shows THROTTLED`() {
        compose.setContent {
            MyApplicationTheme {
                ProactiveTelemetryTab(
                    state = MainUiState(
                        venueHealth = VenueHealth(isLowPowerMode = false, isThermallyThrottled = true)
                    )
                )
            }
        }
        compose.onNodeWithText("THROTTLED").assertExists()
    }

    @Test
    fun `given a healthy device when the telemetry tab renders then it shows NOMINAL`() {
        compose.setContent {
            MyApplicationTheme {
                ProactiveTelemetryTab(
                    state = MainUiState(
                        venueHealth = VenueHealth(isLowPowerMode = false, isThermallyThrottled = false)
                    )
                )
            }
        }
        compose.onNodeWithText("NOMINAL").assertExists()
    }
}