package com.seventyfivehard.tracker.program

import com.seventyfivehard.tracker.data.ScheduleMode
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.domain.Training
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class PlanEditTest {
    private val base = Plans.baxmax

    @Test fun addDuplicateDeleteRoutines() {
        val (p1, id) = PlanEdit.addRoutine(base, "Arms")
        assertEquals("R5", id)
        assertEquals("Arms", p1.routines.last().name)
        val (p2, copy) = PlanEdit.duplicate(p1, "UPPER_A")
        assertEquals(copy, p2.routines[1].id)
        assertEquals("Upper A (copy)", p2.routines[1].name)
        assertEquals(p2.routines[0].items, p2.routines[1].items)
        val p3 = PlanEdit.delete(p2, "UPPER_A")
        assertTrue(p3.routines.none { it.id == "UPPER_A" })
        assertEquals(Plans.REST, p3.week[DayOfWeek.MONDAY.name])
    }

    @Test fun itemsNoDuplicatesAndSupersetsStayValid() {
        val r = base.routines.first()
        val added = PlanEdit.addItems(r, listOf("bench_press", "side_plank", "side_plank"))
        // bench_press is already in Upper A; side plank only once.
        assertEquals(r.items.size + 1, added.items.size)
        val plank = added.items.last()
        assertTrue(plank.seconds)
        // Removing the last item clears the superset on the new last one.
        val abs = PlanEdit.removeItem(r, r.items.lastIndex)
        assertFalse(abs.items.last().supersetWithNext)
        // Moving an item up then down gives back the same order.
        val moved = PlanEdit.moveItem(PlanEdit.moveItem(r, 2, -1), 1, 1)
        assertEquals(r.items, moved.items)
        // Out of range moves do nothing.
        assertEquals(r.items, PlanEdit.moveItem(r, 0, -1).items)
    }

    @Test fun switchingScheduleModes() {
        val rot = PlanEdit.setMode(base, ScheduleMode.ROTATION)
        assertEquals(listOf("UPPER_A", "LOWER_A", "UPPER_B", "LOWER_B"), rot.rotation)
        assertEquals(4, rot.daysPerWeek)
        val ppl = Plans.starters[1]
        val weekly = PlanEdit.setMode(ppl, ScheduleMode.WEEKLY)
        assertEquals("PUSH", weekly.week[DayOfWeek.MONDAY.name])
        assertEquals("PULL", weekly.week[DayOfWeek.WEDNESDAY.name])
        assertEquals("LEGS", weekly.week[DayOfWeek.FRIDAY.name])
        assertEquals(Plans.REST, weekly.week[DayOfWeek.SUNDAY.name])
    }

    @Test fun editedPlanDrivesNewSessions() {
        val (p, id) = PlanEdit.addRoutine(base, "Arms")
        val plan = PlanEdit.routine(p, id) { PlanEdit.addItems(it, listOf("db_curl", "triceps_pushdown")) }
        val t = TrainingData(plan = PlanEdit.setDay(plan, DayOfWeek.SATURDAY, id))
        val saturday = LocalDate.of(2026, 12, 19)
        assertEquals(id, Training.gymDay(t, saturday, saturday))
        val s = Training.newSession(1, saturday, id, 2, t)
        assertEquals(listOf("db_curl", "triceps_pushdown"), s.exercises.map { it.exerciseId })
        assertEquals("Arms", s.name)
        assertEquals(5, Training.sessionsPerWeek(t))
        // Deleted routines keep their name in history.
        val gone = t.copy(plan = PlanEdit.delete(t.plan!!, id), sessions = listOf(s.copy(finished = true)))
        assertEquals("Arms", Plans.routineName(gone, id, s.name))
        assertNull(Training.gymDay(gone, saturday, saturday))
    }

    @Test fun customIdsAndDefaults() {
        val taken = setOf("custom_chest_press")
        assertEquals("custom_chest_press_2", PlanEdit.customId("Chest press!") { it in taken })
        assertEquals("custom_exercise", PlanEdit.customId("  ") { false })
        assertEquals(150, PlanEdit.defaultItem("back_squat").restSec)
        val c = com.seventyfivehard.tracker.data.CustomExercise("custom_x", "X hold", listOf("ABS"), "body only", seconds = true, bodyweight = true)
        assertTrue(PlanEdit.defaultItem("custom_x", listOf(c)).seconds)
        assertEquals(Muscle.ABS, Library.work("custom_x", listOf(c))?.primary?.first())
    }

    @Test fun rotationWeekGoal() {
        val t = TrainingData(plan = Plans.starters[1])
        assertEquals(6, Training.sessionsPerWeek(t))
        assertEquals(4, Training.sessionsPerWeek(TrainingData()))
        val unused: WorkoutSession? = null
        assertNull(unused)
    }

    @Test fun datasetEntriesMapMusclesAndUnits() {
        val e = Library.datasetEntry("Plank", "Plank", "strength", "body only", listOf("abdominals"), listOf("lower back", "abdominals"))
        assertEquals(RepUnit.SECONDS, e.unit)
        assertEquals(listOf(Muscle.ABS), e.primary)
        assertEquals(listOf(Muscle.LOWER_BACK), e.secondary)
        val clean = Library.datasetEntry("Hang_Clean", "Hang Clean", "olympic weightlifting", "barbell", listOf("hamstrings"), emptyList())
        assertEquals(RepUnit.REPS, clean.unit)
        assertTrue(clean.barbell)
        assertEquals(Lift.HEAVY_LOWER, clean.lift)
    }
}
