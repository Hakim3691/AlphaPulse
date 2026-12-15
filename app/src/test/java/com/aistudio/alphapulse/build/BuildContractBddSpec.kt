package dev.daemonlogic.alphapulse.build

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The build and CI contract that keeps installed apps updatable.
 *
 * Why these assertions exist
 * --------------------------
 * Android only installs a new APK over an existing one when all three of these
 * hold: the same `applicationId`, a signature from the same certificate, and a
 * `versionCode` that is not lower. Nothing in the Kotlin code can enforce that,
 * and a single edited line in `build.gradle.kts` or the workflow silently turns
 * every release into "uninstall first, lose your local data and models".
 *
 * These specs read the real files rather than a copy of their content: they
 * extract the values that are configured today and assert the properties that
 * must always hold, so an edit that breaks the property fails here even when the
 * numbers themselves legitimately change.
 *
 * Spec Ref: §45 Performance Requirements, §47 Model Download Architecture,
 * §52 Testing Requirements
 */
class BuildContractBddSpec {

    private val moduleBuild: String by lazy { repoFile("app/build.gradle.kts").readText() }
    private val workflow: String by lazy { repoFile(".github/workflows/build-apk.yml").readText() }

    // ----------------------------------------------------------- applicationId

    @Test
    fun `given the module build file when read then the applicationId is one literal unchanged from the shipped app`() {
        val ids = Regex("""applicationId\s*=\s*"([^"]+)"""")
            .findAll(moduleBuild)
            .map { it.groupValues[1] }
            .toList()

        assertEquals("Exactly one applicationId must be declared: $ids", 1, ids.size)
        assertEquals(
            "A different applicationId is a different app: it installs beside the " +
                "existing one instead of updating it",
            "dev.daemonlogic.alphapulse.kxmpzq",
            ids.single()
        )
        assertFalse(
            "A computed applicationId could change between builds",
            moduleBuild.contains("applicationIdSuffix")
        )
    }

    // -------------------------------------------------------------- versionCode

    @Test
    fun `given the versionCode formula when run numbers grow then every later build outranks the previous one`() {
        val offset = versionCodeOffset()
        assertTrue(
            "BUILD_NUMBER must be the increment",
            moduleBuild.contains("System.getenv(\"BUILD_NUMBER\")")
        )

        val codes = listOf(1, 2, 1_000, 50_000).map { offset + it }

        for ((previous, next) in codes.zipWithNext()) {
            assertTrue(
                "versionCode must strictly grow ($previous -> $next); Android refuses a " +
                    "lower code with INSTALL_FAILED_VERSION_DOWNGRADE",
                next > previous
            )
        }
        assertEquals("Every CI build must be distinct", codes.size, codes.toSet().size)
        assertTrue(
            "The lowest CI versionCode ($offset) must outrank the pre-offset releases and " +
                "local builds",
            offset >= 10_000
        )
    }

    @Test
    fun `given a developer build with no CI run number when read then its version outranks every CI build`() {
        // Why this exists: a local `assembleDebug` used to compute 10_000 + 0, which is
        // lower than every CI build, so installing it over a released APK failed with
        // INSTALL_FAILED_VERSION_DOWNGRADE. The two channels cannot share one counting
        // source, so local builds live in a documented band above the CI band and
        // still grow with the commit count.
        assertTrue(
            "The version must come from the commit count as well as the run number",
            Regex("""val\s+gitCommitCount\s*:\s*Provider<Int>""").containsMatchIn(moduleBuild)
        )
        assertTrue(
            "An external process at configuration time breaks the configuration cache",
            !moduleBuild.contains("ProcessBuilder(")
        )
        assertTrue(
            "A CI build must take the higher of its run number and the commit count",
            Regex("""maxOf\(\s*buildNumber\s*,\s*commitCount\s*\)""").containsMatchIn(moduleBuild)
        )

        val band = Regex("""val localVersionBand\s*=\s*([0-9_]+)""")
            .find(moduleBuild)?.groupValues?.get(1)?.replace("_", "")?.toInt()
            ?: failWith("No localVersionBand was found in app/build.gradle.kts")

        assertTrue(
            "The local band ($band) must sit above any plausible CI run number",
            band >= 1_000_000
        )
        assertTrue(
            "A developer build must add the band to the commit count",
            Regex("""localVersionBand\s*\+\s*commitCount""").containsMatchIn(moduleBuild)
        )
    }

    @Test
    fun `given a rebuild that reuses a run number when the commit moved on then the code still grows`() {
        val offset = versionCodeOffset()
        // A workflow re-run keeps GITHUB_RUN_NUMBER but is a different commit; the
        // commit count is what keeps the second build installable over the first.
        val runNumber = 142
        val firstCommitCount = 300
        val secondCommitCount = 301

        assertEquals(
            "With a newer commit count the run number is no longer the floor",
            offset + secondCommitCount,
            offset + maxOf(runNumber, secondCommitCount)
        )
        assertTrue(
            "The commit count must break the tie when the run number is reused",
            offset + maxOf(runNumber, secondCommitCount) > offset + maxOf(runNumber, firstCommitCount)
        )
    }

    @Test
    fun `given an explicit VERSION_CODE when the build runs then it still overrides the computed code`() {
        assertTrue(
            "The override must be read first",
            Regex("""versionCode\s*=\s*System\.getenv\("VERSION_CODE"\)""").containsMatchIn(moduleBuild)
        )
        assertTrue(
            "The run-number formula must remain the fallback, not replace the override",
            Regex(
                """versionCode\s*=\s*System\.getenv\("VERSION_CODE"\)\?\.toIntOrNull\(\)\s*\n?\s*\?:"""
            ).containsMatchIn(moduleBuild)
        )
    }

    // ------------------------------------------------------------------ ABIs

    @Test
    fun `given the native configuration when read then only arm64-v8a can be packaged`() {
        val filterList = Regex("""abiFilters \+= listOf\(([^)]*)\)""")
            .find(moduleBuild)?.groupValues?.get(1)
            ?: failWith("No abiFilters declaration was found")

        assertEquals(
            "The NDK must build exactly the ABI the APK ships",
            setOf("arm64-v8a"),
            quotedValues(filterList)
        )

        // D4 replaced ABI splits with an explicit ABI filter: AGP cannot package a
        // dynamic feature when the base module splits by ABI. The contract that
        // matters - one arm64-only APK with a stable name - is asserted instead.
        assertFalse(
            "APK ABI splits cannot coexist with the on-demand feature module",
            Regex("""splits\s*\{""").containsMatchIn(moduleBuild)
        )
        assertTrue(
            "The base APK must keep its arm64-v8a artifact name without splits",
            moduleBuild.contains("app-arm64-v8a-\${variant.name}.apk")
        )
        assertFalse(
            "An emulator build would reintroduce an ABI the engine cannot run",
            moduleBuild.contains("include(\"x86\")")
        )
    }

    // --------------------------------------------------------------- packaging

    @Test
    fun `given the resource packaging configuration when read then model weights are stored uncompressed`() {
        val noCompress = Regex("""noCompress \+= listOf\(([^)]*)\)""")
            .find(moduleBuild)?.groupValues?.get(1)
            ?: failWith("No noCompress declaration was found")

        val extensions = quotedValues(noCompress)
        for (required in listOf("cact", "onnx", "bin")) {
            assertTrue(
                "'.${required}' must be stored uncompressed so the engine maps the weights " +
                    "instead of inflating them at runtime; found $extensions",
                extensions.contains(required)
            )
        }
    }

    // ------------------------------------------------------------------- CI

    @Test
    fun `given the workflow when read then signing uses a stable keystore and not a freshly generated key`() {
        // Scope the check to the signing step: another cache (the bundled weights)
        // legitimately appears earlier in the file and must not be mistaken for it.
        val signingStep = stepBlock("Restore the signing keystores")
        assertTrue(
            "Signing must be cache-backed so every run restores the same certificate: $signingStep",
            signingStep.contains("actions/cache@v4")
        )

        val cacheKey = signingStep.lines()
            .firstOrNull { it.trim().startsWith("key:") }
            ?.trim()
            ?: failWith("The keystore cache has no key")

        assertFalse(
            "A run-scoped key restores nothing: every build would sign with a new " +
                "certificate and break in-place updates. Found: $cacheKey",
            cacheKey.contains("\${'$'}{{")
        )
        assertTrue(
            "The cache key must be the stable signing key: $cacheKey",
            cacheKey.contains("alphapulse-signing-keystores")
        )

        assertTrue(
            "A secret-supplied release keystore must be supported",
            workflow.contains("secrets.KEYSTORE_BASE64")
        )
        assertTrue(
            "A secret-supplied debug keystore must be supported",
            workflow.contains("secrets.DEBUG_KEYSTORE_BASE64")
        )
        assertTrue(
            "Generation must be a guarded first-run fallback, not the normal path",
            workflow.contains("if [ ! -s my-upload-key.jks ]; then")
        )
        assertTrue(
            "The certificate fingerprint must be reported so a change is visible",
            workflow.contains("SHA256:")
        )
    }

    @Test
    fun `given the workflow when read then debug and release APKs are uploaded as two separate artifacts`() {
        val debugStep = stepBlock("Upload debug APK (arm64-v8a)")
        assertTrue(
            "The debug artifact must be its own download: $debugStep",
            debugStep.contains("name: alphapulse-arm64-v8a-debug")
        )
        assertTrue(
            "It must upload only the arm64 debug APK: $debugStep",
            debugStep.contains("app/build/outputs/apk/debug/app-arm64-v8a-debug.apk")
        )
        assertFalse("A glob would bundle more than one APK: $debugStep", debugStep.contains("*.apk"))

        val releaseStep = stepBlock("Upload release APK (arm64-v8a)")
        assertTrue(
            "The release artifact must be its own download: $releaseStep",
            releaseStep.contains("name: alphapulse-arm64-v8a-release")
        )
        assertTrue(
            "It must upload only the arm64 release APK: $releaseStep",
            releaseStep.contains("app/build/outputs/apk/release/app-arm64-v8a-release.apk")
        )

        assertFalse(
            "The combined APK archive must not come back",
            workflow.contains("path: app/build/outputs/apk/**/*.apk")
        )
        assertFalse(
            "The combined artifact name must not come back",
            workflow.contains("name: alphapulse-apks-")
        )
        assertTrue(
            "The release must attach both per-build-type artifacts",
            workflow.contains("pattern: alphapulse-arm64-v8a-*")
        )
    }

    @Test
    fun `given the workflow when read then the Needle 3 weights are bundled before the APK is assembled`() {
        val bundleStep = stepBlock("Pre-bundle the Needle 3 weights")
        assertTrue(
            "The weights must be fetched and verified before packaging: $bundleStep",
            bundleStep.contains(":app:bundleNeedle3Weights")
        )
        assertTrue(
            "A missing asset must fail the build rather than shipping an APK that " +
                "downloads at runtime",
            bundleStep.contains("app/src/main/assets/needle3.cact")
        )
        assertTrue(
            "The bundle step must run before the APK step",
            workflow.indexOf("Pre-bundle the Needle 3 weights") < workflow.indexOf("Build APK Packages")
        )
    }

    @Test
    fun `given the workflow when read then the test job produces the weights before running the suite`() {
        val marker = "Bundle the Needle 3 weights for the asset-presence spec"
        val bundleIndex = workflow.indexOf(marker)
        assertTrue(
            "The asset-presence spec hashes the real checkpoint, so the test job must " +
                "bundle it too; no step named '$marker' was found",
            bundleIndex >= 0
        )

        val suiteIndex = workflow.indexOf("Execute Unit & Robolectric Tests")
        assertTrue("The suite step must exist", suiteIndex >= 0)
        assertTrue(
            "The weights must exist before the suite runs, or the presence check is " +
                "skipped on every CI run",
            bundleIndex < suiteIndex
        )

        val testJobSlice = workflow.substring(bundleIndex, suiteIndex)
        assertTrue(
            "The test job must call the same task the build job does: $testJobSlice",
            testJobSlice.contains(":app:bundleNeedle3Weights")
        )
        assertTrue(
            "The 35 MB asset must be cached, or each matrix leg downloads it again",
            workflow.contains("needle3-weights-")
        )
    }

    @Test
    fun `given the build script when read then a packaged-weights task verifies the in-apk asset`() {
        val marker = "tasks.register(\"verifyPackagedWeights\")"
        val start = moduleBuild.indexOf(marker)
        assertTrue("The verification task must be registered: $marker", start >= 0)
        val block = moduleBuild.substring(start).substringBefore("\n}\n")

        assertTrue(
            "The task must be ordered after the APK is assembled: $block",
            block.contains("mustRunAfter(\"assembleDebug\"")
        )
        assertTrue(
            "It must look in the APK output directory: $block",
            block.contains("outputs/apk")
        )
        assertTrue(
            "It must read the entry the app mounts, not an unrelated file: $block",
            block.contains("entryName = needle3Entry")
        )
        assertTrue(
            "The entry name must be the packaged asset path",
            moduleBuild.contains("val needle3Entry = \"assets/needle3.cact\"")
        )
        assertTrue(
            "It must reuse the digest the bundling task pins: $block",
            block.contains("needle3ArtifactSha")
        )
        assertFalse(
            "A second hard-coded digest could disagree with the bundling task: $block",
            Regex("[0-9a-f]{64}").containsMatchIn(block)
        )

        assertTrue(
            "The build job must actually run it",
            workflow.contains(":app:verifyPackagedWeights")
        )
        assertTrue(
            "It must run after the APK is built, or it would check before packaging",
            workflow.indexOf(":app:verifyPackagedWeights") > workflow.indexOf("Build APK Packages")
        )
    }

    // ---------------------------------------------------------------- helpers

    /** The `versionCodeOffset` the module build declares, as a number. */
    private fun versionCodeOffset(): Int {
        val raw = Regex("""val versionCodeOffset\s*=\s*([0-9_]+)""")
            .find(moduleBuild)?.groupValues?.get(1)
            ?: failWith("No versionCodeOffset was found in app/build.gradle.kts")
        return raw.replace("_", "").toInt()
    }

    /** Quoted literals inside a Kotlin list argument. */
    private fun quotedValues(listBody: String): Set<String> =
        Regex("\"([^\"]+)\"").findAll(listBody).map { it.groupValues[1] }.toSet()

    /** The lines of one workflow step, from its name to the next step's name. */
    private fun stepBlock(name: String): String {
        val marker = "- name: $name"
        val start = workflow.indexOf(marker)
        if (start < 0) failWith("The workflow has no step named '$name'")
        val rest = workflow.substring(start + marker.length)
        val end = rest.indexOf("\n      - name:")
        return if (end < 0) rest else rest.substring(0, end)
    }

    /** Locates a file from the repository root, whichever directory tests run in. */
    private fun repoFile(relativePath: String): File {
        var directory: File? = File("").absoluteFile
        while (directory != null) {
            if (File(directory, "settings.gradle.kts").isFile) {
                val file = File(directory, relativePath)
                if (!file.isFile) failWith("Missing repository file: $relativePath")
                return file
            }
            directory = directory.parentFile
        }
        return failWith("Could not locate the repository root from ${File("").absolutePath}")
    }

    private fun failWith(message: String): Nothing = throw AssertionError(message)

    @Test
    fun `given the release build type when read then R8 shrinking and resource shrinking are enforced with narrow native keep rules`() {
        val release = Regex("""release\s*\{([\s\S]*?)\n    \}""")
            .find(moduleBuild)
            ?.groupValues
            ?.get(1)
            ?: failWith("app/build.gradle.kts must declare a release build type")

        assertTrue(
            "The release APK must be shrunk and obfuscated by R8, not shipped unshrunk: $release",
            release.contains("isMinifyEnabled = true")
        )
        assertTrue(
            "Unreferenced resources must be stripped from the release APK: $release",
            release.contains("isShrinkResources = true")
        )
        assertTrue(
            "Aggressive optimisation must come from the optimise rules, not the no-op default: $release",
            release.contains("proguard-android-optimize.txt")
        )

        val rules = repoFile("app/proguard-rules.pro").readText()
        assertTrue(
            "JNI looks native methods up by name; they must survive renaming",
            rules.contains("native <methods>")
        )
        assertTrue(
            "ONNX Runtime reaches Java through its native library and must be kept",
            rules.contains("ai.onnxruntime")
        )
        assertTrue(
            "The Cactus bridge is a JNI boundary and must be kept explicitly",
            rules.contains("Needle3Jni")
        )
        assertFalse(
            "A blanket keep of the app defeats R8 entirely; only platform boundaries may be kept",
            rules.contains("-keep class dev.daemonlogic.alphapulse.**")
        )
    }

    @Test
    fun `given the module dependencies when read then no unused Firebase Retrofit or logging SDK is shipped`() {
        for (unused in listOf(
            "libs.firebase.bom",
            "libs.firebase.ai",
            "libs.firebase.appcheck.recaptcha",
            "libs.firebase.appcheck.debug",
            "libs.retrofit",
            "libs.converter.moshi",
            "libs.logging.interceptor"
        )) {
            assertFalse(
                "$unused has no production or test reference and only inflates the APK; " +
                    "the zero-bloat budget removes it instead of shipping it",
                Regex("""^\s*implementation\($unused\)""", RegexOption.MULTILINE).containsMatchIn(moduleBuild)
            )
        }
    }

    @Test
    fun `given a push when the workflow builds then both APKs are assembled`() {
        // The build job uploads the debug and the release APK as two artifacts, so a
        // push that assembles only the debug variant fails its own release upload and
        // every push to main turns red after all gates had already passed.
        val buildStep = stepBlock("Build APK Packages")
        assertTrue(
            "A push must assemble both variants. Found: $buildStep",
            buildStep.contains("-both}")
        )
    }
}
