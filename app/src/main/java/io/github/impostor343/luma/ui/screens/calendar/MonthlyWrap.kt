package io.github.impostor343.luma.ui.screens.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.scoring.DayScore
import io.github.impostor343.luma.scoring.LumaScoring
import io.github.impostor343.luma.scoring.MonthWrap
import io.github.impostor343.luma.scoring.WrapBlockMetric
import io.github.impostor343.luma.scoring.WrapImprovementCard
import io.github.impostor343.luma.scoring.WrapSourceMetric
import io.github.impostor343.luma.ui.components.LumaAnimatedProgressBar
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaEmptyState
import io.github.impostor343.luma.ui.components.LumaMascotImage
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class WrapChapter(val title: String) {
    SPOTLIGHT("Spotlight"),
    POINTS("Points Flow"),
    RHYTHM("Rhythm"),
    ACTION_LAB("Action Lab")
}

private enum class PointsFilter(val label: String) {
    ALL("All"),
    EARNED("Earned (+)"),
    SPENT("Spent / Lost (-)")
}

/** Calendar Wrap tab: interactive archive of months and swipeable 4-chapter Monthly Wrap experience. */
@Composable
fun MonthlyWrapPanel(months: List<MonthWrap>, modifier: Modifier = Modifier) {
    var openYearMonth by remember { mutableStateOf<String?>(null) }
    val current = remember(months, openYearMonth) {
        openYearMonth?.let { ym -> months.firstOrNull { it.yearMonth == ym } }
    }
    if (current == null) {
        MonthlyWrapGrid(
            months = months,
            onOpen = { openYearMonth = it.yearMonth },
            modifier = modifier
        )
    } else {
        MonthWrapDetail(
            wrap = current,
            onBack = { openYearMonth = null },
            modifier = modifier
        )
    }
}

@Composable
fun MonthlyWrapGrid(
    months: List<MonthWrap>,
    onOpen: (MonthWrap) -> Unit,
    modifier: Modifier = Modifier
) {
    if (months.isEmpty()) {
        Column(modifier = modifier.padding(top = 8.dp)) {
            LumaEmptyState(
                title = "Monthly wrap is waiting",
                subtitle = "Your interactive monthly wrap unlocks once you track tasks, lectures, or study sessions.",
                icon = Icons.Rounded.AutoAwesome
            )
        }
        return
    }

    val featured = months.first()
    val archive = months.drop(1)

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "featured_${featured.yearMonth}", span = { GridItemSpan(2) }) {
            FeaturedMonthSpotlightCard(wrap = featured, onClick = { onOpen(featured) })
        }

        if (archive.isNotEmpty()) {
            item(key = "archive_heading", span = { GridItemSpan(2) }) {
                Text(
                    text = "PAST MONTHS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                )
            }
            items(archive, key = { it.yearMonth }) { wrap ->
                MonthArchiveCard(wrap = wrap, onClick = { onOpen(wrap) })
            }
        }
    }
}

@Composable
private fun FeaturedMonthSpotlightCard(wrap: MonthWrap, onClick: () -> Unit) {
    val ext = LocalLumaColors.current
    val face = faceFor(wrap.percent)
    val scoreColor = scoreBandColor(wrap.percent)
    val delta = if (wrap.percent != null && wrap.previousPercent != null) wrap.percent - wrap.previousPercent else null

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = ext.cardBg,
        border = BorderStroke(1.dp, scoreColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            scoreColor.copy(alpha = 0.14f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                            Color.Transparent
                        )
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LumaPillBadge(label = "LATEST WRAP", color = MaterialTheme.colorScheme.primary)
                            if (delta != null) {
                                LumaPillBadge(
                                    label = "${if (delta >= 0) "+" else ""}$delta% vs prev",
                                    color = if (delta >= 0) ext.success else ext.danger
                                )
                            }
                        }
                        Text(
                            text = monthLabel(wrap.yearMonth),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (wrap.personaTitle.isNotBlank()) {
                            Text(
                                text = wrap.personaTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = scoreColor
                            )
                        }
                        Text(
                            text = wrap.personaSubtitle.ifBlank { "${wrap.daysScored} days scored" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(10.dp))

                    AnimatedScoreRing(
                        percent = wrap.percent,
                        color = scoreColor,
                        size = 96.dp,
                        strokeWidth = 8.dp
                    ) {
                        LumaMascotImage(expression = face, size = 64.dp)
                    }
                }

                // Quick Points Earned vs Spent preview strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniMetricChip(
                        label = "Score",
                        value = wrap.percent?.let { "$it%" } ?: "--",
                        tint = scoreColor,
                        modifier = Modifier.weight(1f)
                    )
                    MiniMetricChip(
                        label = "Earned",
                        value = "+${wrap.totalEarnedPoints.roundToInt()}",
                        tint = ext.success,
                        modifier = Modifier.weight(1f)
                    )
                    MiniMetricChip(
                        label = "Spent/Lost",
                        value = "-${wrap.totalSpentPoints.roundToInt()}",
                        tint = ext.danger,
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Open Interactive 4-Chapter Wrap",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open wrap",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthArchiveCard(wrap: MonthWrap, onClick: () -> Unit) {
    val ext = LocalLumaColors.current
    val face = faceFor(wrap.percent)
    val scoreColor = scoreBandColor(wrap.percent)
    val delta = if (wrap.percent != null && wrap.previousPercent != null) wrap.percent - wrap.previousPercent else null

    LumaCard(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = monthShortLabel(wrap.yearMonth),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            AnimatedScoreRing(
                percent = wrap.percent,
                color = scoreColor,
                size = 74.dp,
                strokeWidth = 6.dp
            ) {
                LumaMascotImage(expression = face, size = 50.dp)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = wrap.percent?.let { "$it%" } ?: "--",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.ExtraBold,
                    color = scoreColor
                )
                if (delta != null) {
                    Text(
                        text = "${if (delta >= 0) "▲" else "▼"}${abs(delta)}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Bold,
                        color = if (delta >= 0) ext.success else ext.danger
                    )
                }
            }
            Text(
                text = "${wrap.daysScored}d · ${wrap.daysAtOrAbove70} strong",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MonthWrapDetail(
    wrap: MonthWrap,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val ext = LocalLumaColors.current
    val scope = rememberCoroutineScope()
    val chapters = WrapChapter.entries
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { chapters.size })

    var pointsFilter by remember(wrap.yearMonth) { mutableStateOf(PointsFilter.ALL) }
    var committedMissionIds by remember(wrap.yearMonth) { mutableStateOf<Set<String>>(emptySet()) }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Interactive Story Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = CircleShape,
                    color = ext.cardSoftBg,
                    border = BorderStroke(1.dp, ext.cardBorder),
                    modifier = Modifier.size(36.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "All months",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = monthLabel(wrap.yearMonth),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Swipe or tap chapters • ${pagerState.currentPage + 1}/${chapters.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Step navigation arrows
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = {
                        if (pagerState.currentPage > 0) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        }
                    },
                    enabled = pagerState.currentPage > 0,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous chapter", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = {
                        if (pagerState.currentPage < chapters.lastIndex) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                    },
                    enabled = pagerState.currentPage < chapters.lastIndex,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Next chapter", modifier = Modifier.size(16.dp))
                }
            }
        }

        // Story-style Segmented Progress Bars
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            chapters.forEachIndexed { idx, _ ->
                val active = idx <= pagerState.currentPage
                val barColor by animateColorAsState(
                    targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    animationSpec = tween(250),
                    label = "wrap_step_bar"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(barColor)
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                )
            }
        }

        // Chapter Filter Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            items(chapters.indices.toList()) { idx ->
                val chapter = chapters[idx]
                val selected = pagerState.currentPage == idx
                FilterChip(
                    selected = selected,
                    onClick = { scope.launch { pagerState.animateScrollToPage(idx) } },
                    label = {
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        // Interactive Swipeable 4-Chapter Pager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f),
            pageSpacing = 12.dp
        ) { page ->
            when (chapters[page]) {
                WrapChapter.SPOTLIGHT -> SpotlightChapterPage(
                    wrap = wrap,
                    onJumpToPoints = { filter ->
                        pointsFilter = filter
                        scope.launch { pagerState.animateScrollToPage(WrapChapter.POINTS.ordinal) }
                    },
                    onJumpToActionLab = {
                        scope.launch { pagerState.animateScrollToPage(WrapChapter.ACTION_LAB.ordinal) }
                    }
                )

                WrapChapter.POINTS -> PointsFlowChapterPage(
                    wrap = wrap,
                    filter = pointsFilter,
                    onFilterChange = { pointsFilter = it }
                )

                WrapChapter.RHYTHM -> DailyRhythmChapterPage(wrap = wrap)

                WrapChapter.ACTION_LAB -> ActionLabChapterPage(
                    wrap = wrap,
                    committedIds = committedMissionIds,
                    onToggleCommit = { id ->
                        committedMissionIds = if (id in committedMissionIds) {
                            committedMissionIds - id
                        } else {
                            committedMissionIds + id
                        }
                    }
                )
            }
        }
    }
}

// =====================================================================
// CHAPTER 1: SPOTLIGHT & VIBE
// =====================================================================
@Composable
private fun SpotlightChapterPage(
    wrap: MonthWrap,
    onJumpToPoints: (PointsFilter) -> Unit,
    onJumpToActionLab: () -> Unit
) {
    val ext = LocalLumaColors.current
    val face = faceFor(wrap.percent)
    val scoreColor = scoreBandColor(wrap.percent)
    val netPoints = (wrap.totalEarnedPoints - wrap.totalSpentPoints).roundToInt()
    val delta = if (wrap.percent != null && wrap.previousPercent != null) wrap.percent - wrap.previousPercent else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Immersive Hero Card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, scoreColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                scoreColor.copy(alpha = 0.16f),
                                ext.heroSageBg.copy(alpha = 0.45f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LumaPillBadge(
                    label = wrap.personaTitle.ifBlank { "Monthly Snapshot" }.uppercase(Locale.US),
                    color = scoreColor
                )

                AnimatedScoreRing(
                    percent = wrap.percent,
                    color = scoreColor,
                    size = 136.dp,
                    strokeWidth = 10.dp
                ) {
                    LumaMascotImage(expression = face, size = 90.dp)
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = wrap.percent?.let { "$it%" } ?: "--",
                        style = MaterialTheme.typography.displaySmall.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.Black,
                        color = scoreColor
                    )
                    if (delta != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = (if (delta >= 0) ext.success else ext.danger).copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = if (delta >= 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                                    contentDescription = null,
                                    tint = if (delta >= 0) ext.success else ext.danger,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${if (delta >= 0) "+" else ""}$delta% vs prev",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = FontWeight.Bold,
                                    color = if (delta >= 0) ext.success else ext.danger
                                )
                            }
                        }
                    }
                }

                Text(
                    text = wrap.personaSubtitle.ifBlank { "${wrap.daysScored} days scored this month." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 2x2 Key Performance Tiles
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SpotlightStatCard(
                icon = Icons.AutoMirrored.Rounded.TrendingUp,
                label = "Points Earned",
                value = "+${wrap.totalEarnedPoints.roundToInt()}",
                sub = "${wrap.earnedSources.size} active sources",
                tint = ext.success,
                modifier = Modifier.weight(1f),
                onClick = { onJumpToPoints(PointsFilter.EARNED) }
            )
            SpotlightStatCard(
                icon = Icons.AutoMirrored.Rounded.TrendingDown,
                label = "Points Spent / Lost",
                value = "-${wrap.totalSpentPoints.roundToInt()}",
                sub = "${wrap.spentSources.size} drain sources",
                tint = ext.danger,
                modifier = Modifier.weight(1f),
                onClick = { onJumpToPoints(PointsFilter.SPENT) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SpotlightStatCard(
                icon = Icons.Rounded.LocalFireDepartment,
                label = "Best 70%+ Streak",
                value = "${wrap.longestStrongStreak}d",
                sub = "${wrap.daysAtOrAbove70}/${wrap.daysScored} days ≥ 70%",
                tint = ext.warning,
                modifier = Modifier.weight(1f)
            )
            SpotlightStatCard(
                icon = Icons.Rounded.Bolt,
                label = "Net Balance",
                value = "${if (netPoints >= 0) "+" else ""}$netPoints",
                sub = formatMinutesLong(wrap.minutesBySource.values.sum()),
                tint = if (netPoints >= 0) MaterialTheme.colorScheme.primary else ext.danger,
                modifier = Modifier.weight(1f),
                onClick = { onJumpToPoints(PointsFilter.ALL) }
            )
        }

        // Top Earner & Biggest Drain quick callouts
        val topEarn = wrap.earnedSources.firstOrNull()
        val topDrain = wrap.spentSources.firstOrNull()
        if (topEarn != null || topDrain != null) {
            LumaCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "MONTH HIGHLIGHTS",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                if (topEarn != null) {
                    HighlightRow(
                        icon = iconForSource(topEarn.source, isGain = true),
                        badge = "TOP EARNER",
                        title = topEarn.source,
                        detail = "+${topEarn.points.roundToInt()} pts · ${formatMinutesLong(topEarn.minutes)} (${topEarn.sharePercent}% of gains)",
                        tint = ext.success,
                        onClick = { onJumpToPoints(PointsFilter.EARNED) }
                    )
                }
                if (topEarn != null && topDrain != null) {
                    Spacer(Modifier.height(8.dp))
                    LumaDivider()
                    Spacer(Modifier.height(8.dp))
                }
                if (topDrain != null) {
                    HighlightRow(
                        icon = iconForSource(topDrain.source, isGain = false),
                        badge = "BIGGEST LEAK",
                        title = topDrain.source,
                        detail = "${topDrain.points.roundToInt()} pts · ${formatMinutesLong(topDrain.minutes)} (${topDrain.sharePercent}% of losses)",
                        tint = ext.danger,
                        onClick = { onJumpToPoints(PointsFilter.SPENT) }
                    )
                }
            }
        }

        // Teaser CTA into Action Lab
        val totalRecoverable = wrap.improvementCards.sumOf { it.recoverablePoints }
        if (wrap.improvementCards.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onJumpToActionLab)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Rounded.RocketLaunch,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (totalRecoverable > 0) "Recover up to +$totalRecoverable pts next month" else "Open Next-Month Action Lab",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${wrap.improvementCards.size} tailored missions ready to simulate & commit",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Open Action Lab",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

// =====================================================================
// CHAPTER 2: POINTS FLOW (WHERE POINTS WERE EARNED VS SPENT/LOST)
// =====================================================================
@Composable
private fun PointsFlowChapterPage(
    wrap: MonthWrap,
    filter: PointsFilter,
    onFilterChange: (PointsFilter) -> Unit
) {
    val ext = LocalLumaColors.current
    var expandedSource by remember(wrap.yearMonth) { mutableStateOf<String?>(null) }

    val totalVolume = (wrap.totalEarnedPoints + wrap.totalSpentPoints).coerceAtLeast(1.0)
    val earnRatio = (wrap.totalEarnedPoints / totalVolume).toFloat().coerceIn(0f, 1f)
    val animEarnRatio by animateFloatAsState(
        targetValue = earnRatio,
        animationSpec = tween(650, easing = FastOutSlowInEasing),
        label = "points_balance_bar"
    )

    val displayedMetrics = remember(wrap, filter) {
        when (filter) {
            PointsFilter.ALL -> wrap.earnedSources + wrap.spentSources
            PointsFilter.EARNED -> wrap.earnedSources
            PointsFilter.SPENT -> wrap.spentSources
        }
    }
    val maxAbsPoints = remember(displayedMetrics) {
        displayedMetrics.maxOfOrNull { abs(it.points) }?.coerceAtLeast(1.0) ?: 1.0
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Earned vs Spent Visual Balance Card
        LumaCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "POINTS LEDGER",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${(earnRatio * 100).roundToInt()}% positive flow",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    fontWeight = FontWeight.Bold,
                    color = if (earnRatio >= 0.6f) ext.success else ext.warning
                )
            }

            Spacer(Modifier.height(10.dp))

            // Dual-color Balance Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ext.danger.copy(alpha = 0.22f))
            ) {
                if (animEarnRatio > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(animEarnRatio.coerceAtLeast(0.01f))
                            .background(ext.success)
                    )
                }
                val drainPart = (1f - animEarnRatio)
                if (drainPart > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(drainPart.coerceAtLeast(0.01f))
                            .background(ext.danger)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("EARNED", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "+${wrap.totalEarnedPoints.roundToInt()} pts",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.ExtraBold,
                        color = ext.success
                    )
                    Text(
                        text = formatMinutesLong(wrap.earnedSources.sumOf { it.minutes }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("SPENT / LOST", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "-${wrap.totalSpentPoints.roundToInt()} pts",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                        fontWeight = FontWeight.ExtraBold,
                        color = ext.danger
                    )
                    Text(
                        text = formatMinutesLong(wrap.spentSources.sumOf { it.minutes }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Interactive Filter Chips: All | Earned (+) | Spent / Lost (-)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.FilterList,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            PointsFilter.entries.forEach { option ->
                val selected = filter == option
                FilterChip(
                    selected = selected,
                    onClick = { onFilterChange(option) },
                    label = {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = when (option) {
                            PointsFilter.EARNED -> ext.success.copy(alpha = 0.16f)
                            PointsFilter.SPENT -> ext.danger.copy(alpha = 0.16f)
                            PointsFilter.ALL -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        },
                        selectedLabelColor = when (option) {
                            PointsFilter.EARNED -> ext.success
                            PointsFilter.SPENT -> ext.danger
                            PointsFilter.ALL -> MaterialTheme.colorScheme.primary
                        }
                    ),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        if (displayedMetrics.isEmpty()) {
            LumaCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    text = when (filter) {
                        PointsFilter.EARNED -> "No positive point sources recorded yet this month."
                        PointsFilter.SPENT -> "Zero point losses or drains recorded this month — clean sweep!"
                        PointsFilter.ALL -> "No point records yet for this month."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            displayedMetrics.forEach { metric ->
                val isExpanded = expandedSource == metric.source
                val barTint = if (metric.isGain) ext.success else ext.danger
                val fillFraction = (abs(metric.points) / maxAbsPoints).toFloat().coerceIn(0.06f, 1f)

                LumaCard(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            expandedSource = if (isExpanded) null else metric.source
                        },
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = barTint.copy(alpha = 0.14f),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = iconForSource(metric.source, metric.isGain),
                                    contentDescription = null,
                                    tint = barTint,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = metric.source,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatMinutesLong(metric.minutes)} • ${metric.sharePercent}% of ${if (metric.isGain) "gains" else "drains"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "%+d".format(metric.points.roundToInt()),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.ExtraBold,
                                color = barTint
                            )
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse" else "Expand details",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    LumaAnimatedProgressBar(
                        progress = fillFraction,
                        color = barTint,
                        trackColor = barTint.copy(alpha = 0.14f),
                        height = 6.dp
                    )

                    AnimatedVisibility(visible = isExpanded) {
                        Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LumaDivider()
                            val avgPtsPerDay = if (metric.daysPresent > 0) metric.points / metric.daysPresent else 0.0
                            val avgMinsPerDay = if (metric.daysPresent > 0) metric.minutes / metric.daysPresent else 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                DetailMiniStat("Active Days", "${metric.daysPresent} / ${wrap.daysScored}d")
                                DetailMiniStat("Avg / Active Day", String.format(Locale.US, "%+.1f pts", avgPtsPerDay))
                                DetailMiniStat("Time / Active Day", formatMinutesLong(avgMinsPerDay))
                            }
                            Text(
                                text = if (metric.isGain) {
                                    "Contributed ${metric.sharePercent}% of all points earned this month."
                                } else {
                                    "Accounted for ${metric.sharePercent}% of all point deductions this month."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// CHAPTER 3: INTERACTIVE DAILY RHYTHM & 3-HOUR ENERGY CURVE
// =====================================================================
@Composable
private fun DailyRhythmChapterPage(wrap: MonthWrap) {
    val ext = LocalLumaColors.current
    var selectedDayIso by remember(wrap.yearMonth) {
        mutableStateOf(wrap.bestDay?.dateIso ?: wrap.dailyScores.lastOrNull()?.dateIso)
    }
    val selectedDay = remember(wrap.dailyScores, selectedDayIso) {
        wrap.dailyScores.firstOrNull { it.dateIso == selectedDayIso } ?: wrap.dailyScores.lastOrNull()
    }

    val peakBlock = remember(wrap.blockBreakdown) { wrap.blockBreakdown.maxByOrNull { it.avgPercent } }
    val dipBlock = remember(wrap.blockBreakdown) { wrap.blockBreakdown.minByOrNull { it.avgPercent } }
    var selectedBlockIdx by remember(wrap.yearMonth) { mutableStateOf(peakBlock?.blockIndex ?: wrap.blockBreakdown.firstOrNull()?.blockIndex) }
    val selectedBlock = remember(wrap.blockBreakdown, selectedBlockIdx) {
        wrap.blockBreakdown.firstOrNull { it.blockIndex == selectedBlockIdx }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Peak vs Toughest Day quick-jump pills
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            wrap.bestDay?.let { best ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ext.success.copy(alpha = if (selectedDay?.dateIso == best.dateIso) 0.18f else 0.08f),
                    border = BorderStroke(1.dp, ext.success.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { selectedDayIso = best.dateIso }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("PEAK DAY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ext.success)
                        Text(
                            text = "${best.percent ?: 0}%",
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.ExtraBold,
                            color = ext.success
                        )
                        Text(formatShortDate(best.dateIso), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            wrap.worstDay?.let { worst ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ext.danger.copy(alpha = if (selectedDay?.dateIso == worst.dateIso) 0.18f else 0.08f),
                    border = BorderStroke(1.dp, ext.danger.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { selectedDayIso = worst.dateIso }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("TOUGHEST DAY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ext.danger)
                        Text(
                            text = "${worst.percent ?: 0}%",
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.ExtraBold,
                            color = ext.danger
                        )
                        Text(formatShortDate(worst.dateIso), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Interactive Daily Bar Chart (Tap any day to inspect!)
        if (wrap.dailyScores.isNotEmpty()) {
            LumaCard(contentPadding = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "DAILY SCORE TIMELINE",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Tap any day bar to inspect its breakdown",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LumaPillBadge(
                        label = "${wrap.daysAtOrAbove70}/${wrap.daysScored} ≥70%",
                        color = ext.success
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    wrap.dailyScores.forEach { day ->
                        val p = day.percent ?: 0
                        val isSelected = selectedDay?.dateIso == day.dateIso
                        val barColor = scoreBandColor(day.percent)
                        val barHeight = (18 + (p / 100f) * 86).dp
                        val dayNum = day.dateIso.takeLast(2).trimStart('0').ifBlank { day.dateIso.takeLast(2) }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) barColor.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { selectedDayIso = day.dateIso }
                                .padding(horizontal = 5.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$p",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Normal,
                                color = if (isSelected) barColor else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (isSelected) 16.dp else 12.dp)
                                    .height(barHeight)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                                    .background(if (isSelected) barColor else barColor.copy(alpha = 0.65f))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = dayNum,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Live Inspector for Selected Day
                selectedDay?.let { day ->
                    Spacer(Modifier.height(10.dp))
                    LumaDivider()
                    Spacer(Modifier.height(10.dp))
                    val dayEarned = day.pointsBySource.values.filter { it > 0 }.sum().roundToInt()
                    val dayLost = day.pointsBySource.values.filter { it < 0 }.sumOf { -it }.roundToInt()
                    val topDaySources = day.pointsBySource.entries
                        .sortedByDescending { abs(it.value) }
                        .take(3)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LumaMascotImage(expression = faceFor(day.percent), size = 48.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = formatShortDate(day.dateIso),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Earned +$dayEarned pts • Lost -$dayLost pts",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${day.percent ?: 0}%",
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Black,
                            color = scoreBandColor(day.percent)
                        )
                    }

                    if (topDaySources.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(topDaySources) { (src, pts) ->
                                val positive = pts >= 0
                                val c = if (positive) ext.success else ext.danger
                                Surface(
                                    shape = RoundedCornerShape(9.dp),
                                    color = c.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        text = "$src %+d".format(pts.roundToInt()),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = c,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Interactive 3-Hour Energy Block Curve
        if (wrap.blockBreakdown.isNotEmpty()) {
            LumaCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "3-HOUR ENERGY CURVE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Tap any 3-hour window to find your peak focus & slump hours",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    wrap.blockBreakdown.forEach { block ->
                        val isSel = selectedBlock?.blockIndex == block.blockIndex
                        val isPeak = peakBlock?.blockIndex == block.blockIndex
                        val isDip = dipBlock?.blockIndex == block.blockIndex
                        val barColor = when {
                            isPeak -> ext.success
                            isDip -> ext.danger
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val barH = (16 + (block.avgPercent / 100f) * 74).dp

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) barColor.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { selectedBlockIdx = block.blockIndex }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = "${block.avgPercent}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSel) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.58f)
                                    .height(barH)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(if (isSel) barColor else barColor.copy(alpha = 0.55f))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = block.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }

                selectedBlock?.let { blk ->
                    Spacer(Modifier.height(10.dp))
                    LumaDivider()
                    Spacer(Modifier.height(8.dp))
                    val roleBadge = when (blk.blockIndex) {
                        peakBlock?.blockIndex -> "GOLDEN PEAK WINDOW" to ext.success
                        dipBlock?.blockIndex -> "ENERGY DIP WINDOW" to ext.danger
                        else -> "DAILY BLOCK" to MaterialTheme.colorScheme.primary
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            LumaPillBadge(label = roleBadge.first, color = roleBadge.second)
                            Spacer(Modifier.height(4.dp))
                            Text(blk.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Averaged ${blk.avgPercent}% across ${blk.daysTracked} tracked days",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${blk.avgPercent}%",
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Black,
                            color = roleBadge.second
                        )
                    }
                }
            }
        }
    }
}

// =====================================================================
// CHAPTER 4: ACTION LAB (INNOVATIVE & INTERACTIVE IMPROVEMENT SIMULATOR)
// =====================================================================
@Composable
private fun ActionLabChapterPage(
    wrap: MonthWrap,
    committedIds: Set<String>,
    onToggleCommit: (String) -> Unit
) {
    val ext = LocalLumaColors.current
    var expandedCardId by remember(wrap.yearMonth) { mutableStateOf(wrap.improvementCards.firstOrNull()?.id) }

    val basePercent = wrap.percent ?: 0
    val committedCards = remember(wrap.improvementCards, committedIds) {
        wrap.improvementCards.filter { it.id in committedIds }
    }
    val addedBoost = committedCards.sumOf { it.potentialBoostPercent }
    val recoveredPoints = committedCards.sumOf { it.recoverablePoints }
    val projectedPercent = (basePercent + addedBoost).coerceIn(0, 100)
    val projectedFace = faceFor(projectedPercent)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Interactive Next-Month Score Simulator Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ext.cardBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                                ext.success.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        LumaPillBadge(
                            label = "NEXT-MONTH SIMULATOR",
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (committedCards.isEmpty()) {
                                "Commit missions to preview your boost"
                            } else {
                                "Projected Next Month: $projectedPercent%"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (committedCards.isEmpty()) {
                                "Tap checkboxes below to build your next-month blueprint."
                            } else {
                                "+$addedBoost% projected lift • +$recoveredPoints recoverable pts (${committedCards.size}/${wrap.improvementCards.size} committed)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    AnimatedScoreRing(
                        percent = projectedPercent,
                        color = if (committedCards.isNotEmpty()) ext.success else scoreBandColor(wrap.percent),
                        size = 76.dp,
                        strokeWidth = 6.dp
                    ) {
                        LumaMascotImage(expression = projectedFace, size = 50.dp)
                    }
                }

                // Visual Current -> Projected comparison bar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Now: $basePercent%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Target: $projectedPercent%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = if (addedBoost > 0) ext.success else MaterialTheme.colorScheme.primary
                        )
                    }
                    LumaAnimatedProgressBar(
                        progress = projectedPercent / 100f,
                        color = if (addedBoost > 0) ext.success else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        height = 8.dp
                    )
                }
            }
        }

        // Interactive Mission Cards
        wrap.improvementCards.forEach { card ->
            val committed = card.id in committedIds
            val expanded = expandedCardId == card.id
            val accent = priorityColor(card.priority)

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (committed) ext.success.copy(alpha = 0.08f) else ext.cardBg,
                border = BorderStroke(
                    width = if (committed) 1.5.dp else 1.dp,
                    color = if (committed) ext.success.copy(alpha = 0.55f) else ext.cardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { expandedCardId = if (expanded) null else card.id }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = committed,
                            onCheckedChange = { onToggleCommit(card.id) },
                            modifier = Modifier.size(24.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LumaPillBadge(label = card.priority, color = accent)
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = ext.cardSoftBg
                                ) {
                                    Text(
                                        text = card.metricBadge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = card.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = card.insight,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "Collapse" else "Expand blueprint",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    AnimatedVisibility(visible = expanded) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.cardSoftBg,
                            border = BorderStroke(1.dp, ext.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Psychology,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "ACTION BLUEPRINT",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = card.actionPlan,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (card.recoverablePoints > 0) {
                                            "Est. impact: +${card.recoverablePoints} pts (+${card.potentialBoostPercent}%)"
                                        } else {
                                            "Momentum lift: +${card.potentialBoostPercent}%"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        fontWeight = FontWeight.Bold,
                                        color = ext.success
                                    )
                                    Text(
                                        text = if (committed) "Committed ✓" else "Tap checkbox to commit",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (committed) ext.success else MaterialTheme.colorScheme.primary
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

// =====================================================================
// SHARED VISUAL BUILDING BLOCKS & HELPERS
// =====================================================================

@Composable
private fun AnimatedScoreRing(
    percent: Int?,
    color: Color,
    size: Dp,
    strokeWidth: Dp,
    content: @Composable () -> Unit
) {
    var started by remember(percent) { mutableStateOf(false) }
    LaunchedEffect(percent) { started = true }
    val targetSweep = if (started && percent != null) (percent.coerceIn(0, 100) / 100f) * 360f else 0f
    val animatedSweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing),
        label = "wrap_score_ring"
    )
    val trackColor = color.copy(alpha = 0.16f)

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            if (animatedSweep > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

@Composable
private fun MiniMetricChip(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = tint.copy(alpha = 0.10f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                fontWeight = FontWeight.ExtraBold,
                color = tint,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SpotlightStatCard(
    icon: ImageVector,
    label: String,
    value: String,
    sub: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val clickableMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    LumaCard(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .then(clickableMod),
        contentPadding = PaddingValues(13.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.Black,
            color = tint
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HighlightRow(
    icon: ImageVector,
    badge: String,
    title: String,
    detail: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = tint.copy(alpha = 0.14f),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(badge, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = tint)
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun DetailMiniStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun scoreBandColor(percent: Int?): Color {
    val ext = LocalLumaColors.current
    val p = percent ?: return MaterialTheme.colorScheme.primary
    return when {
        p >= 80 -> ext.success
        p >= 65 -> MaterialTheme.colorScheme.primary
        p >= 45 -> ext.warning
        else -> ext.danger
    }
}

@Composable
private fun priorityColor(priority: String): Color {
    val ext = LocalLumaColors.current
    return when (priority.uppercase(Locale.US)) {
        "HIGH IMPACT" -> ext.danger
        "QUICK WIN" -> ext.warning
        "ENERGY FIX" -> MaterialTheme.colorScheme.primary
        "STREAK BOOST" -> MaterialTheme.colorScheme.tertiary
        else -> ext.success
    }
}

private fun iconForSource(source: String, isGain: Boolean): ImageVector {
    val lower = source.lowercase(Locale.US)
    return when {
        lower.contains("sleep") -> Icons.Rounded.Bedtime
        lower.contains("blank") -> Icons.Rounded.HourglassEmpty
        lower.contains("skipped") || lower.contains("missed") -> Icons.Rounded.EventBusy
        lower.contains("wasted") -> Icons.Rounded.WarningAmber
        lower.contains("lecture") || lower.contains("exam") || lower.contains("study") || lower.contains("bytewise") -> Icons.Rounded.School
        lower.contains("task") || lower.contains("assignment") -> Icons.Rounded.TaskAlt
        isGain -> Icons.Rounded.Star
        else -> Icons.Rounded.Insights
    }
}

private fun formatMinutesLong(minutes: Int): String {
    val safe = minutes.coerceAtLeast(0)
    val h = safe / 60
    val m = safe % 60
    return when {
        h == 0 -> "${m}m"
        m == 0 -> "${h}h"
        else -> "${h}h ${m}m"
    }
}

private fun faceFor(percent: Int?): MascotExpression {
    if (percent == null) return MascotExpression.NEUTRAL
    return MascotExpression.valueOf(LumaScoring.bandFor(percent).name)
}

private fun monthLabel(yearMonth: String): String =
    YearMonth.parse(yearMonth).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))

private fun monthShortLabel(yearMonth: String): String =
    YearMonth.parse(yearMonth).format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()))

private fun formatShortDate(dateIso: String): String = runCatching {
    LocalDate.parse(dateIso).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))
}.getOrElse { dateIso }
