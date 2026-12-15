package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.domain.Life
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.Muscle
import com.seventyfivehard.tracker.program.Program
import java.time.LocalDate
import kotlin.math.roundToInt

/** Colour for how much of the week's planned work a muscle got: grey, then violet, then cyan when done. */
private fun muscleColor(ratio: Float, empty: Color): Color = when {
    ratio <= 0f -> empty
    ratio < 1f -> lerp(Holo.bright[0].copy(alpha = 0.35f), Holo.bright[0], ratio)
    else -> Holo.bright[1]
}

/** A muscle drawn as a rounded shape, in a 0..1 box for one figure. */
private data class Part(val muscle: Muscle?, val cx: Float, val cy: Float, val w: Float, val h: Float, val corner: Float = 0.5f)

private fun mirror(m: Muscle?, cx: Float, cy: Float, w: Float, h: Float, corner: Float = 0.5f) =
    listOf(Part(m, cx, cy, w, h, corner), Part(m, 1f - cx, cy, w, h, corner))

// Outline shared by both figures (muscle = null): head, neck, torso, arms, legs.
private val silhouette = listOf(
    Part(null, 0.5f, 0.07f, 0.11f, 0.11f),
    Part(null, 0.5f, 0.135f, 0.07f, 0.04f, 0.3f),
    Part(null, 0.5f, 0.33f, 0.36f, 0.34f, 0.25f),
) + mirror(null, 0.24f, 0.33f, 0.1f, 0.3f) + mirror(null, 0.19f, 0.5f, 0.08f, 0.2f) + mirror(null, 0.42f, 0.71f, 0.15f, 0.44f, 0.4f)

private val frontParts = mirror(Muscle.SHOULDERS, 0.29f, 0.2f, 0.12f, 0.08f) +
    mirror(Muscle.CHEST, 0.41f, 0.25f, 0.15f, 0.09f, 0.35f) +
    mirror(Muscle.BICEPS, 0.24f, 0.31f, 0.075f, 0.12f) +
    mirror(Muscle.FOREARMS, 0.19f, 0.46f, 0.065f, 0.14f) +
    listOf(Part(Muscle.ABS, 0.5f, 0.39f, 0.15f, 0.17f, 0.25f)) +
    mirror(Muscle.OBLIQUES, 0.385f, 0.4f, 0.045f, 0.13f) +
    mirror(Muscle.QUADS, 0.42f, 0.62f, 0.12f, 0.2f) +
    mirror(Muscle.CALVES, 0.42f, 0.86f, 0.08f, 0.13f)

private val backParts = listOf(Part(Muscle.UPPER_BACK, 0.5f, 0.21f, 0.3f, 0.09f, 0.4f)) +
    mirror(Muscle.REAR_DELTS, 0.29f, 0.2f, 0.1f, 0.07f) +
    mirror(Muscle.TRICEPS, 0.24f, 0.31f, 0.075f, 0.12f) +
    mirror(Muscle.FOREARMS, 0.19f, 0.46f, 0.065f, 0.14f) +
    mirror(Muscle.LATS, 0.4f, 0.32f, 0.11f, 0.14f) +
    listOf(Part(Muscle.LOWER_BACK, 0.5f, 0.42f, 0.14f, 0.07f, 0.35f)) +
    mirror(Muscle.GLUTES, 0.43f, 0.52f, 0.13f, 0.1f) +
    mirror(Muscle.HAMSTRINGS, 0.42f, 0.66f, 0.11f, 0.17f) +
    mirror(Muscle.CALVES, 0.42f, 0.86f, 0.09f, 0.13f)

private fun DrawScope.part(p: Part, origin: Offset, box: Size, color: Color) {
    val w = p.w * box.width
    val h = p.h * box.height
    drawRoundRect(
        color,
        Offset(origin.x + p.cx * box.width - w / 2, origin.y + p.cy * box.height - h / 2),
        Size(w, h),
        CornerRadius(minOf(w, h) * p.corner),
    )
}

/** Front and back figures side by side, each muscle coloured by this week's done vs planned sets. */
@Composable
fun BodyMap(ratios: Map<Muscle, Float>, modifier: Modifier = Modifier, showLabels: Boolean = true) {
    val empty = MaterialTheme.colorScheme.outlineVariant
    BodyFigure(Muscle.entries.associateWith { muscleColor(ratios[it] ?: 0f, empty) }, modifier, showLabels)
}

/** The two figures with each muscle in the given colour. */
@Composable
fun BodyFigure(colors: Map<Muscle, Color>, modifier: Modifier = Modifier, showLabels: Boolean = true) {
    val body = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.15f)) {
            val box = Size(size.width / 2, size.height)
            listOf(Offset.Zero to frontParts, Offset(size.width / 2, 0f) to backParts).forEach { (origin, parts) ->
                silhouette.forEach { part(it, origin, box, body) }
                parts.forEach { part(it, origin, box, colors.getValue(it.muscle!!)) }
            }
        }
        if (showLabels) Row(Modifier.fillMaxWidth()) {
            Text("Front", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Back", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun weekRatios(data: AppData, today: LocalDate): Pair<Map<Muscle, Double>, Map<Muscle, Double>> {
    val monday = Life.weekStart(today)
    val done = Training.muscleSets(data.training, monday)
    val planned = Training.plannedMuscleSets(data.training, Training.isDeload(data.training, Training.week(data.training, today)))
    return done to planned
}

/** Train tab card: the body map at a glance. */
@Composable
fun MuscleCard(data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val (done, planned) = remember(data.training.sessions, today) { weekRatios(data, today) }
    val ratios = Muscle.entries.associateWith { m -> ((done[m] ?: 0.0) / (planned[m] ?: 1.0).coerceAtLeast(1.0)).toFloat() }
    val behind = Muscle.entries.filter { (ratios[it] ?: 0f) < 1f }
    Panel(onClick = { nav.push(Routes.MUSCLES) }) {
        BodyMap(ratios, Modifier.fillMaxWidth().padding(horizontal = 24.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            if (behind.isEmpty()) "Every muscle got its planned work this week." else
                "${fmtSets(Muscle.entries.sumOf { done[it] ?: 0.0 })} of ${fmtSets(Muscle.entries.sumOf { planned[it] ?: 0.0 })} planned sets done so far this week",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("Tap for sets per muscle", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuscleMapScreen(data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val (done, planned) = remember(data.training.sessions, today) { weekRatios(data, today) }
    val ratios = Muscle.entries.associateWith { m -> ((done[m] ?: 0.0) / (planned[m] ?: 1.0).coerceAtLeast(1.0)).toFloat() }
    var recovery by rememberSaveable { mutableStateOf(false) }
    DetailScreen("Muscles", modifier, subtitle = if (recovery) "What's recovering, ready, or waiting for work" else "Sets done vs the program's plan, Monday to Sunday") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            SegmentedButton(selected = !recovery, onClick = { recovery = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("This week") }
            SegmentedButton(selected = recovery, onClick = { recovery = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Rested?") }
        }
        if (recovery) {
            RecoveryView(data, today)
        } else {
        Panel {
            BodyMap(ratios, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Legend(MaterialTheme.colorScheme.outlineVariant, "Not yet")
                Legend(Holo.bright[0].copy(alpha = 0.7f), "Started")
                Legend(Holo.bright[1], "Done")
            }
        }
        Text("Main movers count a full set, helpers half (bench press counts fully for chest, half for triceps).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
        Panel(padding = 12.dp) {
            Muscle.entries.sortedBy { ratios[it] ?: 0f }.forEach { m ->
                val d = done[m] ?: 0.0
                val p = planned[m] ?: 0.0
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row {
                        Text(m.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text("${fmtSets(d)} of ${fmtSets(p)} sets", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(4.dp))
                    Bar((ratios[m] ?: 0f), color = muscleColor((ratios[m] ?: 0f).coerceAtLeast(0.05f), MaterialTheme.colorScheme.outlineVariant), height = 6.dp)
                }
            }
        }
        }
    }
}

enum class Readiness(val label: String) { RECOVERING("Recovering"), READY("Ready"), UNTRAINED("Waiting for work") }

/** Under 2 days since a muscle worked: recovering. Up to a week: ready. Longer, or never: waiting for work. */
fun readiness(last: LocalDate?, today: LocalDate): Readiness {
    val days = last?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) } ?: return Readiness.UNTRAINED
    return when {
        days < 2 -> Readiness.RECOVERING
        days < 7 -> Readiness.READY
        else -> Readiness.UNTRAINED
    }
}

@Composable
private fun readinessColor(r: Readiness): Color = when (r) {
    Readiness.RECOVERING -> Holo.bright[2]
    Readiness.READY -> Holo.bright[1]
    Readiness.UNTRAINED -> MaterialTheme.colorScheme.outlineVariant
}

@Composable
private fun RecoveryView(data: AppData, today: LocalDate) {
    val last = remember(data.training.sessions) { Training.lastTrained(data.training) }
    val states = Muscle.entries.associateWith { readiness(last[it], today) }
    val colors = states.mapValues { (_, r) -> readinessColor(r) }
    Panel {
        BodyFigure(colors, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Readiness.entries.forEach { Legend(readinessColor(it), it.label) }
        }
    }
    Text("Recovering: worked in the last 2 days. Ready: 2-6 days ago. Waiting: a week or more.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
    Panel(padding = 12.dp) {
        Muscle.entries.sortedWith(compareBy({ states.getValue(it).ordinal }, { it.ordinal })).forEach { m ->
            val d = last[m]
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(12.dp)) { drawCircle(colors.getValue(m)) }
                Spacer(Modifier.width(10.dp))
                Text(m.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    when (val days = d?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) }) {
                        null -> "Not yet"
                        0L -> "Today"
                        1L -> "Yesterday"
                        else -> "$days days ago"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Train tab nudge: the muscle that has waited longest, and the planned session that works it. */
@Composable
fun RecoveryInsight(data: AppData, today: LocalDate) {
    val t = data.training
    if (t.sessions.none { it.finished } || Training.week(t, today) < 1) return
    val last = remember(t.sessions) { Training.lastTrained(t) }
    val planned = remember(t.plan) { Training.plannedMuscleSets(t) }
    val waiting = Muscle.entries
        .filter { readiness(last[it], today) == Readiness.UNTRAINED && (planned[it] ?: 0.0) >= 4 }
        .maxByOrNull { planned[it] ?: 0.0 } ?: return
    val days = last[waiting]?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) }
    val next = Training.nextSessionFor(t, waiting, today)
    val nav = LocalNav.current
    Panel(onClick = { nav.push(Routes.MUSCLES) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.AccessibilityNew, Holo.bright[1], size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Your ${waiting.label.lowercase()} " + (if (days == null) "haven't been trained yet" else "haven't had work in $days days"),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    next?.let { (d, id) -> "${com.seventyfivehard.tracker.program.Plans.routineName(t, id)} ${if (d == today) "today" else "on " + d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} takes care of that." }
                        ?: "Nothing planned this week works them as a main mover.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A friendly sense of scale for a big total. */
fun liftedComparison(kg: Double): String? = when {
    kg >= 150_000 -> "About ${"%.1f".format(kg / 150_000)} blue whales"
    kg >= 6_000 -> "About ${(kg / 6_000).roundToInt()} African elephants"
    kg >= 1_500 -> "About ${(kg / 1_500).roundToInt()} cars"
    else -> null
}

private fun fmtSets(x: Double) = if (x == x.roundToInt().toDouble()) "${x.roundToInt()}" else "%.1f".format(x)

@Composable
private fun Legend(color: Color, text: String) {
    Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(12.dp)) { drawCircle(color) }
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------ records

@Composable
fun RecordsScreen(data: AppData, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val bests = remember(data.training.sessions) { Training.personalBests(data.training) }
    val recentFrom = LocalDate.now().minusDays(14)
    DetailScreen("Personal records", modifier, subtitle = "Your best set and estimated 1-rep max for each lift") {
        val life = remember(data.training.sessions) { Training.lifetime(data.training) }
        val streak = remember(data.training.sessions) { Training.weekStreak(data.training, LocalDate.now()) }
        if (life.workouts > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(formatVolume(life.kg), "lifted in total", Modifier.weight(1f))
                StatTile("${life.workouts}", "workouts", Modifier.weight(1f))
                StatTile("$streak", if (streak == 1) "week streak" else "weeks in a row", Modifier.weight(1f))
            }
            Text(
                listOfNotNull("${life.sets} sets", if (life.minutes > 0) "${life.minutes / 60} h ${life.minutes % 60} min" else null, liftedComparison(life.kg))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
            )
        }
        if (bests.isEmpty()) {
            EmptyState(Icons.Filled.EmojiEvents, "No records yet", "Finish a workout and your best sets show up here.")
        } else {
            SectionLabel("Best lifts", info = "1rm")
            Panel(padding = 8.dp) {
                bests.forEachIndexed { i, b ->
                    val ex = libraryExercise(data.training, b.exerciseId)
                    val fresh = b.lastPr?.let { !it.isBefore(recentFrom) } == true
                    ListRow(
                        ex.name,
                        subtitle = listOfNotNull(
                            "Best ${setText(b.best, ex)} (${b.bestDate.format(shortDay)})",
                            b.e1rm?.let { "1RM about ${Training.formatKg(Training.roundTo(it, 0.5))} kg" },
                        ).joinToString(" · "),
                        icon = if (fresh) Icons.Filled.EmojiEvents else Icons.Filled.FitnessCenter,
                        tint = if (fresh) MaterialTheme.tones.warning else MaterialTheme.colorScheme.primary,
                        onClick = { nav.push(Routes.exercise(b.exerciseId)) },
                        trailing = { if (fresh) Badge("New", MaterialTheme.tones.warningText) else Chevron() },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    if (i < bests.lastIndex) RowDivider(inset = 62.dp)
                }
            }
            Text("1RM is estimated from your sets with the Epley formula (weight × (1 + reps/30)); treat it as a guide, not a test.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
