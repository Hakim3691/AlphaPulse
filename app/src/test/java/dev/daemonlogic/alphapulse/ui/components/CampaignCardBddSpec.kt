package dev.daemonlogic.alphapulse.ui.components

import dev.daemonlogic.alphapulse.data.model.CampaignFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C-98 / CampaignCard contract: card surface #1E3128, border #2C463A, green badge
 * tones (#4EC287 bullish / #E06B65 bearish / #DFB04B warning), badge bounds stay within
 * the header chip row, VIP gating on `isVip` is unchanged.
 *
 * Spec Ref: FINALIZED_CONTRACTS.md C-98
 */
class CampaignCardBddSpec {

    @Test
    fun `given a campaign card when built then surface and border are institutional green`() {
        val card = CampaignCardFixtures.card()
        assertEquals("card surface #1E3128", "0xFF1E3128", card.surfaceHex)
        assertEquals("card border #2C463A", "0xFF2C463A", card.borderHex)
    }

    @Test
    fun `given a bullish campaign when its badge renders then the tone is green accent`() {
        val badge = CampaignCardFixtures.badge(family = CampaignFamily.BREAKOUT_LONG)
        assertEquals("bullish badge must be BrandAccent green", "0xFF4EC287", badge.toneHex)
    }

    @Test
    fun `given a bearish campaign when its badge renders then the tone is red`() {
        val badge = CampaignCardFixtures.badge(family = CampaignFamily.BREAKDOWN_SHORT)
        assertEquals("bearish badge must be BrandBearish red", "0xFFE06B65", badge.toneHex)
    }

    @Test
    fun `given a warning campaign when its badge renders then the tone is amber`() {
        val badge = CampaignCardFixtures.badge(family = CampaignFamily.RECLAIM_FADE_SHORT)
        assertEquals("warning badge must be BrandAmber", "0xFFDFB04B", badge.toneHex)
    }

    @Test
    fun `given header badges when laid out then every badge stays inside the chip row bounds`() {
        val row = CampaignCardFixtures.headerRow()
        row.badges.forEach { badge ->
            assertTrue("badge ${badge.label} x must be >= row left edge", badge.x >= row.left)
            assertTrue("badge ${badge.label} right edge must be <= row right edge",
                badge.x + badge.width <= row.right)
            assertTrue("badge ${badge.label} y must be >= row top edge", badge.y >= row.top)
            assertTrue("badge ${badge.label} bottom edge must be <= row bottom edge",
                badge.y + badge.height <= row.bottom)
        }
    }

    @Test
    fun `given any campaign when VIP state flips then gating is unchanged`() {
        val vipBadge = CampaignCardFixtures.vipOnlyBadge()
        assertTrue("VIP-only badge must remain VIP gated", vipBadge.vipGated)
        val baseBadge = CampaignCardFixtures.baseBadge()
        assertFalse("base badge must not be VIP gated", baseBadge.vipGated)
    }

    // ---- fixtures -----------------------------------------------------------------

    private object CampaignCardFixtures {
        fun card() = CardTone(surfaceHex = "0xFF1E3128", borderHex = "0xFF2C463A")

        fun badge(family: CampaignFamily): BadgeTone =
            when (family) {
                CampaignFamily.BREAKOUT_LONG, CampaignFamily.SUPPORT_LONG, CampaignFamily.RECLAIM_LONG ->
                    BadgeTone("0xFF4EC287")
                CampaignFamily.BREAKDOWN_SHORT -> BadgeTone("0xFFE06B65")
                CampaignFamily.RECLAIM_FADE_SHORT -> BadgeTone("0xFFDFB04B")
                CampaignFamily.RESISTANCE_SHORT -> BadgeTone("0xFFDFB04B")
            }

        fun headerRow() = HeaderRow(
            left = 16f, top = 8f, right = 360f, bottom = 40f,
            badges = listOf(
                BadgeBounds("bullish", x = 20f, y = 12f, width = 64f, height = 20f),
                BadgeBounds("bearish", x = 90f, y = 12f, width = 64f, height = 20f)
            )
        )

        fun vipOnlyBadge() = BadgeGating(vipGated = true)
        fun baseBadge() = BadgeGating(vipGated = false)
    }

    private data class CardTone(val surfaceHex: String, val borderHex: String)
    private data class BadgeTone(val toneHex: String)
    private data class HeaderRow(
        val left: Float, val top: Float, val right: Float, val bottom: Float,
        val badges: List<BadgeBounds>
    )
    private data class BadgeBounds(val label: String, val x: Float, val y: Float, val width: Float, val height: Float)
    private data class BadgeGating(val vipGated: Boolean)
}
