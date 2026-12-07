package com.seventyfivehard.tracker.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    return if (set.kg != null) "${Training.formatKg(set.kg)} kg x $reps" else reps
}

@Composable
fun TrainScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val week = Training.week(data.training, today)
    TabPage("Train", modifier, subtitle = programLine(data, today)) {
        if (Training.isDeload(week)) {
            Spacer(Modifier.height(12.dp))
            Panel {
                Text("Deload week", style = MaterialTheme.typography.titleMedium, color = Palette.Reading)
                Text("Same exercises at about 60% of the usual weight and half the sets. Push again in weeks 8-12.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionLabel("Today")
        TodayTrainingCard(vm, data, today)

        SectionLabel("This week")
        Panel {
            val monday = Life.weekStart(today)
            (0..6).forEach { i -> WeekDayRow(vm, data, monday.plusDays(i.toLong()), today) }
        }

        SectionLabel("Routines")
        Panel {
            RoutineRow(Icons.Filled.SelfImprovement, "Posture routine", "10 min, guided, with timers") { nav.push(Routes.posture(today)) }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            RoutineRow(Icons.Filled.Timer, "Pelvic floor timer", "This week's dose, full screen") { nav.push(Routes.pelvic(today)) }
        }

        SectionLabel("Exercises and history")
        Panel {
            Program.sessions.values.forEach { session ->
                Text(session.day.title.uppercase(), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                session.exercises.forEach { ex ->
                    val best = Training.exerciseHistory(data.training, ex.id).maxWithOrNull(compareBy({ it.best.kg ?: Double.NEGATIVE_INFINITY }, { it.best.reps ?: 0 }))
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { nav.push(Routes.exercise(ex.id)) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ex.name, Modifier.weight(1f))
                        Text(best?.let { "Best ${setText(it.best, ex)}" } ?: ex.targetLabel,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        TextButton(onClick = { nav.push(Routes.PROGRAM) }) {
            Icon(Icons.Filled.Tune, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Program settings and start date")
        }
    }
}

@Composable
private fun RoutineRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeekDayRow(vm: TrackerViewModel, data: AppData, date: LocalDate, today: LocalDate) {
    val nav = LocalNav.current
    val key = date.toString()
    val plan = Training.plan(date)
    val session = (plan as? PlanDay.Gym)?.let { p -> data.training.sessions.lastOrNull { it.date == key && it.day == p.day.name } }
    val past = !date.isAfter(today)
    val label = when (plan) {
        is PlanDay.Gym -> plan.day.title
        PlanDay.FootballOrPosture -> "Football or rest + posture"
        PlanDay.RestOrWalk -> "Rest or walk"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = past) {
                if (plan is PlanDay.Gym) nav.push(Routes.session(vm.openSession(date, plan.day))) else nav.push(Routes.posture(date))
            }
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            date.format(shortDay),
            Modifier.width(92.dp),
            fontWeight = if (date == today) FontWeight.Bold else null,
            color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        Text(label, Modifier.weight(1f), color = if (past) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        if (key in data.training.football) Icon(Icons.Filled.SportsSoccer, "Football", Modifier.size(18.dp), tint = Palette.Outdoor)
        val done = session?.finished == true || (plan !is PlanDay.Gym && key in data.training.posture)
        if (done) Icon(Icons.Filled.CheckCircle, "Done", Modifier.padding(start = 6.dp).size(20.dp), tint = Palette.Done)
        else if (session != null) Text(" in progress", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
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
                    if (Training.isDeload(w)) Badge("Deload", Palette.Reading)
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

