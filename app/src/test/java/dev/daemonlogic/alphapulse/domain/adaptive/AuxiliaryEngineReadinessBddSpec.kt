package dev.daemonlogic.alphapulse.domain.adaptive

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** BDD spec: Ready pills on auxiliary engines must not mask an unpopulated input pipeline or bypassed execution mode. */
class AuxiliaryEngineReadinessBddSpec {

    @Test
    fun `given a ready News Catalyst checkpoint when no headlines arrive then it does not report Ready`() {
        val assessment = NewsCatalystEngine.evaluate(emptyList(), modelReady = true)

        assertTrue(assessment.modelReady)
        assertFalse(
            "an empty headline pipeline must not be masked as Ready",
            assessment.status == NewsCatalystEngine.STATUS_READY
        )
        assertEquals(NewsCatalystEngine.STATUS_NO_HEADLINES, assessment.status)
        assertEquals(0.0, assessment.sentiment, 1e-12)
        assertFalse(assessment.macroRiskVeto)
    }

    @Test
    fun `given statusOf when no headlines are supplied then it does not report Ready`() {
        assertEquals(
            NewsCatalystEngine.STATUS_NO_HEADLINES,
            NewsCatalystEngine.statusOf(modelReady = true, hasHeadlines = false)
        )
        assertEquals(
            NewsCatalystEngine.STATUS_NO_HEADLINES,
            NewsCatalystEngine.statusOf(modelReady = true, headlines = emptyList())
        )
        assertEquals(
            NewsCatalystEngine.STATUS_NOT_DOWNLOADED,
            NewsCatalystEngine.statusOf(modelReady = false, hasHeadlines = true)
        )
    }

    @Test
    fun `given a fresh Market Regime Engine when no fit has run then it stays non-ready`() {
        val engine = MarketRegimeEngine()

        assertFalse(engine.isReady)
        assertEquals("Not Fitted", engine.statusLabel)

        engine.fit(emptyList())
        assertFalse("an empty fit must not flip readiness", engine.isReady)
        assertEquals("Not Fitted", engine.statusLabel)
    }

    @Test
    fun `given TopWorkspaceCards source when read then the liquidity pill is not a hardcoded Ready stub`() {
        val source = repoFile("app/src/main/java/dev/daemonlogic/alphapulse/ui/components/TopWorkspaceCards.kt").readText()
        val pillBlock = source.substringAfter("engine_pill_liquidity_execution")

        assertFalse(
            "the liquidity pill must not hardcode Ready",
            pillBlock.contains("status = \"Ready\"")
        )
        assertTrue(
            "the liquidity pill must follow the routed execution mode",
            source.contains("val liquidityStatus = decision?.executionMode")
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