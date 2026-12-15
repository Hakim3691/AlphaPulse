package dev.daemonlogic.alphapulse.ui.theme

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** C-57/C-98: the institutional green scheme is pinned in one place — Color.kt. These
 * specs read the colour constants directly (no Compose needed), so a silent palette
 * drift fails the suite before any screen renders the wrong tone.
 *
 * Spec Ref: §39 User Interface, FINALIZED_CONTRACTS.md C-01..C-98 registry
 */
class GreenThemeBddSpec {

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
    fun `given Color kt when read then BrandDark is 0xFF111C17`() {
        assertTrue("BrandDark must be 0xFF111C17", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandDark = Color(0xFF111C17)"))
    }

    @Test
    fun `given Color kt when read then BrandSurface is 0xFF17261F`() {
        assertTrue("BrandSurface must be 0xFF17261F", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandSurface = Color(0xFF17261F)"))
    }

    @Test
    fun `given Color kt when read then BrandCard is 0xFF1E3128`() {
        assertTrue("BrandCard must be 0xFF1E3128", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandCard = Color(0xFF1E3128)"))
    }

    @Test
    fun `given Color kt when read then BrandBorder is 0xFF2C463A`() {
        assertTrue("BrandBorder must be 0xFF2C463A", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandBorder = Color(0xFF2C463A)"))
    }

    @Test
    fun `given Color kt when read then BrandBorderLight is 0xFF3B5D4D`() {
        assertTrue("BrandBorderLight must be 0xFF3B5D4D", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandBorderLight = Color(0xFF3B5D4D)"))
    }

    @Test
    fun `given Color kt when read then BrandAccent is 0xFF4EC287`() {
        assertTrue("BrandAccent must be 0xFF4EC287", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandAccent = Color(0xFF4EC287)"))
    }

    @Test
    fun `given Color kt when read then BrandNeural points at BrandAccent green`() {
        assertTrue("BrandNeural must point at BrandAccent (green)", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandNeural = BrandAccent"))
    }

    @Test
    fun `given Color kt when read then BrandBullish is 0xFF4EC287`() {
        assertTrue("BrandBullish must be 0xFF4EC287", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandBullish = Color(0xFF4EC287)"))
    }

    @Test
    fun `given Color kt when read then BrandBearish is 0xFFE06B65`() {
        assertTrue("BrandBearish must be 0xFFE06B65", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandBearish = Color(0xFFE06B65)"))
    }

    @Test
    fun `given Color kt when read then BrandAmber is 0xFFDFB04B`() {
        assertTrue("BrandAmber must be 0xFFDFB04B", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandAmber = Color(0xFFDFB04B)"))
    }

    @Test
    fun `given Color kt when read then TextPrimary is 0xFFE6F2EC`() {
        assertTrue("TextPrimary must be 0xFFE6F2EC", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val TextPrimary = Color(0xFFE6F2EC)"))
    }

    @Test
    fun `given Color kt when read then TextSecondary is 0xFF9CB8AA`() {
        assertTrue("TextSecondary must be 0xFF9CB8AA", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val TextSecondary = Color(0xFF9CB8AA)"))
    }

    @Test
    fun `given Color kt when read then TextTertiary is 0xFF7B998A`() {
        assertTrue("TextTertiary must be 0xFF7B998A", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val TextTertiary = Color(0xFF7B998A)"))
    }

    @Test
    fun `given Color kt when read then BrandActiveNav is 0xFF68C4A8`() {
        assertTrue("BrandActiveNav (#68C4A8) must be defined for the nav bar", repoFile(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/theme/Color.kt"
        ).readText().contains("val BrandActiveNav = Color(0xFF68C4A8)"))
    }
}
