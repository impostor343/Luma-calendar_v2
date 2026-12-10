package io.github.impostor343.luma.data.db

import kotlinx.serialization.Serializable
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** One university semester in the Results section. yearNumber 1..4, semesterNumber 1..2 inside that year. */
@Serializable
@Entity(
    tableName = "result_semesters",
    indices = [Index(value = ["yearNumber", "semesterNumber"], unique = true)]
)
data class ResultSemesterEntity(
    @PrimaryKey val id: String,
    val yearNumber: Int,
    val semesterNumber: Int,
    val spi: Double? = null,
    val pdfUri: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val officialCredits: Double? = null,
    val isResultComplete: Boolean = true
)

@Serializable
@Entity(tableName = "result_subjects", indices = [Index("resultSemesterId")])
data class ResultSubjectEntity(
    @PrimaryKey val id: String,
    val resultSemesterId: String,
    val name: String,
    val credits: Double,
    val grade: String,
    val gradePoint: Double,
    val passed: Boolean = true,
    val subjectCode: String = "",
    val attemptNumber: Int = 1,
    val attemptType: String = "REGULAR",
    val recordedAt: Long = 0L
)

/** Mid-sem marks and bonus inputs for a subject of the current semester. */
@Serializable
@Entity(tableName = "internal_marks", indices = [Index(value = ["subjectId"], unique = true)])
data class InternalMarksEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val mid1: Double? = null,
    val mid2: Double? = null,
    val manualAttendancePercent: Double? = null,
    val firstFourDaysAttended: Boolean = false
)

@Dao
interface ResultsDao {
    @Query("SELECT * FROM result_semesters ORDER BY yearNumber, semesterNumber")
    fun observeSemesters(): Flow<List<ResultSemesterEntity>>

    @Query("SELECT * FROM result_semesters")
    suspend fun getSemestersSnapshot(): List<ResultSemesterEntity>

    @Query("SELECT * FROM result_subjects")
    fun observeSubjects(): Flow<List<ResultSubjectEntity>>

    @Query("SELECT * FROM result_subjects")
    suspend fun getSubjectsSnapshot(): List<ResultSubjectEntity>

    @Query("SELECT * FROM internal_marks")
    fun observeInternal(): Flow<List<InternalMarksEntity>>

    @Query("SELECT * FROM internal_marks")
    suspend fun getInternalSnapshot(): List<InternalMarksEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSemester(entity: ResultSemesterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSemesters(entities: List<ResultSemesterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(entities: List<ResultSubjectEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInternals(entities: List<InternalMarksEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(entity: ResultSubjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInternal(entity: InternalMarksEntity)

    @Query("DELETE FROM result_subjects WHERE id = :id")
    suspend fun deleteSubject(id: String)

    @Query("DELETE FROM internal_marks WHERE subjectId = :subjectId")
    suspend fun deleteInternalForSubject(subjectId: String)
}
