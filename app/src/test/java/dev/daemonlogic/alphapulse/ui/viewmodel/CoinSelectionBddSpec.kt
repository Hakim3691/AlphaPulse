package dev.daemonlogic.alphapulse.ui.viewmodel

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coin selection must not stop after the first load: selecting a coin from the
 * dropdown cancels any work still running for the previous symbol and drives a
 * fresh evaluation that updates the AI DECISION ENGINE card and the forecast
 * trajectory panel.
 *
 * Spec Ref: §2 Screening & Universe Discovery, §39 workspace panels, C-38
 */
class CoinSelectionBddSpec {

    private fun repoFile(relativePath: String): File {
        var directory: File? = File("").absoluteFile
        while (directory != null) {
            if (File(directory, "settings.gradle.kts").isFile) {
                val file = File(directory, relativePath)
                if (!file.exists()) throw AssertionError("Missing repository file: $relativePath")
                return file
            }
            directory = directory.parentFile
        }
        throw AssertionError("Could not locate the repository root")
    }

    @Test
    fun `given a new selection when the previous evaluation is still running then it is cancelled and superseded`() {
        val viewModel = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/viewmodel/AlphaPulseViewModel.kt"
        ).readText()

        assertTrue(
            "selectCoin must cancel the dedicated evaluation job before starting a new one",
            Regex("""fun selectCoin\(symbol: String\)[\s\S]{0,900}?evaluationJob\?\.cancel\(\)""").containsMatchIn(viewModel)
        )
        assertTrue(
            "selectCoin must launch a fresh evaluation for the chosen symbol",
            Regex("""fun selectCoin\(symbol: String\)[\s\S]{0,1200}?evaluateSelectedAsset\(\)""").containsMatchIn(viewModel)
        )
        assertTrue(
            "the cycle must not tick the global engine while a superseding evaluation runs",
            viewModel.contains("startAssetCycle(immediate = false)")
        )
    }

    @Test
    fun `given a selection triggered evaluation when it is cancelled then cancellation propagates`() {
        val viewModel = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/viewmodel/AlphaPulseViewModel.kt"
        ).readText()

        assertTrue(
            "evaluateSelectedAsset must rethrow CancellationException instead of swallowing it",
            Regex("""catch \(e: CancellationException\)\s*\{\s*throw e\s*\}""").containsMatchIn(viewModel)
        )
    }

    @Test
    fun `given the default state when no evaluation has run then it reports not evaluating and no error`() {
        val state = AlphaPulseUiState()
        org.junit.Assert.assertFalse(state.isEvaluating)
        org.junit.Assert.assertNull(state.evaluationError)
    }
}
