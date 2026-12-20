package dev.daemonlogic.alphapulse.build

import dev.daemonlogic.alphapulse.data.model.ModelArtifacts
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Structural guard for `FINALIZED_CONTRACTS.md` and its paired CI/contributor gates.
 * Behaviour itself lives in the guard specs named by each contract row.
 *
 * Spec Ref: §52 Testing Requirements, §63 Definition of Done
 */
class FinalizedContractGuardBddSpec {

    private data class Contract(
        val id: String,
        val guards: String,
        val line: String
    )

    private val doc: String by lazy { repoFile("FINALIZED_CONTRACTS.md").readText() }
    private val contracts: List<Contract> by lazy { parseContracts() }

    @Test
    fun `given the finalized contracts doc when read then every contract is present and names a guard scenario`() {
        val expected = (1..105).map { "C-%02d".format(it) }.toSet()
        assertEquals(
            "A contract row was deleted or renumbered. Removing a finalized decision requires " +
                "a deliberate commit updating its guard scenario and this registry.",
            expected,
            contracts.map { it.id }.toSet()
        )

        val specs = testSources()
        for (contract in contracts) {
            val guards = guardFiles(contract.guards)
            assertTrue(
                "${contract.id} must name at least one guard in its row: ${contract.line}",
                guards.isNotEmpty()
            )
            for (guard in guards) {
                if (guard.endsWith(".py")) {
                    repoFile(guard)
                    continue
                }
                val name = guard.substringAfterLast('/')
                val matches = specs[name].orEmpty()
                if (matches.isEmpty()) {
                    throw AssertionError(
                        "${contract.id} names '$guard', which does not exist under app/src/test/java."
                    )
                }
                val file = matches.singleOrNull()
                    ?: throw AssertionError(
                        "${contract.id}: ambiguous spec filename '$name': " +
                            matches.joinToString { it.path }
                    )
                val text = file.readText()
                assertTrue("${contract.id}: $guard has no @Test", text.contains("@Test"))
                if (guard.endsWith("BddSpec.kt")) {
                    assertTrue(
                        "${contract.id}: $guard must state a given/when/then scenario",
                        text.contains("when ") && text.contains("then ")
                    )
                }
            }
        }

        assertTrue(
            "scripts/check_integrity.py must keep checking FINALIZED_CONTRACTS.md",
            repoFile("scripts/check_integrity.py").readText().contains("FINALIZED_CONTRACTS.md")
        )
    }

    @Test
    fun `given the integrity script when the registry has production filenames outside the guard column then only guard specs are checked`() {
        val script = repoFile("scripts/check_integrity.py").absolutePath
        val sample = """
            | ID | Finalized behaviour | Guard spec(s) | Also enforced by |
            | C-77 | test | `engine/BackgroundEvaluationBddSpec.kt` | `KronosProvider.kt`, `ProactiveTelemetryTab.kt` |
            | C-103 | test | `data/model/MissingGuard.kt` | `ProactiveTelemetryTab.kt` |
        """.trimIndent()
        val python = """
            import importlib.util, sys
            spec = importlib.util.spec_from_file_location("integrity", sys.argv[1])
            module = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(module)
            print(",".join(module.guard_spec_references(sys.argv[2])))
        """.trimIndent()
        val process = ProcessBuilder("python3", "-c", python, script, sample)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
        val exit = process.waitFor()

        assertEquals("python helper failed: $output", 0, exit)
        assertEquals(
            "only the Guard spec(s) column may be treated as guard specs",
            "data/model/MissingGuard.kt,engine/BackgroundEvaluationBddSpec.kt",
            output
        )
    }

    @Test
    fun `given the doc when read then the recorded checkpoint pin is the one the code verifies`() {
        val needle = ModelArtifacts.NEEDLE3
        assertTrue(
            "Registry must record pinned size (${needle.sizeBytes})",
            doc.contains("%,d".format(needle.sizeBytes))
        )
        assertTrue(
            "Registry must record pinned SHA-256 (${needle.sha256})",
            doc.contains(needle.sha256)
        )
        assertTrue(
            "Registry must record that only arm64-v8a is built and shipped",
            doc.contains("Only `arm64-v8a` is built and shipped")
        )
        for (requiredToken in listOf(
            "Kronos-small",
            "W6 Candlestick Engine",
            "DeBERTa",
            "River Meta-Labeler",
            "Adaptive MWU Active",
            "Update Failed (kept live)"
        )) {
            assertTrue("Registry missing required token '$requiredToken'", doc.contains(requiredToken))
        }
    }

    @Test
    fun `given the production sources when scanned then the removed remote decision router is still gone`() {
        val sources = repoFile("app/src/main/java").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .toList()

        for (removed in listOf("Decision1ApiRouter", "Decision1Configuration", "Decision1StatusBanner")) {
            val offenders = sources.filter { it.readText().contains(removed) }
            assertTrue(
                "C-01/C-16: '$removed' must not return to production sources: " +
                    offenders.joinToString { it.name },
                offenders.isEmpty()
            )
        }

        assertFalse(
            "C-16: README must not advertise per-ABI APKs",
            repoFile("README.md").readText().contains("one per ABI")
        )
    }

    @Test
    fun `given the workflow when read then the documented CI gates are the ones that run`() {
        val workflow = repoFile(".github/workflows/build-apk.yml").readText()

        for (gate in listOf(":app:testDebugUnitTest", "scripts/check_integrity.py", ":app:verifyPackagedWeights")) {
            assertTrue("Workflow must run '$gate'", workflow.contains(gate))
        }

        val stepMarker = "- name: Execute Unit & Robolectric Tests"
        val markerIdx = workflow.indexOf(stepMarker).takeIf { it >= 0 }
            ?: workflow.indexOf("Execute Unit & Robolectric Tests")
        assertTrue("Workflow must include the unit-test step", markerIdx >= 0)
        val afterMarker = workflow.substring(markerIdx)
        val nextStepIdx = afterMarker.indexOf("\n      - name:", startIndex = 1)
        val testStep = if (nextStepIdx >= 0) afterMarker.substring(0, nextStepIdx) else afterMarker
        assertTrue(
            "Unit-test gate piping into tee must set pipefail: $testStep",
            !testStep.contains("| tee") || testStep.contains("set -o pipefail")
        )
        assertTrue(
            "Release job must refuse unverified artifacts",
            workflow.contains("Refuse to publish unverified artifacts")
        )
        assertTrue(
            "Release assets must match arm64-v8a pattern",
            workflow.contains("alphapulse-arm64-v8a-")
        )
    }

    @Test
    fun `given the contributor instructions when read then the pull request template and agent guide keep every required item`() {
        val template = repoFile(".github/pull_request_template.md").readText()
        for (required in listOf(
            "BDD checklist",
            "*BddSpec.kt",
            "FINALIZED_CONTRACTS.md",
            "./gradlew :app:testDebugUnitTest",
            "scripts/check_integrity.py",
            ":app:assembleDebug",
            ":app:verifyPackagedWeights",
            "weakened"
        )) {
            assertTrue("PR template missing '$required'", template.contains(required))
        }

        val agents = repoFile("AGENTS.md").readText()
        for (required in listOf(
            "BDD scenario first",
            "FINALIZED_CONTRACTS.md",
            ":app:testDebugUnitTest",
            "check_integrity.py",
            "guard spec"
        )) {
            assertTrue("AGENTS.md missing '$required'", agents.contains(required))
        }

        assertTrue("README.md must reference AGENTS.md", repoFile("README.md").readText().contains("AGENTS.md"))
        assertTrue(
            "scripts/check_integrity.py must reference AGENTS.md",
            repoFile("scripts/check_integrity.py").readText().contains("AGENTS.md")
        )
    }

    @Test
    fun `given the workflow when read then the release job only publishes on a version tag`() {
        val workflow = repoFile(".github/workflows/build-apk.yml").readText()
        val start = workflow.indexOf("  release:")
        assertTrue("Release job must exist", start >= 0)
        val block = workflow.substring(start).substringBefore("  model-artifacts:")

        assertTrue("Release job must require refs/tags/v*", block.contains("startsWith(github.ref, 'refs/tags/v')"))
        assertFalse("Release job must not trigger on refs/heads/main", block.contains("refs/heads/main"))
    }

    @Test
    fun `given the workflow when read then a tag builds both APKs and no upload may silently skip`() {
        val workflow = repoFile(".github/workflows/build-apk.yml").readText()

        assertTrue(
            "Tag builds must set BUILD_TYPE=\"both\"",
            Regex("""refs/tags/\*[^\n]*then[\s\S]{0,300}BUILD_TYPE="both""").containsMatchIn(workflow)
        )
        for (step in listOf("Upload debug APK (arm64-v8a)", "Upload release APK (arm64-v8a)")) {
            val start = workflow.indexOf("- name: $step")
            assertTrue("Missing '$step'", start >= 0)
            val block = workflow.substring(start).substringBefore("\n      - name:")
            assertTrue("$step must set if-no-files-found: error", block.contains("if-no-files-found: error"))
            assertFalse("$step must not set if-no-files-found: ignore", block.contains("if-no-files-found: ignore"))
        }

        val gate = workflow.indexOf("Require every arm64-v8a APK before publishing")
        assertTrue("Missing APK completeness gate", gate >= 0)
        val publishIdx = workflow.indexOf("Publish Release with APK Assets")
        assertTrue("Completeness gate must precede release publish", gate < publishIdx)
        val gateBlock = workflow.substring(gate, publishIdx)
        for (apk in listOf(
            "app-arm64-v8a-debug.apk",
            "app-arm64-v8a-release.apk",
            "app-arm64-v8a-universal-debug.apk"
        )) {
            assertTrue("Completeness gate must check $apk", gateBlock.contains(apk))
        }
    }

    private fun parseContracts(): List<Contract> {
        val rows = doc.lines().filter { Regex("""^\|\s*C-\d{2,3}\s*\|""").containsMatchIn(it) }
        val parsed = rows.map { row ->
            val cells = row.split('|')
            require(cells.size >= 5) { "Malformed contract row: $row" }
            Contract(id = cells[1].trim(), guards = cells[3].trim(), line = row)
        }
        assertEquals("Contract ids must be unique", parsed.size, parsed.map { it.id }.toSet().size)
        return parsed
    }

    private fun guardFiles(cell: String): List<String> =
        Regex("`([^`]+\\.(?:kt|py))`").findAll(cell).map { it.groupValues[1] }.toList()

    private fun testSources(): Map<String, List<File>> =
        repoFile("app/src/test/java").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .groupBy { it.name }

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
        throw AssertionError("Could not locate repository root from ${File("").absolutePath}")
    }
}
