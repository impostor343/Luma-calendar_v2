package io.github.impostor343.luma.domain

import io.github.impostor343.luma.data.db.ResultSemesterEntity
import io.github.impostor343.luma.data.db.ResultSubjectEntity
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Configurable programme profiles so the strict Semester 5–8 CGPA rule applies specifically
 * to GTU's eight-semester B.E./B.Tech academic profile without blindly forcing it onto other
 * programme structures.
 */
enum class AcademicProgrammeProfile(
    val key: String,
    val label: String,
    val shortLabel: String,
    val totalSemesters: Int,
    val cgpaSemesters: List<Int>,
    val cgpaRuleSummary: String
) {
    GTU_BE_BTECH_8_SEM(
        key = "gtu_be_btech_8",
        label = "GTU B.E. / B.Tech (8 Semesters)",
        shortLabel = "B.E. / B.Tech · Sem 5–8 CGPA",
        totalSemesters = 8,
        cgpaSemesters = listOf(5, 6, 7, 8),
        cgpaRuleSummary = "Strict GTU B.E./B.Tech rule: Degree CGPA uses ONLY Semesters 5, 6, 7 and 8. Semesters 1–4 count toward CPI only."
    ),
    GTU_DIPLOMA_6_SEM(
        key = "gtu_diploma_6",
        label = "GTU Diploma (6 Semesters)",
        shortLabel = "Diploma · Sem 5–6 CGPA",
        totalSemesters = 6,
        cgpaSemesters = listOf(5, 6),
        cgpaRuleSummary = "GTU Diploma profile: Degree CGPA uses Semesters 5 and 6. Semesters 1–4 count toward CPI only."
    ),
    GTU_PG_4_SEM(
        key = "gtu_pg_4",
        label = "GTU M.E. / M.Tech / MBA (4 Semesters)",
        shortLabel = "PG 4-Sem · Sem 1–4 CGPA",
        totalSemesters = 4,
        cgpaSemesters = listOf(1, 2, 3, 4),
        cgpaRuleSummary = "GTU 4-semester postgraduate profile: CGPA covers Semesters 1 through 4."
    ),
    OTHER_8_SEM_ALL(
        key = "other_8_all",
        label = "Other 8-Semester Programme (All Sem)",
        shortLabel = "Other 8-Sem · Sem 1–8 CGPA",
        totalSemesters = 8,
        cgpaSemesters = listOf(1, 2, 3, 4, 5, 6, 7, 8),
        cgpaRuleSummary = "Alternate 8-semester profile: CGPA covers all completed Semesters 1 through 8."
    );

    companion object {
        fun fromKey(key: String?): AcademicProgrammeProfile =
            entries.firstOrNull { it.key == key } ?: GTU_BE_BTECH_8_SEM
    }
}

enum class GtuAttemptType(val key: String, val label: String) {
    REGULAR("REGULAR", "Regular"),
    REMEDIAL("REMEDIAL", "Remedial / Backlog"),
    IMPROVEMENT("IMPROVEMENT", "Grade Improvement");

    companion object {
        fun fromKey(key: String?): GtuAttemptType =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: REGULAR
    }
}

enum class SemesterCompletionStatus(val label: String) {
    NOT_ENTERED("Not Entered"),
    INCOMPLETE("Incomplete"),
    BACKLOG_PENDING("Backlog Pending"),
    COMPLETE("Complete")
}

enum class CgpaStatus(val label: String) {
    NOT_AVAILABLE("Awaiting Sem 5–8"),
    PROVISIONAL("PROVISIONAL"),
    FINAL("FINAL")
}

/**
 * One deduplicated subject in a semester with its complete preserved attempt history.
 * Historical attempts are never deleted; exactly one effective attempt is counted toward
 * SPI, CPI, and CGPA so duplicate subjects are never counted twice.
 */
data class ResolvedSubjectRecord(
    val canonicalKey: String,
    val effective: ResultSubjectEntity,
    val attempts: List<ResultSubjectEntity>,
    val effectiveGradePoint: Double,
    val creditPoints: Double,
    val isPassing: Boolean,
    val hasUnresolvedBacklog: Boolean,
    val wasBacklogCleared: Boolean,
    val wasGradeImproved: Boolean
) {
    val historicalAttemptCount: Int get() = attempts.size
    val supersededAttempts: List<ResultSubjectEntity> get() = attempts.filter { it.id != effective.id }
}

/**
 * Independent calculation snapshot for one semester.
 * Maintains full Double precision internally; callers round to 2 decimals only for display.
 */
data class SemesterPerformance(
    val globalSemester: Int,
    val yearNumber: Int,
    val semesterInYear: Int,
    val resultSemesterId: String,
    val entity: ResultSemesterEntity?,
    val rawAttempts: List<ResultSubjectEntity>,
    val resolvedSubjects: List<ResolvedSubjectRecord>,
    val autoSpi: Double?,
    val effectiveSpi: Double?,
    val isManualSpiOverride: Boolean,
    val applicableCredits: Double,
    val applicableCreditPoints: Double,
    val subjectTotalCredits: Double,
    val earnedCredits: Double,
    val unresolvedBacklogs: Int,
    val clearedBacklogs: Int,
    val missingCreditsForOfficialSpi: Boolean,
    val isResultComplete: Boolean,
    val status: SemesterCompletionStatus,
    val pdfUri: String
) {
    val hasAnyData: Boolean get() = rawAttempts.isNotEmpty() || effectiveSpi != null || pdfUri.isNotBlank()
    val contributesToWeightedIndex: Boolean get() = effectiveSpi != null && applicableCredits > 0.0
    val countsTowardCgpaForBeBtech: Boolean get() = globalSemester in 5..8
}

/**
 * Overall CPI across all applicable semesters from Semester 1 through the latest entered semester.
 * Computed directly from total applicable credit points / total applicable credits (never by averaging SPIs).
 */
data class CpiSummary(
    val value: Double?,
    val totalApplicableCredits: Double,
    val totalCreditPoints: Double,
    val equivalentPercentage: Double?,
    val classification: String?,
    val includedSemesters: List<Int>,
    val latestIncludedSemester: Int?,
    val totalUnresolvedBacklogs: Int,
    val totalClearedBacklogs: Int
)

/**
 * Contribution of one CGPA-eligible semester (e.g. Semester 5, 6, 7, or 8 for BE/BTech).
 */
data class CgpaSemesterContribution(
    val globalSemester: Int,
    val spi: Double?,
    val applicableCredits: Double,
    val creditPoints: Double,
    val unresolvedBacklogs: Int,
    val status: SemesterCompletionStatus,
    val includedInCalculation: Boolean
)

/**
 * Degree CGPA summary. For GTU B.E./B.Tech (8 Semesters), this is computed EXCLUSIVELY from
 * Semesters 5, 6, 7, and 8 — Semesters 1, 2, 3, and 4 are strictly excluded.
 */
data class CgpaSummary(
    val value: Double?,
    val status: CgpaStatus,
    val statusDetail: String,
    val provisionalReasons: List<String>,
    val eligibleSemesters: List<Int>,
    val excludedSemesters: List<Int>,
    val contributions: List<CgpaSemesterContribution>,
    val totalApplicableCredits: Double,
    val totalCreditPoints: Double,
    val equivalentPercentage: Double?,
    val classification: String?
)

/**
 * Independent degree eligibility evaluation checking mandatory passing requirements across
 * ALL programme semesters (1..N) separately from CGPA.
 */
data class DegreeEligibilitySummary(
    val isEligible: Boolean,
    val label: String,
    val detail: String,
    val missingSemesters: List<Int>,
    val incompleteSemesters: List<Int>,
    val backlogSemesters: List<Int>
)

data class GtuAcademicReport(
    val profile: AcademicProgrammeProfile,
    val semesters: List<SemesterPerformance>,
    val overallCpi: CpiSummary,
    val degreeCgpa: CgpaSummary,
    val degreeEligibility: DegreeEligibilitySummary,
    val totalCreditsAttemptedAll: Double,
    val totalCreditsEarnedAll: Double,
    val totalUnresolvedBacklogsAll: Int,
    val totalHistoricalAttemptsAll: Int
) {
    fun semester(globalSem: Int): SemesterPerformance =
        semesters.first { it.globalSemester == globalSem }
}

/**
 * Hypothetical / projected semester input for the Academic Projection Calculator.
 */
data class ProjectedSemesterInput(
    val globalSemester: Int,
    val expectedSpi: Double,
    val expectedCredits: Double
)

data class TargetCgpaRequirement(
    val targetCgpa: Double,
    val actualCgpaCredits: Double,
    val actualCgpaCreditPoints: Double,
    val remainingCgpaCredits: Double,
    val requiredAverageSpi: Double?,
    val isAlreadyAchieved: Boolean,
    val isAchievable: Boolean,
    val statusMessage: String
)

data class ProjectedAcademicOutcome(
    val projectedCpi: CpiSummary,
    val projectedCgpa: CgpaSummary,
    val projectedSemesters: List<Int>
)

/**
 * Pure Kotlin GTU Academic Performance Engine.
 *
 * Rules enforced:
 * 1. SPI = Σ(Credit × Grade Point) / Σ(Credits) independently per semester (full internal precision).
 * 2. CPI = Σ(Applicable Credit Points from Sem 1 onward) / Σ(Applicable Credits from Sem 1 onward),
 *    never averaging semester SPIs, with GTU backlog clearance and grade improvement resolution.
 * 3. CGPA (GTU B.E./B.Tech 8-semester profile) = STRICTLY Semesters 5, 6, 7, and 8 only:
 *    Σ(Credit × Grade Point for Sem 5–8) / Σ(Credits for Sem 5–8).
 *    Semesters 1, 2, 3, and 4 NEVER contribute to CGPA.
 *    If any of Semesters 5–8 is missing, incomplete, missing credit weights, or has unresolved backlogs,
 *    CGPA is labeled PROVISIONAL (or NOT_AVAILABLE when no Sem 5–8 results exist).
 * 4. Percentage = (CPI or CGPA - 0.5) × 10 (never SPI).
 * 5. Classification: <5.50 Pass Class; 5.50..<6.50 Second Class; 6.50..<7.10 First Class;
 *    >=7.10 First Class with Distinction. Displayed separately for CPI and CGPA.
 * 6. Historical attempts are always preserved; duplicate subjects within a semester are never double-counted.
 */
object GtuAcademicEngine {

    fun yearOfGlobalSem(globalSem: Int): Int = ((globalSem - 1) / 2) + 1

    fun semInYearOfGlobalSem(globalSem: Int): Int = ((globalSem - 1) % 2) + 1

    fun resultSemesterId(globalSem: Int): String =
        "rs_${yearOfGlobalSem(globalSem)}_${semInYearOfGlobalSem(globalSem)}"

    fun globalSemesterOf(yearNumber: Int, semesterNumber: Int): Int =
        (yearNumber - 1) * 2 + semesterNumber

    fun roundDisplay(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun formatTwoDecimals(value: Double?): String =
        value?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f", it) } ?: "—"

    fun formatPercent(value: Double?): String =
        value?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f%%", it) } ?: "—"

    /** Canonical subject identity within a semester so duplicate entries/re-attempts map to one subject. */
    fun canonicalSubjectKey(subject: ResultSubjectEntity): String {
        val code = subject.subjectCode.trim().uppercase(Locale.US)
        if (code.isNotBlank()) return "code:$code"
        val normalizedName = subject.name.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
        return "name:$normalizedName"
    }

    fun isAttemptPassing(subject: ResultSubjectEntity): Boolean {
        val gp = resolvedGradePoint(subject)
        return subject.passed && gp > 0.0 && !subject.grade.trim().equals("FF", ignoreCase = true)
    }

    fun resolvedGradePoint(subject: ResultSubjectEntity): Double {
        val fromLetter = MarksCalculator.gradePointFor(subject.grade)
        if (fromLetter != null) return fromLetter
        return subject.gradePoint.takeIf { it.isFinite() }?.coerceIn(0.0, 10.0) ?: 0.0
    }

    /**
     * Resolves all attempts for a semester into unique subjects while preserving every
     * historical attempt row.
     *
     * GTU backlog & improvement handling:
     * - If a subject has one or more passing attempts, the highest passing grade point wins
     *   (ties broken by latest attemptNumber, then recordedAt, then id). This cleanly handles:
     *   - Remedial clearance of a prior FF backlog (passing attempt supersedes FF while keeping FF in history).
     *   - Grade improvement (higher passing grade supersedes earlier pass; worse re-attempt does not downgrade).
     *   - Duplicate subject entries (counted once, never double-counted).
     * - If no attempt has passed yet, the single latest failed attempt is counted once with 0 grade points
     *   and marked as an unresolved backlog (credits included in denominator once, never duplicated).
     */
    fun resolveSemesterSubjects(rawAttempts: List<ResultSubjectEntity>): List<ResolvedSubjectRecord> {
        val validUniqueById = rawAttempts.distinctBy { it.id }
        val grouped = validUniqueById.groupBy { canonicalSubjectKey(it) }

        return grouped.entries.mapNotNull { (key, groupRows) ->
            val ordered = groupRows.sortedWith(
                compareBy<ResultSubjectEntity> { it.attemptNumber }
                    .thenBy { it.recordedAt }
                    .thenBy { it.id }
            )
            val validRows = ordered.filter { it.credits.isFinite() && it.credits > 0.0 }
            if (validRows.isEmpty()) return@mapNotNull null

            val passingRows = validRows.filter { isAttemptPassing(it) }
            val failedRows = validRows.filter { !isAttemptPassing(it) }

            val effective = if (passingRows.isNotEmpty()) {
                passingRows.maxWith(
                    compareBy<ResultSubjectEntity> { resolvedGradePoint(it) }
                        .thenBy { it.attemptNumber }
                        .thenBy { it.recordedAt }
                        .thenBy { it.id }
                )
            } else {
                validRows.last()
            }

            val effGp = resolvedGradePoint(effective)
            val effPassing = isAttemptPassing(effective)
            val hadEarlierFailure = failedRows.any { it.id != effective.id }
            val hadLowerPassingBefore = effPassing && passingRows.any {
                it.id != effective.id && resolvedGradePoint(it) < effGp
            }

            ResolvedSubjectRecord(
                canonicalKey = key,
                effective = effective,
                attempts = ordered,
                effectiveGradePoint = effGp,
                creditPoints = effective.credits * effGp,
                isPassing = effPassing,
                hasUnresolvedBacklog = !effPassing,
                wasBacklogCleared = effPassing && hadEarlierFailure,
                wasGradeImproved = hadLowerPassingBefore
            )
        }.sortedWith(
            compareBy<ResolvedSubjectRecord> { it.effective.name.lowercase(Locale.US) }
                .thenBy { it.canonicalKey }
        )
    }

    /**
     * Computes the full GTU academic performance report across all semesters of [profile].
     * SPI, CPI, and Degree CGPA are calculated strictly independently and never mixed.
     */
    fun evaluate(
        semesters: List<ResultSemesterEntity>,
        subjects: List<ResultSubjectEntity>,
        profile: AcademicProgrammeProfile = AcademicProgrammeProfile.GTU_BE_BTECH_8_SEM
    ): GtuAcademicReport {
        val semById = semesters.distinctBy { it.id }.associateBy { it.id }
        val subjectsBySemId = subjects.distinctBy { it.id }.groupBy { it.resultSemesterId }

        val computedSemesters = (1..profile.totalSemesters).map { gSem ->
            val y = yearOfGlobalSem(gSem)
            val s = semInYearOfGlobalSem(gSem)
            val id = resultSemesterId(gSem)
            val entity = semById[id]
            val rawSubs = subjectsBySemId[id].orEmpty()
            val resolved = resolveSemesterSubjects(rawSubs)

            val subjectCredits = resolved.sumOf { it.effective.credits }
            val subjectCreditPoints = resolved.sumOf { it.creditPoints }
            val earnedCredits = resolved.filter { it.isPassing }.sumOf { it.effective.credits }
            val unresolvedBacklogs = resolved.count { it.hasUnresolvedBacklog }
            val clearedBacklogs = resolved.count { it.wasBacklogCleared }

            val autoSpi = if (subjectCredits > 0.0) {
                (subjectCreditPoints / subjectCredits).coerceIn(0.0, 10.0)
            } else null

            val manualSpi = entity?.spi?.takeIf { it.isFinite() && it in 0.0..10.0 }
            val manualCredits = entity?.officialCredits?.takeIf { it.isFinite() && it > 0.0 }
            val effectiveSpi = manualSpi ?: autoSpi
            val isManual = manualSpi != null

            val applicableCredits: Double
            val applicableCreditPoints: Double
            val missingCreditsForOfficialSpi: Boolean

            if (!isManual) {
                applicableCredits = subjectCredits
                applicableCreditPoints = subjectCreditPoints
                missingCreditsForOfficialSpi = false
            } else {
                val resolvedCredits = manualCredits ?: subjectCredits
                if (resolvedCredits > 0.0) {
                    applicableCredits = resolvedCredits
                    applicableCreditPoints = manualSpi!! * resolvedCredits
                    missingCreditsForOfficialSpi = false
                } else {
                    applicableCredits = 0.0
                    applicableCreditPoints = 0.0
                    missingCreditsForOfficialSpi = true
                }
            }

            val markedComplete = entity?.isResultComplete ?: true
            val status = when {
                resolved.isEmpty() && effectiveSpi == null -> SemesterCompletionStatus.NOT_ENTERED
                !markedComplete || missingCreditsForOfficialSpi -> SemesterCompletionStatus.INCOMPLETE
                unresolvedBacklogs > 0 -> SemesterCompletionStatus.BACKLOG_PENDING
                else -> SemesterCompletionStatus.COMPLETE
            }

            SemesterPerformance(
                globalSemester = gSem,
                yearNumber = y,
                semesterInYear = s,
                resultSemesterId = id,
                entity = entity,
                rawAttempts = rawSubs,
                resolvedSubjects = resolved,
                autoSpi = autoSpi,
                effectiveSpi = effectiveSpi,
                isManualSpiOverride = isManual,
                applicableCredits = applicableCredits,
                applicableCreditPoints = applicableCreditPoints,
                subjectTotalCredits = subjectCredits,
                earnedCredits = earnedCredits,
                unresolvedBacklogs = unresolvedBacklogs,
                clearedBacklogs = clearedBacklogs,
                missingCreditsForOfficialSpi = missingCreditsForOfficialSpi,
                isResultComplete = markedComplete,
                status = status,
                pdfUri = entity?.pdfUri.orEmpty()
            )
        }

        val overallCpi = computeCpi(computedSemesters, maxGlobalSemester = profile.totalSemesters)
        val degreeCgpa = computeCgpa(computedSemesters, profile)
        val eligibility = computeDegreeEligibility(computedSemesters, degreeCgpa, profile)

        return GtuAcademicReport(
            profile = profile,
            semesters = computedSemesters,
            overallCpi = overallCpi,
            degreeCgpa = degreeCgpa,
            degreeEligibility = eligibility,
            totalCreditsAttemptedAll = computedSemesters.sumOf { it.applicableCredits },
            totalCreditsEarnedAll = computedSemesters.sumOf { it.earnedCredits },
            totalUnresolvedBacklogsAll = computedSemesters.sumOf { it.unresolvedBacklogs },
            totalHistoricalAttemptsAll = computedSemesters.sumOf { it.rawAttempts.size }
        )
    }

    /**
     * Computes CPI across Semesters 1..[maxGlobalSemester] using total applicable credit points
     * divided by total applicable credits (never averaging SPIs).
     */
    fun computeCpi(
        semesters: List<SemesterPerformance>,
        maxGlobalSemester: Int
    ): CpiSummary {
        val scoped = semesters.filter { it.globalSemester in 1..maxGlobalSemester }
        val contributing = scoped.filter { it.contributesToWeightedIndex }
        val totalCredits = contributing.sumOf { it.applicableCredits }
        val totalPoints = contributing.sumOf { it.applicableCreditPoints }
        val cpiVal = if (totalCredits > 0.0 && totalPoints.isFinite()) {
            (totalPoints / totalCredits).coerceIn(0.0, 10.0)
        } else null

        return CpiSummary(
            value = cpiVal,
            totalApplicableCredits = totalCredits,
            totalCreditPoints = totalPoints,
            equivalentPercentage = MarksCalculator.gtuPercentageOrNull(cpiVal),
            classification = MarksCalculator.gtuClassClassification(cpiVal),
            includedSemesters = contributing.map { it.globalSemester },
            latestIncludedSemester = contributing.maxOfOrNull { it.globalSemester },
            totalUnresolvedBacklogs = scoped.sumOf { it.unresolvedBacklogs },
            totalClearedBacklogs = scoped.sumOf { it.clearedBacklogs }
        )
    }

    /**
     * Computes Degree CGPA strictly from [profile.cgpaSemesters] ONLY.
     *
     * For [AcademicProgrammeProfile.GTU_BE_BTECH_8_SEM], ONLY Semesters 5, 6, 7, and 8
     * are filtered and summed — Semesters 1, 2, 3, and 4 are NEVER included or used as fallback.
     */
    fun computeCgpa(
        semesters: List<SemesterPerformance>,
        profile: AcademicProgrammeProfile = AcademicProgrammeProfile.GTU_BE_BTECH_8_SEM
    ): CgpaSummary {
        val semByNum = semesters.associateBy { it.globalSemester }
        val eligible = profile.cgpaSemesters
        val excluded = (1..profile.totalSemesters).filter { it !in eligible }

        val contributions = eligible.map { gSem ->
            val snap = semByNum[gSem]
            if (snap == null) {
                CgpaSemesterContribution(
                    globalSemester = gSem,
                    spi = null,
                    applicableCredits = 0.0,
                    creditPoints = 0.0,
                    unresolvedBacklogs = 0,
                    status = SemesterCompletionStatus.NOT_ENTERED,
                    includedInCalculation = false
                )
            } else {
                CgpaSemesterContribution(
                    globalSemester = gSem,
                    spi = snap.effectiveSpi,
                    applicableCredits = snap.applicableCredits,
                    creditPoints = snap.applicableCreditPoints,
                    unresolvedBacklogs = snap.unresolvedBacklogs,
                    status = snap.status,
                    includedInCalculation = snap.contributesToWeightedIndex
                )
            }
        }

        val activeContributions = contributions.filter { it.includedInCalculation }
        val totalCredits = activeContributions.sumOf { it.applicableCredits }
        val totalPoints = activeContributions.sumOf { it.creditPoints }
        val cgpaVal = if (totalCredits > 0.0 && totalPoints.isFinite()) {
            (totalPoints / totalCredits).coerceIn(0.0, 10.0)
        } else null

        val missing = contributions.filter { it.status == SemesterCompletionStatus.NOT_ENTERED }.map { it.globalSemester }
        val incomplete = contributions.filter { it.status == SemesterCompletionStatus.INCOMPLETE }.map { it.globalSemester }
        val withBacklogs = contributions.filter { it.unresolvedBacklogs > 0 }.map { it.globalSemester }

        val reasons = buildList {
            if (missing.isNotEmpty()) add("Missing Sem ${missing.joinToString(", ")}")
            if (incomplete.isNotEmpty()) add("Incomplete Sem ${incomplete.joinToString(", ")}")
            if (withBacklogs.isNotEmpty()) add("Unresolved backlog in Sem ${withBacklogs.joinToString(", ")}")
        }

        val status = when {
            cgpaVal == null -> CgpaStatus.NOT_AVAILABLE
            reasons.isNotEmpty() -> CgpaStatus.PROVISIONAL
            else -> CgpaStatus.FINAL
        }

        val statusDetail = when (status) {
            CgpaStatus.NOT_AVAILABLE -> "Awaiting results from Semesters ${eligible.first()}–${eligible.last()} (Sem 1–4 excluded)"
            CgpaStatus.PROVISIONAL -> "PROVISIONAL · ${reasons.joinToString(" · ")}"
            CgpaStatus.FINAL -> "FINAL · All Semesters ${eligible.first()}–${eligible.last()} complete"
        }

        return CgpaSummary(
            value = cgpaVal,
            status = status,
            statusDetail = statusDetail,
            provisionalReasons = reasons,
            eligibleSemesters = eligible,
            excludedSemesters = excluded,
            contributions = contributions,
            totalApplicableCredits = totalCredits,
            totalCreditPoints = totalPoints,
            equivalentPercentage = MarksCalculator.gtuPercentageOrNull(cgpaVal),
            classification = MarksCalculator.gtuClassClassification(cgpaVal)
        )
    }

    /**
     * Independently verifies mandatory passing requirements across ALL semesters (1..N)
     * so degree eligibility is never declared solely from CGPA.
     */
    fun computeDegreeEligibility(
        semesters: List<SemesterPerformance>,
        cgpa: CgpaSummary,
        profile: AcademicProgrammeProfile
    ): DegreeEligibilitySummary {
        val missing = semesters.filter { it.status == SemesterCompletionStatus.NOT_ENTERED }.map { it.globalSemester }
        val incomplete = semesters.filter { it.status == SemesterCompletionStatus.INCOMPLETE }.map { it.globalSemester }
        val backlogSems = semesters.filter { it.unresolvedBacklogs > 0 }.map { it.globalSemester }

        val isEligible = missing.isEmpty() &&
            incomplete.isEmpty() &&
            backlogSems.isEmpty() &&
            cgpa.status == CgpaStatus.FINAL &&
            cgpa.value != null

        val label = when {
            isEligible -> "Passing Requirements Met"
            backlogSems.isNotEmpty() -> "Not Eligible Yet · Backlogs Pending"
            else -> "In Progress · Passing Requirements Pending"
        }

        val detail = if (isEligible) {
            "All Semesters 1–${profile.totalSemesters} are complete with zero unresolved backlogs. Verify institutional attendance, project & GTU regulatory norms."
        } else {
            val parts = buildList {
                if (backlogSems.isNotEmpty()) add("Unresolved backlogs in Sem ${backlogSems.joinToString(", ")}")
                if (incomplete.isNotEmpty()) add("Incomplete results in Sem ${incomplete.joinToString(", ")}")
                if (missing.isNotEmpty()) add("Awaiting Sem ${missing.joinToString(", ")}")
            }
            "Checked independently of CGPA: ${parts.joinToString(" · ")}."
        }

        return DegreeEligibilitySummary(
            isEligible = isEligible,
            label = label,
            detail = detail,
            missingSemesters = missing,
            incompleteSemesters = incomplete,
            backlogSemesters = backlogSems
        )
    }

    /**
     * Academic Projection Calculator — enforces the exact same Semester 5–8 CGPA rule!
     * Projected entries override or fill unentered semesters; projected Sem 1–4 inputs update
     * Projected CPI only and NEVER alter Projected Degree CGPA for the BE/BTech 8-semester profile.
     */
    fun projectPerformance(
        report: GtuAcademicReport,
        projectedInputs: List<ProjectedSemesterInput>
    ): ProjectedAcademicOutcome {
        val validProjected = projectedInputs
            .filter {
                it.globalSemester in 1..report.profile.totalSemesters &&
                    it.expectedSpi.isFinite() && it.expectedSpi in 0.0..10.0 &&
                    it.expectedCredits.isFinite() && it.expectedCredits > 0.0
            }
            .associateBy { it.globalSemester }

        val merged = report.semesters.map { sem ->
            val proj = validProjected[sem.globalSemester]
            if (proj == null) {
                sem
            } else {
                sem.copy(
                    effectiveSpi = proj.expectedSpi,
                    applicableCredits = proj.expectedCredits,
                    applicableCreditPoints = proj.expectedSpi * proj.expectedCredits,
                    unresolvedBacklogs = 0,
                    missingCreditsForOfficialSpi = false,
                    isResultComplete = true,
                    status = SemesterCompletionStatus.COMPLETE
                )
            }
        }

        return ProjectedAcademicOutcome(
            projectedCpi = computeCpi(merged, maxGlobalSemester = report.profile.totalSemesters),
            projectedCgpa = computeCgpa(merged, report.profile),
            projectedSemesters = validProjected.keys.sorted()
        )
    }

    /**
     * Computes the credit-weighted average SPI required across remaining CGPA-eligible semesters
     * (Semesters 5–8 for BE/BTech) to reach [targetCgpa]. Semesters 1–4 are strictly excluded.
     */
    fun requiredSpiForTargetCgpa(
        report: GtuAcademicReport,
        targetCgpa: Double,
        plannedRemainingCreditsBySem: Map<Int, Double>
    ): TargetCgpaRequirement {
        val safeTarget = targetCgpa.coerceIn(0.0, 10.0)
        val actualCredits = report.degreeCgpa.totalApplicableCredits
        val actualPoints = report.degreeCgpa.totalCreditPoints

        val remainingEligibleCredits = report.degreeCgpa.contributions
            .filter { !it.includedInCalculation }
            .sumOf { contrib ->
                plannedRemainingCreditsBySem[contrib.globalSemester]
                    ?.takeIf { it.isFinite() && it > 0.0 }
                    ?: 0.0
            }

        if (remainingEligibleCredits <= 0.0) {
            val currentCgpa = report.degreeCgpa.value ?: 0.0
            val met = report.degreeCgpa.value != null && currentCgpa >= safeTarget
            return TargetCgpaRequirement(
                targetCgpa = safeTarget,
                actualCgpaCredits = actualCredits,
                actualCgpaCreditPoints = actualPoints,
                remainingCgpaCredits = 0.0,
                requiredAverageSpi = null,
                isAlreadyAchieved = met,
                isAchievable = met,
                statusMessage = if (report.degreeCgpa.value == null) {
                    "Enter planned credits for remaining Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()} to calculate required SPI."
                } else if (met) {
                    "Target CGPA ${formatTwoDecimals(safeTarget)} is already met by completed Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()} results."
                } else {
                    "No remaining Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()} credits left to raise CGPA from ${formatTwoDecimals(currentCgpa)} to ${formatTwoDecimals(safeTarget)}."
                }
            )
        }

        val totalFinalCredits = actualCredits + remainingEligibleCredits
        val neededTotalPoints = safeTarget * totalFinalCredits
        val neededRemainingPoints = neededTotalPoints - actualPoints
        val reqSpi = neededRemainingPoints / remainingEligibleCredits

        val alreadyAchieved = reqSpi <= 0.0
        val achievable = reqSpi <= 10.0
        val clampedReq = reqSpi.coerceAtLeast(0.0)

        val message = when {
            alreadyAchieved -> "Target CGPA ${formatTwoDecimals(safeTarget)} is already secured across remaining Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()} credits."
            !achievable -> "Requires ${formatTwoDecimals(reqSpi)} SPI across remaining Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()} credits (exceeds 10.00 maximum)."
            else -> "Need weighted average SPI ${formatTwoDecimals(clampedReq)} across remaining ${formatCredits(remainingEligibleCredits)} credits in Sem ${report.profile.cgpaSemesters.first()}–${report.profile.cgpaSemesters.last()}."
        }

        return TargetCgpaRequirement(
            targetCgpa = safeTarget,
            actualCgpaCredits = actualCredits,
            actualCgpaCreditPoints = actualPoints,
            remainingCgpaCredits = remainingEligibleCredits,
            requiredAverageSpi = clampedReq,
            isAlreadyAchieved = alreadyAchieved,
            isAchievable = achievable,
            statusMessage = message
        )
    }

    private fun formatCredits(credits: Double): String =
        if (credits % 1.0 == 0.0) credits.toInt().toString() else String.format(Locale.US, "%.1f", credits)
}
