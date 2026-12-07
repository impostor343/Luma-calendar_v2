package io.github.impostor343.luma.ui.screens.diary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.DiaryEntryEntity
import io.github.impostor343.luma.data.model.DiaryMood
import io.github.impostor343.luma.ui.LumaUiState
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaEmptyState
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.LumaScreenHeader
import io.github.impostor343.luma.ui.components.formatTimeMinutes
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DiaryScreen(
    state: LumaUiState,
    filterDateIso: String?,
    onClearDateFilter: () -> Unit,
    onAddEntry: (String) -> Unit,
    onOpenEntry: (DiaryEntryEntity) -> Unit,
    onDeleteEntry: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedMood by remember { mutableStateOf<DiaryMood?>(null) }

    val filtered = remember(state.diaryEntries, filterDateIso, searchQuery, selectedMood) {
        val q = searchQuery.trim().lowercase()
        state.diaryEntries.filter { entry ->
            val matchesDate = filterDateIso.isNullOrBlank() || entry.dateIso == filterDateIso
            val matchesMood = selectedMood == null || entry.mood.equals(selectedMood!!.name, ignoreCase = true)
            val matchesQuery = q.isBlank() ||
                entry.title.lowercase().contains(q) ||
                entry.body.lowercase().contains(q) ||
                entry.tagsCsv.lowercase().contains(q)
            matchesDate && matchesMood && matchesQuery
        }
    }

    val groupedByDate = remember(filtered) {
        filtered
            .groupBy { it.dateIso }
            .toSortedMap(compareByDescending { it })
    }

    val ext = LocalLumaColors.current
    val activeDateForNew = filterDateIso?.ifBlank { null } ?: state.todayIso

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LumaScreenHeader(
                eyebrow = "Journal",
                title = "Diary",
                subtitle = "Quiet daily reflections • synced privately to Calendar"
            ) {
                LumaPrimaryButton(
                    text = "Write",
                    icon = Icons.Rounded.Edit,
                    onClick = { onAddEntry(activeDateForNew) },
                    modifier = Modifier.testTag("diary_add_button")
                )
            }
        }

        if (!filterDateIso.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Showing ${formatPrettyDate(filterDateIso)}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        TextButton(onClick = onClearDateFilter) {
                            Text("Show All")
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search diary entries or tags...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("diary_search_input")
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    LumaFilterPill(
                        label = "All (${state.diaryEntries.size})",
                        selected = selectedMood == null,
                        onClick = { selectedMood = null }
                    )
                }
                items(DiaryMood.entries) { mood ->
                    LumaFilterPill(
                        label = mood.label,
                        selected = selectedMood == mood,
                        onClick = { selectedMood = if (selectedMood == mood) null else mood },
                        modifier = Modifier.testTag("diary_mood_filter_${mood.name.lowercase()}")
                    )
                }
            }
        }

        if (groupedByDate.isEmpty()) {
            item {
                LumaEmptyState(
                    title = if (state.diaryEntries.isEmpty()) "Your diary is empty" else "No matching diary entries",
                    subtitle = "Log timely thoughts throughout your day. Calendar only displays a clean 'Diary entry' label — tapping it brings you right back here.",
                    actionLabel = "Write First Entry",
                    onAction = { onAddEntry(activeDateForNew) },
                    icon = Icons.AutoMirrored.Rounded.MenuBook
                )
            }
        } else {
            groupedByDate.forEach { (dateIso, dayEntries) ->
                item(key = "header_$dateIso") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (dateIso == state.todayIso) "Today • ${formatPrettyDate(dateIso)}"
                            else formatPrettyDate(dateIso),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = { onAddEntry(dateIso) }) {
                            Text("+ Add time entry")
                        }
                    }
                }

                items(dayEntries.sortedByDescending { it.timeMinutes }, key = { it.id }) { entry ->
                    val moodLabel = DiaryMood.entries
                        .firstOrNull { it.name.equals(entry.mood, ignoreCase = true) }
                        ?.label ?: entry.mood

                    LumaCard(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onOpenEntry(entry) }
                            .testTag("diary_card_${entry.id}"),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Text(
                                    text = formatTimeMinutes(entry.timeMinutes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ext.stoneButtonBg
                                ) {
                                    Text(
                                        text = moodLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onDeleteEntry(entry.id) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete diary entry",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (entry.title.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = entry.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )

                        val tags = entry.tagsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        if (tags.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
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
            }
        }
    }
}

private fun formatPrettyDate(dateIso: String): String {
    return runCatching {
        LocalDate.parse(dateIso).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()))
    }.getOrDefault(dateIso)
}
