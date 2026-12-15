package com.seventyfivehard.tracker.data

import kotlinx.serialization.Serializable

const val SCHEMA_VERSION = 2

/**
 * Everything the app stores, in one JSON file.
 *
 * v1 had only the 75 Hard challenge at the top level (current/history/settings).
 * v2 moves that under [challenge] and adds the rest of the life tracker.
 * See [Migration] for the upgrade path.
 */
@Serializable
data class AppData(
    val schemaVersion: Int = SCHEMA_VERSION,
    val challenge: ChallengeData = ChallengeData(),
    val habits: HabitsData = HabitsData(),
    val training: TrainingData = TrainingData(),
    val retention: RetentionData = RetentionData(),
    /** Body weight in kg keyed by ISO date. */
    val weighIns: Map<String, Double> = emptyMap(),
    val milestones: List<Milestone> = emptyList(),
    /** Sunday reviews keyed by the ISO date of that week's Monday. */
    val reviews: Map<String, WeeklyReview> = emptyMap(),
    val reading: ReadingData = ReadingData(),
    val nutrition: NutritionData = NutritionData(),
    val whoop: WhoopData = WhoopData(),
    /** Body composition scans (Youjiu / fit-butler reports), oldest first. */
    val bodyScans: List<BodyScan> = emptyList(),
    val coach: CoachData = CoachData(),
    val settings: Settings = Settings(),
)

// ---------------------------------------------------------------- 75 Hard (unchanged from v1)

@Serializable
data class ChallengeData(
    val current: Attempt? = null,
    val history: List<Attempt> = emptyList(),
)

@Serializable
data class Attempt(
    val number: Int,
    /** ISO date (yyyy-MM-dd) of Day 1. */
    val startDate: String,
    /** Logs keyed by ISO date. Days with nothing logged are absent. */
    val days: Map<String, DayLog> = emptyMap(),
    val dietPlan: String = "",
    val endDate: String? = null,
    val endReason: EndReason? = null,
)

@Serializable
enum class EndReason { FAILED, COMPLETED, ABANDONED }

@Serializable
data class Workout(
    val done: Boolean = false,
    val activity: String = "",
)

@Serializable
data class DayLog(
    val workout1: Workout = Workout(),
    val workout2Outdoor: Workout = Workout(),
    val dietFollowed: Boolean = false,
    val noAlcohol: Boolean = false,
    val waterMl: Int = 0,
    val pagesRead: Int = 0,
    val bookTitle: String = "",
    /** File name inside the app's private photos directory. */
    val photoFile: String? = null,
    val note: String = "",
    /** Day completed before the app was installed ("I'm already on day X"). */
    val backfilled: Boolean = false,
)

@Serializable
enum class WaterUnit { ML, OZ }

// ---------------------------------------------------------------- Daily habits

@Serializable
enum class HabitKind {
    /** Ticked by hand. */
    MANUAL,
    /** Done when a gym session is finished or the posture routine is done that day. */
    AUTO_TRAINING,
    /** Done when at least 2 pelvic floor sets are logged that day. */
    AUTO_PELVIC,
}

@Serializable
data class Habit(
    val id: String,
    val name: String,
    val kind: HabitKind = HabitKind.MANUAL,
    val archived: Boolean = false,
)

@Serializable
data class HabitsData(
    val list: List<Habit> = DEFAULT_HABITS,
    /** Manual habits ticked, keyed by ISO date. */
    val done: Map<String, Set<String>> = emptyMap(),
)

val DEFAULT_HABITS = listOf(
    Habit("training", "Train (gym or posture routine)", HabitKind.AUTO_TRAINING),
    Habit("pelvic", "Pelvic floor: 2+ sets", HabitKind.AUTO_PELVIC),
    Habit("sleep", "Sleep 7+ hours"),
    Habit("nutrition", "Hit protein and calories"),
    Habit("read", "Read 10 pages"),
    Habit("business", "Deep work on the business"),
)

// ---------------------------------------------------------------- Training

@Serializable
data class TrainingData(
    /** Monday of program week 1. */
    val programStart: String = "2026-12-07",
    val sessions: List<WorkoutSession> = emptyList(),
    /** Posture routine completed, keyed by ISO date. */
    val posture: Set<String> = emptySet(),
    /** Pelvic floor sets done, keyed by ISO date. */
    val pelvic: Map<String, Int> = emptyMap(),
    /** Dates with a football game. */
    val football: Set<String> = emptySet(),
    /** Bar weight and the plates you have (kg, one of each size per side is enough), for plate math. */
    val barKg: Double = 20.0,
    val plates: List<Double> = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25),
    /** Show the reps-in-reserve column on sets. */
    val trackRir: Boolean = true,
    /** Your own training plan; null means the built-in BaxMax 12-week plan. */
    val plan: TrainingPlan? = null,
    /** Exercises you created yourself, next to the bundled library. */
    val customExercises: List<CustomExercise> = emptyList(),
    /** Backups you always use: program exercise id -> backup id (see Program.alternatives). */
    val swaps: Map<String, String> = emptyMap(),
    /** Workout screen: one exercise at a time (true) or the whole list. */
    val focusMode: Boolean = true,
    /** Last headline picked for the workout share picture. */
    val shareHeadline: String = "Workout done",
    /** Days where you picked a different workout: ISO date -> SessionDay name, "POSTURE" or "REST". */
    val dayPlan: Map<String, String> = emptyMap(),
    /** Guided practices finished (ids from Practices), keyed by ISO date. */
    val practices: Map<String, Set<String>> = emptyMap(),
)

@Serializable
data class WorkoutSession(
    val id: Long,
    val date: String,
    /** [com.seventyfivehard.tracker.program.SessionDay] name. */
    val day: String,
    val week: Int,
    val deload: Boolean = false,
    val exercises: List<ExerciseLog> = emptyList(),
    val absRounds: Int = 0,
    val finished: Boolean = false,
    val note: String = "",
    /** Sets were trimmed for a low-recovery day. */
    val lightened: Boolean = false,
    /** The routine's name when the workout was created, so history reads right after a routine is renamed or deleted. */
    val name: String? = null,
    /** Wall-clock time (epoch ms) of the first ticked set; the workout clock starts here. */
    val startedAt: Long? = null,
    /** Wall-clock time (epoch ms) when Finish was pressed. */
    val finishedAt: Long? = null,
)

@Serializable
data class ExerciseLog(
    val exerciseId: String,
    val sets: List<SetLog> = emptyList(),
    /** The program exercise this log stands in for, when a backup was swapped in; null otherwise. */
    val slot: String? = null,
)

@Serializable
data class SetLog(
    val kg: Double? = null,
    /** Reps, or seconds for timed exercises. */
    val reps: Int? = null,
    val done: Boolean = false,
    /** Reps in reserve: how many more you could have done (0 = none left). Optional. */
    val rir: Int? = null,
)

// ---------------------------------------------------------------- Retention

@Serializable
data class RetentionPeriod(
    /** First day of this streak. */
    val start: String,
    /** Date of the reset that ended it; null for the current streak. */
    val resetOn: String? = null,
    val note: String = "",
)

@Serializable
data class RetentionDay(
    /** 1 (calm) to 5 (strong); null when not logged. */
    val urge: Int? = null,
    val note: String = "",
)

@Serializable
data class RetentionData(
    val enabled: Boolean = true,
    val label: String = "Retention",
    /** Hides the name and numbers (and the book practices) until you tap. On unless you turn it off. */
    val discreet: Boolean = true,
    val periods: List<RetentionPeriod> = listOf(RetentionPeriod(start = "2026-11-22")),
    val daily: Map<String, RetentionDay> = emptyMap(),
)

// ---------------------------------------------------------------- Milestones and reviews

@Serializable
data class Milestone(
    val id: Long,
    val title: String,
    val targetDate: String? = null,
    val doneDate: String? = null,
    val note: String = "",
)

@Serializable
data class WeeklyReview(
    /** 1-5, how the week went overall. */
    val rating: Int? = null,
    val wins: String = "",
    val obstacles: String = "",
    val nextFocus: String = "",
)

// ---------------------------------------------------------------- Settings

@Serializable
data class Settings(
    val waterUnit: WaterUnit = WaterUnit.ML,
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 20,
    val reminderMinute: Int = 0,
    val appLock: Boolean = false,
    /** Backups leave retention data out unless this is on. */
    val backupIncludesRetention: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
)

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

// ---------------------------------------------------------------- Reading

@Serializable
enum class BookFormat { PDF, EPUB }

@Serializable
enum class PaperTheme { LIGHT, SEPIA, DARK }

@Serializable
data class Book(
    val id: Long,
    val title: String,
    val author: String = "",
    val format: BookFormat,
    /** File name inside the app's private books directory. */
    val file: String,
    /** PDF: page count. EPUB: estimated pages (about 1,500 characters each). */
    val pages: Int = 0,
    /** PDF: current page index. EPUB: current chapter (spine) index. */
    val position: Int = 0,
    /** EPUB only: scroll fraction inside the current chapter. */
    val offset: Float = 0f,
    /** EPUB only: text length of each chapter, for page estimates. */
    val chapterChars: List<Int> = emptyList(),
    /** EPUB only: chapter files in reading order, relative to the book's folder. */
    val chapters: List<String> = emptyList(),
    /** EPUB only: table of contents. */
    val toc: List<TocEntry> = emptyList(),
    val addedOn: String,
    val lastOpened: String? = null,
    val finished: Boolean = false,
    val bookmarks: List<Bookmark> = emptyList(),
)

@Serializable
data class Bookmark(
    /** PDF: page index. EPUB: chapter index. */
    val position: Int,
    /** EPUB only: scroll fraction inside the chapter. */
    val offset: Float = 0f,
    /** What the list shows, e.g. "Page 12" or "Chapter 3 · 40%". */
    val label: String,
    val createdOn: String,
)

@Serializable
data class TocEntry(val title: String, val chapter: Int)

@Serializable
data class ReadingData(
    val books: List<Book> = emptyList(),
    /** Pages read in the app, keyed by ISO date. */
    val pagesByDay: Map<String, Int> = emptyMap(),
    val dailyGoal: Int = 10,
    val paper: PaperTheme = PaperTheme.LIGHT,
    /** EPUB text size, 1.0 = default. */
    val fontScale: Float = 1f,
    /** Reader screen brightness 0..1; below 0.1 the page is also dimmed. Negative = follow the system. */
    val brightness: Float = -1f,
)

// ---------------------------------------------------------------- nutrition

@Serializable
enum class Meal(val label: String) { BREAKFAST("Breakfast"), LUNCH("Lunch"), DINNER("Dinner"), SNACK("Snacks") }

@Serializable
enum class FoodSource { DATABASE, CUSTOM, QUICK, AI }

/** Energy and macros: per 100 g for foods, or the actual amount for a logged entry. */
@Serializable
data class Macros(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat)
    operator fun times(f: Double) = Macros(kcal * f, protein * f, carbs * f, fat * f)
}

@Serializable
data class FoodEntry(
    val id: Long,
    /** ISO date. */
    val date: String,
    val meal: Meal,
    val name: String,
    /** Amount eaten; null for quick-add entries that only have totals. */
    val grams: Double? = null,
    /** Snapshot of the food's values per 100 g at log time, so changing grams rescales the entry. */
    val per100: Macros? = null,
    val total: Macros,
    val source: FoodSource,
    /** Database or custom food id, for "recent" and "log again". */
    val foodId: String? = null,
)

@Serializable
data class CustomFood(
    val id: String,
    val name: String,
    val per100: Macros,
    val servingGrams: Double? = null,
    val servingName: String? = null,
)

@Serializable
enum class Sex { MALE, FEMALE }

@Serializable
enum class Activity(val label: String, val detail: String, val factor: Double) {
    SEDENTARY("Mostly sitting", "Desk job, little walking", 1.2),
    LIGHT("Lightly active", "On your feet some of the day, or 1-3 workouts a week", 1.375),
    MODERATE("Active", "3-5 workouts a week", 1.55),
    VERY("Very active", "Hard training most days, or a physical job", 1.725),
}

@Serializable
enum class Goal(val label: String, val kcalDelta: Int) {
    LOSE("Lose fat (about 0.5 kg a week)", -500),
    LOSE_SLOW("Lose slowly (about 0.25 kg a week)", -250),
    MAINTAIN("Maintain", 0),
    LEAN_GAIN("Build muscle (lean gain)", 250),
}

@Serializable
data class BodyProfile(
    val sex: Sex = Sex.MALE,
    val birthYear: Int = 1995,
    val heightCm: Double = 175.0,
    val activity: Activity = Activity.MODERATE,
    val goal: Goal = Goal.MAINTAIN,
)

@Serializable
data class NutritionData(
    val entries: List<FoodEntry> = emptyList(),
    val myFoods: List<CustomFood> = emptyList(),
    /** Needed for automatic targets; null until set up. */
    val profile: BodyProfile? = null,
    /** Your own numbers; they win over the calculated ones. */
    val manualKcal: Int? = null,
    val manualProtein: Int? = null,
    val manualCarbs: Int? = null,
    val manualFat: Int? = null,
    /** Your goal in your words: a weight range and how you want to look and feel. */
    val goalWeightLow: Double? = null,
    val goalWeightHigh: Double? = null,
    val goalNote: String = "",
    /** When the targets came from the coach (ISO date), to say so on screen. */
    val coachTargetsOn: String? = null,
    /** OpenRouter model id used for meal scans. The API key is stored separately and never backed up. */
    val aiModel: String = "qwen/qwen3-vl-235b-a22b-instruct",
)

// ---------------------------------------------------------------- WHOOP

/** What BaxMax keeps from WHOOP. The login tokens live elsewhere and are never backed up. */
@Serializable
data class WhoopData(
    val connected: Boolean = false,
    /** Wall-clock time of the last successful sync. */
    val lastSync: Long? = null,
    /** Keyed by ISO date: the day you woke up (recovery, sleep) or the day the cycle or workout started. */
    val days: Map<String, WhoopDay> = emptyMap(),
    /** Offer a lighter session when recovery is red. */
    val lighterOnRed: Boolean = true,
)

@Serializable
data class WhoopDay(
    val recovery: Int? = null,
    /** Heart rate variability, ms (RMSSD). */
    val hrv: Double? = null,
    val restingHr: Int? = null,
    /** Time asleep (in bed minus awake), hours. Naps aren't counted. */
    val sleepHours: Double? = null,
    val sleepPerformance: Int? = null,
    val strain: Double? = null,
    val kcal: Int? = null,
    val workouts: List<WhoopWorkout> = emptyList(),
)

@Serializable
data class WhoopWorkout(
    val id: String,
    val sport: String,
    /** Local start time, ISO. */
    val start: String,
    val minutes: Int,
    val strain: Double? = null,
    val kcal: Int? = null,
    val avgHr: Int? = null,
)

// ---------------------------------------------------------------- training plans

@Serializable
enum class ScheduleMode { WEEKLY, ROTATION }

/** One exercise in a routine and how it's prescribed. */
@Serializable
data class RoutineItem(
    /** Library id: a bundled exercise (e.g. "Barbell_Curl"), a BaxMax one ("bench_press") or one of yours. */
    val exerciseId: String,
    val sets: Int = 3,
    val repsMin: Int = 8,
    val repsMax: Int = 12,
    val restSec: Int = 90,
    /** Timed (seconds) instead of reps. */
    val seconds: Boolean = false,
    val perSide: Boolean = false,
    /** Done back to back with the next one; rest comes after the pair. */
    val supersetWithNext: Boolean = false,
    val cue: String = "",
    /** Backups offered when the machine is taken; empty means suggestions by muscle. */
    val alternatives: List<String> = emptyList(),
)

@Serializable
data class Routine(
    /** Stable id: workouts store it. */
    val id: String,
    val name: String,
    val focus: String = "",
    val items: List<RoutineItem> = emptyList(),
)

@Serializable
data class TrainingPlan(
    val name: String,
    val routines: List<Routine>,
    val mode: ScheduleMode = ScheduleMode.WEEKLY,
    /** WEEKLY: day of week (MONDAY..SUNDAY) -> routine id, "POSTURE" or "REST". */
    val week: Map<String, String> = emptyMap(),
    /** ROTATION: routine ids in order; the next workout is the one after the last you did. */
    val rotation: List<String> = emptyList(),
    /** ROTATION: how many workouts a week you aim for. */
    val daysPerWeek: Int = 3,
    /** Program length in weeks from the start date; null for open-ended. */
    val weeks: Int? = null,
    /** Week with about 60% weight and half the sets; null for none. */
    val deloadWeek: Int? = null,
    val postureWarmup: Boolean = true,
    val pelvicCooldown: Boolean = true,
)

@Serializable
data class CustomExercise(
    val id: String,
    val name: String,
    /** Muscle names (see program/Muscles.kt). */
    val primary: List<String> = emptyList(),
    val equipment: String = "other",
    val seconds: Boolean = false,
    val bodyweight: Boolean = false,
)

// ---------------------------------------------------------------- Body scans

/** A normal range from the scanner, low to high. */
@Serializable
data class ScanRange(val low: Double, val high: Double)

/** One posture finding from a scan, in English. Grade 0 normal, 1 mild, 2 moderate, 3 severe. */
@Serializable
data class PostureFinding(
    val key: String,
    val name: String,
    val grade: Int,
    val gradeName: String = "",
    val value: Double? = null,
    val unit: String = "",
    val reason: String = "",
    val discomfort: String = "",
    val advice: String = "",
)

/**
 * A body composition scan. Only measurements are kept: no names, email, phone or report tokens.
 * Keys for [ranges], [segMuscle] and [segFat]: la/ra left/right arm, tr trunk, ll/rl left/right leg.
 */
@Serializable
data class BodyScan(
    val id: Long,
    /** ISO date-time as the scanner recorded it, e.g. 2026-11-25T18:27:03+08:00. */
    val time: String,
    val weight: Double? = null,
    val bodyFatPct: Double? = null,
    val fatKg: Double? = null,
    val skeletalMuscleKg: Double? = null,
    val muscleKg: Double? = null,
    val leanMassKg: Double? = null,
    val waterKg: Double? = null,
    val proteinKg: Double? = null,
    val mineralKg: Double? = null,
    val bmr: Int? = null,
    val visceralFat: Int? = null,
    val bmi: Double? = null,
    val bodyAge: Double? = null,
    val waistHipRatio: Double? = null,
    val score: Int? = null,
    /** Normal ranges by field name (e.g. "bodyFatPct"). */
    val ranges: Map<String, ScanRange> = emptyMap(),
    val segMuscle: Map<String, Double> = emptyMap(),
    val segFat: Map<String, Double> = emptyMap(),
    /** Circumferences in cm: chest, waist, hip, shoulder, la, ra (upper arms), lt, rt (thighs). */
    val girth: Map<String, Double> = emptyMap(),
    val posture: List<PostureFinding> = emptyList(),
) {
    val date: String get() = time.take(10)
}

// ---------------------------------------------------------------- Coach

/** A message in the AI coach chat. role: "user" or "assistant". */
@Serializable
data class CoachMessage(val role: String, val text: String, val at: Long)

@Serializable
data class CoachData(
    /** Tips you dismissed: insight id -> ISO date. */
    val dismissed: Map<String, String> = emptyMap(),
    /** The AI coach conversation, oldest first (the last 40 are kept). */
    val messages: List<CoachMessage> = emptyList(),
)
