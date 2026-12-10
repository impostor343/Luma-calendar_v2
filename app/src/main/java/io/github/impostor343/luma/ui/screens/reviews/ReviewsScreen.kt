package io.github.impostor343.luma.ui.screens.reviews

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.impostor343.luma.data.db.PersonalTopListEntity
import io.github.impostor343.luma.data.db.PersonalTopListItemEntity
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.db.SeriesEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaEmptyState
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.LumaScreenHeader
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.util.Locale

@Composable
fun ReviewsScreen(
    state: LumaUiState,
    onAddReview: () -> Unit,
    onEditReview: (ReviewEntity) -> Unit,
    onDeleteReview: (String) -> Unit,
    series: List<SeriesEntity> = emptyList(),
    onAddSeries: (SeriesEntity) -> Unit = {},
    onDeleteSeries: (String) -> Unit = {},
    onRateEpisode: (String, String, String) -> Unit = { _, _, _ -> },
    onImportMedia: (ImportedMediaPayload) -> Unit = {},
    personalTopLists: List<PersonalTopListEntity> = emptyList(),
    personalTopListItems: List<PersonalTopListItemEntity> = emptyList(),
    onSaveTopList: (PersonalTopListEntity) -> Unit = {},
    onDeleteTopList: (String) -> Unit = {},
    onSaveTopListItem: (PersonalTopListItemEntity) -> Unit = {},
    onDeleteTopListItem: (String) -> Unit = {},
    onReorderTopListItems: (String, List<String>) -> Unit = { _, _ -> }
) {
    val ext = LocalLumaColors.current
    var selectedCategory by remember { mutableStateOf<ReviewCategory?>(null) }
    var selectedMood by remember { mutableStateOf<String?>(null) }
    var topRatedOnly by remember { mutableStateOf(false) }
    var showTopLists by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddSeries by remember { mutableStateOf(false) }
    var editingSeries by remember { mutableStateOf<SeriesEntity?>(null) }
    var openSeriesId by remember { mutableStateOf<String?>(null) }
    var showAiImport by remember { mutableStateOf(false) }
    var showMovieImport by remember { mutableStateOf(false) }

    val visibleSeries = remember(series, searchQuery, selectedMood, topRatedOnly, state.reviews) {
        val q = searchQuery.trim()
        series.filter { s ->
            val matchQuery = q.isBlank() || s.title.contains(q, ignoreCase = true)
            val matchMood = selectedMood == null || matchesSeriesMood(s, state.reviews, selectedMood!!)
            val matchTop = !topRatedOnly || state.reviews.any { r ->
                r.category == ReviewCategory.SERIES.name &&
                    (r.seriesId == s.id || r.title.equals(s.title, ignoreCase = true)) &&
                    r.rating >= 8.0f
            }
            matchQuery && matchMood && matchTop
        }
    }

    val filtered = remember(state.reviews, selectedCategory, selectedMood, topRatedOnly, searchQuery) {
        val q = searchQuery.trim().lowercase()
        state.reviews.filter { rev ->
            val matchesCat = (selectedCategory == null && rev.category != ReviewCategory.SERIES.name) ||
                (selectedCategory != null && rev.category == selectedCategory!!.name && rev.category != ReviewCategory.SERIES.name)
            val matchesQuery = q.isBlank() ||
                rev.title.lowercase().contains(q) ||
                rev.writtenReview.lowercase().contains(q) ||
                rev.tagsCsv.lowercase().contains(q) ||
                rev.genre.lowercase().contains(q) ||
                rev.emotionalReaction.lowercase().contains(q) ||
                rev.keyTakeaways.lowercase().contains(q)
            val matchesMood = selectedMood == null || matchesReviewMood(rev, selectedMood!!)
            val isMedia = rev.category == ReviewCategory.MOVIES.name || rev.category == ReviewCategory.SERIES.name
            val matchesTop = !topRatedOnly || (if (isMedia) rev.rating >= 8.0f else rev.rating >= 4.0f)
            matchesCat && matchesQuery && matchesMood && matchesTop
        }
    }

    if (showAiImport) {
        AiMediaImportDialog(
            existingSeries = series,
            onDismiss = { showAiImport = false },
            onImport = { imported -> onImportMedia(imported); showAiImport = false }
        )
    }

    if (showMovieImport) {
        val existingMovieTitles = remember(state.reviews) {
            state.reviews.filter { it.category == ReviewCategory.MOVIES.name }
                .map { it.title.trim().lowercase() }.toSet()
        }
        AiMovieImportDialog(
            existingMovieTitles = existingMovieTitles,
            onDismiss = { showMovieImport = false },
            onImport = { imported -> onImportMedia(imported) }
        )
    }

    if (showTopLists) {
        PersonalTopListsScreen(
            lists = personalTopLists,
            allItems = personalTopListItems,
            reviews = state.reviews,
            series = series,
            onBack = { showTopLists = false },
            onSaveList = onSaveTopList,
            onDeleteList = onDeleteTopList,
            onSaveItem = onSaveTopListItem,
            onDeleteItem = onDeleteTopListItem,
            onReorderItems = onReorderTopListItems
        )
        return
    }

    BackHandler(enabled = openSeriesId != null) { openSeriesId = null }
    val openSeries = series.firstOrNull { it.id == openSeriesId }
    if (openSeries != null) {
        SeriesDetailScreen(
            series = openSeries,
            reviews = state.reviews,
            onBack = { openSeriesId = null },
            onRateEpisode = { season, ep ->
                val paddedSuffix = "S${season.toString().padStart(2, '0')}E${ep.toString().padStart(2, '0')}"
                val legacySuffix = "S${season}E$ep"
                val code = "${openSeries.id}$paddedSuffix"
                val existing = state.reviews.firstOrNull { rev ->
                    if (rev.category != ReviewCategory.SERIES.name) return@firstOrNull false
                    val matchesPrefixed = rev.episodeRef == code || rev.episodeRef == "${openSeries.id}$legacySuffix"
                    val matchesSeriesOwner = rev.seriesId == openSeries.id || rev.title.equals(openSeries.title, ignoreCase = true)
                    val matchesUnprefixed = matchesSeriesOwner && (rev.episodeRef == legacySuffix || rev.episodeRef == paddedSuffix)
                    matchesPrefixed || matchesUnprefixed
                }
                if (existing != null) onEditReview(existing.copy(title = openSeries.title, seriesId = openSeries.id))
                else onRateEpisode(openSeries.id, openSeries.title, code)
            }
        )
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Architectural Editorial Header
        item(key = "reviews_header") {
            LumaScreenHeader(
                eyebrow = "Library",
                title = "Reviews",
                subtitle = "Movies, series, books, lectures & reflections"
            ) {
                LumaPrimaryButton(
                    text = "Add Review",
                    icon = Icons.Rounded.Add,
                    onClick = onAddReview,
                    modifier = Modifier.testTag("reviews_add_button")
                )
            }
        }

        // Architectural Search Input
        item(key = "reviews_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search reviews, tags, genres, takeaways...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reviews_search_input")
            )
        }

        // Category Filter Chips
        item(key = "reviews_categories") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    LumaFilterPill(
                        label = "All (${state.reviews.count { it.category != ReviewCategory.SERIES.name } + series.size})",
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null }
                    )
                }
                items(ReviewCategory.entries) { cat ->
                    LumaFilterPill(
                        label = cat.label,
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        modifier = Modifier.testTag("review_filter_${cat.name.lowercase()}")
                    )
                }
            }
        }

        // Personal Top Lists quick-access card + Mood Filter Chips
        item(key = "reviews_toplists_and_moods") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = { showTopLists = true },
                    shape = RoundedCornerShape(14.dp),
                    color = ext.cardBg,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.EmojiEvents,
                                contentDescription = null,
                                tint = ext.starGold,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Personal Top Lists",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (personalTopLists.isEmpty()) "Create ranked movie, series & book lists"
                                    else "${personalTopLists.size} list(s) • ${personalTopListItems.size} ranked entries",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.Rounded.ChevronRight,
                            contentDescription = "Open top lists",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        LumaFilterPill(
                            label = "Top Rated 8+",
                            selected = topRatedOnly,
                            onClick = { topRatedOnly = !topRatedOnly }
                        )
                    }
                    item {
                        LumaFilterPill(
                            label = "All Moods",
                            selected = selectedMood == null,
                            onClick = { selectedMood = null }
                        )
                    }
                    items(REVIEW_MOOD_PRESETS) { mood ->
                        LumaFilterPill(
                            label = mood,
                            selected = selectedMood == mood,
                            onClick = { selectedMood = if (selectedMood == mood) null else mood }
                        )
                    }
                }
            }
        }

        // Action Pills for AI Import Movies / AI Import Series
        if (selectedCategory == ReviewCategory.MOVIES || selectedCategory == ReviewCategory.SERIES) {
            item(key = "reviews_ai_import_action") {
                if (selectedCategory == ReviewCategory.MOVIES) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .clickable { showMovieImport = true }
                            .testTag("ai_movie_import_button"),
                        shape = RoundedCornerShape(13.dp),
                        color = ext.heroSageBg,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                "AI Import Movies",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .clickable { showAiImport = true }
                            .testTag("ai_import_button"),
                        shape = RoundedCornerShape(13.dp),
                        color = ext.heroSageBg,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                "AI Import",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Series section
        if (selectedCategory == null || selectedCategory == ReviewCategory.SERIES) {
            item(key = "reviews_series_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Series",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .clickable { showAddSeries = true }
                            .testTag("add_series_button"),
                        shape = RoundedCornerShape(11.dp),
                        color = ext.stoneButtonBg,
                        border = BorderStroke(1.dp, ext.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "Series",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (showAddSeries) {
                    AddSeriesDialog(
                        existingSeries = series,
                        onDismiss = { showAddSeries = false },
                        onSave = { s ->
                            onAddSeries(s)
                            showAddSeries = false
                        }
                    )
                }
                editingSeries?.let { selected ->
                    EditSeriesDialog(
                        series = selected,
                        existingSeries = series,
                        onDismiss = { editingSeries = null },
                        onSave = { updated ->
                            onAddSeries(updated)
                            editingSeries = null
                        }
                    )
                }
            }
            items(visibleSeries, key = { it.id }) { s ->
                SeriesCoverCard(
                    series = s,
                    reviews = state.reviews,
                    onOpen = { openSeriesId = s.id },
                    onEdit = { editingSeries = s },
                    onDelete = { onDeleteSeries(s.id) }
                )
            }
        }

        if (filtered.isEmpty() && !((selectedCategory == null || selectedCategory == ReviewCategory.SERIES) && visibleSeries.isNotEmpty())) {
            item(key = "reviews_empty") {
                LumaEmptyState(
                    title = if (state.reviews.isEmpty() && series.isEmpty()) "No reviews saved yet" else "No matching reviews",
                    subtitle = "Review movies, series, books, lectures, study topics, or projects — directly or after completing a scheduled task or Freestyle session.",
                    actionLabel = "Write a Review",
                    onAction = onAddReview,
                    icon = Icons.Rounded.Star
                )
            }
        } else {
            items(filtered.filter { it.category == ReviewCategory.MOVIES.name }, key = { it.id }) { movie ->
                MovieCoverCard(
                    movie = movie,
                    onEdit = { onEditReview(movie) },
                    onDelete = { onDeleteReview(movie.id) }
                )
            }
            items(filtered.filter { it.category != ReviewCategory.MOVIES.name }, key = { it.id }) { rev ->
                EditorialReviewCard(
                    rev = rev,
                    onEdit = { onEditReview(rev) },
                    onDelete = { onDeleteReview(rev.id) }
                )
            }
        }
    }
}

@Composable
private fun EditorialReviewCard(
    rev: ReviewEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalLumaColors.current
    val catLabel = ReviewCategory.entries.firstOrNull { it.name == rev.category }?.label
        ?: rev.customCategory.ifBlank { rev.category }
    val isMediaReview = rev.category == ReviewCategory.MOVIES.name || rev.category == ReviewCategory.SERIES.name

    LumaCard(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit)
            .testTag("review_card_${rev.id}"),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(13.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (!rev.coverUri.isNullOrBlank()) {
                AsyncImage(
                    model = rev.coverUri,
                    contentDescription = "Cover image for ${rev.title}",
                    modifier = Modifier
                        .width(74.dp)
                        .height(106.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = rev.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (rev.trackCompletion && rev.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                    )
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete review",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Rating stars + numeric score + date
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!isMediaReview) {
                        repeat(5) { idx ->
                            Icon(
                                imageVector = if (idx < rev.rating.toInt()) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = null,
                                tint = ext.starGold,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = ext.starGold,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = if (isMediaReview) String.format(Locale.US, "%.1f/10", rev.rating)
                        else String.format(Locale.US, "%.1f", rev.rating),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "• ${rev.dateIso}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val metaDetails = buildList {
                    add(catLabel)
                    if (rev.category == ReviewCategory.EXAMS.name) {
                        if (rev.difficulty.isNotBlank()) add(rev.difficulty)
                        if (rev.emotionalReaction.isNotBlank()) add(rev.emotionalReaction)
                    } else if (rev.genre.isNotBlank()) {
                        add(rev.genre)
                    }
                }.joinToString(" • ")

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = ext.stoneButtonBg
                    ) {
                        Text(
                            text = metaDetails,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (rev.trackCompletion) {
                        val compColor = if (rev.isCompleted) ext.success else ext.danger
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = compColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (rev.isCompleted) "Completed" else "Not completed",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = compColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (rev.needsRevision) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = ext.danger.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Needs Revision",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ext.danger,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        if (rev.writtenReview.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = rev.writtenReview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Two-column Good Things / Bad Things layout (matching reference!)
        val hasGood = rev.goodThings.isNotBlank()
        val hasBad = rev.badThings.isNotBlank()
        if (hasGood || hasBad) {
            Spacer(Modifier.height(10.dp))
            LumaDivider()
            Spacer(Modifier.height(10.dp))
            if (hasGood && hasBad) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "+ Good Things",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ext.success
                        )
                        Text(
                            rev.goodThings,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "− Bad Things",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ext.danger
                        )
                        Text(
                            rev.badThings,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (hasGood) {
                Text(
                    "+ Good Things",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ext.success
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    rev.goodThings,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    "− Bad Things",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ext.danger
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    rev.badThings,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (rev.keyTakeaways.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Takeaways: ${rev.keyTakeaways}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        val tags = rev.tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(tags) { tag ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ext.heroSageBg
                    ) {
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
