package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.ExerciseLog
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.program.FigureKind
import com.seventyfivehard.tracker.program.Media
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Program
import com.seventyfivehard.tracker.program.SessionDay
import com.seventyfivehard.tracker.program.mediaMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TrainingTest {
    private val t = TrainingData()
    private val dec7 = LocalDate.of(2026, 12, 7)

    @Test fun todayIsWeek1UpperA() {
        assertEquals(1, Training.week(t, dec7))
        assertEquals(SessionDay.UPPER_A, Training.gymDay(dec7))
        assertEquals(PlanDay.FootballOrPosture, Training.plan(dec7.plusDays(1)))
        assertEquals(SessionDay.LOWER_A, Training.gymDay(dec7.plusDays(2)))
        assertEquals(SessionDay.UPPER_B, Training.gymDay(dec7.plusDays(4)))
        assertEquals(PlanDay.RestOrWalk, Training.plan(dec7.plusDays(5)))
        assertEquals(SessionDay.LOWER_B, Training.gymDay(dec7.plusDays(6)))
        assertEquals(1, Training.week(t, dec7.plusDays(6)))
        assertEquals(2, Training.week(t, dec7.plusDays(7)))
        assertEquals(0, Training.week(t, dec7.minusDays(1)))
    }

    @Test fun deloadIsWeek7() {
        val jan18 = LocalDate.of(2027, 1, 18)
        assertEquals(7, Training.week(t, jan18))
        assertTrue(Training.isDeload(7))
        assertFalse(Training.isDeload(6))
        assertEquals(12, Training.week(t, LocalDate.of(2027, 2, 28)))
        val s = Training.newSession(1, jan18, SessionDay.UPPER_A, 7)
        assertTrue(s.deload)
        assertEquals(2, s.exercises.first { it.exerciseId == "bench_press" }.sets.size) // 4 → 2
        assertEquals(2, s.exercises.first { it.exerciseId == "db_shoulder_press" }.sets.size) // 3 → 2
        assertEquals(1, s.exercises.first { it.exerciseId == "dead_hang" }.sets.size)
    }

    @Test fun startDateIsEditable() {
        val later = t.copy(programStart = "2027-01-04")
        assertEquals(1, Training.week(later, LocalDate.of(2027, 1, 4)))
        assertEquals(-3, Training.week(later, dec7))
    }

    @Test fun pelvicDoseFollowsTheWeek() {
        assertEquals(5, Training.pelvicDose(1).holdSec)
        assertEquals("Lying down", Training.pelvicDose(3).position)
        assertEquals(8, Training.pelvicDose(4).holdSec)
        assertEquals(20, Training.pelvicDose(7).quickFlicks)
        val last = Training.pelvicDose(12)
        assertEquals(3, last.longHolds)
        assertEquals(8, last.reverseSec)
        assertEquals(Training.pelvicDose(1), Training.pelvicDose(0))
    }

    private fun session(id: Long, date: String, bench: List<Pair<Double, Int>>, deload: Boolean = false) =
        WorkoutSession(id, date, "UPPER_A", 1, deload, listOf(ExerciseLog("bench_press", bench.map { SetLog(it.first, it.second, true) })), finished = true)

    private val bench = Program.exercise("bench_press")!!
    private val squat = Program.exercise("back_squat")!!

    @Test fun placeholdersShowLastSession() {
        val data = TrainingData(sessions = listOf(session(1, "2026-12-07", listOf(60.0 to 8, 60.0 to 7, 60.0 to 6, 60.0 to 6))))
        val next = Training.newSession(2, LocalDate.of(2026, 12, 14), SessionDay.UPPER_A, 2)
        val ph = Training.placeholders(data, bench, next)
        assertEquals(4, ph.size)
        assertEquals(60.0, ph[0]!!.kg!!, 0.0)
        assertEquals(7, ph[1]!!.reps)
        // Deload: 60% of the last normal weight, rounded to 2.5.
        val deload = Training.newSession(3, LocalDate.of(2027, 1, 18), SessionDay.UPPER_A, 7)
        assertEquals(35.0, Training.placeholders(data, bench, deload)[0]!!.kg!!, 0.0)
    }

    @Test fun addWeightWhenEverySetTopsOut() {
        val data = TrainingData(sessions = listOf(session(1, "2026-12-07", List(4) { 60.0 to 8 })))
        assertEquals(Hint.AddWeight(2.5, 62.5), Training.hint(data, bench))
        val notYet = TrainingData(sessions = listOf(session(1, "2026-12-07", listOf(60.0 to 8, 60.0 to 8, 60.0 to 8, 60.0 to 7))))
        assertNull(Training.hint(notYet, bench))
        assertEquals(5.0, squat.increment, 0.0)
    }

    @Test fun dropTenPercentAfterThreeStalledSessions() {
        val stalled = TrainingData(sessions = listOf(
            session(1, "2026-12-07", List(4) { 80.0 to 6 }),
            session(2, "2026-12-14", List(4) { 80.0 to 6 }),
            session(3, "2026-12-21", List(4) { 80.0 to 6 }),
        ))
        assertEquals(Hint.DropWeight(72.5), Training.hint(stalled, bench))
        val improving = TrainingData(sessions = listOf(
            session(1, "2026-12-07", List(4) { 80.0 to 6 }),
            session(2, "2026-12-14", List(4) { 80.0 to 6 }),
            session(3, "2026-12-21", List(4) { 80.0 to 7 }),
        ))
        assertNull(Training.hint(improving, bench))
    }

    @Test fun personalRecordsAreMarked() {
        val data = TrainingData(sessions = listOf(
            session(1, "2026-12-07", listOf(60.0 to 8)),
            session(2, "2026-12-14", listOf(62.5 to 6)),
            session(3, "2026-12-21", listOf(62.5 to 6)),
            session(4, "2026-12-28", listOf(62.5 to 7)),
        ))
        assertEquals(listOf(false, true, false, true), Training.exerciseHistory(data, "bench_press").map { it.pr })
        assertEquals(1, Training.liftsUp(data, LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3)))
    }

    @Test fun everyExerciseHasMedia() {
        val ids = Program.allExercises.map { it.id } + Program.posture.map { it.id } + "pelvic_floor"
        val missing = ids.filter { it !in mediaMap }
        assertTrue("No media for $missing", missing.isEmpty())
        assertEquals(Media.Figure(FigureKind.DEAD_HANG), mediaMap["dead_hang"])
    }
}
