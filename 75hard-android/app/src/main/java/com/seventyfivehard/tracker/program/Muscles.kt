package com.seventyfivehard.tracker.program

/** Muscle groups drawn on the body map. [front] says which side of the body shows them. */
enum class Muscle(val label: String, val front: Boolean) {
    CHEST("Chest", true),
    SHOULDERS("Front and side delts", true),
    BICEPS("Biceps", true),
    FOREARMS("Forearms and grip", true),
    ABS("Abs", true),
    OBLIQUES("Obliques", true),
    QUADS("Quads", true),
    UPPER_BACK("Upper back and traps", false),
    REAR_DELTS("Rear delts", false),
    LATS("Lats", false),
    TRICEPS("Triceps", false),
    LOWER_BACK("Lower back", false),
    GLUTES("Glutes", false),
    HAMSTRINGS("Hamstrings", false),
    CALVES("Calves", false),
}

/** Main movers count a full set; helpers count half. */
data class MuscleWork(val primary: List<Muscle>, val secondary: List<Muscle> = emptyList())

object Muscles {
    private fun w(vararg primary: Muscle, secondary: List<Muscle> = emptyList()) = MuscleWork(primary.toList(), secondary)

    /** By exercise id (see Program.kt). An exercise missing here simply doesn't show on the map. */
    val byExercise: Map<String, MuscleWork> = mapOf(
        "bench_press" to w(Muscle.CHEST, secondary = listOf(Muscle.SHOULDERS, Muscle.TRICEPS)),
        "chest_supported_row" to w(Muscle.UPPER_BACK, Muscle.LATS, secondary = listOf(Muscle.REAR_DELTS, Muscle.BICEPS)),
        "db_shoulder_press" to w(Muscle.SHOULDERS, secondary = listOf(Muscle.TRICEPS)),
        "lat_pulldown" to w(Muscle.LATS, secondary = listOf(Muscle.BICEPS, Muscle.UPPER_BACK)),
        "face_pull" to w(Muscle.REAR_DELTS, Muscle.UPPER_BACK),
        "db_curl" to w(Muscle.BICEPS, secondary = listOf(Muscle.FOREARMS)),
        "triceps_pushdown" to w(Muscle.TRICEPS),
        "dead_hang" to w(Muscle.FOREARMS, secondary = listOf(Muscle.LATS)),
        "hanging_knee_raise" to w(Muscle.ABS, secondary = listOf(Muscle.FOREARMS)),
        "plank" to w(Muscle.ABS, secondary = listOf(Muscle.OBLIQUES)),
        "back_squat" to w(Muscle.QUADS, Muscle.GLUTES, secondary = listOf(Muscle.LOWER_BACK)),
        "romanian_deadlift" to w(Muscle.HAMSTRINGS, Muscle.GLUTES, secondary = listOf(Muscle.LOWER_BACK)),
        "bulgarian_split_squat" to w(Muscle.QUADS, Muscle.GLUTES),
        "lying_leg_curl" to w(Muscle.HAMSTRINGS),
        "standing_calf_raise" to w(Muscle.CALVES),
        "dead_bug" to w(Muscle.ABS),
        "pallof_press" to w(Muscle.OBLIQUES, secondary = listOf(Muscle.ABS)),
        "pull_up" to w(Muscle.LATS, secondary = listOf(Muscle.BICEPS, Muscle.UPPER_BACK)),
        "incline_db_press" to w(Muscle.CHEST, Muscle.SHOULDERS, secondary = listOf(Muscle.TRICEPS)),
        "one_arm_db_row" to w(Muscle.LATS, Muscle.UPPER_BACK, secondary = listOf(Muscle.BICEPS)),
        "cable_lateral_raise" to w(Muscle.SHOULDERS),
        "reverse_fly" to w(Muscle.REAR_DELTS, Muscle.UPPER_BACK),
        "hammer_curl" to w(Muscle.BICEPS, Muscle.FOREARMS),
        "overhead_triceps_extension" to w(Muscle.TRICEPS),
        "cable_crunch" to w(Muscle.ABS),
        "side_plank" to w(Muscle.OBLIQUES),
        "deadlift" to w(Muscle.GLUTES, Muscle.HAMSTRINGS, Muscle.LOWER_BACK, secondary = listOf(Muscle.QUADS, Muscle.UPPER_BACK, Muscle.FOREARMS)),
        "leg_press" to w(Muscle.QUADS, secondary = listOf(Muscle.GLUTES)),
        "hip_thrust" to w(Muscle.GLUTES, secondary = listOf(Muscle.HAMSTRINGS)),
        "leg_extension" to w(Muscle.QUADS),
        "seated_calf_raise" to w(Muscle.CALVES),
        "ab_wheel" to w(Muscle.ABS, secondary = listOf(Muscle.LATS)),
        "hollow_hold" to w(Muscle.ABS),
        // Backups
        "db_bench_press" to w(Muscle.CHEST, secondary = listOf(Muscle.SHOULDERS, Muscle.TRICEPS)),
        "machine_chest_press" to w(Muscle.CHEST, secondary = listOf(Muscle.SHOULDERS, Muscle.TRICEPS)),
        "seated_cable_row" to w(Muscle.UPPER_BACK, Muscle.LATS, secondary = listOf(Muscle.REAR_DELTS, Muscle.BICEPS)),
        "machine_shoulder_press" to w(Muscle.SHOULDERS, secondary = listOf(Muscle.TRICEPS)),
        "close_grip_pulldown" to w(Muscle.LATS, secondary = listOf(Muscle.BICEPS, Muscle.UPPER_BACK)),
        "cable_rear_delt_fly" to w(Muscle.REAR_DELTS, Muscle.UPPER_BACK),
        "barbell_curl" to w(Muscle.BICEPS, secondary = listOf(Muscle.FOREARMS)),
        "cable_curl" to w(Muscle.BICEPS, secondary = listOf(Muscle.FOREARMS)),
        "rope_pushdown" to w(Muscle.TRICEPS),
        "hack_squat" to w(Muscle.QUADS, secondary = listOf(Muscle.GLUTES)),
        "smith_squat" to w(Muscle.QUADS, Muscle.GLUTES, secondary = listOf(Muscle.LOWER_BACK)),
        "goblet_squat" to w(Muscle.QUADS, Muscle.GLUTES, secondary = listOf(Muscle.ABS)),
        "db_romanian_deadlift" to w(Muscle.HAMSTRINGS, Muscle.GLUTES, secondary = listOf(Muscle.LOWER_BACK)),
        "cable_pull_through" to w(Muscle.GLUTES, Muscle.HAMSTRINGS),
        "db_lunge" to w(Muscle.QUADS, Muscle.GLUTES),
        "seated_leg_curl" to w(Muscle.HAMSTRINGS),
        "leg_press_calf_raise" to w(Muscle.CALVES),
        "incline_barbell_press" to w(Muscle.CHEST, Muscle.SHOULDERS, secondary = listOf(Muscle.TRICEPS)),
        "machine_incline_press" to w(Muscle.CHEST, Muscle.SHOULDERS, secondary = listOf(Muscle.TRICEPS)),
        "db_lateral_raise" to w(Muscle.SHOULDERS),
        "skullcrusher" to w(Muscle.TRICEPS),
        "conventional_deadlift" to w(Muscle.GLUTES, Muscle.HAMSTRINGS, Muscle.LOWER_BACK, secondary = listOf(Muscle.QUADS, Muscle.UPPER_BACK, Muscle.FOREARMS)),
        "barbell_glute_bridge" to w(Muscle.GLUTES, secondary = listOf(Muscle.HAMSTRINGS)),
    )
}
