package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.ExerciseLog
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.program.FigureKind
import com.seventyfivehard.tracker.program.Media
import com.seventyfivehard.tracker.program.Cue
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Practices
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
        assertEquals("UPPER_A", Training.gymDay(t, dec7))
        assertEquals(PlanDay.FootballOrPosture, Training.plan(t, dec7.plusDays(1)))
        assertEquals("LOWER_A", Training.gymDay(t, dec7.plusDays(2)))
        assertEquals("UPPER_B", Training.gymDay(t, dec7.plusDays(4)))
        assertEquals(PlanDay.RestOrWalk, Training.plan(t, dec7.plusDays(5)))
        assertEquals("LOWER_B", Training.gymDay(t, dec7.plusDays(6)))
        assertEquals(1, Training.week(t, dec7.plusDays(6)))
        assertEquals(2, Training.week(t, dec7.plusDays(7)))
        assertEquals(0, Training.week(t, dec7.minusDays(1)))
    }

    @Test fun deloadIsWeek7() {
        val jan18 = LocalDate.of(2027, 1, 18)
        assertEquals(7, Training.week(t, jan18))
        assertTrue(Training.isDeload(t, 7))
        assertFalse(Training.isDeload(t, 6))
        assertEquals(12, Training.week(t, LocalDate.of(2027, 2, 28)))
        val s = Training.newSession(1, jan18, "UPPER_A", 7)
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
        val next = Training.newSession(2, LocalDate.of(2026, 12, 14), "UPPER_A", 2)
        val ph = Training.placeholders(data, bench, next)
        assertEquals(4, ph.size)
        assertEquals(60.0, ph[0]!!.kg!!, 0.0)
        assertEquals(7, ph[1]!!.reps)
        // Deload: 60% of the last normal weight, rounded to 2.5.
        val deload = Training.newSession(3, LocalDate.of(2027, 1, 18), "UPPER_A", 7)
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

    private fun benchSession(id: Long, date: String, vararg sets: Pair<Double, Int>) = WorkoutSession(
        id = id, date = date, day = SessionDay.UPPER_A.name, week = 1,
        exercises = listOf(
            ExerciseLog("bench_press", sets.map { (kg, reps) -> SetLog(kg, reps, done = true) } + SetLog()),
            ExerciseLog("dead_hang", listOf(SetLog(null, 40, done = true))),
        ),
    )

    @Test fun workoutStats() {
        val s = benchSession(1, "2026-12-07", 60.0 to 8, 60.0 to 7)
        assertEquals(60.0 * 15, Training.volume(s), 0.001)
        assertEquals(3, Training.doneSetCount(s))
        assertEquals(4, Training.totalSetCount(s))
        assertEquals("bench_press", Training.currentExercise(s))
        assertEquals(76.0, Training.e1rm(SetLog(60.0, 8))!!, 0.001)
        assertEquals(100.0, Training.e1rm(SetLog(100.0, 1))!!, 0.001)
        assertNull(Training.e1rm(SetLog(-20.0, 8)))
        assertNull(Training.minutes(s, 0))
        val timed = s.copy(startedAt = 1_000_000, finishedAt = 1_000_000 + 47 * 60_000L + 30_000)
        assertEquals(47, Training.minutes(timed, 0))
    }

    @Test fun recordsCompareWithEarlierSessionsOnly() {
        val first = benchSession(1, "2026-12-07", 60.0 to 8)
        val second = benchSession(2, "2026-12-14", 62.5 to 6)
        val third = benchSession(3, "2026-12-21", 60.0 to 8)
        val t2 = TrainingData(sessions = listOf(first, second, third))
        assertTrue(Training.records(t2, first).isEmpty()) // nothing earlier to beat
        val r = Training.records(t2, second).single()
        assertEquals("bench_press", r.exerciseId)
        assertEquals(62.5, r.best.kg!!, 0.0)
        assertEquals(60.0, r.previous!!.kg!!, 0.0)
        assertTrue(Training.records(t2, third).isEmpty())
    }

    @Test fun pelvicSetPhasesFollowTheDose() {
        val dose = Training.pelvicDose(1)
        val phases = Practices.pelvicSet(dose)
        assertEquals(Cue.READY, phases.first().cue)
        assertEquals(dose.slowHolds, phases.count { it.section == "Slow holds" && it.cue == Cue.SQUEEZE })
        assertEquals(dose.quickFlicks, phases.count { it.section == "Quick flicks" && it.cue == Cue.SQUEEZE })
        assertEquals(dose.reverseKegels, phases.count { it.cue == Cue.LET_GO })
        assertTrue(phases.all { it.hint.isNotBlank() && it.seconds > 0 })
    }

    @Test fun bookPracticesHaveTimersAndBuildUp() {
        assertEquals(9, Practices.pcReps(1))
        assertEquals(18, Practices.pcReps(5))
        assertEquals(36, Practices.pcReps(12))
        val pc = Practices.byId("pc_pullups")!!.phases(12)
        assertEquals(36, pc.count { it.cue == Cue.SQUEEZE })
        assertTrue(Practices.byId("control_practice")!!.phases(1).isEmpty())
        assertEquals(Practices.book.size, Practices.book.map { it.id }.toSet().size)
    }

    @Test fun aDayCanHoldAnotherWorkout() {
        val tue = dec7.plusDays(1) // posture day in the split
        assertEquals(PlanDay.FootballOrPosture, Training.plan(t, tue))
        val value = Training.planValue(t, PlanDay.Gym("UPPER_A"), tue)
        assertEquals("UPPER_A", value)
        val picked = t.copy(dayPlan = mapOf(tue.toString() to value!!))
        assertEquals("UPPER_A", Training.gymDay(picked, tue))
        assertEquals("UPPER_A", Training.gymDay(picked, dec7)) // other days untouched
        // Picking the split's own plan stores nothing.
        assertNull(Training.planValue(t, PlanDay.FootballOrPosture, tue))
        assertEquals(PlanDay.RestOrWalk, Training.plan(t.copy(dayPlan = mapOf(dec7.toString() to Training.PLAN_REST)), dec7))
        // Unknown values fall back to the split.
        assertEquals(Training.plan(t, dec7), Training.plan(t.copy(dayPlan = mapOf(dec7.toString() to "LEGS_C")), dec7))
    }

    @Test fun everyProgramExerciseIsOnTheMuscleMap() {
        val missing = Program.allExercises.map { it.id }.filterNot { it in com.seventyfivehard.tracker.program.Muscles.byExercise }
        assertTrue("Not mapped: $missing", missing.isEmpty())
    }

    @Test fun muscleSetsCountMainMoversFullAndHelpersHalf() {
        val s = benchSession(1, "2026-12-07", 60.0 to 8, 60.0 to 7).copy(absRounds = 2)
        val sets = Training.muscleSets(TrainingData(sessions = listOf(s)), dec7)
        val m = com.seventyfivehard.tracker.program.Muscle.entries.associateBy { it.name }
        assertEquals(2.0, sets[m["CHEST"]]!!, 0.0)       // two done bench sets
        assertEquals(1.0, sets[m["TRICEPS"]]!!, 0.0)     // helper: half of 2
        // Dead hang (main mover, 1 set) + 2 rounds of hanging knee raises (helper, half each) = 2.
        assertEquals(2.0, sets[m["FOREARMS"]]!!, 0.0)
        assertEquals(4.0, sets[m["ABS"]]!!, 0.0) // 2 rounds each of knee raises and plank, both main movers for abs
        // Next week's sessions don't count.
        assertTrue(Training.muscleSets(TrainingData(sessions = listOf(s)), dec7.plusDays(7)).isEmpty())
        val planned = Training.plannedMuscleSets(t)
        assertTrue(planned.getValue(m["CHEST"]!!) >= 8.0)
        assertTrue(Training.plannedMuscleSets(t, deload = true).getValue(m["CHEST"]!!) < planned.getValue(m["CHEST"]!!))
    }

    @Test fun personalBestsFindTheTopSetAndE1rm() {
        val t2 = TrainingData(sessions = listOf(
            benchSession(1, "2026-12-07", 60.0 to 8, 60.0 to 7),
            benchSession(2, "2026-12-14", 62.5 to 6, 57.5 to 10),
        ))
        val bench = Training.personalBests(t2).first { it.exerciseId == "bench_press" }
        assertEquals(62.5, bench.best.kg!!, 0.0)
        assertEquals(LocalDate.of(2026, 12, 14), bench.bestDate)
        // 57.5 x 10 = 76.7 beats 62.5 x 6 = 75.0 and 60 x 8 = 76.0
        assertEquals(57.5 * (1 + 10 / 30.0), bench.e1rm!!, 0.001)
        assertEquals(LocalDate.of(2026, 12, 14), bench.lastPr)
        assertEquals(2, bench.sessions)
        val hang = Training.personalBests(t2).first { it.exerciseId == "dead_hang" }
        assertNull(hang.e1rm)
    }

    @Test fun plateMath() {
        val sizes = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
        assertEquals(listOf(25.0, 5.0, 2.5), Training.plates(85.0, 20.0, sizes)!!.perSide)
        assertEquals(listOf(25.0, 25.0, 25.0, 10.0, 2.5), Training.plates(195.0, 20.0, sizes)!!.perSide)
        assertNull(Training.plates(20.0, 20.0, sizes))
        val odd = Training.plates(61.0, 20.0, sizes)!!
        assertEquals(listOf(20.0), odd.perSide)
        assertEquals(1.0, odd.leftover, 1e-9) // 20.5 kg a side: 20 kg plate, 0.5 kg a side can't be made
    }

    @Test fun warmupsRampToTheWorkWeight() {
        val w = Training.warmups(85.0, 20.0)
        assertEquals(listOf(20.0, 42.5, 65.0), w.map { it.kg }) // 75% of 85 = 63.75, rounded to 65
        assertEquals(listOf(10, 5, 3), w.map { it.reps })
        assertTrue(Training.warmups(30.0, 20.0).isEmpty())
    }

    @Test fun liveRecordsCompareWithEverythingBefore() {
        val first = benchSession(1, "2026-12-07", 60.0 to 8, 60.0 to 8)
        val today = WorkoutSession(2, "2026-12-14", SessionDay.UPPER_A.name, 2, exercises = listOf(
            ExerciseLog("bench_press", listOf(SetLog(62.5, 8, done = true), SetLog(62.5, 9, done = true), SetLog(60.0, 7, done = true), SetLog(60.0, 9))),
        ))
        val t2 = TrainingData(sessions = listOf(first, today))
        val r0 = Training.setRecords(t2, today, "bench_press", 0)
        assertTrue(Training.RecordKind.HEAVIEST in r0)
        assertTrue(Training.RecordKind.E1RM in r0)
        // Same weight as set 1, one more rep: no longer heaviest, but best e1RM and most reps at 62.5.
        val r1 = Training.setRecords(t2, today, "bench_press", 1)
        assertEquals(listOf(Training.RecordKind.E1RM, Training.RecordKind.REPS), r1)
        assertTrue(Training.setRecords(t2, today, "bench_press", 2).isEmpty())
        assertTrue(Training.setRecords(t2, today, "bench_press", 3).isEmpty()) // not ticked
        assertTrue(Training.setRecords(TrainingData(sessions = listOf(first)), first, "bench_press", 0).isEmpty()) // first time ever
    }

    @Test fun streakAndLifetime() {
        val s1 = benchSession(1, "2026-11-30", 60.0 to 8).copy(finished = true)
        val s2 = benchSession(2, "2026-12-07", 60.0 to 8).copy(finished = true)
        val s3 = benchSession(3, "2026-12-09", 60.0 to 8).copy(finished = true)
        val t2 = TrainingData(sessions = listOf(s1, s2, s3))
        assertEquals(2, Training.weekStreak(t2, LocalDate.of(2026, 12, 10)))
        // Mid-week with nothing yet this week: last week's streak still counts.
        assertEquals(2, Training.weekStreak(t2, LocalDate.of(2026, 12, 15)))
        assertEquals(0, Training.weekStreak(t2, LocalDate.of(2026, 12, 28)))
        val life = Training.lifetime(t2)
        assertEquals(3, life.workouts)
        assertEquals(3 * 480.0, life.kg, 0.001)
    }

    @Test fun recoveryKnowsWhenEachMuscleLastWorked() {
        val t2 = TrainingData(sessions = listOf(benchSession(1, "2026-12-07", 60.0 to 8)))
        val last = Training.lastTrained(t2)
        val m = com.seventyfivehard.tracker.program.Muscle.entries.associateBy { it.name }
        assertEquals(dec7, last[m["CHEST"]])
        assertNull(last[m["HAMSTRINGS"]])
        // From Monday 8 Dec (Tuesday), the next session with hamstrings as a main mover is Lower A on Wednesday.
        assertEquals(dec7.plusDays(2) to "LOWER_A", Training.nextSessionFor(t, m["HAMSTRINGS"]!!, dec7.plusDays(1)))
    }

    @Test fun absCircuitRoundsCountForRecovery() {
        val m = com.seventyfivehard.tracker.program.Muscle.entries.associateBy { it.name }
        val noAbs = TrainingData(sessions = listOf(benchSession(1, "2026-12-07", 60.0 to 8)))
        assertNull(Training.lastTrained(noAbs)[m["ABS"]])
        val withAbs = TrainingData(sessions = listOf(benchSession(1, "2026-12-07", 60.0 to 8).copy(absRounds = 1)))
        assertEquals(dec7, Training.lastTrained(withAbs)[m["ABS"]])
        // Every gym day ends with an abs circuit, so the next session for abs is the next gym day.
        assertEquals(dec7.plusDays(2) to "LOWER_A", Training.nextSessionFor(t, m["ABS"]!!, dec7.plusDays(1)))
    }

    @Test fun everyBackupHasADemoAndMuscles() {
        Program.alternatives.forEach { (slot, alts) ->
            alts.forEach { a ->
                assertTrue("${a.id} has no picture", a.id in mediaMap)
                assertTrue("${a.id} isn't on the muscle map", a.id in com.seventyfivehard.tracker.program.Muscles.byExercise)
                assertTrue("${a.id} can't stand in for itself", a.id != slot)
            }
        }
        assertEquals("Hack squat (machine)", Program.exercise("hack_squat")!!.name)
    }

    @Test fun backupsKeepTheSlotsSetsAndHaveTheirOwnHistory() {
        val s = Training.newSession(1, dec7.plusDays(2), "LOWER_A", 1, t.copy(swaps = mapOf("back_squat" to "hack_squat", "lying_leg_curl" to "nope")))
        val squat = s.exercises.first()
        assertEquals("hack_squat", squat.exerciseId)
        assertEquals("back_squat", squat.slot)
        assertEquals(4, squat.sets.size)
        assertEquals("back_squat", Training.slotOf(squat))
        assertEquals(4, Training.exerciseFor(t, "LOWER_A", squat).sets)
        assertEquals("Hack squat (machine)", Training.exerciseFor(t, "LOWER_A", squat).name)
        // An unknown backup is ignored.
        assertEquals("lying_leg_curl", s.exercises.first { it.slot == null && it.exerciseId == "lying_leg_curl" }.exerciseId)
        // Swap back, and swap a slot with a done set: left alone.
        val back = Training.swap(s, "back_squat", "back_squat").exercises.first()
        assertEquals("back_squat", back.exerciseId)
        assertNull(back.slot)
        val started = s.copy(exercises = s.exercises.map { if (it.exerciseId == "romanian_deadlift") it.copy(sets = listOf(SetLog(60.0, 8, done = true))) else it })
        assertEquals("romanian_deadlift", Training.swap(started, "romanian_deadlift", "db_romanian_deadlift").exercises.first { Training.slotOf(it) == "romanian_deadlift" }.exerciseId)
        // The backup's own records: a hack squat set isn't compared with back squats.
        val done = s.copy(exercises = s.exercises.map { if (it.exerciseId == "hack_squat") it.copy(sets = listOf(SetLog(120.0, 8, done = true))) else it }, finished = true)
        val t2 = TrainingData(sessions = listOf(done))
        assertEquals(120.0, Training.personalBests(t2).first { it.exerciseId == "hack_squat" }.best.kg!!, 0.0)
        assertTrue(Training.personalBests(t2).none { it.exerciseId == "back_squat" })
    }

    @Test fun calendarActivity() {
        val finished = benchSession(1, "2026-12-07", 60.0 to 8).copy(finished = true)
        val started = benchSession(2, "2026-12-09", 60.0 to 8)
        val t2 = TrainingData(sessions = listOf(finished, started), posture = setOf("2026-12-08"), football = setOf("2026-12-10"))
        val days = Training.activityRange(t2, dec7, dec7.plusDays(4))
        assertEquals(listOf(Training.DayActivity.GYM, Training.DayActivity.OTHER, Training.DayActivity.STARTED, Training.DayActivity.OTHER, Training.DayActivity.NONE),
            days.values.toList())
        val weeks = TrainingData(sessions = listOf("2026-11-02", "2026-11-09", "2026-11-23", "2026-11-30", "2026-12-07").mapIndexed { i, d ->
            benchSession(i.toLong(), d, 60.0 to 8).copy(finished = true)
        })
        assertEquals(3, Training.longestWeekStreak(weeks))
    }

    @Test fun rotationPlansGiveTheNextRoutine() {
        val ppl = com.seventyfivehard.tracker.program.Plans.starters.first { it.name.startsWith("Push") }
        val t2 = t.copy(plan = ppl)
        val mon = dec7
        // Nothing done yet: start at the top.
        assertEquals("PUSH", Training.gymDay(t2, mon, today = mon))
        val push = Training.newSession(1, mon, "PUSH", 1, t2).copy(finished = true)
        val t3 = t2.copy(sessions = listOf(push))
        // Today (Monday) shows what was done; Tuesday's next is Pull.
        assertEquals("PUSH", Training.gymDay(t3, mon, today = mon.plusDays(1)))
        assertEquals("PULL", Training.gymDay(t3, mon.plusDays(1), today = mon.plusDays(1)))
        // Future days aren't planned in a rotation.
        assertEquals(PlanDay.RestOrWalk, Training.plan(t3, mon.plusDays(3), today = mon.plusDays(1)))
        // An unfinished workout doesn't move the rotation on.
        val pullStarted = Training.newSession(2, mon.plusDays(1), "PULL", 1, t3)
        assertEquals("PULL", Training.nextInRotation(t3.copy(sessions = listOf(push, pullStarted)), mon.plusDays(2)))
        // A routine picked for a day wins.
        assertEquals("LEGS", Training.gymDay(t3.copy(dayPlan = mapOf(mon.plusDays(1).toString() to "LEGS")), mon.plusDays(1), today = mon.plusDays(1)))
    }

    @Test fun starterPlansAreConsistent() {
        com.seventyfivehard.tracker.program.Plans.starters.forEach { p ->
            val ids = p.routines.map { it.id }
            assertEquals(p.name, ids.size, ids.toSet().size)
            (p.week.values.filter { it != "POSTURE" && it != "REST" } + p.rotation).forEach { assertTrue("${p.name}: $it", it in ids) }
            assertTrue(p.name, p.routines.all { r -> r.items.isNotEmpty() && r.items.all { it.sets > 0 && it.repsMax >= it.repsMin } })
        }
        // The built-in plan keeps the original routine ids, so old workouts still match.
        assertEquals(listOf("UPPER_A", "LOWER_A", "UPPER_B", "LOWER_B"), com.seventyfivehard.tracker.program.Plans.baxmax.routines.map { it.id })
        // The abs circuit became a superset at the end of each routine.
        val upperA = com.seventyfivehard.tracker.program.Plans.baxmax.routines.first()
        assertTrue(upperA.items[upperA.items.size - 2].supersetWithNext)
        assertEquals("plank", upperA.items.last().exerciseId)
    }

    @Test fun customExercisesAndBackupsByMuscle() {
        val mine = com.seventyfivehard.tracker.data.CustomExercise("my1", "Landmine press", primary = listOf("SHOULDERS"), equipment = "barbell")
        val plan = com.seventyfivehard.tracker.program.Plans.baxmax.let { p ->
            p.copy(routines = p.routines.map { r -> if (r.id == "UPPER_A") r.copy(items = r.items + com.seventyfivehard.tracker.data.RoutineItem("my1", 3, 8, 10, 90)) else r })
        }
        val t2 = t.copy(plan = plan, customExercises = listOf(mine))
        val s = Training.newSession(1, dec7, "UPPER_A", 1, t2)
        assertTrue(s.exercises.any { it.exerciseId == "my1" })
        val ex = com.seventyfivehard.tracker.program.Plans.exercise(t2, plan.routines.first().items.last())
        assertEquals("Landmine press", ex.name)
        assertTrue(ex.weighted)
        assertEquals(listOf(com.seventyfivehard.tracker.program.Muscle.SHOULDERS), com.seventyfivehard.tracker.program.Library.work("my1", t2.customExercises)!!.primary)
        // Backups: the routine's own list first, BaxMax picks included, never the slot itself.
        val alts = com.seventyfivehard.tracker.program.Plans.alternatives(t2, "UPPER_A", "bench_press")
        assertEquals("db_bench_press", alts.first())
        assertFalse("bench_press" in alts)
        // A routine that no longer exists still gives workouts a readable name.
        assertEquals("Upper A", com.seventyfivehard.tracker.program.Plans.routineName(t2.copy(plan = plan.copy(routines = emptyList())), "UPPER_A"))
    }
}
