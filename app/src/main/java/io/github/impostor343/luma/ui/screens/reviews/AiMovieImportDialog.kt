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
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.util.UUID

/** Prompt for MOVIES only: the user lists names and ratings (a number, or "imdb" to look it up). */
internal fun buildAiMoviePrompt(): String = """
Create a movie import file for my Luma app. Use ONLY the movies I list for you (below this prompt or in my next message). Do not add, suggest or invent any other movie.

HOW I WILL LIST MOVIES (one per line; a release year is optional and helps when titles repeat):
Inception 2010 - imdb
Interstellar - 9
Parasite - 4.5/5
The Dark Knight - 90/100
Joker 2019 - imdb - 2020-01-15
Oppenheimer

RATINGS (Luma uses a 0.0 to 10.0 scale):
1. If I give a number, that is MY rating. Convert it: x/5 becomes x*2, x/100 becomes x/10, x/10 stays as it is. Keep one decimal. Set "ratingSource" to "manual".
2. If I write "imdb" instead of a number, look up that movie's current IMDb rating (out of 10) using your web search / browsing tool, and use it. Set "ratingSource" to "imdb". If you cannot browse, or cannot find the movie, do NOT guess from memory: set "rating" to 0.0, set "ratingSource" to "none" and write "IMDb rating not found" in "personalNotes".
3. If I give no number and no "imdb", set "rating" to 0.0 and "ratingSource" to "none" (Luma treats 0.0 as watched but unrated).

OTHER FIELDS:
- "title": the official title WITHOUT the year.
- "dateIso": the watch date if I gave one ("YYYY-MM-DD"), otherwise "" (Luma fills in today's date).
- "genre": the main genre (for example "Sci-Fi") only if you are sure, otherwise "".
- Leave "writtenReview", "goodThings", "badThings", "tagsCsv", "favouriteMoments", "personalNotes" and "emotionalReaction" as "" (not null) unless I typed something for them. Never write reviews or reactions for me.
- Each movie only once. Skip repeated lines.

OUTPUT: ONLY valid JSON. No Markdown code fences, no trailing commas, and no commentary before or after. Use "" (not null) for empty text fields and [] (not null) for empty arrays. Use exactly this shape (the values below only show the format; do not include Inception unless I listed it):
{
  "version": 2,
  "movies": [
    {
      "title": "Inception",
      "dateIso": "",
      "rating": 8.8,
      "ratingSource": "imdb",
      "genre": "Sci-Fi",
      "writtenReview": "",
      "goodThings": "",
      "badThings": "",
      "tagsCsv": "",
      "favouriteMoments": "",
      "personalNotes": "",
      "emotionalReaction": ""
    }
  ],
  "series": []
}

If my list is very long (more than about 50 movies), return the first 50 in one complete JSON object and I will ask for the rest.
""".trimIndent()

internal class MovieImportResult(val movies: List<ReviewEntity>, val skipped: List<String>)

/**
 * Turns the AI's reply into movie reviews. Accepts a reply even if the AI wrapped it in a code fence,
 * added prose around it, used trailing commas, or emitted null for optional fields.
 * Movies already in Luma (same title) are skipped, not duplicated.
 */
internal fun parseMovieImport(
    raw: String,
    existingTitles: Set<String>,
    todayIso: String = LocalDate.now(LumaTime.zone()).toString()
): MovieImportResult {
    val root = parseImportJsonObject(raw)
    if (!root.containsKey("movies")) error("The JSON has no \"movies\" list.")
    val array = safeJsonArray(root, "movies")
    val seen = existingTitles.map { it.trim().lowercase() }.toMutableSet()
    val skipped = mutableListOf<String>()
    val movies = mutableListOf<ReviewEntity>()

    array.forEachIndexed { index, item ->
        val obj = item as? JsonObject ?: error("Movie ${index + 1}: expected a JSON object.")
        val title = safeStringField(obj, "title")
        if (title.isBlank()) error("Movie ${index + 1}: title is missing.")

        val ratingText = safeStringField(obj, "rating")
        val rating = parseTenPointRating(ratingText)
            ?: error("'$title': rating \"$ratingText\" is not a number.")
        if (rating !in 0f..10f) error("'$title': rating $rating must be between 0 and 10.")

        if (!seen.add(title.lowercase())) {
            skipped += title
            return@forEachIndexed
        }

        val date = safeStringField(obj, "dateIso").let { d ->
            if (d.isNotBlank() && runCatching { LocalDate.parse(d) }.isSuccess) d else todayIso
        }
        val tags = safeStringField(obj, "tagsCsv")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableList()
        if (safeStringField(obj, "ratingSource").equals("imdb", ignoreCase = true) &&
            tags.none { it.equals("IMDb", ignoreCase = true) }
        ) {
            tags += "IMDb"
        }

        movies += ReviewEntity(
            id = "rev_${UUID.randomUUID().toString().take(10)}",
            title = title,
            category = ReviewCategory.MOVIES.name,
            dateIso = date,
            rating = rating,
            genre = safeStringField(obj, "genre"),
            writtenReview = safeStringField(obj, "writtenReview"),
            goodThings = safeStringField(obj, "goodThings"),
            badThings = safeStringField(obj, "badThings"),
            tagsCsv = tags.joinToString(","),
            favouriteMoments = safeStringField(obj, "favouriteMoments"),
            personalNotes = safeStringField(obj, "personalNotes"),
            emotionalReaction = safeStringField(obj, "emotionalReaction")
        )
    }
    return MovieImportResult(movies, skipped)
}

@Composable
fun AiMovieImportDialog(
    existingMovieTitles: Set<String>,
    onDismiss: () -> Unit,
    onImport: (ImportedMediaPayload) -> Unit
) {
    val context = LocalContext.current
    var status by remember {
        mutableStateOf("1) Copy the prompt  2) Give the AI your movie list (name + rating, or \"imdb\")  3) Paste its JSON reply here.")
    }
    var hasError by remember { mutableStateOf(false) }

    fun runImport(raw: String) {
        try {
            val result = parseMovieImport(raw, existingMovieTitles)
            val skippedText = if (result.skipped.isEmpty()) "" else
                " Skipped ${result.skipped.size} already in Luma: ${result.skipped.take(5).joinToString(", ")}" +
                    if (result.skipped.size > 5) "…" else "."
            if (result.movies.isEmpty()) {
                hasError = result.skipped.isEmpty()
                status = if (result.skipped.isEmpty()) "No movies were found in the JSON." else "Nothing new to add.$skippedText"
            } else {
                onImport(ImportedMediaPayload(series = emptyList(), reviews = result.movies))
                hasError = false
                status = "Added ${result.movies.size} movie(s).$skippedText"
            }
        } catch (t: Throwable) {
            hasError = true
            status = t.message ?: "Could not import this. Check that it contains valid JSON."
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

    val ext = LocalLumaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("AI Import: Movies") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "List your movies with a rating, or write \"imdb\" and the AI looks the rating up. Example: Inception - imdb, Parasite - 4.5/5. Luma never contacts an AI itself and sends nothing anywhere.",
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Luma movie import prompt", buildAiMoviePrompt()))
                        status = "Prompt copied. Paste it into your AI, then add your movie list under it."
                        hasError = false
                    }
                ) { Text("Copy movie prompt") }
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
                ) { Text("Choose JSON file instead") }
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
