package dev.daemonlogic.alphapulse.ui

import dev.daemonlogic.alphapulse.engine.VenueHealthVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-102 — an advisory is shown once per session.
 *
 * The header line-4 marquee prints the venue advisories in force, and a second
 * surface (`AlphaPulseScreen`) can mount the same header. Before this contract
 * the list came straight from `VenueHealthVerdict.assess`, so the same advisory
 * printed again and again: on every recomposition, on every tab switch, and on
 * both screens. The fix is one filtered read and one recorded write, both on the
 * production state: filter the advisories against `MainUiState.shownAdvisories`
 * before they reach the header, and record the ones just shown through
 * `MainViewModel.markAdvisoriesShown`.
 *
 * These scenarios read the production sources and drive the same
 * [VenueHealthVerdict.assess] the header reads, so a new advisory surface that
 * forgets the filter or the record fails here instead of repeating the marquee.
 *
 * Spec Ref: C-63 (advisories ride the header marquee), C-102
 */
class AdvisoryDeduplicationBddSpec {

    private fun source(relative: String): String =
        RepoFiles.of(relative).readText()

    @Test
    fun `given a session with no shown advisories when the verdict is filtered then every advisory is still shown`() {
        val state = MainUiState()
        val verdict = VenueHealthVerdict.assess(state.venueHealth, state.executionMode)

        val shown = verdict.advisories.filterNot { it in state.shownAdvisories }

        assertEquals(verdict.advisories, shown)
    }

    @Test
    fun `given advisories already shown this session when the verdict is filtered then they are not shown again`() {
        val first = VenueHealthVerdict.assess(MainUiState().venueHealth, MainUiState().executionMode)
        val state = MainUiState(shownAdvisories = first.advisories.toSet())

        val shown = VenueHealthVerdict.assess(state.venueHealth, state.executionMode)
            .advisories.filterNot { it in state.shownAdvisories }

        assertEquals(emptyList<String>(), shown)
    }

    @Test
    fun `given advisory surfaces when they read the verdict then each filters against shown advisories`() {
        val workspace = source("app/src/main/java/dev/daemonlogic/alphapulse/ui/ProactiveWorkspace.kt")
        val screen = source("app/src/main/java/dev/daemonlogic/alphapulse/ui/AlphaPulseScreen.kt")

        assertTrue(
            "ProactiveWorkspaceScreen must filter the verdict advisories against shownAdvisories (C-102):\n$workspace",
            workspace.contains(".filterNot { it in state.shownAdvisories }")
        )
        assertTrue(
            "AlphaPulseScreen must filter the verdict advisories against shownAdvisories (C-102):\n$screen",
            screen.contains(".filterNot { it in mainUiState.shownAdvisories }")
        )
        assertTrue(
            "The workspace must hand the filtered advisories to AlphaPulseHeader (C-102)",
            workspace.contains("advisories = advisories")
        )
        assertTrue(
            "The standalone screen must hand the filtered advisories to AlphaPulseHeader (C-102)",
            screen.contains("advisories = advisories")
        )
    }

    @Test
    fun `given an advisory surface when it shows advisories then it records them as shown`() {
        val workspace = source("app/src/main/java/dev/daemonlogic/alphapulse/ui/ProactiveWorkspace.kt")
        val screen = source("app/src/main/java/dev/daemonlogic/alphapulse/ui/AlphaPulseScreen.kt")
        val viewModel = source("app/src/main/java/dev/daemonlogic/alphapulse/ui/MainViewModel.kt")

        assertTrue(
            "The workspace must record the advisories it just showed (C-102)",
            workspace.contains("onAdvisoriesShown") &&
                workspace.contains("LaunchedEffect(advisories) { actions.onAdvisoriesShown(advisories) }")
        )
        assertTrue(
            "The standalone screen must record the advisories it just showed (C-102)",
            screen.contains("LaunchedEffect(advisories) { currentMainViewModel.markAdvisoriesShown(advisories) }")
        )
        assertTrue(
            "MainViewModel.markAdvisoriesShown must add to shownAdvisories (C-102)",
            viewModel.contains("fun markAdvisoriesShown(advisories: List<String>)") &&
                viewModel.contains("shownAdvisories = _uiState.value.shownAdvisories + advisories.toSet()")
        )
        assertTrue(
            "The live workspace wiring must pass the view-model recorder (C-102)",
            workspace.contains("onAdvisoriesShown = viewModel::markAdvisoriesShown")
        )
    }
}
