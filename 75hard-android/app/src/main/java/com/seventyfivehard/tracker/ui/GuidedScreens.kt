package com.seventyfivehard.tracker.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.DatasetExercise
import com.seventyfivehard.tracker.data.ExerciseMedia
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.PelvicDose
import com.seventyfivehard.tracker.program.PostureItem
import com.seventyfivehard.tracker.program.Program
import com.seventyfivehard.tracker.program.RepUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

// ------------------------------------------------------------------ exercise card

@Composable
fun ExerciseScreen(vm: TrackerViewModel, data: AppData, exerciseId: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ex = libraryExercise(data.training, exerciseId)
    val entry = com.seventyfivehard.tracker.program.Library.entry(exerciseId, data.training.customExercises)
    val datasetId = (com.seventyfivehard.tracker.program.Library.media(ex.id) as? com.seventyfivehard.tracker.program.Media.Dataset)?.id
    val info by produceState<DatasetExercise?>(null, datasetId) {
        value = datasetId?.let { id -> withContext(Dispatchers.IO) { ExerciseMedia.info(context, id) } }
    }
    var showSteps by rememberSaveable { mutableStateOf(false) }
    val history = remember(data.training.sessions) { Training.exerciseHistory(data.training, ex.id) }

    DetailScreen(ex.name, modifier, subtitle = listOfNotNull(entry?.primary?.joinToString { it.label }?.takeIf { it.isNotBlank() },
        entry?.equipment?.replaceFirstChar { it.uppercase() }).joinToString(" · ").ifBlank { null }) {
        ExerciseAnimation(ex.id, Modifier.fillMaxWidth().padding(vertical = 8.dp))
        Text("Tap the picture to pause", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ex.cue.isNotBlank()) {
            Panel {
                Text("Cue", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.tones.warningText)
                Text(ex.cue)
            }
        }
        info?.let { i ->
            if (i.primaryMuscles.isNotEmpty()) {
                Text(
                    "Muscles: " + i.primaryMuscles.joinToString() + if (i.secondaryMuscles.isNotEmpty()) " (also ${i.secondaryMuscles.joinToString()})" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            if (i.instructions.isNotEmpty()) {
                TextButton(onClick = { showSteps = !showSteps }) {
                    Icon(if (showSteps) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                    Spacer(Modifier.width(4.dp))
                    Text(if (showSteps) "Hide instructions" else "Show instructions")
                }
                if (showSteps) {
                    i.instructions.forEachIndexed { n, step ->
                        Text("${n + 1}. $step", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
            }
        }
        ex.videoUrl?.let { url ->
            OutlinedButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (e: ActivityNotFoundException) {
                    // No browser installed: nothing to open it with.
                }
            }) {
                Icon(Icons.Filled.PlayCircle, null)
                Spacer(Modifier.width(6.dp))
                Text("Watch video (opens outside the app)")
            }
        }

        SectionLabel("History")
        if (history.isEmpty()) {
            Text("No sets logged yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val values = history.map { p -> (if (ex.weighted) p.best.kg ?: 0.0 else (p.best.reps ?: 0).toDouble()).toFloat() }
            val prs = history.indices.filter { history[it].pr }.toSet()
            Panel {
                Text(
                    if (ex.weighted) "Best set weight per session" else "Best set ${if (ex.unit == RepUnit.SECONDS) "seconds" else "reps"} per session",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Sparkline(values, Modifier.padding(vertical = 8.dp), highlights = prs, height = 80.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Palette.Reading))
                    Spacer(Modifier.width(6.dp))
                    Text("Personal record", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            history.asReversed().forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.date.format(shortDay) + if (p.deload) " · deload" else "", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            p.sets.filter { it.done }.joinToString("  ") { setText(it, ex) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (p.pr) Badge("PR", MaterialTheme.tones.warningText)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

private fun mediaMapEntry(id: String) = com.seventyfivehard.tracker.program.mediaMap[id]

// ------------------------------------------------------------------ posture routine

@Composable
fun PostureScreen(vm: TrackerViewModel, data: AppData, date: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val doneToday = date.toString() in data.training.posture
    var checked by rememberSaveable(date) { mutableStateOf<List<String>>(if (doneToday) Program.posture.map { it.id } else emptyList()) }
    var active by rememberSaveable { mutableStateOf<String?>(null) }
    KeepScreenOn()
    DetailScreen("Posture routine", modifier, subtitle = "${date.format(shortDay)} · about 10 minutes") {
        Text("Work down the list. Timed items count the holds for you.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Program.posture.forEach { item ->
            PostureRow(
                item = item,
                checked = item.id in checked,
                running = active == item.id,
                onCheck = { on -> checked = if (on) checked + item.id else checked - item.id },
                onStart = { active = item.id },
                onFinished = {
                    active = null
                    if (item.id !in checked) checked = checked + item.id
                },
                onStop = { active = null },
            )
        }
        Spacer(Modifier.height(12.dp))
        if (doneToday) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = Palette.Done)
                Spacer(Modifier.width(8.dp))
                Text("Posture done for today", Modifier.weight(1f))
                TextButton(onClick = { vm.setPosture(date, false) }) { Text("Undo") }
            }
        } else {
            Button(
                onClick = { vm.setPosture(date, true); nav.pop() },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(if (checked.size == Program.posture.size) "Mark posture done" else "Mark done (${checked.size}/${Program.posture.size} ticked)") }
        }
    }
}

@Composable
private fun PostureRow(
    item: PostureItem,
    checked: Boolean,
    running: Boolean,
    onCheck: (Boolean) -> Unit,
    onStart: () -> Unit,
    onFinished: () -> Unit,
    onStop: () -> Unit,
) {
    var showPicture by rememberSaveable { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = onCheck)
            Column(Modifier.weight(1f).clickable { showPicture = !showPicture }) {
                Text(item.name, style = MaterialTheme.typography.titleMedium)
                Text(item.dose, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (item.holdSec != null && !running) {
                FilledTonalButton(onClick = onStart) { Text("Start") }
            }
        }
        Text(item.cue, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.tones.warningText)
        if (showPicture) ExerciseAnimation(item.id, Modifier.fillMaxWidth().padding(top = 8.dp))
        if (running && item.holdSec != null) HoldTimer(item, onFinished, onStop)
    }
}

/** Counts [PostureItem.holds] holds of [PostureItem.holdSec] with rests between. */
@Composable
private fun HoldTimer(item: PostureItem, onFinished: () -> Unit, onStop: () -> Unit) {
    val context = LocalContext.current
    val hold = item.holdSec ?: return
    var rep by remember { mutableIntStateOf(1) }
    var resting by remember { mutableStateOf(false) }
    var left by remember { mutableIntStateOf(3) }
    var starting by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        // 3-second get-ready, then hold / rest cycles.
        while (left > 0) { delay(1000); left-- }
        starting = false
        for (r in 1..item.holds) {
            rep = r
            resting = false
            Feedback.tick(context)
            left = hold
            while (left > 0) { delay(1000); left-- }
            if (r < item.holds && item.restSec > 0) {
                resting = true
                Feedback.tick(context)
                left = item.restSec
                while (left > 0) { delay(1000); left-- }
            }
        }
        Feedback.vibrate(context)
        Feedback.beep()
        onFinished()
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        starting -> "Get ready"
                        resting -> "Rest"
                        else -> "Hold"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (resting || starting) MaterialTheme.colorScheme.onSurfaceVariant else Palette.Done,
                )
                Text("$left s", style = MaterialTheme.typography.headlineMedium)
                if (item.holds > 1) Text("$rep of ${item.holds}", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onStop) { Text("Stop") }
        }
    }
}

