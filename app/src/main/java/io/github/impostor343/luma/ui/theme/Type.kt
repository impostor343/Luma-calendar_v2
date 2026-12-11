package io.github.impostor343.luma.ui.theme

import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.impostor343.luma.R
import io.github.impostor343.luma.data.model.FontStylePreset

@OptIn(ExperimentalTextApi::class)
private fun variableFontFamily(@FontRes resId: Int): FontFamily = FontFamily(
    Font(resId, FontWeight.Light, variationSettings = FontVariation.Settings(FontVariation.weight(300))),
    Font(resId, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(resId, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(resId, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(resId, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

/** Primary Display / Headlines / Titles: Space Grotesk */
val DisplayFontFamily: FontFamily = variableFontFamily(R.font.space_grotesk)

/** Primary Body / Labels / UI Controls: Plus Jakarta Sans */
val BodyFontFamily: FontFamily = variableFontFamily(R.font.plus_jakarta_sans)

/** Precision Monospace for numeric readouts, percentages, counters, and rings: JetBrains Mono */
val MonoFontFamily: FontFamily = variableFontFamily(R.font.jetbrains_mono)

/** Editorial Serif preset: Playfair Display */
val EditorialSerifFontFamily: FontFamily = variableFontFamily(R.font.playfair_display)

/** Casual Rounded preset: Nunito */
val CasualRoundedFontFamily: FontFamily = variableFontFamily(R.font.nunito)

/** Handwritten preset: Caveat */
val HandwrittenFontFamily: FontFamily = variableFontFamily(R.font.caveat)

/** Condensed preset: Oswald */
val CondensedFontFamily: FontFamily = variableFontFamily(R.font.oswald)

/** Alias preserved for any existing references */
val EditorialMonoFontFamily: FontFamily = MonoFontFamily

private fun systemFamily(name: String, style: Int = Typeface.NORMAL): FontFamily =
    FontFamily(Typeface.create(name, style))

fun displayFamilyFor(style: FontStylePreset): FontFamily = when (style) {
    FontStylePreset.LUMA -> DisplayFontFamily
    FontStylePreset.EDITORIAL_SANS -> BodyFontFamily
    FontStylePreset.SERIF -> EditorialSerifFontFamily
    FontStylePreset.BOOK_SERIF -> EditorialSerifFontFamily
    FontStylePreset.CLASSIC -> FontFamily.SansSerif
    FontStylePreset.MONO -> MonoFontFamily
    FontStylePreset.MONO_TECH -> DisplayFontFamily
    FontStylePreset.HANDWRITTEN -> HandwrittenFontFamily
    FontStylePreset.CONDENSED -> CondensedFontFamily
    FontStylePreset.LIGHT -> systemFamily("sans-serif-light")
    FontStylePreset.CASUAL -> CasualRoundedFontFamily
    FontStylePreset.SMALL_CAPS -> EditorialSerifFontFamily
    FontStylePreset.TYPEWRITER -> MonoFontFamily
}

fun bodyFamilyFor(style: FontStylePreset): FontFamily = when (style) {
    FontStylePreset.LUMA -> BodyFontFamily
    FontStylePreset.EDITORIAL_SANS -> BodyFontFamily
    FontStylePreset.SERIF -> BodyFontFamily
    FontStylePreset.BOOK_SERIF -> FontFamily.Serif
    FontStylePreset.CLASSIC -> FontFamily.SansSerif
    FontStylePreset.MONO -> MonoFontFamily
    FontStylePreset.MONO_TECH -> MonoFontFamily
    FontStylePreset.HANDWRITTEN -> BodyFontFamily
    FontStylePreset.CONDENSED -> BodyFontFamily
    FontStylePreset.LIGHT -> systemFamily("sans-serif-light")
    FontStylePreset.CASUAL -> CasualRoundedFontFamily
    FontStylePreset.SMALL_CAPS -> BodyFontFamily
    FontStylePreset.TYPEWRITER -> MonoFontFamily
}

/**
 * Distinct preview TextStyle rendered inside Settings font chips so users immediately
 * see the personality of every FontStylePreset before selecting it.
 */
fun previewTextStyleFor(style: FontStylePreset): TextStyle = when (style) {
    FontStylePreset.LUMA -> TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        letterSpacing = (-0.2).sp
    )
    FontStylePreset.EDITORIAL_SANS -> TextStyle(
        fontFamily = BodyFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = (-0.1).sp
    )
    FontStylePreset.SERIF -> TextStyle(
        fontFamily = EditorialSerifFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp
    )
    FontStylePreset.BOOK_SERIF -> TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        letterSpacing = 0.1.sp
    )
    FontStylePreset.CLASSIC -> TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp
    )
    FontStylePreset.MONO -> TextStyle(
        fontFamily = MonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = (-0.2).sp
    )
    FontStylePreset.MONO_TECH -> TextStyle(
        fontFamily = MonoFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 0.15.sp
    )
    FontStylePreset.HANDWRITTEN -> TextStyle(
        fontFamily = HandwrittenFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    )
    FontStylePreset.CONDENSED -> TextStyle(
        fontFamily = CondensedFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        letterSpacing = 0.2.sp
    )
    FontStylePreset.LIGHT -> TextStyle(
        fontFamily = systemFamily("sans-serif-light"),
        fontWeight = FontWeight.Light,
        fontSize = 13.sp,
        letterSpacing = 0.2.sp
    )
    FontStylePreset.CASUAL -> TextStyle(
        fontFamily = CasualRoundedFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp
    )
    FontStylePreset.SMALL_CAPS -> TextStyle(
        fontFamily = EditorialSerifFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        letterSpacing = 0.9.sp,
        fontFeatureSettings = "smcp"
    )
    FontStylePreset.TYPEWRITER -> TextStyle(
        fontFamily = MonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontStyle = FontStyle.Italic,
        fontSize = 12.sp,
        letterSpacing = 0.3.sp
    )
}

/**
 * Architectural Minimalist Typography Scale & Tight Tracking:
 * Space Grotesk display/titles + Plus Jakarta Sans body/labels + JetBrains Mono metrics.
 */
fun lumaTypography(
    scale: Float = 1.0f,
    style: FontStylePreset = FontStylePreset.LUMA
): Typography {
    val displayFamily = displayFamilyFor(style)
    val bodyFamily = bodyFamilyFor(style)
    val isLight = style == FontStylePreset.LIGHT
    val isSmallCaps = style == FontStylePreset.SMALL_CAPS
    val isTypewriter = style == FontStylePreset.TYPEWRITER

    val headingFeature = if (isSmallCaps) "smcp" else null
    val headingWeightBold = if (isLight) FontWeight.Normal else FontWeight.Bold
    val headingWeightSemi = if (isLight) FontWeight.Normal else FontWeight.SemiBold
    val bodyWeightNormal = if (isLight) FontWeight.Light else FontWeight.Normal
    val monoScaleAdjust = if (style == FontStylePreset.MONO || isTypewriter) 0.94f else 1.0f
    val s = scale * monoScaleAdjust

    return Typography(
        displaySmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = headingWeightBold,
            fontSize = (32 * s).sp,
            lineHeight = (36 * s).sp,
            letterSpacing = if (isSmallCaps) 0.85.sp else (-0.9).sp,
            fontFeatureSettings = headingFeature
        ),
        headlineMedium = TextStyle(
            fontFamily = displayFamily,
            fontWeight = headingWeightBold,
            fontSize = (24 * s).sp,
            lineHeight = (29 * s).sp,
            letterSpacing = if (isSmallCaps) 0.8.sp else (-0.5).sp,
            fontFeatureSettings = headingFeature
        ),
        headlineSmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = headingWeightSemi,
            fontSize = (20 * s).sp,
            lineHeight = (25 * s).sp,
            letterSpacing = if (isSmallCaps) 0.7.sp else (-0.3).sp,
            fontFeatureSettings = headingFeature
        ),
        titleLarge = TextStyle(
            fontFamily = displayFamily,
            fontWeight = headingWeightSemi,
            fontSize = (18 * s).sp,
            lineHeight = (23 * s).sp,
            letterSpacing = if (isSmallCaps) 0.6.sp else (-0.2).sp,
            fontFeatureSettings = headingFeature
        ),
        titleMedium = TextStyle(
            fontFamily = displayFamily,
            fontWeight = headingWeightSemi,
            fontSize = (15 * s).sp,
            lineHeight = (20 * s).sp,
            letterSpacing = if (isSmallCaps) 0.45.sp else (-0.1).sp,
            fontFeatureSettings = headingFeature
        ),
        titleSmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = headingWeightSemi,
            fontSize = (13.5f * s).sp,
            lineHeight = (18.5f * s).sp,
            letterSpacing = 0.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bodyWeightNormal,
            fontSize = (15 * s).sp,
            lineHeight = (22 * s).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bodyWeightNormal,
            fontSize = (13.5f * s).sp,
            lineHeight = (19.5f * s).sp
        ),
        bodySmall = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = bodyWeightNormal,
            fontSize = (12 * s).sp,
            lineHeight = (17 * s).sp
        ),
        labelLarge = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = if (isLight) FontWeight.Medium else FontWeight.SemiBold,
            fontSize = (13 * s).sp,
            lineHeight = (17 * s).sp,
            letterSpacing = 0.1.sp
        ),
        labelMedium = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (11.5f * s).sp,
            lineHeight = (15 * s).sp,
            letterSpacing = 0.2.sp
        ),
        labelSmall = TextStyle(
            fontFamily = bodyFamily,
            fontWeight = FontWeight.Medium,
            fontSize = (10.5f * s).sp,
            lineHeight = (14 * s).sp,
            letterSpacing = 0.25.sp
        )
    )
}
