package io.github.impostor343.luma.ui.screens.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.model.MascotExpression
import io.github.impostor343.luma.scoring.DayScore
import io.github.impostor343.luma.scoring.LumaScoring
import io.github.impostor343.luma.scoring.MonthWrap
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaEmptyState
import io.github.impostor343.luma.ui.components.LumaMascotImage
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Calendar Wrap tab: month cards, and the detail for the card tapped. */
@Composable
fun MonthlyWrapPanel(months: List<MonthWrap>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf<MonthWrap?>(null) }
    val current = open
    if (current == null) {
        MonthlyWrapGrid(months = months, onOpen = { open = it }, modifier = modifier)
    } else {
        MonthWrapDetail(wrap = current, onBack = { open = null }, modifier = modifier)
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
                subtitle = "Your monthly wrap appears once you start tracking tasks, lectures, and study sessions.",
                icon = Icons.Rounded.AutoAwesome
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(months, key = { it.yearMonth }) { wrap ->
            MonthCard(wrap = wrap, onClick = { onOpen(wrap) })
        }
    }
}

@Composable
private fun MonthCard(wrap: MonthWrap, onClick: () -> Unit) {
    val face = faceFor(wrap.percent)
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
                monthLabel(wrap.yearMonth),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            LumaMascotImage(
                expression = face,
                size = 68.dp
            )
            Text(
                wrap.percent?.let { "$it%" } ?: "--",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "${wrap.daysScored} days scored",
                style = MaterialTheme.typography.bodySmall,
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
    val face = faceFor(wrap.percent)
    val ext = LocalLumaColors.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text("All months")
        }

        LumaCard(containerColor = ext.heroSageBg) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                LumaMascotImage(expression = face, size = 84.dp)
                Column {
                    Text(
                        monthLabel(wrap.yearMonth),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        wrap.percent?.let { "$it%" } ?: "--",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "${wrap.daysScored} days scored",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (wrap.pointsBySource.isNotEmpty()) {
            LumaCard {
                SectionTitle("Where your points came from")
                Spacer(Modifier.height(6.dp))
                val sorted = wrap.pointsBySource.entries.sortedByDescending { it.value }
                sorted.forEachIndexed { idx, (source, points) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(source, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "%+d".format(points.toInt()),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (points >= 0) ext.success else ext.danger
                        )
                    }
                    if (idx < sorted.lastIndex) LumaDivider()
                }
            }
        }

        LumaCard {
            SectionTitle("Best and worst day")
            Spacer(Modifier.height(6.dp))
            wrap.bestDay?.let {
                Text("Best: ${dayText(it)}", style = MaterialTheme.typography.bodyMedium)
            }
            wrap.worstDay?.let {
                Text("Worst: ${dayText(it)}", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Days at 70% or above: ${wrap.daysAtOrAbove70} of ${wrap.daysScored}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (wrap.suggestions.isNotEmpty()) {
            LumaCard {
                SectionTitle("Focus next month")
                Spacer(Modifier.height(6.dp))
                wrap.suggestions.forEach {
                    Text(
                        "• $it",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

private fun faceFor(percent: Int?): MascotExpression {
    if (percent == null) return MascotExpression.NEUTRAL
    return MascotExpression.valueOf(LumaScoring.bandFor(percent).name)
}

private fun monthLabel(yearMonth: String): String =
    YearMonth.parse(yearMonth).format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))

private fun dayText(day: DayScore): String = "${day.dateIso} (${day.percent ?: 0}%)"
