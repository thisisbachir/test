package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Habit
import com.seventyfivehard.tracker.data.HabitKind
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Program
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Daily habits, the 12-week chain and the weekly summary. */
object Life {
    fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun activeHabits(d: AppData): List<Habit> = d.habits.list.filterNot { it.archived }

    fun trainingDone(d: AppData, date: LocalDate): Boolean =
        d.training.sessions.any { it.date == date.toString() && it.finished } || date.toString() in d.training.posture

    fun habitDone(d: AppData, habit: Habit, date: LocalDate): Boolean = when (habit.kind) {
        HabitKind.MANUAL -> habit.id in (d.habits.done[date.toString()] ?: emptySet()) ||
            // Reading in the app ticks the built-in "read" habit once the daily goal is reached.
            (habit.id == "read" && readingPages(d, date) >= d.reading.dailyGoal) ||
            // Logging food ticks "Hit protein and calories" once the day's totals reach the targets.
            (habit.id == "nutrition" && Nutrition.hitTargets(d, date)) ||
            // WHOOP ticks "Sleep 7+ hours" from last night's sleep (naps don't count).
            (habit.id == "sleep" && (d.whoop.days[date.toString()]?.sleepHours ?: 0.0) >= 7.0)
        HabitKind.AUTO_TRAINING -> trainingDone(d, date)
        HabitKind.AUTO_PELVIC -> Training.pelvicSets(d.training, date) >= Program.PELVIC_SETS_TARGET
    }

    fun readingPages(d: AppData, date: LocalDate): Int = d.reading.pagesByDay[date.toString()] ?: 0

    fun habitScore(d: AppData, date: LocalDate): Pair<Int, Int> {
        val habits = activeHabits(d)
        return habits.count { habitDone(d, it, date) } to habits.size
    }

    fun toggleHabit(d: AppData, habitId: String, date: LocalDate): AppData {
        val key = date.toString()
        val today = d.habits.done[key] ?: emptySet()
        val next = if (habitId in today) today - habitId else today + habitId
        return d.copy(habits = d.habits.copy(done = d.habits.done + (key to next)))
    }

    // ------------------------------------------------------------ chain grid

    enum class ChainRow(val label: String) {
        HABITS("Habits"), GYM("Gym"), POSTURE("Posture"), PELVIC("Pelvic floor"), READING("Reading"), FOOTBALL("Football"), RETENTION("Retention"),
    }

    /** 0..1 fill for a chain cell, or null when there's nothing to show (future days, rest days for gym). */
    fun chainValue(d: AppData, row: ChainRow, date: LocalDate, today: LocalDate): Float? {
        if (date.isAfter(today)) return null
        val key = date.toString()
        return when (row) {
            ChainRow.HABITS -> habitScore(d, date).let { (done, total) -> if (total == 0) null else done.toFloat() / total }
            ChainRow.GYM -> when {
                d.training.sessions.any { it.date == key && it.finished } -> 1f
                d.training.sessions.any { it.date == key } -> 0.5f
                Training.plan(d.training, date) is PlanDay.Gym -> 0f
                else -> null
            }
            ChainRow.POSTURE -> if (key in d.training.posture) 1f else 0f
            ChainRow.PELVIC -> (Training.pelvicSets(d.training, date) / Program.PELVIC_SETS_TARGET.toFloat()).coerceAtMost(1f)
            ChainRow.READING -> (readingPages(d, date).toFloat() / d.reading.dailyGoal.coerceAtLeast(1)).coerceAtMost(1f)
            ChainRow.FOOTBALL -> if (key in d.training.football) 1f else null
            ChainRow.RETENTION -> when (Retention.status(d.retention, date)) {
                Retention.DayStatus.HELD -> 1f
                Retention.DayStatus.RESET -> 0f
                Retention.DayStatus.NONE -> null
            }
        }
    }

    // ------------------------------------------------------------ weekly review

    data class WeekSummary(
        val monday: LocalDate,
        val gymSessions: Int,
        val postureOffDays: Int,
        val pelvicDays: Int,
        val daysCounted: Int,
        val liftsUp: Int,
        val sleepNights: Int?,
        val habitPercent: Int,
        val footballGames: Int,
        val retentionDays: Int?,
        val retentionResets: Int,
        val weightChange: Double?,
        val latestWeight: Double?,
        val gymTarget: Int = 4,
        val postureOn: Boolean = true,
        val pelvicOn: Boolean = true,
    ) {
        val checklist: List<Pair<String, Boolean>>
            get() = listOfNotNull(
                "$gymTarget gym sessions done ($gymSessions/$gymTarget)" to (gymSessions >= gymTarget),
                if (postureOn) "Posture routine on 2+ off days ($postureOffDays)" to (postureOffDays >= 2) else null,
                if (pelvicOn) "Pelvic floor every day ($pelvicDays/$daysCounted)" to (daysCounted > 0 && pelvicDays >= daysCounted) else null,
                "At least 1 lift went up ($liftsUp)" to (liftsUp >= 1),
                sleepNights?.let { "7+ hours sleep most nights ($it/$daysCounted)" to (it * 2 > daysCounted) },
            )
    }

    fun weekSummary(d: AppData, monday: LocalDate, today: LocalDate): WeekSummary {
        val sunday = monday.plusDays(6)
        val days = (0..6).map { monday.plusDays(it.toLong()) }.filter { !it.isAfter(today) }
        val offDays = days.filter { Training.plan(d.training, it, today) !is PlanDay.Gym }
        val sleep = d.habits.list.firstOrNull { it.id == "sleep" && !it.archived }
        val scores = days.map { habitScore(d, it) }
        val doneTotal = scores.sumOf { it.first }
        val possible = scores.sumOf { it.second }
        val weightsBefore = d.weighIns.filterKeys { LocalDate.parse(it).isBefore(monday) }.toSortedMap()
        val weightsIn = d.weighIns.filterKeys { LocalDate.parse(it).let { x -> !x.isBefore(monday) && !x.isAfter(sunday) } }.toSortedMap()
        val latest = weightsIn.values.lastOrNull()
        val previous = weightsBefore.values.lastOrNull()
        val plan = com.seventyfivehard.tracker.program.Plans.active(d.training)
        return WeekSummary(
            monday = monday,
            gymTarget = Training.sessionsPerWeek(d.training),
            postureOn = plan.postureWarmup,
            pelvicOn = plan.pelvicCooldown,
            gymSessions = Training.finishedSessions(d.training, monday, sunday).map { it.date }.distinct().size,
            postureOffDays = offDays.count { it.toString() in d.training.posture },
            pelvicDays = days.count { Training.pelvicSets(d.training, it) >= 1 },
            daysCounted = days.size,
            liftsUp = Training.liftsUp(d.training, monday, sunday),
            sleepNights = sleep?.let { h -> days.count { habitDone(d, h, it) } },
            habitPercent = if (possible == 0) 0 else doneTotal * 100 / possible,
            footballGames = days.count { it.toString() in d.training.football },
            retentionDays = if (d.retention.enabled) Retention.currentDays(d.retention, minOf(today, sunday)) else null,
            retentionResets = d.retention.periods.count { p -> p.resetOn?.let { LocalDate.parse(it) }?.let { !it.isBefore(monday) && !it.isAfter(sunday) } == true },
            weightChange = if (latest != null && previous != null) latest - previous else null,
            latestWeight = latest,
        )
    }

    // ------------------------------------------------------------ weigh-ins

    fun weightSeries(d: AppData): List<Pair<LocalDate, Double>> =
        d.weighIns.entries.map { LocalDate.parse(it.key) to it.value }.sortedBy { it.first }
}
