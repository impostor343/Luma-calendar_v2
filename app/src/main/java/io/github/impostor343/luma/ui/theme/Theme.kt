package io.github.impostor343.luma.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.model.AccentPreset
import io.github.impostor343.luma.data.model.ColorMixPreset
import io.github.impostor343.luma.data.model.FontScalePreset
import io.github.impostor343.luma.data.model.FontStylePreset
import io.github.impostor343.luma.data.model.ThemeMode
import io.github.impostor343.luma.ui.components.LocalReducedMotion
import io.github.impostor343.luma.ui.components.rememberSystemReducedMotion

data class LumaExtendedColors(
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val cardBg: Color,
    val cardSoftBg: Color,
    val cardBorder: Color,
    val divider: Color,
    val heroSageBg: Color,
    val sleepCardBg: Color,
    val quoteCardBg: Color,
    val stoneButtonBg: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val starGold: Color,
    val dustyBlue: Color,
    val mutedOrange: Color,
    val subtleLavender: Color,
    val teal: Color = LumaPrecisionTeal,
    val coral: Color = LumaPrecisionCoral,
    val softPink: Color = LumaSoftPink,
    val neutralGrey: Color = LumaNeutralGrey
)

val LocalLumaColors = staticCompositionLocalOf {
    LumaExtendedColors(
        isDark = false,
        bgTop = LumaPorcelainCanvas,
        bgMid = LumaPorcelainCanvas,
        bgBottom = LumaPorcelainCanvas,
        cardBg = LumaPorcelainCard,
        cardSoftBg = LumaPorcelainSurfaceVariant,
        cardBorder = LumaPorcelainOutline,
        divider = LumaPorcelainOutline.copy(alpha = 0.70f),
        heroSageBg = LumaPorcelainCard,
        sleepCardBg = LumaPorcelainCard,
        quoteCardBg = LumaPorcelainCard,
        stoneButtonBg = LumaPorcelainSurfaceVariant,
        success = LumaEmerald,
        warning = LumaWarmOrange,
        danger = LumaDangerRed,
        starGold = LumaPrecisionAmber,
        dustyBlue = LumaRoyalBlue,
        mutedOrange = LumaWarmOrange,
        subtleLavender = LumaViolet
    )
}

val LumaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun luminanceOf(c: Color): Float =
    0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

/** High-contrast architectural ink chosen from surface luminance. */
fun inkOn(surface: Color): Color =
    if (luminanceOf(surface) > 0.48f) LumaPorcelainInk else LumaObsidianInk

private fun ensureDarkLegible(color: Color, isDark: Boolean): Color {
    if (!isDark) return color
    val lum = luminanceOf(color)
    return if (lum < 0.26f) lerp(color, Color(0xFFE2E8F0), 0.46f) else color
}

private fun ensureLightLegible(color: Color, isDark: Boolean): Color {
    if (isDark) return color
    val lum = luminanceOf(color)
    return if (lum > 0.60f) lerp(color, Color(0xFF101216), 0.36f) else color
}

@Composable
fun LumaTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentPreset: AccentPreset = AccentPreset.EUCALYPTUS,
    fontScalePreset: FontScalePreset = FontScalePreset.MEDIUM,
    fontScaleMultiplier: Float = fontScalePreset.scale,
    autoFontScaling: Boolean = true,
    fontStylePreset: FontStylePreset = FontStylePreset.LUMA,
    colorMixPreset: ColorMixPreset = ColorMixPreset.NONE,
    reducedMotionOverride: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val (defaultPrimary, defaultSecondary, defaultTertiary) = refinedAccentTriple(accentPreset, isDark)
    val mix = colorMixPreset.colors.map { parseHexColor(it) }
    val hasMix = mix.isNotEmpty()

    val rawPrimary = mix.getOrNull(0) ?: defaultPrimary
    val rawSecondary = mix.getOrNull(1) ?: (if (mix.size == 1) rawPrimary else defaultSecondary)
    val rawTertiary = mix.getOrNull(2) ?: defaultTertiary

    val primary = if (hasMix) ensureLightLegible(ensureDarkLegible(rawPrimary, isDark), isDark) else defaultPrimary
    val secondary = if (hasMix) ensureLightLegible(ensureDarkLegible(rawSecondary, isDark), isDark) else defaultSecondary
    val tertiary = if (hasMix) ensureLightLegible(ensureDarkLegible(rawTertiary, isDark), isDark) else defaultTertiary

    val canvas = if (isDark) LumaObsidianCanvas else LumaPorcelainCanvas
    val card = if (isDark) LumaObsidianCard else LumaPorcelainCard
    val surfaceVariant = if (isDark) LumaObsidianSurfaceVariant else LumaPorcelainSurfaceVariant
    val outline = if (isDark) LumaObsidianOutline else LumaPorcelainOutline
    val outlineVariant = outline.copy(alpha = if (isDark) 0.65f else 0.70f)
    val ink = if (isDark) LumaObsidianInk else LumaPorcelainInk
    val muted = if (isDark) LumaObsidianMuted else LumaPorcelainMuted

    val primaryContainer = primary.copy(alpha = if (isDark) 0.16f else 0.09f)
    val secondaryContainer = secondary.copy(alpha = if (isDark) 0.16f else 0.10f)
    val tertiaryContainer = tertiary.copy(alpha = if (isDark) 0.16f else 0.11f)

    val errorColor = if (isDark) LumaObsidianError else LumaPorcelainError
    val onErrorColor = if (isDark) LumaObsidianOnError else Color.White

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = LumaObsidianCanvas,
            primaryContainer = primaryContainer,
            onPrimaryContainer = primary,
            secondary = secondary,
            onSecondary = LumaObsidianCanvas,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = secondary,
            tertiary = tertiary,
            onTertiary = LumaObsidianCanvas,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = tertiary,
            background = canvas,
            onBackground = ink,
            surface = card,
            onSurface = ink,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = muted,
            surfaceContainerLowest = LumaObsidianContainerLowest,
            surfaceContainerLow = LumaObsidianContainerLow,
            surfaceContainer = LumaObsidianContainerDefault,
            surfaceContainerHigh = LumaObsidianContainerHigh,
            surfaceContainerHighest = LumaObsidianContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            error = errorColor,
            onError = onErrorColor
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primaryContainer,
            onPrimaryContainer = primary,
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = secondary,
            tertiary = tertiary,
            onTertiary = Color.White,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = tertiary,
            background = canvas,
            onBackground = ink,
            surface = card,
            onSurface = ink,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = muted,
            surfaceContainerLowest = LumaPorcelainContainerLowest,
            surfaceContainerLow = LumaPorcelainContainerLow,
            surfaceContainer = LumaPorcelainContainerDefault,
            surfaceContainerHigh = LumaPorcelainContainerHigh,
            surfaceContainerHighest = LumaPorcelainContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            error = errorColor,
            onError = onErrorColor
        )
    }

    val extended = LumaExtendedColors(
        isDark = isDark,
        bgTop = canvas,
        bgMid = canvas,
        bgBottom = canvas,
        cardBg = card,
        cardSoftBg = if (isDark) LumaObsidianContainerLow else LumaPorcelainContainerLow,
        cardBorder = outline.copy(alpha = 0.85f),
        divider = outline.copy(alpha = 0.55f),
        heroSageBg = card,
        sleepCardBg = card,
        quoteCardBg = card,
        stoneButtonBg = surfaceVariant,
        success = LumaEmerald,
        warning = LumaWarmOrange,
        danger = errorColor,
        starGold = LumaPrecisionAmber,
        dustyBlue = if (isDark) Color(0xFF60A5FA) else LumaRoyalBlue,
        mutedOrange = if (isDark) Color(0xFFFB923C) else LumaWarmOrange,
        subtleLavender = if (isDark) LumaLavender else LumaViolet,
        teal = if (isDark) Color(0xFF2DD4BF) else LumaPrecisionTeal,
        coral = if (isDark) Color(0xFFFB7185) else LumaPrecisionCoral,
        softPink = if (isDark) Color(0xFFF472B6) else LumaSoftPink,
        neutralGrey = LumaNeutralGrey
    )

    val systemReducedMotion = rememberSystemReducedMotion()
    val baseDensity = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val screenAutoFactor = if (autoFontScaling) {
        when {
            screenWidthDp < 350 -> 0.94f
            screenWidthDp >= 600 -> 1.07f
            screenWidthDp >= 430 -> 1.03f
            else -> 1.00f
        }
    } else 1.0f
    val appliedDensity = if (autoFontScaling) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale.coerceIn(0.85f, 1.45f)
        )
    } else {
        Density(density = baseDensity.density, fontScale = 1.0f)
    }
    val effectiveScale = (fontScaleMultiplier.coerceIn(0.75f, 1.50f) * screenAutoFactor).coerceIn(0.72f, 1.60f)

    CompositionLocalProvider(
        LocalDensity provides appliedDensity,
        LocalLumaColors provides extended,
        LocalReducedMotion provides (systemReducedMotion || reducedMotionOverride),
        LocalContentColor provides ink
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = lumaTypography(effectiveScale, fontStylePreset),
            shapes = LumaShapes,
            content = content
        )
    }
}
