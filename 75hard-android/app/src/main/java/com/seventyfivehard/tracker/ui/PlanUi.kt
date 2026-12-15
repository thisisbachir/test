package com.seventyfivehard.tracker.ui

import com.seventyfivehard.tracker.data.RoutineItem
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.program.Exercise
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Plans

/** Any library exercise with a default prescription, for names, units and pictures. */
fun libraryExercise(t: TrainingData, id: String): Exercise = Plans.exercise(t, RoutineItem(id))

/** A routine name short enough for the week strip. */
fun shortRoutineName(name: String): String = name
    .replace("Upper ", "Up ").replace("Lower ", "Lo ").replace("Full Body ", "FB ").replace("Workout ", "")
    .let { if (it.length > 7) it.take(6) + "…" else it }

fun planLabel(t: TrainingData, plan: PlanDay): String = when (plan) {
    is PlanDay.Gym -> Plans.routineName(t, plan.routine)
    PlanDay.FootballOrPosture -> "posture or football"
    PlanDay.RestOrWalk -> "rest"
}

/** Rough workout length: sets × (40 s of work + rest), plus 10 minutes for warming up. */
fun estimateMinutes(r: com.seventyfivehard.tracker.program.ResolvedRoutine): Int {
    var sec = 600
    r.exercises.forEachIndexed { i, ex ->
        val rest = if (ex.supersetWithNext) 15 else ex.restSec
        sec += ex.sets * (40 + rest)
    }
    return ((sec + 299) / 300) * 5
}
