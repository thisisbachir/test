package com.seventyfivehard.tracker.program

/*
 * Which picture each exercise uses.
 *
 * Dataset ids come from free-exercise-db (public domain, github.com/yuhonas/free-exercise-db).
 * Each one was checked against dist/exercises.json by name and instructions. Their two frames
 * (start and end position) are bundled in app/src/main/assets/exercises/<id>/ by
 * scripts/fetch_exercise_media.py, which reads this file. Re-run it after changing an id.
 *
 * A figure is a drawn 2-frame figure for movements the dataset doesn't have.
 */

sealed interface Media {
    data class Dataset(val id: String) : Media
    data class Figure(val kind: FigureKind) : Media
}

enum class FigureKind { DEAD_HANG, HOLLOW_HOLD, CHIN_TUCK, WALL_SLIDE, OPEN_BOOK, THORACIC_EXTENSION, PELVIC }

private fun dataset(id: String) = Media.Dataset(id)
private fun figure(kind: FigureKind) = Media.Figure(kind)

val mediaMap: Map<String, Media> = mapOf(
    // Upper A
    "bench_press" to dataset("Barbell_Bench_Press_-_Medium_Grip"),
    "chest_supported_row" to dataset("Dumbbell_Incline_Row"),
    "db_shoulder_press" to dataset("Dumbbell_Shoulder_Press"),
    "lat_pulldown" to dataset("Wide-Grip_Lat_Pulldown"),
    "face_pull" to dataset("Face_Pull"),
    "db_curl" to dataset("Dumbbell_Bicep_Curl"),
    "triceps_pushdown" to dataset("Triceps_Pushdown"),
    "dead_hang" to figure(FigureKind.DEAD_HANG),
    // Closest match: the dataset shows straight legs; bend your knees.
    "hanging_knee_raise" to dataset("Hanging_Leg_Raise"),
    "plank" to dataset("Plank"),
    // Lower A
    "back_squat" to dataset("Barbell_Squat"),
    "romanian_deadlift" to dataset("Romanian_Deadlift"),
    "bulgarian_split_squat" to dataset("Split_Squat_with_Dumbbells"),
    "lying_leg_curl" to dataset("Lying_Leg_Curls"),
    "standing_calf_raise" to dataset("Standing_Calf_Raises"),
    "dead_bug" to dataset("Dead_Bug"),
    "pallof_press" to dataset("Pallof_Press"),
    // Upper B
    "pull_up" to dataset("Pullups"),
    "incline_db_press" to dataset("Incline_Dumbbell_Press"),
    "one_arm_db_row" to dataset("One-Arm_Dumbbell_Row"),
    // Closest match: seated between two low pulleys.
    "cable_lateral_raise" to dataset("Cable_Seated_Lateral_Raise"),
    "reverse_fly" to dataset("Reverse_Flyes"),
    "hammer_curl" to dataset("Hammer_Curls"),
    "overhead_triceps_extension" to dataset("Standing_Dumbbell_Triceps_Extension"),
    "cable_crunch" to dataset("Cable_Crunch"),
    "side_plank" to dataset("Side_Bridge"),
    // Lower B
    "deadlift" to dataset("Trap_Bar_Deadlift"),
    "leg_press" to dataset("Leg_Press"),
    "hip_thrust" to dataset("Barbell_Hip_Thrust"),
    "leg_extension" to dataset("Leg_Extensions"),
    "seated_calf_raise" to dataset("Seated_Calf_Raise"),
    "ab_wheel" to dataset("Ab_Roller"),
    "hollow_hold" to figure(FigureKind.HOLLOW_HOLD),
    // Posture routine
    "cat_cow" to dataset("Cat_Stretch"),
    "thoracic_extension" to figure(FigureKind.THORACIC_EXTENSION),
    "open_book" to figure(FigureKind.OPEN_BOOK),
    "chin_tuck" to figure(FigureKind.CHIN_TUCK),
    "wall_slide" to figure(FigureKind.WALL_SLIDE),
    "band_pull_apart" to dataset("Band_Pull_Apart"),
    "hip_flexor_stretch" to dataset("Kneeling_Hip_Flexor"),
    "glute_bridge" to dataset("Butt_Lift_Bridge"),
    // Pelvic floor
    "pelvic_floor" to figure(FigureKind.PELVIC),
    // Backups (see Program.alternatives)
    "db_bench_press" to dataset("Dumbbell_Bench_Press"),
    "machine_chest_press" to dataset("Leverage_Chest_Press"),
    "seated_cable_row" to dataset("Seated_Cable_Rows"),
    "machine_shoulder_press" to dataset("Leverage_Shoulder_Press"),
    "close_grip_pulldown" to dataset("Close-Grip_Front_Lat_Pulldown"),
    "cable_rear_delt_fly" to dataset("Cable_Rear_Delt_Fly"),
    "barbell_curl" to dataset("Barbell_Curl"),
    "cable_curl" to dataset("Standing_Biceps_Cable_Curl"),
    "rope_pushdown" to dataset("Triceps_Pushdown_-_Rope_Attachment"),
    "hack_squat" to dataset("Hack_Squat"),
    "smith_squat" to dataset("Smith_Machine_Squat"),
    // Shown with a kettlebell; a dumbbell held vertically works the same.
    "goblet_squat" to dataset("Goblet_Squat"),
    "db_romanian_deadlift" to dataset("Stiff-Legged_Dumbbell_Deadlift"),
    "cable_pull_through" to dataset("Pull_Through"),
    "db_lunge" to dataset("Dumbbell_Lunges"),
    "seated_leg_curl" to dataset("Seated_Leg_Curl"),
    "leg_press_calf_raise" to dataset("Calf_Press_On_The_Leg_Press_Machine"),
    "incline_barbell_press" to dataset("Barbell_Incline_Bench_Press_-_Medium_Grip"),
    "machine_incline_press" to dataset("Leverage_Incline_Chest_Press"),
    "db_lateral_raise" to dataset("Side_Lateral_Raise"),
    "skullcrusher" to dataset("EZ-Bar_Skullcrusher"),
    "conventional_deadlift" to dataset("Barbell_Deadlift"),
    "barbell_glute_bridge" to dataset("Barbell_Glute_Bridge"),
)
