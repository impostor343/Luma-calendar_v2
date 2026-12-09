package io.github.impostor343.luma.ui.screens.reviews

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.ReviewEntity
import io.github.impostor343.luma.data.db.SeriesEntity
import io.github.impostor343.luma.data.model.ReviewCategory
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaExpandable
import io.github.impostor343.luma.ui.components.LumaMotion
import io.github.impostor343.luma.ui.components.rememberReducedMotion
import io.github.impostor343.luma.ui.theme.LocalLumaColors

/** Average of all saved reviews for one episode, or null if the episode has no rating yet. */
fun episodeRatingFor(
    reviews: List<ReviewEntity>,
    seriesTitle: String,
    season: Int,
    episode: Int,
    seriesId: String? = null
): Float? {
    val legacyRef = "S${season}E$episode"
    val paddedRef = "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
    val rated = reviews.filter { review ->
        if (review.category != ReviewCategory.SERIES.name) return@filter false
        val ref = review.episodeRef
        when {
            seriesId != null && ref.startsWith(seriesId) -> {
                val suffix = ref.removePrefix(seriesId)
                suffix == legacyRef || suffix == paddedRef
            }
            seriesId != null && review.seriesId == seriesId -> {
                ref == legacyRef || ref == paddedRef
            }
            else -> review.title.equals(seriesTitle, ignoreCase = true) && (ref == legacyRef || ref == paddedRef)
        }
    }
    val scored = rated.filter { it.rating > 0f }
    return if (scored.isEmpty()) null else scored.map { it.rating }.average().toFloat()
}

/** Season rating = average of its rated episodes. */
fun seasonRatingFor(reviews: List<ReviewEntity>, seriesTitle: String, season: Int, episodeCount: Int, seriesId: String? = null): Float? {
    val eps = (1..episodeCount).mapNotNull { episodeRatingFor(reviews, seriesTitle, season, it, seriesId) }
    return if (eps.isEmpty()) null else eps.average().toFloat()
}

/** Series rating = average of its rated seasons. */
fun seriesRatingFor(reviews: List<ReviewEntity>, seriesTitle: String, counts: List<Int>, seriesId: String? = null): Float? {
    val seasons = counts.mapIndexedNotNull { i, n -> seasonRatingFor(reviews, seriesTitle, i + 1, n, seriesId) }
    return if (seasons.isEmpty()) null else seasons.average().toFloat()
}

/** Opens from a series card: seasons first; tap a season to expand its episodes and rate them. */
@Composable
fun SeriesDetailScreen(
    series: SeriesEntity,
    reviews: List<ReviewEntity>,
    onBack: () -> Unit,
    onRateEpisode: (Int, Int) -> Unit
) {
    val ext = LocalLumaColors.current
    val reducedMotion = rememberReducedMotion()
    val counts = series.seasonEpisodesCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
    var expanded by remember { mutableStateOf(setOf<Int>()) }
    val overall = seriesRatingFor(reviews, series.title, counts, series.id)
    val ratedSeasons = counts.indices.count { seasonRatingFor(reviews, series.title, it + 1, counts[it], series.id) != null }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        series.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Series ID ${series.id}" +
                            listOf(series.genre, series.releaseYear).filter { it.isNotBlank() }.joinToString(" • ").let {
                                if (it.isNotBlank()) " • $it" else ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            LumaCard(
                modifier = Modifier.testTag("series_overall_rating"),
                containerColor = ext.heroSageBg,
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            ) {
                Text(
                    "Series rating",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (overall != null) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = null,
                            tint = ext.starGold,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        overall?.let { "%.1f / 10".format(it) } ?: "Not rated yet",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Average of $ratedSeasons rated seasons",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(counts.indices.toList(), key = { it }) { i ->
            val season = i + 1
            val epCount = counts[i]
            val rating = seasonRatingFor(reviews, series.title, season, epCount, series.id)
            val ratedEps = (1..epCount).count { episodeRatingFor(reviews, series.title, season, it, series.id) != null }
            val isCompletedSeason = epCount > 0 && ratedEps >= epCount
            val isOngoingSeason = ratedEps in 1 until epCount
            val isOpen = season in expanded
            val chevronAngle by animateFloatAsState(
                targetValue = if (isOpen) 180f else 0f,
                animationSpec = tween(if (reducedMotion) 0 else LumaMotion.FAST_MS),
                label = "season_chevron"
            )

            val seasonGreen = Color(0xFF16A34A)
            val seasonPurple = Color(0xFF7C3AED)
            val seasonBadgeBg = when {
                isCompletedSeason -> seasonGreen
                isOngoingSeason -> seasonPurple
                else -> ext.stoneButtonBg
            }
            val seasonBadgeText = if (isCompletedSeason || isOngoingSeason) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            val seasonCardTint = when {
                isCompletedSeason -> seasonGreen.copy(alpha = if (ext.isDark) 0.14f else 0.08f)
                isOngoingSeason -> seasonPurple.copy(alpha = if (ext.isDark) 0.16f else 0.08f)
                else -> ext.cardBg
            }
            val seasonBorderTint = when {
                isCompletedSeason -> seasonGreen.copy(alpha = 0.45f)
                isOngoingSeason -> seasonPurple.copy(alpha = 0.45f)
                else -> ext.cardBorder
            }

            LumaCard(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { expanded = if (isOpen) expanded - season else expanded + season }
                    .testTag("season_$season"),
                containerColor = seasonCardTint,
                borderColor = seasonBorderTint,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = seasonBadgeBg
                    ) {
                        Text(
                            text = "S$season",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = seasonBadgeText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "Season $season",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (isCompletedSeason) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = seasonGreen
                                ) {
                                    Text(
                                        text = "Completed",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            } else if (isOngoingSeason) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = seasonPurple
                                ) {
                                    Text(
                                        text = "Ongoing",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            "$epCount episodes • $ratedEps rated",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            rating?.let { "%.1f / 10".format(it) } ?: "—",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                isCompletedSeason -> seasonGreen
                                isOngoingSeason -> seasonPurple
                                rating != null -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (isOpen) "Collapse" else "Expand",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(chevronAngle)
                        )
                    }
                }

                LumaExpandable(visible = isOpen) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        LumaDivider()
                        (1..epCount).forEach { ep ->
                            val r = episodeRatingFor(reviews, series.title, season, ep, series.id)
                            val isReviewed = r != null
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onRateEpisode(season, ep) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .testTag("episode_S${season}E$ep"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isReviewed) seasonGreen else ext.stoneButtonBg
                                ) {
                                    Text(
                                        text = "E$ep",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isReviewed) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    "Episode $ep",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isReviewed) FontWeight.SemiBold else FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isReviewed) seasonGreen.copy(alpha = 0.16f) else ext.stoneButtonBg
                                ) {
                                    Text(
                                        r?.let { "%.1f / 10".format(it) } ?: "Rate",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isReviewed) seasonGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            if (ep < epCount) LumaDivider()
                        }
                    }
                }
            }
        }
    }
}
