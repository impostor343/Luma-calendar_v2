package io.github.impostor343.luma.domain

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Biotech
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector

data class SubjectIconOption(
    val key: String,
    val label: String,
    val icon: ImageVector?,
    val widgetGlyph: String
)

/**
 * Shared visual catalog for Subject icons, background/accent colors, and icon/text colors.
 * Used consistently across Subject Editor, College Cards, Subject Study Vault, and Subjects Grid Widget.
 */
object SubjectVisuals {

    val iconOptions: List<SubjectIconOption> = listOf(
        SubjectIconOption(key = "", label = "Initials", icon = null, widgetGlyph = ""),
        SubjectIconOption(key = "book", label = "Book", icon = Icons.Rounded.AutoStories, widgetGlyph = "BK"),
        SubjectIconOption(key = "code", label = "Code", icon = Icons.Rounded.Code, widgetGlyph = "</>"),
        SubjectIconOption(key = "cpu", label = "Systems", icon = Icons.Rounded.Memory, widgetGlyph = "CPU"),
        SubjectIconOption(key = "database", label = "Data", icon = Icons.Rounded.Storage, widgetGlyph = "DB"),
        SubjectIconOption(key = "network", label = "Network", icon = Icons.Rounded.Hub, widgetGlyph = "NET"),
        SubjectIconOption(key = "math", label = "Math", icon = Icons.Rounded.Functions, widgetGlyph = "∑"),
        SubjectIconOption(key = "calc", label = "Calc", icon = Icons.Rounded.Calculate, widgetGlyph = "±"),
        SubjectIconOption(key = "science", label = "Science", icon = Icons.Rounded.Science, widgetGlyph = "SCI"),
        SubjectIconOption(key = "lab", label = "Bio/Lab", icon = Icons.Rounded.Biotech, widgetGlyph = "LAB"),
        SubjectIconOption(key = "bolt", label = "Electric", icon = Icons.Rounded.Bolt, widgetGlyph = "⚡"),
        SubjectIconOption(key = "design", label = "Design", icon = Icons.Rounded.Brush, widgetGlyph = "UI"),
        SubjectIconOption(key = "globe", label = "Theory", icon = Icons.Rounded.Public, widgetGlyph = "GLB")
    )

    val backgroundPaletteHex: List<String> = listOf(
        "#2563EB", // Royal Cobalt
        "#0D9488", // Ocean Teal
        "#7C3AED", // Deep Violet
        "#DB2777", // Berry Rose
        "#D97706", // Warm Amber
        "#059669", // Emerald Sage
        "#DC2626", // Crimson
        "#4F46E5", // Midnight Indigo
        "#0284C7", // Cerulean Sky
        "#B45309", // Terracotta Copper
        "#334155", // Architectural Slate
        "#1E293B"  // Obsidian Ink
    )

    /** Empty string = Auto contrast (white on dark backgrounds, dark ink on light backgrounds). */
    val iconColorPaletteHex: List<Pair<String, String>> = listOf(
        "" to "Auto",
        "#FFFFFF" to "White",
        "#111318" to "Ink",
        "#FEF08A" to "Soft Gold",
        "#BAE6FD" to "Ice Blue",
        "#BBF7D0" to "Mint",
        "#FBCFE8" to "Blush",
        "#DDD6FE" to "Lavender"
    )

    fun optionForKey(key: String?): SubjectIconOption {
        val clean = key?.trim()?.lowercase().orEmpty()
        return iconOptions.firstOrNull { it.key == clean } ?: iconOptions.first()
    }

    fun parseColorOrDefault(hex: String?, fallback: Color = Color(0xFF2563EB)): Color {
        if (hex.isNullOrBlank()) return fallback
        return runCatching {
            val cleaned = hex.trim().removePrefix("#")
            val parsed = cleaned.toLong(16)
            when (cleaned.length) {
                6 -> Color((0xFF000000L or parsed).toInt())
                8 -> Color(parsed.toInt())
                else -> fallback
            }
        }.getOrDefault(fallback)
    }

    fun resolveIconTint(iconColorHex: String?, backgroundColor: Color): Color {
        if (!iconColorHex.isNullOrBlank()) {
            return parseColorOrDefault(iconColorHex, Color.White)
        }
        return if (backgroundColor.luminance() > 0.56f) Color(0xFF111318) else Color.White
    }

    fun resolveIconArgb(iconColorHex: String?, bgArgb: Int): Int {
        if (!iconColorHex.isNullOrBlank()) {
            val parsed = runCatching { android.graphics.Color.parseColor(iconColorHex.trim()) }.getOrNull()
            if (parsed != null) return parsed
        }
        val r = android.graphics.Color.red(bgArgb) / 255.0
        val g = android.graphics.Color.green(bgArgb) / 255.0
        val b = android.graphics.Color.blue(bgArgb) / 255.0
        val lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return if (lum > 0.58) 0xFF111318.toInt() else 0xFFFFFFFF.toInt()
    }
}
