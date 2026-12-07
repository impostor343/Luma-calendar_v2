package io.github.impostor343.luma.ui.screens.college

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.ResultSemesterEntity
import io.github.impostor343.luma.data.db.ResultSubjectEntity
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.domain.MarksCalculator
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaDivider
import io.github.impostor343.luma.ui.components.LumaFilterPill
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.components.LumaPrimaryButton
import io.github.impostor343.luma.ui.components.LumaSegmentedControl
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import java.util.Locale
import java.util.UUID

private enum class GtuViewMode(val label: String) {
    SEMESTER("Semester-Wise"),
    YEAR("Year-Wise")
}

private val GTU_GRADE_ORDER = listOf("AA", "AB", "BB", "BC", "CC", "CD", "DD", "FF")

private fun yearOfGlobalSem(globalSem: Int): Int = ((globalSem - 1) / 2) + 1
private fun semInYearOfGlobalSem(globalSem: Int): Int = ((globalSem - 1) % 2) + 1
private fun resultSemId(globalSem: Int): String = "rs_${yearOfGlobalSem(globalSem)}_${semInYearOfGlobalSem(globalSem)}"

private fun inferInitialGlobalSemester(activeSemester: SemesterEntity?): Int {
    if (activeSemester == null) return 1
    if (activeSemester.semesterNumber in 1..8) return activeSemester.semesterNumber
    val match = Regex("\\b([1-8])\\b").find(activeSemester.name)
    return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 8) ?: 1
}

private fun formatNumClean(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)

@Composable
private fun gradeAccentColor(grade: String): Color {
    val ext = LocalLumaColors.current
    return when (grade.trim().uppercase(Locale.US)) {
        "AA", "AB" -> ext.success
        "BB", "BC" -> ext.dustyBlue
        "CC", "CD" -> ext.warning
        "DD" -> ext.mutedOrange
        else -> ext.danger
    }
}

@Composable
private fun standingAccentColor(label: String, backlogs: Int): Color {
    val ext = LocalLumaColors.current
    return when {
        backlogs > 0 -> ext.danger
        label == "No Grades Yet" -> ext.teal
        label == "Distinction" -> ext.success
        label == "First Class" -> ext.dustyBlue
        label == "Second Class" -> ext.warning
        else -> ext.neutralGrey
    }
}

private data class ComputedSemesterSnapshot(
    val globalSem: Int,
    val year: Int,
    val semInYear: Int,
    val id: String,
    val entity: ResultSemesterEntity?,
    val subjects: List<ResultSubjectEntity>,
    val autoSpi: Double?,
    val effectiveSpi: Double?,
    val isManualSpiOverride: Boolean,
    val totalCredits: Double,
    val earnedCredits: Double,
    val backlogs: Int,
    val pdfUri: String
) {
    val hasData: Boolean get() = subjects.isNotEmpty() || effectiveSpi != null || pdfUri.isNotBlank()
}

/**
 * Dedicated GTU Results sub-section with Semester-Wise and Year-Wise views,
 * architectural standing card (SPI, CPI, CGPA, GTU %), subject grades list & editor,
 * official SPI override, and per-semester PDF attachment.
 */
@Composable
fun GtuResultsSubSection(
    activeSemester: SemesterEntity?,
    activeSubjects: List<SubjectEntity>,
    semesters: List<ResultSemesterEntity>,
    resultSubjects: List<ResultSubjectEntity>,
    onUpsertSubject: (ResultSubjectEntity) -> Unit,
    onDeleteSubject: (ResultSubjectEntity) -> Unit,
    onSaveOfficialSpi: (year: Int, semester: Int, spi: Double?) -> Unit,
    onAttachPdf: (year: Int, semester: Int) -> Unit,
    onOpenPdf: (year: Int, semester: Int, uri: String) -> Unit,
    onRemovePdf: (year: Int, semester: Int) -> Unit
) {
    val ext = LocalLumaColors.current
    var viewMode by remember { mutableStateOf(GtuViewMode.SEMESTER) }
    var selectedGlobalSem by remember(activeSemester?.id) {
        mutableIntStateOf(inferInitialGlobalSemester(activeSemester))
    }

    // Build snapshots for all 8 GTU semesters (Year 1 Sem 1 .. Year 4 Sem 2)
    val snapshots = remember(semesters, resultSubjects) {
        (1..8).map { gSem ->
            val y = yearOfGlobalSem(gSem)
            val s = semInYearOfGlobalSem(gSem)
            val id = resultSemId(gSem)
            val entity = semesters.firstOrNull { it.id == id }
            val subs = resultSubjects
                .filter { it.resultSemesterId == id }
                .sortedWith(compareBy<ResultSubjectEntity> { it.name.lowercase(Locale.US) }.thenBy { it.id })
            val validSubs = subs.filter { it.credits.isFinite() && it.credits > 0.0 }
            val totalCr = validSubs.sumOf { it.credits }
            val earnedCr = validSubs.filter { it.passed && it.gradePoint > 0.0 }.sumOf { it.credits }
            val backlogs = subs.count { !it.passed || it.grade.equals("FF", ignoreCase = true) || it.gradePoint <= 0.0 }
            val autoSpi = MarksCalculator.spiFromSubjects(
                validSubs.map { MarksCalculator.SubjectGradeRow(it.credits, it.gradePoint) }
            )
            val manualSpi = entity?.spi?.takeIf { it.isFinite() && it in 0.0..10.0 }
            val effectiveSpi = manualSpi ?: autoSpi
            ComputedSemesterSnapshot(
                globalSem = gSem,
                year = y,
                semInYear = s,
                id = id,
                entity = entity,
                subjects = subs,
                autoSpi = autoSpi,
                effectiveSpi = effectiveSpi,
                isManualSpiOverride = manualSpi != null,
                totalCredits = totalCr,
                earnedCredits = earnedCr,
                backlogs = backlogs,
                pdfUri = entity?.pdfUri.orEmpty()
            )
        }
    }

    // Credit-weighted semester rows for CPI/CGPA calculation.
    // If a user entered an official SPI without subject rows yet, fall back to weight 1.0 so CPI/CGPA still computes cleanly.
    val allSpiRows = remember(snapshots) {
        snapshots.mapNotNull { snap ->
            val spiVal = snap.effectiveSpi ?: return@mapNotNull null
            val weight = if (snap.totalCredits > 0.0) snap.totalCredits else 1.0
            MarksCalculator.SemesterRow(
                globalSemester = snap.globalSem,
                spi = spiVal,
                credits = weight
            )
        }
    }

    val overallCpi = remember(allSpiRows) { MarksCalculator.cpi(allSpiRows) }
    val officialSem5To8Cgpa = remember(allSpiRows) { MarksCalculator.cgpa(allSpiRows) }
    val overallCgpaDisplay = officialSem5To8Cgpa ?: overallCpi
    val overallTotalCredits = remember(snapshots) { snapshots.sumOf { it.totalCredits } }
    val overallEarnedCredits = remember(snapshots) { snapshots.sumOf { it.earnedCredits } }
    val overallBacklogs = remember(snapshots) { snapshots.sumOf { it.backlogs } }
    val hasAnyGlobalGrades = remember(snapshots) { snapshots.any { it.subjects.isNotEmpty() || it.effectiveSpi != null } }

    var showGradeDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<ResultSubjectEntity?>(null) }
    var showOfficialSpiDialog by remember { mutableStateOf(false) }

    val activeSnap = snapshots[(selectedGlobalSem - 1).coerceIn(0, 7)]

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // View Switcher: Semester-Wise | Year-Wise
        LumaSegmentedControl(
            items = GtuViewMode.entries,
            selected = viewMode,
            labelFor = { it.label },
            onSelect = { viewMode = it },
            testTagPrefix = "gtu_mode_"
        )

        when (viewMode) {
            GtuViewMode.SEMESTER -> {
                // Scrollable Sem 1..8 selector strip
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(snapshots, key = { it.globalSem }) { snap ->
                        val isSelected = snap.globalSem == selectedGlobalSem
                        LumaFilterPill(
                            label = "Sem ${snap.globalSem}",
                            selected = isSelected,
                            onClick = { selectedGlobalSem = snap.globalSem },
                            leadingContent = if (snap.hasData) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.onPrimary
                                                else if (snap.backlogs > 0) ext.danger
                                                else ext.success
                                            )
                                    )
                                }
                            } else null
                        )
                    }
                }

                val cpiUpToSelected = remember(allSpiRows, selectedGlobalSem) {
                    MarksCalculator.cpiUpTo(allSpiRows, selectedGlobalSem)
                }
                val hasSemOrPriorGrades = activeSnap.subjects.isNotEmpty() || activeSnap.effectiveSpi != null || cpiUpToSelected != null
                val standingBasis = overallCgpaDisplay ?: cpiUpToSelected ?: activeSnap.effectiveSpi
                val gtuPct = MarksCalculator.gtuPercentage(standingBasis)
                val standingText = MarksCalculator.gtuStandingLabel(
                    cgpaOrCpi = standingBasis,
                    hasAnyGrades = hasSemOrPriorGrades,
                    backlogs = activeSnap.backlogs
                )
                val standingColor = standingAccentColor(standingText, activeSnap.backlogs)

                // CARD 1: GTU Academic Standing (matches reference layout in Architectural Minimalist style)
                LumaCard(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Header row + Standing badge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "GTU Academic Standing",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Gujarat Technological University 10-Point CBCS · % = (CGPA - 0.5) × 10",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LumaPillBadge(
                                label = standingText,
                                color = standingColor,
                                showDot = activeSnap.backlogs > 0 || standingText != "No Grades Yet"
                            )
                        }

                        // 2×2 Recessed Metric Grid
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GtuMetricTile(
                                    value = activeSnap.effectiveSpi?.let { String.format(Locale.US, "%.2f", it) } ?: "0.00",
                                    label = if (activeSnap.isManualSpiOverride) "Sem ${activeSnap.globalSem} SPI (Official)" else "Sem ${activeSnap.globalSem} SPI",
                                    modifier = Modifier.weight(1f)
                                )
                                GtuMetricTile(
                                    value = cpiUpToSelected?.let { String.format(Locale.US, "%.2f", it) } ?: "0.00",
                                    label = "CPI (Up to Sem ${activeSnap.globalSem})",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GtuMetricTile(
                                    value = overallCgpaDisplay?.let { String.format(Locale.US, "%.2f", it) } ?: "0.00",
                                    label = if (officialSem5To8Cgpa != null) "Overall CGPA (Sem 5–8)" else "Overall CGPA",
                                    modifier = Modifier.weight(1f)
                                )
                                GtuMetricTile(
                                    value = String.format(Locale.US, "%.2f%%", gtuPct),
                                    label = "GTU Percentage",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Credits earned & Backlogs summary line
                        Text(
                            text = buildAnnotatedString {
                                append("Credits earned: ")
                                withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                                    append("${formatNumClean(activeSnap.earnedCredits)} / ${formatNumClean(activeSnap.totalCredits)}")
                                }
                                append(" · Backlogs: ")
                                withStyle(
                                    SpanStyle(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activeSnap.backlogs > 0) ext.danger else MaterialTheme.colorScheme.onSurface
                                    )
                                ) {
                                    append("${activeSnap.backlogs}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // PDF & Official SPI actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (activeSnap.pdfUri.isBlank()) {
                                SoftActionChipButton(
                                    text = "Attach Result PDF",
                                    icon = Icons.Rounded.AttachFile,
                                    onClick = { onAttachPdf(activeSnap.year, activeSnap.semInYear) }
                                )
                            } else {
                                SoftActionChipButton(
                                    text = "Open Result PDF",
                                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                    onClick = { onOpenPdf(activeSnap.year, activeSnap.semInYear, activeSnap.pdfUri) },
                                    accent = MaterialTheme.colorScheme.primary
                                )
                                SoftActionChipButton(
                                    text = "Replace",
                                    icon = Icons.Rounded.Description,
                                    onClick = { onAttachPdf(activeSnap.year, activeSnap.semInYear) }
                                )
                                IconButton(
                                    onClick = { onRemovePdf(activeSnap.year, activeSnap.semInYear) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove result PDF",
                                        tint = ext.danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            SoftActionChipButton(
                                text = if (activeSnap.isManualSpiOverride) "Edit SPI" else "Set SPI",
                                icon = Icons.Rounded.Tune,
                                onClick = { showOfficialSpiDialog = true }
                            )
                        }
                    }
                }

                // CARD 2: Semester Exam Grades (matches reference layout)
                LumaCard(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Semester Exam Grades (${activeSnap.subjects.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "SPI = Σ(Credits × Grade Points) / Σ(Credits)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = {
                                    editingSubject = null
                                    showGradeDialog = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Add Grade",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }

                        if (activeSnap.subjects.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Text(
                                    text = "Add your GTU subject grades (AA–FF) and credits to compute SPI, CPI, CGPA & percentage.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                LumaPrimaryButton(
                                    text = "Add First Subject Grade",
                                    icon = Icons.Rounded.Add,
                                    onClick = {
                                        editingSubject = null
                                        showGradeDialog = true
                                    }
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                activeSnap.subjects.forEach { subj ->
                                    GtuSubjectGradeRow(
                                        subject = subj,
                                        onEdit = {
                                            editingSubject = subj
                                            showGradeDialog = true
                                        },
                                        onDelete = { onDeleteSubject(subj) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            GtuViewMode.YEAR -> {
                // Degree-Wide Summary Card
                val degreeStanding = MarksCalculator.gtuStandingLabel(
                    cgpaOrCpi = overallCgpaDisplay,
                    hasAnyGrades = hasAnyGlobalGrades,
                    backlogs = overallBacklogs
                )
                val degreeStandingColor = standingAccentColor(degreeStanding, overallBacklogs)
                val degreePct = MarksCalculator.gtuPercentage(overallCgpaDisplay)

                LumaCard(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "GTU Degree Summary",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Year-wise progression · CGPA uses Sem 5–8 · CPI covers all completed semesters",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LumaPillBadge(
                                label = degreeStanding,
                                color = degreeStandingColor,
                                showDot = overallBacklogs > 0 || degreeStanding != "No Grades Yet"
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GtuMetricTile(
                                value = overallCpi?.let { String.format(Locale.US, "%.2f", it) } ?: "0.00",
                                label = "Cumulative CPI",
                                modifier = Modifier.weight(1f)
                            )
                            GtuMetricTile(
                                value = officialSem5To8Cgpa?.let { String.format(Locale.US, "%.2f", it) } ?: "—",
                                label = "CGPA (Sem 5–8)",
                                modifier = Modifier.weight(1f)
                            )
                            GtuMetricTile(
                                value = String.format(Locale.US, "%.1f%%", degreePct),
                                label = "GTU %",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text(
                            text = buildAnnotatedString {
                                append("Total credits earned: ")
                                withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                                    append("${formatNumClean(overallEarnedCredits)} / ${formatNumClean(overallTotalCredits)}")
                                }
                                append(" · Total backlogs: ")
                                withStyle(
                                    SpanStyle(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (overallBacklogs > 0) ext.danger else MaterialTheme.colorScheme.onSurface
                                    )
                                ) {
                                    append("$overallBacklogs")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Year 1..4 Cards
                (1..4).forEach { year ->
                    val s1 = snapshots[(year - 1) * 2]
                    val s2 = snapshots[(year - 1) * 2 + 1]
                    val yearRows = allSpiRows.filter { it.globalSemester == s1.globalSem || it.globalSemester == s2.globalSem }
                    val yearSpi = MarksCalculator.cpi(yearRows)
                    val yearEndCpi = MarksCalculator.cpiUpTo(allSpiRows, s2.globalSem)
                    val yearEarned = s1.earnedCredits + s2.earnedCredits
                    val yearTotal = s1.totalCredits + s2.totalCredits
                    val yearBacklogs = s1.backlogs + s2.backlogs

                    LumaCard(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Year $year",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Semesters ${s1.globalSem} & ${s2.globalSem} · Credits ${formatNumClean(yearEarned)}/${formatNumClean(yearTotal)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (yearBacklogs > 0) {
                                        LumaPillBadge(
                                            label = if (yearBacklogs == 1) "1 Backlog" else "$yearBacklogs Backlogs",
                                            color = ext.danger,
                                            showDot = true
                                        )
                                    }
                                    LumaPillBadge(
                                        label = "Year SPI ${yearSpi?.let { String.format(Locale.US, "%.2f", it) } ?: "—"}",
                                        color = if (yearSpi != null) MaterialTheme.colorScheme.primary else ext.neutralGrey
                                    )
                                }
                            }

                            if (yearEndCpi != null) {
                                Text(
                                    text = "Cumulative CPI after Year $year: ${String.format(Locale.US, "%.2f", yearEndCpi)} (${String.format(Locale.US, "%.2f%%", MarksCalculator.gtuPercentage(yearEndCpi))})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            LumaDivider()

                            listOf(s1, s2).forEach { semSnap ->
                                YearSemesterRow(
                                    snap = semSnap,
                                    onOpenSemester = {
                                        selectedGlobalSem = semSnap.globalSem
                                        viewMode = GtuViewMode.SEMESTER
                                    },
                                    onPdfClick = {
                                        if (semSnap.pdfUri.isBlank()) {
                                            onAttachPdf(semSnap.year, semSnap.semInYear)
                                        } else {
                                            onOpenPdf(semSnap.year, semSnap.semInYear, semSnap.pdfUri)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Add / Edit Subject Grade Dialog
    if (showGradeDialog) {
        GtuSubjectGradeDialog(
            globalSemester = activeSnap.globalSem,
            resultSemesterId = activeSnap.id,
            existing = editingSubject,
            quickPickSubjects = activeSubjects,
            onDismiss = {
                showGradeDialog = false
                editingSubject = null
            },
            onSave = { entity ->
                onUpsertSubject(entity)
                showGradeDialog = false
                editingSubject = null
            }
        )
    }

    // Official SPI Override Dialog
    if (showOfficialSpiDialog) {
        OfficialSpiDialog(
            globalSemester = activeSnap.globalSem,
            currentManualSpi = activeSnap.entity?.spi,
            autoComputedSpi = activeSnap.autoSpi,
            onDismiss = { showOfficialSpiDialog = false },
            onSave = { spiValue ->
                onSaveOfficialSpi(activeSnap.year, activeSnap.semInYear, spiValue)
                showOfficialSpiDialog = false
            }
        )
    }
}

@Composable
private fun GtuMetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalLumaColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SoftActionChipButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    val ext = LocalLumaColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.70f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GtuSubjectGradeRow(
    subject: ResultSubjectEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalLumaColors.current
    val gradeColor = gradeAccentColor(subject.grade)
    val weighted = subject.credits * subject.gradePoint

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Grade Badge Box
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = gradeColor.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, gradeColor.copy(alpha = 0.35f)),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp
            ) {
                Box(
                    modifier = Modifier.size(width = 42.dp, height = 38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = subject.grade.uppercase(Locale.US),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = gradeColor
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = subject.name.ifBlank { "Untitled Subject" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!subject.passed || subject.grade.equals("FF", ignoreCase = true)) {
                        LumaPillBadge(label = "Backlog", color = ext.danger)
                    }
                }
                Text(
                    text = "${formatNumClean(subject.credits)} cr · ${formatNumClean(subject.gradePoint)} gp · ${formatNumClean(weighted)} pts",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit subject grade",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete subject grade",
                    tint = ext.danger,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun YearSemesterRow(
    snap: ComputedSemesterSnapshot,
    onOpenSemester: () -> Unit,
    onPdfClick: () -> Unit
) {
    val ext = LocalLumaColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenSemester),
        shape = RoundedCornerShape(14.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Semester ${snap.globalSem}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "SPI ${snap.effectiveSpi?.let { String.format(Locale.US, "%.2f", it) } ?: "—"} · ${formatNumClean(snap.earnedCredits)}/${formatNumClean(snap.totalCredits)} cr · ${snap.subjects.size} subj",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                onClick = onPdfClick,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp
            ) {
                Text(
                    text = if (snap.pdfUri.isBlank()) "PDF" else "Open PDF",
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (snap.pdfUri.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = "Open",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun GtuSubjectGradeDialog(
    globalSemester: Int,
    resultSemesterId: String,
    existing: ResultSubjectEntity?,
    quickPickSubjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSave: (ResultSubjectEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var creditsText by remember(existing?.id) {
        mutableStateOf(existing?.credits?.let { formatNumClean(it) } ?: "4")
    }
    var selectedGrade by remember(existing?.id) {
        mutableStateOf(existing?.grade?.uppercase(Locale.US)?.takeIf { it in GTU_GRADE_ORDER } ?: "AA")
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = {
            Text(
                text = if (existing == null) "Add Sem $globalSemester Grade" else "Edit Sem $globalSemester Grade",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Subject name") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (quickPickSubjects.isNotEmpty() && existing == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Quick pick from active subjects",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(quickPickSubjects, key = { it.id }) { sub ->
                                LumaFilterPill(
                                    label = sub.name,
                                    selected = name.equals(sub.name, ignoreCase = true),
                                    onClick = { name = sub.name; error = null }
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = creditsText,
                        onValueChange = { creditsText = it; error = null },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = { Text("Credits (e.g. 3, 4, 5)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("2", "3", "4", "5", "6")) { cr ->
                            LumaFilterPill(
                                label = "$cr cr",
                                selected = creditsText.trim() == cr,
                                onClick = { creditsText = cr; error = null }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "GTU Grade (10-Point CBCS)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(GTU_GRADE_ORDER) { grade ->
                            val pts = MarksCalculator.gradePointFor(grade)?.toInt() ?: 0
                            LumaFilterPill(
                                label = "$grade ($pts)",
                                selected = selectedGrade == grade,
                                onClick = { selectedGrade = grade; error = null }
                            )
                        }
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val trimmedName = name.trim()
                    val cr = creditsText.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 && it <= 30.0 }
                    val gp = MarksCalculator.gradePointFor(selectedGrade)
                    if (trimmedName.isBlank()) {
                        error = "Please enter a subject name."
                    } else if (cr == null) {
                        error = "Enter valid credits greater than 0."
                    } else if (gp == null) {
                        error = "Select a valid GTU grade (AA–FF)."
                    } else {
                        onSave(
                            ResultSubjectEntity(
                                id = existing?.id ?: "rsub_${UUID.randomUUID().toString().take(10)}",
                                resultSemesterId = resultSemesterId,
                                name = trimmedName,
                                credits = cr,
                                grade = selectedGrade,
                                gradePoint = gp,
                                passed = gp > 0.0
                            )
                        )
                    }
                }
            ) {
                Text(if (existing == null) "Add Grade" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun OfficialSpiDialog(
    globalSemester: Int,
    currentManualSpi: Double?,
    autoComputedSpi: Double?,
    onDismiss: () -> Unit,
    onSave: (Double?) -> Unit
) {
    val ext = LocalLumaColors.current
    var spiText by remember(globalSemester, currentManualSpi) {
        mutableStateOf(currentManualSpi?.let { String.format(Locale.US, "%.2f", it) } ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = {
            Text(
                text = "Semester $globalSemester Official SPI",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (autoComputedSpi != null) {
                        "Auto-computed from subject grades: ${String.format(Locale.US, "%.2f", autoComputedSpi)}. Leave blank to use auto-computed SPI, or enter your official GTU marksheet SPI."
                    } else {
                        "Enter your official GTU SPI (0.00 to 10.00), or add subject grades to compute it automatically."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = spiText,
                    onValueChange = { spiText = it; error = null },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text("Official SPI (0 to 10)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (currentManualSpi != null) {
                    OutlinedButton(
                        onClick = { onSave(null) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Use auto-computed SPI")
                    }
                }
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(12.dp),
                onClick = {
                    val trimmed = spiText.trim()
                    if (trimmed.isEmpty()) {
                        onSave(null)
                    } else {
                        val v = trimmed.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..10.0 }
                        if (v == null) {
                            error = "SPI must be between 0.00 and 10.00."
                        } else {
                            onSave(v)
                        }
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
