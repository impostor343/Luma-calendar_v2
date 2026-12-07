package io.github.impostor343.luma.ui.screens.reviews

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.db.SeriesEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

data class ImportedMediaPayload(
    val series: List<SeriesEntity>,
    val reviews: List<ReviewEntity>
)

private val lenientImportJson = Json {
    isLenient = true
    ignoreUnknownKeys = true
}

internal fun parseImportJsonObject(raw: String): JsonObject {
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    if (start < 0 || end <= start) {
        error("No JSON object found. Copy the AI's whole reply or pick a valid .json file, then try again.")
    }
    val candidate = raw.substring(start, end + 1)
        .replace("\uFEFF", "")
        .replace(Regex(",\\s*([}\\]])"), "$1")
        .trim()
    val parsed = runCatching { lenientImportJson.parseToJsonElement(candidate) }
        .recoverCatching {
            val normalized = candidate
                .replace('\u201C', '"')
                .replace('\u201D', '"')
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
            lenientImportJson.parseToJsonElement(normalized)
        }
        .getOrElse {
            error("This is not valid JSON. Ask the AI to \"return only valid JSON with no trailing commas\" and try again.")
        }
    return parsed as? JsonObject
        ?: error("Top-level JSON must be an object starting with '{'.")
}

internal fun safeJsonArray(obj: JsonObject, key: String): List<kotlinx.serialization.json.JsonElement> {
    val el = obj[key] ?: return emptyList()
    if (el is JsonNull) return emptyList()
    return (el as? JsonArray) ?: error("Field \"$key\" must be a JSON array (use [] when empty).")
}

internal fun safeStringField(obj: JsonObject, key: String): String {
    val el = obj[key] ?: return ""
    if (el is JsonNull) return ""
    return when (el) {
        is JsonPrimitive -> {
            val v = el.contentOrNull.orEmpty().trim()
            if (v.equals("null", ignoreCase = true)) "" else v
        }
        is JsonArray -> el.mapNotNull { item ->
            (item as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
        }.joinToString(",")
        else -> ""
    }
}

/**
 * Parses ratings into Luma's 0.0–10.0 scale (one decimal place).
 * Accepts "8.7", "8,7", "8.7/10", "4.3/5", "87/100", "8.7 out of 10", and unrated markers ("unrated", "none", "n/a").
 */
internal fun parseTenPointRating(raw: String): Float? {
    val t = raw.trim().replace(',', '.')
    if (t.isBlank()) return 0f
    val lower = t.lowercase()
    if (lower in setOf("unrated", "none", "n/a", "na", "-", "—")) return 0f
    val normalized = lower.replace("out of", "/")
    val parts = normalized.split('/')
    val value = parts[0].trim().toFloatOrNull() ?: return null
    if (!value.isFinite()) return null
    val outOf = parts.getOrNull(1)?.trim()?.toFloatOrNull()
    if (parts.size > 1 && (outOf == null || !outOf.isFinite() || outOf <= 0f)) return null
    val ten = if (outOf != null && outOf > 0f) value / outOf * 10f else value
    if (!ten.isFinite()) return null
    return (ten * 10f).roundToInt() / 10f
}

internal fun buildAiMediaPrompt(): String {
    return """
Create a complete import file for my Luma app from ONLY the movies and series details I provide after this prompt. I have already watched these movies and series. Do not inspect, list, or infer any other entries from the app.

I will provide each series title, its exact six-digit series ID, season episode counts, and watched progress myself. Treat the values below as schema examples only, not real entries to import. Do not include any example entry unless I explicitly provide it.

Return ONLY valid JSON (no Markdown fences, no trailing commas, no commentary before or after), using this exact structure:
{
  "version": 2,
  "movies": [
    {
      "title": "Movie title",
      "dateIso": "YYYY-MM-DD",
      "rating": 8.7,
      "genre": "Drama",
      "writtenReview": "Review text",
      "goodThings": "",
      "badThings": "",
      "tagsCsv": "",
      "favouriteMoments": "",
      "personalNotes": "",
      "emotionalReaction": ""
    }
  ],
  "series": [
    {
      "seriesId": "123456",
      "title": "Series title I provide",
      "genre": "",
      "releaseYear": "",
      "description": "",
      "seasonEpisodesCsv": "17,23,24,24,24,24,24,24,24,24,24,24",
      "episodes": [
        {
          "season": 7,
          "episode": 10,
          "dateIso": "YYYY-MM-DD",
          "rating": 8.7,
          "writtenReview": "Episode review",
          "goodThings": "",
          "badThings": "",
          "tagsCsv": "",
          "favouriteMoments": "",
          "personalNotes": "",
          "emotionalReaction": ""
        }
      ]
    }
  ]
}

RULES:
- Import multiple films in the "movies" array. Each movie becomes one movie review.
- Import each series exactly once in the "series" array. Episodes belong inside that series' "episodes" array; never create one series card per episode.
- I will provide each series title and its six-digit "seriesId" myself. Copy both exactly as supplied as a 6-digit string (e.g. "123456"). Never generate, guess, replace, or change a series ID. Only include series I explicitly name in my input. If I have not supplied a series ID, ask me for it instead of inventing one.
- Every episode is identified by numeric "season" and "episode" fields (1-based integers). Luma builds the combined code (such as 123456S07E10) itself.
- If I give a current progress marker such as S07E10, assume I have watched every episode in normal episode order from S01E01 through S07E10 inclusive, unless I explicitly mention skipped episodes. Create one episode record for each watched episode up to that marker. Do NOT include later/unwatched episodes.
- Do not invent watched titles, episode names, episode ratings, dates, personal reactions, or reviews. Use only information I provide or explicitly confirm.
- Ratings are numbers from 0.0 to 10.0, decimals allowed. Convert supplied ratings proportionally: 4.3/5 = 8.6; 87/100 = 8.7. Keep /10 ratings unchanged.
- If I watched an episode or movie without providing a rating, set "rating" to 0.0 (Luma treats 0.0 as watched-but-unrated).
- Use "YYYY-MM-DD" for watch dates I provide. If I give no watch date, use "" (Luma fills in today's date). Use "" (not null) for all empty text fields, and [] (not null) for empty arrays.
- "seasonEpisodesCsv" is a comma-separated string of positive episode counts per season (e.g. "22,24,24"). Every episode's season and episode number MUST fit within those counts.
- Avoid duplicate movies, duplicate series IDs, and duplicate season/episode pairs within a series.
- Output the complete JSON object, even if one array is empty, so I can paste it or save it as luma_media_import.json.
""".trimIndent()
}

private fun mergeSeasonCounts(existingCsv: String?, importedCounts: List<Int>): String {
    val existing = existingCsv.orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }
    if (existing.isEmpty()) return importedCounts.joinToString(",")
    val size = maxOf(existing.size, importedCounts.size)
    return (0 until size).map { i ->
        maxOf(existing.getOrElse(i) { 0 }, importedCounts.getOrElse(i) { 0 }).coerceAtLeast(1)
    }.joinToString(",")
}

internal fun parseMediaImport(
    raw: String,
    existingSeries: List<SeriesEntity>,
    todayIso: String = LocalDate.now(LumaTime.zone()).toString()
): ImportedMediaPayload {
    val root = parseImportJsonObject(raw)
    fun validDateOrToday(rawDate: String): String {
        val d = rawDate.trim()
        return if (d.isNotBlank() && runCatching { LocalDate.parse(d) }.isSuccess) d else todayIso
    }

    val seenMovieTitles = mutableSetOf<String>()
    val movies = mutableListOf<ReviewEntity>()
    safeJsonArray(root, "movies").forEachIndexed { index, item ->
        val obj = item as? JsonObject ?: error("Movie ${index + 1}: expected a JSON object.")
        val title = safeStringField(obj, "title")
        if (title.isBlank()) error("Movie ${index + 1}: title is missing.")
        val ratingRaw = safeStringField(obj, "rating")
        val rating = parseTenPointRating(ratingRaw)
            ?: error("Movie '$title': rating \"$ratingRaw\" is not a valid number (0 to 10).")
        if (rating !in 0f..10f) error("Movie '$title': rating $rating must be between 0 and 10.")
        if (!seenMovieTitles.add(title.lowercase())) return@forEachIndexed
        movies += ReviewEntity(
            id = "rev_${UUID.randomUUID().toString().take(10)}",
            title = title,
            category = ReviewCategory.MOVIES.name,
            dateIso = validDateOrToday(safeStringField(obj, "dateIso")),
            rating = rating,
            genre = safeStringField(obj, "genre"),
            writtenReview = safeStringField(obj, "writtenReview"),
            goodThings = safeStringField(obj, "goodThings"),
            badThings = safeStringField(obj, "badThings"),
            tagsCsv = safeStringField(obj, "tagsCsv"),
            favouriteMoments = safeStringField(obj, "favouriteMoments"),
            personalNotes = safeStringField(obj, "personalNotes"),
            emotionalReaction = safeStringField(obj, "emotionalReaction")
        )
    }

    val importedSeries = mutableListOf<SeriesEntity>()
    val importedEpisodes = mutableListOf<ReviewEntity>()
    val usedIds = existingSeries.map { it.id }.toMutableSet()
    val seenEpisodeKeys = mutableSetOf<String>()

    safeJsonArray(root, "series").forEachIndexed { seriesIndex, item ->
        val obj = item as? JsonObject ?: error("Series ${seriesIndex + 1}: expected a JSON object.")
        val id = safeStringField(obj, "seriesId")
        val title = safeStringField(obj, "title")
        if (!id.matches(Regex("\\d{6}"))) error("Series ${seriesIndex + 1}: seriesId must be six numeric digits.")
        if (title.isBlank()) error("Series ${seriesIndex + 1}: title is missing.")
        val existing = existingSeries.firstOrNull { it.id == id }
        val sameTitleExisting = existingSeries.firstOrNull { it.title.equals(title, ignoreCase = true) }
        if (sameTitleExisting != null && sameTitleExisting.id != id) {
            error("'$title' already exists in Luma with ID ${sameTitleExisting.id}. Reuse that ID.")
        }
        if (existing != null && !existing.title.equals(title, ignoreCase = true)) {
            error("Series ID $id already belongs to '${existing.title}', not '$title'.")
        }
        if (id in usedIds && existing == null) error("Series ID $id is already in use. Use a different six-digit ID.")
        if (importedSeries.any { it.id == id }) error("Duplicate series ID $id in this import.")
        if (importedSeries.any { it.title.equals(title, ignoreCase = true) }) error("Duplicate series title '$title' in this import.")
        usedIds.add(id)

        val countsCsv = safeStringField(obj, "seasonEpisodesCsv")
        val counts = countsCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
        if (counts.isEmpty() || counts.any { it <= 0 }) {
            error("Series '$title': seasonEpisodesCsv must contain positive episode counts (e.g. \"12,12,10\").")
        }
        val mergedCsv = mergeSeasonCounts(existing?.seasonEpisodesCsv, counts)
        val effectiveCounts = mergedCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
        val seriesGenre = existing?.genre.orEmpty().ifBlank { safeStringField(obj, "genre") }

        importedSeries += SeriesEntity(
            id = id,
            title = existing?.title ?: title,
            coverText = existing?.coverText?.ifBlank { null }
                ?: title.split(" ", "-").filter { it.isNotBlank() }.map { it.first().uppercaseChar() }.joinToString("").take(6),
            seasonEpisodesCsv = mergedCsv,
            coverUri = existing?.coverUri,
            description = existing?.description.orEmpty().ifBlank { safeStringField(obj, "description") },
            genre = seriesGenre,
            releaseYear = existing?.releaseYear.orEmpty().ifBlank { safeStringField(obj, "releaseYear") }
        )

        safeJsonArray(obj, "episodes").forEachIndexed { episodeIndex, episodeItem ->
            val ep = episodeItem as? JsonObject ?: error("$title episode ${episodeIndex + 1}: expected a JSON object.")
            val season = safeStringField(ep, "season").toIntOrNull()
                ?: error("$title episode ${episodeIndex + 1}: season must be a number.")
            val episode = safeStringField(ep, "episode").toIntOrNull()
                ?: error("$title episode ${episodeIndex + 1}: episode must be a number.")
            if (season !in 1..effectiveCounts.size || episode !in 1..effectiveCounts[season - 1]) {
                error("$title: S${season}E${episode} is outside the supplied season episode counts.")
            }
            val code = "${id}S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
            if (!seenEpisodeKeys.add(code)) return@forEachIndexed
            val ratingRaw = safeStringField(ep, "rating")
            val rating = parseTenPointRating(ratingRaw)
                ?: error("$code: rating \"$ratingRaw\" is not a valid number (0 to 10).")
            if (rating !in 0f..10f) error("$code: rating $rating must be between 0 and 10.")
            importedEpisodes += ReviewEntity(
                id = "rev_${UUID.randomUUID().toString().take(10)}",
                title = existing?.title ?: title,
                category = ReviewCategory.SERIES.name,
                dateIso = validDateOrToday(safeStringField(ep, "dateIso")),
                rating = rating,
                genre = seriesGenre,
                writtenReview = safeStringField(ep, "writtenReview"),
                goodThings = safeStringField(ep, "goodThings"),
                badThings = safeStringField(ep, "badThings"),
                tagsCsv = safeStringField(ep, "tagsCsv"),
                favouriteMoments = safeStringField(ep, "favouriteMoments"),
                personalNotes = safeStringField(ep, "personalNotes"),
                emotionalReaction = safeStringField(ep, "emotionalReaction"),
                episodeRef = code,
                seriesId = id
            )
        }
    }

    if (movies.isEmpty() && importedSeries.isEmpty()) {
        error("No movies or series were found in the JSON.")
    }
    return ImportedMediaPayload(importedSeries, movies + importedEpisodes)
}

@Composable
fun AiMediaImportDialog(
    existingSeries: List<SeriesEntity>,
    onDismiss: () -> Unit,
    onImport: (ImportedMediaPayload) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    var status by remember {
        mutableStateOf("1) Copy the prompt into any AI platform  2) Share your watched movies and series progress  3) Paste the JSON reply or pick a .json file.")
    }
    var hasError by remember { mutableStateOf(false) }

    fun runImport(raw: String) {
        try {
            val payload = parseMediaImport(raw, existingSeries)
            val movieCount = payload.reviews.count { it.category == ReviewCategory.MOVIES.name }
            val epCount = payload.reviews.count { it.category == ReviewCategory.SERIES.name }
            onImport(payload)
            hasError = false
            status = "Imported ${payload.series.size} series, $movieCount movie(s), and $epCount episode(s)."
        } catch (t: Throwable) {
            hasError = true
            status = t.message ?: "Could not import this JSON. Check that it matches the prompt format."
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Could not read the selected file.")
            runImport(raw)
        } catch (t: Throwable) {
            hasError = true
            status = t.message ?: "Could not read the selected file."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("AI Import") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "Import only the films and series details you provide in the copied prompt. Each series is stored once; episode ratings (out of 10) are linked by its six-digit ID. Luma never connects to an AI service or sends your data anywhere.",
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Luma AI import prompt", buildAiMediaPrompt()))
                        status = "Prompt copied. Include your watched progress (for example, through S07E10), then paste the JSON reply or save it as a .json file."
                        hasError = false
                    }
                ) { Text("Copy AI prompt") }
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (text.isBlank()) {
                            hasError = true
                            status = "Clipboard is empty. Copy the AI's JSON reply first."
                        } else runImport(text)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Paste JSON from clipboard") }
                OutlinedButton(
                    onClick = { filePicker.launch("application/json") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text("Choose JSON import file") }
                Text(
                    status,
                    color = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
