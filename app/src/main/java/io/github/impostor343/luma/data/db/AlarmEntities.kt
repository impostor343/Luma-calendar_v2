package io.github.impostor343.luma.data.db

import kotlinx.serialization.Serializable
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * A clock alarm.
 * repeatDays: comma-separated ISO weekdays (1 = Monday ... 7 = Sunday), e.g. "1,2,3,4,5".
 * Empty means the alarm rings once at the next set time and then switches itself off.
 */
@Serializable
@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey val id: String,
    val hour: Int,
    val minute: Int,
    val label: String,
    val enabled: Boolean,
    val soundMode: String, // TONE, READ_ALOUD, VIBRATE_ONLY
    val soundUri: String?, // used only when soundMode is TONE; null means default alarm tone
    val repeatDays: String = "",
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    val gradualVolume: Boolean = false,
    val skipUntilMillis: Long = 0L
)

/** Helpers for weekday repeats. Weekdays use java.time numbering: 1 = Monday ... 7 = Sunday. */
object AlarmDays {
    val ALL: Set<Int> = (1..7).toSet()
    val WEEKDAYS: Set<Int> = setOf(1, 2, 3, 4, 5)
    val WEEKENDS: Set<Int> = setOf(6, 7)

    fun parse(csv: String): Set<Int> =
        csv.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()

    fun toCsv(days: Set<Int>): String =
        days.filter { it in 1..7 }.sorted().joinToString(",")

    /** Text shown on the alarm card: "Once", "Every day", "Weekdays", "Weekends" or "Mon, Wed, Fri". */
    fun summary(csv: String): String {
        val days = parse(csv)
        return when {
            days.isEmpty() -> "Once"
            days == ALL -> "Every day"
            days == WEEKDAYS -> "Weekdays"
            days == WEEKENDS -> "Weekends"
            else -> days.sorted().joinToString(", ") {
                DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.US)
            }
        }
    }
}

/** One row per alarm ring that ended: STOPPED, SNOOZED, or IGNORED (ran for 5 minutes). */
@Serializable
@Entity(tableName = "alarm_outcomes")
data class AlarmOutcomeEntity(
    @PrimaryKey val id: String,
    val alarmId: String,
    val dateIso: String,
    val outcome: String,
    val createdAt: Long
)

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY hour, minute")
    fun observeAlarms(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms")
    suspend fun getAllSnapshot(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun getById(id: String): AlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(alarm: AlarmEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(alarms: List<AlarmEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOutcomes(outcomes: List<AlarmOutcomeEntity>)

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM alarm_outcomes")
    fun observeOutcomes(): Flow<List<AlarmOutcomeEntity>>

    @Query("SELECT * FROM alarm_outcomes")
    suspend fun getOutcomesSnapshot(): List<AlarmOutcomeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOutcome(outcome: AlarmOutcomeEntity)
}
