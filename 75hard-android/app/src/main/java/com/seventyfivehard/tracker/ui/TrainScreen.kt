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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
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
import com.seventyfivehard.tracker.program.Plans
import com.seventyfivehard.tracker.data.Routine
import java.time.LocalDate
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

fun setText(set: SetLog, exercise: Exercise?): String {
    val reps = set.reps?.let { "$it${if (exercise?.unit == RepUnit.SECONDS) " s" else ""}" } ?: "–"
    return if (set.kg != null) "${Training.formatKg(set.kg)} kg × $reps" else reps
}

fun formatVolume(kg: Double): String = when {
    kg >= 10_000 -> "%.1f t".format(kg / 1000)
    else -> "%,d kg".format(kg.roundToInt())
}

/** Weight lifted for a small tile: the number, and a label carrying the unit. */
fun volumeTile(kg: Double): Pair<String, String> =
    if (kg >= 10_000) "%.1f".format(kg / 1000) to "tonnes lifted" else "%,d".format(kg.roundToInt()) to "kg lifted"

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
            IconButton(onClick = { nav.push(Routes.PLAN) }) { Icon(Icons.Filled.Tune, "Plan and routines", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        WeekStrip(vm, data, today)
        RotationPreview(data, today)

        SectionLabel("Today")
        UpNextCard(vm, data, today)

        CoachCard(data, today)

        // This week at a glance
        val monday = Life.weekStart(today)
        val week = remember(t.sessions, monday) { Training.finishedSessions(t, monday, monday.plusDays(6)) }
        SectionLabel("This week")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("${week.size}/${Training.sessionsPerWeek(t)}", "workouts", Modifier.weight(1f))
            volumeTile(week.sumOf { Training.volume(it) }).let { (v, l) -> StatTile(v, l, Modifier.weight(1f)) }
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
                        Plans.active(t).routines.forEach { r ->
                            ListRow(r.name, subtitle = r.focus.ifBlank { "${r.items.size} exercises" }, onClick = {
                                pastDate = null
                                nav.push(Routes.session(vm.openSession(date, r.id)))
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
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Plans.active(t).routines.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { r -> RoutineCard(data, r, isToday = r.id == todayDay, modifier = Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Panel(padding = 8.dp, modifier = Modifier.padding(top = 10.dp)) {
            ListRow("Plan and routines", subtitle = Plans.active(t).name, icon = Icons.Filled.EditNote,
                onClick = { nav.push(Routes.PLAN) }, modifier = Modifier.padding(horizontal = 8.dp))
            RowDivider(inset = 62.dp)
            ListRow("Exercise library", subtitle = "Search ${"%,d".format(com.seventyfivehard.tracker.program.Library.all(t.customExercises).size)} exercises by muscle and equipment",
                icon = Icons.Filled.Search, tint = MaterialTheme.tones.info,
                onClick = { nav.push(Routes.library()) }, modifier = Modifier.padding(horizontal = 8.dp))
        }

        SectionLabel("Guided")
        Panel(padding = 8.dp) {
            val key = today.toString()
            ListRow("Posture routine", subtitle = "8 moves · about 10 min · hold timers", icon = Icons.Filled.SelfImprovement,
                tint = MaterialTheme.tones.calm, onClick = { nav.push(Routes.posture(today)) },
                trailing = { if (key in t.posture) CheckDot(true) else Chevron() }, modifier = Modifier.padding(horizontal = 8.dp))
            RowDivider(inset = 62.dp)
            val sets = Training.pelvicSets(t, today)
            ListRow("Pelvic floor", subtitle = "$sets of ${Program.PELVIC_SETS_TARGET} sets today · plus breathing practices",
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
private fun RoutineCard(data: AppData, routine: Routine, isToday: Boolean, modifier: Modifier) {
    val nav = LocalNav.current
    val last = data.training.sessions.filter { it.finished && it.day == routine.id }.maxByOrNull { it.date }
    Panel(modifier, onClick = { nav.push(Routes.routine(routine.id)) }, padding = 14.dp, highlight = if (isToday) MaterialTheme.colorScheme.primary else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(routine.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (isToday) Badge("Today")
        }
        Text(routine.focus.ifBlank { " " }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        Text("${routine.items.size} exercises", style = MaterialTheme.typography.labelLarge)
        Text(
            last?.let { "Last: " + LocalDate.parse(it.date).format(shortDay) } ?: "Not done yet",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HistoryRow(data: AppData, s: WorkoutSession, onClick: () -> Unit) {
    val records = remember(data.training.sessions, s.id) { Training.records(data.training, s).size }
    ListRow(
        Plans.routineName(data.training, s.day, s.name),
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
fun RoutineScreen(vm: TrackerViewModel, data: AppData, routineId: String, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val t = data.training
    val routine = remember(t.plan, t.customExercises, routineId) { Plans.resolve(t, routineId) }
    if (routine == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val plan = Plans.active(t)
    val todaySession = t.sessions.lastOrNull { it.date == today.toString() && it.day == routineId }
    val plannedToday = Training.plan(t, today, today)
    DetailScreen(
        routine.name,
        modifier,
        subtitle = listOf(routine.focus, "${routine.exercises.size} exercises", "about ${estimateMinutes(routine)} min")
            .filter { it.isNotBlank() }.joinToString(" · "),
        actions = {
            IconButton(onClick = { nav.push(Routes.routineEdit(routineId)) }) {
                Icon(Icons.Filled.Edit, "Edit routine", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        bottomBar = {
            Surface(color = androidx.compose.ui.graphics.Color.Transparent) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    if (todaySession == null && plannedToday != PlanDay.Gym(routineId)) {
                        Text("Today's plan is ${planLabel(t, plannedToday)}. Starting this makes ${routine.name} today's workout; the rest of the week stays as planned.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp))
                    }
                    when {
                        todaySession?.finished == true -> BigButton("View today's workout", { nav.push(Routes.summary(todaySession.id)) }, icon = Icons.Filled.CheckCircle)
                        todaySession != null -> BigButton("Continue workout", { nav.push(Routes.session(todaySession.id)) }, icon = Icons.Filled.PlayArrow)
                        routine.exercises.isEmpty() -> BigButton("Add exercises", { nav.push(Routes.routineEdit(routineId)) }, icon = Icons.Filled.Add)
                        else -> BigButton("Start ${routine.name} now", {
                            vm.setDayPlan(today, PlanDay.Gym(routineId))
                            nav.push(Routes.session(vm.openSession(today, routineId)))
                        }, icon = Icons.Filled.PlayArrow)
                    }
                }
            }
        },
    ) {
        SectionLabel("Exercises")
        if (routine.exercises.isEmpty()) {
            Panel {
                Text("No exercises yet. Tap the pencil to add some from the library.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else Panel(padding = 8.dp) {
            routine.exercises.forEachIndexed { i, ex ->
                val best = remember(t.sessions, ex.id) { Training.exerciseHistory(t, ex.id).lastOrNull() }
                val inSuperset = ex.supersetWithNext || routine.exercises.getOrNull(i - 1)?.supersetWithNext == true
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { nav.push(Routes.exercise(ex.id)) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape)
                            .background(if (inSuperset) MaterialTheme.tones.info.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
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
                if (i < routine.exercises.lastIndex) RowDivider(inset = 52.dp)
            }
        }
        val extras = listOfNotNull(
            "Before: 10 min posture warm-up.".takeIf { plan.postureWarmup },
            "After: one pelvic floor set.".takeIf { plan.pelvicCooldown },
        )
        if (extras.isNotEmpty()) {
            Text(extras.joinToString(" "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
        }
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
    val t = data.training
    val records = remember(data.training.sessions, s.id) { Training.records(data.training, s) }
    var note by remember(s.id) { mutableStateOf(s.note) }
    DetailScreen(
        "Workout summary",
        modifier,
        subtitle = "${Plans.routineName(t, s.day, s.name)} · ${LocalDate.parse(s.date).format(shortDay)}",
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
                    0 -> "Week ${s.week}${Plans.active(t).weeks?.let { " of $it" } ?: ""}${if (s.deload) " · deload" else ""}"
                    1 -> "1 new personal record"
                    else -> "${records.size} new personal records"
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(formatMinutes(Training.minutes(s, System.currentTimeMillis())), "duration", Modifier.weight(1f))
            volumeTile(Training.volume(s)).let { (v, l) -> StatTile(v, l, Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("${Training.doneSetCount(s)}", "sets done", Modifier.weight(1f))
            StatTile("${records.size}", "records", Modifier.weight(1f), accent = if (records.isNotEmpty()) MaterialTheme.tones.warningText else MaterialTheme.colorScheme.onSurface)
        }

        if (s.finished) ShareWorkoutPanel(vm, data, s, records)

        if (records.isNotEmpty()) {
            SectionLabel("New records")
            Panel(padding = 8.dp) {
                records.forEach { r ->
                    val ex = libraryExercise(t, r.exerciseId)
                    ListRow(
                        ex.name,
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
                val ex = Training.exerciseFor(t, s.day, log)
                val done = Training.doneSets(log)
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ex.name, style = MaterialTheme.typography.bodyLarge)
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

/** Rotation plans have no fixed days: say what comes next instead. */
@Composable
private fun RotationPreview(data: AppData, today: LocalDate) {
    val t = data.training
    val plan = Plans.active(t)
    if (plan.mode != com.seventyfivehard.tracker.data.ScheduleMode.ROTATION) return
    val order = plan.rotation.filter { id -> plan.routines.any { it.id == id } }
    if (order.isEmpty()) return
    // The next one after everything finished up to and including today.
    val first = Training.nextInRotation(t, today.plusDays(1)) ?: order.first()
    val start = order.indexOf(first).coerceAtLeast(0)
    val upcoming = (0 until minOf(3, order.size)).map { Plans.routineName(t, order[(start + it) % order.size]) }
    Text(
        "Up next: " + upcoming.joinToString(", then ") + ". Train on any day; nothing gets skipped.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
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
            val plan = Training.plan(data.training, date, today)
            val session = (plan as? PlanDay.Gym)?.let { p -> data.training.sessions.lastOrNull { it.date == key && it.day == p.routine } }
            val done = session?.finished == true || (plan !is PlanDay.Gym && key in data.training.posture)
            val isToday = date == today
            val past = !date.isAfter(today)
            val label = when (plan) {
                is PlanDay.Gym -> shortRoutineName(Plans.routineName(data.training, plan.routine, session?.name))
                PlanDay.FootballOrPosture -> if (key in data.training.football) "Football" else "Posture"
                PlanDay.RestOrWalk -> if (date.isAfter(today) && Plans.active(data.training).mode == com.seventyfivehard.tracker.data.ScheduleMode.ROTATION) "" else "Rest"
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
                            plan is PlanDay.Gym -> nav.push(Routes.session(vm.openSession(date, plan.routine)))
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
fun ChangeButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.Filled.SwapHoriz, null, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Change")
    }
}

/** Choose what a day holds: any routine of the plan, the posture routine, or rest. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanPickerSheet(data: AppData, date: LocalDate, onPick: (PlanDay) -> Unit, onDismiss: () -> Unit) {
    val current = Training.plan(data.training, date)
    val planned = Training.basePlan(data.training, date).takeIf { Plans.active(data.training).mode == com.seventyfivehard.tracker.data.ScheduleMode.WEEKLY }
        ?: Training.nextInRotation(data.training, date)?.let { PlanDay.Gym(it) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Text("What are you doing today?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 4.dp))
            Text("Only today changes. The rest of the week keeps its plan.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
            Spacer(Modifier.height(8.dp))
            val options: List<Triple<PlanDay, String, String>> = Plans.active(data.training).routines.map { r ->
                val last = data.training.sessions.filter { it.finished && it.day == r.id }.maxByOrNull { it.date }
                Triple(PlanDay.Gym(r.id) as PlanDay, r.name, listOfNotNull(r.focus.ifBlank { null }, last?.let { "last " + LocalDate.parse(it.date).format(shortDay) }).joinToString(" · "))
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

/** Make a picture of this workout for social media: headline, routine, date and a few general numbers. */
@Composable
private fun ShareWorkoutPanel(vm: TrackerViewModel, data: AppData, s: WorkoutSession, records: List<Training.Record>) {
    val context = LocalContext.current
    val t = data.training
    var story by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(true) }
    var showLifted by remember { mutableStateOf(true) }
    var showSets by remember { mutableStateOf(records.isEmpty()) }
    var showRecords by remember { mutableStateOf(records.isNotEmpty()) }
    val headline = t.shareHeadline
    val minutes = Training.minutes(s, System.currentTimeMillis())

    // Your own photo for the background: taken now or picked from the gallery. Kept only in the cache.
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    fun newPhotoFile(): java.io.File {
        val dir = java.io.File(context.cacheDir, "sharephoto").apply { mkdirs() }
        dir.listFiles()?.filter { it.path != photoPath }?.forEach { it.delete() }
        return java.io.File(dir, "photo-${System.currentTimeMillis()}.jpg")
    }
    val camera = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        val p = pendingPath
        if (ok && p != null) photoPath = p else p?.let { java.io.File(it).delete() }
        pendingPath = null
    }
    val scope = rememberCoroutineScope()
    val gallery = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val f = newPhotoFile()
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try { context.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } != null } catch (e: Exception) { false }
            }
            if (ok) photoPath = f.path else vm.showMessage("Couldn't open that photo")
        }
    }
    val photo by produceState<android.graphics.Bitmap?>(null, photoPath) {
        value = photoPath?.let { p -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.seventyfivehard.tracker.data.Photos.loadBitmap(java.io.File(p), 1920) } }
    }

    val spec = remember(headline, story, showTime, showLifted, showSets, showRecords, s.id, records.size, photo) {
        val lifted = Training.volume(s)
        val stats = listOfNotNull(
            minutes?.takeIf { showTime }?.let { (if (it >= 60) "${it / 60}h ${it % 60}m" else "$it min") to "time" },
            lifted.takeIf { showLifted && it > 0 }?.let { volumeTile(it) },
            if (showSets) "${Training.doneSetCount(s)}" to "sets" else null,
            if (showRecords && records.isNotEmpty()) "${records.size}" to if (records.size == 1) "new record" else "new records" else null,
        )
        val top = records.maxByOrNull { it.best.kg ?: 0.0 }?.takeIf { showRecords }
        ShareCard.Spec(
            headline = headline,
            routine = Plans.routineName(t, s.day, s.name),
            date = LocalDate.parse(s.date).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM")),
            stats = stats,
            note = top?.let { r -> "New record: ${libraryExercise(t, r.exerciseId).name} ${setText(r.best, libraryExercise(t, r.exerciseId))}" },
            story = story,
            photo = photo,
        )
    }
    val bitmap by produceState<android.graphics.Bitmap?>(null, spec) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { ShareCard.render(context, spec) }
    }

    SectionLabel("Share it")
    Panel {
        bitmap?.let { b ->
            androidx.compose.foundation.Image(
                b.asImageBitmap(), "Preview of the share picture",
                Modifier.fillMaxWidth(if (story) 0.62f else 0.8f).align(Alignment.CenterHorizontally).clip(MaterialTheme.shapes.large),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                val f = newPhotoFile()
                pendingPath = f.path
                camera.launch(vm.photoUri(f))
            }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Take photo")
            }
            OutlinedButton(onClick = {
                gallery.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Gallery")
            }
            if (photoPath != null) {
                IconButton(onClick = { photoPath?.let { java.io.File(it).delete() }; photoPath = null }) {
                    Icon(Icons.Filled.Close, "Remove photo", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Headline", style = MaterialTheme.typography.titleSmall)
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            (ShareCard.HEADLINES + listOfNotNull(headline.takeIf { it !in ShareCard.HEADLINES })).forEach { h ->
                FilterChip(selected = h == headline, onClick = { vm.updateTraining { it.copy(shareHeadline = h) } }, label = { Text(h) })
            }
            AssistChip(onClick = { custom = true }, label = { Text("Your own") }, leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)) })
        }
        Text("Show", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            if (minutes != null) FilterChip(showTime, { showTime = !showTime }, label = { Text("Time") })
            FilterChip(showLifted, { showLifted = !showLifted }, label = { Text("Weight lifted") })
            FilterChip(showSets, { showSets = !showSets }, label = { Text("Sets") })
            if (records.isNotEmpty()) FilterChip(showRecords, { showRecords = !showRecords }, label = { Text("Records") })
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            listOf(false to "Post (4:5)", true to "Story (9:16)").forEachIndexed { i, (st, label) ->
                SegmentedButton(selected = story == st, onClick = { story = st }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { bitmap?.let { ShareCard.share(context, it) } }, enabled = bitmap != null, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Share")
            }
            OutlinedButton(onClick = {
                bitmap?.let { b ->
                    val ok = try { ShareCard.saveToGallery(context, b) } catch (e: Exception) { false }
                    vm.showMessage(if (ok) "Saved to Pictures/BaxMax" else "Couldn't save here; use Share instead")
                }
            }, enabled = bitmap != null, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save")
            }
        }
        Text("Only what's on the picture is shared: no weight, body or health data.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
    if (custom) {
        TextDialog("Your headline", if (headline in ShareCard.HEADLINES) "" else headline, placeholder = "e.g. Legs survived", confirm = "Use",
            onDismiss = { custom = false }) { h ->
            custom = false
            if (h.isNotBlank()) vm.updateTraining { it.copy(shareHeadline = h.trim().take(30)) }
        }
    }
}
