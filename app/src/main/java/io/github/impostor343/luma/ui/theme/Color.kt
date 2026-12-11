package io.github.impostor343.luma.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.impostor343.luma.data.model.AccentPreset
import io.github.impostor343.luma.data.model.EventCategory

// Architectural Minimalist — Light Mode ("Architectural Porcelain")
val LumaPorcelainCanvas = Color(0xFFF6F6F4)
val LumaPorcelainCard = Color(0xFFFFFFFF)
val LumaPorcelainSurfaceVariant = Color(0xFFEDEDEA)
val LumaPorcelainContainerLowest = Color(0xFFFFFFFF)
val LumaPorcelainContainerLow = Color(0xFFFBFBF9)
val LumaPorcelainContainerDefault = Color(0xFFF6F6F4)
val LumaPorcelainContainerHigh = Color(0xFFEDEDEA)
val LumaPorcelainContainerHighest = Color(0xFFE7E7E3)
val LumaPorcelainOutline = Color(0xFFE3E3DF)
val LumaPorcelainInk = Color(0xFF101216)
val LumaPorcelainMuted = Color(0xFF666B73)
val LumaPorcelainError = Color(0xFFEF4444)

// Architectural Minimalist — Dark Mode ("True Sleek Obsidian" — OLED-friendly)
val LumaObsidianCanvas = Color(0xFF090B0E)
val LumaObsidianCard = Color(0xFF12151B)
val LumaObsidianSurfaceVariant = Color(0xFF1B1F28)
val LumaObsidianContainerLowest = Color(0xFF090B0E)
val LumaObsidianContainerLow = Color(0xFF0E1015)
val LumaObsidianContainerDefault = Color(0xFF12151B)
val LumaObsidianContainerHigh = Color(0xFF1B1F28)
val LumaObsidianContainerHighest = Color(0xFF222733)
val LumaObsidianOutline = Color(0xFF262B36)
val LumaObsidianInk = Color(0xFFF5F6FA)
val LumaObsidianMuted = Color(0xFF939AA8)
val LumaObsidianError = Color(0xFFF87171)
val LumaObsidianOnError = Color(0xFF1F0909)

// Semantic Precision Accents (12 calibrated tokens)
val LumaEmerald = Color(0xFF10B981)
val LumaRoyalBlue = Color(0xFF3B82F6)
val LumaSkyBlue = Color(0xFF0EA5E9)
val LumaPrecisionTeal = Color(0xFF14B8A6)
val LumaViolet = Color(0xFF8B5CF6)
val LumaLavender = Color(0xFFA78BFA)
val LumaPrecisionCoral = Color(0xFFF46B55)
val LumaWarmOrange = Color(0xFFF59E0B)
val LumaSoftPink = Color(0xFFEC4899)
val LumaPrecisionAmber = Color(0xFFEAB308)
val LumaDangerRed = Color(0xFFEF4444)
val LumaNeutralGrey = Color(0xFF64748B)

// Backward-compatible Palette Aliases mapped cleanly to Architectural Porcelain & Obsidian
val LumaIvoryTop = LumaPorcelainCanvas
val LumaIvoryMid = LumaPorcelainCanvas
val LumaIvoryBottom = LumaPorcelainCanvas
val LumaPaperCard = LumaPorcelainCard
val LumaPaperSoft = LumaPorcelainSurfaceVariant
val LumaStoneBorder = LumaPorcelainOutline
val LumaStoneDivider = LumaPorcelainOutline.copy(alpha = 0.70f)
val LumaInkLight = LumaPorcelainInk
val LumaMutedLight = LumaPorcelainMuted

val LumaNightTop = LumaObsidianCanvas
val LumaNightMid = LumaObsidianCanvas
val LumaNightBottom = LumaObsidianCanvas
val LumaCardDark = LumaObsidianCard
val LumaCardSoftDark = LumaObsidianSurfaceVariant
val LumaBorderDark = LumaObsidianOutline
val LumaDividerDark = LumaObsidianOutline.copy(alpha = 0.65f)
val LumaInkDark = LumaObsidianInk
val LumaMutedDark = LumaObsidianMuted

val LumaForestGreen = Color(0xFF111815)
val LumaForestLight = Color(0xFF4ADE80)
val LumaSoftSage = Color(0xFFEDEDEA)
val LumaSleepBlue = Color(0xFFFBFBF9)
val LumaQuoteSand = Color(0xFFFBFBF9)
val LumaStoneButton = LumaPorcelainSurfaceVariant
val LumaHeroSageDark = LumaObsidianSurfaceVariant
val LumaSleepBlueDark = LumaObsidianContainerLow
val LumaQuoteSandDark = LumaObsidianContainerLow
val LumaStoneButtonDark = LumaObsidianSurfaceVariant

val LumaSkyTop = LumaPorcelainCanvas
val LumaMintMid = LumaPorcelainCanvas
val LumaCreamBottom = LumaPorcelainCanvas
val LumaCardLight = LumaPorcelainCard
val LumaCardSoftLight = LumaPorcelainSurfaceVariant
val LumaBorderLight = LumaPorcelainOutline

val LumaDustyBlue = LumaSkyBlue
val LumaMutedOrange = LumaWarmOrange
val LumaSubtleLavender = LumaViolet
val LumaStarGold = LumaPrecisionAmber
val LumaCobalt = LumaRoyalBlue
val LumaSage = LumaEmerald
val LumaTeal = LumaPrecisionTeal
val LumaPastelBlue = LumaSkyBlue
val LumaCoral = LumaPrecisionCoral
val LumaAmber = LumaWarmOrange

/**
 * Exact 8 Curated Architectural Accent Presets:
 * Light (Primary, Secondary, Tertiary) -> Dark (Primary, Secondary, Tertiary).
 */
fun refinedAccentTriple(preset: AccentPreset, isDark: Boolean): Triple<Color, Color, Color> = when (preset) {
    AccentPreset.EUCALYPTUS -> if (isDark) {
        Triple(Color(0xFF4ADE80), Color(0xFF38BDF8), Color(0xFFFB923C))
    } else {
        Triple(Color(0xFF111815), Color(0xFF0F766E), Color(0xFFE07A5F))
    }
    AccentPreset.ROYAL_BLUE -> if (isDark) {
        Triple(Color(0xFF60A5FA), Color(0xFF2DD4BF), Color(0xFFA78BFA))
    } else {
        Triple(Color(0xFF2563EB), Color(0xFF0D9488), Color(0xFF7C3AED))
    }
    AccentPreset.SKY_TEAL -> if (isDark) {
        Triple(Color(0xFF38BDF8), Color(0xFF2DD4BF), Color(0xFFFB7185))
    } else {
        Triple(Color(0xFF0284C7), Color(0xFF0D9488), Color(0xFFF43F5E))
    }
    AccentPreset.SOFT_LAVENDER -> if (isDark) {
        Triple(Color(0xFFA78BFA), Color(0xFF38BDF8), Color(0xFFF472B6))
    } else {
        Triple(Color(0xFF6D28D9), Color(0xFF0EA5E9), Color(0xFFEC4899))
    }
    AccentPreset.WARM_TERRACOTTA -> if (isDark) {
        Triple(Color(0xFFFB923C), Color(0xFF34D399), Color(0xFFFBBF24))
    } else {
        Triple(Color(0xFFC2410C), Color(0xFF0F766E), Color(0xFFD97706))
    }
    AccentPreset.CORAL_ROSE -> if (isDark) {
        Triple(Color(0xFFFB7185), Color(0xFF60A5FA), Color(0xFFFBBF24))
    } else {
        Triple(Color(0xFFE11D48), Color(0xFF2563EB), Color(0xFFD97706))
    }
    AccentPreset.COBALT_AMBER -> if (isDark) {
        Triple(Color(0xFF60A5FA), Color(0xFFFBBF24), Color(0xFF2DD4BF))
    } else {
        Triple(Color(0xFF1D4ED8), Color(0xFFD97706), Color(0xFF0D9488))
    }
    AccentPreset.PLUM_GOLD -> if (isDark) {
        Triple(Color(0xFFC084FC), Color(0xFFFACC15), Color(0xFF2DD4BF))
    } else {
        Triple(Color(0xFF7E22CE), Color(0xFFCA8A04), Color(0xFF0D9488))
    }
    AccentPreset.MIDNIGHT_INDIGO -> if (isDark) {
        Triple(Color(0xFF818CF8), Color(0xFF2DD4BF), Color(0xFFF472B6))
    } else {
        Triple(Color(0xFF3730A3), Color(0xFF0D9488), Color(0xFFDB2777))
    }
    AccentPreset.OCEAN_TEAL -> if (isDark) {
        Triple(Color(0xFF2DD4BF), Color(0xFF38BDF8), Color(0xFFFBBF24))
    } else {
        Triple(Color(0xFF0F766E), Color(0xFF0284C7), Color(0xFFD97706))
    }
    AccentPreset.ROSE_QUARTZ -> if (isDark) {
        Triple(Color(0xFFF472B6), Color(0xFFA78BFA), Color(0xFF38BDF8))
    } else {
        Triple(Color(0xFFBE185D), Color(0xFF6D28D9), Color(0xFF0284C7))
    }
    AccentPreset.SLATE_COPPER -> if (isDark) {
        Triple(Color(0xFF94A3B8), Color(0xFFF59E0B), Color(0xFF34D399))
    } else {
        Triple(Color(0xFF334155), Color(0xFFB45309), Color(0xFF0F766E))
    }
}

fun refinedAccentPair(preset: AccentPreset, isDark: Boolean): Pair<Color, Color> {
    val (p, s, _) = refinedAccentTriple(preset, isDark)
    return p to s
}

/**
 * Disciplined architectural tint pairs for the College Weekly Timetable cells.
 */
fun botanicalTimetableColors(index: Int, isDark: Boolean): Pair<Color, Color> {
    val accents = listOf(
        LumaEmerald,
        LumaRoyalBlue,
        LumaWarmOrange,
        LumaViolet,
        LumaPrecisionTeal,
        LumaPrecisionCoral
    )
    val safeIndex = ((index % accents.size) + accents.size) % accents.size
    val accent = accents[safeIndex]
    return if (isDark) {
        accent.copy(alpha = 0.16f) to accent
    } else {
        accent.copy(alpha = 0.11f) to accent
    }
}

fun parseHexColor(hex: String, fallback: Color = LumaSkyBlue): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(fallback)
}

fun categoryColor(categoryName: String, customColors: Map<String, String>): Color {
    val customHex = customColors[categoryName]?.ifBlank { null }
    if (customHex != null) return parseHexColor(customHex)
    return when (EventCategory.fromNameOrDefault(categoryName)) {
        EventCategory.WORKING_DAY -> LumaWarmOrange
        EventCategory.HOLIDAY -> LumaEmerald
        EventCategory.COLLEGE_LECTURE -> LumaRoyalBlue
        EventCategory.COLLEGE_EXAM -> LumaSkyBlue
        EventCategory.PERSONAL_TASK -> LumaPrecisionTeal
        EventCategory.MOVIE -> LumaViolet
        EventCategory.SERIES -> LumaSoftPink
        EventCategory.BOOK -> LumaEmerald
        EventCategory.READING -> LumaPrecisionTeal
        EventCategory.CUSTOM -> LumaNeutralGrey
        EventCategory.ASSIGNMENT -> LumaWarmOrange
        EventCategory.PROJECT -> LumaLavender
        EventCategory.DEADLINE -> LumaDangerRed
        EventCategory.REMINDER_COLLEGE -> LumaSkyBlue
        EventCategory.REMINDER_PERSONAL -> LumaViolet
        EventCategory.DIARY -> LumaPrecisionCoral
        EventCategory.BYTEWISE -> LumaEmerald
    }
}

fun readableOnColor(bg: Color): Color {
    val luminance = 0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue
    return if (luminance > 0.58f) LumaObsidianCanvas else Color.White
}
