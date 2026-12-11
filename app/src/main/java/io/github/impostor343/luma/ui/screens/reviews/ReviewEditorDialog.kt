package io.github.impostor343.luma.ui.screens.reviews

import io.github.impostor343.luma.ui.components.rememberCoverPicker
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.view.WindowManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.foundation.BorderStroke
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.domain.CollegeImportParser
import io.github.impostor343.luma.domain.LumaTime
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.time.LocalDate
import java.util.UUID

@Composable
fun ReviewEditorDialog(
    initial: ReviewEntity?,
    prefillTitle: String = "",
    prefillCategory: ReviewCategory = ReviewCategory.MOVIES,
    sourceEventId: String? = null,
    sourceFreestyleId: String? = null,
    series: List<io.github.impostor343.luma.data.db.SeriesEntity> = emptyList(),
    existingReviews: List<ReviewEntity> = emptyList(),
    prefillEpisodeRef: String = "",
    onDismiss: () -> Unit,
    onSave: (ReviewEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    val todayIso = remember { LocalDate.now(LumaTime.zone()).toString() }
    var title by remember { mutableStateOf(initial?.title ?: prefillTitle) }
    var category by remember {
        mutableStateOf(
            ReviewCategory.entries.firstOrNull { it.name == initial?.category } ?: prefillCategory
        )
    }
    var customCategory by remember { mutableStateOf(initial?.customCategory.orEmpty()) }
    var dateIso by remember { mutableStateOf(initial?.dateIso ?: todayIso) }
    var rating by remember { mutableFloatStateOf(initial?.rating ?: if (prefillCategory == ReviewCategory.MOVIES || prefillCategory == ReviewCategory.SERIES) 8f else 4f) }
    var previousRatingCategory by remember { mutableStateOf(category) }
    LaunchedEffect(category) {
        val wasMedia = previousRatingCategory == ReviewCategory.MOVIES || previousRatingCategory == ReviewCategory.SERIES
        val isMedia = category == ReviewCategory.MOVIES || category == ReviewCategory.SERIES
        if (wasMedia != isMedia) rating = if (isMedia) (rating * 2f).coerceAtMost(10f) else (rating / 2f).coerceAtLeast(0.5f)
        previousRatingCategory = category
    }
    var writtenReview by remember { mutableStateOf(initial?.writtenReview.orEmpty()) }
    var goodThings by remember { mutableStateOf(initial?.goodThings.orEmpty()) }
    var badThings by remember { mutableStateOf(initial?.badThings.orEmpty()) }
    var tagsCsv by remember { mutableStateOf(initial?.tagsCsv.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var personalNotes by remember { mutableStateOf(initial?.personalNotes.orEmpty()) }
    var coverUri by remember { mutableStateOf(initial?.coverUri) }
    var trackCompletion by remember { mutableStateOf(initial?.trackCompletion ?: false) }
    var isCompleted by remember { mutableStateOf(initial?.isCompleted ?: true) }

    // Media fields
    var genre by remember { mutableStateOf(initial?.genre.orEmpty()) }
    var emotionalReaction by remember { mutableStateOf(initial?.emotionalReaction.orEmpty()) }
    var favouriteMoments by remember { mutableStateOf(initial?.favouriteMoments.orEmpty()) }

    // Learning / Lecture fields
    var understandingRating by remember { mutableIntStateOf(initial?.understandingRating ?: 4) }
    var difficulty by remember { mutableStateOf(initial?.difficulty.orEmpty().ifBlank { "Medium" }) }
    var keyTakeaways by remember { mutableStateOf(initial?.keyTakeaways.orEmpty()) }
    var whatWasLearned by remember { mutableStateOf(initial?.whatWasLearned.orEmpty()) }
    var needsRevision by remember { mutableStateOf(initial?.needsRevision ?: false) }

    // Photo Picker (no permission) -> crop to a 2:3 poster -> saved inside the app so it survives restarts.
    val launchCoverPicker = rememberCoverPicker { saved -> coverUri = saved }

    var episodeRef by remember { mutableStateOf(initial?.episodeRef ?: prefillEpisodeRef) }
    var seriesId by remember {
        mutableStateOf(
            initial?.seriesId ?: series.firstOrNull { it.title.equals(initial?.title ?: prefillTitle, ignoreCase = true) }?.id
        )
    }
    val isMedia = category == ReviewCategory.MOVIES || category == ReviewCategory.SERIES
    val isExam = category == ReviewCategory.EXAMS
    val isLearning = category == ReviewCategory.LECTURES ||
        category == ReviewCategory.STUDY_TOPICS ||
        category == ReviewCategory.BYTEWISE

    var movieSearchQuery by remember { mutableStateOf("") }
    val existingMovies = remember(existingReviews) {
        existingReviews
            .filter { it.category == ReviewCategory.MOVIES.name }
            .distinctBy { it.title.trim().lowercase() }
            .sortedBy { it.title.lowercase() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val reviewDialogView = LocalView.current
        SideEffect {
            (reviewDialogView.parent as? DialogWindowProvider)?.window?.let { w ->
                WindowCompat.setDecorFitsSystemWindows(w, false)
                @Suppress("DEPRECATION")
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            shape = RoundedCornerShape(28.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, ext.cardBorder)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (initial == null) "New Review" else "Edit Review",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                LumaDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("review_editor_title")
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ReviewCategory.entries) { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }

                    if (category == ReviewCategory.MOVIES && existingMovies.isNotEmpty()) {
                        val filteredMovies = remember(existingMovies, movieSearchQuery) {
                            val q = movieSearchQuery.trim()
                            if (q.isBlank()) existingMovies
                            else existingMovies.filter {
                                it.title.contains(q, ignoreCase = true) ||
                                    it.genre.contains(q, ignoreCase = true) ||
                                    it.tagsCsv.contains(q, ignoreCase = true)
                            }
                        }
                        Text("Pick or Search Movie", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = movieSearchQuery,
                            onValueChange = { movieSearchQuery = it },
                            placeholder = { Text("Search movies by name or genre...") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (movieSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { movieSearchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear movie search", modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("review_movie_picker_search")
                        )
                        if (filteredMovies.isEmpty()) {
                            Text(
                                text = "No saved movie matching \"$movieSearchQuery\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(filteredMovies, key = { it.id }) { m ->
                                    val isSelected = title.equals(m.title, ignoreCase = true)
                                    val isRated = m.rating > 0f
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            title = m.title
                                            if (genre.isBlank() && m.genre.isNotBlank()) genre = m.genre
                                            if (coverUri.isNullOrBlank() && !m.coverUri.isNullOrBlank()) coverUri = m.coverUri
                                        },
                                        label = {
                                            Text(
                                                if (isRated) "${m.title} (${"%.1f".format(m.rating)})" else m.title
                                            )
                                        },
                                        colors = if (isRated && !isSelected) {
                                            FilterChipDefaults.filterChipColors(
                                                containerColor = Color(0xFF16A34A).copy(alpha = 0.14f),
                                                labelColor = Color(0xFF16A34A)
                                            )
                                        } else {
                                            FilterChipDefaults.filterChipColors()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (category == ReviewCategory.SERIES && series.isNotEmpty()) {
                        SeriesEpisodePicker(
                            series = series,
                            reviews = existingReviews,
                            currentTitle = title,
                            episodeRef = episodeRef,
                            onPick = { selectedSeriesTitle, ref ->
                                title = selectedSeriesTitle
                                seriesId = series.firstOrNull { it.title.equals(selectedSeriesTitle, ignoreCase = true) }?.id
                                episodeRef = ref
                            }
                        )
                    }

                    if (category == ReviewCategory.CUSTOM) {
                        OutlinedTextField(
                            value = customCategory,
                            onValueChange = { customCategory = it },
                            label = { Text("Custom Category Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = dateIso,
                        onValueChange = { dateIso = it },
                        label = { Text("Date (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = if (category == ReviewCategory.MOVIES || category == ReviewCategory.SERIES)
                            "Rating: ${"%.1f".format(rating)} / 10"
                        else if (isExam) "How did the exam go? ${"%.1f".format(rating)} / 5.0"
                        else "Rating: ${"%.1f".format(rating)} / 5.0",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = rating,
                        onValueChange = { rating = (it * 10).toInt() / 10f },
                        valueRange = if (category == ReviewCategory.MOVIES || category == ReviewCategory.SERIES) 0f..10f else 0.5f..5f,
                        steps = if (category == ReviewCategory.MOVIES || category == ReviewCategory.SERIES) 99 else 8
                    )

                    if (!isExam) {
                        OutlinedButton(
                            onClick = { launchCoverPicker() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (coverUri.isNullOrBlank()) "Pick Poster / Cover Image (Optional)" else "Change Cover Image")
                        }
                    }

                    OutlinedTextField(
                        value = writtenReview,
                        onValueChange = { writtenReview = it },
                        label = { Text(if (isExam) "How was the exam?" else "Written Review") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = goodThings,
                        onValueChange = { goodThings = it },
                        label = { Text("Good Things") },
                        placeholder = { Text("What did you enjoy, learn, or find valuable?") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = badThings,
                        onValueChange = { badThings = it },
                        label = { Text("Bad Things") },
                        placeholder = { Text("What didn't work, or could have been better?") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = tagsCsv,
                        onValueChange = { tagsCsv = it },
                        label = { Text("Tags (comma separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (isMedia) {
                        OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Mood / Vibe (tap to tag)", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(REVIEW_MOOD_PRESETS) { mood ->
                                val selected = emotionalReaction.contains(mood, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val parts = emotionalReaction.split(",").map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
                                        val existingIdx = parts.indexOfFirst { it.equals(mood, ignoreCase = true) }
                                        if (existingIdx >= 0) parts.removeAt(existingIdx) else parts.add(mood)
                                        emotionalReaction = parts.joinToString(", ")
                                    },
                                    label = { Text(mood) }
                                )
                            }
                        }
                        OutlinedTextField(value = emotionalReaction, onValueChange = { emotionalReaction = it }, label = { Text("Emotional Reaction / Mood") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = favouriteMoments, onValueChange = { favouriteMoments = it }, label = { Text("Favourite Moments") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    } else if (!isExam) {
                        Text("Mood / Vibe (optional)", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(REVIEW_MOOD_PRESETS) { mood ->
                                val selected = emotionalReaction.contains(mood, ignoreCase = true)
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val parts = emotionalReaction.split(",").map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
                                        val existingIdx = parts.indexOfFirst { it.equals(mood, ignoreCase = true) }
                                        if (existingIdx >= 0) parts.removeAt(existingIdx) else parts.add(mood)
                                        emotionalReaction = parts.joinToString(", ")
                                    },
                                    label = { Text(mood) }
                                )
                            }
                        }
                    }

                    if (isExam) {
                        Text("Paper Difficulty", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("Easy", "Moderate", "Tough", "Very Tough")) { d ->
                                FilterChip(
                                    selected = difficulty == d,
                                    onClick = { difficulty = d },
                                    label = { Text(d) }
                                )
                            }
                        }
                        Text("Preparation / Confidence: $understandingRating / 5", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (1..5).forEach { n ->
                                FilterChip(
                                    selected = understandingRating == n,
                                    onClick = { understandingRating = n },
                                    label = { Text("$n") }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = emotionalReaction,
                            onValueChange = { emotionalReaction = it },
                            label = { Text("Expected Score / Marks (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = whatWasLearned,
                            onValueChange = { whatWasLearned = it },
                            label = { Text("What went well / Key questions") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = keyTakeaways,
                            onValueChange = { keyTakeaways = it },
                            label = { Text("Mistakes / Topics to improve") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Needs Revision for Finals")
                            Switch(checked = needsRevision, onCheckedChange = { needsRevision = it })
                        }
                    }

                    if (isLearning) {
                        Text("Understanding: $understandingRating / 5", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (1..5).forEach { n ->
                                FilterChip(
                                    selected = understandingRating == n,
                                    onClick = { understandingRating = n },
                                    label = { Text("$n") }
                                )
                            }
                        }
                        Text("Difficulty", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Easy", "Medium", "Hard").forEach { d ->
                                FilterChip(
                                    selected = difficulty == d,
                                    onClick = { difficulty = d },
                                    label = { Text(d) }
                                )
                            }
                        }
                        OutlinedTextField(value = keyTakeaways, onValueChange = { keyTakeaways = it }, label = { Text("Important Takeaways") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = whatWasLearned, onValueChange = { whatWasLearned = it }, label = { Text("What Was Learned") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Needs Revision")
                            Switch(checked = needsRevision, onCheckedChange = { needsRevision = it })
                        }
                    }

                    HorizontalDivider()
                    Text("Completion tracking", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Track this review?")
                            Text(
                                "Optional. Turn on only if you want this review to affect your daily mascot mood.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = trackCompletion, onCheckedChange = { trackCompletion = it })
                    }
                    if (trackCompletion) {
                        Text("Status", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = isCompleted,
                                onClick = { isCompleted = true },
                                label = { Text("Completed") }
                            )
                            FilterChip(
                                selected = !isCompleted,
                                onClick = { isCompleted = false },
                                label = { Text("Not completed") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description (optional)") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = personalNotes,
                        onValueChange = { personalNotes = it },
                        label = { Text("Personal Notes") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                LumaDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (title.isNotBlank()) {
                                val resolvedDate = dateIso.trim().takeIf { CollegeImportParser.isValidIsoDate(it) } ?: todayIso
                                val resolvedSeriesId = if (category == ReviewCategory.SERIES) {
                                    series.firstOrNull { it.title.equals(title.trim(), ignoreCase = true) }?.id ?: seriesId
                                } else null
                                onSave(
                                    ReviewEntity(
                                        id = initial?.id ?: "rev_${UUID.randomUUID().toString().take(10)}",
                                        title = title.trim(),
                                        category = category.name,
                                        customCategory = customCategory.trim(),
                                        dateIso = resolvedDate,
                                        rating = rating,
                                        writtenReview = writtenReview.trim(),
                                        goodThings = goodThings.trim(),
                                        badThings = badThings.trim(),
                                        tagsCsv = tagsCsv.trim(),
                                        description = description.trim(),
                                        coverUri = coverUri,
                                        episodeRef = if (category == ReviewCategory.SERIES) episodeRef else "",
                                        seriesId = resolvedSeriesId,
                                        personalNotes = personalNotes.trim(),
                                        genre = genre.trim(),
                                        emotionalReaction = emotionalReaction.trim(),
                                        favouriteMoments = favouriteMoments.trim(),
                                        understandingRating = if (isLearning || isExam) understandingRating else 0,
                                        difficulty = if (isLearning || isExam) difficulty else "",
                                        keyTakeaways = keyTakeaways.trim(),
                                        whatWasLearned = whatWasLearned.trim(),
                                        needsRevision = needsRevision,
                                        sourceEventId = initial?.sourceEventId ?: sourceEventId,
                                        sourceFreestyleId = initial?.sourceFreestyleId ?: sourceFreestyleId,
                                        trackCompletion = trackCompletion,
                                        isCompleted = if (trackCompletion) isCompleted else true,
                                        createdAt = initial?.createdAt ?: System.currentTimeMillis()
                                    )
                                )
                            }
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("review_editor_save"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Review")
                    }
                }
            }
        }
    }
}
