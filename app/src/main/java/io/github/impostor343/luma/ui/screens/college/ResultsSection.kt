package io.github.impostor343.luma.ui.screens.college

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.impostor343.luma.data.db.AttendanceRecordEntity
import io.github.impostor343.luma.data.db.InternalMarksEntity
import io.github.impostor343.luma.data.db.LumaDatabase
import io.github.impostor343.luma.data.db.ResultSemesterEntity
import io.github.impostor343.luma.data.db.ResultsDao
import io.github.impostor343.luma.data.db.SemesterEntity
import io.github.impostor343.luma.data.db.SubjectEntity
import io.github.impostor343.luma.domain.MarksCalculator
import io.github.impostor343.luma.security.AppLockManager
import io.github.impostor343.luma.ui.components.LumaCard
import io.github.impostor343.luma.ui.components.LumaPillBadge
import io.github.impostor343.luma.ui.components.LumaSegmentedControl
import io.github.impostor343.luma.ui.security.PinDialog
import io.github.impostor343.luma.ui.theme.LocalLumaColors
import io.github.impostor343.luma.ui.theme.MonoFontFamily
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.Locale

private enum class ResultsSectionTab(val label: String) {
    INTERNAL("Internal & Bonus"),
    GTU("GTU Results")
}

/** Every change goes through: warning dialog, then the app PIN (if one is set), then the action. */
private class GuardedAction(val title: String, val message: String, val action: () -> Unit)

private fun globalSemester(year: Int, semester: Int): Int = (year - 1) * 2 + semester

private fun trimNum(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.2f", v)

private fun overallAttendancePercent(
    subjects: List<SubjectEntity>,
    records: List<AttendanceRecordEntity>,
    thresholdPercent: Int
): Double? {
    val summary = io.github.impostor343.luma.domain.AttendanceCalculator.calculateOverall(
        subjects = subjects,
        records = records,
        thresholdPercent = thresholdPercent
    )
    return if (summary.totalConducted == 0) null else summary.percentage
}

/** True when every lecture on the semester's first 4 class days was attended (none absent, at least one attended). */
private fun firstFourDaysAllAttended(records: List<AttendanceRecordEntity>): Boolean {
    val firstDays = records.map { it.dateIso }.distinct().sorted().take(4)
    if (firstDays.size < 4) return false
    val onThoseDays = records.filter { it.dateIso in firstDays }
    return onThoseDays.none { it.status == "ABSENT" } && onThoseDays.any { it.status == "ATTENDED" }
}

/**
 * Allocates a single semester's independent bonus pool across its eligible subjects.
 * A subject is eligible only after BOTH mid-sem marks have been entered.
 * Stage 1: use the pool to bring every eligible subject below 26 toward 26.
 * If the pool cannot cover all deficits, share it proportionally across those
 * deficits so no subject is arbitrarily prioritised by its rank.
 * Stage 2: only after every eligible subject has reached 26, spend any
 * remainder on subjects whose original raw mark was above 26, lowest first,
 * filling each toward 30. Subjects at/below 26 are not topped up in this stage.
 * The shared pool is never exceeded and no final mark can exceed 30.
 */
internal fun allocateSemesterBonus(
    subjects: List<SubjectEntity>,
    internals: List<InternalMarksEntity>,
    pool: Double
): Map<String, Double> {
    data class Entry(val id: String, val name: String, val raw: Double, var bonus: Double = 0.0)

    val entries = subjects.mapNotNull { subject ->
        val row = internals.firstOrNull { it.subjectId == subject.id } ?: return@mapNotNull null
        val mid1 = row.mid1?.takeIf { it.isFinite() } ?: return@mapNotNull null
        val mid2 = row.mid2?.takeIf { it.isFinite() } ?: return@mapNotNull null
        val raw = MarksCalculator.internal(mid1, mid2, 0.0).rawMarks.coerceIn(0.0, 30.0)
        Entry(subject.id, subject.name, raw)
    }

    var remaining = pool.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
    val belowTarget = entries.filter { it.raw < 26.0 }
    val totalNeeded = belowTarget.sumOf { 26.0 - it.raw }

    // Stage 1: cover all subjects' deficits to 26. If the pool is short,
    // distribute it proportionally to each subject's deficit (not lowest-first).
    if (totalNeeded > 0.0 && remaining > 0.0) {
        if (remaining >= totalNeeded) {
            belowTarget.forEach { it.bonus = 26.0 - it.raw }
            remaining -= totalNeeded
        } else {
            val available = remaining
            belowTarget.forEach { entry ->
                entry.bonus = available * (26.0 - entry.raw) / totalNeeded
            }
            remaining = 0.0
        }
    }

    // Stage 2: only when every eligible subject has reached at least 26.
    val allAtTarget = entries.all { it.raw + it.bonus >= 26.0 - 0.000001 }
    if (allAtTarget && remaining > 0.000001) {
        entries.filter { it.raw > 26.0 }
            .sortedWith(compareBy<Entry> { it.raw }.thenBy { it.name.lowercase(Locale.US) }.thenBy { it.id })
            .forEach { entry ->
                if (remaining <= 0.000001) return@forEach
                val needed = 30.0 - entry.raw
                val grant = minOf(needed, remaining)
                entry.bonus += grant
                remaining -= grant
            }
    }

    return entries.associate { it.id to it.bonus }
}

/** After one successful PIN or fingerprint check, Results edits need only the warning for 5 minutes. */
private object ResultsUnlock {
    private const val WINDOW_MS = 5 * 60 * 1000L
    @Volatile private var until = 0L
    fun isOpen(): Boolean = System.currentTimeMillis() < until
    fun open() { until = System.currentTimeMillis() + WINDOW_MS }
}

/**
 * Per-semester independent bonus settings.
 * Every preference key is strictly scoped to [semesterId] so changing bonus inputs in one
 * semester NEVER modifies any other semester.
 */
private object SemesterBonusStore {
    private const val PREFS = "luma_semester_bonus_v2"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun attKey(semesterId: String) = "sem_${semesterId}_att"
    private fun fourKey(semesterId: String) = "sem_${semesterId}_four"
    private fun extraKey(semesterId: String) = "sem_${semesterId}_extra"

    fun attendanceOverride(context: Context, semesterId: String?): Double? {
        if (semesterId.isNullOrBlank()) return null
        val p = prefs(context)
        val key = attKey(semesterId)
        return if (p.contains(key)) p.getFloat(key, 0f).toDouble() else null
    }

    fun firstFourOverride(context: Context, semesterId: String?): Boolean? {
        if (semesterId.isNullOrBlank()) return null
        val p = prefs(context)
        val key = fourKey(semesterId)
        return if (p.contains(key)) p.getBoolean(key, false) else null
    }

    fun extraBonus(context: Context, semesterId: String?): Double {
        if (semesterId.isNullOrBlank()) return 0.0
        val p = prefs(context)
        val key = extraKey(semesterId)
        return if (p.contains(key)) p.getFloat(key, 0f).toDouble().coerceIn(0.0, 100.0) else 0.0
    }

    fun save(
        context: Context,
        semesterId: String?,
        attendance: Double?,
        firstFour: Boolean?,
        extraBonus: Double
    ) {
        if (semesterId.isNullOrBlank()) return
        val editor = prefs(context).edit()
        val aKey = attKey(semesterId)
        val fKey = fourKey(semesterId)
        val eKey = extraKey(semesterId)
        if (attendance == null) editor.remove(aKey) else editor.putFloat(aKey, attendance.coerceIn(0.0, 100.0).toFloat())
        if (firstFour == null) editor.remove(fKey) else editor.putBoolean(fKey, firstFour)
        val safeExtra = (extraBonus.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 100.0)
        if (safeExtra <= 0.0) editor.remove(eKey) else editor.putFloat(eKey, safeExtra.toFloat())
        editor.apply()
    }
}

private suspend fun updateSemester(
    dao: ResultsDao,
    existing: List<ResultSemesterEntity>,
    year: Int,
    semester: Int,
    change: (ResultSemesterEntity) -> ResultSemesterEntity
) {
    val id = "rs_${year}_$semester"
    val current = existing.firstOrNull { it.id == id }
        ?: ResultSemesterEntity(id = id, yearNumber = year, semesterNumber = semester)
    dao.upsertSemester(change(current))
}

private fun openPdf(context: Context, uri: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse(uri), "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // No PDF viewer installed.
    }
}

@Composable
fun ResultsSection(
    activeSubjects: List<SubjectEntity>,
    activeAttendance: List<AttendanceRecordEntity>,
    activeSemester: SemesterEntity? = null
) {
    val context = LocalContext.current
    val ext = LocalLumaColors.current
    val dao = remember { LumaDatabase.getInstance(context).resultsDao() }
    val scope = rememberCoroutineScope()

    val dataLoadError = remember { MutableStateFlow<String?>(null) }
    val dataLoadErrorMessage by dataLoadError.collectAsState(initial = null)
    val semestersFlow = remember(dao) {
        dao.observeSemesters().catch {
            dataLoadError.value = "Some semester results could not be loaded. Your saved data has not been deleted."
            emit(emptyList())
        }
    }
    val subjectsFlow = remember(dao) {
        dao.observeSubjects().catch {
            dataLoadError.value = "Some subject results could not be loaded. Your saved data has not been deleted."
            emit(emptyList())
        }
    }
    val internalsFlow = remember(dao) {
        dao.observeInternal().catch {
            dataLoadError.value = "Some internal marks could not be loaded. Your saved data has not been deleted."
            emit(emptyList())
        }
    }
    val semestersRaw by semestersFlow.collectAsState(initial = emptyList())
    val resultSubjectsRaw by subjectsFlow.collectAsState(initial = emptyList())
    val internalsRaw by internalsFlow.collectAsState(initial = emptyList())

    val semesters = remember(semestersRaw) { semestersRaw.distinctBy { it.id } }
    val resultSubjects = remember(resultSubjectsRaw) { resultSubjectsRaw.distinctBy { it.id } }
    val internals = remember(internalsRaw) { internalsRaw.distinctBy { it.subjectId } }

    var activeResultsTab by remember { mutableStateOf(ResultsSectionTab.INTERNAL) }
    var warnFor by remember { mutableStateOf<GuardedAction?>(null) }
    var pinFor by remember { mutableStateOf<GuardedAction?>(null) }
    val guard: (String, String, () -> Unit) -> Unit = { title, message, action ->
        warnFor = GuardedAction(title, message, action)
    }

    var pdfTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val target = pdfTarget
        pdfTarget = null
        if (uri != null && target != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            scope.launch {
                updateSemester(dao, semesters, target.first, target.second) {
                    it.copy(pdfUri = uri.toString(), updatedAt = System.currentTimeMillis())
                }
            }
        }
    }

    // Strict per-semester independent bonus pool (scoped by activeSemester.id).
    val activeSemesterId = activeSemester?.id
    val activeSemesterLabel = activeSemester?.name?.takeIf { it.isNotBlank() } ?: "Current Semester"
    var bonusVersion by remember(activeSemesterId) { mutableIntStateOf(0) }
    val autoPercent = remember(activeSubjects, activeAttendance, activeSemester) {
        overallAttendancePercent(
            subjects = activeSubjects,
            records = activeAttendance,
            thresholdPercent = activeSemester?.attendanceThresholdPercent ?: 70
        )
    }
    val autoFirstFour = remember(activeAttendance) { firstFourDaysAllAttended(activeAttendance) }

    val attOverride = remember(activeSemesterId, bonusVersion) {
        SemesterBonusStore.attendanceOverride(context, activeSemesterId)
    }
    val fourOverride = remember(activeSemesterId, bonusVersion) {
        SemesterBonusStore.firstFourOverride(context, activeSemesterId)
    }
    val extraBonusMarks = remember(activeSemesterId, bonusVersion) {
        SemesterBonusStore.extraBonus(context, activeSemesterId)
    }
    val attPercentUsed = attOverride ?: autoPercent
    val firstFourUsed = fourOverride ?: autoFirstFour
    val semesterBonus = MarksCalculator.semesterBonus(
        attendancePercent = attPercentUsed ?: 0.0,
        firstFourAttended = firstFourUsed,
        extraBonus = extraBonusMarks
    )
    val bonusBySubjectId = remember(activeSubjects, internals, semesterBonus) {
        allocateSemesterBonus(activeSubjects, internals, semesterBonus)
    }
    val bonusLeft = (semesterBonus - bonusBySubjectId.values.sum()).coerceAtLeast(0.0)

    fun saveSemester(year: Int, semester: Int, change: (ResultSemesterEntity) -> ResultSemesterEntity) {
        scope.launch { updateSemester(dao, semesters, year, semester, change) }
    }

    // ---- Local composables for Internal Marks & Bonus ----

    @Composable
    fun InternalMarksDialog(
        subject: SubjectEntity,
        row: InternalMarksEntity?,
        onDismiss: () -> Unit,
        onSave: (Double?, Double?) -> Unit
    ) {
        val dialogExt = LocalLumaColors.current
        var mid1 by remember(subject.id, row?.mid1) { mutableStateOf(row?.mid1?.let { trimNum(it) } ?: "") }
        var mid2 by remember(subject.id, row?.mid2) { mutableStateOf(row?.mid2?.let { trimNum(it) } ?: "") }
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(28.dp),
            containerColor = dialogExt.cardBg,
            title = { Text(subject.name, maxLines = 2, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = mid1,
                        onValueChange = { mid1 = it },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = { Text("Mid-sem 1 (out of 60)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = mid2,
                        onValueChange = { mid2 = it },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = { Text("Mid-sem 2 (out of 60)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        onSave(
                            mid1.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0, MarksCalculator.MID_MAX),
                            mid2.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0, MarksCalculator.MID_MAX)
                        )
                        onDismiss()
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
        )
    }

    @Composable
    fun SemesterBonusDialog(
        semesterLabel: String,
        autoPercentVal: Double?,
        autoFirstFourVal: Boolean,
        currentPercent: Double?,
        currentFirstFour: Boolean?,
        currentExtraBonus: Double,
        onDismiss: () -> Unit,
        onSave: (Double?, Boolean?, Double) -> Unit
    ) {
        val dialogExt = LocalLumaColors.current
        var att by remember(semesterLabel, currentPercent) {
            mutableStateOf(currentPercent?.let { trimNum(it) } ?: "")
        }
        var fourOn by remember(semesterLabel, currentFirstFour, autoFirstFourVal) {
            mutableStateOf(currentFirstFour ?: autoFirstFourVal)
        }
        var fourTouched by remember(semesterLabel, currentFirstFour) {
            mutableStateOf(currentFirstFour != null)
        }
        var extraText by remember(semesterLabel, currentExtraBonus) {
            mutableStateOf(if (currentExtraBonus > 0.0) trimNum(currentExtraBonus) else "")
        }

        val previewAtt = att.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: autoPercentVal ?: 0.0
        val previewAttMarks = MarksCalculator.attendanceBonus(previewAtt)
        val previewFourMarks = if (fourOn) MarksCalculator.FIRST_DAYS_BONUS else 0.0
        val previewExtraMarks = (extraText.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 100.0)
        val previewTotal = previewAttMarks + previewFourMarks + previewExtraMarks

        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(28.dp),
            containerColor = dialogExt.cardBg,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("$semesterLabel Bonus", fontWeight = FontWeight.Bold)
                    Text(
                        text = "Applies only to $semesterLabel. Other semesters stay independent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = att,
                        onValueChange = { att = it },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = {
                            Text(
                                "Attendance % (blank = timetable" +
                                    (autoPercentVal?.let { ": %.0f%%".format(Locale.US, it) } ?: "") + ")"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "First 4 class days attended (+4)",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = fourOn,
                            onCheckedChange = {
                                fourOn = it
                                fourTouched = true
                            }
                        )
                    }
                    OutlinedTextField(
                        value = extraText,
                        onValueChange = { extraText = it },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = { Text("Extra bonus marks (direct add)") },
                        placeholder = { Text("e.g. 5 or 12") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Live pool breakdown preview
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = dialogExt.cardSoftBg,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Total pool: ${trimNum(previewTotal)} marks",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Attendance +${trimNum(previewAttMarks)}  ·  First 4d +${trimNum(previewFourMarks)}  ·  Extra +${trimNum(previewExtraMarks)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (currentPercent != null || currentFirstFour != null || currentExtraBonus > 0.0) {
                        TextButton(
                            onClick = {
                                onSave(null, null, 0.0)
                                onDismiss()
                            }
                        ) {
                            Text("Reset $semesterLabel to automatic")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        val parsedAtt = att.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
                        val resolvedFour = if (fourTouched) fourOn else null
                        val parsedExtra = (extraText.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0)
                            .coerceIn(0.0, 100.0)
                        onSave(parsedAtt, resolvedFour, parsedExtra)
                        onDismiss()
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
        )
    }

    @Composable
    fun SemesterBonusCard(
        semesterLabel: String,
        percent: Double?,
        autoPercentVal: Double?,
        firstFour: Boolean,
        autoFirstFourVal: Boolean,
        extraBonus: Double,
        totalPool: Double,
        remaining: Double
    ) {
        val cardExt = LocalLumaColors.current
        var editing by remember(activeSemesterId) { mutableStateOf(false) }
        val attBonusMarks = MarksCalculator.attendanceBonus(percent ?: 0.0)
        val firstFourMarks = if (firstFour) MarksCalculator.FIRST_DAYS_BONUS else 0.0

        LumaCard(
            containerColor = MaterialTheme.colorScheme.surface,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "$semesterLabel · Bonus Pool",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Independent pool for this semester only · raises <26 first, then >26 toward 30.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LumaPillBadge(
                        label = "${trimNum(totalPool)} pts",
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // 3-tile breakdown: Attendance | First 4 Days | Extra Bonus
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BonusBreakdownTile(
                        value = "+${attBonusMarks.toInt()}",
                        label = "Attendance",
                        sublabel = percent?.let { "${it.toInt()}% (max 15)" } ?: "Auto / 15",
                        modifier = Modifier.weight(1f)
                    )
                    BonusBreakdownTile(
                        value = "+${firstFourMarks.toInt()}",
                        label = "First 4 Days",
                        sublabel = if (firstFour) "Attended" else "Not set",
                        modifier = Modifier.weight(1f)
                    )
                    BonusBreakdownTile(
                        value = "+${trimNum(extraBonus)}",
                        label = "Extra Bonus",
                        sublabel = if (extraBonus > 0.0) "Manual" else "Direct add",
                        modifier = Modifier.weight(1f),
                        highlight = extraBonus > 0.0
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Remaining in pool: ${trimNum(remaining)} marks",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (remaining > 0.0) cardExt.success else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            if (activeSemesterId.isNullOrBlank()) return@OutlinedButton
                            guard(
                                "Edit $semesterLabel bonus",
                                "Changing attendance %, first-4-days bonus, or extra bonus marks for $semesterLabel only."
                            ) {
                                editing = true
                            }
                        },
                        enabled = !activeSemesterId.isNullOrBlank(),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("Edit Bonus")
                    }
                }
            }
        }

        if (editing) {
            SemesterBonusDialog(
                semesterLabel = semesterLabel,
                autoPercentVal = autoPercentVal,
                autoFirstFourVal = autoFirstFourVal,
                currentPercent = attOverride,
                currentFirstFour = fourOverride,
                currentExtraBonus = extraBonus,
                onDismiss = { editing = false },
                onSave = { att, four, extra ->
                    guard(
                        "Save $semesterLabel bonus",
                        "Saving independent bonus settings for $semesterLabel."
                    ) {
                        SemesterBonusStore.save(context, activeSemesterId, att, four, extra)
                        bonusVersion++
                    }
                }
            )
        }
    }

    @Composable
    fun InternalMarksCard(subject: SubjectEntity, allocatedBonus: Double) {
        val cardExt = LocalLumaColors.current
        var editing by remember(subject.id) { mutableStateOf(false) }
        val row = internals.firstOrNull { it.subjectId == subject.id }
        val result = MarksCalculator.internal(
            row?.mid1?.takeIf { it.isFinite() } ?: 0.0,
            row?.mid2?.takeIf { it.isFinite() } ?: 0.0,
            allocatedBonus.takeIf { it.isFinite() } ?: 0.0
        )
        val mood = if (result.reachedTarget) cardExt.success else cardExt.danger

        LumaCard(
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f / 30", result.total),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = mood
                    )
                }
                Text(
                    text = "Mid-sems: ${row?.mid1?.let { trimNum(it) } ?: "–"} + ${row?.mid2?.let { trimNum(it) } ?: "–"} (of 60 each) · raw ${trimNum(result.rawMarks)} · bonus +${trimNum(result.bonusUsed)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (row == null) {
                    Text(
                        text = "Mid-sem marks not entered yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!result.reachedTarget) {
                    Text(
                        text = "Below 26: the semester pool was not enough to raise every subject to 26.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedButton(
                    onClick = {
                        guard("Edit internal marks", "Editing mid-sem marks for ${subject.name}.") { editing = true }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Edit mid-sems") }
            }
        }

        if (editing) {
            InternalMarksDialog(
                subject = subject,
                row = row,
                onDismiss = { editing = false },
                onSave = { m1, m2 ->
                    guard("Save internal marks", "Saving mid-sem marks for ${subject.name}.") {
                        scope.launch {
                            dao.upsertInternal(
                                InternalMarksEntity(
                                    id = "im_${subject.id}",
                                    subjectId = subject.id,
                                    mid1 = m1,
                                    mid2 = m2
                                )
                            )
                        }
                    }
                }
            )
        }
    }

    // ---- Warning and PIN dialogs ----

    warnFor?.let { g ->
        AlertDialog(
            onDismissRequest = { warnFor = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = ext.cardBg,
            title = { Text("Confirm: ${g.title}", fontWeight = FontWeight.Bold) },
            text = { Text("${g.message}\n\nThese values feed your official results. Double-check before saving.") },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        warnFor = null
                        if (AppLockManager.hasPin() && !ResultsUnlock.isOpen()) pinFor = g else g.action()
                    }
                ) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { warnFor = null }) { Text("Cancel") } }
        )
    }

    pinFor?.let { g ->
        PinDialog(
            title = "Enter PIN",
            message = "Enter your app PIN to continue.",
            confirmText = "Unlock",
            onDismiss = { pinFor = null },
            onSubmit = { pin ->
                if (AppLockManager.verifyPin(pin)) {
                    ResultsUnlock.open()
                    pinFor = null
                    g.action()
                    null
                } else {
                    "Wrong PIN. Try again."
                }
            },
            onBiometricSuccess = {
                ResultsUnlock.open()
                pinFor = null
                g.action()
            }
        )
    }

    // ---- Screen ----

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        dataLoadErrorMessage?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        // Clean non-conflicting split: Internal Marks & Bonus Pool vs Dedicated GTU Results
        LumaSegmentedControl(
            items = ResultsSectionTab.entries,
            selected = activeResultsTab,
            labelFor = { it.label },
            onSelect = { activeResultsTab = it },
            testTagPrefix = "results_subtab_"
        )

        when (activeResultsTab) {
            ResultsSectionTab.INTERNAL -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Internal Marks ($activeSemesterLabel)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Two mid-sems of 60 each · Internal = total ÷ 4 (out of 30). Each semester has its own independent bonus pool (attendance + first 4 days + extra bonus): raises subjects below 26 first (proportionally if short), then gives leftovers to subjects above 26 (lowest first) up to 30.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    SemesterBonusCard(
                        semesterLabel = activeSemesterLabel,
                        percent = attPercentUsed,
                        autoPercentVal = autoPercent,
                        firstFour = firstFourUsed,
                        autoFirstFourVal = autoFirstFour,
                        extraBonus = extraBonusMarks,
                        totalPool = semesterBonus,
                        remaining = bonusLeft
                    )

                    if (activeSubjects.isEmpty()) {
                        LumaCard(contentPadding = PaddingValues(16.dp)) {
                            Text(
                                text = "Add subjects in the Attendance tab for $activeSemesterLabel to enter mid-sem marks and allocate this semester's bonus pool.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        activeSubjects.forEach { subject ->
                            InternalMarksCard(subject, bonusBySubjectId[subject.id] ?: 0.0)
                        }
                    }
                }
            }

            ResultsSectionTab.GTU -> {
                GtuResultsSubSection(
                    activeSemester = activeSemester,
                    activeSubjects = activeSubjects,
                    semesters = semesters,
                    resultSubjects = resultSubjects,
                    onUpsertSubject = { entity ->
                        guard(
                            "Save subject grade",
                            "Saving ${entity.name} (${entity.grade}, ${trimNum(entity.credits)} cr) to GTU results."
                        ) {
                            scope.launch { dao.upsertSubject(entity) }
                        }
                    },
                    onDeleteSubject = { entity ->
                        guard(
                            "Delete subject grade",
                            "Removing ${entity.name} from GTU results."
                        ) {
                            scope.launch { dao.deleteSubject(entity.id) }
                        }
                    },
                    onSaveOfficialSpi = { year, sem, spiVal, officialCredits ->
                        val gSem = globalSemester(year, sem)
                        val msg = if (spiVal == null) {
                            "Clearing official SPI override for Semester $gSem so SPI auto-computes from subject grades."
                        } else {
                            val crPart = officialCredits?.let { " (${trimNum(it)} cr)" }.orEmpty()
                            "Saving official SPI ${String.format(Locale.US, "%.2f", spiVal)}$crPart for Semester $gSem."
                        }
                        guard("Save Semester $gSem SPI", msg) {
                            saveSemester(year, sem) {
                                it.copy(
                                    spi = spiVal,
                                    officialCredits = if (spiVal == null) null else officialCredits,
                                    updatedAt = System.currentTimeMillis()
                                )
                            }
                        }
                    },
                    onSetSemesterComplete = { year, sem, isComplete ->
                        val gSem = globalSemester(year, sem)
                        val label = if (isComplete) "Complete" else "Incomplete / Provisional"
                        guard(
                            "Update Semester $gSem status",
                            "Marking Semester $gSem results as $label."
                        ) {
                            saveSemester(year, sem) {
                                it.copy(
                                    isResultComplete = isComplete,
                                    updatedAt = System.currentTimeMillis()
                                )
                            }
                        }
                    },
                    onAttachPdf = { year, sem ->
                        val gSem = globalSemester(year, sem)
                        guard("Attach Result PDF", "Attaching a GTU result PDF to Semester $gSem.") {
                            pdfTarget = year to sem
                            pdfPicker.launch(arrayOf("application/pdf"))
                        }
                    },
                    onOpenPdf = { year, sem, uri ->
                        val gSem = globalSemester(year, sem)
                        guard("Open Result PDF", "Opening the attached GTU result PDF for Semester $gSem.") {
                            openPdf(context, uri)
                        }
                    },
                    onRemovePdf = { year, sem ->
                        val gSem = globalSemester(year, sem)
                        guard("Remove Result PDF", "Removing the attached result PDF link from Semester $gSem.") {
                            saveSemester(year, sem) {
                                it.copy(pdfUri = "", updatedAt = System.currentTimeMillis())
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun BonusBreakdownTile(
    value: String,
    label: String,
    sublabel: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false
) {
    val ext = LocalLumaColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else ext.cardSoftBg,
        border = BorderStroke(
            0.75.dp,
            if (highlight) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sublabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
