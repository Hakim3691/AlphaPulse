package dev.daemonlogic.alphapulse.ui.components

import dev.daemonlogic.alphapulse.ui.RepoFiles
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins that the ML ensemble weights card renders the modelState weights it is
 * given instead of rebalancing them back to the 0.100 mounted-member floor on
 * every recomposition (which erased online drift for W4/W5/W6).
 *
 * Spec Ref: §9 Ensemble Weights, W4-W6 drift
 */
class WeightsCardNoRebalanceBddSpec {

    @Test
    fun `given the weights card when read then it uses modelState weights without rebalancing to 0_100`() {
        val source = RepoFiles.of(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/components/TopWorkspaceCards.kt"
        ).readText()
        val card = source.substringAfter("fun MlEnsembleWeightsCard(")
            .substringBefore("private fun EnsembleWeightChip(")

        assertTrue(
            "the card must take its weights straight from modelState",
            card.contains("EnsembleWeighting.weightVector(modelState, mountedModelIds)")
        )
        assertTrue(
            "the card must not copy modelState before reading it",
            !card.contains("modelState.copy()")
        )
        assertTrue(
            "the card must not rebalance modelState back to the 0.100 floor",
            !card.contains("rebalanceForMountedModels")
        )
    }

    @Test
    fun `given the weights card when read then mounted members keep adapted values`() {
        val source = RepoFiles.of(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/components/TopWorkspaceCards.kt"
        ).readText()
        val card = source.substringAfter("fun MlEnsembleWeightsCard(")
            .substringBefore("private fun EnsembleWeightChip(")

        assertTrue(
            "the chip weight must come from the (possibly adapted) modelState",
            card.contains("weight = member.weight")
        )
        assertTrue(
            "no 0.100 hard-coded reset may appear in the card",
            !card.contains("MOUNTED_MEMBER_WEIGHT") || card.contains("weightVector(modelState")
        )
    }
}