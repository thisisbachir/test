package com.seventyfivehard.tracker.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.domain.Life
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.Exercise
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Program
import com.seventyfivehard.tracker.program.RepUnit
import java.time.LocalDate

fun setText(set: SetLog, exercise: Exercise?): String {
    val reps = set.reps?.let { "$it${if (exercise?.unit == RepUnit.SECONDS) " s" else ""}" } ?: "–"
    return if (set.kg != null) "${Training.formatKg(set.kg)} kg × $reps" else reps
}

@Composable
fun TrainScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    TabPage(
        "Train",
        modifier,
        subtitle = programLine(data, today),
        action = {
            IconButton(onClick = { nav.push(Routes.PROGRAM) }) { Icon(Icons.Filled.Tune, "Program settings", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        WeekStrip(vm, data, today)

        SectionLabel("Today")
        UpNextCard(vm, data, today)

        SectionLabel("Guided routines")
        Panel(padding = 8.dp) {
            ListRow("Posture routine", subtitle = "8 moves, about 10 minutes, with hold timers", icon = Icons.Filled.SelfImprovement,
                tint = MaterialTheme.tones.calm, onClick = { nav.push(Routes.posture(today)) })
            RowDivider()
            val dose = Training.pelvicDose(Training.week(data.training, today))
            ListRow("Pelvic floor timer", subtitle = "${dose.slowHolds} × ${dose.holdSec} s holds · ${dose.position.lowercase()}",
                icon = Icons.Filled.Timer, tint = MaterialTheme.tones.info, onClick = { nav.push(Routes.pelvic(today)) })
        }

        Program.sessions.values.forEach { session ->
            SectionLabel("${session.day.title} · ${session.day.focus}")
            Panel(padding = 8.dp) {
                session.exercises.forEachIndexed { i, ex ->
                    val history = Training.exerciseHistory(data.training, ex.id)
                    val best = history.maxWithOrNull(compareBy({ it.best.kg ?: Double.NEGATIVE_INFINITY }, { it.best.reps ?: 0 }))
                    ListRow(
                        ex.name,
                        subtitle = best?.let { "Best ${setText(it.best, ex)} · ${ex.targetLabel}" } ?: ex.targetLabel,
                        onClick = { nav.push(Routes.exercise(ex.id)) },
                        trailing = { Chevron() },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    if (i < session.exercises.lastIndex) RowDivider(inset = 8.dp)
                }
            }
        }
    }
}

/** Monday to Sunday at a glance: what's planned and what's done. Tap a day to open it. */
@Composable
private fun WeekStrip(vm: TrackerViewModel, data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val monday = Life.weekStart(today)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (0..6).forEach { i ->
            val date = monday.plusDays(i.toLong())
            val key = date.toString()
            val plan = Training.plan(date)
            val session = (plan as? PlanDay.Gym)?.let { p -> data.training.sessions.lastOrNull { it.date == key && it.day == p.day.name } }
            val done = session?.finished == true || (plan !is PlanDay.Gym && key in data.training.posture)
            val isToday = date == today
            val past = !date.isAfter(today)
            val label = when (plan) {
                is PlanDay.Gym -> plan.day.title.replace("Upper ", "Up ").replace("Lower ", "Lo ")
                PlanDay.FootballOrPosture -> if (key in data.training.football) "Football" else "Posture"
                PlanDay.RestOrWalk -> "Rest"
            }
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.tones.cardBorder, MaterialTheme.shapes.medium)
                    .clickable(enabled = past) {
                        if (plan is PlanDay.Gym) nav.push(Routes.session(vm.openSession(date, plan.day))) else nav.push(Routes.posture(date))
                    }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val fg = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                val dim = if (isToday) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                Text(date.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelMedium, color = dim)
                Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleMedium, color = fg)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    when {
                        done -> Box(Modifier.size(18.dp).clip(CircleShape).background(MaterialTheme.tones.success), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Check, "Done", tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(13.dp))
                        }
                        key in data.training.football -> Icon(Icons.Filled.SportsSoccer, "Football", tint = if (isToday) fg else Palette.Outdoor, modifier = Modifier.size(16.dp))
                        plan is PlanDay.Gym -> Icon(Icons.Filled.FitnessCenter, null, tint = dim, modifier = Modifier.size(16.dp))
                        else -> Box(Modifier.size(6.dp).clip(CircleShape).background(dim))
                    }
                }
                Text(label, style = MaterialTheme.typography.labelSmall, color = dim, maxLines = 1)
            }
        }
    }
}

@Composable
fun ProgramScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val start = Training.start(data.training)
    DetailScreen("Program", modifier, subtitle = programLine(data, today)) {
        SectionLabel("Start date")
        Panel {
            Text("Week 1 starts ${start.format(shortDay)}", style = MaterialTheme.typography.titleMedium)
            Text("12 weeks, deload in week 7. Pick a Monday so the weekly split lines up.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                DatePickerDialog(context, { _, y, m, d -> vm.setProgramStart(LocalDate.of(y, m + 1, d)) },
                    start.year, start.monthValue - 1, start.dayOfMonth).show()
            }) { Text("Change start date") }
        }

        SectionLabel("12 weeks")
        Panel {
            (1..Program.WEEKS).forEach { w ->
                val monday = start.plusWeeks(w - 1L)
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("Week $w", Modifier.width(80.dp), fontWeight = if (Training.week(data.training, today) == w) FontWeight.Bold else null)
                    Text(monday.format(shortDay), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (Training.isDeload(w)) Badge("Deload", MaterialTheme.tones.warningText)
                }
            }
        }

        SectionLabel("Weekly split")
        Panel {
            Program.weekly.forEach { (dow, plan) ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(dow.name.take(3).lowercase().replaceFirstChar { it.uppercase() }, Modifier.width(52.dp))
                    Text(when (plan) {
                        is PlanDay.Gym -> "${plan.day.title}: ${plan.day.focus}"
                        PlanDay.FootballOrPosture -> "Football or rest, plus the posture routine"
                        PlanDay.RestOrWalk -> "Rest or a 30-45 min walk"
                    }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        SectionLabel("Pelvic floor progression")
        Panel {
            Program.pelvicDoses.forEach { d ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text("Weeks ${d.weeks.first}-${d.weeks.last} · ${d.position}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${d.slowHolds} x ${d.holdSec} s on / ${d.holdRestSec} s off" +
                            (if (d.longHolds > 0) " + ${d.longHolds} x ${d.longHoldSec} s" else "") +
                            " · ${d.quickFlicks} quick flicks · ${d.reverseKegels} x ${d.reverseSec} s reverse kegels",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text("2-3 sets a day. Breathe normally, never hold your breath or push down.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }

        SectionLabel("Rules of progression")
        Text(
            "• When every set reaches the top of its range, add weight: +2.5 kg upper body, +5 kg squats and deadlifts.\n" +
                "• Stalled for 3 sessions? Drop 10% and build back up.\n" +
                "• End every set with 1-2 good reps in the tank.\n" +
                "• Football the day before a leg session: cut one set from each leg exercise.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text("Edit exercises in program/Program.kt. History is kept by exercise id.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

