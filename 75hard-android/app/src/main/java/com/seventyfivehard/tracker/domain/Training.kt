package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.ExerciseLog
import com.seventyfivehard.tracker.data.RoutineItem
import com.seventyfivehard.tracker.data.ScheduleMode
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.program.Exercise
import com.seventyfivehard.tracker.program.Muscle
import com.seventyfivehard.tracker.program.PelvicDose
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Plans
import com.seventyfivehard.tracker.program.Library
import com.seventyfivehard.tracker.program.Program
import com.seventyfivehard.tracker.program.SessionDay
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

sealed interface Hint {
    /** Every set hit the top of the range last time. */
    data class AddWeight(val increment: Double, val newKg: Double) : Hint
    /** Same weight for 3 sessions without more reps. */
    data class DropWeight(val newKg: Double) : Hint
    /** Bodyweight move at the top of its range: make it harder. */
    data object MakeHarder : Hint
}

object Training {
    fun start(t: TrainingData): LocalDate = LocalDate.parse(t.programStart)

    /** 1-based program week. 0 or less before the program starts; above 12 after it ends. */
    fun week(t: TrainingData, date: LocalDate): Int =
        Math.floorDiv(ChronoUnit.DAYS.between(start(t), date), 7L).toInt() + 1

    /** Deload week of the active plan (BaxMax: week 7). */
    fun isDeload(t: TrainingData, week: Int) = Plans.active(t).deloadWeek == week

    /** The weekly split of the active plan, ignoring per-day changes. Rotation plans have none (rest). */
    fun basePlan(t: TrainingData, date: LocalDate): PlanDay {
        val plan = Plans.active(t)
        if (plan.mode == ScheduleMode.ROTATION) return PlanDay.RestOrWalk
        return when (val v = plan.week[date.dayOfWeek.name]) {
            null, PLAN_REST -> PlanDay.RestOrWalk
            PLAN_POSTURE -> PlanDay.FootballOrPosture
            else -> if (plan.routines.any { it.id == v }) PlanDay.Gym(v) else PlanDay.RestOrWalk
        }
    }

    const val PLAN_POSTURE = Plans.POSTURE
    const val PLAN_REST = Plans.REST

    /**
     * What a day holds. Your choice for that day wins; then the weekly split, or in a rotation:
     * past days show what you did, today is the next routine after the last one you finished.
     */
    fun plan(t: TrainingData, date: LocalDate, today: LocalDate = LocalDate.now()): PlanDay {
        val plan = Plans.active(t)
        when (val v = t.dayPlan[date.toString()]) {
            null -> Unit
            PLAN_POSTURE -> return PlanDay.FootballOrPosture
            PLAN_REST -> return PlanDay.RestOrWalk
            else -> if (plan.routines.any { it.id == v }) return PlanDay.Gym(v)
        }
        if (plan.mode == ScheduleMode.WEEKLY) return basePlan(t, date)
        t.sessions.lastOrNull { it.date == date.toString() }?.let { return PlanDay.Gym(it.day) }
        return if (date == today) nextInRotation(t, today)?.let { PlanDay.Gym(it) } ?: PlanDay.RestOrWalk else PlanDay.RestOrWalk
    }

    /** Rotation: the routine after the last one you finished before [today]. */
    fun nextInRotation(t: TrainingData, today: LocalDate): String? {
        val order = Plans.active(t).rotation.filter { id -> Plans.active(t).routines.any { it.id == id } }
        if (order.isEmpty()) return null
        val last = t.sessions.filter { it.finished && it.date < today.toString() && it.day in order }.maxWithOrNull(compareBy({ it.date }, { it.id }))
            ?: return order.first()
        return order[(order.indexOf(last.day) + 1) % order.size]
    }

    /** Workouts a week the active plan asks for. */
    fun sessionsPerWeek(t: TrainingData): Int {
        val plan = Plans.active(t)
        return if (plan.mode == ScheduleMode.ROTATION) plan.daysPerWeek
        else plan.week.values.count { v -> plan.routines.any { it.id == v } }.coerceAtLeast(1)
    }

    /** Routine id for a gym day, or null. */
    fun gymDay(t: TrainingData, date: LocalDate, today: LocalDate = LocalDate.now()): String? = (plan(t, date, today) as? PlanDay.Gym)?.routine

    /** Stored value for a plan choice; null when it matches the plan for that day (so nothing is stored). */
    fun planValue(t: TrainingData, choice: PlanDay, date: LocalDate): String? = when {
        choice == plan(t.copy(dayPlan = t.dayPlan - date.toString()), date) -> null
        choice is PlanDay.Gym -> choice.routine
        choice == PlanDay.RestOrWalk -> PLAN_REST
        else -> PLAN_POSTURE
    }

    fun pelvicDose(week: Int): PelvicDose {
        val w = week.coerceIn(1, Program.WEEKS)
        return Program.pelvicDoses.first { w in it.weeks }
    }

    fun targetSets(exercise: Exercise, deload: Boolean): Int =
        if (deload) ceil(exercise.sets / 2.0).toInt() else exercise.sets

    /** A new workout for [routineId] from the active plan, with remembered swaps applied. */
    fun newSession(id: Long, date: LocalDate, routineId: String, week: Int, t: TrainingData = TrainingData()): WorkoutSession {
        val deload = isDeload(t, week)
        val routine = Plans.routine(t, routineId)
        val exercises = routine?.items.orEmpty().map { item ->
            val ex = Plans.exercise(t, item)
            // A backup you chose to always use takes the slot, keeping its sets.
            val backup = t.swaps[ex.id]?.takeIf { it != ex.id && it in Plans.alternatives(t, routineId, ex.id, limit = 50) }
            ExerciseLog(backup ?: ex.id, List(targetSets(ex, deload)) { SetLog() }, slot = if (backup != null) ex.id else null)
        }
        return WorkoutSession(id = id, date = date.toString(), day = routineId, week = week, deload = deload, exercises = exercises,
            name = routine?.name)
    }

    /** The program exercise a log fills (itself, unless a backup was swapped in). */
    fun slotOf(log: ExerciseLog): String = log.slot ?: log.exerciseId

    /** The exercise actually done in a log, with the slot's sets and reps for backups. */
    fun exerciseFor(t: TrainingData, routineId: String?, log: ExerciseLog): Exercise {
        // A backup takes the slot's prescription; the planned lift uses its own routine item.
        val slotItem = Plans.item(t, routineId, slotOf(log))
        val item = slotItem?.copy(exerciseId = log.exerciseId, cue = if (log.slot != null) "" else slotItem.cue)
            ?: RoutineItem(log.exerciseId, sets = log.sets.size.coerceAtLeast(1))
        return Plans.exercise(t, item)
    }

    /** Swaps the exercise in a slot. Done sets stay with the old exercise, so this is only for untouched slots. */
    fun swap(s: WorkoutSession, slot: String, newId: String): WorkoutSession = s.copy(exercises = s.exercises.map { log ->
        if (slotOf(log) != slot || log.sets.any { it.done }) log
        else log.copy(exerciseId = newId, slot = if (newId == slot) null else slot, sets = log.sets.map { SetLog() })
    })

    /** For a low-recovery day: one set fewer on every exercise not started yet, never below two. */
    fun lighten(s: WorkoutSession): WorkoutSession = s.copy(lightened = true, exercises = s.exercises.map { log ->
        if (log.sets.none { it.done } && log.sets.size > 2) log.copy(sets = log.sets.dropLast(1)) else log
    })

    fun sessionOn(t: TrainingData, date: LocalDate): WorkoutSession? =
        t.sessions.lastOrNull { it.date == date.toString() }

    // ------------------------------------------------------------ history

    private val chronological = compareBy<WorkoutSession>({ it.date }, { it.id })

    fun doneSets(log: ExerciseLog): List<SetLog> = log.sets.filter { it.done }

    /** Sessions with at least one done set of [exerciseId], oldest first, optionally only before [current]. */
    fun history(t: TrainingData, exerciseId: String, current: WorkoutSession? = null): List<Pair<WorkoutSession, ExerciseLog>> =
        t.sessions.sortedWith(chronological)
            .filter { current == null || chronological.compare(it, current) < 0 }
            .mapNotNull { s -> s.exercises.firstOrNull { it.exerciseId == exerciseId }?.takeIf { doneSets(it).isNotEmpty() }?.let { s to it } }

    fun roundTo(kg: Double, step: Double = 2.5): Double = (kg / step).roundToLong() * step

    /** Greyed-out numbers for each set: last session's (deload: 60% of the last normal session's weight). */
    fun placeholders(t: TrainingData, exercise: Exercise, current: WorkoutSession): List<SetLog?> {
        val pool = history(t, exercise.id, current)
        val source = (if (current.deload) pool.filterNot { it.first.deload } else pool).lastOrNull()?.second
            ?: pool.lastOrNull()?.second
            ?: return List(current.exercises.firstOrNull { it.exerciseId == exercise.id }?.sets?.size ?: 0) { null }
        val done = doneSets(source)
        val count = current.exercises.firstOrNull { it.exerciseId == exercise.id }?.sets?.size ?: 0
        return List(count) { i ->
            val s = done.getOrNull(i) ?: done.last()
            if (current.deload && s.kg != null && s.kg > 0) s.copy(kg = roundTo(s.kg * Program.DELOAD_WEIGHT), done = false)
            else s.copy(done = false)
        }
    }

    fun topKg(log: ExerciseLog): Double? = doneSets(log).mapNotNull { it.kg }.maxOrNull()

    private val setOrder = compareBy<SetLog>({ it.kg ?: Double.NEGATIVE_INFINITY }, { it.reps ?: 0 })

    /** Heaviest done set, ties broken by reps. */
    fun bestSet(log: ExerciseLog): SetLog? = doneSets(log).maxWithOrNull(setOrder)

    fun beats(a: SetLog, b: SetLog) = setOrder.compare(a, b) > 0

    /** Progression hint for the next session, from normal (non-deload) sessions before [current]. */
    fun hint(t: TrainingData, exercise: Exercise, current: WorkoutSession? = null): Hint? {
        val logs = history(t, exercise.id, current).filterNot { it.first.deload }.map { it.second }
        val last = logs.lastOrNull() ?: return null
        val done = doneSets(last)
        val toppedOut = done.size >= exercise.sets && done.all { (it.reps ?: 0) >= exercise.repsMax }
        if (!exercise.weighted) return if (toppedOut) Hint.MakeHarder else null
        val kg = topKg(last)
        if (toppedOut && kg != null) return Hint.AddWeight(exercise.increment, kg + exercise.increment)
        if (logs.size >= 3 && kg != null) {
            val lastThree = logs.takeLast(3)
            val sameWeight = lastThree.all { topKg(it) == kg }
            val reps = lastThree.map { l -> doneSets(l).filter { it.kg == kg }.sumOf { it.reps ?: 0 } }
            if (sameWeight && reps.last() <= reps.first()) {
                // 10% less load; for assisted pull-ups (negative kg) that means more assistance.
                return Hint.DropWeight(roundTo(kg - abs(kg) * 0.1))
            }
        }
        return null
    }

    data class HistoryPoint(val date: LocalDate, val best: SetLog, val pr: Boolean, val deload: Boolean, val sets: List<SetLog>)

    /** One point per session with that exercise; PR = best set beat every earlier one. */
    fun exerciseHistory(t: TrainingData, exerciseId: String): List<HistoryPoint> {
        var record: SetLog? = null
        return history(t, exerciseId).mapNotNull { (session, log) ->
            val best = bestSet(log) ?: return@mapNotNull null
            val previous = record
            // The first session sets the bar; it isn't a PR.
            val pr = previous != null && beats(best, previous)
            if (previous == null || pr) record = best
            HistoryPoint(LocalDate.parse(session.date), best, pr, session.deload, doneSets(log))
        }
    }

    /** Did any lift beat its previous best during [from]..[to]? Count of exercises that went up. */
    fun liftsUp(t: TrainingData, from: LocalDate, to: LocalDate): Int =
        loggedExerciseIds(t).count { id ->
            val points = exerciseHistory(t, id)
            points.any { it.pr && !it.date.isBefore(from) && !it.date.isAfter(to) }
        }

    fun finishedSessions(t: TrainingData, from: LocalDate, to: LocalDate): List<WorkoutSession> =
        t.sessions.filter { s -> s.finished && LocalDate.parse(s.date).let { !it.isBefore(from) && !it.isAfter(to) } }

    // ------------------------------------------------------------ workout stats

    fun doneSetCount(s: WorkoutSession): Int = s.exercises.sumOf { l -> l.sets.count { it.done } }

    fun totalSetCount(s: WorkoutSession): Int = s.exercises.sumOf { it.sets.size }

    /** Kilograms moved: weight x reps over done sets with a positive weight. */
    fun volume(s: WorkoutSession): Double = s.exercises.sumOf { l ->
        doneSets(l).sumOf { set -> set.kg?.takeIf { it > 0 }?.let { it * (set.reps ?: 0) } ?: 0.0 }
    }

    /** Estimated one-rep max (Epley). Null for bodyweight or assisted sets. */
    fun e1rm(set: SetLog): Double? {
        val kg = set.kg ?: return null
        val reps = set.reps ?: return null
        if (kg <= 0 || reps <= 0) return null
        return if (reps == 1) kg else kg * (1 + reps / 30.0)
    }

    /** Minutes from the first ticked set to Finish (or to [now] while the workout runs). */
    fun minutes(s: WorkoutSession, now: Long): Int? {
        val start = s.startedAt ?: return null
        val end = s.finishedAt ?: now
        return ((end - start).coerceAtLeast(0) / 60_000).toInt()
    }

    /** The exercise to do next: the first one in program order with a set left. */
    fun currentExercise(s: WorkoutSession): String? =
        s.exercises.firstOrNull { l -> l.sets.any { !it.done } }?.exerciseId

    data class Record(val exerciseId: String, val best: SetLog, val previous: SetLog?)

    /** Exercises whose best set in [s] beats every earlier session (first-ever sessions don't count). */
    fun records(t: TrainingData, s: WorkoutSession): List<Record> = s.exercises.mapNotNull { log ->
        val best = bestSet(log) ?: return@mapNotNull null
        val earlier = history(t, log.exerciseId, s).mapNotNull { bestSet(it.second) }
        val previous = earlier.maxWithOrNull(setOrder) ?: return@mapNotNull null
        if (beats(best, previous)) Record(log.exerciseId, best, previous) else null
    }

    // ------------------------------------------------------------ muscles and records

    /** Every exercise id with at least one logged session. */
    fun loggedExerciseIds(t: TrainingData): Set<String> = t.sessions.flatMap { s -> s.exercises.map { it.exerciseId } }.toSet()

    /** Abs circuit exercises of the original program, for old workouts that logged abs as rounds. */
    private fun legacyAbs(s: WorkoutSession): List<String> =
        if (s.absRounds <= 0) emptyList()
        else Program.sessions[SessionDay.entries.firstOrNull { it.name == s.day }]?.abs?.let { listOf(it.a.id, it.b.id) }.orEmpty()

    private fun MutableMap<Muscle, Double>.addSets(t: TrainingData, exerciseId: String, sets: Double) {
        val work = Library.work(exerciseId, t.customExercises) ?: return
        work.primary.forEach { merge(it, sets, Double::plus) }
        work.secondary.forEach { merge(it, sets * 0.5, Double::plus) }
    }

    /** Sets done per muscle in the week starting [monday]: a full set for main movers, half for helpers. */
    fun muscleSets(t: TrainingData, monday: LocalDate): Map<Muscle, Double> {
        val out = mutableMapOf<Muscle, Double>()
        t.sessions.filter { s -> LocalDate.parse(s.date).let { !it.isBefore(monday) && !it.isAfter(monday.plusDays(6)) } }.forEach { s ->
            s.exercises.forEach { log -> out.addSets(t, log.exerciseId, log.sets.count { it.done }.toDouble()) }
            legacyAbs(s).forEach { out.addSets(t, it, s.absRounds.toDouble()) }
        }
        return out
    }

    /**
     * What a full week of the plan asks of each muscle, counted the same way. Weekly plans count each
     * scheduled routine; a rotation counts each routine in it once.
     */
    fun plannedMuscleSets(t: TrainingData, deload: Boolean = false): Map<Muscle, Double> {
        val plan = Plans.active(t)
        val ids = if (plan.mode == ScheduleMode.WEEKLY) plan.week.values.toList() else plan.rotation
        val out = mutableMapOf<Muscle, Double>()
        ids.mapNotNull { id -> Plans.resolve(t, id) }.forEach { r ->
            r.exercises.forEach { out.addSets(t, it.id, targetSets(it, deload).toDouble()) }
        }
        return out
    }

    data class PersonalBest(
        val exerciseId: String,
        /** Heaviest set (ties: more reps); for bodyweight moves, most reps or seconds. */
        val best: SetLog,
        val bestDate: LocalDate,
        /** Highest estimated one-rep max and its date; null for bodyweight moves. */
        val e1rm: Double?,
        val e1rmDate: LocalDate?,
        /** Most recent session that set a record, if any. */
        val lastPr: LocalDate?,
        val sessions: Int,
    )

    fun personalBests(t: TrainingData): List<PersonalBest> = loggedExerciseIds(t).mapNotNull { id ->
        val points = exerciseHistory(t, id)
        if (points.isEmpty()) return@mapNotNull null
        val top = points.maxWithOrNull(compareBy(setOrder) { it.best })!!
        val e1 = points.flatMap { p -> p.sets.mapNotNull { s -> e1rm(s)?.let { it to p.date } } }.maxByOrNull { it.first }
        PersonalBest(id, top.best, top.date, e1?.first, e1?.second, points.lastOrNull { it.pr }?.date, points.size)
    }.sortedWith(compareByDescending<PersonalBest> { it.lastPr ?: it.bestDate }.thenBy { it.exerciseId })

    // ------------------------------------------------------------ in the gym

    data class Plates(val perSide: List<Double>, val leftover: Double)

    /**
     * Plates per side to load [totalKg] on a bar of [barKg], largest first, using each size as often
     * as needed. [leftover] is the weight (total, both sides) that couldn't be made with these plates.
     */
    fun plates(totalKg: Double, barKg: Double, sizes: List<Double>): Plates? {
        if (totalKg <= barKg) return null
        var side = (totalKg - barKg) / 2
        val out = mutableListOf<Double>()
        for (p in sizes.filter { it > 0 }.sortedDescending()) {
            while (side + 1e-9 >= p) {
                out += p
                side -= p
            }
        }
        return Plates(out, if (side < 1e-6) 0.0 else side * 2)
    }

    /** Ramp-up sets before the first work set: the empty bar, then about 50% and 75% of the work weight. */
    fun warmups(workKg: Double, barKg: Double): List<SetLog> {
        if (workKg < barKg + 15) return emptyList()
        val sets = mutableListOf(SetLog(barKg, 10))
        listOf(0.5 to 5, 0.75 to 3).forEach { (pct, reps) ->
            val kg = roundTo(workKg * pct).coerceAtLeast(barKg)
            if (kg > sets.last().kg!! && kg < workKg) sets += SetLog(kg, reps)
        }
        return sets
    }

    enum class RecordKind(val label: String) { HEAVIEST("Heaviest yet"), E1RM("Best e1RM"), REPS("Most reps at this weight") }

    /**
     * What a ticked set beats: every earlier session plus the sets before it in this session.
     * Empty for the very first time you do an exercise (nothing to beat yet).
     */
    fun setRecords(t: TrainingData, session: WorkoutSession, exerciseId: String, index: Int): List<RecordKind> {
        val log = session.exercises.firstOrNull { it.exerciseId == exerciseId } ?: return emptyList()
        val set = log.sets.getOrNull(index)?.takeIf { it.done } ?: return emptyList()
        val past = history(t, exerciseId, session)
        if (past.isEmpty()) return emptyList()
        val earlier = past.flatMap { doneSets(it.second) } + log.sets.take(index).filter { it.done }
        val out = mutableListOf<RecordKind>()
        val kg = set.kg
        val bestKg = earlier.mapNotNull { it.kg }.maxOrNull()
        if (kg != null && kg > 0 && bestKg != null && kg > bestKg) out += RecordKind.HEAVIEST
        val e1 = e1rm(set)
        val bestE1 = earlier.mapNotNull { e1rm(it) }.maxOrNull()
        if (e1 != null && bestE1 != null && e1 > bestE1 + 1e-9) out += RecordKind.E1RM
        val reps = set.reps ?: 0
        val sameLoad = earlier.filter { (it.kg ?: 0.0) >= (kg ?: 0.0) }.mapNotNull { it.reps }.maxOrNull()
        if (RecordKind.HEAVIEST !in out && sameLoad != null && reps > sameLoad) out += RecordKind.REPS
        return out
    }

    /** Plain-language label for reps in reserve. */
    fun rirLabel(rir: Int): String = when (rir) {
        0 -> "Nothing left: couldn't do another rep"
        1 -> "One more at most"
        2 -> "Two left: the sweet spot"
        3 -> "Three left: a bit easy"
        else -> "Four or more left: too easy"
    }

    // ------------------------------------------------------------ stats

    /** What a day holds, for the calendar: a finished gym workout beats a started one beats posture or football. */
    enum class DayActivity { NONE, OTHER, STARTED, GYM }

    fun activity(t: TrainingData, date: LocalDate): DayActivity {
        val key = date.toString()
        val sessions = t.sessions.filter { it.date == key }
        return when {
            sessions.any { it.finished } -> DayActivity.GYM
            sessions.any { s -> doneSetCount(s) > 0 } -> DayActivity.STARTED
            key in t.posture || key in t.football -> DayActivity.OTHER
            else -> DayActivity.NONE
        }
    }

    /** Activity for every day from [from] to [to], both included. */
    fun activityRange(t: TrainingData, from: LocalDate, to: LocalDate): Map<LocalDate, DayActivity> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.associateWith { activity(t, it) }

    /** Most weeks in a row with a finished workout, ever. */
    fun longestWeekStreak(t: TrainingData): Int {
        val weeks = t.sessions.filter { it.finished }.map { LocalDate.parse(it.date).let { d -> d.minusDays(d.dayOfWeek.value - 1L) } }.toSortedSet()
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        weeks.forEach { w ->
            run = if (prev != null && prev!!.plusWeeks(1) == w) run + 1 else 1
            best = maxOf(best, run)
            prev = w
        }
        return best
    }

    data class Lifetime(val workouts: Int, val sets: Int, val kg: Double, val minutes: Int)

    fun lifetime(t: TrainingData): Lifetime {
        val done = t.sessions.filter { it.finished }
        return Lifetime(done.size, done.sumOf { doneSetCount(it) }, done.sumOf { volume(it) }, done.sumOf { minutes(it, 0) ?: 0 })
    }

    /** Weeks in a row (Monday to Sunday) with at least one finished workout, counting back from this week or last. */
    fun weekStreak(t: TrainingData, today: LocalDate): Int {
        val weeks = t.sessions.filter { it.finished }.map { LocalDate.parse(it.date).let { d -> d.minusDays(d.dayOfWeek.value - 1L) } }.toSet()
        var monday = today.minusDays(today.dayOfWeek.value - 1L)
        if (monday !in weeks) monday = monday.minusWeeks(1)
        var n = 0
        while (monday in weeks) {
            n++
            monday = monday.minusWeeks(1)
        }
        return n
    }

    /** The last date each muscle did a done set (as main mover or helper). */
    fun lastTrained(t: TrainingData): Map<Muscle, LocalDate> {
        val out = mutableMapOf<Muscle, LocalDate>()
        t.sessions.forEach { s ->
            val date = LocalDate.parse(s.date)
            // Old workouts logged the abs circuit as rounds, not sets.
            val worked = s.exercises.filter { log -> log.sets.any { it.done } }.map { it.exerciseId } + legacyAbs(s)
            worked.forEach { id ->
                val work = Library.work(id, t.customExercises) ?: return@forEach
                (work.primary + work.secondary).forEach { m -> if (out[m]?.isBefore(date) != false) out[m] = date }
            }
        }
        return out
    }

    /** The next planned gym day from [from] (inclusive, within a week) whose session works [muscle] as a main mover. */
    fun nextSessionFor(t: TrainingData, muscle: Muscle, from: LocalDate): Pair<LocalDate, String>? =
        (0L..6L).map { from.plusDays(it) }.firstNotNullOfOrNull { d ->
            val id = gymDay(t, d, today = from) ?: return@firstNotNullOfOrNull null
            val works = Plans.resolve(t, id)?.exercises.orEmpty().any { muscle in (Library.work(it.id, t.customExercises)?.primary ?: emptyList()) }
            if (works) d to id else null
        }

    /** Legs are main movers in this routine (for the football-yesterday note). */
    fun trainsLegs(t: TrainingData, routineId: String): Boolean =
        Plans.resolve(t, routineId)?.exercises.orEmpty().any { ex ->
            Library.work(ex.id, t.customExercises)?.primary.orEmpty().any { it == Muscle.QUADS || it == Muscle.HAMSTRINGS || it == Muscle.GLUTES }
        }

    fun pelvicSets(t: TrainingData, date: LocalDate): Int = t.pelvic[date.toString()] ?: 0

    fun formatKg(kg: Double): String =
        if (kg == floor(kg)) kg.toLong().toString() else "%.1f".format(kg)
}
