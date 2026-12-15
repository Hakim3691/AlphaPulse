package dev.daemonlogic.alphapulse.ui.theme

/**
 * The brand colours used across the app.
 *
 * Institutional green scheme (v1.0.47):
 *   backgrounds  #111C17 / #17261F / #14211B / #1E3128
 *   borders      #2C463A / #3B5D4D
 *   text         #E6F2EC / #9CB8AA / #7B998A
 *   green        #4EC287   amber  #DFB04B   red    #E06B65   blue #68C4A8
 *
 * Kept in one place so every screen uses exactly the same palette.
 *
 * Spec Ref: §39 User Interface
 */

import androidx.compose.ui.graphics.Color

val BrandDark = Color(0xFF111C17)
val BrandSurface = Color(0xFF17261F)
val BrandCard = Color(0xFF1E3128)
val BrandBorder = Color(0xFF2C463A)
val BrandBorderLight = Color(0xFF3B5D4D)

val BrandAccent = Color(0xFF4EC287) // Institutional Green
val BrandNeural = BrandAccent       // Neural UI alias now resolves to the brand green
val BrandBullish = Color(0xFF4EC287) // Green
val BrandBearish = Color(0xFFE06B65) // Red
val BrandAmber = Color(0xFFDFB04B)   // Amber
val BrandActiveNav = Color(0xFF68C4A8) // Active bottom-nav tone (muted aqua)

// ---------------------------------------------------------------------------
// Material 3 tonal ladder and chrome tokens (v1.0.50)
//
// The reference chrome is a floating card over a surface ladder rather than one flat
// background: container tones separate the header, the ticker and the nav pill, and the
// specular hairline is the single top-edge highlight the reference uses. The pinned
// brand constants above are unchanged.
// ---------------------------------------------------------------------------
val SurfaceDim = Color(0xFF0A120F)
val SurfaceContainerLowest = Color(0xFF0E1814)
val SurfaceContainerLow = Color(0xFF121F1A)
val SurfaceContainerTone = Color(0xFF16251F)
val SurfaceContainerHigh = Color(0xFF1D3028)
val SurfaceContainerHighest = Color(0xFF253C32)

val OutlineVariant = Color(0xFF294238)
val OutlineStrong = Color(0xFF476B5C)
val SpecularHighlight = Color(0x12D7F8E8)

val PrimaryContainerTone = Color(0xFF174D35)
val OnPrimaryContainerTone = Color(0xFFB8F5D5)
val SecondaryContainerTone = Color(0xFF213D32)
val OnSecondaryContainerTone = Color(0xFFCBE8DA)

val TextPrimary = Color(0xFFE6F2EC)
val TextSecondary = Color(0xFF9CB8AA)
val TextTertiary = Color(0xFF7B998A)

val GreenGlow = Color(0x334EC287)
val RedGlow = Color(0x33E06B65)
val BlueGlow = Color(0x3368C4A8)
val PurpleGlow = Color(0x334EC287) // violet glow retired; reuses green glow

// ---------------------------------------------------------------------------
// Campaign / autotrader surface aliases (Crypto Trader Pro names, AlphaPulse palette)
//
// The merged screens were written against these names. Rather than duplicating a
// second palette, each alias points at the existing brand colour so both the
// predictor and autotrader surfaces share one theme.
// ---------------------------------------------------------------------------
val CardBackground = BrandCard
val CardBorder = BrandBorder
val CyanAccent = BrandAccent
val EmeraldBull = BrandBullish
val CrimsonBear = BrandBearish
val AmberWarning = BrandAmber
val VioletAccent = BrandNeural
val SlateTextPrimary = TextPrimary
val SlateTextSecondary = TextSecondary
val SlateTextMuted = TextTertiary
