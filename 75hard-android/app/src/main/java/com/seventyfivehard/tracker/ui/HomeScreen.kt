package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import java.time.LocalTime
import java.time.format.DateTimeFormatter

val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM")
val shortDay: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM")

/** "Week 3 of 12", or where the plan stands when outside its block. Open-ended plans show the week number. */
fun programLine(data: AppData, today: LocalDate): String {
    val week = Training.week(data.training, today)
    val weeks = com.seventyfivehard.tracker.program.Plans.active(data.training).weeks
    return when {
        week < 1 -> "Program starts ${Training.start(data.training).format(shortDay)}"
        weeks == null -> "Week $week"
        week > weeks -> "$weeks-week block finished"
        else -> "Week $week of $weeks"
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
fun HomeScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    TabPage(
        title = greeting(),
        subtitle = today.format(dayMonth),
        modifier = modifier,
        action = {
            IconButton(onClick = { nav.push(Routes.MORE) }) { Icon(Icons.Filled.GridView, "More: 75 Hard, habits, weigh-ins, settings", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        DaySummary(data, today)

        if (data.whoop.connected || data.whoop.days[today.toString()] != null) {
            SectionLabel("Recovery")
            WhoopTodayCard(data, today)
        }

        SectionLabel("Up next")
        UpNextCard(vm, data, today)

        SectionLabel("Food")
        FoodTodayCard(data, today)

        SectionLabel("Habits", action = "Edit", onAction = { nav.push(Routes.HABITS) })
        Panel(padding = 8.dp) {
            val habits = Life.activeHabits(data)
            habits.forEachIndexed { i, habit ->
                HabitRow(vm, data, habit, today)
                if (i < habits.lastIndex) RowDivider(inset = 52.dp)
            }
        }

        SectionLabel("Quick check-ins")
        QuickTiles(vm, data, today)

        data.challenge.current?.let { attempt ->
            SectionLabel("75 Hard")
            Panel(padding = 8.dp) {
                val status = attempt.status(today)
                val line = when (status) {
                    is AttemptStatus.Active -> "Day ${status.day} of 75 · ${attempt.log(today).doneCount()} of 7 tasks done"
                    is AttemptStatus.Missed -> "Day ${status.day} wasn't completed. Tap to decide what to do."
                    is AttemptStatus.NotStarted -> "Starts ${status.startsOn.format(shortDay)}"
                    AttemptStatus.Completed -> "Complete. Well done."
                }
                ListRow("Attempt #${attempt.number}", subtitle = line, icon = Icons.Filled.LocalFireDepartment, tint = Palette.Fire,
                    onClick = { nav.push(Routes.CHALLENGE) })
            }
        }

        val monday = Life.weekStart(today)
        val reviewWeek = when (today.dayOfWeek) {
            DayOfWeek.SUNDAY -> monday
            DayOfWeek.MONDAY -> monday.minusWeeks(1)
            else -> null
        }
        val next = data.milestones.filter { it.doneDate == null }.minByOrNull { it.targetDate ?: "9999" }
        if (reviewWeek != null || next != null) {
            SectionLabel("Plan")
            Panel(padding = 8.dp) {
                if (reviewWeek != null) {
                    val doneReview = data.reviews[reviewWeek.toString()]?.let { it.rating != null || it.wins.isNotBlank() } == true
                    ListRow(
                        if (reviewWeek == monday) "Review this week" else "Review last week",
                        subtitle = if (doneReview) "Done. Tap to look back." else "5 minutes: what worked, what didn't, one focus",
                        icon = Icons.Filled.EventNote,
                        tint = MaterialTheme.tones.calm,
                        onClick = { nav.push(Routes.review(reviewWeek)) },
                    )
                }
                if (reviewWeek != null && next != null) RowDivider()
                if (next != null) {
                    ListRow(
                        next.title,
                        subtitle = next.targetDate?.let { "Milestone · target ${LocalDate.parse(it).format(shortDay)}" } ?: "Milestone",
                        icon = Icons.Filled.Flag,
                        tint = MaterialTheme.tones.info,
                        onClick = { nav.push(Routes.MILESTONES) },
                    )
                }
            }
        }
    }
}

/** Ring with today's habit score, plus where the program and streak stand. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaySummary(data: AppData, today: LocalDate) {
    val (done, total) = Life.habitScore(data, today)
    val complete = total > 0 && done == total
    HoloPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(
                if (total == 0) 0f else done.toFloat() / total,
                size = 76.dp,
                stroke = 8.dp,
                color = if (complete) Color(0xFF6EE7B7) else Color.White,
                track = Color.White.copy(alpha = 0.22f),
            ) {
                Text("$done/$total", style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        complete -> "Everything done today"
                        done == 0 -> "Let's get the day going"
                        else -> "${total - done} habit${if (total - done == 1) "" else "s"} to go"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val week = Training.week(data.training, today)
                    Badge(programLine(data, today), Color.White)
                    if (Training.isDeload(data.training, week)) Badge("Deload week", Color(0xFFFDE68A))
                    if (data.retention.enabled && !data.retention.discreet) {
                        Badge("${data.retention.label} day ${Retention.currentDays(data.retention, today)}", Color.White)
                    }
                }
            }
        }
    }
}

/** The one thing to do next for training today, with a single clear button. */
@Composable
fun UpNextCard(vm: TrackerViewModel, data: AppData, date: LocalDate) {
    val nav = LocalNav.current
    val week = Training.week(data.training, date)
    val key = date.toString()
    var picking by remember { mutableStateOf(false) }
    if (picking) PlanPickerSheet(data, date, onPick = { vm.setDayPlan(date, it); picking = false }) { picking = false }
    val changed = key in data.training.dayPlan
    Panel {
        when (val plan = Training.plan(data.training, date)) {
            is PlanDay.Gym -> {
                val session = data.training.sessions.lastOrNull { it.date == key && it.day == plan.routine }
                val routine = com.seventyfivehard.tracker.program.Plans.resolve(data.training, plan.routine)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.FitnessCenter, MaterialTheme.colorScheme.primary, size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(com.seventyfivehard.tracker.program.Plans.routineName(data.training, plan.routine, session?.name), style = MaterialTheme.typography.titleLarge)
                        Text(listOfNotNull(routine?.focus?.takeIf { it.isNotBlank() }, routine?.let { "${it.exercises.size} exercises" }, routine?.let { "about ${estimateMinutes(it)} min" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (session == null) ChangeButton { picking = true }
                }
                if (changed) Note(Icons.Filled.SwapHoriz, "Your pick for today (the plan said ${planLabel(data.training, Training.basePlan(data.training, date))})", MaterialTheme.colorScheme.primary)
                if (Training.isDeload(data.training, week)) Note(Icons.Filled.Info, "Deload: about 60% weight, half the sets.", MaterialTheme.tones.warningText)
                if (session?.finished != true) RecoveryAdvice(vm, data, date, session?.id)
                if (date.minusDays(1).toString() in data.training.football && Training.trainsLegs(data.training, plan.routine)) {
                    Note(Icons.Filled.SportsSoccer, "Football yesterday: drop one set per leg exercise.", MaterialTheme.tones.infoText)
                }
                Spacer(Modifier.height(14.dp))
                val doneSets = session?.exercises?.sumOf { l -> l.sets.count { it.done } } ?: 0
                val allSets = session?.exercises?.sumOf { it.sets.size } ?: 0
                when {
                    session?.finished == true -> DoneRow("Workout done · $doneSets sets") { nav.push(Routes.summary(session.id)) }
                    session != null -> {
                        Bar(if (allSets == 0) 0f else doneSets.toFloat() / allSets)
                        Spacer(Modifier.height(10.dp))
                        BigButton("Continue · $doneSets of $allSets sets", { nav.push(Routes.session(session.id)) }, icon = Icons.Filled.PlayArrow)
                    }
                    else -> BigButton("Start workout", { nav.push(Routes.session(vm.openSession(date, plan.routine))) }, icon = Icons.Filled.PlayArrow)
                }
            }
            else -> {
                val posture = key in data.training.posture
                val football = key in data.training.football
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.SelfImprovement, MaterialTheme.tones.calm, size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Posture routine", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (plan == PlanDay.FootballOrPosture) "10 min guided · football or rest day" else "10 min guided · rest or a 30-45 min walk",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ChangeButton { picking = true }
                }
                if (changed) Note(Icons.Filled.SwapHoriz, "Your pick for today (the plan said ${planLabel(data.training, Training.basePlan(data.training, date))})", MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(14.dp))
                if (posture) DoneRow("Posture routine done") { nav.push(Routes.posture(date)) }
                else BigButton("Start posture routine", { nav.push(Routes.posture(date)) }, icon = Icons.Filled.PlayArrow)
                Spacer(Modifier.height(8.dp))
                FilterChip(
                    selected = football,
                    onClick = { vm.toggleFootball(date) },
                    label = { Text(if (football) "Played football today" else "Played football today?") },
                    leadingIcon = { Icon(if (football) Icons.Filled.Check else Icons.Filled.SportsSoccer, null, Modifier.size(18.dp)) },
                )
            }
        }
    }
}

@Composable
private fun Note(icon: ImageVector, text: String, color: Color) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
fun DoneRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckDot(true)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text("View", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun ChevronRow(title: String, subtitle: String? = null, icon: ImageVector? = null) {
    ListRow(title, subtitle = subtitle, icon = icon, trailing = { Chevron() })
}

@Composable
private fun HabitRow(vm: TrackerViewModel, data: AppData, habit: Habit, today: LocalDate) {
    val nav = LocalNav.current
    val done = Life.habitDone(data, habit, today)
    val subtitle = when {
        habit.kind == HabitKind.AUTO_TRAINING -> if (done) "Done" else "Ticks itself when you finish today's workout or posture"
        habit.kind == HabitKind.AUTO_PELVIC -> "${Training.pelvicSets(data.training, today)} of ${Program.PELVIC_SETS_TARGET} sets · tap for the timer"
        habit.id == "read" -> "${Life.readingPages(data, today)} of ${data.reading.dailyGoal} pages in the app · or tick by hand"
        else -> null
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable {
                when (habit.kind) {
                    HabitKind.MANUAL -> vm.toggleHabit(habit.id, today)
                    HabitKind.AUTO_PELVIC -> nav.push(Routes.pelvic(today))
                    HabitKind.AUTO_TRAINING -> {
                        val day = Training.gymDay(data.training, today)
                        if (day != null) nav.push(Routes.session(vm.openSession(today, day))) else nav.push(Routes.posture(today))
                    }
                }
            }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckDot(done)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                habit.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (habit.kind != HabitKind.MANUAL) Chevron()
    }
}

/** Two-by-two tiles for the small daily things. */
@Composable
private fun QuickTiles(vm: TrackerViewModel, data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val pelvic = Training.pelvicSets(data.training, today)
    val pages = Life.readingPages(data, today)
    val goal = data.reading.dailyGoal
    val lastBook = data.reading.books.filter { !it.finished }.maxByOrNull { it.lastOpened ?: it.addedOn }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
        Tile(
            Modifier.weight(1f),
            title = "Pelvic floor",
            value = "$pelvic of ${Program.PELVIC_SETS_TARGET}",
            caption = if (pelvic >= Program.PELVIC_SETS_TARGET) "Done for today" else "sets · start timer",
            progress = pelvic.toFloat() / Program.PELVIC_SETS_TARGET,
            color = MaterialTheme.tones.info,
            icon = Icons.Filled.Timer,
        ) { nav.push(Routes.pelvic(today)) }
        Tile(
            Modifier.weight(1f),
            title = "Reading",
            value = "$pages of $goal",
            caption = lastBook?.let { "pages · ${it.title}" } ?: "pages · add a book",
            progress = pages.toFloat() / goal.coerceAtLeast(1),
            color = MaterialTheme.tones.warning,
            icon = Icons.AutoMirrored.Filled.MenuBook,
        ) { if (lastBook != null) nav.push(Routes.reader(lastBook.id)) else nav.goTab(Tab.READ) }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
        val latest = Life.weightSeries(data).lastOrNull()
        val todayKg = data.weighIns[today.toString()]
        val friday = today.dayOfWeek == DayOfWeek.FRIDAY
        var weighing by remember { mutableStateOf(false) }
        Tile(
            Modifier.weight(1f),
            title = "Weight",
            value = latest?.let { "${Training.formatKg(it.second)} kg" } ?: "—",
            caption = when {
                todayKg != null -> "Logged today"
                friday -> "Weigh-in day · tap to log"
                latest != null -> "Last on ${latest.first.format(shortDay)}"
                else -> "Tap to log"
            },
            progress = null,
            color = MaterialTheme.tones.success,
            icon = Icons.Filled.MonitorWeight,
            highlight = friday && todayKg == null,
        ) { weighing = true }
        if (weighing) WeighInDialog(vm, today, todayKg, onDismiss = { weighing = false })

        if (data.retention.enabled) {
            val r = data.retention
            val days = Retention.currentDays(r, today)
            val next = Retention.nextMilestone(days)
            Tile(
                Modifier.weight(1f),
                title = if (r.discreet) "Private" else r.label,
                value = if (r.discreet) "••" else "Day $days",
                caption = if (r.discreet) "Tap to open" else next?.let { "${it - days} days to $it" } ?: "Past 90 days",
                progress = if (r.discreet) null else Retention.progress(days),
                color = MaterialTheme.tones.calm,
                icon = Icons.Filled.Shield,
            ) { nav.push(Routes.RETENTION) }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(
    modifier: Modifier,
    title: String,
    value: String,
    caption: String,
    progress: Float?,
    color: Color,
    icon: ImageVector,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    Panel(
        modifier.fillMaxHeight(),
        onClick = onClick,
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        padding = 14.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        if (progress != null) {
            Spacer(Modifier.height(10.dp))
            Bar(progress, color = color, height = 6.dp)
        }
    }
}

@Composable
fun WeighInDialog(vm: TrackerViewModel, date: LocalDate, current: Double?, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current?.let { Training.formatKg(it) } ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weigh-in") },
        text = {
            Column {
                Text("Same time each Friday, before food, gives the cleanest trend.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.replace(',', '.').filter { c -> c.isDigit() || c == '.' }.take(5) },
                    label = { Text("Weight (kg)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = text.toDoubleOrNull() != null, onClick = { vm.setWeight(date, text.toDoubleOrNull()); onDismiss() }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Full streak card with the daily check-in, used on the streak screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RetentionCard(vm: TrackerViewModel, data: AppData, today: LocalDate) {
    val r = data.retention
    var revealed by rememberSaveable { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }
    if (r.discreet && !revealed) {
        Panel(onClick = { revealed = true }) {
            ListRow("Private", subtitle = "Tap to show", icon = Icons.Filled.Lock, tint = MaterialTheme.colorScheme.onSurfaceVariant, trailing = null)
        }
        return
    }
    val days = Retention.currentDays(r, today)
    val next = Retention.nextMilestone(days)
    val status = Retention.status(r, today)
    val todayLog = r.daily[today.toString()]
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Current streak", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$days", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.tones.calmText)
                    Text(" days", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Longest", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${Retention.longest(r, today)} days", style = MaterialTheme.typography.titleLarge)
            }
        }
        Spacer(Modifier.height(8.dp))
        Bar(Retention.progress(days), color = MaterialTheme.tones.calm)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Retention.MILESTONES.forEach { m ->
                Text(
                    "$m",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (days >= m) MaterialTheme.tones.calmText else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            if (next != null) "${next - days} days to the $next-day mark" else "Past 90 days",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text("Today's check-in", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        if (status == Retention.DayStatus.RESET) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reset logged today. A new streak starts tomorrow.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.undoRetentionReset() }) { Text("Undo") }
            }
        } else {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = true, onClick = {}, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Held") }
                SegmentedButton(selected = false, onClick = { askReset = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Reset") }
            }
            Text("Held is the default; you only need to log a reset.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("Urge level (optional)", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { level ->
                FilterChip(
                    selected = todayLog?.urge == level,
                    onClick = { vm.setRetentionDay(today) { it.copy(urge = if (it.urge == level) null else level) } },
                    label = { Text("$level", Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row {
            Text("Calm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("Strong", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (askReset) {
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askReset = false },
            title = { Text("Log a reset") },
            text = {
                Column {
                    Text("This closes the current streak at $days days and starts a new one tomorrow. It's kept in your history.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(onClick = { vm.resetRetention(today, note); askReset = false }) { Text("Log reset") } },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text("Cancel") } },
        )
    }
}
