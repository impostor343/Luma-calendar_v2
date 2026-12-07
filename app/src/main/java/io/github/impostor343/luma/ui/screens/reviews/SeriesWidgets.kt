package io.github.impostor343.luma.ui.screens.reviews

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.db.SeriesEntity
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.rememberCoverPicker
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.readableOnColor
import java.security.SecureRandom

private val seriesPalette = listOf(
    Color(0xFF4A6B8A), Color(0xFF3A6B52), Color(0xFF9C5E48),
    Color(0xFF6B5C8C), Color(0xFF997A42), Color(0xFF3E737D)
)

/** Stable muted botanical colour per title, so a series keeps the same cover colour. */
fun seriesColor(title: String): Color =
    seriesPalette[(title.lowercase().hashCode() and 0x7fffffff) % seriesPalette.size]

/** "The Big Bang Theory" -> "TBBT", "Breaking Bad" -> "BB". */
fun initialsOf(title: String): String =
    title.split(" ", "-").filter { it.isNotBlank() }.map { it.first().uppercaseChar() }.joinToString("").take(6)

private fun seasonCounts(csv: String): List<Int> =
    csv.split(",").mapNotNull { it.trim().toIntOrNull() }

private fun newSeriesId(existingIds: Set<String>): String {
    val random = SecureRandom()
    var id: String
    do { id = (100000 + random.nextInt(900000)).toString() } while (id in existingIds)
    return id
}

@Composable
fun SeriesCoverCard(
    series: SeriesEntity,
    reviews: List<ReviewEntity>,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalLumaColors.current
    val counts = seasonCounts(series.seasonEpisodesCsv)
    val overallRating = seriesRatingFor(reviews, series.title, counts, series.id)
    val hasCover = !series.coverUri.isNullOrBlank()
    val tileColor = seriesColor(series.title)

    LumaCard(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onOpen() }
            .testTag("series_card_${series.id}"),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(70.dp)
                    .height(if (hasCover) 100.dp else 74.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tileColor),
                contentAlignment = Alignment.Center
            ) {
                if (hasCover) {
                    AsyncImage(
                        model = series.coverUri,
                        contentDescription = "Cover for ${series.title}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(
                        text = series.coverText.ifBlank { initialsOf(series.title) },
                        color = readableOnColor(tileColor),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    series.title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${counts.size} seasons • ${counts.sum()} episodes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "ID ${series.id}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (overallRating != null) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = ext.starGold,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        overallRating?.let { "%.1f / 10".format(it) } ?: "Not rated yet",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (overallRating != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Edit series",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete series",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AddSeriesDialog(
    existingSeries: List<SeriesEntity> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (SeriesEntity) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var cover by remember { mutableStateOf("") }
    var episodes by remember { mutableStateOf("") }
    var coverUri by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val ext = LocalLumaColors.current
    val launchCoverPicker = rememberCoverPicker { saved -> coverUri = saved }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("Add series", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("Series title") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cover,
                    onValueChange = { cover = it },
                    label = { Text("Cover short name (optional, e.g. TBBT)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = episodes,
                    onValueChange = { episodes = it; error = null },
                    label = { Text("Episodes per season, e.g. 12,12,10") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { launchCoverPicker() }) {
                    Text(if (coverUri.isNullOrBlank()) "Choose cover image (optional)" else "Change cover image")
                }
                if (!coverUri.isNullOrBlank()) {
                    TextButton(onClick = { coverUri = null }) { Text("Remove cover image") }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val counts = episodes.split(",").map { it.trim().toIntOrNull() }
                    when {
                        title.isBlank() -> error = "Enter a series title."
                        existingSeries.any { it.title.equals(title.trim(), ignoreCase = true) } -> error = "This series already exists. Open its existing card instead."
                        counts.any { it == null || it <= 0 } -> error = "Enter episode counts like 12,12,10."
                        else -> onSave(
                            SeriesEntity(
                                id = newSeriesId(existingSeries.map { it.id }.toSet()),
                                title = title.trim(),
                                coverText = cover.trim().ifBlank { initialsOf(title.trim()) },
                                seasonEpisodesCsv = counts.joinToString(",") { it.toString() },
                                coverUri = coverUri
                            )
                        )
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Edit an existing series while retaining its permanent ID and episode-review relationships. */
@Composable
fun EditSeriesDialog(
    series: SeriesEntity,
    existingSeries: List<SeriesEntity>,
    onDismiss: () -> Unit,
    onSave: (SeriesEntity) -> Unit
) {
    var title by remember(series.id) { mutableStateOf(series.title) }
    var cover by remember(series.id) { mutableStateOf(series.coverText) }
    var episodes by remember(series.id) { mutableStateOf(series.seasonEpisodesCsv) }
    var description by remember(series.id) { mutableStateOf(series.description) }
    var genre by remember(series.id) { mutableStateOf(series.genre) }
    var releaseYear by remember(series.id) { mutableStateOf(series.releaseYear) }
    var coverUri by remember(series.id) { mutableStateOf(series.coverUri) }
    var error by remember(series.id) { mutableStateOf<String?>(null) }

    val ext = LocalLumaColors.current
    val launchCoverPicker = rememberCoverPicker { saved -> coverUri = saved }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("Edit series", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; error = null },
                    label = { Text("Series title") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cover,
                    onValueChange = { cover = it },
                    label = { Text("Cover short name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = episodes,
                    onValueChange = { episodes = it; error = null },
                    label = { Text("Episodes per season, e.g. 12,12,10") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Genre") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = releaseYear,
                    onValueChange = { releaseYear = it },
                    label = { Text("Release year") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                TextButton(
                    onClick = { launchCoverPicker() }
                ) { Text(if (coverUri.isNullOrBlank()) "Choose cover image" else "Change cover image") }
                if (!coverUri.isNullOrBlank()) {
                    TextButton(onClick = { coverUri = null }) { Text("Remove cover image") }
                }
                Text(
                    "Series ID ${series.id} will remain unchanged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val counts = episodes.split(",").map { it.trim().toIntOrNull() }
                    when {
                        title.isBlank() -> error = "Enter a series title."
                        existingSeries.any { it.id != series.id && it.title.equals(title.trim(), ignoreCase = true) } -> error = "Another series already uses this title."
                        counts.isEmpty() || counts.any { it == null || it <= 0 } -> error = "Enter episode counts like 12,12,10."
                        else -> onSave(
                            series.copy(
                                title = title.trim(),
                                coverText = cover.trim().ifBlank { initialsOf(title.trim()) },
                                seasonEpisodesCsv = counts.filterNotNull().joinToString(","),
                                coverUri = coverUri,
                                description = description.trim(),
                                genre = genre.trim(),
                                releaseYear = releaseYear.trim()
                            )
                        )
                    }
                }
            ) { Text("Save changes") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Pick a series, then a season and episode. Writes the title and an "S2E5"-style reference. */
@Composable
fun SeriesEpisodePicker(
    series: List<SeriesEntity>,
    currentTitle: String,
    episodeRef: String,
    onPick: (String, String) -> Unit
) {
    var chosenId by remember(series, episodeRef, currentTitle) {
        mutableStateOf(
            series.firstOrNull { episodeRef.startsWith(it.id) }?.id
                ?: series.firstOrNull { it.title.equals(currentTitle.trim(), ignoreCase = true) }?.id
        )
    }
    val refWithoutId = remember(episodeRef, chosenId) {
        val cid = chosenId
        if (cid != null && episodeRef.startsWith(cid)) episodeRef.removePrefix(cid) else episodeRef
    }
    var season by remember(chosenId, episodeRef) {
        mutableStateOf(refWithoutId.removePrefix("S").substringBefore("E").toIntOrNull() ?: 0)
    }
    val chosen = series.firstOrNull { it.id == chosenId }
    val counts = chosen?.let { seasonCounts(it.seasonEpisodesCsv) }.orEmpty()

    Text("Series", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(series) { s ->
            LumaFilterPill(
                label = s.coverText.ifBlank { initialsOf(s.title) },
                selected = chosenId == s.id,
                onClick = {
                    chosenId = s.id
                    season = 0
                    onPick(s.title, "")
                }
            )
        }
    }
    if (chosen != null) {
        Text("Season", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(counts.indices.toList()) { i ->
                LumaFilterPill(
                    label = "S${i + 1}",
                    selected = season == i + 1,
                    onClick = {
                        val sNum = i + 1
                        season = sNum
                        val defaultRef = "${chosen.id}S${sNum.toString().padStart(2, '0')}E01"
                        onPick(chosen.title, defaultRef)
                    }
                )
            }
        }
        if (season in 1..counts.size) {
            Text("Episode", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items((1..counts[season - 1]).toList()) { ep ->
                    LumaFilterPill(
                        label = "E$ep",
                        selected = refWithoutId == "S${season.toString().padStart(2, '0')}E${ep.toString().padStart(2, '0')}" || refWithoutId == "S${season}E$ep",
                        onClick = {
                            onPick(chosen.title, "${chosen.id}S${season.toString().padStart(2, '0')}E${ep.toString().padStart(2, '0')}")
                        }
                    )
                }
            }
        }
    }
}
