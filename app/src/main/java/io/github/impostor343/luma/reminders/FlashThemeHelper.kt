package io.github.impostor343.luma.reminders

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import io.github.impostor343.luma.data.model.AccentPreset
import io.github.impostor343.luma.data.model.ThemeMode
import io.github.impostor343.luma.data.prefs.LumaPreferences

data class LumaFlashPalette(
    val isDark: Boolean,
    val scrimArgb: Int,
    val cardBgArgb: Int,
    val cardSoftBgArgb: Int,
    val borderArgb: Int,
    val primaryTextArgb: Int,
    val secondaryTextArgb: Int,
    val accentArgb: Int,
    val onAccentArgb: Int,
    val accentSoftBgArgb: Int,
    val dangerArgb: Int
)

/**
 * Resolves LUMA's Architectural Porcelain / True OLED Obsidian palette + user's chosen accent color
 * for native Android views (FlashOverlayService, FlashPopupActivity) and system notifications.
 */
object FlashThemeHelper {

    fun resolve(context: Context): LumaFlashPalette {
        val prefs = LumaPreferences(context)
        val themeName = prefs.getWidgetPrefString("theme_mode", ThemeMode.SYSTEM.name)
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val isDark = when (ThemeMode.entries.firstOrNull { it.name == themeName } ?: ThemeMode.SYSTEM) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemDark
        }

        val accentName = prefs.getWidgetPrefString("accent_preset", AccentPreset.EUCALYPTUS.name)
        val accentHex = accentHexFor(accentName, isDark)
        val accentArgb = runCatching { Color.parseColor(accentHex) }.getOrDefault(
            if (isDark) Color.parseColor("#E84A5F") else Color.parseColor("#D62839")
        )
        val accentLum = 0.299 * Color.red(accentArgb) + 0.587 * Color.green(accentArgb) + 0.114 * Color.blue(accentArgb)
        val onAccent = if (accentLum > 175) Color.parseColor("#111318") else Color.WHITE
        val accentSoft = Color.argb(
            if (isDark) 42 else 26,
            Color.red(accentArgb),
            Color.green(accentArgb),
            Color.blue(accentArgb)
        )

        return if (isDark) {
            LumaFlashPalette(
                isDark = true,
                scrimArgb = Color.argb(232, 0, 0, 0),
                cardBgArgb = Color.parseColor("#111318"),
                cardSoftBgArgb = Color.parseColor("#1A1D24"),
                borderArgb = Color.parseColor("#2A2F3A"),
                primaryTextArgb = Color.parseColor("#F5F7FA"),
                secondaryTextArgb = Color.parseColor("#A1A8B5"),
                accentArgb = accentArgb,
                onAccentArgb = onAccent,
                accentSoftBgArgb = accentSoft,
                dangerArgb = Color.parseColor("#F87171")
            )
        } else {
            LumaFlashPalette(
                isDark = false,
                scrimArgb = Color.argb(185, 15, 23, 42),
                cardBgArgb = Color.parseColor("#FFFFFF"),
                cardSoftBgArgb = Color.parseColor("#F6F7F9"),
                borderArgb = Color.parseColor("#E3E6EC"),
                primaryTextArgb = Color.parseColor("#111318"),
                secondaryTextArgb = Color.parseColor("#5B6472"),
                accentArgb = accentArgb,
                onAccentArgb = onAccent,
                accentSoftBgArgb = accentSoft,
                dangerArgb = Color.parseColor("#DC2626")
            )
        }
    }

    private fun accentHexFor(presetName: String, isDark: Boolean): String = when (presetName) {
        "COBALT" -> if (isDark) "#60A5FA" else "#2563EB"
        "AMETHYST" -> if (isDark) "#A78BFA" else "#7C3AED"
        "TERRACOTTA" -> if (isDark) "#FB923C" else "#C2410C"
        "MOSS" -> if (isDark) "#4ADE80" else "#15803D"
        "AMBER" -> if (isDark) "#FBBF24" else "#B45309"
        "MIDNIGHT_INDIGO" -> if (isDark) "#818CF8" else "#4338CA"
        "OCEAN_TEAL" -> if (isDark) "#2DD4BF" else "#0F766E"
        "ROSE_QUARTZ" -> if (isDark) "#F472B6" else "#BE185D"
        "SLATE_COPPER" -> if (isDark) "#F59E0B" else "#9A3412"
        else -> if (isDark) "#F43F5E" else "#E11D48" // EUCALYPTUS / LUMA Crimson default
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun roundedDrawable(
        fillArgb: Int,
        cornerRadiusPx: Float,
        strokeArgb: Int? = null,
        strokeWidthPx: Int = 0
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fillArgb)
        cornerRadius = cornerRadiusPx
        if (strokeArgb != null && strokeWidthPx > 0) {
            setStroke(strokeWidthPx, strokeArgb)
        }
    }

    enum class ButtonStyle { PRIMARY, TONAL, OUTLINE }

    fun createMinimalButton(
        context: Context,
        palette: LumaFlashPalette,
        label: String,
        style: ButtonStyle,
        onClick: () -> Unit
    ): Button {
        val r = dp(context, 14).toFloat()
        val padH = dp(context, 14)
        val padV = dp(context, 11)
        val strokeW = dp(context, 1).coerceAtLeast(1)

        val bg = when (style) {
            ButtonStyle.PRIMARY -> roundedDrawable(palette.accentArgb, r)
            ButtonStyle.TONAL -> roundedDrawable(palette.accentSoftBgArgb, r, palette.accentArgb, strokeW)
            ButtonStyle.OUTLINE -> roundedDrawable(palette.cardSoftBgArgb, r, palette.borderArgb, strokeW)
        }
        val fg = when (style) {
            ButtonStyle.PRIMARY -> palette.onAccentArgb
            ButtonStyle.TONAL -> palette.accentArgb
            ButtonStyle.OUTLINE -> palette.primaryTextArgb
        }

        return Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(fg)
            background = bg
            stateListAnimator = null
            elevation = 0f
            minHeight = dp(context, 44)
            minimumHeight = dp(context, 44)
            setPadding(padH, padV, padH, padV)
            gravity = Gravity.CENTER
            setOnClickListener { onClick() }
        }
    }
}
