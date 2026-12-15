package dev.daemonlogic.alphapulse.ui.components

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-91 — every ensemble weight chip can be read without guessing its model.
 *
 * At 66dp the labels truncated to `Momentum-L…`, `Transformer-…`, `Chronos-3…` and
 * `TimesFM-3.0…`. The chips now wrap and publish the full model name to accessibility
 * services.
 *
 * Spec Ref: §9 Ensemble Weights, C-91
 */
class EnsembleLabelBddSpec {

    @Test
    fun `given the weights card when read then each chip wraps its label and names it for accessibility`() {
        val source = repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/components/TopWorkspaceCards.kt"
        ).readText()
        val chip = source.substringAfter("private fun EnsembleWeightChip(")
            .substringBefore("fun formatPrice")

        assertTrue(
            "the chip must wrap instead of ellipsising the model name",
            chip.contains("maxLines = 2")
        )
        assertTrue(
            "the full model name must reach accessibility services",
            chip.contains("contentDescription = \"\$weightSymbol \$modelLabel\"")
        )
    }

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
}
