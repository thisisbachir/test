package com.seventyfivehard.tracker.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Habit
import com.seventyfivehard.tracker.data.HabitKind
import com.seventyfivehard.tracker.data.Milestone
import com.seventyfivehard.tracker.domain.Life
import com.seventyfivehard.tracker.domain.Retention
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.Program
import java.time.LocalDate

private fun pickDate(context: android.content.Context, initial: LocalDate, onPick: (LocalDate) -> Unit) {
    DatePickerDialog(context, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
}

private fun retentionName(data: AppData) = if (data.retention.discreet) "Private" else data.retention.label

// ------------------------------------------------------------------ Progress tab

@Composable
fun LifeProgressScreen(data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val rows = Life.ChainRow.entries.filter { it != Life.ChainRow.RETENTION || data.retention.enabled }
    var row by rememberSaveable { mutableStateOf(Life.ChainRow.HABITS) }
    TabPage("Progress", modifier, subtitle = programLine(data, today)) {
        val week = remember(data, today) { Life.weekSummary(data, Life.weekStart(today), today) }
        val monday = Life.weekStart(today)
        val pagesWeek = (0..6).sumOf { Life.readingPages(data, monday.plusDays(it.toLong())) }
        SectionLabel("This week", action = "Review", onAction = { nav.push(Routes.review(monday)) })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("${week.habitPercent}%", "habits done", Modifier.weight(1f), accent = MaterialTheme.tones.successText)
            StatTile("${week.gymSessions}/${week.gymTarget}", "workouts", Modifier.weight(1f), accent = MaterialTheme.colorScheme.primary)
            StatTile("$pagesWeek", "pages read", Modifier.weight(1f), accent = MaterialTheme.tones.warningText)
        }

        SectionLabel("${com.seventyfivehard.tracker.program.Plans.active(data.training).weeks ?: 12}-week chain")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEach { r ->
                FilterChip(
                    selected = row == r,
                    onClick = { row = r },
                    label = { Text(if (r == Life.ChainRow.RETENTION) retentionName(data) else r.label) },
                )
            }
        }
        ChainGrid(data, if (row in rows) row else Life.ChainRow.HABITS, today)

        SectionLabel("Body weight")
        val weights = Life.weightSeries(data)
        Panel(onClick = { nav.push(Routes.WEIGHT) }) {
            if (weights.size < 2) {
                Text("Log a weigh-in on Fridays to see the trend.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val first = weights.first().second
                val last = weights.last().second
                Text("${Training.formatKg(last)} kg · ${if (last >= first) "+" else "−"}${Training.formatKg(kotlin.math.abs(last - first))} kg since ${weights.first().first.format(shortDay)}")
                Sparkline(weights.map { it.second.toFloat() }, Modifier.padding(top = 8.dp), height = 72.dp)
            }
        }

        SectionLabel("Body scans", action = if (data.bodyScans.isEmpty()) null else "All", onAction = { nav.push(Routes.BODY_SCANS) })
        val latestScan = com.seventyfivehard.tracker.domain.BodyScans.latest(data)
        if (latestScan != null) {
            LatestScanCard(data, latestScan) { nav.push(Routes.bodyScan(latestScan.id)) }
        } else {
            Panel(onClick = { nav.push(Routes.BODY_SCANS) }) {
                Text("Add your body scan reports: body fat, muscle, visceral fat and posture, in English.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SectionLabel("Lifts")
        Panel {
            val main = Training.loggedExerciseIds(data.training).map { libraryExercise(data.training, it) }.filter { it.weighted }
            val withData = main.mapNotNull { ex -> Training.exerciseHistory(data.training, ex.id).takeIf { it.isNotEmpty() }?.let { ex to it } }
            if (withData.isEmpty()) {
                Text("Trends show up after your first sessions.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            withData.forEach { (ex, points) ->
                Row(
                    Modifier.fillMaxWidth().clickable { nav.push(Routes.exercise(ex.id)) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(ex.name, style = MaterialTheme.typography.bodyMedium)
                        Text(setText(points.last().best, ex), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Sparkline(
                        points.map { (it.best.kg ?: 0.0).toFloat() },
                        Modifier.width(110.dp),
                        height = 32.dp,
                        highlights = points.indices.filter { points[it].pr }.toSet(),
                    )
                }
            }
        }

        if (data.retention.enabled && !data.retention.discreet) {
            SectionLabel("${data.retention.label} · urge level")
            Panel(onClick = { nav.push(Routes.RETENTION) }) { UrgeChart(data, today) }
        }

        SectionLabel("Weekly reviews")
        Panel {
            val thisMonday = Life.weekStart(today)
            val firstWeek = Life.weekStart(Training.start(data.training))
            (0..5).map { thisMonday.minusWeeks(it.toLong()) }.filter { !it.isBefore(firstWeek) }.forEach { monday ->
                val review = data.reviews[monday.toString()]
                Row(
                    Modifier.fillMaxWidth().clickable { nav.push(Routes.review(monday)) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Week of ${monday.format(shortDay)}", Modifier.weight(1f))
                    Text(
                        review?.rating?.let { "★ $it/5" } ?: if (review != null && review.wins.isNotBlank()) "Written" else "—",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChainGrid(data: AppData, row: Life.ChainRow, today: LocalDate) {
    val start = Life.weekStart(LocalDate.parse(data.training.programStart))
    val color = when (row) {
        Life.ChainRow.HABITS -> Palette.Done
        Life.ChainRow.GYM -> Palette.Fire
        Life.ChainRow.POSTURE -> Color(0xFF0EA5C6)
        Life.ChainRow.PELVIC -> Palette.Water
        Life.ChainRow.READING -> Palette.Reading
        Life.ChainRow.FOOTBALL -> Palette.Outdoor
        Life.ChainRow.RETENTION -> Palette.Photo
    }
    Panel {
        Row {
            Spacer(Modifier.width(36.dp))
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        (0 until (com.seventyfivehard.tracker.program.Plans.active(data.training).weeks ?: 12)).forEach { w ->
            val monday = start.plusWeeks(w.toLong())
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "W${w + 1}",
                    Modifier.width(36.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (Training.isDeload(data.training, w + 1)) MaterialTheme.tones.warningText else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                (0..6).forEach { dIdx ->
                    val date = monday.plusDays(dIdx.toLong())
                    val v = Life.chainValue(data, row, date, today)
                    val football = date.toString() in data.training.football && row != Life.ChainRow.FOOTBALL
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                when {
                                    v == null -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
                                    v <= 0f -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    else -> color.copy(alpha = 0.25f + 0.75f * v)
                                },
                            )
                            .then(if (date == today) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(4.dp)) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (football) Box(Modifier.size(5.dp).clip(RoundedCornerShape(50)).background(Palette.Outdoor))
                    }
                }
            }
        }
        Text("Brighter = more done. Green dot = football day." +
            (com.seventyfivehard.tracker.program.Plans.active(data.training).deloadWeek?.let { " Orange W$it = deload week (lighter)." } ?: ""), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun UrgeChart(data: AppData, today: LocalDate) {
    val logged = (0..29).map { today.minusDays(29L - it) }.mapNotNull { d -> data.retention.daily[d.toString()]?.urge?.let { d to it } }
    if (logged.size < 2) {
        Text("Log an urge level on a few days to see a chart.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Text("Last 30 days (1 calm, 5 strong)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Sparkline(logged.map { it.second.toFloat() }, Modifier.padding(top = 8.dp), color = Palette.Photo, height = 64.dp)
    }
}

// ------------------------------------------------------------------ More tab

@Composable
fun MoreScreen(data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    DetailScreen("More", modifier, subtitle = "Everything else") {
        SectionLabel("Track")
        Panel(padding = 8.dp) {
            val challengeLine = data.challenge.current?.let { "Attempt #${it.number} running" } ?: "Not running · start or look back"
            ListRow("75 Hard", subtitle = challengeLine, icon = Icons.Filled.LocalFireDepartment, tint = Palette.Fire,
                onClick = { nav.push(Routes.CHALLENGE) })
            RowDivider()
            ListRow("Daily habits", subtitle = "${Life.activeHabits(data).size} active · add, rename, reorder", icon = Icons.Filled.Checklist,
                tint = MaterialTheme.tones.success, onClick = { nav.push(Routes.HABITS) })
            RowDivider()
            ListRow("Body scans", subtitle = com.seventyfivehard.tracker.domain.BodyScans.latest(data)?.let { "Latest ${it.date} · ${it.bodyFatPct?.let { f -> "%.1f%% fat".format(f) } ?: ""}" } ?: "Import your scanner reports",
                icon = Icons.Filled.Accessibility, tint = MaterialTheme.tones.info, onClick = { nav.push(Routes.BODY_SCANS) })
            RowDivider()
            ListRow("Weigh-ins", subtitle = Life.weightSeries(data).lastOrNull()?.let { "Last ${Training.formatKg(it.second)} kg" } ?: "None yet",
                icon = Icons.Filled.MonitorWeight, tint = MaterialTheme.tones.info, onClick = { nav.push(Routes.WEIGHT) })
            RowDivider()
            ListRow(retentionName(data), subtitle = if (data.retention.enabled) "Streak, check-ins and settings" else "Turned off",
                icon = Icons.Filled.Shield, tint = MaterialTheme.tones.calm, onClick = { nav.push(Routes.RETENTION) })
        }
        SectionLabel("Plan")
        Panel(padding = 8.dp) {
            ListRow("Training program", subtitle = programLine(data, today), icon = Icons.Filled.FitnessCenter,
                tint = MaterialTheme.colorScheme.primary, onClick = { nav.push(Routes.PLAN) })
            RowDivider()
            ListRow("Food targets and AI", subtitle = "Calories, protein, OpenRouter key", icon = Icons.Filled.Restaurant,
                tint = Palette.Reading, onClick = { nav.push(Routes.FOOD_SETTINGS) })
            RowDivider()
            ListRow("WHOOP", subtitle = if (data.whoop.connected) "Connected · recovery, sleep, strain" else "Connect for recovery, sleep and strain",
                icon = Icons.Filled.Favorite, tint = Color(0xFFF4476B), onClick = { nav.push(Routes.WHOOP) })
            RowDivider()
            ListRow("Cloud backup", subtitle = "Encrypted sync to your own website", icon = Icons.Filled.Cloud,
                tint = MaterialTheme.tones.info, onClick = { nav.push(Routes.CLOUD) })
            RowDivider()
            ListRow("Business milestones", subtitle = "${data.milestones.count { it.doneDate == null }} open · ${data.milestones.count { it.doneDate != null }} done",
                icon = Icons.Filled.Flag, tint = MaterialTheme.tones.warning, onClick = { nav.push(Routes.MILESTONES) })
            RowDivider()
            ListRow("Weekly review", subtitle = "This week's checklist and notes", icon = Icons.Filled.EventNote,
                tint = MaterialTheme.tones.calm, onClick = { nav.push(Routes.review(Life.weekStart(today))) })
        }
        SectionLabel("App")
        Panel(padding = 8.dp) {
            ListRow("Settings", subtitle = "Appearance, reminders, lock, backup", icon = Icons.Filled.Settings,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, onClick = { nav.push(Routes.SETTINGS) })
        }
    }
}

// ------------------------------------------------------------------ habits editor

@Composable
fun HabitsScreen(vm: TrackerViewModel, data: AppData, modifier: Modifier = Modifier) {
    var editing by remember { mutableStateOf<Habit?>(null) }
    var adding by remember { mutableStateOf(false) }
    val list = data.habits.list
    DetailScreen("Daily habits", modifier, subtitle = "Your rules. Archived habits keep their history.") {
        list.forEachIndexed { i, habit ->
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { editing = habit }) {
                        Text(habit.name, style = MaterialTheme.typography.titleMedium,
                            color = if (habit.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        Text(
                            when {
                                habit.archived -> "Archived"
                                habit.kind == HabitKind.AUTO_TRAINING -> "Automatic: training"
                                habit.kind == HabitKind.AUTO_PELVIC -> "Automatic: pelvic floor"
                                habit.id == "read" -> "Ticks itself at your daily page goal, or tick by hand"
                                habit.id == "nutrition" -> "Ticks itself when you hit your food targets, or tick by hand"
                                habit.id == "sleep" -> if (data.whoop.connected) "Ticks itself from WHOOP (7+ hours), or tick by hand" else "Tick by hand (WHOOP can tick it)"
                                else -> "Tick by hand"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.updateHabits { l -> l.move(i, i - 1) } }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Move up") }
                    IconButton(onClick = { vm.updateHabits { l -> l.move(i, i + 1) } }, enabled = i < list.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, "Move down") }
                    IconButton(onClick = { vm.updateHabits { l -> l.map { if (it.id == habit.id) it.copy(archived = !it.archived) else it } } }) {
                        Icon(if (habit.archived) Icons.Filled.Unarchive else Icons.Filled.Archive, if (habit.archived) "Restore" else "Archive")
                    }
                }
            }
        }
        Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text("Add a habit") }
    }
    if (adding || editing != null) {
        var name by remember { mutableStateOf(editing?.name ?: "") }
        AlertDialog(
            onDismissRequest = { adding = false; editing = null },
            title = { Text(if (adding) "New habit" else "Rename habit") },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val target = editing
                        if (target == null) {
                            vm.updateHabits { it + Habit(id = "h${System.currentTimeMillis()}", name = name.trim()) }
                        } else {
                            vm.updateHabits { l -> l.map { if (it.id == target.id) it.copy(name = name.trim()) else it } }
                        }
                        adding = false; editing = null
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { adding = false; editing = null }) { Text("Cancel") } },
        )
    }
}

private fun <T> List<T>.move(from: Int, to: Int): List<T> {
    if (to !in indices || from !in indices) return this
    val m = toMutableList()
    val item = m.removeAt(from)
    m.add(to, item)
    return m
}

// ------------------------------------------------------------------ milestones

@Composable
fun MilestonesScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    var editing by remember { mutableStateOf<Milestone?>(null) }
    val open = data.milestones.filter { it.doneDate == null }.sortedBy { it.targetDate ?: "9999" }
    val done = data.milestones.filter { it.doneDate != null }.sortedByDescending { it.doneDate }
    DetailScreen("Business milestones", modifier) {
        if (data.milestones.isEmpty()) Text("Add the next few things you want to ship.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        open.forEach { m -> MilestoneRow(vm, m, today) { editing = m } }
        Button(onClick = { editing = Milestone(id = 0, title = "") }, modifier = Modifier.fillMaxWidth()) { Text("Add a milestone") }
        if (done.isNotEmpty()) {
            SectionLabel("Done")
            done.forEach { m -> MilestoneRow(vm, m, today) { editing = m } }
        }
    }
    editing?.let { m -> MilestoneDialog(m, onDismiss = { editing = null }, onSave = { vm.saveMilestone(it); editing = null },
        onDelete = { vm.deleteMilestone(m.id); editing = null }) }
}

@Composable
private fun MilestoneRow(vm: TrackerViewModel, m: Milestone, today: LocalDate, onEdit: () -> Unit) {
    Panel(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(m.doneDate != null, { on -> vm.saveMilestone(m.copy(doneDate = if (on) today.toString() else null)) })
            Column(Modifier.weight(1f)) {
                Text(m.title, style = MaterialTheme.typography.titleMedium)
                val target = m.targetDate?.let { LocalDate.parse(it) }
                val line = when {
                    m.doneDate != null -> "Done ${LocalDate.parse(m.doneDate).format(shortDay)}"
                    target == null -> "No target date"
                    target.isBefore(today) -> "Was due ${target.format(shortDay)}"
                    else -> "Target ${target.format(shortDay)} · ${java.time.temporal.ChronoUnit.DAYS.between(today, target)} days"
                }
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MilestoneDialog(m: Milestone, onDismiss: () -> Unit, onSave: (Milestone) -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(m.title) }
    var note by remember { mutableStateOf(m.note) }
    var target by remember { mutableStateOf(m.targetDate) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (m.id == 0L) "New milestone" else "Edit milestone") },
        text = {
            Column {
                OutlinedTextField(title, { title = it.take(100) }, label = { Text("What") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(note, { note = it.take(400) }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        pickDate(context, target?.let { LocalDate.parse(it) } ?: LocalDate.now().plusWeeks(4)) { target = it.toString() }
                    }) { Text(target?.let { "Target ${LocalDate.parse(it).format(shortDay)}" } ?: "Set a target date") }
                    if (target != null) TextButton(onClick = { target = null }) { Text("Clear") }
                }
                if (m.id != 0L) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onSave(m.copy(id = if (m.id == 0L) System.currentTimeMillis() else m.id, title = title.trim(), note = note.trim(), targetDate = target))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ retention

@Composable
fun RetentionScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val r = data.retention
    var renaming by remember { mutableStateOf(false) }
    DetailScreen(retentionName(data), modifier, subtitle = "Stays on this phone") {
        if (r.enabled) {
            RetentionCard(vm, data, today)

            SectionLabel("Urge level")
            Panel { UrgeChart(data, today) }

            val notes = r.daily.entries.filter { it.value.note.isNotBlank() }.sortedByDescending { it.key }.take(20)
            SectionLabel("Today's note")
            var note by remember(today) { mutableStateOf(r.daily[today.toString()]?.note ?: "") }
            Panel {
                OutlinedTextField(note, { note = it.take(300) }, label = { Text("How it went (optional)") }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { vm.setRetentionDay(today) { it.copy(note = note.trim()) } }) { Text("Save note") }
            }
            if (notes.isNotEmpty()) {
                SectionLabel("Notes")
                Panel {
                    notes.forEach { (date, day) ->
                        Text(LocalDate.parse(date).format(shortDay) + (day.urge?.let { " · urge $it" } ?: ""),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(day.note, Modifier.padding(bottom = 8.dp))
                    }
                }
            }

            SectionLabel("Streak history")
            Panel {
                r.periods.asReversed().forEach { p ->
                    val start = LocalDate.parse(p.start)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${Retention.length(p, today)} days")
                            Text(
                                start.format(shortDay) + " → " + (p.resetOn?.let { LocalDate.parse(it).format(shortDay) } ?: "now"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.bodySmall)
                        }
                        if (p.resetOn == null) Badge("Current", MaterialTheme.tones.successText)
                    }
                }
            }
        }

        SectionLabel("Settings")
        Panel {
            SettingRow("Show on Today and in reviews", "Card, chain row and weekly review", r.enabled) { on -> vm.updateRetention { it.copy(enabled = on) } }
            SettingRow("Discreet mode", "Hides the name and numbers until you tap", r.discreet) { on -> vm.updateRetention { it.copy(discreet = on) } }
            TextButton(onClick = { renaming = true }) { Text("Rename (now “${r.label}”)") }
            Text(
                "This data never leaves the phone unless you turn on “Include in backup” in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (renaming) {
        var name by remember { mutableStateOf(r.label) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Label") },
            text = { OutlinedTextField(name, { name = it.take(30) }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { vm.updateRetention { it.copy(label = name.trim()) }; renaming = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
}

// ------------------------------------------------------------------ weigh-ins

@Composable
fun WeightScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val series = Life.weightSeries(data)
    var date by remember { mutableStateOf(today) }
    var text by remember(date, data.weighIns[date.toString()]) { mutableStateOf(data.weighIns[date.toString()]?.let { Training.formatKg(it) } ?: "") }
    DetailScreen("Weigh-ins", modifier, subtitle = "Fridays, same time, before food") {
        if (series.size >= 2) {
            Panel {
                Sparkline(
                    series.map { it.second.toFloat() },
                    height = 120.dp,
                    maxLabel = "${Training.formatKg(series.maxOf { it.second })} kg",
                    minLabel = "${Training.formatKg(series.minOf { it.second })} kg",
                )
            }
        }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { pickDate(context, date) { date = it } }) { Text(date.format(shortDay)) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }.take(5) },
                    label = { Text("kg") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { vm.setWeight(date, text.toDoubleOrNull()) }, enabled = text.toDoubleOrNull() != null) { Text("Save") }
            }
        }
        SectionLabel("All entries")
        series.asReversed().forEachIndexed { i, (d, kg) ->
            val prev = series.asReversed().getOrNull(i + 1)?.second
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(d.format(shortDay), Modifier.weight(1f))
                if (prev != null) {
                    val diff = kg - prev
                    Text((if (diff >= 0) "+" else "−") + Training.formatKg(kotlin.math.abs(diff)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                }
                Text("${Training.formatKg(kg)} kg")
                IconButton(onClick = { vm.setWeight(d, null) }) { Icon(Icons.Filled.DeleteOutline, "Delete") }
            }
        }
    }
}

// ------------------------------------------------------------------ weekly review

@Composable
fun ReviewScreen(vm: TrackerViewModel, data: AppData, monday: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val s = remember(data, monday, today) { Life.weekSummary(data, monday, today) }
    val review = data.reviews[monday.toString()] ?: com.seventyfivehard.tracker.data.WeeklyReview()
    var wins by remember(monday) { mutableStateOf(review.wins) }
    var obstacles by remember(monday) { mutableStateOf(review.obstacles) }
    var focus by remember(monday) { mutableStateOf(review.nextFocus) }
    val week = Training.week(data.training, monday)
    DetailScreen(
        "Week of ${monday.format(shortDay)}",
        modifier,
        subtitle = if (week >= 1) "Program week $week${if (Training.isDeload(data.training, week)) " · deload" else ""}" else null,
    ) {
        SectionLabel("Checklist")
        Panel {
            s.checklist.forEach { (text, ok) ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                        tint = if (ok) Palette.Done else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Text(text)
                }
            }
        }
        SectionLabel("Numbers")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("${s.habitPercent}%", "habits", Modifier.weight(1f))
            StatTile("${s.gymSessions}", "gym", Modifier.weight(1f))
            StatTile("${s.footballGames}", "football", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(s.latestWeight?.let { Training.formatKg(it) } ?: "—", "kg", Modifier.weight(1f))
            StatTile(s.weightChange?.let { (if (it >= 0) "+" else "−") + Training.formatKg(kotlin.math.abs(it)) } ?: "—", "kg change", Modifier.weight(1f))
            if (s.retentionDays != null && !data.retention.discreet) {
                StatTile("${s.retentionDays}", data.retention.label.lowercase() + if (s.retentionResets > 0) " · ${s.retentionResets} reset" else "", Modifier.weight(1f))
            } else {
                StatTile("${s.liftsUp}", "lifts up", Modifier.weight(1f))
            }
        }

        SectionLabel("How did the week go?")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { n ->
                FilterChip(selected = review.rating == n, onClick = { vm.updateReview(monday) { it.copy(rating = if (it.rating == n) null else n) } },
                    label = { Text("$n") })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(wins, { wins = it }, label = { Text("What worked") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(obstacles, { obstacles = it }, label = { Text("What got in the way") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(focus, { focus = it }, label = { Text("Next week's one focus") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
        Spacer(Modifier.height(12.dp))
        val nav = LocalNav.current
        Button(
            onClick = {
                vm.updateReview(monday) { it.copy(wins = wins.trim(), obstacles = obstacles.trim(), nextFocus = focus.trim()) }
                nav.pop()
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Save review") }
    }
}

