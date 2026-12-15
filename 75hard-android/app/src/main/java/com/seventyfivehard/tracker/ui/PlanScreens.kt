package com.seventyfivehard.tracker.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.CustomExercise
import com.seventyfivehard.tracker.data.RoutineItem
import com.seventyfivehard.tracker.data.ScheduleMode
import com.seventyfivehard.tracker.data.TrainingPlan
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.Library
import com.seventyfivehard.tracker.program.LibraryEntry
import com.seventyfivehard.tracker.program.Muscle
import com.seventyfivehard.tracker.program.PlanEdit
import com.seventyfivehard.tracker.program.Plans
import java.time.DayOfWeek
import java.time.LocalDate

private fun dayName(d: DayOfWeek) = d.name.lowercase().replaceFirstChar { it.uppercase() }

private fun scheduleSummary(p: TrainingPlan): String = when (p.mode) {
    ScheduleMode.WEEKLY -> "${p.week.values.count { v -> p.routines.any { it.id == v } }} workouts a week, fixed days"
    ScheduleMode.ROTATION -> "Rotation of ${p.rotation.size} · about ${p.daysPerWeek} a week"
}

/** The plan: routines, when they happen, length, extras, gym settings and starter plans. */
@Composable
fun PlanScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val t = data.training
    val plan = Plans.active(t)
    var renaming by remember { mutableStateOf(false) }
    var newRoutine by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var switchTo by remember { mutableStateOf<TrainingPlan?>(null) }

    DetailScreen(
        plan.name,
        modifier,
        subtitle = programLine(data, today),
        actions = {
            IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, "Rename plan", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    ) {
        if (t.plan == null) {
            Text(
                "This is the built-in BaxMax plan. Change anything and it becomes your own copy; past workouts stay as they are.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        SectionLabel("Routines", action = "New routine", onAction = { newRoutine = true })
        Panel(padding = 8.dp) {
            if (plan.routines.isEmpty()) {
                Text("No routines yet. Add one, then fill it from the exercise library.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
            plan.routines.forEachIndexed { i, r ->
                var menu by remember(r.id) { mutableStateOf(false) }
                ListRow(
                    r.name,
                    subtitle = listOf(r.focus, "${r.items.size} exercises").filter { it.isNotBlank() }.joinToString(" · "),
                    icon = Icons.Filled.FitnessCenter,
                    onClick = { nav.push(Routes.routineEdit(r.id)) },
                    trailing = {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More for ${r.name}") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; nav.push(Routes.routineEdit(r.id)) })
                                DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; vm.duplicateRoutine(r.id) })
                                if (i > 0) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; vm.updatePlan { PlanEdit.moveRoutine(it, r.id, -1) } })
                                if (i < plan.routines.lastIndex) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; vm.updatePlan { PlanEdit.moveRoutine(it, r.id, 1) } })
                                DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.tones.danger) }, onClick = { menu = false; deleting = r.id })
                            }
                        }
                    },
                    modifier = Modifier.padding(start = 8.dp),
                )
                if (i < plan.routines.lastIndex) RowDivider(inset = 62.dp)
            }
        }

        SectionLabel("Schedule")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(ScheduleMode.WEEKLY to "Days of the week", ScheduleMode.ROTATION to "Rotation").forEachIndexed { i, (mode, label) ->
                SegmentedButton(
                    selected = plan.mode == mode,
                    onClick = { vm.updatePlan { PlanEdit.setMode(it, mode) } },
                    shape = SegmentedButtonDefaults.itemShape(i, 2),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (plan.mode == ScheduleMode.WEEKLY) WeekEditor(vm, plan) else RotationEditor(vm, plan)

        SectionLabel("Length")
        Panel {
            val start = Training.start(t)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Week 1 starts ${start.format(shortDay)}", style = MaterialTheme.typography.titleMedium)
                    Text(programLine(data, today), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = {
                    DatePickerDialog(context, { _, y, m, d -> vm.setProgramStart(LocalDate.of(y, m + 1, d)) },
                        start.year, start.monthValue - 1, start.dayOfMonth).show()
                }) { Text("Change") }
            }
            Text("Weeks", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf<Int?>(null, 4, 6, 8, 10, 12, 16).forEach { w ->
                    FilterChip(selected = plan.weeks == w, onClick = {
                        vm.updatePlan { p -> p.copy(weeks = w, deloadWeek = p.deloadWeek?.takeIf { w == null || it <= w }) }
                    }, label = { Text(w?.toString() ?: "Open-ended") })
                }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Deload week", style = MaterialTheme.typography.titleSmall)
                TermInfo("deload")
            }
            Text("Half the sets and about 60% of the weight, to recover and come back stronger.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val last = plan.weeks ?: 12
                (listOf<Int?>(null) + (4..last).toList()).forEach { w ->
                    FilterChip(selected = plan.deloadWeek == w, onClick = { vm.updatePlan { it.copy(deloadWeek = w) } },
                        label = { Text(w?.let { "Week $it" } ?: "None") })
                }
            }
        }

        SectionLabel("With every workout")
        Panel(padding = 8.dp) {
            SwitchRow("Posture warm-up", "10 minutes of guided posture work before lifting.", plan.postureWarmup) { on ->
                vm.updatePlan { it.copy(postureWarmup = on) }
            }
            RowDivider(inset = 8.dp)
            SwitchRow("Pelvic floor cool-down", "One pelvic floor set after the last exercise.", plan.pelvicCooldown) { on ->
                vm.updatePlan { it.copy(pelvicCooldown = on) }
            }
        }

        SectionLabel("Workout screen")
        Panel(padding = 8.dp) {
            SwitchRow("One exercise at a time", "Big focus view with Prev and Next. Off: every exercise in one list.", t.focusMode) { on ->
                vm.updateTraining { it.copy(focusMode = on) }
            }
            RowDivider(inset = 8.dp)
            SwitchRow("Reps in reserve (RIR)", "How many more reps you had left, per set. Aim for 1-2.", t.trackRir) { on ->
                vm.updateTraining { it.copy(trackRir = on) }
            }
        }

        SectionLabel("Your gym")
        Panel {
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

        SectionLabel("Start from a template")
        Panel(padding = 8.dp) {
            Plans.starters.forEachIndexed { i, p ->
                val inUse = p.name == plan.name
                ListRow(
                    p.name,
                    subtitle = "${p.routines.size} routines · ${scheduleSummary(p)}",
                    icon = Icons.Filled.Dashboard,
                    tint = MaterialTheme.tones.info,
                    onClick = if (inUse) null else ({ switchTo = p }),
                    trailing = { if (inUse) Badge("In use") else Chevron() },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (i < Plans.starters.lastIndex) RowDivider(inset = 62.dp)
            }
        }

        SectionLabel("How to progress")
        Text(
            "• When every set reaches the top of its rep range, add weight next time: +2.5 kg upper body, +5 kg squats and deadlifts.\n" +
                "• Stalled for 3 sessions? Drop 10% and build back up.\n" +
                "• End most sets with 1-2 good reps in the tank.\n" +
                "• Football the day before legs: cut one set from each leg exercise.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (renaming) {
        TextDialog("Plan name", plan.name, onDismiss = { renaming = false }) { name ->
            renaming = false
            if (name.isNotBlank()) vm.updatePlan { it.copy(name = name.trim()) }
        }
    }
    if (newRoutine) {
        TextDialog("New routine", "", placeholder = "e.g. Push, Legs, Arms day", confirm = "Create", onDismiss = { newRoutine = false }) { name ->
            newRoutine = false
            nav.push(Routes.routineEdit(vm.addRoutine(name)))
        }
    }
    deleting?.let { id ->
        val name = Plans.routineName(t, id)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete $name?") },
            text = { Text("Days that used it become rest days. Workouts you already did stay in your history.") },
            confirmButton = { TextButton(onClick = { deleting = null; vm.deleteRoutine(id) }) { Text("Delete", color = MaterialTheme.tones.danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
    switchTo?.let { p ->
        AlertDialog(
            onDismissRequest = { switchTo = null },
            title = { Text("Switch to ${p.name}?") },
            text = {
                Text(
                    "It replaces your current plan" + (if (t.plan != null) ", including your edits to it" else "") +
                        ". Week 1 starts this Monday. Finished workouts, records and swaps all stay.",
                )
            },
            confirmButton = { TextButton(onClick = { switchTo = null; vm.usePlan(p, today) }) { Text("Switch") } },
            dismissButton = { TextButton(onClick = { switchTo = null }) { Text("Cancel") } },
        )
    }
}

/** Monday to Sunday: tap a day to pick a routine, the posture routine or rest. */
@Composable
private fun WeekEditor(vm: TrackerViewModel, plan: TrainingPlan) {
    Panel(padding = 8.dp) {
        DayOfWeek.entries.forEachIndexed { i, d ->
            var open by remember(d) { mutableStateOf(false) }
            val v = plan.week[d.name] ?: Plans.REST
            val routine = plan.routines.firstOrNull { it.id == v }
            Box {
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { open = true }.padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(dayName(d).take(3), style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(48.dp))
                    Icon(
                        when {
                            routine != null -> Icons.Filled.FitnessCenter
                            v == Plans.POSTURE -> Icons.Filled.SelfImprovement
                            else -> Icons.Filled.Bedtime
                        },
                        null, Modifier.size(18.dp),
                        tint = if (routine != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        routine?.name ?: if (v == Plans.POSTURE) "Posture or football" else "Rest",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (routine != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Filled.ArrowDropDown, "Change ${dayName(d)}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    plan.routines.forEach { r ->
                        DropdownMenuItem(text = { Text(r.name) }, leadingIcon = { Icon(Icons.Filled.FitnessCenter, null) },
                            onClick = { open = false; vm.updatePlan { PlanEdit.setDay(it, d, r.id) } })
                    }
                    DropdownMenuItem(text = { Text("Posture or football") }, leadingIcon = { Icon(Icons.Filled.SelfImprovement, null) },
                        onClick = { open = false; vm.updatePlan { PlanEdit.setDay(it, d, Plans.POSTURE) } })
                    DropdownMenuItem(text = { Text("Rest") }, leadingIcon = { Icon(Icons.Filled.Bedtime, null) },
                        onClick = { open = false; vm.updatePlan { PlanEdit.setDay(it, d, Plans.REST) } })
                }
            }
            if (i < 6) RowDivider(inset = 8.dp)
        }
    }
    Text("You can still swap any single day from the Train tab without changing the plan.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}

/** Routines in order. Your next workout is the one after the last you finished, whatever the day. */
@Composable
private fun RotationEditor(vm: TrackerViewModel, plan: TrainingPlan) {
    Panel(padding = 8.dp) {
        plan.rotation.forEachIndexed { i, id ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
                Text(plan.routines.firstOrNull { it.id == id }?.name ?: Plans.prettify(id), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.updatePlan { it.copy(rotation = moved(it.rotation, i, -1)) } }, enabled = i > 0) {
                    Icon(Icons.Filled.KeyboardArrowUp, "Earlier")
                }
                IconButton(onClick = { vm.updatePlan { it.copy(rotation = moved(it.rotation, i, 1)) } }, enabled = i < plan.rotation.lastIndex) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Later")
                }
                IconButton(onClick = { vm.updatePlan { it.copy(rotation = it.rotation.filterIndexed { j, _ -> j != i }) } }) {
                    Icon(Icons.Filled.Close, "Remove from rotation", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        var open by remember { mutableStateOf(false) }
        Box {
            TextButton(onClick = { open = true }, modifier = Modifier.padding(horizontal = 4.dp)) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add a routine to the rotation")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                plan.routines.forEach { r ->
                    DropdownMenuItem(text = { Text(r.name) }, onClick = { open = false; vm.updatePlan { it.copy(rotation = it.rotation + r.id) } })
                }
            }
        }
        RowDivider(inset = 8.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Workouts a week", style = MaterialTheme.typography.bodyLarge)
                Text("Your weekly goal on the Train tab", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { vm.updatePlan { it.copy(daysPerWeek = (it.daysPerWeek - 1).coerceAtLeast(1)) } }) { Icon(Icons.Filled.Remove, "Fewer") }
            Text("${plan.daysPerWeek}", style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { vm.updatePlan { it.copy(daysPerWeek = (it.daysPerWeek + 1).coerceAtMost(7)) } }) { Icon(Icons.Filled.Add, "More") }
        }
    }
    Text("Train on any day: the Train tab always offers the next routine after the last one you finished. Miss a day and nothing is skipped.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}

private fun <T> moved(list: List<T>, index: Int, delta: Int): List<T> {
    val to = index + delta
    if (index !in list.indices || to !in list.indices) return list
    return list.toMutableList().apply { add(to, removeAt(index)) }
}

@Composable
fun TextDialog(
    title: String,
    initial: String,
    placeholder: String = "",
    confirm: String = "Save",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it.take(40) }, singleLine = true, placeholder = { Text(placeholder) }, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ routine editor

private fun itemLine(item: RoutineItem): String {
    val unit = if (item.seconds) " s" else ""
    val reps = if (item.repsMin == item.repsMax) "${item.repsMin}$unit" else "${item.repsMin}-${item.repsMax}$unit"
    return listOfNotNull(
        "${item.sets} × $reps" + if (item.perSide) " each side" else "",
        if (item.supersetWithNext) "superset with next" else "rest " + (if (item.restSec >= 60) "%d:%02d".format(item.restSec / 60, item.restSec % 60) else "${item.restSec} s"),
    ).joinToString(" · ")
}

/** Edit a routine: name, exercises in order, and each one's sets, reps, rest and superset. */
@Composable
fun RoutineEditScreen(vm: TrackerViewModel, data: AppData, routineId: String, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val t = data.training
    val routine = Plans.routine(t, routineId)
    if (routine == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    var editing by remember { mutableStateOf<Int?>(null) }
    var name by remember(routineId) { mutableStateOf(routine.name) }
    var focus by remember(routineId) { mutableStateOf(routine.focus) }
    DetailScreen(
        "Edit routine",
        modifier,
        subtitle = routine.name,
        bottomBar = {
            Surface(color = Color.Transparent) {
                BigButton("Add exercises", { nav.push(Routes.library("r:$routineId")) }, Modifier.fillMaxWidth().padding(16.dp), icon = Icons.Filled.Add)
            }
        },
    ) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(name, { v -> name = v.take(40); if (v.isNotBlank()) vm.updateRoutine(routineId) { it.copy(name = v.trim().take(40)) } },
            label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(focus, { v -> focus = v.take(60); vm.updateRoutine(routineId) { it.copy(focus = v.trim().take(60)) } },
            label = { Text("Focus (optional)") }, placeholder = { Text("e.g. Chest, shoulders, triceps") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        SectionLabel("Exercises")
        if (routine.items.isEmpty()) {
            Panel {
                Text("Nothing here yet. Tap Add exercises to pick from the library, or make your own there.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else Panel(padding = 8.dp) {
            routine.items.forEachIndexed { i, item ->
                val ex = libraryExercise(t, item.exerciseId)
                val linked = item.supersetWithNext || routine.items.getOrNull(i - 1)?.supersetWithNext == true
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { editing = i }.padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(48.dp).background(if (linked) MaterialTheme.tones.info else Color.Transparent))
                    Spacer(Modifier.width(6.dp))
                    ExerciseThumb(item.exerciseId)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ex.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(itemLine(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    var menu by remember(i, item.exerciseId) { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More for ${ex.name}") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit sets, reps and rest") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                                onClick = { menu = false; editing = i })
                            if (i > 0) DropdownMenuItem(text = { Text("Move up") }, leadingIcon = { Icon(Icons.Filled.KeyboardArrowUp, null) },
                                onClick = { menu = false; vm.updateRoutine(routineId) { PlanEdit.moveItem(it, i, -1) } })
                            if (i < routine.items.lastIndex) DropdownMenuItem(text = { Text("Move down") }, leadingIcon = { Icon(Icons.Filled.KeyboardArrowDown, null) },
                                onClick = { menu = false; vm.updateRoutine(routineId) { PlanEdit.moveItem(it, i, 1) } })
                            DropdownMenuItem(text = { Text("Remove", color = MaterialTheme.tones.danger) }, leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = MaterialTheme.tones.danger) },
                                onClick = { menu = false; vm.updateRoutine(routineId) { PlanEdit.removeItem(it, i) } })
                        }
                    }
                }
                if (i < routine.items.lastIndex) RowDivider(inset = 84.dp)
            }
        }
        Text("Tap an exercise to change its sets, reps, rest or superset. Changes apply to your next workouts; past ones stay as they were.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
    }

    editing?.let { i ->
        val item = routine.items.getOrNull(i)
        if (item != null) ItemSheet(
            item = item,
            name = libraryExercise(t, item.exerciseId).name,
            isLast = i == routine.items.lastIndex,
            onChange = { f -> vm.updateRoutine(routineId) { PlanEdit.updateItem(it, i, f) } },
            onRemove = { editing = null; vm.updateRoutine(routineId) { PlanEdit.removeItem(it, i) } },
            onHowTo = { nav.push(Routes.exercise(item.exerciseId)) },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemSheet(
    item: RoutineItem,
    name: String,
    isLast: Boolean,
    onChange: ((RoutineItem) -> RoutineItem) -> Unit,
    onRemove: () -> Unit,
    onHowTo: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState())) {
            Text(name, style = MaterialTheme.typography.titleLarge)
            Text(itemLine(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            val unit = if (item.seconds) "seconds" else "reps"
            NumberRow("Sets", "${item.sets}") { d -> onChange { it.copy(sets = (it.sets + d).coerceIn(1, 10)) } }
            NumberRow("Fewest $unit", "${item.repsMin}") { d ->
                val step = if (item.seconds) 5 else 1
                onChange { it.copy(repsMin = (it.repsMin + d * step).coerceIn(1, 600), repsMax = maxOf(it.repsMax, (it.repsMin + d * step).coerceIn(1, 600))) }
            }
            NumberRow("Most $unit", "${item.repsMax}") { d ->
                val step = if (item.seconds) 5 else 1
                onChange { it.copy(repsMax = (it.repsMax + d * step).coerceIn(it.repsMin, 600)) }
            }
            NumberRow("Rest", if (item.restSec >= 60) "%d:%02d".format(item.restSec / 60, item.restSec % 60) else "${item.restSec} s") { d -> onChange { it.copy(restSec = (it.restSec + d * 15).coerceIn(0, 600)) } }
            SwitchRow("Timed", "Count seconds instead of reps (planks, holds).", item.seconds) { on ->
                onChange { it.copy(seconds = on, repsMin = if (on) 30 else 8, repsMax = if (on) 45 else 12) }
            }
            SwitchRow("Each side", "Reps are per arm or per leg.", item.perSide) { on -> onChange { it.copy(perSide = on) } }
            if (!isLast) {
                SwitchRow("Superset with the next one", "Go straight to the next exercise, then rest.", item.supersetWithNext) { on ->
                    onChange { it.copy(supersetWithNext = on) }
                }
            }
            var cue by remember(item.exerciseId) { mutableStateOf(item.cue) }
            OutlinedTextField(cue, { v -> cue = v.take(80); onChange { it.copy(cue = v.take(80)) } }, label = { Text("Your cue (optional)") },
                placeholder = { Text("e.g. Elbows tucked, pause at the bottom") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onHowTo) {
                    Icon(Icons.Filled.PlayCircle, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("How to do it")
                }
                TextButton(onClick = onRemove) {
                    Icon(Icons.Filled.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.tones.danger); Spacer(Modifier.width(6.dp))
                    Text("Remove", color = MaterialTheme.tones.danger)
                }
            }
        }
    }
}

@Composable
private fun NumberRow(label: String, value: String, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        FilledTonalIconButton(onClick = { onStep(-1) }) { Icon(Icons.Filled.Remove, "Less $label") }
        Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        FilledTonalIconButton(onClick = { onStep(1) }) { Icon(Icons.Filled.Add, "More $label") }
    }
}

// ------------------------------------------------------------------ exercise library

private val equipmentFilters = listOf(
    "barbell" to "Barbell", "dumbbell" to "Dumbbell", "cable" to "Cable", "machine" to "Machine",
    "body only" to "Bodyweight", "kettlebells" to "Kettlebell", "bands" to "Bands", "e-z curl bar" to "EZ bar",
)

private fun entryLine(e: LibraryEntry): String = listOfNotNull(
    e.primary.firstOrNull()?.label ?: e.category.replaceFirstChar { it.uppercase() },
    e.equipment.takeIf { it != "other" }?.let { if (it == "body only") "bodyweight" else it },
).joinToString(" · ")

/**
 * Every exercise: search by name, filter by muscle and equipment. Browsing opens an exercise;
 * [pickFor] "r:<routine>" adds the ticked ones to a routine, "s:<session>" adds one to a workout.
 */
@Composable
fun ExerciseLibraryScreen(vm: TrackerViewModel, data: AppData, pickFor: String, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val t = data.training
    val ready by vm.libraryReady.collectAsStateWithLifecycle()
    val routineId = pickFor.removePrefix("r:").takeIf { pickFor.startsWith("r:") }
    val sessionId = pickFor.removePrefix("s:").toLongOrNull()?.takeIf { pickFor.startsWith("s:") }
    val already: Set<String> = when {
        routineId != null -> Plans.routine(t, routineId)?.items?.map { it.exerciseId }.orEmpty().toSet()
        sessionId != null -> t.sessions.firstOrNull { it.id == sessionId }?.exercises?.map { it.exerciseId }.orEmpty().toSet()
        else -> emptySet()
    }
    var query by rememberSaveable { mutableStateOf("") }
    var muscle by rememberSaveable { mutableStateOf<Muscle?>(null) }
    var equipment by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf(listOf<String>()) }
    val results = remember(query, muscle, equipment, ready, t.customExercises) {
        Library.search(query, muscle, equipment, t.customExercises, limit = 200)
    }

    Column(modifier.fillMaxSize()) {
        DetailHeader(
            when {
                routineId != null -> "Add to ${Plans.routineName(t, routineId)}"
                sessionId != null -> "Add to this workout"
                else -> "Exercise library"
            },
            subtitle = "${"%,d".format(Library.all(t.customExercises).size)} exercises" + if (!ready) " · loading…" else "",
        ) {
            IconButton(onClick = { nav.push(Routes.newExercise(pickFor)) }) { Icon(Icons.Filled.Add, "Make your own exercise") }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(
                query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search, e.g. incline press") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(muscle == null, { muscle = null }, label = { Text("All muscles") })
                Muscle.entries.forEach { m ->
                    FilterChip(muscle == m, { muscle = if (muscle == m) null else m }, label = { Text(m.label) })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(equipment == null, { equipment = null }, label = { Text("Any equipment") })
                equipmentFilters.forEach { (key, label) ->
                    FilterChip(equipment == key, { equipment = if (equipment == key) null else key }, label = { Text(label) })
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            if (results.isEmpty()) {
                item {
                    Text(if (ready) "Nothing matches. Try fewer words, or tap + to make your own." else "Loading the library…",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                }
            }
            items(results, key = { it.id }) { e ->
                val inIt = e.id in already
                val checked = e.id in picked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable(enabled = !inIt) {
                            when {
                                routineId != null -> picked = if (checked) picked - e.id else picked + e.id
                                sessionId != null -> { vm.addToSession(sessionId, e.id); nav.pop() }
                                else -> nav.push(Routes.exercise(e.id))
                            }
                        }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExerciseThumb(e.id)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (inIt) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(entryLine(e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (e.custom) { Spacer(Modifier.width(6.dp)); Badge("Yours", MaterialTheme.tones.info) }
                            if (inIt) { Spacer(Modifier.width(6.dp)); Badge("Added", MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    when {
                        routineId != null && !inIt -> Checkbox(checked, { picked = if (checked) picked - e.id else picked + e.id })
                        routineId != null || sessionId != null -> IconButton(onClick = { nav.push(Routes.exercise(e.id)) }) {
                            Icon(Icons.Filled.PlayCircle, "How to do ${e.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> Chevron()
                    }
                }
            }
        }
        if (routineId != null) {
            Surface(color = Color.Transparent) {
                BigButton(
                    if (picked.isEmpty()) "Tick exercises to add" else "Add ${picked.size} to ${Plans.routineName(t, routineId)}",
                    {
                        vm.updateRoutine(routineId) { PlanEdit.addItems(it, picked, t.customExercises) }
                        nav.pop()
                    },
                    Modifier.fillMaxWidth().padding(16.dp),
                    icon = Icons.Filled.Check,
                    enabled = picked.isNotEmpty(),
                )
            }
        }
    }
}

/** Make your own exercise: a name, the muscles it works, equipment, and reps or seconds. */
@Composable
fun NewExerciseScreen(vm: TrackerViewModel, data: AppData, pickFor: String, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    var name by remember { mutableStateOf("") }
    var muscles by remember { mutableStateOf(listOf<Muscle>()) }
    var equipment by remember { mutableStateOf("machine") }
    var seconds by remember { mutableStateOf(false) }
    DetailScreen(
        "Your own exercise",
        modifier,
        subtitle = "For a machine or move that isn't in the library",
        bottomBar = {
            Surface(color = Color.Transparent) {
                BigButton(if (pickFor.isEmpty()) "Save" else "Save and add", {
                    val id = vm.addCustomExercise(CustomExercise(id = "", name = name.trim(), primary = muscles.map { it.name },
                        equipment = equipment, seconds = seconds, bodyweight = equipment == "body only"))
                    when {
                        pickFor.startsWith("r:") -> vm.updateRoutine(pickFor.removePrefix("r:")) { r ->
                            PlanEdit.addItems(r, listOf(id), vm.data.value.training.customExercises)
                        }
                        pickFor.startsWith("s:") -> pickFor.removePrefix("s:").toLongOrNull()?.let { vm.addToSession(it, id) }
                    }
                    nav.pop()
                    if (pickFor.isNotEmpty()) nav.pop()
                }, Modifier.fillMaxWidth().padding(16.dp), icon = Icons.Filled.Check, enabled = name.isNotBlank() && muscles.isNotEmpty())
            }
        },
    ) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, placeholder = { Text("e.g. Hammer Strength chest press") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        SectionLabel("Muscles it works")
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Muscle.entries.forEach { m ->
                val on = m in muscles
                FilterChip(on, { muscles = if (on) muscles - m else muscles + m }, label = { Text(m.label) })
            }
        }
        Text("The first one you tick counts as the main muscle, for the recovery map and backups.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        SectionLabel("Equipment")
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (equipmentFilters + ("other" to "Other")).forEach { (key, label) ->
                FilterChip(equipment == key, { equipment = key }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Panel(padding = 8.dp) {
            SwitchRow("Timed", "Count seconds instead of reps.", seconds) { seconds = it }
        }
    }
}
