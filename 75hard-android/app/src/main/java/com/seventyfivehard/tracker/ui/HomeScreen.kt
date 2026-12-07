package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Habit
import com.seventyfivehard.tracker.data.HabitKind
import com.seventyfivehard.tracker.domain.AttemptStatus
import com.seventyfivehard.tracker.domain.Life
import com.seventyfivehard.tracker.domain.Retention
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.domain.doneCount
import com.seventyfivehard.tracker.domain.log
import com.seventyfivehard.tracker.domain.status
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.Program
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM")
val shortDay: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM")

/** "Week 3 of 12", or where the program stands when outside the block. */
fun programLine(data: AppData, today: LocalDate): String {
    val week = Training.week(data.training, today)
    return when {
        week < 1 -> "Program starts ${Training.start(data.training).format(shortDay)}"
        week > Program.WEEKS -> "12-week block finished"
        else -> "Week $week of ${Program.WEEKS}"
    }
}

@Composable
fun HomeScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val (done, total) = Life.habitScore(data, today)
    TabPage(
        title = today.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() },
        subtitle = "${today.format(dayMonth)} · ${programLine(data, today)}",
        modifier = modifier,
    ) {
        SectionLabel("Daily habits · $done of $total")
        Panel {
            Life.activeHabits(data).forEach { habit -> HabitRow(vm, data, habit, today) }
            TextButton(onClick = { nav.push(Routes.HABITS) }) { Text("Edit habits") }
        }

        SectionLabel("Training")
        TodayTrainingCard(vm, data, today)

        SectionLabel("Pelvic floor")
        PelvicCard(vm, data, today)

        if (data.retention.enabled) {
            SectionLabel(data.retention.label)
            RetentionCard(vm, data, today)
        }

        SectionLabel("Body weight")
        WeighInCard(vm, data, today)

        data.challenge.current?.let { attempt ->
            SectionLabel("75 Hard")
            Panel(onClick = { nav.push(Routes.CHALLENGE) }) {
                val status = attempt.status(today)
                val line = when (status) {
                    is AttemptStatus.Active -> "Day ${status.day} of 75 · ${attempt.log(today).doneCount()}/7 tasks today"
                    is AttemptStatus.Missed -> "Day ${status.day} wasn't completed: open to decide"
                    is AttemptStatus.NotStarted -> "Starts ${status.startsOn.format(shortDay)}"
                    AttemptStatus.Completed -> "Complete. Well done."
                }
                ChevronRow(title = "Attempt #${attempt.number}", subtitle = line)
            }
        }

        val monday = Life.weekStart(today)
        val reviewWeek = when (today.dayOfWeek) {
            DayOfWeek.SUNDAY -> monday
            DayOfWeek.MONDAY -> monday.minusWeeks(1)
            else -> null
        }
        if (reviewWeek != null) {
            SectionLabel("Weekly review")
            val doneReview = data.reviews[reviewWeek.toString()]?.let { it.rating != null || it.wins.isNotBlank() } == true
            Panel(onClick = { nav.push(Routes.review(reviewWeek)) }) {
                ChevronRow(
                    title = if (reviewWeek == monday) "Review this week" else "Review last week",
                    subtitle = if (doneReview) "Done. Tap to look back." else "5 minutes: what worked, what didn't, next week's focus",
                )
            }
        }

        val next = data.milestones.filter { it.doneDate == null }.minByOrNull { it.targetDate ?: "9999" }
        if (next != null) {
            SectionLabel("Next milestone")
            Panel(onClick = { nav.push(Routes.MILESTONES) }) {
                ChevronRow(next.title, next.targetDate?.let { "Target ${LocalDate.parse(it).format(shortDay)}" } ?: "No target date", icon = Icons.Filled.Flag)
            }
        }
    }
}

@Composable
fun ChevronRow(title: String, subtitle: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HabitRow(vm: TrackerViewModel, data: AppData, habit: Habit, today: LocalDate) {
    val nav = LocalNav.current
    val done = Life.habitDone(data, habit, today)
    val auto = habit.kind != HabitKind.MANUAL
    val subtitle = when (habit.kind) {
        HabitKind.MANUAL -> null
        HabitKind.AUTO_TRAINING -> "Ticks itself when you finish a session or the posture routine"
        HabitKind.AUTO_PELVIC -> "Ticks itself at 2 sets (${Training.pelvicSets(data.training, today)} so far)"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable {
                when (habit.kind) {
                    HabitKind.MANUAL -> vm.toggleHabit(habit.id, today)
                    HabitKind.AUTO_PELVIC -> nav.push(Routes.pelvic(today))
                    HabitKind.AUTO_TRAINING -> {
                        val day = Training.gymDay(today)
                        if (day != null) nav.push(Routes.session(vm.openSession(today, day))) else nav.push(Routes.posture(today))
                    }
                }
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = if (done) "Done" else "Not done",
            tint = if (done) Palette.Done else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(habit.name, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (auto) Badge("auto", MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun TodayTrainingCard(vm: TrackerViewModel, data: AppData, date: LocalDate) {
    val nav = LocalNav.current
    val week = Training.week(data.training, date)
    val key = date.toString()
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (week in 1..Program.WEEKS) Badge("Week $week of ${Program.WEEKS}")
            if (Training.isDeload(week)) Badge("Deload", Palette.Reading)
        }
        Spacer(Modifier.height(8.dp))
        when (val plan = Training.plan(date)) {
            is PlanDay.Gym -> {
                val session = data.training.sessions.lastOrNull { it.date == key && it.day == plan.day.name }
                val program = Program.sessions.getValue(plan.day)
                Text("${plan.day.title}: ${plan.day.focus}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Posture warm-up · ${program.exercises.size} lifts · abs · pelvic floor cool-down",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (Training.isDeload(week)) {
                    Text("Deload week: about 60% of your usual weight, half the sets.", style = MaterialTheme.typography.bodySmall, color = Palette.Reading)
                }
                if (date.minusDays(1).toString() in data.training.football && plan.day.name.startsWith("LOWER")) {
                    Text("Football yesterday: cut one set from each leg exercise.", style = MaterialTheme.typography.bodySmall, color = Palette.Outdoor)
                }
                Spacer(Modifier.height(10.dp))
                val doneSets = session?.exercises?.sumOf { l -> l.sets.count { it.done } } ?: 0
                val allSets = session?.exercises?.sumOf { it.sets.size } ?: 0
                when {
                    session?.finished == true -> OutlinedButton(onClick = { nav.push(Routes.session(session.id)) }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.CheckCircle, null, tint = Palette.Done)
                        Spacer(Modifier.width(8.dp))
                        Text("Done · $doneSets sets logged")
                    }
                    session != null -> Button(onClick = { nav.push(Routes.session(session.id)) }, Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Continue · $doneSets of $allSets sets")
                    }
                    else -> Button(onClick = { nav.push(Routes.session(vm.openSession(date, plan.day))) }, Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Start ${plan.day.title}")
                    }
                }
            }
            PlanDay.FootballOrPosture -> {
                Text("Football or rest, plus the posture routine", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FootballAndPosture(vm, data, date)
            }
            PlanDay.RestOrWalk -> {
                Text("Rest or a 30-45 min walk", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FootballAndPosture(vm, data, date)
            }
        }
    }
}

@Composable
fun FootballAndPosture(vm: TrackerViewModel, data: AppData, date: LocalDate) {
    val nav = LocalNav.current
    val football = date.toString() in data.training.football
    val posture = date.toString() in data.training.posture
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(
            selected = football,
            onClick = { vm.toggleFootball(date) },
            label = { Text("Football") },
            leadingIcon = { Icon(Icons.Filled.SportsSoccer, null, Modifier.size(18.dp)) },
        )
        if (posture) {
            OutlinedButton(onClick = { nav.push(Routes.posture(date)) }) {
                Icon(Icons.Filled.CheckCircle, null, tint = Palette.Done, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Posture done")
            }
        } else {
            FilledTonalButton(onClick = { nav.push(Routes.posture(date)) }) { Text("Posture routine") }
        }
    }
}

@Composable
fun PelvicCard(vm: TrackerViewModel, data: AppData, date: LocalDate) {
    val nav = LocalNav.current
    val sets = Training.pelvicSets(data.training, date)
    val dose = Training.pelvicDose(Training.week(data.training, date))
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$sets of ${Program.PELVIC_SETS_TARGET}-${Program.PELVIC_SETS_MAX} sets today", style = MaterialTheme.typography.titleMedium)
                Text(
                    buildString {
                        append("${dose.slowHolds} x ${dose.holdSec} s holds")
                        if (dose.longHolds > 0) append(" + ${dose.longHolds} x ${dose.longHoldSec} s")
                        append(" · ${dose.quickFlicks} flicks · ${dose.reverseKegels} x ${dose.reverseSec} s let go · ${dose.position.lowercase()}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(Program.PELVIC_SETS_MAX) { i ->
                    Box(
                        Modifier.size(12.dp).background(
                            if (i < sets) Palette.Done else MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape,
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { nav.push(Routes.pelvic(date)) }, Modifier.weight(1f)) { Text("Guided set") }
            OutlinedButton(onClick = { vm.addPelvicSet(date, 1) }) { Text("+1") }
            if (sets > 0) OutlinedButton(onClick = { vm.addPelvicSet(date, -1) }) { Text("−1") }
        }
    }
}

@Composable
fun RetentionCard(vm: TrackerViewModel, data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val r = data.retention
    var revealed by rememberSaveable { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }
    if (r.discreet && !revealed) {
        Panel(onClick = { revealed = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Text("Private · tap to show", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    val days = Retention.currentDays(r, today)
    val next = Retention.nextMilestone(days)
    val status = Retention.status(r, today)
    val todayLog = r.daily[today.toString()]
    Panel {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Day ", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 6.dp))
            Text("$days", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text("Longest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${Retention.longest(r, today)} days", style = MaterialTheme.typography.titleMedium)
            }
        }
        LinearProgressIndicator(
            progress = { Retention.progress(days) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        Text(
            if (next != null) "${next - days} days to $next" else "Past 90 days",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (status == Retention.DayStatus.RESET) {
                Text("Reset logged today", Modifier.weight(1f))
                TextButton(onClick = { vm.undoRetentionReset() }) { Text("Undo") }
            } else {
                FilterChip(selected = true, onClick = {}, label = { Text("Held") })
                OutlinedButton(onClick = { askReset = true }) { Text("Reset") }
                Spacer(Modifier.weight(1f))
            }
        }
        Text("Urge today (optional)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { level ->
                FilterChip(
                    selected = todayLog?.urge == level,
                    onClick = { vm.setRetentionDay(today) { it.copy(urge = if (it.urge == level) null else level) } },
                    label = { Text("$level") },
                )
            }
        }
        TextButton(onClick = { nav.push(Routes.RETENTION) }) { Text("History and settings") }
    }

    if (askReset) {
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askReset = false },
            title = { Text("Log a reset") },
            text = {
                Column {
                    Text("This ends the current streak at $days days and starts a new one tomorrow. It stays in your history.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { vm.resetRetention(today, note); askReset = false }) { Text("Log reset") } },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun WeighInCard(vm: TrackerViewModel, data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val series = Life.weightSeries(data)
    val todayKg = data.weighIns[today.toString()]
    var text by remember(todayKg) { mutableStateOf(todayKg?.let { Training.formatKg(it) } ?: "") }
    Panel {
        val latest = series.lastOrNull()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (today.dayOfWeek == DayOfWeek.FRIDAY) "Friday weigh-in" else "Weigh-in",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (today.dayOfWeek == DayOfWeek.FRIDAY) FontWeight.Bold else null,
                )
                if (latest != null) {
                    Text(
                        "Last: ${Training.formatKg(latest.second)} kg on ${latest.first.format(shortDay)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (series.size >= 2) {
            Sparkline(series.takeLast(12).map { it.second.toFloat() }, Modifier.padding(vertical = 8.dp).clickable { nav.push(Routes.WEIGHT) })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }.take(5) },
                label = { Text("Today (kg)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { vm.setWeight(today, text.toDoubleOrNull()) }, enabled = text.toDoubleOrNull() != null) { Text("Save") }
        }
        TextButton(onClick = { nav.push(Routes.WEIGHT) }) { Text("All weigh-ins") }
    }
}
