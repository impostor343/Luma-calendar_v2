package io.github.impostor343.luma.ui.screens.reviews

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.impostor343.luma.data.db.PersonalTopListEntity
import io.github.impostor343.luma.data.db.PersonalTopListItemEntity
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.db.SeriesEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.ui.components.*
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import io.github.impostor343.luma.ui.theme.parseHexColor
import java.util.Locale
import java.util.UUID

internal val REVIEW_MOOD_PRESETS = listOf(
    "Mind-Blown",
    "Cozy",
    "Emotional",
    "Thrilling",
    "Inspiring",
    "Dark",
    "Funny",
    "Nostalgic"
)

internal fun matchesReviewMood(rev: ReviewEntity, mood: String): Boolean {
    val needle = mood.trim().lowercase(Locale.US)
    if (needle.isBlank()) return true
    return rev.emotionalReaction.lowercase(Locale.US).contains(needle) ||
        rev.tagsCsv.lowercase(Locale.US).contains(needle) ||
        rev.genre.lowercase(Locale.US).contains(needle) ||
        rev.writtenReview.lowercase(Locale.US).contains(needle)
}

internal fun matchesSeriesMood(series: SeriesEntity, reviews: List<ReviewEntity>, mood: String): Boolean {
    val needle = mood.trim().lowercase(Locale.US)
    if (needle.isBlank()) return true
    return reviews.any { rev ->
        rev.category == ReviewCategory.SERIES.name &&
            (rev.seriesId == series.id || rev.title.equals(series.title, ignoreCase = true)) &&
            matchesReviewMood(rev, mood)
    }
}

private val TOP_LIST_ACCENTS = listOf(
    "#4F46E5",
    "#0D9488",
    "#D97706",
    "#DC2626",
    "#7C3AED",
    "#059669"
)

@Composable
internal fun PersonalTopListsScreen(
    lists: List<PersonalTopListEntity>,
    allItems: List<PersonalTopListItemEntity>,
    reviews: List<ReviewEntity>,
    series: List<SeriesEntity>,
    onBack: () -> Unit,
    onSaveList: (PersonalTopListEntity) -> Unit,
    onDeleteList: (String) -> Unit,
    onSaveItem: (PersonalTopListItemEntity) -> Unit,
    onDeleteItem: (String) -> Unit,
    onReorderItems: (String, List<String>) -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalLumaColors.current
    var openListId by remember { mutableStateOf<String?>(null) }
    var editingList by remember { mutableStateOf<PersonalTopListEntity?>(null) }
    var showListDialog by remember { mutableStateOf(false) }

    val openList = lists.firstOrNull { it.id == openListId }
    if (openList != null) {
        PersonalTopListDetailScreen(
            list = openList,
            items = allItems.filter { it.listId == openList.id }.sortedBy { it.rankOrder },
            reviews = reviews,
            series = series,
            onBack = { openListId = null },
            onEditList = {
                editingList = openList
                showListDialog = true
            },
            onSaveItem = onSaveItem,
            onDeleteItem = onDeleteItem,
            onReorderItems = { orderedIds -> onReorderItems(openList.id, orderedIds) }
        )
        if (showListDialog) {
            TopListEditorDialog(
                initial = editingList,
                onDismiss = { showListDialog = false },
                onSave = {
                    onSaveList(it)
                    showListDialog = false
                }
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "toplists_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CURATED RANKINGS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Personal Top Lists",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                LumaPrimaryButton(
                    text = "New List",
                    icon = Icons.Rounded.Add,
                    onClick = {
                        editingList = null
                        showListDialog = true
                    }
                )
            }
        }

        if (lists.isEmpty()) {
            item(key = "toplists_empty") {
                LumaEmptyState(
                    title = "No personal top lists yet",
                    subtitle = "Create ranked lists like \"Top 10 Sci-Fi Movies\", \"Comfort Rewatches\", or \"Best Series of 2026\" from your library or custom picks.",
                    actionLabel = "Create First List",
                    onAction = {
                        editingList = null
                        showListDialog = true
                    },
                    icon = Icons.Rounded.EmojiEvents
                )
            }
        } else {
            items(lists, key = { it.id }) { list ->
                val listItems = allItems.filter { it.listId == list.id }.sortedBy { it.rankOrder }
                val accent = parseHexColor(list.accentHex)
                LumaCard(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { openListId = list.id },
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                LumaPillBadge(label = list.categoryScope, color = accent)
                                if (list.moodTag.isNotBlank()) {
                                    LumaPillBadge(label = list.moodTag, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Text(list.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (list.description.isNotBlank()) {
                                Text(
                                    text = list.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = if (listItems.isEmpty()) "0 entries • Tap to rank items"
                                else "${listItems.size} ranked • #1 ${listItems.first().title}",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column {
                            IconButton(
                                onClick = {
                                    editingList = list
                                    showListDialog = true
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit list", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { onDeleteList(list.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete list",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showListDialog) {
        TopListEditorDialog(
            initial = editingList,
            onDismiss = { showListDialog = false },
            onSave = {
                onSaveList(it)
                showListDialog = false
            }
        )
    }
}

@Composable
private fun PersonalTopListDetailScreen(
    list: PersonalTopListEntity,
    items: List<PersonalTopListItemEntity>,
    reviews: List<ReviewEntity>,
    series: List<SeriesEntity>,
    onBack: () -> Unit,
    onEditList: () -> Unit,
    onSaveItem: (PersonalTopListItemEntity) -> Unit,
    onDeleteItem: (String) -> Unit,
    onReorderItems: (List<String>) -> Unit
) {
    BackHandler(onBack = onBack)
    val ext = LocalLumaColors.current
    val accent = parseHexColor(list.accentHex)
    var showAddItemDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "toplist_detail_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LumaPillBadge(label = list.categoryScope, color = accent)
                        if (list.moodTag.isNotBlank()) LumaPillBadge(label = list.moodTag, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(list.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onEditList) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit list")
                }
            }
        }

        item(key = "toplist_add_btn") {
            LumaPrimaryButton(
                text = "Add Ranked Entry",
                icon = Icons.Rounded.Add,
                onClick = { showAddItemDialog = true },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (items.isEmpty()) {
            item(key = "toplist_items_empty") {
                LumaEmptyState(
                    title = "Your list is empty",
                    subtitle = "Pick from your reviewed Movies, Series, or Books — or type any custom entry — and rank them #1, #2, #3...",
                    actionLabel = "Add First Entry",
                    onAction = { showAddItemDialog = true },
                    icon = Icons.Rounded.FormatListNumbered
                )
            }
        } else {
            itemsIndexed(items, key = { _, it -> it.id }) { idx, entry ->
                val rankColor = when (idx) {
                    0 -> ext.starGold
                    1 -> MaterialTheme.colorScheme.primary
                    2 -> ext.warning
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                LumaCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = rankColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, rankColor.copy(alpha = 0.45f)),
                            modifier = Modifier.widthIn(min = 38.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "#${idx + 1}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = rankColor
                                )
                            }
                        }
                        if (!entry.coverUri.isNullOrBlank()) {
                            AsyncImage(
                                model = entry.coverUri,
                                contentDescription = entry.title,
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(62.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            val subLine = buildList {
                                if (entry.rating > 0f) add("★ ${String.format(Locale.US, "%.1f", entry.rating)}")
                                add(entry.itemType)
                            }.joinToString(" • ")
                            Text(subLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (entry.note.isNotBlank()) {
                                Text(entry.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                enabled = idx > 0,
                                onClick = {
                                    val mutable = items.map { it.id }.toMutableList()
                                    val moved = mutable.removeAt(idx)
                                    mutable.add(idx - 1, moved)
                                    onReorderItems(mutable)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                enabled = idx < items.lastIndex,
                                onClick = {
                                    val mutable = items.map { it.id }.toMutableList()
                                    val moved = mutable.removeAt(idx)
                                    mutable.add(idx + 1, moved)
                                    onReorderItems(mutable)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onDeleteItem(entry.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddItemDialog) {
        AddTopListItemDialog(
            list = list,
            nextRank = items.size + 1,
            reviews = reviews,
            series = series,
            onDismiss = { showAddItemDialog = false },
            onSave = {
                onSaveItem(it)
                showAddItemDialog = false
            }
        )
    }
}

@Composable
private fun TopListEditorDialog(
    initial: PersonalTopListEntity?,
    onDismiss: () -> Unit,
    onSave: (PersonalTopListEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var scope by remember { mutableStateOf(initial?.categoryScope ?: "ALL") }
    var moodTag by remember { mutableStateOf(initial?.moodTag.orEmpty()) }
    var accentHex by remember { mutableStateOf(initial?.accentHex ?: TOP_LIST_ACCENTS.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text(if (initial == null) "New Personal Top List" else "Edit Top List", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("List Title *") },
                    placeholder = { Text("e.g., Top 10 Mind-Bending Movies") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Category Focus", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("ALL", "MOVIES", "SERIES", "BOOKS")) { sc ->
                        LumaFilterPill(label = sc, selected = scope == sc, onClick = { scope = sc })
                    }
                }
                Text("Mood Vibe (optional)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        LumaFilterPill(label = "Any", selected = moodTag.isBlank(), onClick = { moodTag = "" })
                    }
                    items(REVIEW_MOOD_PRESETS) { m ->
                        LumaFilterPill(label = m, selected = moodTag == m, onClick = { moodTag = if (moodTag == m) "" else m })
                    }
                }
                Text("Accent Color", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TOP_LIST_ACCENTS.forEach { hex ->
                        val c = parseHexColor(hex)
                        Surface(
                            onClick = { accentHex = hex },
                            shape = CircleShape,
                            color = c,
                            border = if (accentHex == hex) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else null,
                            modifier = Modifier.size(30.dp)
                        ) {}
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.trim().isNotEmpty(),
                onClick = {
                    onSave(
                        PersonalTopListEntity(
                            id = initial?.id ?: "tlist_${UUID.randomUUID().toString().take(10)}",
                            title = title.trim(),
                            description = description.trim(),
                            categoryScope = scope,
                            moodTag = moodTag,
                            accentHex = accentHex,
                            createdAt = initial?.createdAt ?: System.currentTimeMillis()
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Save List")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddTopListItemDialog(
    list: PersonalTopListEntity,
    nextRank: Int,
    reviews: List<ReviewEntity>,
    series: List<SeriesEntity>,
    onDismiss: () -> Unit,
    onSave: (PersonalTopListItemEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var search by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var itemType by remember { mutableStateOf("CUSTOM") }
    var refId by remember { mutableStateOf<String?>(null) }
    var rating by remember { mutableFloatStateOf(0f) }
    var coverUri by remember { mutableStateOf<String?>(null) }

    val libraryCandidates = remember(reviews, series, list.categoryScope, search) {
        val q = search.trim().lowercase(Locale.US)
        val fromSeries = if (list.categoryScope == "ALL" || list.categoryScope == "SERIES") {
            series.map { s ->
                val epRatings = reviews.filter { it.category == ReviewCategory.SERIES.name && (it.seriesId == s.id || it.title.equals(s.title, ignoreCase = true)) && it.rating > 0f }
                val avg = if (epRatings.isNotEmpty()) epRatings.map { it.rating }.average().toFloat() else 0f
                PersonalTopListItemEntity(
                    id = "cand_s_${s.id}",
                    listId = list.id,
                    rankOrder = nextRank,
                    itemType = "SERIES",
                    refId = s.id,
                    title = s.title,
                    rating = avg,
                    coverUri = s.coverUri
                )
            }
        } else emptyList()

        val fromReviews = reviews
            .filter { rev ->
                rev.category != ReviewCategory.SERIES.name && when (list.categoryScope) {
                    "MOVIES" -> rev.category == ReviewCategory.MOVIES.name
                    "BOOKS" -> rev.category == ReviewCategory.BOOKS.name
                    "SERIES" -> false
                    else -> true
                }
            }
            .distinctBy { it.title.trim().lowercase(Locale.US) }
            .map { r ->
                PersonalTopListItemEntity(
                    id = "cand_r_${r.id}",
                    listId = list.id,
                    rankOrder = nextRank,
                    itemType = "REVIEW",
                    refId = r.id,
                    title = r.title,
                    rating = r.rating,
                    coverUri = r.coverUri
                )
            }

        (fromSeries + fromReviews)
            .filter { q.isBlank() || it.title.lowercase(Locale.US).contains(q) }
            .sortedByDescending { it.rating }
            .take(18)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = { Text("Add #$nextRank Entry", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search your Movies, Series & Reviews...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (libraryCandidates.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(libraryCandidates, key = { it.id }) { cand ->
                            val selected = title == cand.title && refId == cand.refId
                            LumaFilterPill(
                                label = if (cand.rating > 0f) "${cand.title.take(18)} (${String.format(Locale.US, "%.1f", cand.rating)})" else cand.title.take(20),
                                selected = selected,
                                onClick = {
                                    title = cand.title
                                    itemType = cand.itemType
                                    refId = cand.refId
                                    rating = cand.rating
                                    coverUri = cand.coverUri
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        if (refId != null) {
                            refId = null
                            itemType = "CUSTOM"
                        }
                    },
                    label = { Text("Title *") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Why it's #$nextRank (optional)") },
                    minLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.trim().isNotEmpty(),
                onClick = {
                    onSave(
                        PersonalTopListItemEntity(
                            id = "titem_${UUID.randomUUID().toString().take(10)}",
                            listId = list.id,
                            rankOrder = nextRank,
                            itemType = itemType,
                            refId = refId,
                            title = title.trim(),
                            note = note.trim(),
                            rating = rating,
                            coverUri = coverUri
                        )
                    )
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Add to List")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
