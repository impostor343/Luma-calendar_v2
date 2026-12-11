package io.github.impostor343.luma.scoring

import io.github.impostor343.luma.data.model.EventCategory
import io.github.impostor343.luma.data.model.FreestyleActivityType

/**
 * Every points value in the app, in one place.
 *
 * All values are points PER HOUR. An activity earns (or loses) points for every minute it
 * covers while the user is awake, so 30 minutes at 30 points per hour earn 15 points.
 *
 * The numbers below are the defaults. The user can change any of them inside the app
 * (Settings > Customize > Points). Changes are kept in PointOverrides.
 */
object PointRules {
    const val KEY_BLANK = "BLANK"
    const val KEY_SKIPPED = "SKIPPED"
    const val KEY_BYTEWISE = "BYTEWISE"
    const val KEY_BYTEWISE_MISSED = "BYTEWISE_MISSED"
    const val KEY_OVERSLEEP = "OVERSLEEP"
    const val KEY_SNOOZE = "SNOOZE_PENALTY"

    const val DEFAULT_BLANK = -5.0
    const val DEFAULT_SKIPPED = -5.0
    const val DEFAULT_BYTEWISE = 30.0
    const val DEFAULT_BYTEWISE_MISSED = -5.0
    const val DEFAULT_OVERSLEEP = -2.0
    const val DEFAULT_SNOOZE = -2.0

    /** Each full waking hour with no record at all. */
    val BLANK_POINTS_PER_HOUR: Double get() = PointOverrides.get(KEY_BLANK, DEFAULT_BLANK)

    /** A planned schedule item or task not completed after its end time. */
    val SKIPPED_POINTS_PER_HOUR: Double get() = PointOverrides.get(KEY_SKIPPED, DEFAULT_SKIPPED)

    /** A Bytewise session (Study). */
    val BYTEWISE_POINTS_PER_HOUR: Double get() = PointOverrides.get(KEY_BYTEWISE, DEFAULT_BYTEWISE)

    /** Flat penalty applied when a planned Bytewise session is missed / not completed. */
    val BYTEWISE_MISSED_POINTS: Double get() = PointOverrides.get(KEY_BYTEWISE_MISSED, DEFAULT_BYTEWISE_MISSED)

    /** Each hour of sleep beyond 8 hours, until the user wakes up. */
    val OVERSLEEP_POINTS_PER_HOUR: Double get() = PointOverrides.get(KEY_OVERSLEEP, DEFAULT_OVERSLEEP)

    /** Flat penalty deducted every time a scheduled reminder/task is snoozed (-2 points each). */
    val SNOOZE_PENALTY_POINTS: Double get() = PointOverrides.get(KEY_SNOOZE, DEFAULT_SNOOZE)

    /** Default points for planned items: completed schedule items and tasks. */
    val defaultPlanned: Map<EventCategory, Double> = linkedMapOf(
        EventCategory.COLLEGE_LECTURE to 10.0,
        EventCategory.COLLEGE_EXAM to 10.0,
        EventCategory.PERSONAL_TASK to 30.0,
        EventCategory.MOVIE to 10.0,
        EventCategory.SERIES to 10.0,
        EventCategory.BOOK to 15.0,
        EventCategory.READING to 30.0,
        EventCategory.BYTEWISE to DEFAULT_BYTEWISE,
        EventCategory.CUSTOM to 20.0,
        EventCategory.ASSIGNMENT to 25.0,
        EventCategory.PROJECT to 25.0,
        EventCategory.DEADLINE to 25.0
    )

    fun plannedKey(category: EventCategory): String =
        if (category == EventCategory.BYTEWISE) KEY_BYTEWISE else "PLANNED_${category.name}"

    @Volatile private var plannedCache: Pair<Int, Map<EventCategory, Double>>? = null

    /** Planned items with the user's changes applied. Rebuilt only when the overrides change. */
    val planned: Map<EventCategory, Double>
        get() {
            val rev = PointOverrides.revision
            plannedCache?.let { if (it.first == rev) return it.second }
            val built = defaultPlanned.mapValues { (category, default) ->
                PointOverrides.get(plannedKey(category), default)
            }
            plannedCache = rev to built
            return built
        }

    /** Default source label and points per hour for unplanned freestyle or manual logs. */
    private val freeDefaults: Map<FreestyleActivityType, Pair<String, Double>> = linkedMapOf(
        FreestyleActivityType.LEARNING to ("Study (unplanned)" to 30.0),
        FreestyleActivityType.READING to ("Study (unplanned)" to 30.0),
        FreestyleActivityType.PERSONAL to ("Personal (unplanned)" to 30.0),
        FreestyleActivityType.MOVIES to ("Movies (unplanned)" to -5.0),
        FreestyleActivityType.SERIES to ("Series (unplanned)" to -5.0),
        FreestyleActivityType.CUSTOM to ("Custom (unplanned)" to 10.0),
        FreestyleActivityType.DOOMSCROLLING to ("Wasted" to -10.0),
        FreestyleActivityType.DID_NOTHING to ("Wasted" to -10.0),
        FreestyleActivityType.SOCIAL_MEDIA to ("Wasted" to -10.0)
    )

    /** The unplanned activity types the user can edit. */
    val freeEditable: List<FreestyleActivityType> = freeDefaults.keys.toList()

    fun freeKey(type: FreestyleActivityType): String = "FREE_${type.name}"

    fun defaultFree(type: FreestyleActivityType): Double = freeDefaults[type]?.second ?: 0.0

    /** Unplanned freestyle or manual log: its source label and points per hour. */
    fun unplanned(type: String): Pair<String, Double> {
        val t = FreestyleActivityType.entries.firstOrNull { it.name == type } ?: return "Other" to 0.0
        val (label, default) = freeDefaults[t] ?: return "Other" to 0.0
        return label to PointOverrides.get(freeKey(t), default)
    }
}
