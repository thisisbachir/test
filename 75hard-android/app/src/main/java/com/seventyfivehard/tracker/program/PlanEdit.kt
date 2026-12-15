package com.seventyfivehard.tracker.program

import com.seventyfivehard.tracker.data.CustomExercise
import com.seventyfivehard.tracker.data.Routine
import com.seventyfivehard.tracker.data.RoutineItem
import com.seventyfivehard.tracker.data.ScheduleMode
import com.seventyfivehard.tracker.data.TrainingPlan
import java.time.DayOfWeek

/** Pure edits on a plan and its routines. The view model stores the result. */
object PlanEdit {
    fun routine(p: TrainingPlan, id: String, f: (Routine) -> Routine): TrainingPlan =
        p.copy(routines = p.routines.map { if (it.id == id) f(it) else it })

    /** A new empty routine; returns the plan and the new id. */
    fun addRoutine(p: TrainingPlan, name: String): Pair<TrainingPlan, String> {
        val id = Plans.newRoutineId(p)
        val plan = p.copy(
            routines = p.routines + Routine(id, name.trim().ifBlank { "Routine ${p.routines.size + 1}" }),
            rotation = if (p.mode == ScheduleMode.ROTATION) p.rotation + id else p.rotation,
        )
        return plan to id
    }

    fun duplicate(p: TrainingPlan, id: String): Pair<TrainingPlan, String> {
        val src = p.routines.firstOrNull { it.id == id } ?: return p to id
        val newId = Plans.newRoutineId(p)
        val i = p.routines.indexOf(src)
        val copy = src.copy(id = newId, name = src.name + " (copy)")
        return p.copy(routines = p.routines.take(i + 1) + copy + p.routines.drop(i + 1)) to newId
    }

    /** Removes a routine; days that used it become rest. Past workouts keep their own name. */
    fun delete(p: TrainingPlan, id: String): TrainingPlan = p.copy(
        routines = p.routines.filter { it.id != id },
        week = p.week.mapValues { (_, v) -> if (v == id) Plans.REST else v },
        rotation = p.rotation.filter { it != id },
    )

    fun moveRoutine(p: TrainingPlan, id: String, delta: Int): TrainingPlan =
        p.copy(routines = move(p.routines, p.routines.indexOfFirst { it.id == id }, delta))

    fun setDay(p: TrainingPlan, day: DayOfWeek, value: String): TrainingPlan = p.copy(week = p.week + (day.name to value))

    fun setMode(p: TrainingPlan, mode: ScheduleMode): TrainingPlan = when {
        mode == p.mode -> p
        // First switch to a rotation: the weekly order of routines, or all of them.
        mode == ScheduleMode.ROTATION && p.rotation.isEmpty() -> {
            val ids = DayOfWeek.entries.mapNotNull { d -> p.week[d.name]?.takeIf { v -> p.routines.any { it.id == v } } }.distinct()
            p.copy(mode = mode, rotation = ids.ifEmpty { p.routines.map { it.id } },
                daysPerWeek = ids.size.takeIf { it > 0 } ?: p.daysPerWeek)
        }
        mode == ScheduleMode.WEEKLY && p.week.isEmpty() -> {
            // Spread the rotation over Monday, Wednesday, Friday, then the other days.
            val slots = listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY,
                DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
            val ids = p.rotation.ifEmpty { p.routines.map { it.id } }
            val week = DayOfWeek.entries.associate { it.name to Plans.REST } +
                slots.zip(ids.take(slots.size)).associate { (d, id) -> d.name to id }
            p.copy(mode = mode, week = week)
        }
        else -> p.copy(mode = mode)
    }

    /** The routine prescription for an exercise picked from the library. */
    fun defaultItem(id: String, customs: List<CustomExercise> = emptyList()): RoutineItem {
        val e = Library.entry(id, customs)
        val seconds = e?.unit == RepUnit.SECONDS
        return when {
            seconds -> RoutineItem(id, sets = 3, repsMin = 30, repsMax = 45, restSec = 45, seconds = true)
            e?.category == "stretching" -> RoutineItem(id, sets = 2, repsMin = 30, repsMax = 30, restSec = 15, seconds = true)
            e?.barbell == true -> RoutineItem(id, sets = 3, repsMin = 6, repsMax = 8, restSec = 150)
            e?.lift == Lift.BODYWEIGHT -> RoutineItem(id, sets = 3, repsMin = 10, repsMax = 15, restSec = 60)
            else -> RoutineItem(id, sets = 3, repsMin = 8, repsMax = 12, restSec = 90)
        }
    }

    /** Adds exercises at the end, skipping any already in the routine. */
    fun addItems(r: Routine, ids: List<String>, customs: List<CustomExercise> = emptyList()): Routine {
        val have = r.items.map { it.exerciseId }.toMutableSet()
        val add = ids.filter { have.add(it) }.map { defaultItem(it, customs) }
        return r.copy(items = r.items + add)
    }

    fun removeItem(r: Routine, index: Int): Routine {
        if (index !in r.items.indices) return r
        val items = r.items.toMutableList().apply { removeAt(index) }
        return r.copy(items = fixSupersets(items))
    }

    fun moveItem(r: Routine, index: Int, delta: Int): Routine = r.copy(items = fixSupersets(move(r.items, index, delta)))

    fun updateItem(r: Routine, index: Int, f: (RoutineItem) -> RoutineItem): Routine =
        r.copy(items = fixSupersets(r.items.mapIndexed { i, it -> if (i == index) f(it) else it }))

    /** The last exercise can't be in a superset with nothing. */
    private fun fixSupersets(items: List<RoutineItem>): List<RoutineItem> =
        items.mapIndexed { i, it -> if (i == items.lastIndex && it.supersetWithNext) it.copy(supersetWithNext = false) else it }

    private fun <T> move(list: List<T>, index: Int, delta: Int): List<T> {
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return list
        return list.toMutableList().apply { add(to, removeAt(index)) }
    }

    /** A new id for your own exercise, never clashing with the library. */
    fun customId(name: String, taken: (String) -> Boolean): String {
        val base = "custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "exercise" }.take(32)
        var id = base
        var n = 2
        while (taken(id)) id = base + "_" + n++
        return id
    }
}
