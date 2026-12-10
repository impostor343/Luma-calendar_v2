package io.github.impostor343.luma.ui.screens.college

import android.content.Context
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
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import io.github.impostor343.luma.domain.AcademicProgrammeProfile
import io.github.impostor343.luma.domain.CgpaSemesterContribution
import io.github.impostor343.luma.domain.CgpaStatus
import io.github.impostor343.luma.domain.CgpaSummary
import io.github.impostor343.luma.domain.CpiSummary
import io.github.impostor343.luma.domain.DegreeEligibilitySummary
import io.github.impostor343.luma.domain.GtuAcademicEngine
import io.github.impostor343.luma.domain.GtuAcademicReport
import io.github.impostor343.luma.domain.GtuAttemptType
import io.github.impostor343.luma.domain.MarksCalculator
import io.github.impostor343.luma.domain.ProjectedSemesterInput
import io.github.impostor343.luma.domain.ResolvedSubjectRecord
import io.github.impostor343.luma.domain.SemesterCompletionStatus
import io.github.impostor343.luma.domain.SemesterPerformance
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
    YEAR("Year-Wise"),
    PROJECTION("Projection")
}

private val GTU_GRADE_ORDER = listOf("AA", "AB", "BB", "BC", "CC", "CD", "DD", "FF")

private object GtuProgrammeProfileStore {
    private const val PREFS = "luma_gtu_programme_profile"
    private const val KEY_PROFILE = "selected_profile"

    fun load(context: Context): AcademicProgrammeProfile {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE, AcademicProgrammeProfile.GTU_BE_BTECH_8_SEM.key)
        return AcademicProgrammeProfile.fromKey(raw)
    }

    fun save(context: Context, profile: AcademicProgrammeProfile) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE, profile.key)
            .apply()
    }
}

private fun inferInitialGlobalSemester(activeSemester: SemesterEntity?, maxSem: Int): Int {
    if (activeSemester == null) return 1
    if (activeSemester.semesterNumber in 1..maxSem) return activeSemester.semesterNumber
    val match = Regex("\\b([1-8])\\b").find(activeSemester.name)
    return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, maxSem) ?: 1
}

private fun formatNumClean(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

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
private fun classificationAccentColor(classification: String?): Color {
    val ext = LocalLumaColors.current
    return when (classification) {
        "First Class with Distinction" -> ext.success
        "First Class" -> ext.dustyBlue
        "Second Class" -> ext.warning
        "Pass Class" -> ext.mutedOrange
        else -> ext.neutralGrey
    }
}

@Composable
private fun cgpaStatusAccentColor(status: CgpaStatus): Color {
    val ext = LocalLumaColors.current
    return when (status) {
        CgpaStatus.FINAL -> ext.success
        CgpaStatus.PROVISIONAL -> ext.warning
        CgpaStatus.NOT_AVAILABLE -> ext.neutralGrey
    }
}

@Composable
private fun semesterStatusColor(status: SemesterCompletionStatus): Color {
    val ext = LocalLumaColors.current
    return when (status) {
        SemesterCompletionStatus.COMPLETE -> ext.success
        SemesterCompletionStatus.INCOMPLETE -> ext.warning
        SemesterCompletionStatus.BACKLOG_PENDING -> ext.danger
        SemesterCompletionStatus.NOT_ENTERED -> ext.neutralGrey
    }
}

/**
 * Dedicated GTU Academic Performance section with:
 * - Three strictly separated indicators: Selected Semester SPI, Overall CPI (Sem 1–latest),
 *   and Degree CGPA (strictly Semesters 5–8 for BE/BTech 8-semester profile).
 * - Full Semester 5–8 CGPA contribution breakdown, provisional/final status, and independent
 *   degree eligibility verification.
 * - Preserved subject attempt history (remedial/backlog clearance & grade improvement) without
 *   duplicate counting.
 * - Year-Wise academic history and Semester 5–8 Academic Projection Calculator.
 */
@Composable
fun GtuResultsSubSection(
    activeSemester: SemesterEntity?,
    activeSubjects: List<SubjectEntity>,
    semesters: List<ResultSemesterEntity>,
    resultSubjects: List<ResultSubjectEntity>,
    onUpsertSubject: (ResultSubjectEntity) -> Unit,
    onDeleteSubject: (ResultSubjectEntity) -> Unit,
    onSaveOfficialSpi: (year: Int, semester: Int, spi: Double?, officialCredits: Double?) -> Unit,
    onSetSemesterComplete: (year: Int, semester: Int, isComplete: Boolean) -> Unit,
    onAttachPdf: (year: Int, semester: Int) -> Unit,
    onOpenPdf: (year: Int, semester: Int, uri: String) -> Unit,
    onRemovePdf: (year: Int, semester: Int) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current

    var profile by remember { mutableStateOf(GtuProgrammeProfileStore.load(context)) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var viewMode by remember { mutableStateOf(GtuViewMode.SEMESTER) }
    var selectedGlobalSem by remember(activeSemester?.id, profile) {
        mutableIntStateOf(inferInitialGlobalSemester(activeSemester, profile.totalSemesters))
    }

    val report = remember(semesters, resultSubjects, profile) {
        GtuAcademicEngine.evaluate(
            semesters = semesters,
            subjects = resultSubjects,
            profile = profile
        )
    }

    var showGradeDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<ResultSubjectEntity?>(null) }
    var reattemptBaseRecord by remember { mutableStateOf<ResolvedSubjectRecord?>(null) }
    var showOfficialSpiDialog by remember { mutableStateOf(false) }

    val safeSelectedSem = selectedGlobalSem.coerceIn(1, profile.totalSemesters)
    val activeSnap = report.semester(safeSelectedSem)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Programme Profile bar (defaults strictly to GTU BE/BTech 8-Sem with Sem 5-8 CGPA rule)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.School,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = profile.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = profile.cgpaRuleSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = { showProfileDialog = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Profile", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // View Switcher: Semester-Wise | Year-Wise | Projection
        LumaSegmentedControl(
            items = GtuViewMode.entries,
            selected = viewMode,
            labelFor = { it.label },
            onSelect = { viewMode = it },
            testTagPrefix = "gtu_mode_"
        )

        when (viewMode) {
            GtuViewMode.SEMESTER -> {
                // Scrollable Sem 1..N selector strip
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(report.semesters, key = { it.globalSemester }) { snap ->
                        val isSelected = snap.globalSemester == safeSelectedSem
                        val inCgpaWindow = snap.globalSemester in profile.cgpaSemesters
                        LumaFilterPill(
                            label = if (inCgpaWindow) "Sem ${snap.globalSemester} · CGPA" else "Sem ${snap.globalSemester}",
                            selected = isSelected,
                            onClick = { selectedGlobalSem = snap.globalSemester },
                            leadingContent = if (snap.hasAnyData) {
                                {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    isSelected -> MaterialTheme.colorScheme.onPrimary
                                                    snap.unresolvedBacklogs > 0 -> ext.danger
                                                    !snap.isResultComplete || snap.missingCreditsForOfficialSpi -> ext.warning
                                                    else -> ext.success
                                                }
                                            )
                                    )
                                }
                            } else null
                        )
                    }
                }

                val cpiUpToSelected = remember(report, safeSelectedSem) {
                    GtuAcademicEngine.computeCpi(report.semesters, safeSelectedSem)
                }

                // INDICATOR 1: Selected Semester SPI (independent — never mixed with CPI or CGPA)
                SemesterSpiCard(
                    snap = activeSnap,
                    inCgpaWindow = activeSnap.globalSemester in profile.cgpaSemesters,
                    onAttachPdf = { onAttachPdf(activeSnap.yearNumber, activeSnap.semesterInYear) },
                    onOpenPdf = { onOpenPdf(activeSnap.yearNumber, activeSnap.semesterInYear, activeSnap.pdfUri) },
                    onRemovePdf = { onRemovePdf(activeSnap.yearNumber, activeSnap.semesterInYear) },
                    onEditOfficialSpi = { showOfficialSpiDialog = true },
                    onToggleComplete = {
                        onSetSemesterComplete(
                            activeSnap.yearNumber,
                            activeSnap.semesterInYear,
                            !activeSnap.isResultComplete
                        )
                    }
                )

                // INDICATOR 2: Overall CPI (Semesters 1 through latest completed semester — separate classification & %)
                OverallCpiCard(
                    overallCpi = report.overallCpi,
                    cpiUpToSelected = cpiUpToSelected,
                    selectedGlobalSem = safeSelectedSem,
                    totalSemesters = profile.totalSemesters
                )

                // INDICATOR 3: Degree CGPA (STRICTLY Semesters 5, 6, 7 & 8 for BE/BTech — full breakdown + status + eligibility)
                DegreeCgpaBreakdownCard(
                    cgpa = report.degreeCgpa,
                    eligibility = report.degreeEligibility,
                    profile = profile,
                    onSelectSemester = { semNum -> selectedGlobalSem = semNum }
                )

                // Subject Exam Grades + Preserved Attempt History
                SemesterSubjectsCard(
                    snap = activeSnap,
                    onAddGrade = {
                        editingSubject = null
                        reattemptBaseRecord = null
                        showGradeDialog = true
                    },
                    onEditAttempt = { attempt ->
                        editingSubject = attempt
                        reattemptBaseRecord = null
                        showGradeDialog = true
                    },
                    onRecordNewAttempt = { record ->
                        editingSubject = null
                        reattemptBaseRecord = record
                        showGradeDialog = true
                    },
                    onDeleteAttempt = onDeleteSubject
                )
            }

            GtuViewMode.YEAR -> {
                GtuYearWiseView(
                    report = report,
                    onOpenSemester = { semNum ->
                        selectedGlobalSem = semNum
                        viewMode = GtuViewMode.SEMESTER
                    },
                    onAttachPdf = onAttachPdf,
                    onOpenPdf = onOpenPdf
                )
            }

            GtuViewMode.PROJECTION -> {
                GtuProjectionCalculatorView(report = report)
            }
        }
    }

    // Add / Edit / New Attempt Subject Grade Dialog
    if (showGradeDialog) {
        GtuSubjectGradeDialog(
            globalSemester = activeSnap.globalSemester,
            resultSemesterId = activeSnap.resultSemesterId,
            existing = editingSubject,
            reattemptRecord = reattemptBaseRecord,
            existingSemesterSubjects = activeSnap.resolvedSubjects,
            quickPickSubjects = activeSubjects,
            onDismiss = {
                showGradeDialog = false
                editingSubject = null
                reattemptBaseRecord = null
            },
            onSave = { entity ->
                onUpsertSubject(entity)
                showGradeDialog = false
                editingSubject = null
                reattemptBaseRecord = null
            }
        )
    }

    // Official SPI Override Dialog (with explicit semester credit weight)
    if (showOfficialSpiDialog) {
        OfficialSpiDialog(
            globalSemester = activeSnap.globalSemester,
            currentManualSpi = activeSnap.entity?.spi,
            currentOfficialCredits = activeSnap.entity?.officialCredits,
            autoComputedSpi = activeSnap.autoSpi,
            subjectTotalCredits = activeSnap.subjectTotalCredits,
            onDismiss = { showOfficialSpiDialog = false },
            onSave = { spiValue, creditsValue ->
                onSaveOfficialSpi(activeSnap.yearNumber, activeSnap.semesterInYear, spiValue, creditsValue)
                showOfficialSpiDialog = false
            }
        )
    }

    // Programme Profile Selector Dialog
    if (showProfileDialog) {
        ProgrammeProfileDialog(
            current = profile,
            onDismiss = { showProfileDialog = false },
            onSelect = { chosen ->
                profile = chosen
                GtuProgrammeProfileStore.save(context, chosen)
                if (selectedGlobalSem > chosen.totalSemesters) {
                    selectedGlobalSem = chosen.totalSemesters
                }
                showProfileDialog = false
            }
        )
    }
}

@Composable
private fun SemesterSpiCard(
    snap: SemesterPerformance,
    inCgpaWindow: Boolean,
    onAttachPdf: () -> Unit,
    onOpenPdf: () -> Unit,
    onRemovePdf: () -> Unit,
    onEditOfficialSpi: () -> Unit,
    onToggleComplete: () -> Unit
) {
    val ext = LocalLumaColors.current
    val statusColor = semesterStatusColor(snap.status)

    LumaCard(
        containerColor = MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "1. Semester ${snap.globalSemester} SPI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (inCgpaWindow) {
                            "SPI = Σ(Cr × GP) / Σ(Cr) · Contributes to CPI & Degree CGPA"
                        } else {
                            "SPI = Σ(Cr × GP) / Σ(Cr) · Contributes to CPI only (excluded from Degree CGPA)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LumaPillBadge(
                    label = snap.status.label,
                    color = statusColor,
                    showDot = snap.status != SemesterCompletionStatus.NOT_ENTERED
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GtuMetricTile(
                    value = GtuAcademicEngine.formatTwoDecimals(snap.effectiveSpi),
                    label = if (snap.isManualSpiOverride) "Sem ${snap.globalSemester} SPI (Official)" else "Sem ${snap.globalSemester} SPI",
                    modifier = Modifier.weight(1f)
                )
                GtuMetricTile(
                    value = if (snap.applicableCredits > 0.0) formatNumClean(snap.applicableCredits) else "—",
                    label = "Applicable Credits",
                    modifier = Modifier.weight(1f)
                )
                GtuMetricTile(
                    value = if (snap.applicableCredits > 0.0) formatNumClean(snap.applicableCreditPoints) else "—",
                    label = "Credit Points",
                    modifier = Modifier.weight(1f)
                )
            }

            if (snap.missingCreditsForOfficialSpi) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ext.warning.copy(alpha = 0.12f),
                    border = BorderStroke(0.75.dp, ext.warning.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "Official SPI entered without semester credits. Tap \"Edit SPI\" to add semester credits (or add subjects) so Sem ${snap.globalSemester} can be properly weighted in CPI/CGPA.",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Text(
                text = buildAnnotatedString {
                    append("Earned credits: ")
                    withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                        append("${formatNumClean(snap.earnedCredits)} / ${formatNumClean(snap.subjectTotalCredits)}")
                    }
                    append(" · Unresolved backlogs: ")
                    withStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = if (snap.unresolvedBacklogs > 0) ext.danger else MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        append("${snap.unresolvedBacklogs}")
                    }
                    if (snap.clearedBacklogs > 0) {
                        append(" · Cleared: ")
                        withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = ext.success)) {
                            append("${snap.clearedBacklogs}")
                        }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Actions row: PDF, Completion status toggle, Official SPI
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    if (snap.pdfUri.isBlank()) {
                        SoftActionChipButton(
                            text = "Attach PDF",
                            icon = Icons.Rounded.AttachFile,
                            onClick = onAttachPdf
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            SoftActionChipButton(
                                text = "Open PDF",
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                onClick = onOpenPdf,
                                accent = MaterialTheme.colorScheme.primary
                            )
                            SoftActionChipButton(
                                text = "Replace",
                                icon = Icons.Rounded.Description,
                                onClick = onAttachPdf
                            )
                            IconButton(
                                onClick = onRemovePdf,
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
                    }
                }
                item {
                    SoftActionChipButton(
                        text = if (snap.isManualSpiOverride) "Edit SPI" else "Set SPI",
                        icon = Icons.Rounded.Tune,
                        onClick = onEditOfficialSpi
                    )
                }
                if (snap.hasAnyData) {
                    item {
                        SoftActionChipButton(
                            text = if (snap.isResultComplete) "Mark Incomplete" else "Mark Complete",
                            icon = if (snap.isResultComplete) Icons.Rounded.Schedule else Icons.Rounded.CheckCircleOutline,
                            onClick = onToggleComplete,
                            accent = if (snap.isResultComplete) MaterialTheme.colorScheme.onSurfaceVariant else ext.success
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverallCpiCard(
    overallCpi: CpiSummary,
    cpiUpToSelected: CpiSummary,
    selectedGlobalSem: Int,
    totalSemesters: Int
) {
    val ext = LocalLumaColors.current
    val cpiClassColor = classificationAccentColor(overallCpi.classification)

    LumaCard(
        containerColor = MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "2. Overall CPI (Sem 1–${overallCpi.latestIncludedSemester ?: totalSemesters})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Total credit points / total credits from Sem 1 onward · % = (CPI − 0.5) × 10",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LumaPillBadge(
                    label = overallCpi.classification ?: "No CPI Yet",
                    color = cpiClassColor,
                    showDot = overallCpi.classification != null
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GtuMetricTile(
                    value = GtuAcademicEngine.formatTwoDecimals(overallCpi.value),
                    label = "Overall CPI",
                    modifier = Modifier.weight(1f)
                )
                GtuMetricTile(
                    value = GtuAcademicEngine.formatPercent(overallCpi.equivalentPercentage),
                    label = "CPI Percentage",
                    modifier = Modifier.weight(1f)
                )
                GtuMetricTile(
                    value = GtuAcademicEngine.formatTwoDecimals(cpiUpToSelected.value),
                    label = "CPI up to Sem $selectedGlobalSem",
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = buildAnnotatedString {
                    append("CPI credits: ")
                    withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                        append(formatNumClean(overallCpi.totalApplicableCredits))
                    }
                    append(" · Credit points: ")
                    withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                        append(formatNumClean(overallCpi.totalCreditPoints))
                    }
                    if (overallCpi.includedSemesters.isNotEmpty()) {
                        append(" · Sem ")
                        withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) {
                            append(overallCpi.includedSemesters.joinToString(", "))
                        }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (overallCpi.totalUnresolvedBacklogs > 0) {
                Text(
                    text = "Includes ${overallCpi.totalUnresolvedBacklogs} unresolved backlog${if (overallCpi.totalUnresolvedBacklogs == 1) "" else "s"} across Semesters 1–$totalSemesters (counted at 0 gp until cleared).",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.danger
                )
            }
        }
    }
}

@Composable
private fun DegreeCgpaBreakdownCard(
    cgpa: CgpaSummary,
    eligibility: DegreeEligibilitySummary,
    profile: AcademicProgrammeProfile,
    onSelectSemester: ((Int) -> Unit)? = null
) {
    val ext = LocalLumaColors.current
    val statusColor = cgpaStatusAccentColor(cgpa.status)
    val classColor = classificationAccentColor(cgpa.classification)
    val semRangeLabel = "Sem ${cgpa.eligibleSemesters.first()}–${cgpa.eligibleSemesters.last()}"

    LumaCard(
        containerColor = MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "3. Degree CGPA ($semRangeLabel Only)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (cgpa.excludedSemesters.isNotEmpty()) {
                            "ONLY Semesters ${cgpa.eligibleSemesters.joinToString(", ")} · Sem ${cgpa.excludedSemesters.first()}–${cgpa.excludedSemesters.last()} strictly excluded · % = (CGPA − 0.5) × 10"
                        } else {
                            "Semesters ${cgpa.eligibleSemesters.first()}–${cgpa.eligibleSemesters.last()} · % = (CGPA − 0.5) × 10"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LumaPillBadge(
                    label = cgpa.status.label,
                    color = statusColor,
                    showDot = true
                )
            }

            // Primary CGPA metrics: Final/Provisional CGPA + Equivalent Percentage
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GtuMetricTile(
                    value = GtuAcademicEngine.formatTwoDecimals(cgpa.value),
                    label = if (cgpa.status == CgpaStatus.PROVISIONAL) "Provisional CGPA" else "Degree CGPA",
                    modifier = Modifier.weight(1f)
                )
                GtuMetricTile(
                    value = GtuAcademicEngine.formatPercent(cgpa.equivalentPercentage),
                    label = "CGPA Percentage",
                    modifier = Modifier.weight(1f)
                )
            }

            // CGPA Class Classification (displayed separately from CPI classification)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ext.cardSoftBg,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "CGPA Class Classification",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = cgpa.classification ?: "Not available until $semRangeLabel grades are entered",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (cgpa.classification != null) classColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LumaPillBadge(
                        label = cgpa.status.label,
                        color = statusColor
                    )
                }
            }

            // Provisional / Status explanation notice
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = statusColor.copy(alpha = 0.10f),
                border = BorderStroke(0.75.dp, statusColor.copy(alpha = 0.35f))
            ) {
                Text(
                    text = cgpa.statusDetail,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Explicit per-semester contribution breakdown (Sem 5, 6, 7, 8)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "CGPA Calculation Breakdown ($semRangeLabel)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                cgpa.contributions.forEach { contrib ->
                    CgpaContributionRow(
                        contribution = contrib,
                        onClick = onSelectSemester?.let { cb -> { cb(contrib.globalSemester) } }
                    )
                }

                // Totals row
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Total Applicable ($semRangeLabel)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Credits: ${formatNumClean(cgpa.totalApplicableCredits)} · Credit Points: ${formatNumClean(cgpa.totalCreditPoints)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = GtuAcademicEngine.formatTwoDecimals(cgpa.value),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            LumaDivider()

            // Independent Degree Eligibility Check (never decided solely from CGPA)
            val eligColor = if (eligibility.isEligible) ext.success else if (eligibility.backlogSemesters.isNotEmpty()) ext.danger else ext.dustyBlue
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Degree Passing Requirements (Sem 1–${profile.totalSemesters})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LumaPillBadge(
                        label = if (eligibility.isEligible) "Requirements Met" else "Independent Check",
                        color = eligColor
                    )
                }
                Text(
                    text = eligibility.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CgpaContributionRow(
    contribution: CgpaSemesterContribution,
    onClick: (() -> Unit)?
) {
    val ext = LocalLumaColors.current
    val statusColor = semesterStatusColor(contribution.status)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .clickable(onClick = onClick)
                } else Modifier
            ),
        shape = RoundedCornerShape(11.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Sem ${contribution.globalSemester}",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(54.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = if (contribution.includedInCalculation) {
                        "SPI ${GtuAcademicEngine.formatTwoDecimals(contribution.spi)} · ${formatNumClean(contribution.applicableCredits)} cr · ${formatNumClean(contribution.creditPoints)} pts"
                    } else {
                        "Not counted yet · missing results or credits"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = if (contribution.includedInCalculation) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LumaPillBadge(
                label = contribution.status.label,
                color = statusColor
            )
        }
    }
}

@Composable
private fun SemesterSubjectsCard(
    snap: SemesterPerformance,
    onAddGrade: () -> Unit,
    onEditAttempt: (ResultSubjectEntity) -> Unit,
    onRecordNewAttempt: (ResolvedSubjectRecord) -> Unit,
    onDeleteAttempt: (ResultSubjectEntity) -> Unit
) {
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
                    val attemptsNote = if (snap.rawAttempts.size > snap.resolvedSubjects.size) {
                        " · ${snap.rawAttempts.size} total attempts"
                    } else ""
                    Text(
                        text = "Semester ${snap.globalSemester} Subjects (${snap.resolvedSubjects.size})$attemptsNote",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Unique subjects counted once · historical remedial & improvement attempts preserved",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onAddGrade,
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

            if (snap.resolvedSubjects.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Add your GTU subject grades (AA–FF) and actual subject credits to compute SPI, Overall CPI, and Sem 5–8 Degree CGPA.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    LumaPrimaryButton(
                        text = "Add First Subject Grade",
                        icon = Icons.Rounded.Add,
                        onClick = onAddGrade
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    snap.resolvedSubjects.forEach { record ->
                        GtuSubjectRecordRow(
                            record = record,
                            onEditAttempt = onEditAttempt,
                            onRecordNewAttempt = { onRecordNewAttempt(record) },
                            onDeleteAttempt = onDeleteAttempt
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GtuSubjectRecordRow(
    record: ResolvedSubjectRecord,
    onEditAttempt: (ResultSubjectEntity) -> Unit,
    onRecordNewAttempt: () -> Unit,
    onDeleteAttempt: (ResultSubjectEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    val subject = record.effective
    val gradeColor = gradeAccentColor(subject.grade)
    var showHistory by remember(record.canonicalKey) { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = ext.cardSoftBg,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                        when {
                            record.hasUnresolvedBacklog -> LumaPillBadge(label = "Backlog", color = ext.danger)
                            record.wasBacklogCleared -> LumaPillBadge(label = "Cleared", color = ext.success)
                            record.wasGradeImproved -> LumaPillBadge(label = "Improved", color = ext.dustyBlue)
                        }
                    }
                    val codePrefix = subject.subjectCode.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
                    Text(
                        text = "$codePrefix${formatNumClean(subject.credits)} cr · ${formatNumClean(record.effectiveGradePoint)} gp · ${formatNumClean(record.creditPoints)} pts",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onRecordNewAttempt,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay,
                        contentDescription = "Record remedial or improvement attempt",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onEditAttempt(subject) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit effective attempt",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onDeleteAttempt(subject) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete subject grade",
                        tint = ext.danger,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (record.historicalAttemptCount > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showHistory = !showHistory }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${record.historicalAttemptCount} attempts recorded (effective: #${subject.attemptNumber}) · ${if (showHistory) "Hide history" else "Show history"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (showHistory) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        record.attempts.forEach { att ->
                            val isEff = att.id == subject.id
                            val attTypeLabel = GtuAttemptType.fromKey(att.attemptType).label
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${att.attemptNumber} $attTypeLabel · ${att.grade.uppercase(Locale.US)} (${formatNumClean(GtuAcademicEngine.resolvedGradePoint(att))} gp)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    fontWeight = if (isEff) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isEff) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (isEff) "Counted" else "Preserved",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isEff) ext.success else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GtuYearWiseView(
    report: GtuAcademicReport,
    onOpenSemester: (Int) -> Unit,
    onAttachPdf: (year: Int, semester: Int) -> Unit,
    onOpenPdf: (year: Int, semester: Int, uri: String) -> Unit
) {
    val ext = LocalLumaColors.current
    val totalYears = (report.profile.totalSemesters + 1) / 2

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Separated Overall CPI & Degree CGPA Summary
        LumaCard(
            containerColor = MaterialTheme.colorScheme.surface,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "GTU Academic History",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "CPI covers Sem 1–${report.profile.totalSemesters} · Degree CGPA strictly uses Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LumaPillBadge(
                        label = report.degreeCgpa.status.label,
                        color = cgpaStatusAccentColor(report.degreeCgpa.status),
                        showDot = true
                    )
                }

                // Separate CPI row vs CGPA row (never mixed)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatTwoDecimals(report.overallCpi.value),
                        label = "Overall CPI (Sem 1–${report.overallCpi.latestIncludedSemester ?: report.profile.totalSemesters})",
                        modifier = Modifier.weight(1f)
                    )
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatPercent(report.overallCpi.equivalentPercentage),
                        label = "CPI %",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatTwoDecimals(report.degreeCgpa.value),
                        label = "Degree CGPA (Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()})",
                        modifier = Modifier.weight(1f)
                    )
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatPercent(report.degreeCgpa.equivalentPercentage),
                        label = "CGPA %",
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = buildAnnotatedString {
                        append("CPI Class: ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = classificationAccentColor(report.overallCpi.classification))) {
                            append(report.overallCpi.classification ?: "—")
                        }
                        append("\nCGPA Class: ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = classificationAccentColor(report.degreeCgpa.classification))) {
                            append(report.degreeCgpa.classification ?: "Awaiting Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Total earned credits: ${formatNumClean(report.totalCreditsEarnedAll)} / ${formatNumClean(report.totalCreditsAttemptedAll)} · Active backlogs: ${report.totalUnresolvedBacklogsAll} · Preserved attempts: ${report.totalHistoricalAttemptsAll}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DegreeCgpaBreakdownCard(
            cgpa = report.degreeCgpa,
            eligibility = report.degreeEligibility,
            profile = report.profile,
            onSelectSemester = onOpenSemester
        )

        // Year cards
        (1..totalYears).forEach { year ->
            val semNums = listOf((year - 1) * 2 + 1, (year - 1) * 2 + 2)
                .filter { it <= report.profile.totalSemesters }
            val yearSnaps = semNums.map { report.semester(it) }
            val yearCredits = yearSnaps.filter { it.contributesToWeightedIndex }.sumOf { it.applicableCredits }
            val yearPoints = yearSnaps.filter { it.contributesToWeightedIndex }.sumOf { it.applicableCreditPoints }
            val yearSpi = if (yearCredits > 0.0) yearPoints / yearCredits else null
            val yearEndCpi = GtuAcademicEngine.computeCpi(report.semesters, semNums.last())
            val yearEarned = yearSnaps.sumOf { it.earnedCredits }
            val yearTotal = yearSnaps.sumOf { it.applicableCredits }
            val yearBacklogs = yearSnaps.sumOf { it.unresolvedBacklogs }
            val countsInCgpa = semNums.any { it in report.profile.cgpaSemesters }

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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Year $year",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Sem ${semNums.joinToString(" & ")} · ${if (countsInCgpa) "CPI & Degree CGPA" else "CPI Only (Excluded from CGPA)"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Credits ${formatNumClean(yearEarned)}/${formatNumClean(yearTotal)} · Points ${formatNumClean(yearPoints)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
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
                                label = "Yr SPI ${GtuAcademicEngine.formatTwoDecimals(yearSpi)}",
                                color = if (yearSpi != null) MaterialTheme.colorScheme.primary else ext.neutralGrey
                            )
                        }
                    }

                    if (yearEndCpi.value != null) {
                        Text(
                            text = "Cumulative CPI after Year $year: ${GtuAcademicEngine.formatTwoDecimals(yearEndCpi.value)} (${GtuAcademicEngine.formatPercent(yearEndCpi.equivalentPercentage)} · ${yearEndCpi.classification ?: "—"})",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    LumaDivider()

                    yearSnaps.forEach { semSnap ->
                        YearSemesterRow(
                            snap = semSnap,
                            inCgpaWindow = semSnap.globalSemester in report.profile.cgpaSemesters,
                            onOpenSemester = { onOpenSemester(semSnap.globalSemester) },
                            onPdfClick = {
                                if (semSnap.pdfUri.isBlank()) {
                                    onAttachPdf(semSnap.yearNumber, semSnap.semesterInYear)
                                } else {
                                    onOpenPdf(semSnap.yearNumber, semSnap.semesterInYear, semSnap.pdfUri)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GtuProjectionCalculatorView(report: GtuAcademicReport) {
    val ext = LocalLumaColors.current
    val cgpaSems = report.profile.cgpaSemesters
    val semRangeLabel = "Sem ${cgpaSems.first()}–${cgpaSems.last()}"

    var targetCgpaText by remember(report.profile) { mutableStateOf("7.10") }
    val spiInputs = remember(report.profile) { mutableStateMapOf<Int, String>() }
    val creditInputs = remember(report.profile) {
        mutableStateMapOf<Int, String>().apply {
            cgpaSems.forEach { semNum ->
                val actual = report.semester(semNum)
                this[semNum] = if (actual.applicableCredits > 0.0) formatNumClean(actual.applicableCredits) else "24"
            }
        }
    }

    val plannedRemainingCredits = cgpaSems.associateWith { semNum ->
        creditInputs[semNum]?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: 24.0
    }
    val parsedTarget = targetCgpaText.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0, 10.0) ?: 7.10
    val targetRequirement = remember(report, parsedTarget, plannedRemainingCredits) {
        GtuAcademicEngine.requiredSpiForTargetCgpa(
            report = report,
            targetCgpa = parsedTarget,
            plannedRemainingCreditsBySem = plannedRemainingCredits
        )
    }

    val projectedSemesterInputs = cgpaSems.mapNotNull { semNum ->
        val spi = spiInputs[semNum]?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..10.0 }
            ?: return@mapNotNull null
        val credits = creditInputs[semNum]?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            ?: return@mapNotNull null
        ProjectedSemesterInput(globalSemester = semNum, expectedSpi = spi, expectedCredits = credits)
    }

    val projectedOutcome = remember(report, projectedSemesterInputs) {
        GtuAcademicEngine.projectPerformance(report, projectedSemesterInputs)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Card 1: Target Degree CGPA Planner (Strictly Semesters 5-8)
        LumaCard(
            containerColor = MaterialTheme.colorScheme.surface,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Target Degree CGPA Planner ($semRangeLabel)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Calculates the credit-weighted SPI required in remaining $semRangeLabel semesters. Semesters 1–4 are excluded from Degree CGPA.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(
                        listOf(
                            "5.50" to "5.50 Second",
                            "6.50" to "6.50 First",
                            "7.10" to "7.10 Distinction",
                            "8.00" to "8.00",
                            "8.50" to "8.50",
                            "9.00" to "9.00"
                        )
                    ) { (valStr, label) ->
                        LumaFilterPill(
                            label = label,
                            selected = targetCgpaText.trim() == valStr,
                            onClick = { targetCgpaText = valStr }
                        )
                    }
                }

                OutlinedTextField(
                    value = targetCgpaText,
                    onValueChange = { targetCgpaText = it },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text("Target Degree CGPA (0.00 – 10.00)") },
                    modifier = Modifier.fillMaxWidth()
                )

                val reqColor = when {
                    targetRequirement.isAlreadyAchieved -> ext.success
                    targetRequirement.isAchievable -> MaterialTheme.colorScheme.primary
                    else -> ext.danger
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = reqColor.copy(alpha = 0.10f),
                    border = BorderStroke(0.8.dp, reqColor.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = targetRequirement.requiredAverageSpi?.let {
                                "Required Remaining $semRangeLabel SPI: ${GtuAcademicEngine.formatTwoDecimals(it)}"
                            } ?: "Target Status",
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                            fontWeight = FontWeight.Bold,
                            color = reqColor
                        )
                        Text(
                            text = targetRequirement.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Target % = ${GtuAcademicEngine.formatPercent(MarksCalculator.gtuPercentageOrNull(parsedTarget))} · ${MarksCalculator.gtuClassClassification(parsedTarget) ?: "—"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Card 2: What-If Semester 5-8 Simulator
        LumaCard(
            containerColor = MaterialTheme.colorScheme.surface,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "What-If Simulator ($semRangeLabel)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Enter expected SPI & credits for upcoming or simulated $semRangeLabel semesters. Leave blank to use actual saved results.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (spiInputs.isNotEmpty()) {
                        TextButton(onClick = { spiInputs.clear() }) { Text("Reset") }
                    }
                }

                cgpaSems.forEach { semNum ->
                    val actual = report.semester(semNum)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.width(66.dp)) {
                            Text(
                                text = "Sem $semNum",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = actual.effectiveSpi?.let { "Act ${GtuAcademicEngine.formatTwoDecimals(it)}" } ?: "Pending",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = spiInputs[semNum] ?: "",
                            onValueChange = { spiInputs[semNum] = it },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text("Exp SPI") },
                            placeholder = { Text(actual.effectiveSpi?.let { GtuAcademicEngine.formatTwoDecimals(it) } ?: "8.00") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = creditInputs[semNum] ?: "24",
                            onValueChange = { creditInputs[semNum] = it },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text("Credits") },
                            modifier = Modifier.width(92.dp)
                        )
                    }
                }

                LumaDivider()

                // Projected Outputs (CGPA strictly separated from CPI)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatTwoDecimals(projectedOutcome.projectedCgpa.value),
                        label = "Projected CGPA ($semRangeLabel)",
                        modifier = Modifier.weight(1f)
                    )
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatPercent(projectedOutcome.projectedCgpa.equivalentPercentage),
                        label = "Projected CGPA %",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatTwoDecimals(projectedOutcome.projectedCpi.value),
                        label = "Projected CPI (Sem 1–${report.profile.totalSemesters})",
                        modifier = Modifier.weight(1f)
                    )
                    GtuMetricTile(
                        value = GtuAcademicEngine.formatPercent(projectedOutcome.projectedCpi.equivalentPercentage),
                        label = "Projected CPI %",
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = buildAnnotatedString {
                        append("Projected CGPA Class: ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = classificationAccentColor(projectedOutcome.projectedCgpa.classification))) {
                            append(projectedOutcome.projectedCgpa.classification ?: "—")
                        }
                        append(" (${projectedOutcome.projectedCgpa.status.label})\nProjected CPI Class: ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = classificationAccentColor(projectedOutcome.projectedCpi.classification))) {
                            append(projectedOutcome.projectedCpi.classification ?: "—")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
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
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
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
private fun YearSemesterRow(
    snap: SemesterPerformance,
    inCgpaWindow: Boolean,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Semester ${snap.globalSemester}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (inCgpaWindow) {
                        LumaPillBadge(label = "CGPA", color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    text = "SPI ${GtuAcademicEngine.formatTwoDecimals(snap.effectiveSpi)} · ${formatNumClean(snap.applicableCredits)} cr · ${formatNumClean(snap.applicableCreditPoints)} pts · ${snap.status.label}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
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
    reattemptRecord: ResolvedSubjectRecord?,
    existingSemesterSubjects: List<ResolvedSubjectRecord>,
    quickPickSubjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSave: (ResultSubjectEntity) -> Unit
) {
    val ext = LocalLumaColors.current
    val isNewAttempt = reattemptRecord != null
    val seedSubject = existing ?: reattemptRecord?.effective

    var subjectCode by remember(existing?.id, reattemptRecord?.canonicalKey) {
        mutableStateOf(seedSubject?.subjectCode ?: "")
    }
    var name by remember(existing?.id, reattemptRecord?.canonicalKey) {
        mutableStateOf(seedSubject?.name ?: "")
    }
    var creditsText by remember(existing?.id, reattemptRecord?.canonicalKey) {
        mutableStateOf(seedSubject?.credits?.let { formatNumClean(it) } ?: "4")
    }
    var selectedGrade by remember(existing?.id, reattemptRecord?.canonicalKey) {
        mutableStateOf(
            if (isNewAttempt) "BB"
            else existing?.grade?.uppercase(Locale.US)?.takeIf { it in GTU_GRADE_ORDER } ?: "AA"
        )
    }
    var attemptType by remember(existing?.id, reattemptRecord?.canonicalKey) {
        mutableStateOf(
            when {
                existing != null -> GtuAttemptType.fromKey(existing.attemptType)
                reattemptRecord != null && reattemptRecord.hasUnresolvedBacklog -> GtuAttemptType.REMEDIAL
                reattemptRecord != null -> GtuAttemptType.IMPROVEMENT
                else -> GtuAttemptType.REGULAR
            }
        )
    }
    var error by remember { mutableStateOf<String?>(null) }

    // Detect if a newly added subject matches an existing subject in this semester so we preserve history instead of duplicating
    val matchedExisting = remember(name, subjectCode, existingSemesterSubjects, existing, reattemptRecord) {
        if (existing != null) null
        else if (reattemptRecord != null) reattemptRecord
        else {
            val probe = ResultSubjectEntity(
                id = "",
                resultSemesterId = resultSemesterId,
                name = name,
                credits = 1.0,
                grade = "AA",
                gradePoint = 10.0,
                subjectCode = subjectCode
            )
            val probeKey = GtuAcademicEngine.canonicalSubjectKey(probe)
            if (name.isBlank() && subjectCode.isBlank()) null
            else existingSemesterSubjects.firstOrNull { it.canonicalKey == probeKey }
        }
    }

    val nextAttemptNumber = remember(existing, matchedExisting) {
        when {
            existing != null -> existing.attemptNumber
            matchedExisting != null -> (matchedExisting.attempts.maxOfOrNull { it.attemptNumber } ?: 1) + 1
            else -> 1
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = {
            Text(
                text = when {
                    isNewAttempt -> "Record Attempt #$nextAttemptNumber (Sem $globalSemester)"
                    existing != null -> "Edit Sem $globalSemester Grade"
                    else -> "Add Sem $globalSemester Grade"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    singleLine = true,
                    enabled = !isNewAttempt,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Subject name") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = subjectCode,
                    onValueChange = { subjectCode = it; error = null },
                    singleLine = true,
                    enabled = !isNewAttempt,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("GTU Subject Code (optional, e.g. 3150703)") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (quickPickSubjects.isNotEmpty() && existing == null && !isNewAttempt) {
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

                if (matchedExisting != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = "Saving as Attempt #$nextAttemptNumber for \"${matchedExisting.effective.name}\". Prior attempts remain preserved in history and this subject will be counted once.",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (matchedExisting != null || existing != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Attempt Type",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(GtuAttemptType.entries) { type ->
                                LumaFilterPill(
                                    label = type.label,
                                    selected = attemptType == type,
                                    onClick = { attemptType = type }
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
                        label = { Text("Actual Subject Credits (e.g. 3, 4, 5)") },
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
                    val trimmedCode = subjectCode.trim().uppercase(Locale.US)
                    val cr = creditsText.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 && it <= 30.0 }
                    val gp = MarksCalculator.gradePointFor(selectedGrade)
                    if (trimmedName.isBlank()) {
                        error = "Please enter a subject name."
                    } else if (cr == null) {
                        error = "Enter valid credits greater than 0."
                    } else if (gp == null) {
                        error = "Select a valid GTU grade (AA–FF)."
                    } else {
                        val resolvedAttemptType = if (matchedExisting != null && attemptType == GtuAttemptType.REGULAR) {
                            if (matchedExisting.hasUnresolvedBacklog) GtuAttemptType.REMEDIAL else GtuAttemptType.IMPROVEMENT
                        } else {
                            attemptType
                        }
                        onSave(
                            ResultSubjectEntity(
                                id = existing?.id ?: "rsub_${UUID.randomUUID().toString().take(10)}",
                                resultSemesterId = resultSemesterId,
                                name = trimmedName,
                                credits = cr,
                                grade = selectedGrade,
                                gradePoint = gp,
                                passed = gp > 0.0,
                                subjectCode = trimmedCode,
                                attemptNumber = nextAttemptNumber,
                                attemptType = resolvedAttemptType.key,
                                recordedAt = existing?.recordedAt?.takeIf { it > 0L } ?: System.currentTimeMillis()
                            )
                        )
                    }
                }
            ) {
                Text(
                    when {
                        isNewAttempt -> "Save Attempt #$nextAttemptNumber"
                        existing == null -> "Add Grade"
                        else -> "Save"
                    }
                )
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
    currentOfficialCredits: Double?,
    autoComputedSpi: Double?,
    subjectTotalCredits: Double,
    onDismiss: () -> Unit,
    onSave: (Double?, Double?) -> Unit
) {
    val ext = LocalLumaColors.current
    var spiText by remember(globalSemester, currentManualSpi) {
        mutableStateOf(currentManualSpi?.let { String.format(Locale.US, "%.2f", it) } ?: "")
    }
    var creditsText by remember(globalSemester, currentOfficialCredits, subjectTotalCredits) {
        val initialCr = currentOfficialCredits ?: subjectTotalCredits.takeIf { it > 0.0 }
        mutableStateOf(initialCr?.let { formatNumClean(it) } ?: "")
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
                        "Auto-computed from subjects: ${String.format(Locale.US, "%.2f", autoComputedSpi)} (${formatNumClean(subjectTotalCredits)} cr). Enter official marksheet SPI and actual semester credits, or leave blank to auto-compute."
                    } else {
                        "Enter your official GTU SPI (0.00–10.00) and actual semester credits so CPI and Sem 5–8 CGPA stay accurately credit-weighted."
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
                    label = { Text("Official SPI (0.00 to 10.00)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = creditsText,
                    onValueChange = { creditsText = it; error = null },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text("Semester Total Credits (e.g. 22, 24)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (currentManualSpi != null) {
                    OutlinedButton(
                        onClick = { onSave(null, null) },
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
                    val trimmedSpi = spiText.trim()
                    if (trimmedSpi.isEmpty()) {
                        onSave(null, null)
                    } else {
                        val v = trimmedSpi.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..10.0 }
                        val cr = creditsText.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 && it <= 100.0 }
                            ?: subjectTotalCredits.takeIf { it > 0.0 }
                        if (v == null) {
                            error = "SPI must be between 0.00 and 10.00."
                        } else if (cr == null) {
                            error = "Enter actual semester credits (> 0) for accurate weighted CPI/CGPA."
                        } else {
                            onSave(v, cr)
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

@Composable
private fun ProgrammeProfileDialog(
    current: AcademicProgrammeProfile,
    onDismiss: () -> Unit,
    onSelect: (AcademicProgrammeProfile) -> Unit
) {
    val ext = LocalLumaColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = ext.cardBg,
        title = {
            Text(
                text = "Academic Programme Profile",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "The strict Semester 5–8 CGPA rule applies specifically to the 8-semester GTU B.E./B.Tech profile. Choose another profile only if your programme follows different official rules.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AcademicProgrammeProfile.entries.forEach { prof ->
                    val selected = prof == current
                    Surface(
                        onClick = { onSelect(prof) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else ext.cardSoftBg,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 0.75.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = prof.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = prof.cgpaRuleSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
