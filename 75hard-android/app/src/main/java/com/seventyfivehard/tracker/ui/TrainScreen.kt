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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.domain.Life
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.Exercise
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Program
import com.seventyfivehard.tracker.program.RepUnit
import com.seventyfivehard.tracker.program.SessionDay
import java.time.LocalDate
import kotlin.math.roundToInt

fun setText(set: SetLog, exercise: Exercise?): String {
    val reps = set.reps?.let { "$it${if (exercise?.unit == RepUnit.SECONDS) " s" else ""}" } ?: "–"
    return if (set.kg != null) "${Training.formatKg(set.kg)} kg × $reps" else reps
}

fun formatVolume(kg: Double): String = when {
    kg >= 10_000 -> "%.1f t".format(kg / 1000)
    else -> "%,d kg".format(kg.roundToInt())
}

fun formatMinutes(min: Int?): String = when {
    min == null -> "–"
    min >= 60 -> "${min / 60} h ${min % 60} min"
    else -> "$min min"
}

@Composable
fun TrainScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val t = data.training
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

        // This week at a glance
        val monday = Life.weekStart(today)
        val week = remember(t.sessions, monday) { Training.finishedSessions(t, monday, monday.plusDays(6)) }
        SectionLabel("This week")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("${week.size}/4", "workouts", Modifier.weight(1f))
            StatTile(formatVolume(week.sumOf { Training.volume(it) }), "lifted", Modifier.weight(1f))
            val streak = remember(t.sessions, today) { Training.weekStreak(t, today) }
            StatTile("$streak", if (streak == 1) "week streak" else "weeks in a row", Modifier.weight(1f))
        }

        var pastDate by remember { mutableStateOf<LocalDate?>(null) }
        val context = LocalContext.current
        SectionLabel("Routines", action = "Log a past workout", onAction = {
            val y = today.minusDays(1)
            DatePickerDialog(context, { _, yy, m, d -> pastDate = LocalDate.of(yy, m + 1, d) }, y.year, y.monthValue - 1, y.dayOfMonth).apply {
                datePicker.maxDate = System.currentTimeMillis()
            }.show()
        })
        pastDate?.let { date ->
            AlertDialog(
                onDismissRequest = { pastDate = null },
                title = { Text("Which workout on ${date.format(shortDay)}?") },
                text = {
                    Column {
                        SessionDay.entries.forEach { d ->
                            ListRow(d.title, subtitle = d.focus, onClick = {
                                pastDate = null
                                nav.push(Routes.session(vm.openSession(date, d)))
                            })
                        }
                        Text("Tick the sets you did, then Finish. Duration isn't recorded for past days.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { pastDate = null }) { Text("Cancel") } },
            )
        }
        val todayDay = Training.gymDay(t, today)
        SessionDay.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { day -> RoutineCard(data, day, isToday = day == todayDay, modifier = Modifier.weight(1f)) }
            }
        }

        SectionLabel("Guided")
        Panel(padding = 8.dp) {
            val key = today.toString()
            ListRow("Posture routine", subtitle = "8 moves · about 10 min · hold timers", icon = Icons.Filled.SelfImprovement,
                tint = MaterialTheme.tones.calm, onClick = { nav.push(Routes.posture(today)) },
                trailing = { if (key in t.posture) CheckDot(true) else Chevron() }, modifier = Modifier.padding(horizontal = 8.dp))
            RowDivider(inset = 62.dp)
            val sets = Training.pelvicSets(t, today)
            ListRow("Pelvic floor", subtitle = "$sets of ${Program.PELVIC_SETS_TARGET} sets today · plus practices from the book",
                icon = Icons.Filled.Timer, tint = MaterialTheme.tones.info, onClick = { nav.push(Routes.pelvic(today)) },
                trailing = { if (sets >= Program.PELVIC_SETS_TARGET) CheckDot(true) else Chevron() }, modifier = Modifier.padding(horizontal = 8.dp))
        }

        val history = remember(t.sessions) { t.sessions.filter { it.finished }.sortedWith(compareByDescending<WorkoutSession> { it.date }.thenByDescending { it.id }) }
        SectionLabel("Muscles this week")
        RecoveryInsight(data, today)
        MuscleCard(data, today)
        Panel(padding = 8.dp) {
            val prs = remember(t.sessions) { Training.personalBests(t) }
            ListRow("Personal records", subtitle = if (prs.isEmpty()) "Your best lifts show up after a workout" else "${prs.size} lifts · best sets and estimated 1RM",
                icon = Icons.Filled.EmojiEvents, tint = MaterialTheme.tones.warning, onClick = { nav.push(Routes.RECORDS) },
                modifier = Modifier.padding(horizontal = 8.dp))
        }

        SectionLabel("Workout calendar")
        CalendarCard(data, today)

        SectionLabel("History")
        if (history.isEmpty()) {
            Panel {
                Text("Finished workouts show up here, with time, weight lifted and new records.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Panel(padding = 8.dp) {
                history.take(8).forEachIndexed { i, s ->
                    HistoryRow(data, s) { nav.push(Routes.summary(s.id)) }
                    if (i < minOf(history.size, 8) - 1) RowDivider(inset = 62.dp)
                }
            }
        }
    }
}

@Composable
private fun RoutineCard(data: AppData, day: SessionDay, isToday: Boolean, modifier: Modifier) {
    val nav = LocalNav.current
    val program = Program.sessions.getValue(day)
    val last = data.training.sessions.filter { it.finished && it.day == day.name }.maxByOrNull { it.date }
    Panel(modifier, onClick = { nav.push(Routes.routine(day)) }, padding = 14.dp, highlight = if (isToday) MaterialTheme.colorScheme.primary else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(day.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (isToday) Badge("Today")
        }
        Text(day.focus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Text("${program.exercises.size} exercises", style = MaterialTheme.typography.labelLarge)
        Text(
            last?.let { "Last: " + LocalDate.parse(it.date).format(shortDay) } ?: "Not done yet",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryRow(data: AppData, s: WorkoutSession, onClick: () -> Unit) {
    val day = SessionDay.valueOf(s.day)
    val records = remember(data.training.sessions, s.id) { Training.records(data.training, s).size }
    ListRow(
        day.title,
        subtitle = listOfNotNull(
            LocalDate.parse(s.date).format(shortDay),
            Training.minutes(s, 0)?.let { formatMinutes(it) },
            formatVolume(Training.volume(s)),
        ).joinToString(" · "),
        icon = Icons.Filled.FitnessCenter,
        tint = MaterialTheme.colorScheme.primary,
        onClick = onClick,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (records > 0) Badge("$records PR", MaterialTheme.tones.warningText)
                Chevron()
            }
        },
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

/** A routine before you start it: every exercise with its target and your last numbers. */
@Composable
fun RoutineScreen(vm: TrackerViewModel, data: AppData, day: SessionDay, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val program = Program.sessions.getValue(day)
    val todaySession = data.training.sessions.lastOrNull { it.date == today.toString() && it.day == day.name }
    val plannedToday = Training.plan(data.training, today)
    DetailScreen(
        day.title,
        modifier,
        subtitle = "${day.focus} · ${program.exercises.size} exercises · about 60 min",
        bottomBar = {
            Surface(color = androidx.compose.ui.graphics.Color.Transparent) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (todaySession == null && plannedToday != PlanDay.Gym(day)) {
                        Text("Today's plan is ${planLabel(plannedToday)}. Starting this makes ${day.title} today's workout; the rest of the week stays as planned.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp))
                    }
                    when {
                        todaySession?.finished == true -> BigButton("View today's workout", { nav.push(Routes.summary(todaySession.id)) }, icon = Icons.Filled.CheckCircle)
                        todaySession != null -> BigButton("Continue workout", { nav.push(Routes.session(todaySession.id)) }, icon = Icons.Filled.PlayArrow)
                        else -> BigButton("Start ${day.title} now", {
                            vm.setDayPlan(today, PlanDay.Gym(day))
                            nav.push(Routes.session(vm.openSession(today, day)))
                        }, icon = Icons.Filled.PlayArrow)
                    }
                }
            }
        },
    ) {
        SectionLabel("Main lifts")
        Panel(padding = 8.dp) {
            program.exercises.forEachIndexed { i, ex ->
                val best = remember(data.training.sessions, ex.id) { Training.exerciseHistory(data.training, ex.id).lastOrNull() }
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { nav.push(Routes.exercise(ex.id)) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ex.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            ex.targetLabel + (if (ex.supersetWithNext) " · superset with next" else "") +
                                (best?.let { " · last ${setText(it.best, ex)}" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Chevron()
                }
                if (i < program.exercises.lastIndex) RowDivider(inset = 52.dp)
            }
        }
        SectionLabel("Abs finisher")
        Panel(padding = 8.dp) {
            listOf("A" to program.abs.a, "B" to program.abs.b).forEach { (letter, e) ->
                ListRow("$letter · ${e.name}", subtitle = "${program.abs.rounds} rounds · ${e.targetLabel.substringAfter("x ")}",
                    onClick = { nav.push(Routes.exercise(e.id)) }, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
        Text("Before: 10 min posture warm-up. After: one pelvic floor set.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** After Finish: time, weight lifted, new records and a note. */
@Composable
fun WorkoutSummaryScreen(vm: TrackerViewModel, data: AppData, sessionId: Long, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val s = data.training.sessions.firstOrNull { it.id == sessionId }
    if (s == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val day = SessionDay.valueOf(s.day)
    val records = remember(data.training.sessions, s.id) { Training.records(data.training, s) }
    var note by remember(s.id) { mutableStateOf(s.note) }
    DetailScreen(
        "Workout summary",
        modifier,
        subtitle = "${day.title} · ${LocalDate.parse(s.date).format(shortDay)}",
        bottomBar = {
            Surface(color = androidx.compose.ui.graphics.Color.Transparent) {
                BigButton("Done", { nav.pop() }, Modifier.fillMaxWidth().padding(16.dp))
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            IconBubble(if (records.isNotEmpty()) Icons.Filled.EmojiEvents else Icons.Filled.CheckCircle,
                if (records.isNotEmpty()) MaterialTheme.tones.warning else MaterialTheme.tones.success, size = 72.dp)
            Spacer(Modifier.height(10.dp))
            Text(if (s.finished) "Workout complete" else "Workout in progress", style = MaterialTheme.typography.headlineSmall)
            Text(
                when (records.size) {
                    0 -> "Week ${s.week} of ${Program.WEEKS}${if (s.deload) " · deload" else ""}"
                    1 -> "1 new personal record"
                    else -> "${records.size} new personal records"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(formatMinutes(Training.minutes(s, System.currentTimeMillis())), "duration", Modifier.weight(1f))
            StatTile(formatVolume(Training.volume(s)), "lifted", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("${Training.doneSetCount(s)}", "sets done", Modifier.weight(1f))
            StatTile("${records.size}", "records", Modifier.weight(1f), accent = if (records.isNotEmpty()) MaterialTheme.tones.warningText else MaterialTheme.colorScheme.onSurface)
        }

        if (records.isNotEmpty()) {
            SectionLabel("New records")
            Panel(padding = 8.dp) {
                records.forEach { r ->
                    val ex = Program.exercise(r.exerciseId)
                    ListRow(
                        ex?.name ?: r.exerciseId,
                        subtitle = "${setText(r.best, ex)}" + (r.previous?.let { " · was ${setText(it, ex)}" } ?: ""),
                        icon = Icons.Filled.EmojiEvents,
                        tint = MaterialTheme.tones.warning,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
        }

        SectionLabel("Exercises")
        Panel(padding = 8.dp) {
            s.exercises.forEach { log ->
                val ex = Program.exercise(log.exerciseId)
                val done = Training.doneSets(log)
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ex?.name ?: log.exerciseId, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (done.isEmpty()) "Skipped" else done.joinToString("   ") { setText(it, ex) },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (done.isEmpty()) MaterialTheme.tones.danger else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text("${done.size}/${log.sets.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        SectionLabel("Notes")
        OutlinedTextField(
            value = note,
            onValueChange = { v -> note = v; vm.updateSession(s.id) { it.copy(note = v) } },
            placeholder = { Text("How did it feel? Sleep, energy, anything that hurt") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
        if (s.finished) {
            TextButton(onClick = { vm.reopenSession(s.id); nav.pop(); nav.push(Routes.session(s.id)) }, modifier = Modifier.padding(top = 8.dp)) {
                Icon(Icons.Filled.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Edit the logged sets")
            }
        }
        val context = LocalContext.current
        TextButton(onClick = {
            val d = LocalDate.parse(s.date)
            DatePickerDialog(context, { _, y, m, dd -> vm.moveSession(s.id, LocalDate.of(y, m + 1, dd)) }, d.year, d.monthValue - 1, d.dayOfMonth).apply {
                datePicker.maxDate = System.currentTimeMillis()
            }.show()
        }) {
            Icon(Icons.Filled.EditCalendar, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Move to another date")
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
            val plan = Training.plan(data.training, date)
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
                    .then(
                        if (isToday) Modifier.background(Brush.verticalGradient(Holo.deep))
                        else Modifier.background(MaterialTheme.tones.glass).border(1.dp, MaterialTheme.tones.glassBorder, MaterialTheme.shapes.medium),
                    )
                    .clickable(enabled = past) {
                        when {
                            session?.finished == true -> nav.push(Routes.summary(session.id))
                            plan is PlanDay.Gym -> nav.push(Routes.session(vm.openSession(date, plan.day)))
                            else -> nav.push(Routes.posture(date))
                        }
                    }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val fg = if (isToday) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface
                val dim = if (isToday) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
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

        SectionLabel("Workout screen")
        Panel(padding = 8.dp) {
            val t = data.training
            SwitchRow("One exercise at a time", "Big focus view with Prev and Next. Off: every exercise in one list.", t.focusMode) { on ->
                vm.updateTraining { it.copy(focusMode = on) }
            }
            RowDivider(inset = 8.dp)
            SwitchRow("Reps in reserve (RIR)", "How many more reps you had left, per set. The program aims for 1-2.", t.trackRir) { on ->
                vm.updateTraining { it.copy(trackRir = on) }
            }
        }

        SectionLabel("Your gym")
        Panel {
            val t = data.training
            var bar by remember(t.barKg) { mutableStateOf(Training.formatKg(t.barKg)) }
            NumField("Bar weight", bar, { v -> bar = v; v.toDoubleOrNull()?.takeIf { it in 5.0..40.0 }?.let { kg -> vm.updateTraining { it.copy(barKg = kg) } } },
                Modifier.fillMaxWidth(), suffix = "kg")
            Text("Plates you have", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25, 0.5).forEach { p ->
                    val on = p in t.plates
                    FilterChip(selected = on, onClick = {
                        vm.updateTraining { it.copy(plates = if (on) it.plates - p else (it.plates + p).sortedDescending()) }
                    }, label = { Text("${Training.formatKg(p)} kg") })
                }
            }
            Text("Used for the plates-per-side line on barbell lifts and the warm-up sets.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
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



fun planLabel(plan: PlanDay): String = when (plan) {
    is PlanDay.Gym -> plan.day.title
    PlanDay.FootballOrPosture -> "posture or football"
    PlanDay.RestOrWalk -> "rest"
}

@Composable
fun ChangeButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.Filled.SwapHoriz, null, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Change")
    }
}

/** Choose what a day holds: any of the four routines, the posture routine, or rest. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanPickerSheet(data: AppData, date: LocalDate, onPick: (PlanDay) -> Unit, onDismiss: () -> Unit) {
    val current = Training.plan(data.training, date)
    val planned = Training.plan(date)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Text("What are you doing today?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 4.dp))
            Text("Only today changes. The rest of the week keeps its plan.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
            Spacer(Modifier.height(8.dp))
            val options: List<Triple<PlanDay, String, String>> = SessionDay.entries.map { d ->
                val last = data.training.sessions.filter { it.finished && it.day == d.name }.maxByOrNull { it.date }
                Triple(PlanDay.Gym(d) as PlanDay, d.title, d.focus + (last?.let { " · last " + LocalDate.parse(it.date).format(shortDay) } ?: ""))
            } + listOf(
                Triple(PlanDay.FootballOrPosture, "Posture routine", "10 min guided, or football"),
                Triple(PlanDay.RestOrWalk, "Rest day", "Rest or a 30-45 min walk"),
            )
            options.forEach { (plan, title, subtitle) ->
                val selected = plan == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onPick(plan) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBubble(
                        when (plan) {
                            is PlanDay.Gym -> Icons.Filled.FitnessCenter
                            PlanDay.FootballOrPosture -> Icons.Filled.SelfImprovement
                            PlanDay.RestOrWalk -> Icons.Filled.Bedtime
                        },
                        if (plan is PlanDay.Gym) MaterialTheme.colorScheme.primary else MaterialTheme.tones.calm,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            if (plan == planned) {
                                Spacer(Modifier.width(8.dp))
                                Badge("Planned", MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected) Icon(Icons.Filled.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onChange(!checked) }.padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
