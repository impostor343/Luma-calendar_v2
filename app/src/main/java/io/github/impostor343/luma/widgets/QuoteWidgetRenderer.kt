package io.github.impostor343.luma.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Curated multi-color gradient blends for the transparent wallpaper Quotes Widget.
 * Each palette blends 3-4 harmonious hues diagonally across the quote text and provides
 * a deep tinted outline accent so letters stay razor-sharp over any wallpaper.
 */
enum class QuoteBlendPalette(
    val key: String,
    val label: String,
    val colors: IntArray,
    val darkOutline: Int
) {
    SUNSET_SILK(
        key = "sunset_silk",
        label = "Sunset Silk",
        colors = intArrayOf(
            Color.parseColor("#FFF4D9"),
            Color.parseColor("#FFB48A"),
            Color.parseColor("#F472B6"),
            Color.parseColor("#C084FC")
        ),
        darkOutline = Color.parseColor("#EB2A102B")
    ),
    AURORA_MINT(
        key = "aurora_mint",
        label = "Aurora Mint",
        colors = intArrayOf(
            Color.parseColor("#E0F2FE"),
            Color.parseColor("#7DD3FC"),
            Color.parseColor("#6EE7B7"),
            Color.parseColor("#C4B5FD")
        ),
        darkOutline = Color.parseColor("#EB0B2530")
    ),
    GOLDEN_HOUR(
        key = "golden_hour",
        label = "Golden Hour",
        colors = intArrayOf(
            Color.parseColor("#FFFBEB"),
            Color.parseColor("#FDE047"),
            Color.parseColor("#FB923C"),
            Color.parseColor("#FB7185")
        ),
        darkOutline = Color.parseColor("#EB34160A")
    ),
    CYBER_LILAC(
        key = "cyber_lilac",
        label = "Cyber Lilac",
        colors = intArrayOf(
            Color.parseColor("#F5D0FE"),
            Color.parseColor("#C084FC"),
            Color.parseColor("#818CF8"),
            Color.parseColor("#38BDF8")
        ),
        darkOutline = Color.parseColor("#EB17113A")
    ),
    SAKURA_CREAM(
        key = "sakura_cream",
        label = "Sakura Cream",
        colors = intArrayOf(
            Color.parseColor("#FFFFFF"),
            Color.parseColor("#FBCFE8"),
            Color.parseColor("#F472B6"),
            Color.parseColor("#DDD6FE")
        ),
        darkOutline = Color.parseColor("#EB331228")
    ),
    OCEAN_GLASS(
        key = "ocean_glass",
        label = "Ocean Glass",
        colors = intArrayOf(
            Color.parseColor("#ECFEFF"),
            Color.parseColor("#67E8F9"),
            Color.parseColor("#60A5FA"),
            Color.parseColor("#A5B4FC")
        ),
        darkOutline = Color.parseColor("#EB0B1C38")
    ),
    EMBER_GOLD(
        key = "ember_gold",
        label = "Ember Gold",
        colors = intArrayOf(
            Color.parseColor("#FEF3C7"),
            Color.parseColor("#FBBF24"),
            Color.parseColor("#F97316"),
            Color.parseColor("#E11D48")
        ),
        darkOutline = Color.parseColor("#EB2F0A0F")
    ),
    PURE_IVORY(
        key = "pure_ivory",
        label = "Pure Ivory",
        colors = intArrayOf(
            Color.parseColor("#FFFFFF"),
            Color.parseColor("#F8FAFC"),
            Color.parseColor("#E2E8F0")
        ),
        darkOutline = Color.parseColor("#EB111827")
    ),
    NEON_MINT(
        key = "neon_mint",
        label = "Neon Mint",
        colors = intArrayOf(
            Color.parseColor("#ECFEFF"),
            Color.parseColor("#34D399"),
            Color.parseColor("#2DD4BF"),
            Color.parseColor("#38BDF8")
        ),
        darkOutline = Color.parseColor("#EB062E2A")
    ),
    ROYAL_VIOLET(
        key = "royal_violet",
        label = "Royal Violet",
        colors = intArrayOf(
            Color.parseColor("#EDE9FE"),
            Color.parseColor("#A78BFA"),
            Color.parseColor("#C084FC"),
            Color.parseColor("#F472B6")
        ),
        darkOutline = Color.parseColor("#EB1E0B3D")
    ),
    ROSE_GOLD(
        key = "rose_gold",
        label = "Rose Gold",
        colors = intArrayOf(
            Color.parseColor("#FFF7ED"),
            Color.parseColor("#FDBA74"),
            Color.parseColor("#FDA4AF"),
            Color.parseColor("#F9A8D4")
        ),
        darkOutline = Color.parseColor("#EB381220")
    ),
    CRIMSON_DUSK(
        key = "crimson_dusk",
        label = "Crimson Dusk",
        colors = intArrayOf(
            Color.parseColor("#FFE4E6"),
            Color.parseColor("#FB7185"),
            Color.parseColor("#F43F5E"),
            Color.parseColor("#A855F7")
        ),
        darkOutline = Color.parseColor("#EB2D081B")
    ),
    MATCHA_CREAM(
        key = "matcha_cream",
        label = "Matcha Cream",
        colors = intArrayOf(
            Color.parseColor("#F7FEE7"),
            Color.parseColor("#BEF264"),
            Color.parseColor("#86EFAC"),
            Color.parseColor("#34D399")
        ),
        darkOutline = Color.parseColor("#EB0E2B18")
    ),
    MIDNIGHT_GOLD(
        key = "midnight_gold",
        label = "Midnight Gold",
        colors = intArrayOf(
            Color.parseColor("#FEF9C3"),
            Color.parseColor("#FACC15"),
            Color.parseColor("#F59E0B"),
            Color.parseColor("#FB923C")
        ),
        darkOutline = Color.parseColor("#EB241505")
    ),
    ARCTIC_ICE(
        key = "arctic_ice",
        label = "Arctic Ice",
        colors = intArrayOf(
            Color.parseColor("#FFFFFF"),
            Color.parseColor("#E0F2FE"),
            Color.parseColor("#93C5FD"),
            Color.parseColor("#60A5FA")
        ),
        darkOutline = Color.parseColor("#EB0A1D3D")
    ),
    PEACH_BLOSSOM(
        key = "peach_blossom",
        label = "Peach Blossom",
        colors = intArrayOf(
            Color.parseColor("#FFF1F2"),
            Color.parseColor("#FDBA74"),
            Color.parseColor("#FB7185"),
            Color.parseColor("#FDE047")
        ),
        darkOutline = Color.parseColor("#EB381119")
    ),
    ELECTRIC_CYAN(
        key = "electric_cyan",
        label = "Electric Cyan",
        colors = intArrayOf(
            Color.parseColor("#CFFAFE"),
            Color.parseColor("#22D3EE"),
            Color.parseColor("#38BDF8"),
            Color.parseColor("#818CF8")
        ),
        darkOutline = Color.parseColor("#EB08203E")
    ),
    AMETHYST_TEAL(
        key = "amethyst_teal",
        label = "Amethyst Teal",
        colors = intArrayOf(
            Color.parseColor("#A5F3FC"),
            Color.parseColor("#67E8F9"),
            Color.parseColor("#C084FC"),
            Color.parseColor("#E879F9")
        ),
        darkOutline = Color.parseColor("#EB1D0D36")
    );

    companion object {
        fun fromKey(key: String?): QuoteBlendPalette =
            entries.firstOrNull { it.key == key } ?: SUNSET_SILK
    }
}

enum class QuoteOutlineStyle(val key: String, val label: String) {
    DARK("dark", "Dark Ink"),
    TINTED("tinted", "Blend Ink"),
    LIGHT("light", "Frost Light"),
    BOLD_INK("bold_ink", "Bold Ink");

    companion object {
        fun fromKey(key: String?): QuoteOutlineStyle =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

enum class QuoteLayoutStyle(val key: String, val label: String) {
    STAGGERED("staggered", "Poetic Stagger"),
    CENTERED("centered", "Centered"),
    LEFT_EDITORIAL("editorial", "Editorial Left");

    companion object {
        fun fromKey(key: String?): QuoteLayoutStyle =
            entries.firstOrNull { it.key == key } ?: STAGGERED
    }
}

enum class QuoteFontStyle(val key: String, val label: String) {
    POETIC_SERIF("poetic_serif", "Poetic Serif"),
    BOLD_DISPLAY("bold_display", "Bold Display"),
    CALM_ITALIC("calm_italic", "Calm Italic");

    companion object {
        fun fromKey(key: String?): QuoteFontStyle =
            entries.firstOrNull { it.key == key } ?: POETIC_SERIF
    }
}

enum class QuoteTextSize(val key: String, val label: String, val baseSp: Float, val minSp: Float) {
    EXTRA_SMALL("xs", "XS", 19f, 12f),
    SMALL("small", "Small", 23f, 13f),
    MEDIUM("medium", "Medium", 27f, 15f),
    LARGE("large", "Large", 33f, 17f),
    EXTRA_LARGE("xl", "XL", 40f, 19f),
    JUMBO("jumbo", "Jumbo", 48f, 22f);

    companion object {
        fun fromKey(key: String?): QuoteTextSize =
            entries.firstOrNull { it.key == key } ?: LARGE
    }
}

data class QuoteWidgetStyle(
    val palette: QuoteBlendPalette = QuoteBlendPalette.SUNSET_SILK,
    val outline: QuoteOutlineStyle = QuoteOutlineStyle.DARK,
    val layout: QuoteLayoutStyle = QuoteLayoutStyle.STAGGERED,
    val font: QuoteFontStyle = QuoteFontStyle.POETIC_SERIF,
    val textSize: QuoteTextSize = QuoteTextSize.LARGE,
    val textScale: Float = 1.0f,
    val lineSpacingScale: Float = 1.0f,
    val outlineWidthScale: Float = 1.0f,
    val useCustomBlend: Boolean = false,
    val customStartColor: Int = 0xFFFFF4D9.toInt(),
    val customEndColor: Int = 0xFFC084FC.toInt(),
    val tapAction: String = TAP_SHUFFLE
) {
    companion object {
        const val TAP_SHUFFLE = "shuffle"
        const val TAP_HOME = "home"
    }
}

/**
 * Pure Kotlin poetic formatter + high-DPI transparent Bitmap renderer for the Quotes Widget.
 *
 * Uses two-pass stroked text + diagonal multi-color LinearGradient fill + soft ambient shadow
 * on an ARGB_8888 transparent canvas so quotes float gracefully on any home-screen wallpaper
 * without ever dissolving into busy light or dark backgrounds.
 */
object QuoteWidgetRenderer {

    private const val PREFS_NAME = "luma_quote_widget_prefs"
    private const val KEY_PALETTE = "quote_palette"
    private const val KEY_OUTLINE = "quote_outline"
    private const val KEY_LAYOUT = "quote_layout"
    private const val KEY_FONT = "quote_font"
    private const val KEY_TEXT_SIZE = "quote_text_size"
    private const val KEY_TEXT_SCALE = "quote_text_scale"
    private const val KEY_LINE_SPACING_SCALE = "quote_line_spacing_scale"
    private const val KEY_OUTLINE_WIDTH_SCALE = "quote_outline_width_scale"
    private const val KEY_USE_CUSTOM_BLEND = "quote_use_custom_blend"
    private const val KEY_CUSTOM_START_COLOR = "quote_custom_start_color"
    private const val KEY_CUSTOM_END_COLOR = "quote_custom_end_color"
    private const val KEY_TAP_ACTION = "quote_tap_action"
    private const val KEY_CURRENT_TEXT = "quote_current_text"
    private const val KEY_CURRENT_DAY = "quote_current_day"

    val CUSTOM_COLOR_SWATCHES: List<Pair<String, Int>> = listOf(
        "Ivory" to 0xFFFFFFFF.toInt(),
        "Cream" to 0xFFFEF3C7.toInt(),
        "Sun" to 0xFFFDE047.toInt(),
        "Amber" to 0xFFFB923C.toInt(),
        "Coral" to 0xFFFB7185.toInt(),
        "Rose" to 0xFFF472B6.toInt(),
        "Fuchsia" to 0xFFE879F9.toInt(),
        "Violet" to 0xFFC084FC.toInt(),
        "Indigo" to 0xFF818CF8.toInt(),
        "Sky" to 0xFF60A5FA.toInt(),
        "Cyan" to 0xFF22D3EE.toInt(),
        "Teal" to 0xFF2DD4BF.toInt(),
        "Mint" to 0xFF6EE7B7.toInt(),
        "Lime" to 0xFFBEF264.toInt(),
        "Crimson" to 0xFFF43F5E.toInt(),
        "Charcoal" to 0xFF1E293B.toInt()
    )

    private val PIVOT_WORDS = setOf("yet", "but", "still", "though", "although", "however", "until", "unless")
    private val WEAK_LINE_ENDERS = setOf(
        "a", "an", "the", "to", "of", "in", "on", "at", "by", "for", "with",
        "my", "your", "our", "his", "her", "its", "their", "this", "that", "as", "or"
    )
    private val WEAK_EMPHASIS_WORDS = setOf(
        "a", "an", "the", "to", "of", "in", "on", "at", "is", "it", "be", "am", "are", "was",
        "were", "me", "my", "we", "us", "so", "or", "as", "by", "if", "do", "up", "no", "too", "now"
    )

    fun loadStyle(context: Context): QuoteWidgetStyle {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return QuoteWidgetStyle(
            palette = QuoteBlendPalette.fromKey(prefs.getString(KEY_PALETTE, null)),
            outline = QuoteOutlineStyle.fromKey(prefs.getString(KEY_OUTLINE, null)),
            layout = QuoteLayoutStyle.fromKey(prefs.getString(KEY_LAYOUT, null)),
            font = QuoteFontStyle.fromKey(prefs.getString(KEY_FONT, null)),
            textSize = QuoteTextSize.fromKey(prefs.getString(KEY_TEXT_SIZE, null)),
            textScale = prefs.getFloat(KEY_TEXT_SCALE, 1.0f).coerceIn(0.60f, 1.80f),
            lineSpacingScale = prefs.getFloat(KEY_LINE_SPACING_SCALE, 1.0f).coerceIn(0.85f, 1.45f),
            outlineWidthScale = prefs.getFloat(KEY_OUTLINE_WIDTH_SCALE, 1.0f).coerceIn(0.60f, 1.80f),
            useCustomBlend = prefs.getBoolean(KEY_USE_CUSTOM_BLEND, false),
            customStartColor = prefs.getInt(KEY_CUSTOM_START_COLOR, Color.parseColor("#FFF4D9")),
            customEndColor = prefs.getInt(KEY_CUSTOM_END_COLOR, Color.parseColor("#C084FC")),
            tapAction = prefs.getString(KEY_TAP_ACTION, QuoteWidgetStyle.TAP_SHUFFLE) ?: QuoteWidgetStyle.TAP_SHUFFLE
        )
    }

    fun saveStyle(context: Context, style: QuoteWidgetStyle) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PALETTE, style.palette.key)
            .putString(KEY_OUTLINE, style.outline.key)
            .putString(KEY_LAYOUT, style.layout.key)
            .putString(KEY_FONT, style.font.key)
            .putString(KEY_TEXT_SIZE, style.textSize.key)
            .putFloat(KEY_TEXT_SCALE, style.textScale.coerceIn(0.60f, 1.80f))
            .putFloat(KEY_LINE_SPACING_SCALE, style.lineSpacingScale.coerceIn(0.85f, 1.45f))
            .putFloat(KEY_OUTLINE_WIDTH_SCALE, style.outlineWidthScale.coerceIn(0.60f, 1.80f))
            .putBoolean(KEY_USE_CUSTOM_BLEND, style.useCustomBlend)
            .putInt(KEY_CUSTOM_START_COLOR, style.customStartColor)
            .putInt(KEY_CUSTOM_END_COLOR, style.customEndColor)
            .putString(KEY_TAP_ACTION, style.tapAction)
            .apply()
    }

    fun loadSavedQuote(context: Context): Pair<String?, String?> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return Pair(
            prefs.getString(KEY_CURRENT_TEXT, null),
            prefs.getString(KEY_CURRENT_DAY, null)
        )
    }

    fun saveCurrentQuote(context: Context, text: String, dayIso: String) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_CURRENT_TEXT, text)
            .putString(KEY_CURRENT_DAY, dayIso)
            .apply()
    }

    /**
     * Breaks a quote into spacious, rhythmic poetic lines.
     *
     * - If the user already included explicit newline breaks, those lines are honored verbatim.
     * - Otherwise breaks along natural clauses & poetic pivot words ("yet", "but", "still")
     *   and elevates punchy clause-ending words onto their own spacious line so quotes like
     *   "The world is cruel, yet it's also beautiful" naturally read:
     *     The world is
     *           Cruel
     *     Yet it's also
     *     Beautiful
     */
    fun formatPoeticLines(rawText: String): List<String> {
        val trimmed = rawText.trim().trim('"', '“', '”')
        if (trimmed.isEmpty()) return listOf("Stay steady")

        // Honor explicit manual line breaks written by the user in Customize -> My Lines
        if (trimmed.contains('\n')) {
            val manual = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (manual.isNotEmpty()) return manual
        }

        val collapsed = trimmed.replace(Regex("\\s+"), " ")
        val clauses = splitIntoClauses(collapsed)
        val lines = mutableListOf<String>()

        for (clause in clauses) {
            lines.addAll(breakClausePoetically(clause))
        }

        val cleaned = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return listOf(collapsed)

        return cleaned.mapIndexed { idx, line ->
            val wordCount = line.split(' ').count { it.isNotBlank() }
            if (idx == 0 || wordCount == 1 || startsWithPivot(line)) {
                capitalizeLeadingLetter(line)
            } else {
                line
            }
        }
    }

    private fun splitIntoClauses(text: String): List<String> {
        // Split on clause separators: comma, semicolon, em/en dash, colon, or mid-sentence sentence breaks.
        val rawSegments = text
            .split(Regex("(?:,|;|\\s+[—–-]\\s+|:\\s+|(?<=[.!?])\\s+)"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val refined = mutableListOf<String>()
        for (seg in rawSegments) {
            val words = seg.split(' ').filter { it.isNotBlank() }
            if (words.size >= 4) {
                val pivotIdx = words.indexOfFirstIndexed { i, w ->
                    i in 2 until (words.size - 1) && w.lowercase().trimEnd(',', '.', ';', '!', '?') in PIVOT_WORDS
                }
                if (pivotIdx != -1) {
                    refined.add(words.subList(0, pivotIdx).joinToString(" "))
                    refined.add(words.subList(pivotIdx, words.size).joinToString(" "))
                } else {
                    refined.add(seg)
                }
            } else {
                refined.add(seg)
            }
        }
        return refined
    }

    private fun breakClausePoetically(clause: String): List<String> {
        val words = clause.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        if (words.size <= 2) {
            return if (clause.length <= 16) listOf(clause) else words
        }

        // Poetic cadence rule: for 3-5 word clauses ending on an expressive word
        // (e.g. "The world is cruel" -> "The world is" / "Cruel"),
        // lift the final word onto its own breathing line.
        if (words.size in 3..5) {
            val prefix = words.dropLast(1).joinToString(" ")
            val lastWord = words.last()
            val cleanLast = lastWord.lowercase().trim('.', '!', '?', ',', ';', ':', '"', '\'')
            val prefixEndsWeak = words[words.size - 2].lowercase() in WEAK_LINE_ENDERS
            if (prefix.length <= 16 &&
                cleanLast.length >= 4 &&
                cleanLast !in WEAK_EMPHASIS_WORDS &&
                !prefixEndsWeak
            ) {
                return listOf(prefix, lastWord)
            }
        }

        if (clause.length <= 15 && words.size <= 3) {
            return listOf(clause)
        }

        // General spacious wrap: 2-3 words / ~14-18 chars per line, avoiding weak dangling articles
        val out = mutableListOf<String>()
        var current = mutableListOf<String>()
        var currentLen = 0
        val targetChars = if (clause.length > 52) 20 else 16

        for (i in words.indices) {
            val word = words[i]
            val projected = if (current.isEmpty()) word.length else currentLen + 1 + word.length
            val remaining = words.size - i

            val shouldBreakBefore = current.isNotEmpty() && (
                (projected > targetChars && current.size >= 2) ||
                    (current.size >= 3 && projected > 13 && remaining >= 2)
                )

            if (shouldBreakBefore) {
                // Avoid stranding a weak article/preposition at the end of the line
                if (current.size >= 2 && current.last().lowercase() in WEAK_LINE_ENDERS) {
                    val carried = current.removeAt(current.lastIndex)
                    out.add(current.joinToString(" "))
                    current = mutableListOf(carried, word)
                    currentLen = carried.length + 1 + word.length
                } else {
                    out.add(current.joinToString(" "))
                    current = mutableListOf(word)
                    currentLen = word.length
                }
            } else {
                current.add(word)
                currentLen = projected
            }
        }
        if (current.isNotEmpty()) {
            out.add(current.joinToString(" "))
        }
        return out
    }

    private fun startsWithPivot(line: String): Boolean {
        val first = line.substringBefore(' ').lowercase().trim('.', ',', '!', '?')
        return first in PIVOT_WORDS
    }

    private fun capitalizeLeadingLetter(line: String): String {
        val idx = line.indexOfFirst { it.isLetter() }
        if (idx < 0) return line
        val ch = line[idx]
        if (ch.isUpperCase()) return line
        return line.substring(0, idx) + ch.uppercaseChar() + line.substring(idx + 1)
    }

    private inline fun <T> List<T>.indexOfFirstIndexed(predicate: (Int, T) -> Boolean): Int {
        for (i in indices) {
            if (predicate(i, this[i])) return i
        }
        return -1
    }

    /**
     * Renders pure quote lines onto a transparent high-DPI ARGB_8888 Bitmap with crisp outline,
     * soft ambient shadow, multi-color gradient blend, and spacious poetic layout.
     */
    fun renderQuoteBitmap(
        quoteText: String,
        style: QuoteWidgetStyle,
        widthPx: Int,
        heightPx: Int,
        density: Float
    ): Bitmap {
        val safeW = widthPx.coerceIn(220, 1440)
        val safeH = heightPx.coerceIn(130, 1440)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val lines = formatPoeticLines(quoteText)

        val padX = max(14f * density, safeW * 0.065f)
        val padY = max(12f * density, safeH * 0.08f)
        val availW = (safeW - padX * 2f).coerceAtLeast(80f)
        val availH = (safeH - padY * 2f).coerceAtLeast(60f)

        // Identify single-word poetic emphasis lines when there are multiple lines
        val isEmphasisLine = BooleanArray(lines.size) { i ->
            lines.size >= 2 &&
                lines[i].trim().split(' ').count { it.isNotBlank() } == 1 &&
                lines[i].length in 3..14
        }

        // Start generous and scale smoothly until the whole poem fits with comfortable breathing room
        val scaleForArea = ((min(safeW, safeH) / density) / 145f).coerceIn(0.85f, 1.45f)
        val userScale = style.textScale.coerceIn(0.60f, 1.80f)
        var textSizePx = (style.textSize.baseSp * userScale * scaleForArea * density).coerceAtMost(availH * 0.44f)
        val minTextSizePx = (style.textSize.minSp * min(userScale, 1.0f) * density).coerceAtLeast(10f * density)

        val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val baseStrokeFactor = when (style.outline) {
            QuoteOutlineStyle.BOLD_INK -> 0.175f
            else -> 0.125f
        }
        val strokeFactor = (baseStrokeFactor * style.outlineWidthScale.coerceIn(0.60f, 1.80f)).coerceIn(0.06f, 0.28f)

        // Fit loop: ensure widest line (plus stroke & poetic stagger headroom) and total height fit cleanly
        var lineMetrics = emptyList<LineDrawSpec>()
        var totalBlockHeight = 0f

        repeat(24) {
            val specs = buildLineSpecs(
                lines = lines,
                isEmphasisLine = isEmphasisLine,
                baseTextSizePx = textSizePx,
                style = style,
                paint = measurePaint
            )
            val strokePad = textSizePx * strokeFactor * 2.2f
            val staggerReserve = if (style.layout == QuoteLayoutStyle.STAGGERED && lines.size >= 2) {
                availW * 0.14f
            } else {
                0f
            }
            val maxLineW = (specs.maxOfOrNull { it.width } ?: 0f) + strokePad
            val blockH = specs.sumOf { it.lineHeight.toDouble() }.toFloat() + strokePad

            lineMetrics = specs
            totalBlockHeight = blockH

            val fitsWidth = maxLineW <= (availW - staggerReserve) || (maxLineW <= availW && textSizePx <= minTextSizePx * 1.15f)
            val fitsHeight = blockH <= availH
            if (fitsWidth && fitsHeight) {
                return@repeat
            }
            if (textSizePx <= minTextSizePx) {
                return@repeat
            }
            textSizePx = (textSizePx * 0.91f).coerceAtLeast(minTextSizePx)
        }

        // Compute vertical anchor (centered smoothly in transparent frame)
        val startY = ((safeH - totalBlockHeight) / 2f).coerceAtLeast(padY * 0.6f)

        // Compute horizontal x positions for each line
        val staggerRatios = floatArrayOf(0.06f, 0.52f, 0.10f, 0.24f, 0.44f, 0.14f)
        val positioned = mutableListOf<PositionedLine>()
        var cursorY = startY

        for (i in lineMetrics.indices) {
            val spec = lineMetrics[i]
            val slack = (availW - spec.width).coerceAtLeast(0f)
            val x = when (style.layout) {
                QuoteLayoutStyle.CENTERED -> padX + slack * 0.5f
                QuoteLayoutStyle.LEFT_EDITORIAL -> padX + if (spec.isEmphasis) min(slack * 0.06f, 10f * density) else 0f
                QuoteLayoutStyle.STAGGERED -> {
                    val baseRatio = staggerRatios[i % staggerRatios.size]
                    // Give single-word emphasis lines a graceful poetic drift unless it's the final anchor line
                    val ratio = when {
                        spec.isEmphasis && i == 1 -> 0.52f
                        spec.isEmphasis && i == lineMetrics.lastIndex -> 0.14f
                        spec.isEmphasis -> 0.42f
                        else -> baseRatio
                    }
                    padX + slack * ratio
                }
            }
            val baselineY = cursorY + spec.ascent
            positioned.add(PositionedLine(spec = spec, x = x, baselineY = baselineY))
            cursorY += spec.lineHeight
        }

        // Build diagonal multi-color LinearGradient spanning the whole quote block
        val blockLeft = positioned.minOfOrNull { it.x } ?: padX
        val blockRight = positioned.maxOfOrNull { it.x + it.spec.width } ?: (safeW - padX)
        val blockTop = startY
        val blockBottom = cursorY.coerceAtLeast(blockTop + 10f)

        val gradientColors = if (style.useCustomBlend) {
            intArrayOf(style.customStartColor, blendMidColor(style.customStartColor, style.customEndColor), style.customEndColor)
        } else {
            style.palette.colors
        }
        val shader = LinearGradient(
            blockLeft,
            blockTop,
            blockRight.coerceAtLeast(blockLeft + 40f),
            blockBottom,
            gradientColors,
            null,
            Shader.TileMode.CLAMP
        )

        val outlineColor = when (style.outline) {
            QuoteOutlineStyle.DARK -> Color.parseColor("#EE0B0E17")
            QuoteOutlineStyle.BOLD_INK -> Color.parseColor("#FA070910")
            QuoteOutlineStyle.TINTED -> if (style.useCustomBlend) darkenForOutline(style.customEndColor) else style.palette.darkOutline
            QuoteOutlineStyle.LIGHT -> Color.parseColor("#F4FFFFFF")
        }
        val shadowColor = when (style.outline) {
            QuoteOutlineStyle.LIGHT -> Color.parseColor("#AA0F172A")
            QuoteOutlineStyle.BOLD_INK -> Color.parseColor("#D9000000")
            else -> Color.parseColor("#B5000000")
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            strokeMiter = 4f
            color = outlineColor
            isSubpixelText = true
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            this.shader = shader
            isSubpixelText = true
        }

        // Two-pass render: Pass 1 crisp outline + soft shadow, Pass 2 lush multi-color gradient fill
        for (line in positioned) {
            val strokeW = (line.spec.textSize * strokeFactor).coerceAtLeast(2.4f * density)

            strokePaint.typeface = line.spec.typeface
            strokePaint.textSize = line.spec.textSize
            strokePaint.letterSpacing = line.spec.letterSpacing
            strokePaint.strokeWidth = strokeW
            strokePaint.setShadowLayer(
                strokeW * 1.15f,
                0f,
                strokeW * 0.38f,
                shadowColor
            )
            canvas.drawText(line.spec.text, line.x, line.baselineY, strokePaint)

            fillPaint.typeface = line.spec.typeface
            fillPaint.textSize = line.spec.textSize
            fillPaint.letterSpacing = line.spec.letterSpacing
            canvas.drawText(line.spec.text, line.x, line.baselineY, fillPaint)
        }

        return bitmap
    }

    private fun blendMidColor(c1: Int, c2: Int): Int {
        val r = (Color.red(c1) + Color.red(c2)) / 2
        val g = (Color.green(c1) + Color.green(c2)) / 2
        val b = (Color.blue(c1) + Color.blue(c2)) / 2
        return Color.argb(255, r, g, b)
    }

    private fun darkenForOutline(color: Int): Int {
        val r = (Color.red(color) * 0.24f).roundToInt().coerceIn(0, 255)
        val g = (Color.green(color) * 0.24f).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(color) * 0.24f).roundToInt().coerceIn(0, 255)
        return Color.argb(238, r, g, b)
    }

    private fun buildLineSpecs(
        lines: List<String>,
        isEmphasisLine: BooleanArray,
        baseTextSizePx: Float,
        style: QuoteWidgetStyle,
        paint: Paint
    ): List<LineDrawSpec> {
        val result = ArrayList<LineDrawSpec>(lines.size)
        val baseSpacing = if (lines.size <= 4) 1.30f else 1.22f
        val lineSpacingMultiplier = (baseSpacing * style.lineSpacingScale.coerceIn(0.85f, 1.45f)).coerceIn(1.02f, 1.90f)

        for (i in lines.indices) {
            val emphasis = isEmphasisLine[i]
            val size = if (emphasis) baseTextSizePx * 1.17f else baseTextSizePx
            val typeface = when (style.font) {
                QuoteFontStyle.POETIC_SERIF -> {
                    if (emphasis) Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
                    else Typeface.create(Typeface.SERIF, Typeface.BOLD)
                }
                QuoteFontStyle.BOLD_DISPLAY -> {
                    if (emphasis) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
                    else Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                QuoteFontStyle.CALM_ITALIC -> {
                    Typeface.create(Typeface.SERIF, if (emphasis) Typeface.BOLD_ITALIC else Typeface.ITALIC)
                }
            }
            val letterSpacing = if (emphasis) 0.045f else 0.025f

            paint.typeface = typeface
            paint.textSize = size
            paint.letterSpacing = letterSpacing
            val fm = paint.fontMetrics
            val width = paint.measureText(lines[i])
            val ascent = -fm.ascent
            val lineHeight = (fm.descent - fm.ascent) * lineSpacingMultiplier

            result.add(
                LineDrawSpec(
                    text = lines[i],
                    textSize = size,
                    typeface = typeface,
                    letterSpacing = letterSpacing,
                    width = width,
                    ascent = ascent,
                    lineHeight = lineHeight,
                    isEmphasis = emphasis
                )
            )
        }
        return result
    }

    private data class LineDrawSpec(
        val text: String,
        val textSize: Float,
        val typeface: Typeface,
        val letterSpacing: Float,
        val width: Float,
        val ascent: Float,
        val lineHeight: Float,
        val isEmphasis: Boolean
    )

    private data class PositionedLine(
        val spec: LineDrawSpec,
        val x: Float,
        val baselineY: Float
    )
}
