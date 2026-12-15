package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.ScheduleMode
import com.seventyfivehard.tracker.program.Plans
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * What the AI coach is told: a compact, plain-text summary of training, body scans, recovery and
 * food. Never included: names, email, the retention log, habits, notes, photos, books or keys.
 * The app shows this text before anything is sent.
 */
object CoachContext {
    private fun f(v: Double?, d: Int = 1) = v?.let { "%.${d}f".format(it) } ?: "?"

    fun summary(d: AppData, today: LocalDate): String = buildString {
        val t = d.training
        appendLine("Today: $today.")
        d.nutrition.profile?.let { p ->
            appendLine("Person: ${p.sex.name.lowercase()}, born ${p.birthYear}, ${f(p.heightCm, 0)} cm, food goal setting ${p.goal.name.lowercase().replace('_', ' ')}, activity ${p.activity.name.lowercase().replace('_', ' ')}.")
        }
        val n = d.nutrition
        if (n.goalWeightLow != null || n.goalNote.isNotBlank()) {
            appendLine("GOAL: " + listOfNotNull(
                n.goalWeightLow?.let { lo -> "weight ${f(lo)}${n.goalWeightHigh?.takeIf { it != lo }?.let { "-${f(it)}" } ?: ""} kg" },
                n.goalNote.takeIf { it.isNotBlank() }?.let { "\"$it\"" },
            ).joinToString(", ") + ".")
        }

        // Plan
        val plan = Plans.active(t)
        appendLine()
        appendLine("PLAN: ${plan.name}. " + when (plan.mode) {
            ScheduleMode.WEEKLY -> "Weekly: " + java.time.DayOfWeek.entries.joinToString(", ") { day ->
                "${day.name.take(3).lowercase()} ${plan.week[day.name]?.let { v -> plan.routines.firstOrNull { it.id == v }?.name ?: v.lowercase() } ?: "rest"}"
            }
            ScheduleMode.ROTATION -> "Rotation ${plan.rotation.joinToString(" > ")}, about ${plan.daysPerWeek} a week."
        } + " Week ${Training.week(t, today)}${plan.weeks?.let { " of $it" } ?: ""}.")
        plan.routines.forEach { r ->
            val res = Plans.resolve(t, r)
            appendLine("- ${r.name} [id ${r.id}]: " + res.exercises.joinToString("; ") { e ->
                "${e.name} ${e.sets}x${if (e.repsMin == e.repsMax) "${e.repsMin}" else "${e.repsMin}-${e.repsMax}"}${if (e.unit.name == "SECONDS") "s" else ""}"
            })
        }

        // Training: last 4 weeks
        appendLine()
        appendLine("TRAINING (last 4 weeks):")
        val monday = Life.weekStart(today)
        (3 downTo 0).forEach { w ->
            val from = monday.minusWeeks(w.toLong())
            val sessions = Training.finishedSessions(t, from, from.plusDays(6))
            appendLine("- week of $from: ${sessions.size} workouts, ${(sessions.sumOf { Training.volume(it) } / 1000).let { f(it) }} t lifted" +
                (if (sessions.isNotEmpty()) " (" + sessions.joinToString(", ") { Plans.routineName(t, it.day, it.name) } + ")" else ""))
        }
        val lastWeek = Training.muscleSets(t, monday.minusWeeks(1))
        val planned = Training.plannedMuscleSets(t)
        if (planned.isNotEmpty()) {
            appendLine("Sets per muscle last week (done/planned): " + planned.entries.sortedByDescending { it.value }.joinToString(", ") { (m, p) ->
                "${m.label.lowercase()} ${f(lastWeek[m] ?: 0.0, 0)}/${f(p, 0)}"
            })
        }
        val bests = Training.personalBests(t).sortedByDescending { it.sessions }.take(8)
        if (bests.isNotEmpty()) {
            appendLine("Main lifts (best set, est. 1RM, last record): " + bests.joinToString("; ") { b ->
                val name = Plans.exercise(t, com.seventyfivehard.tracker.data.RoutineItem(b.exerciseId)).name
                "$name ${b.best.kg?.let { "${f(it)} kg x ${b.best.reps}" } ?: "${b.best.reps} reps"}" +
                    (b.e1rm?.let { ", e1RM ${f(it, 0)}" } ?: "") + (b.lastPr?.let { ", PR $it" } ?: "")
            })
        }

        // Body scans
        val scans = d.bodyScans.sortedBy { it.time }
        if (scans.isNotEmpty()) {
            appendLine()
            appendLine("BODY SCANS (date: weight kg, body fat %, skeletal muscle kg, visceral fat, BMR):")
            scans.takeLast(8).forEach { s ->
                appendLine("- ${s.date}: ${f(s.weight)}, ${f(s.bodyFatPct)}%, ${f(s.skeletalMuscleKg)}, ${s.visceralFat ?: "?"}, ${s.bmr ?: "?"}")
            }
            val l = scans.last()
            if (l.segMuscle.isNotEmpty()) {
                appendLine("Latest segment muscle kg: left arm ${f(l.segMuscle["la"])}, right arm ${f(l.segMuscle["ra"])}, trunk ${f(l.segMuscle["tr"])}, left leg ${f(l.segMuscle["ll"])}, right leg ${f(l.segMuscle["rl"])}.")
            }
            if (l.girth.isNotEmpty()) appendLine("Latest girth cm: " + l.girth.entries.joinToString(", ") { "${it.key} ${f(it.value)}" })
            val flagged = l.posture.filter { it.grade > 0 }
            if (flagged.isNotEmpty()) appendLine("Posture findings: " + flagged.joinToString(", ") { "${it.name} (${it.gradeName.lowercase()})" })
        }

        // Recovery
        val whoop = (0..13).mapNotNull { d.whoop.days[today.minusDays(it.toLong()).toString()] }
        if (whoop.isNotEmpty()) {
            appendLine()
            fun avg(xs: List<Double>) = if (xs.isEmpty()) null else xs.average()
            appendLine("RECOVERY (WHOOP, last 14 days avg): recovery ${f(avg(whoop.mapNotNull { it.recovery?.toDouble() }), 0)}%, " +
                "HRV ${f(avg(whoop.mapNotNull { it.hrv }), 0)} ms, resting HR ${f(avg(whoop.mapNotNull { it.restingHr?.toDouble() }), 0)}, " +
                "sleep ${f(avg(whoop.mapNotNull { it.sleepHours }))} h, strain ${f(avg(whoop.mapNotNull { it.strain }))}.")
        }
        if (t.football.isNotEmpty()) {
            val recent = t.football.count { it >= today.minusDays(28).toString() }
            if (recent > 0) appendLine("Football games in the last 4 weeks: $recent.")
        }

        // Food
        val days = (1..7).map { Nutrition.dayTotal(d, today.minusDays(it.toLong())) }.filter { it.kcal > 0 }
        val targets = Nutrition.targets(d, today)
        if (days.isNotEmpty() || targets != null) {
            appendLine()
            appendLine("FOOD: " + (if (days.isNotEmpty()) "logged ${days.size} of the last 7 days, avg ${days.map { it.kcal }.average().roundToInt()} kcal, " +
                "${days.map { it.protein }.average().roundToInt()} g protein. " else "not logged lately. ") +
                (targets?.let { "Targets ${it.kcal} kcal, ${it.protein} g protein." } ?: ""))
        }
        val weights = d.weighIns.toSortedMap().entries.toList().takeLast(6)
        if (weights.isNotEmpty()) appendLine("Weigh-ins: " + weights.joinToString(", ") { "${it.key} ${f(it.value)}" })

        // The app's own rule-based tips, so the coach can build on them.
        val tips = Coach.insights(d, today)
        if (tips.isNotEmpty()) {
            appendLine()
            appendLine("APP TIPS ALREADY SHOWN: " + tips.joinToString("; ") { it.title })
        }
    }.trim()

    const val SYSTEM_PROMPT = """You are BaxMax Coach, a strength and conditioning coach inside a personal training app.
Use only the data given; when something is missing, say what you'd need. Be direct and specific:
name exercises, sets, reps, rest and which routine. Prefer small, concrete changes over rewrites.
Keep answers under 250 words unless asked for more. Use plain English, short paragraphs or bullets, no tables.
You are not a doctor: for pain or injury, say to see a professional.

When you recommend adding an exercise to a routine, also put one line per change at the very end, exactly like:
ADD: <routine id> | <exercise name> | <sets> | <reps or seconds, e.g. 8-12 or 30s>
Use the routine ids shown in [id ...]. Use common exercise names."""

    /** Asks for daily food targets; the reply ends with a TARGETS line the app can apply. */
    const val TARGETS_REQUEST = "Set my daily food targets for my goal: calories, protein, carbs and fat. Use my body scans (lean mass, measured BMR), " +
        "training days and recovery. Explain in a few lines how you got there and how fast I should expect to move toward the goal, " +
        "and what would make you change them. End with one line exactly like: TARGETS: <kcal> | <protein g> | <carbs g> | <fat g>"

    const val ANALYSIS_REQUEST = "Analyse my last 4 weeks. What's going well, what isn't, and the 3 most useful changes to my routines and habits for the next 4 weeks."
}
