package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.domain.Training.DayActivity
import com.seventyfivehard.tracker.program.SessionDay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun activityColor(a: DayActivity): Color = when (a) {
    DayActivity.GYM -> MaterialTheme.colorScheme.primary
    DayActivity.STARTED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    DayActivity.OTHER -> Holo.bright[1].copy(alpha = 0.55f)
    DayActivity.NONE -> MaterialTheme.colorScheme.surfaceContainerHighest
}

@Composable
private fun CalendarLegend() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        listOf(DayActivity.GYM to "Gym", DayActivity.STARTED to "Started", DayActivity.OTHER to "Posture or football", DayActivity.NONE to "Rest").forEach { (a, label) ->
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(activityColor(a)))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
        }
    }
}

/**
 * The last [weeks] weeks as a grid: one column per week (Monday on top), one square per day.
 * Tap a day to open what you did.
 */
@Composable
fun ActivityHeatmap(data: AppData, today: LocalDate, weeks: Int, onDay: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val monday = today.minusDays(today.dayOfWeek.value - 1L)
    val first = monday.minusWeeks(weeks - 1L)
    val days = remember(data.training, today, weeks) { Training.activityRange(data.training, first, today) }
    val colors = DayActivity.entries.associateWith { activityColor(it) }
    val todayColor = MaterialTheme.colorScheme.onSurface
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = labelColor)
    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(weeks / 8.6f)
            .pointerInput(weeks, today) {
                detectTapGestures { pos ->
                    val cell = size.width / weeks.toFloat()
                    val top = cell * 1.4f
                    val col = (pos.x / cell).toInt()
                    val row = ((pos.y - top) / cell).toInt()
                    if (col in 0 until weeks && row in 0..6 && pos.y >= top) {
                        val d = first.plusWeeks(col.toLong()).plusDays(row.toLong())
                        if (!d.isAfter(today)) onDay(d)
                    }
                }
            },
    ) {
        val cell = size.width / weeks
        val gap = cell * 0.18f
        val top = cell * 1.4f
        for (col in 0 until weeks) {
            val weekStart = first.plusWeeks(col.toLong())
            // Month label over the first column of each month.
            val firstOfMonth = (0..6).map { weekStart.plusDays(it.toLong()) }.firstOrNull { it.dayOfMonth == 1 }
            // The first column gets a label too, unless a new month starts in the next two (they'd overlap).
            val monthSoon = (1..2).any { c -> (0..6).any { first.plusWeeks((col + c).toLong()).plusDays(it.toLong()).dayOfMonth == 1 } }
            if (firstOfMonth != null || (col == 0 && !monthSoon)) {
                val m = (firstOfMonth ?: weekStart).month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                drawText(measurer, m, Offset(col * cell, 0f), style = labelStyle)
            }
            for (row in 0..6) {
                val d = weekStart.plusDays(row.toLong())
                if (d.isAfter(today)) continue
                val a = days[d] ?: DayActivity.NONE
                val tl = Offset(col * cell + gap / 2, top + row * cell + gap / 2)
                val sz = Size(cell - gap, cell - gap)
                drawRoundRect(colors.getValue(a), tl, sz, CornerRadius(sz.width * 0.25f))
                if (d == today) drawRoundRect(todayColor, tl, sz, CornerRadius(sz.width * 0.25f), style = Stroke(width = gap * 0.8f))
            }
        }
    }
}

/** Train tab card: about four months of training at a glance. */
@Composable
fun CalendarCard(data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val from = today.minusWeeks(16)
    val gymDays = remember(data.training.sessions, today) {
        data.training.sessions.filter { it.finished && !LocalDate.parse(it.date).isBefore(from) }.map { it.date }.distinct().size
    }
    Panel {
        ActivityHeatmap(data, today, weeks = 17, onDay = { nav.push(Routes.calendar(it)) })
        Spacer(Modifier.height(8.dp))
        CalendarLegend()
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$gymDays gym days in the last 4 months", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { nav.push(Routes.calendar(today)) }) { Text("Year view") }
        }
    }
}

/** A year of training, month by month. Tap a day to see what you did. */
@Composable
fun CalendarScreen(vm: TrackerViewModel, data: AppData, start: LocalDate, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    var year by rememberSaveable { mutableIntStateOf(start.year) }
    var selectedText by rememberSaveable { mutableStateOf(start.toString()) }
    val selected = LocalDate.parse(selectedText)
    val t = data.training
    val yearDays = remember(t, year, today) {
        Training.activityRange(t, LocalDate.of(year, 1, 1), if (year >= today.year) today else LocalDate.of(year, 12, 31))
    }
    val workouts = t.sessions.count { it.finished && it.date.startsWith("$year-") }
    DetailScreen("Workout calendar", modifier, subtitle = "Every day you trained") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { year -= 1 }) { Icon(Icons.Filled.ChevronLeft, "Previous year") }
            Text("$year", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            IconButton(onClick = { year += 1 }, enabled = year < today.year) { Icon(Icons.Filled.ChevronRight, "Next year") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 12.dp)) {
            StatTile("$workouts", "workouts", Modifier.weight(1f))
            StatTile("${yearDays.values.count { it != DayActivity.NONE }}", "active days", Modifier.weight(1f))
            StatTile("${Training.longestWeekStreak(t)}", "best week streak", Modifier.weight(1f))
        }
        CalendarLegend()
        Spacer(Modifier.height(8.dp))
        (1..12).chunked(3).forEach { months ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                months.forEach { m ->
                    MonthGrid(YearMonth.of(year, m), yearDays, today, selected, Modifier.weight(1f)) { selectedText = it.toString() }
                }
            }
        }

        // What happened on the selected day
        SectionLabel(selected.format(dayMonth))
        val sessions = t.sessions.filter { it.date == selected.toString() }
        val key = selected.toString()
        Panel(padding = 8.dp) {
            if (sessions.isEmpty() && key !in t.posture && key !in t.football) {
                Text("Rest day", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(8.dp))
            }
            sessions.forEach { s ->
                val day = SessionDay.valueOf(s.day)
                ListRow(
                    day.title,
                    subtitle = if (s.finished) "${Training.doneSetCount(s)} sets · ${formatVolume(Training.volume(s))}" else "Not finished · ${Training.doneSetCount(s)} sets ticked",
                    icon = Icons.Filled.FitnessCenter,
                    tint = MaterialTheme.colorScheme.primary,
                    onClick = { nav.push(if (s.finished) Routes.summary(s.id) else Routes.session(s.id)) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            if (key in t.posture) Text("Posture routine done", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
            if (key in t.football) Text("Football", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, days: Map<LocalDate, DayActivity>, today: LocalDate, selected: LocalDate, modifier: Modifier, onDay: (LocalDate) -> Unit) {
    Column(modifier) {
        Text(month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()), style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 4.dp))
        val lead = month.atDay(1).dayOfWeek.value - 1
        val cells = lead + month.lengthOfMonth()
        (0 until (cells + 6) / 7).forEach { week ->
            Row {
                (0..6).forEach { dow ->
                    val n = week * 7 + dow - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(1.dp), contentAlignment = Alignment.Center) {
                        if (n in 1..month.lengthOfMonth()) {
                            val d = month.atDay(n)
                            val future = d.isAfter(today)
                            val a = days[d] ?: DayActivity.NONE
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (future) Color.Transparent else activityColor(a))
                                    .border(if (d == selected) 1.5.dp else 0.dp, if (d == selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, RoundedCornerShape(3.dp))
                                    .clickable(enabled = !future) { onDay(d) },
                            )
                        }
                    }
                }
            }
        }
    }
}
