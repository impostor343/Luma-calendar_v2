package io.github.impostor343.luma.data.model

import androidx.annotation.DrawableRes
import io.github.impostor343.luma.R
import kotlinx.serialization.Serializable

/** Top-level groups shown first when adding an event. Each has its own time rule. */
enum class MainCategory(val defaultLabel: String, val timeMode: TimeMode) {
    EVENT("Event", TimeMode.ALL_DAY),
    SCHEDULE("Schedule", TimeMode.START_END),
    TASK("Task", TimeMode.START_END),
    REMINDER("Reminder", TimeMode.START_ONLY);

    val label: String get() = CustomNames.get("MainCategory", name, defaultLabel)
}

/** ALL_DAY: date only. START_END: start and end time. START_ONLY: a single time. */
enum class TimeMode { ALL_DAY, START_END, START_ONLY }

@Serializable
enum class EventCategory(
    val defaultLabel: String,
    val defaultHex: String,
    val main: MainCategory,
    val isCollegeRelated: Boolean = false,
    val reviewable: Boolean = false,
    val reminderGroup: ReminderCategoryGroup
) {
    // Event
    WORKING_DAY("Working day", "#D9A441", MainCategory.EVENT, isCollegeRelated = true, reminderGroup = ReminderCategoryGroup.CUSTOM_EVENTS),
    HOLIDAY("Holiday", "#4EA990", MainCategory.EVENT, isCollegeRelated = true, reminderGroup = ReminderCategoryGroup.CUSTOM_EVENTS),
    // Schedule
    COLLEGE_LECTURE("Lectures", "#6FB1EC", MainCategory.SCHEDULE, isCollegeRelated = true, reviewable = true, reminderGroup = ReminderCategoryGroup.COLLEGE_LECTURES),
    COLLEGE_EXAM("Exams", "#5A9EE6", MainCategory.SCHEDULE, isCollegeRelated = true, reviewable = true, reminderGroup = ReminderCategoryGroup.EXAMINATIONS),
    PERSONAL_TASK("Personal", "#54A994", MainCategory.SCHEDULE, reminderGroup = ReminderCategoryGroup.PERSONAL_TASKS),
    MOVIE("Movies", "#9E82DC", MainCategory.SCHEDULE, reviewable = true, reminderGroup = ReminderCategoryGroup.MOVIES_AND_SERIES),
    SERIES("Series", "#B07AC8", MainCategory.SCHEDULE, reviewable = true, reminderGroup = ReminderCategoryGroup.MOVIES_AND_SERIES),
    BOOK("Books", "#6BB88F", MainCategory.SCHEDULE, reviewable = true, reminderGroup = ReminderCategoryGroup.BOOKS_AND_READING),
    READING("Study", "#62B3A6", MainCategory.SCHEDULE, reviewable = true, reminderGroup = ReminderCategoryGroup.BOOKS_AND_READING),
    BYTEWISE("Bytewise", "#0F766E", MainCategory.SCHEDULE, reviewable = true, reminderGroup = ReminderCategoryGroup.BYTEWISE_SESSIONS),
    CUSTOM("Custom", "#7D95B2", MainCategory.SCHEDULE, reminderGroup = ReminderCategoryGroup.CUSTOM_EVENTS),
    // Task
    ASSIGNMENT("Assignments", "#E7996B", MainCategory.TASK, isCollegeRelated = true, reminderGroup = ReminderCategoryGroup.ASSIGNMENTS),
    PROJECT("Projects", "#768FE0", MainCategory.TASK, reviewable = true, reminderGroup = ReminderCategoryGroup.PERSONAL_TASKS),
    DEADLINE("Deadlines", "#DF6B75", MainCategory.TASK, reminderGroup = ReminderCategoryGroup.DEADLINES),
    // Reminder (start time only)
    REMINDER_COLLEGE("College", "#3F8F9E", MainCategory.REMINDER, isCollegeRelated = true, reminderGroup = ReminderCategoryGroup.REMINDER_COLLEGE),
    REMINDER_PERSONAL("Personal", "#7C6BB0", MainCategory.REMINDER, reminderGroup = ReminderCategoryGroup.REMINDER_PERSONAL),
    // Hidden: diary entries sync here as short markers
    DIARY("Diary", "#8E7CC3", MainCategory.SCHEDULE, reminderGroup = ReminderCategoryGroup.CUSTOM_EVENTS);

    val label: String get() = CustomNames.get("EventCategory", name, defaultLabel)

    companion object {
        fun fromNameOrDefault(name: String?): EventCategory =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PERSONAL_TASK

        fun inMain(main: MainCategory): List<EventCategory> =
            entries.filter { it.main == main && it != DIARY }
    }
}

@Serializable
enum class ReminderCategoryGroup(val defaultLabel: String, val defaultOffsetMinutes: Int) {
    PERSONAL_TASKS("Personal Tasks", 0), // 0 = remind immediately at start time
    COLLEGE_LECTURES("College Lectures", 15),
    EXAMINATIONS("Examinations", 1440),
    ASSIGNMENTS("Assignments", 1440),
    DEADLINES("Deadlines", 120),
    MOVIES_AND_SERIES("Movies & Series", 15),
    BOOKS_AND_READING("Books & Reading", 15),
    BYTEWISE_SESSIONS("Bytewise Sessions", 15),
    ROUTINES("Routines", 10),
    CUSTOM_EVENTS("Custom Events", 30),
    REMINDER_COLLEGE("Reminder: College", 0),
    REMINDER_PERSONAL("Reminder: Personal", 0);

    val label: String get() = CustomNames.get("ReminderCategoryGroup", name, defaultLabel)
}

@Serializable
enum class ReminderUnit(val label: String, val minutesMultiplier: Int) {
    MINUTES("Minutes", 1),
    HOURS("Hours", 60),
    DAYS("Days", 1440)
}

/**
 * Strictly uses ONLY the 6 mascot expression PNGs supplied by the user.
 */
@Serializable
enum class MascotExpression(
    val label: String,
    @param:DrawableRes val drawableRes: Int
) {
    CELEBRATE("Celebrating", R.drawable.mascot_celebrate),
    HAPPY("Happy", R.drawable.mascot_happy),
    NEUTRAL("Neutral", R.drawable.mascot_neutral),
    SLEEPY("Sleepy", R.drawable.mascot_sleepy),
    SAD("Sad", R.drawable.mascot_sad),
    PANIC("Panicked", R.drawable.mascot_panic),
    CRYING("Crying", R.drawable.mascot_crying),
    ANGRY("Angry", R.drawable.mascot_angry);

    companion object {
        fun fromNameOrDefault(name: String?): MascotExpression =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: HAPPY
    }
}

@Serializable
enum class FreestyleState(val label: String) {
    OFF("OFF"),
    ON("ON"),
    PAUSE("PAUSE")
}

@Serializable
enum class FreestyleActivityType(val defaultLabel: String, val suggestedReviewCategory: ReviewCategory?) {
    MOVIES("Movies", ReviewCategory.MOVIES),
    SERIES("Series", ReviewCategory.SERIES),
    SOCIAL_MEDIA("Social Media", null),
    DOOMSCROLLING("Doomscrolling", null),
    DID_NOTHING("Did nothing", null),
    READING("Study", ReviewCategory.BOOKS),
    LEARNING("Learning", ReviewCategory.STUDY_TOPICS),
    PERSONAL("Personal", null),
    CUSTOM("Custom", ReviewCategory.CUSTOM);

    val label: String get() = CustomNames.get("FreestyleActivityType", name, defaultLabel)
}

@Serializable
enum class AttendanceStatus(val label: String) {
    ATTENDED("Attended"),
    ABSENT("Not Attended"),
    CANCELLED("Cancelled"),
    HOLIDAY("Holiday")
}

@Serializable
enum class ReviewCategory(val defaultLabel: String) {
    EXAMS("Exams"),
    MOVIES("Movies"),
    SERIES("Series"),
    BOOKS("Books"),
    LECTURES("Lectures"),
    STUDY_TOPICS("Study"),
    BYTEWISE("Bytewise"),
    PROJECTS("Projects"),
    CUSTOM("Others");

    val label: String get() = CustomNames.get("ReviewCategory", name, defaultLabel)
}

@Serializable
enum class DiaryMood(val label: String) {
    GOOD("Good"),
    CALM("Calm"),
    GRATEFUL("Grateful"),
    PROUD("Proud"),
    TIRED("Tired"),
    STRESSED("Stressed"),
    LOW("Low")
}

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

@Serializable
enum class AccentPreset(val label: String, val primaryHex: String, val secondaryHex: String) {
    EUCALYPTUS("Eucalyptus", "#111815", "#0F766E"),
    ROYAL_BLUE("Royal Blue", "#2563EB", "#0D9488"),
    SKY_TEAL("Sky Teal", "#0284C7", "#0D9488"),
    SOFT_LAVENDER("Soft Lavender", "#6D28D9", "#0EA5E9"),
    WARM_TERRACOTTA("Warm Terracotta", "#C2410C", "#0F766E"),
    CORAL_ROSE("Coral Rose", "#E11D48", "#2563EB"),
    COBALT_AMBER("Cobalt Amber", "#1D4ED8", "#D97706"),
    PLUM_GOLD("Plum Gold", "#7E22CE", "#CA8A04"),
    MIDNIGHT_INDIGO("Midnight Indigo", "#3730A3", "#0D9488"),
    OCEAN_TEAL("Ocean Teal", "#0F766E", "#0284C7"),
    ROSE_QUARTZ("Rose Quartz", "#BE185D", "#6D28D9"),
    SLATE_COPPER("Slate Copper", "#334155", "#B45309");

    companion object {
        fun fromNameOrDefault(name: String?): AccentPreset = when (name?.uppercase()) {
            "SAGE_GREEN" -> EUCALYPTUS
            "SKY_BLUE" -> SKY_TEAL
            else -> entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: EUCALYPTUS
        }
    }
}

@Serializable
enum class DiaryCategory(val defaultLabel: String) {
    PERSONAL("Personal"),
    POWER("Power");

    val label: String get() = CustomNames.get("DiaryCategory", name, defaultLabel)
}

enum class FontStylePreset(val label: String) {
    LUMA("Luma (Space Grotesk + Jakarta)"),
    EDITORIAL_SANS("Clean Jakarta Sans"),
    SERIF("Editorial Serif"),
    BOOK_SERIF("Book Serif"),
    CLASSIC("Classic sans"),
    MONO("Monospace"),
    MONO_TECH("Mono Tech"),
    HANDWRITTEN("Handwritten"),
    CONDENSED("Condensed"),
    LIGHT("Light sans"),
    CASUAL("Casual Rounded"),
    SMALL_CAPS("Small caps"),
    TYPEWRITER("Typewriter")
}

/** 2 or 3 colour mixes. The first colour is primary, second secondary, third tertiary. NONE keeps the accent colour. */
enum class ColorMixPreset(val label: String, val colors: List<String>) {
    NONE("Accent only", emptyList()),
    LUMA_SAGE("Sage + Sky", listOf("#3E9B6E", "#5A9EE6")),
    COBALT_SAGE_AMBER("Cobalt + Sage + Amber", listOf("#0B57D0", "#3E9B6E", "#D88B35")),
    LAVENDER_PEACH("Lavender + Peach", listOf("#7560C4", "#DF8F6E")),
    OCEAN_LAVENDER_CORAL("Ocean + Lavender + Coral", listOf("#2E78C9", "#7560C4", "#DF5B65")),
    FOREST_AMBER("Forest + Amber", listOf("#3E9B6E", "#D88B35")),
    INK_CORAL("Ink + Coral", listOf("#16222E", "#DF5B65")),
    TEAL_SKY_SAND("Teal + Sky + Sand", listOf("#54A994", "#6FB1EC", "#E9C98A")),
    AURORA_TEAL_INDIGO("Teal + Indigo", listOf("#0F766E", "#3730A3")),
    DUSK_ROSE_SLATE("Rose + Slate", listOf("#BE185D", "#475569")),
    FOREST_GOLD_INK("Forest + Gold + Ink", listOf("#166534", "#B45309", "#1E293B")),
    NORDIC_ICE_SLATE("Nordic Blue + Slate", listOf("#1E40AF", "#475569")),
    SINGLE_SAGE("Single: Sage", listOf("#3E9B6E")),
    SINGLE_OCEAN("Single: Ocean", listOf("#2E78C9")),
    SINGLE_LAVENDER("Single: Lavender", listOf("#7560C4")),
    SINGLE_CORAL("Single: Coral", listOf("#DF5B65")),
    SINGLE_SLATE("Single: Slate", listOf("#5B6B7D")),
    SINGLE_AMBER("Single: Amber", listOf("#D88B35")),
    BERRY_GOLD("Berry + Gold", listOf("#A23B72", "#E9B44C")),
    SKY_MINT("Sky + Mint", listOf("#4EA8DE", "#70C1B3")),
    SEA_MINT_SUN("Sea + Mint + Sun", listOf("#1B6CA8", "#3FB8AF", "#F4C95D")),
    PLUM_ROSE_SAND("Plum + Rose + Sand", listOf("#6B2D5C", "#D1495B", "#EDD9A3"))
}

enum class FontScalePreset(val label: String, val scale: Float) {
    EXTRA_SMALL("XS", 0.84f),
    SMALL("Small", 0.92f),
    MEDIUM("Default", 1.00f),
    COMFORT("Comfort", 1.08f),
    LARGE("Large", 1.16f),
    EXTRA_LARGE("XL", 1.26f),
    JUMBO("Jumbo", 1.38f)
}
