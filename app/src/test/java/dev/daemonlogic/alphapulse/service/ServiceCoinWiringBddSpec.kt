package dev.daemonlogic.alphapulse.service

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-76 — the telemetry service streams the coin the operator selected.
 *
 * `AlphaPulseService` no longer compiles a symbol in, but the host still booted it with a
 * bare intent, so the service sat on its initial state while the screen showed a selected
 * coin. These scenarios pin the two halves of the wiring: the service accepts a symbol as
 * an intent extra, and the activity that starts it feeds the view model's selection.
 *
 * Spec Ref: §24 Persistent Background Engine, C-76, C-77
 */
class ServiceCoinWiringBddSpec {

    @Test
    fun `given a selected coin when the service is started then the symbol travels as the intent extra`() {
        val service = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/service/AlphaPulseService.kt"
        ).readText()

        assertTrue(
            "start() must put the symbol into the intent",
            service.contains("putExtra(EXTRA_SYMBOL, symbol)")
        )
        assertTrue(
            "onStartCommand must read the symbol back",
            service.contains("intent?.getStringExtra(EXTRA_SYMBOL)")
        )
    }

    @Test
    fun `given the activity boots the service when the view model restores a selection then the coin is wired through`() {
        val activity = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/MainActivity.kt"
        ).readText()

        assertTrue(
            "MainActivity must start the service for the selected coin",
            activity.contains("AlphaPulseService.start(")
        )
        assertTrue(
            "The symbol handed to the service is the view model's selection",
            activity.contains("selectedSymbol")
        )
        assertFalse(
            "The boot path must not build the service intent by hand and drop the symbol",
            activity.contains("Intent(this, AlphaPulseService::class.java)")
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
