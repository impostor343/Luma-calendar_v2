package io.github.impostor343.luma.domain

import android.content.Context
import io.github.impostor343.luma.data.prefs.CustomStore
import io.github.impostor343.luma.data.prefs.QuoteMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Serializable
data class DailyQuote(
    val text: String,
    val speaker: String,
    val source: String,
    val category: String = ""
)

/**
 * Reads assets/daily_quotes.json once and picks one line per calendar day.
 * A fixed multiplier shuffles the order so consecutive days don't follow the file order.
 * To add lines, append objects to the JSON file; no code change is needed.
 */
object DailyQuoteProvider {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cache: List<DailyQuote>? = null

    /** Built-in lines plus the user's own lines, depending on the mode chosen in Settings > Customize. */
    fun all(context: Context): List<DailyQuote> {
        val builtIn = builtIn(context)
        val mine = CustomStore.customLines.value.map {
            DailyQuote(it.text, it.speaker.ifBlank { "Me" }, "")
        }
        return when (CustomStore.quoteMode.value) {
            QuoteMode.BUILT_IN, QuoteMode.OFF -> builtIn
            QuoteMode.BOTH -> builtIn + mine
            QuoteMode.MINE -> if (mine.isEmpty()) builtIn else mine
        }
    }

    /**
     * Widget-safe quote list that ensures CustomStore is loaded from SharedPreferences
     * even when invoked from a cold AppWidgetProvider broadcast.
     * Follows the app's quote mode (BUILT_IN, BOTH, MINE); if the user hid home quotes (OFF)
     * but still pinned the Quotes Widget, prefers their custom lines and falls back to built-in.
     */
    fun allForWidget(context: Context): List<DailyQuote> {
        CustomStore.init(context.applicationContext)
        val builtIn = builtIn(context)
        val mine = CustomStore.customLines.value.map {
            DailyQuote(it.text, it.speaker.ifBlank { "Me" }, "")
        }
        return when (CustomStore.quoteMode.value) {
            QuoteMode.BUILT_IN -> builtIn
            QuoteMode.BOTH -> builtIn + mine
            QuoteMode.MINE -> if (mine.isEmpty()) builtIn else mine
            QuoteMode.OFF -> if (mine.isNotEmpty()) mine else builtIn
        }
    }

    private fun builtIn(context: Context): List<DailyQuote> {
        cache?.let { return it }
        val raw = runCatching {
            context.assets.open("daily_quotes.json").bufferedReader().use { it.readText() }
        }.getOrNull()
        val list = raw?.let { runCatching { json.decodeFromString<List<DailyQuote>>(it) }.getOrNull() }.orEmpty()
        cache = list
        return list
    }

    /** A random line. Pass the current one as [avoid] so tapping for another never repeats it back-to-back. */
    fun randomQuote(context: Context, avoid: DailyQuote? = null): DailyQuote {
        val list = all(context)
        if (list.isEmpty()) return DailyQuote("Keep going, one hour at a time.", "Luma", "")
        val pool = if (list.size > 1 && avoid != null) list.filter { it != avoid } else list
        return pool.random()
    }

    fun randomQuoteForWidget(context: Context, avoidText: String? = null): DailyQuote {
        val list = allForWidget(context)
        if (list.isEmpty()) return DailyQuote("The world is cruel, yet it's also beautiful", "Luma", "")
        val pool = if (list.size > 1 && !avoidText.isNullOrBlank()) {
            list.filter { it.text != avoidText }.ifEmpty { list }
        } else list
        return pool.random()
    }

    fun forDate(context: Context, date: LocalDate): DailyQuote {
        val list = all(context)
        if (list.isEmpty()) return DailyQuote("Keep going, one hour at a time.", "Luma", "")
        val index = ((date.toEpochDay() * 7919L) % list.size + list.size).toInt() % list.size
        return list[index]
    }

    fun forDateForWidget(context: Context, date: LocalDate): DailyQuote {
        val list = allForWidget(context)
        if (list.isEmpty()) return DailyQuote("The world is cruel, yet it's also beautiful", "Luma", "")
        val index = ((date.toEpochDay() * 7919L) % list.size + list.size).toInt() % list.size
        return list[index]
    }
}
