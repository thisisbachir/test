package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.CustomExercise
import com.seventyfivehard.tracker.data.RoutineItem
import com.seventyfivehard.tracker.program.Library

/** A routine change the AI coach proposed, matched to a library exercise. Applied only when you tap it. */
data class ProposedAdd(val routineId: String, val exerciseId: String, val exerciseName: String, val asked: String, val item: RoutineItem)

/** Daily targets the coach proposed. */
data class ProposedTargets(val kcal: Int, val protein: Int, val carbs: Int, val fat: Int)

object CoachAi {
    private val targetsLine = Regex("""(?im)^\s*\**TARGETS:?\**\s*:?\s*(\d{3,5})\s*(?:kcal)?\s*\|\s*(\d{2,3})\s*g?\s*\|\s*(\d{1,3})\s*g?\s*\|\s*(\d{1,3})\s*g?\s*$""")

    /** The TARGETS line, if it adds up (macros within 12% of the calories) and is in a sane range. */
    fun targets(reply: String): ProposedTargets? {
        val m = targetsLine.findAll(reply).lastOrNull() ?: return null
        val (k, p, c, f) = m.destructured
        val t = ProposedTargets(k.toInt(), p.toInt(), c.toInt(), f.toInt())
        if (t.kcal !in 1200..5000 || t.protein !in 40..300) return null
        val fromMacros = t.protein * 4 + t.carbs * 4 + t.fat * 9
        return if (kotlin.math.abs(fromMacros - t.kcal) <= t.kcal * 0.12) t else null
    }

    private val addLine = Regex("""(?im)^\s*ADD:\s*([^|\n]+)\|([^|\n]+)\|\s*(\d+)\s*\|\s*([0-9]+)\s*(?:-\s*([0-9]+))?\s*(s|sec|seconds)?\s*$""")

    /** The reply without the machine-readable ADD lines. */
    fun display(reply: String): String = reply.lines().filterNot {
        addLine.matches(it) || it.trim().startsWith("ADD:", true) || targetsLine.matches(it)
    }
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
