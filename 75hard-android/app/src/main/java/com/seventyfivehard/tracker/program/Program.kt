package com.seventyfivehard.tracker.program

import java.time.DayOfWeek

/*
 * The training program. Edit exercises, sets, reps, rest times and cues here;
 * no UI code needs to change. Exercise ids must stay stable once you've logged
 * sessions, because history is stored by id. Images are mapped in MediaMap.kt.
 */

enum class RepUnit { REPS, SECONDS }

enum class Lift {
    /** +2.5 kg when progressing. */
    UPPER,
    /** +5 kg when progressing (squats and deadlifts). */
    HEAVY_LOWER,
    /** +2.5 kg, smaller muscles or machines. */
    LOWER,
    /** No weight: progress by reps or seconds. */
    BODYWEIGHT,
}

data class Exercise(
    val id: String,
    val name: String,
    val sets: Int,
    val repsMin: Int,
    val repsMax: Int,
    val restSec: Int,
    val lift: Lift,
    val unit: RepUnit = RepUnit.REPS,
    val perSide: Boolean = false,
    /** Done back to back with the next exercise; rest comes after the partner's set. */
    val supersetWithNext: Boolean = false,
    /** Your own one-line reminder, shown on the exercise card. */
    val cue: String = "",
    /** Optional link (e.g. Bilibili) opened outside the app. */
    val videoUrl: String? = null,
    /** Loaded on a barbell: gets plate math and warm-up sets. */
    val barbell: Boolean = false,
) {
    val increment: Double get() = if (lift == Lift.HEAVY_LOWER) 5.0 else 2.5
    val weighted: Boolean get() = lift != Lift.BODYWEIGHT
    val targetLabel: String
        get() {
            val range = if (repsMin == repsMax) "$repsMin" else "$repsMin-$repsMax"
            val suffix = when {
                unit == RepUnit.SECONDS -> " s"
                else -> ""
            }
            return "$sets x $range$suffix${if (perSide) " per side" else ""}"
        }
}

data class AbsCircuit(val a: Exercise, val b: Exercise, val rounds: Int = 3, val restSec: Int = 45)

enum class SessionDay(val title: String, val focus: String) {
    UPPER_A("Upper A", "Chest and back, horizontal"),
    LOWER_A("Lower A", "Squat focus"),
    UPPER_B("Upper B", "Back and shoulders, vertical"),
    LOWER_B("Lower B", "Hinge focus"),
}

data class Session(val day: SessionDay, val exercises: List<Exercise>, val abs: AbsCircuit)

/** What a weekday holds in the plan. */
sealed interface PlanDay {
    /** A gym workout: the id of a routine in the active plan. */
    data class Gym(val routine: String) : PlanDay
    /** Football or rest, plus the standalone posture routine. */
    data object FootballOrPosture : PlanDay
    data object RestOrWalk : PlanDay
}

data class PostureItem(
    val id: String,
    val name: String,
    val dose: String,
    val cue: String,
    /** Seconds per hold or stretch when the item is timed; null when you just count reps. */
    val holdSec: Int? = null,
    /** How many timed holds (per side items count both sides). */
    val holds: Int = 1,
    val restSec: Int = 0,
)

data class PelvicDose(
    val weeks: IntRange,
    val slowHolds: Int,
    val holdSec: Int,
    val holdRestSec: Int,
    /** Extra long holds added in the last block (3 x 20 s). */
    val longHolds: Int = 0,
    val longHoldSec: Int = 0,
    val quickFlicks: Int,
    val reverseKegels: Int,
    val reverseSec: Int,
    val position: String,
)

object Program {
    const val WEEKS = 12
    const val DELOAD_WEEK = 7
    const val DELOAD_WEIGHT = 0.6

    val weekly: Map<DayOfWeek, PlanDay> = mapOf(
        DayOfWeek.MONDAY to PlanDay.Gym(SessionDay.UPPER_A.name),
        DayOfWeek.TUESDAY to PlanDay.FootballOrPosture,
        DayOfWeek.WEDNESDAY to PlanDay.Gym(SessionDay.LOWER_A.name),
        DayOfWeek.THURSDAY to PlanDay.FootballOrPosture,
        DayOfWeek.FRIDAY to PlanDay.Gym(SessionDay.UPPER_B.name),
        DayOfWeek.SATURDAY to PlanDay.RestOrWalk,
        DayOfWeek.SUNDAY to PlanDay.Gym(SessionDay.LOWER_B.name),
    )

    private val deadHang = Exercise("dead_hang", "Dead hang", 1, 30, 45, 0, Lift.BODYWEIGHT, RepUnit.SECONDS,
        cue = "Shoulders relaxed, just hang")

    val sessions: Map<SessionDay, Session> = listOf(
        Session(
            SessionDay.UPPER_A,
            listOf(
                Exercise("bench_press", "Barbell bench press", 4, 6, 8, 150, Lift.UPPER, barbell = true),
                Exercise("chest_supported_row", "Chest-supported row", 4, 8, 10, 120, Lift.UPPER),
                Exercise("db_shoulder_press", "Seated dumbbell shoulder press", 3, 8, 10, 90, Lift.UPPER),
                Exercise("lat_pulldown", "Lat pulldown", 3, 10, 12, 90, Lift.UPPER),
                Exercise("face_pull", "Face pull", 3, 15, 15, 60, Lift.UPPER),
                Exercise("db_curl", "Dumbbell curl", 2, 10, 12, 0, Lift.UPPER, supersetWithNext = true),
                Exercise("triceps_pushdown", "Triceps pushdown", 2, 10, 12, 60, Lift.UPPER),
                deadHang,
            ),
            AbsCircuit(
                Exercise("hanging_knee_raise", "Hanging knee raise", 1, 10, 15, 0, Lift.BODYWEIGHT),
                Exercise("plank", "Plank", 1, 30, 60, 0, Lift.BODYWEIGHT, RepUnit.SECONDS),
            ),
        ),
        Session(
            SessionDay.LOWER_A,
            listOf(
                Exercise("back_squat", "Back squat", 4, 6, 8, 150, Lift.HEAVY_LOWER, barbell = true),
                Exercise("romanian_deadlift", "Romanian deadlift", 3, 8, 10, 120, Lift.LOWER, barbell = true),
                Exercise("bulgarian_split_squat", "Bulgarian split squat", 3, 8, 8, 90, Lift.LOWER, perSide = true),
                Exercise("lying_leg_curl", "Lying leg curl", 3, 10, 12, 60, Lift.LOWER),
                Exercise("standing_calf_raise", "Standing calf raise", 3, 12, 15, 60, Lift.LOWER),
            ),
            AbsCircuit(
                Exercise("dead_bug", "Dead bug", 1, 8, 8, 0, Lift.BODYWEIGHT, perSide = true),
                Exercise("pallof_press", "Pallof press", 1, 10, 10, 0, Lift.BODYWEIGHT, perSide = true),
            ),
        ),
        Session(
            SessionDay.UPPER_B,
            listOf(
                Exercise("pull_up", "Pull-up (assisted allowed)", 4, 6, 10, 120, Lift.UPPER,
                    cue = "Log assistance as negative kg, e.g. -20"),
                Exercise("incline_db_press", "Incline dumbbell press", 4, 8, 10, 120, Lift.UPPER),
                Exercise("one_arm_db_row", "One-arm dumbbell row", 3, 10, 10, 90, Lift.UPPER, perSide = true),
                Exercise("cable_lateral_raise", "Cable lateral raise", 3, 12, 15, 60, Lift.UPPER),
                Exercise("reverse_fly", "Reverse fly", 3, 15, 15, 60, Lift.UPPER),
                Exercise("hammer_curl", "Hammer curl", 2, 12, 12, 0, Lift.UPPER, supersetWithNext = true),
                Exercise("overhead_triceps_extension", "Overhead triceps extension", 2, 12, 12, 60, Lift.UPPER),
                deadHang,
            ),
            AbsCircuit(
                Exercise("cable_crunch", "Cable crunch", 1, 12, 15, 0, Lift.BODYWEIGHT),
                Exercise("side_plank", "Side plank", 1, 30, 45, 0, Lift.BODYWEIGHT, RepUnit.SECONDS, perSide = true),
            ),
        ),
        Session(
            SessionDay.LOWER_B,
            listOf(
                Exercise("deadlift", "Trap-bar or conventional deadlift", 4, 5, 5, 180, Lift.HEAVY_LOWER, barbell = true),
                Exercise("leg_press", "Leg press", 3, 10, 12, 120, Lift.LOWER),
                Exercise("hip_thrust", "Barbell hip thrust", 3, 8, 10, 90, Lift.LOWER, barbell = true),
                Exercise("leg_extension", "Leg extension", 2, 12, 15, 60, Lift.LOWER),
                Exercise("seated_calf_raise", "Seated calf raise", 3, 15, 15, 60, Lift.LOWER),
            ),
            AbsCircuit(
                Exercise("ab_wheel", "Ab wheel rollout (knees)", 1, 8, 12, 0, Lift.BODYWEIGHT),
                Exercise("hollow_hold", "Hollow body hold", 1, 20, 40, 0, Lift.BODYWEIGHT, RepUnit.SECONDS),
            ),
        ),
    ).associateBy { it.day }

    val posture: List<PostureItem> = listOf(
        PostureItem("cat_cow", "Cat-cow", "8 slow reps", "Move one segment of the spine at a time"),
        PostureItem("thoracic_extension", "Foam roller thoracic extension", "10 reps",
            "Roller under the upper back, hands behind head, lower back stays down"),
        PostureItem("open_book", "Open book", "8 per side", "Knees stacked, follow the top hand with your eyes"),
        PostureItem("chin_tuck", "Chin tucks", "10 x 5 s hold", "Make a double chin, back of the neck long, eyes level",
            holdSec = 5, holds = 10, restSec = 2),
        PostureItem("wall_slide", "Wall slides", "10 reps", "Back, head and forearms on the wall, slide up without arching"),
        PostureItem("band_pull_apart", "Band pull-aparts", "15 reps", "Arms straight, squeeze shoulder blades back and down"),
        PostureItem("hip_flexor_stretch", "Half-kneeling hip flexor stretch", "30 s per side",
            "Squeeze the back glute, tuck the pelvis, don't lean back", holdSec = 30, holds = 2, restSec = 5),
        PostureItem("glute_bridge", "Glute bridge", "12 reps, 2 s squeeze", "Ribs down, push through heels"),
    )

    val pelvicDoses: List<PelvicDose> = listOf(
        PelvicDose(1..3, 10, 5, 5, quickFlicks = 10, reverseKegels = 5, reverseSec = 5, position = "Lying down"),
        PelvicDose(4..6, 10, 8, 8, quickFlicks = 15, reverseKegels = 8, reverseSec = 5, position = "Sitting"),
        PelvicDose(7..9, 10, 10, 10, quickFlicks = 20, reverseKegels = 10, reverseSec = 5, position = "Standing"),
        PelvicDose(10..12, 10, 10, 10, longHolds = 3, longHoldSec = 20, quickFlicks = 20, reverseKegels = 10,
            reverseSec = 8, position = "Standing and walking"),
    )

    const val PELVIC_SETS_TARGET = 2
    const val PELVIC_SETS_MAX = 3

    /**
     * Backups for each lift, for when the machine is taken or the gym doesn't have it. A backup
     * keeps the slot's sets, reps and rest. Some are other lifts from the program (same history).
     */
    val alternatives: Map<String, List<Exercise>> by lazy {
        val byId = sessions.values.flatMap { it.exercises }.associateBy { it.id }
        fun base(id: String) = byId.getValue(id)
        fun alt(slot: String, id: String, name: String, lift: Lift? = null, barbell: Boolean = false, cue: String = "") =
            base(slot).copy(id = id, name = name, lift = lift ?: base(slot).lift, barbell = barbell, cue = cue, videoUrl = null)
        val seatedRow = alt("chest_supported_row", "seated_cable_row", "Seated cable row")
        val gobletSquat = alt("back_squat", "goblet_squat", "Goblet squat", Lift.LOWER, cue = "Hold the weight at your chest, sit between your heels")
        val hackSquat = alt("back_squat", "hack_squat", "Hack squat (machine)", Lift.HEAVY_LOWER)
        mapOf(
            "bench_press" to listOf(
                alt("bench_press", "db_bench_press", "Dumbbell bench press"),
                alt("bench_press", "machine_chest_press", "Machine chest press"),
            ),
            "chest_supported_row" to listOf(seatedRow, base("one_arm_db_row")),
            "db_shoulder_press" to listOf(alt("db_shoulder_press", "machine_shoulder_press", "Machine shoulder press")),
            "lat_pulldown" to listOf(alt("lat_pulldown", "close_grip_pulldown", "Close-grip pulldown"), base("pull_up")),
            "face_pull" to listOf(base("reverse_fly"), alt("face_pull", "cable_rear_delt_fly", "Cable rear delt fly")),
            "db_curl" to listOf(base("hammer_curl"), alt("db_curl", "barbell_curl", "Barbell curl"), alt("db_curl", "cable_curl", "Cable curl")),
            "triceps_pushdown" to listOf(alt("triceps_pushdown", "rope_pushdown", "Rope pushdown"), base("overhead_triceps_extension")),
            "back_squat" to listOf(hackSquat, alt("back_squat", "smith_squat", "Smith machine squat", barbell = false), gobletSquat, base("leg_press")),
            "romanian_deadlift" to listOf(alt("romanian_deadlift", "db_romanian_deadlift", "Dumbbell Romanian deadlift"), alt("romanian_deadlift", "cable_pull_through", "Cable pull-through")),
            "bulgarian_split_squat" to listOf(alt("bulgarian_split_squat", "db_lunge", "Dumbbell lunge")),
            "lying_leg_curl" to listOf(alt("lying_leg_curl", "seated_leg_curl", "Seated leg curl")),
            "standing_calf_raise" to listOf(base("seated_calf_raise"), alt("standing_calf_raise", "leg_press_calf_raise", "Calf raise on the leg press")),
            "pull_up" to listOf(base("lat_pulldown"), alt("pull_up", "close_grip_pulldown", "Close-grip pulldown")),
            "incline_db_press" to listOf(alt("incline_db_press", "incline_barbell_press", "Incline barbell press", barbell = true), alt("incline_db_press", "machine_incline_press", "Machine incline press")),
            "one_arm_db_row" to listOf(seatedRow, base("chest_supported_row")),
            "cable_lateral_raise" to listOf(alt("cable_lateral_raise", "db_lateral_raise", "Dumbbell lateral raise")),
            "reverse_fly" to listOf(base("face_pull"), alt("reverse_fly", "cable_rear_delt_fly", "Cable rear delt fly")),
            "hammer_curl" to listOf(base("db_curl"), alt("hammer_curl", "cable_curl", "Cable curl")),
            "overhead_triceps_extension" to listOf(alt("overhead_triceps_extension", "skullcrusher", "EZ-bar skullcrusher"), base("triceps_pushdown")),
            "deadlift" to listOf(alt("deadlift", "conventional_deadlift", "Conventional barbell deadlift", barbell = true), base("romanian_deadlift")),
            "leg_press" to listOf(hackSquat, gobletSquat),
            "hip_thrust" to listOf(alt("hip_thrust", "barbell_glute_bridge", "Barbell glute bridge", barbell = true), alt("hip_thrust", "cable_pull_through", "Cable pull-through")),
            "leg_extension" to listOf(gobletSquat),
            "seated_calf_raise" to listOf(base("standing_calf_raise"), alt("seated_calf_raise", "leg_press_calf_raise", "Calf raise on the leg press")),
        )
    }

    /** Every exercise, for history and the library: the program's plus the backups. */
    val allExercises: List<Exercise> by lazy {
        (sessions.values.flatMap { it.exercises + it.abs.a + it.abs.b } + alternatives.values.flatten()).distinctBy { it.id }
    }

    fun exercise(id: String): Exercise? = allExercises.firstOrNull { it.id == id }

    /** A backup as defined for [slot] (its sets and reps), else the exercise itself. */
    fun exercise(id: String, slot: String?): Exercise? =
        slot?.let { s -> alternatives[s]?.firstOrNull { it.id == id } } ?: exercise(id)
}
