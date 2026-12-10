package io.github.impostor343.luma.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * A syllabus chapter belonging to a College subject, with direct PDF notes attachment
 * and revision tracking for Exam Countdown & Revision Mode.
 */
@Serializable
@Entity(
    tableName = "subject_chapters",
    indices = [Index("subjectId")]
)
data class SubjectChapterEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val chapterNumber: Int = 1,
    val title: String,
    val notes: String = "",
    val pdfUri: String = "",
    val pdfTitle: String = "",
    val isCompleted: Boolean = false,
    val isRevised: Boolean = false,
    val revisionCount: Int = 0,
    val lastRevisedAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Extra study materials (PDFs, notes, slides, links) attached to a subject or specific chapter.
 */
@Serializable
@Entity(
    tableName = "chapter_materials",
    indices = [Index("subjectId"), Index("chapterId")]
)
data class ChapterMaterialEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val chapterId: String? = null,
    val title: String,
    val materialType: String = "PDF", // PDF, NOTES, SLIDES, LINK
    val uri: String = "",
    val contentText: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Subject-wise / chapter-wise Question Bank & Viva Questions.
 */
@Serializable
@Entity(
    tableName = "subject_questions",
    indices = [Index("subjectId"), Index("chapterId")]
)
data class SubjectQuestionEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val chapterId: String? = null,
    val question: String,
    val answer: String = "",
    val priority: String = "Medium", // High, Medium, Low
    val marks: String = "", // Optional e.g. "7 Marks", "3-4M"
    val difficulty: String = "Medium", // Easy, Medium, Hard
    val isImportant: Boolean = false,
    val isRevised: Boolean = false,
    val tagsCsv: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Logged focus / revision sessions tied to exams or subjects.
 */
@Serializable
@Entity(
    tableName = "revision_sessions",
    indices = [Index("subjectId"), Index("examEventId"), Index("dateIso")]
)
data class RevisionSessionEntity(
    @PrimaryKey val id: String,
    val subjectId: String? = null,
    val examEventId: String? = null,
    val chapterId: String? = null,
    val durationMinutes: Int,
    val dateIso: String,
    val completedAt: Long = System.currentTimeMillis()
)

/**
 * Personal curated ranked Top Lists for Movies, Series, Books, or All Reviews.
 */
@Serializable
@Entity(tableName = "personal_top_lists")
data class PersonalTopListEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val categoryScope: String = "ALL", // ALL, MOVIES, SERIES, BOOKS
    val moodTag: String = "",
    val accentHex: String = "#4F46E5",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * One ranked entry inside a Personal Top List.
 */
@Serializable
@Entity(
    tableName = "personal_top_list_items",
    indices = [Index("listId")]
)
data class PersonalTopListItemEntity(
    @PrimaryKey val id: String,
    val listId: String,
    val rankOrder: Int,
    val itemType: String = "REVIEW", // REVIEW, SERIES, CUSTOM
    val refId: String? = null,
    val title: String,
    val note: String = "",
    val rating: Float = 0f,
    val coverUri: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

@Dao
interface StudyVaultDao {
    // Chapters
    @Query("SELECT * FROM subject_chapters ORDER BY chapterNumber ASC, title ASC")
    fun observeAllChapters(): Flow<List<SubjectChapterEntity>>

    @Query("SELECT * FROM subject_chapters WHERE subjectId = :subjectId ORDER BY chapterNumber ASC, title ASC")
    fun observeChaptersForSubject(subjectId: String): Flow<List<SubjectChapterEntity>>

    @Query("SELECT * FROM subject_chapters ORDER BY chapterNumber ASC, title ASC")
    suspend fun getAllChaptersSnapshot(): List<SubjectChapterEntity>

    @Query("SELECT * FROM subject_chapters WHERE subjectId = :subjectId ORDER BY chapterNumber ASC, title ASC")
    suspend fun getChaptersForSubjectSnapshot(subjectId: String): List<SubjectChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: SubjectChapterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<SubjectChapterEntity>)

    @Query("DELETE FROM subject_chapters WHERE id = :id")
    suspend fun deleteChapter(id: String)

    @Query("DELETE FROM subject_chapters WHERE subjectId = :subjectId")
    suspend fun deleteChaptersForSubject(subjectId: String)

    // Materials
    @Query("SELECT * FROM chapter_materials ORDER BY createdAt DESC")
    fun observeAllMaterials(): Flow<List<ChapterMaterialEntity>>

    @Query("SELECT * FROM chapter_materials ORDER BY createdAt DESC")
    suspend fun getAllMaterialsSnapshot(): List<ChapterMaterialEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMaterial(material: ChapterMaterialEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMaterials(materials: List<ChapterMaterialEntity>)

    @Query("DELETE FROM chapter_materials WHERE id = :id")
    suspend fun deleteMaterial(id: String)

    @Query("DELETE FROM chapter_materials WHERE subjectId = :subjectId")
    suspend fun deleteMaterialsForSubject(subjectId: String)

    @Query("DELETE FROM chapter_materials WHERE chapterId = :chapterId")
    suspend fun deleteMaterialsForChapter(chapterId: String)

    // Question Bank
    @Query(
        """
        SELECT * FROM subject_questions
        ORDER BY
            CASE priority WHEN 'High' THEN 0 WHEN 'Medium' THEN 1 ELSE 2 END ASC,
            isImportant DESC,
            isRevised ASC,
            createdAt DESC
        """
    )
    fun observeAllQuestions(): Flow<List<SubjectQuestionEntity>>

    @Query("SELECT * FROM subject_questions ORDER BY createdAt DESC")
    suspend fun getAllQuestionsSnapshot(): List<SubjectQuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuestion(question: SubjectQuestionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuestions(questions: List<SubjectQuestionEntity>)

    @Query("DELETE FROM subject_questions WHERE id = :id")
    suspend fun deleteQuestion(id: String)

    @Query("DELETE FROM subject_questions WHERE subjectId = :subjectId")
    suspend fun deleteQuestionsForSubject(subjectId: String)

    @Query("UPDATE subject_questions SET chapterId = NULL WHERE chapterId = :chapterId")
    suspend fun clearChapterFromQuestions(chapterId: String)

    // Revision Sessions
    @Query("SELECT * FROM revision_sessions ORDER BY completedAt DESC")
    fun observeAllRevisionSessions(): Flow<List<RevisionSessionEntity>>

    @Query("SELECT * FROM revision_sessions ORDER BY completedAt DESC")
    suspend fun getAllRevisionSessionsSnapshot(): List<RevisionSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRevisionSession(session: RevisionSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRevisionSessions(sessions: List<RevisionSessionEntity>)

    @Query("DELETE FROM revision_sessions WHERE id = :id")
    suspend fun deleteRevisionSession(id: String)
}

@Dao
interface PersonalTopListDao {
    @Query("SELECT * FROM personal_top_lists ORDER BY updatedAt DESC")
    fun observeAllLists(): Flow<List<PersonalTopListEntity>>

    @Query("SELECT * FROM personal_top_lists ORDER BY updatedAt DESC")
    suspend fun getAllListsSnapshot(): List<PersonalTopListEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertList(list: PersonalTopListEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLists(lists: List<PersonalTopListEntity>)

    @Query("DELETE FROM personal_top_lists WHERE id = :id")
    suspend fun deleteList(id: String)

    @Query("SELECT * FROM personal_top_list_items ORDER BY rankOrder ASC, addedAt ASC")
    fun observeAllItems(): Flow<List<PersonalTopListItemEntity>>

    @Query("SELECT * FROM personal_top_list_items ORDER BY rankOrder ASC, addedAt ASC")
    suspend fun getAllItemsSnapshot(): List<PersonalTopListItemEntity>

    @Query("SELECT * FROM personal_top_list_items WHERE listId = :listId ORDER BY rankOrder ASC, addedAt ASC")
    suspend fun getItemsForListSnapshot(listId: String): List<PersonalTopListItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: PersonalTopListItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<PersonalTopListItemEntity>)

    @Query("DELETE FROM personal_top_list_items WHERE id = :id")
    suspend fun deleteItem(id: String)

    @Query("DELETE FROM personal_top_list_items WHERE listId = :listId")
    suspend fun deleteItemsForList(listId: String)
}

/**
 * Custom Exam Planner checklist (e.g., "Mid-Sem 1 — OS", "Final Viva") with optional date/time limit.
 */
@Serializable
@Entity(
    tableName = "exam_plans",
    indices = [Index("subjectId")]
)
data class ExamPlanEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subjectId: String? = null,
    val examDateIso: String? = null,
    val timeLimitLabel: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * One checkable Chapter or Practice/Revision Topic inside an ExamPlan.
 * Links to a subject/chapter so tapping it opens Notes, PDFs, and Question Bank directly.
 */
@Serializable
@Entity(
    tableName = "exam_plan_items",
    indices = [Index("planId"), Index("subjectId"), Index("chapterId")]
)
data class ExamPlanItemEntity(
    @PrimaryKey val id: String,
    val planId: String,
    val itemType: String = "CHAPTER", // CHAPTER, TOPIC
    val subjectId: String? = null,
    val chapterId: String? = null,
    val title: String,
    val isChecked: Boolean = false,
    val tagsCsv: String = "", // Practice, Revision, Important, Numericals, Viva, Theory, Weak Area
    val notes: String = "",
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface ExamPlanDao {
    @Query("SELECT * FROM exam_plans ORDER BY updatedAt DESC")
    fun observeAllPlans(): Flow<List<ExamPlanEntity>>

    @Query("SELECT * FROM exam_plans ORDER BY updatedAt DESC")
    suspend fun getAllPlansSnapshot(): List<ExamPlanEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(plan: ExamPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlans(plans: List<ExamPlanEntity>)

    @Query("DELETE FROM exam_plans WHERE id = :id")
    suspend fun deletePlan(id: String)

    @Query("SELECT * FROM exam_plan_items ORDER BY sortOrder ASC, updatedAt ASC")
    fun observeAllItems(): Flow<List<ExamPlanItemEntity>>

    @Query("SELECT * FROM exam_plan_items ORDER BY sortOrder ASC, updatedAt ASC")
    suspend fun getAllItemsSnapshot(): List<ExamPlanItemEntity>

    @Query("SELECT * FROM exam_plan_items WHERE planId = :planId ORDER BY sortOrder ASC, updatedAt ASC")
    suspend fun getItemsForPlanSnapshot(planId: String): List<ExamPlanItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: ExamPlanItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<ExamPlanItemEntity>)

    @Query("DELETE FROM exam_plan_items WHERE id = :id")
    suspend fun deleteItem(id: String)

    @Query("DELETE FROM exam_plan_items WHERE planId = :planId")
    suspend fun deleteItemsForPlan(planId: String)

    @Query("UPDATE exam_plan_items SET isChecked = :checked, updatedAt = :now WHERE planId = :planId")
    suspend fun setAllCheckedForPlan(planId: String, checked: Boolean, now: Long)
}

