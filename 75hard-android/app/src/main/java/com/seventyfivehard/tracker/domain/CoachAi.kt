package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.CustomExercise
import com.seventyfivehard.tracker.data.RoutineItem
import com.seventyfivehard.tracker.program.Library

/** A routine change the AI coach proposed, matched to a library exercise. Applied only when you tap it. */
data class ProposedAdd(val routineId: String, val exerciseId: String, val exerciseName: String, val asked: String, val item: RoutineItem)

object CoachAi {
    private val addLine = Regex("""(?im)^\s*ADD:\s*([^|\n]+)\|([^|\n]+)\|\s*(\d+)\s*\|\s*([0-9]+)\s*(?:-\s*([0-9]+))?\s*(s|sec|seconds)?\s*$""")

    /** The reply without the machine-readable ADD lines. */
    fun display(reply: String): String = reply.lines().filterNot { addLine.matches(it) || it.trim().startsWith("ADD:", true) }
        .joinToString("\n").trim()

    /** ADD lines matched to routines of the plan and exercises in the library. Unknown ones are skipped. */
    fun proposals(reply: String, routineIds: Set<String>, customs: List<CustomExercise> = emptyList()): List<ProposedAdd> =
        addLine.findAll(reply).mapNotNull { m ->
            val routine = m.groupValues[1].trim().removePrefix("id ").trim()
            if (routine !in routineIds) return@mapNotNull null
            val name = m.groupValues[2].trim()
            val entry = Library.search(name, null, null, customs, limit = 1).firstOrNull()
                ?: Library.search(name.split(' ').filter { it.length > 2 }.take(2).joinToString(" "), null, null, customs, limit = 1).firstOrNull()
                ?: return@mapNotNull null
            val sets = m.groupValues[3].toInt().coerceIn(1, 10)
            val lo = m.groupValues[4].toInt()
            val hi = m.groupValues[5].toIntOrNull() ?: lo
            val seconds = m.groupValues[6].isNotEmpty()
            ProposedAdd(routine, entry.id, entry.name, name,
                RoutineItem(entry.id, sets = sets, repsMin = minOf(lo, hi), repsMax = maxOf(lo, hi), restSec = if (seconds) 45 else 90, seconds = seconds))
        }.distinctBy { it.routineId to it.exerciseId }.toList()
}
