package com.seventyfivehard.tracker.program

import com.seventyfivehard.tracker.data.Routine
import com.seventyfivehard.tracker.data.RoutineItem
import com.seventyfivehard.tracker.data.ScheduleMode
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.data.TrainingPlan
import java.time.DayOfWeek

/** A routine ready to train: its exercises resolved from the library. */
data class ResolvedRoutine(val id: String, val name: String, val focus: String, val exercises: List<Exercise>) {
    val title: String get() = name
}

/**
 * Training plans: the built-in BaxMax 12-week plan (the original program, same routine ids so
 * history lines up), starter plans to copy, and turning a routine into exercises.
 */
object Plans {
    const val POSTURE = "POSTURE"
    const val REST = "REST"

    private fun item(ex: Exercise) = RoutineItem(
        exerciseId = ex.id, sets = ex.sets, repsMin = ex.repsMin, repsMax = ex.repsMax, restSec = ex.restSec,
        seconds = ex.unit == RepUnit.SECONDS, perSide = ex.perSide, supersetWithNext = ex.supersetWithNext, cue = ex.cue,
        alternatives = Program.alternatives[ex.id].orEmpty().map { it.id },
    )

    /** The original program as a plan. The abs circuit becomes a superset: A then B, rest, 3 rounds. */
    val baxmax: TrainingPlan by lazy {
        TrainingPlan(
            name = "BaxMax 12-week Upper/Lower",
            routines = SessionDay.entries.map { day ->
                val s = Program.sessions.getValue(day)
                val abs = listOf(
                    item(s.abs.a).copy(sets = s.abs.rounds, restSec = 0, supersetWithNext = true),
                    item(s.abs.b).copy(sets = s.abs.rounds, restSec = s.abs.restSec),
                )
                Routine(day.name, day.title, day.focus, s.exercises.map(::item) + abs)
            },
            week = Program.weekly.map { (dow, p) ->
                dow.name to when (p) {
                    is PlanDay.Gym -> p.routine
                    PlanDay.FootballOrPosture -> POSTURE
                    PlanDay.RestOrWalk -> REST
                }
            }.toMap(),
            weeks = Program.WEEKS,
            deloadWeek = Program.DELOAD_WEEK,
        )
    }

    private fun r(id: String, sets: Int, min: Int, max: Int, rest: Int, superset: Boolean = false, seconds: Boolean = false, perSide: Boolean = false) =
        RoutineItem(id, sets, min, max, rest, seconds = seconds, perSide = perSide, supersetWithNext = superset)

    private fun weekOf(vararg days: Pair<DayOfWeek, String>): Map<String, String> =
        DayOfWeek.entries.associate { d -> d.name to (days.firstOrNull { it.first == d }?.second ?: REST) }

    /** Plans you can start from. Picking one copies it; edit anything after. */
    val starters: List<TrainingPlan> by lazy {
        listOf(
            baxmax,
            TrainingPlan(
                name = "Push / Pull / Legs (6 days)",
                routines = listOf(
                    Routine("PUSH", "Push", "Chest, shoulders, triceps", listOf(
                        r("bench_press", 4, 6, 8, 150), r("Standing_Military_Press", 3, 6, 8, 120), r("incline_db_press", 3, 8, 10, 90),
                        r("cable_lateral_raise", 3, 12, 15, 60), r("triceps_pushdown", 3, 10, 12, 60),
                    )),
                    Routine("PULL", "Pull", "Back, rear delts, biceps", listOf(
                        r("pull_up", 4, 6, 10, 120), r("Bent_Over_Barbell_Row", 3, 6, 8, 120), r("lat_pulldown", 3, 10, 12, 90),
                        r("face_pull", 3, 15, 15, 60), r("db_curl", 3, 10, 12, 60),
                    )),
                    Routine("LEGS", "Legs", "Quads, hamstrings, calves", listOf(
                        r("back_squat", 4, 6, 8, 150), r("romanian_deadlift", 3, 8, 10, 120), r("leg_press", 3, 10, 12, 90),
                        r("lying_leg_curl", 3, 10, 12, 60), r("standing_calf_raise", 3, 12, 15, 60), r("plank", 3, 30, 60, 45, seconds = true),
                    )),
                ),
                mode = ScheduleMode.ROTATION,
                rotation = listOf("PUSH", "PULL", "LEGS"),
                daysPerWeek = 6,
            ),
            TrainingPlan(
                name = "Upper / Lower (4 days)",
                routines = listOf(
                    Routine("UPPER_1", "Upper 1", "Strength", listOf(
                        r("bench_press", 4, 5, 8, 150), r("Bent_Over_Barbell_Row", 4, 6, 8, 120), r("db_shoulder_press", 3, 8, 10, 90),
                        r("lat_pulldown", 3, 10, 12, 90), r("db_curl", 2, 10, 12, 0, superset = true), r("triceps_pushdown", 2, 10, 12, 60),
                    )),
                    Routine("LOWER_1", "Lower 1", "Squat", listOf(
                        r("back_squat", 4, 5, 8, 150), r("romanian_deadlift", 3, 8, 10, 120), r("bulgarian_split_squat", 3, 8, 10, 90, perSide = true),
                        r("standing_calf_raise", 3, 12, 15, 60), r("hanging_knee_raise", 3, 10, 15, 45),
                    )),
                    Routine("UPPER_2", "Upper 2", "Volume", listOf(
                        r("incline_db_press", 4, 8, 12, 90), r("pull_up", 4, 6, 10, 120), r("cable_lateral_raise", 3, 12, 15, 60),
                        r("seated_cable_row", 3, 10, 12, 90), r("face_pull", 3, 15, 15, 60), r("hammer_curl", 2, 12, 12, 60),
                    )),
                    Routine("LOWER_2", "Lower 2", "Hinge", listOf(
                        r("deadlift", 3, 5, 5, 180), r("leg_press", 3, 10, 12, 120), r("hip_thrust", 3, 8, 10, 90),
                        r("lying_leg_curl", 3, 10, 12, 60), r("seated_calf_raise", 3, 15, 15, 60), r("cable_crunch", 3, 12, 15, 45),
                    )),
                ),
                week = weekOf(DayOfWeek.MONDAY to "UPPER_1", DayOfWeek.TUESDAY to "LOWER_1", DayOfWeek.THURSDAY to "UPPER_2",
                    DayOfWeek.FRIDAY to "LOWER_2", DayOfWeek.WEDNESDAY to POSTURE),
            ),
            TrainingPlan(
                name = "Full Body (3 days)",
                routines = listOf(
                    Routine("FULL_A", "Full Body A", "Squat and press", listOf(
                        r("back_squat", 3, 6, 8, 150), r("bench_press", 3, 6, 8, 150), r("chest_supported_row", 3, 8, 10, 90),
                        r("lying_leg_curl", 2, 10, 12, 60), r("plank", 3, 30, 60, 45, seconds = true),
                    )),
                    Routine("FULL_B", "Full Body B", "Hinge and pull", listOf(
                        r("romanian_deadlift", 3, 8, 10, 120), r("pull_up", 3, 6, 10, 120), r("db_shoulder_press", 3, 8, 10, 90),
                        r("leg_press", 3, 10, 12, 90), r("hanging_knee_raise", 3, 10, 15, 45),
                    )),
                ),
                mode = ScheduleMode.ROTATION,
                rotation = listOf("FULL_A", "FULL_B"),
            ),
            TrainingPlan(
                name = "5×5 Strength (3 days)",
                routines = listOf(
                    Routine("FIVE_A", "Workout A", "Squat, bench, row", listOf(
                        r("back_squat", 5, 5, 5, 180), r("bench_press", 5, 5, 5, 180), r("Bent_Over_Barbell_Row", 5, 5, 5, 150),
                    )),
                    Routine("FIVE_B", "Workout B", "Squat, press, deadlift", listOf(
                        r("back_squat", 5, 5, 5, 180), r("Standing_Military_Press", 5, 5, 5, 180), r("conventional_deadlift", 1, 5, 5, 180),
                    )),
                ),
                mode = ScheduleMode.ROTATION,
                rotation = listOf("FIVE_A", "FIVE_B"),
            ),
        )
    }

    fun active(t: TrainingData): TrainingPlan = t.plan ?: baxmax

    fun routine(t: TrainingData, id: String): Routine? = active(t).routines.firstOrNull { it.id == id }

    /** A name for any routine id, even one that's since been deleted or came from another plan. */
    fun routineName(t: TrainingData, id: String, stored: String? = null): String =
        routine(t, id)?.name ?: stored ?: starters.firstNotNullOfOrNull { p -> p.routines.firstOrNull { it.id == id }?.name }
            ?: id.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

    fun prettify(id: String) = id.replace('_', ' ').replace(" - ", " ").trim()

    /** A routine item as an exercise to train. Unknown ids still work, with a name made from the id. */
    fun exercise(t: TrainingData, item: RoutineItem): Exercise {
        val e = Library.entry(item.exerciseId, t.customExercises)
        return Exercise(
            id = item.exerciseId,
            name = e?.name ?: prettify(item.exerciseId),
            sets = item.sets.coerceAtLeast(1),
            repsMin = item.repsMin,
            repsMax = maxOf(item.repsMin, item.repsMax),
            restSec = item.restSec,
            lift = e?.lift ?: Lift.UPPER,
            unit = if (item.seconds) RepUnit.SECONDS else (e?.unit ?: RepUnit.REPS),
            perSide = item.perSide,
            supersetWithNext = item.supersetWithNext,
            cue = item.cue,
            barbell = e?.barbell ?: false,
        )
    }

    fun resolve(t: TrainingData, routine: Routine): ResolvedRoutine =
        ResolvedRoutine(routine.id, routine.name, routine.focus, routine.items.map { exercise(t, it) })

    fun resolve(t: TrainingData, id: String): ResolvedRoutine? = routine(t, id)?.let { resolve(t, it) }

    /** The routine item behind a slot of a routine (for its backups and prescription). */
    fun item(t: TrainingData, routineId: String?, slot: String): RoutineItem? =
        routineId?.let { routine(t, it) }?.items?.firstOrNull { it.exerciseId == slot }
            ?: active(t).routines.flatMap { it.items }.firstOrNull { it.exerciseId == slot }

    /**
     * Backups for a slot: the routine's own list, the BaxMax hand-picked ones, then library exercises
     * with the same main muscle (strength moves with pictures), up to [limit].
     */
    fun alternatives(t: TrainingData, routineId: String?, slot: String, limit: Int = 6): List<String> {
        val own = item(t, routineId, slot)?.alternatives.orEmpty()
        val curated = Program.alternatives[slot].orEmpty().map { it.id }
        val main = Library.work(slot, t.customExercises)?.primary?.firstOrNull()
        val byMuscle = if (main == null) emptyList() else Library.all(t.customExercises)
            .filter { it.id != slot && it.category == "strength" && it.primary.firstOrNull() == main && Library.media(it.id) != null }
            .sortedWith(compareBy({ !it.curated }, { it.name.length }))
            .map { it.id }
        return (own + curated + byMuscle).distinct().filter { it != slot }.take(limit)
    }

    /** Ids that are safe for a new routine. */
    fun newRoutineId(plan: TrainingPlan): String {
        var n = plan.routines.size + 1
        while (plan.routines.any { it.id == "R$n" }) n++
        return "R$n"
    }
}
