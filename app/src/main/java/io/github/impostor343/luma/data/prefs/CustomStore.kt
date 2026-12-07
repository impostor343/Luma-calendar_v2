package io.github.impostor343.luma.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import io.github.impostor343.luma.data.model.CustomNames
import io.github.impostor343.luma.scoring.MascotRules
import io.github.impostor343.luma.scoring.MascotThresholds
import io.github.impostor343.luma.scoring.PointOverrides
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class CustomLine(val text: String, val speaker: String = "")

enum class QuoteMode(val label: String) {
    BUILT_IN("Built-in lines only"),
    BOTH("Built-in lines and my lines"),
    MINE("My lines only"),
    OFF("Hide the card")
}

/**
 * Everything the user changes from Settings > Customize: own motivational lines, points,
 * category names and mascot percentages. Kept in its own SharedPreferences file so it loads
 * instantly at app start (widgets and notifications need it too). No database change.
 */
object CustomStore {
    private const val PREFS = "luma_custom"
    private const val K_NAMES = "names_json"
    private const val K_POINTS = "points_json"
    private const val K_LINES = "lines_json"
    private const val K_MODE = "quote_mode"
    private const val K_CELEBRATE = "mascot_celebrate"
    private const val K_HAPPY = "mascot_happy"
    private const val K_NEUTRAL = "mascot_neutral"
    private const val K_SAD = "mascot_sad"

    const val MAX_LINES = 300
    const val MAX_LINE_LENGTH = 200
    const val MAX_NAME_LENGTH = 24

    private val json = Json { ignoreUnknownKeys = true }
    private var prefs: SharedPreferences? = null

    val customLines = mutableStateOf<List<CustomLine>>(emptyList())
    val quoteMode = mutableStateOf(QuoteMode.BUILT_IN)

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p

        CustomNames.replaceAll(readStringMap(p.getString(K_NAMES, null)))
        PointOverrides.set(readDoubleMap(p.getString(K_POINTS, null)))

        val d = MascotRules.DEFAULTS
        MascotRules.set(
            MascotThresholds(
                celebrate = p.getInt(K_CELEBRATE, d.celebrate),
                happy = p.getInt(K_HAPPY, d.happy),
                neutral = p.getInt(K_NEUTRAL, d.neutral),
                sad = p.getInt(K_SAD, d.sad)
            )
        )

        customLines.value = runCatching {
            val raw = p.getString(K_LINES, null)
            if (raw.isNullOrBlank()) emptyList() else json.decodeFromString<List<CustomLine>>(raw)
        }.getOrDefault(emptyList())
        quoteMode.value = QuoteMode.entries.firstOrNull { it.name == p.getString(K_MODE, null) } ?: QuoteMode.BUILT_IN
    }

    private fun readStringMap(raw: String?): Map<String, String> = runCatching {
        if (raw.isNullOrBlank()) emptyMap() else json.decodeFromString<Map<String, String>>(raw)
    }.getOrDefault(emptyMap())

    private fun readDoubleMap(raw: String?): Map<String, Double> = runCatching {
        if (raw.isNullOrBlank()) emptyMap() else json.decodeFromString<Map<String, Double>>(raw)
    }.getOrDefault(emptyMap())

    private fun store(): SharedPreferences? = prefs

    // ---- Category names ----

    /** Only custom names (not equal to the default) should be passed in. */
    fun setNames(names: Map<String, String>) {
        val clean = names.mapValues { it.value.trim().take(MAX_NAME_LENGTH) }.filterValues { it.isNotEmpty() }
        CustomNames.replaceAll(clean)
        store()?.edit()?.putString(K_NAMES, json.encodeToString(clean))?.apply()
    }

    // ---- Points ----

    /** Only values that differ from the defaults should be passed in. */
    fun setPoints(values: Map<String, Double>) {
        PointOverrides.set(values)
        store()?.edit()?.putString(K_POINTS, json.encodeToString(values))?.apply()
    }

    // ---- Mascot percentages ----

    fun setMascot(t: MascotThresholds): Boolean {
        if (!MascotRules.set(t)) return false
        store()?.edit()
            ?.putInt(K_CELEBRATE, t.celebrate)
            ?.putInt(K_HAPPY, t.happy)
            ?.putInt(K_NEUTRAL, t.neutral)
            ?.putInt(K_SAD, t.sad)
            ?.apply()
        return true
    }

    // ---- Motivational lines ----

    fun setLines(lines: List<CustomLine>) {
        val clean = lines
            .map { CustomLine(it.text.trim().take(MAX_LINE_LENGTH), it.speaker.trim().take(MAX_NAME_LENGTH)) }
            .filter { it.text.isNotEmpty() }
            .take(MAX_LINES)
        customLines.value = clean
        store()?.edit()?.putString(K_LINES, json.encodeToString(clean))?.apply()
    }

    fun setQuoteMode(mode: QuoteMode) {
        quoteMode.value = mode
        store()?.edit()?.putString(K_MODE, mode.name)?.apply()
    }
}
