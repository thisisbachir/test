package com.seventyfivehard.tracker.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.ExerciseLog
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.domain.Hint
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.AbsCircuit
import com.seventyfivehard.tracker.program.Exercise
import com.seventyfivehard.tracker.program.Program
import com.seventyfivehard.tracker.program.RepUnit
import com.seventyfivehard.tracker.program.SessionDay
import kotlinx.coroutines.delay
import java.time.LocalDate

/** Keeps the screen awake while a timer-driven screen is showing. */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
fun SessionScreen(vm: TrackerViewModel, data: AppData, sessionId: Long, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val session = data.training.sessions.firstOrNull { it.id == sessionId }
    if (session == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val day = SessionDay.valueOf(session.day)
    val program = Program.sessions.getValue(day)
    val date = LocalDate.parse(session.date)
    var confirmDiscard by remember { mutableStateOf(false) }
    KeepScreenOn()

    Column(modifier.fillMaxSize()) {
        DetailHeader(
            title = day.title,
            subtitle = "${date.format(shortDay)} · Week ${session.week} of ${Program.WEEKS}${if (session.deload) " · Deload" else ""}",
            actions = {
                if (session.exercises.none { l -> l.sets.any { it.done } }) {
                    IconButton(onClick = { confirmDiscard = true }) { Icon(Icons.Filled.DeleteOutline, "Discard session") }
                }
            },
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            if (session.deload) {
                Panel {
                    Text("Deload: about 60% weight, half the sets. Placeholders are already scaled.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.Reading)
                }
            }
            if (date.minusDays(1).toString() in data.training.football && day.name.startsWith("LOWER")) {
                Panel {
                    Text("Football yesterday: cut one set from each leg exercise (− set below).",
                        style = MaterialTheme.typography.bodySmall, color = Palette.Outdoor)
                }
            }

            BlockRow(
                title = "1 · Posture warm-up",
                subtitle = "10 min, then 2 ramp-up sets of the first lift",
                done = session.date in data.training.posture,
            ) { nav.push(Routes.posture(date)) }

            SectionLabel("2 · Main lifts")
            program.exercises.forEachIndexed { index, ex ->
                val log = session.exercises.firstOrNull { it.exerciseId == ex.id } ?: return@forEachIndexed
                val next = program.exercises.getOrNull(index + 1)
                ExerciseBlock(vm, data, session, ex, log, nextName = if (ex.supersetWithNext) next?.name else null)
            }

            SectionLabel("3 · Abs finisher")
            AbsBlock(vm, session, program.abs)

            SectionLabel("4 · Cool-down")
            BlockRow(
                title = "Pelvic floor set",
                subtitle = "${Training.pelvicSets(data.training, date)} set(s) logged today",
                done = Training.pelvicSets(data.training, date) > 0,
            ) { nav.push(Routes.pelvic(date)) }

            Spacer(Modifier.height(12.dp))
            if (session.finished) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = Palette.Done)
                    Spacer(Modifier.width(8.dp))
                    Text("Session finished", Modifier.weight(1f))
                    TextButton(onClick = { vm.updateSession(session.id) { it.copy(finished = false) } }) { Text("Reopen") }
                }
            } else {
                Button(
                    onClick = {
                        vm.updateSession(session.id) { it.copy(finished = true) }
                        vm.skipRest()
                        nav.pop()
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text("Finish session") }
            }
            Spacer(Modifier.height(24.dp))
        }
        RestBar(vm)
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this session?") },
            text = { Text("Nothing has been logged in it yet.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; vm.deleteSession(session.id); nav.pop() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep") } },
        )
    }
}

@Composable
private fun BlockRow(title: String, subtitle: String, done: Boolean, onClick: () -> Unit) {
    Panel(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (done) Icon(Icons.Filled.CheckCircle, "Done", tint = Palette.Done)
        }
    }
}

@Composable
private fun ExerciseBlock(vm: TrackerViewModel, data: AppData, session: WorkoutSession, ex: Exercise, log: ExerciseLog, nextName: String?) {
    val nav = LocalNav.current
    val placeholders = remember(data.training.sessions.size, session.id, log.sets.size) { Training.placeholders(data.training, ex, session) }
    val hint = remember(data.training.sessions.size, session.id) { if (session.deload) null else Training.hint(data.training, ex, session) }
    val unit = if (ex.unit == RepUnit.SECONDS) "sec" else "reps"
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { nav.push(Routes.exercise(ex.id)) }) {
                Text(ex.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    ex.targetLabel + (if (nextName != null) " · superset with $nextName" else if (ex.restSec > 0) " · rest ${ex.restSec} s" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { nav.push(Routes.exercise(ex.id)) }) { Icon(Icons.Filled.Info, "How to do it") }
        }
        if (ex.cue.isNotBlank()) Text(ex.cue, style = MaterialTheme.typography.bodySmall, color = Palette.Reading)
        when (hint) {
            is Hint.AddWeight -> AssistChip(
                onClick = { log.sets.forEachIndexed { i, s -> if (!s.done) vm.updateSet(session.id, ex.id, i) { it.copy(kg = hint.newKg) } } },
                label = { Text("Add weight: +${Training.formatKg(hint.increment)} kg → ${Training.formatKg(hint.newKg)} kg") },
            )
            is Hint.DropWeight -> AssistChip(
                onClick = { log.sets.forEachIndexed { i, s -> if (!s.done) vm.updateSet(session.id, ex.id, i) { it.copy(kg = hint.newKg) } } },
                label = { Text("Stalled 3 sessions: drop 10% → ${Training.formatKg(hint.newKg)} kg") },
            )
            Hint.MakeHarder -> AssistChip(onClick = {}, label = { Text("Top of the range: make it harder") })
            null -> Unit
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Set", Modifier.width(32.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ex.weighted) Text("KG", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(unit.uppercase(), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(60.dp))
        }
        log.sets.forEachIndexed { i, set ->
            SetRow(vm, session, ex, i, set, placeholders.getOrNull(i), nextName)
        }
        Row {
            TextButton(onClick = { vm.changeSetCount(session.id, ex.id, +1) }) { Text("+ set") }
            if (log.sets.size > 1) TextButton(onClick = { vm.changeSetCount(session.id, ex.id, -1) }) { Text("− set") }
        }
    }
}

@Composable
private fun SetRow(vm: TrackerViewModel, session: WorkoutSession, ex: Exercise, index: Int, set: SetLog, placeholder: SetLog?, nextName: String?) {
    var kgText by remember(session.id, ex.id, index, set.done, set.kg) { mutableStateOf(set.kg?.let { Training.formatKg(it) } ?: "") }
    var repsText by remember(session.id, ex.id, index, set.done) { mutableStateOf(set.reps?.toString() ?: "") }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${index + 1}", Modifier.width(32.dp), color = if (set.done) Palette.Done else MaterialTheme.colorScheme.onSurface)
        if (ex.weighted) {
            OutlinedTextField(
                value = kgText,
                onValueChange = { v ->
                    kgText = v.replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }.take(6)
                    vm.updateSet(session.id, ex.id, index) { it.copy(kg = kgText.toDoubleOrNull()) }
                },
                placeholder = { Text(placeholder?.kg?.let { Training.formatKg(it) } ?: "kg", color = dim) },
                singleLine = true,
                // Assisted pull-ups are logged as negative kg, so that keypad needs a minus sign.
                keyboardOptions = KeyboardOptions(keyboardType = if (ex.id == "pull_up") KeyboardType.Phone else KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
        }
        OutlinedTextField(
            value = repsText,
            onValueChange = { v ->
                repsText = v.filter { it.isDigit() }.take(3)
                vm.updateSet(session.id, ex.id, index) { it.copy(reps = repsText.toIntOrNull()) }
            },
            placeholder = { Text(placeholder?.reps?.toString() ?: "${ex.repsMin}", color = dim) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = {
                if (set.done) {
                    vm.updateSet(session.id, ex.id, index) { it.copy(done = false) }
                } else {
                    // Empty fields take last session's numbers: one tap logs a repeat set.
                    val kg = if (ex.weighted) kgText.toDoubleOrNull() ?: placeholder?.kg else null
                    val reps = repsText.toIntOrNull() ?: placeholder?.reps ?: ex.repsMin
                    vm.updateSet(session.id, ex.id, index) { it.copy(kg = kg, reps = reps, done = true) }
                    if (nextName == null) vm.startRest(ex.restSec, ex.name)
                }
            },
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (set.done) Palette.Done else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (set.done) Color.Black else MaterialTheme.colorScheme.onSurface,
            ),
        ) { Icon(Icons.Filled.Check, if (set.done) "Set done" else "Mark set done") }
    }
}

@Composable
private fun AbsBlock(vm: TrackerViewModel, session: WorkoutSession, circuit: AbsCircuit) {
    val nav = LocalNav.current
    val total = circuit.rounds * 2
    var step by rememberSaveable(session.id) { mutableIntStateOf((session.absRounds * 2).coerceAtMost(total)) }
    fun target(e: Exercise) = "${if (e.repsMin == e.repsMax) "${e.repsMin}" else "${e.repsMin}-${e.repsMax}"}" +
        (if (e.unit == RepUnit.SECONDS) " s" else "") + (if (e.perSide) " per side" else "")
    Panel {
        listOf("A" to circuit.a, "B" to circuit.b).forEach { (letter, e) ->
            Row(Modifier.fillMaxWidth().clickable { nav.push(Routes.exercise(e.id)) }.padding(vertical = 4.dp)) {
                Text(letter, Modifier.width(24.dp), color = MaterialTheme.colorScheme.primary)
                Text(e.name, Modifier.weight(1f))
                Text(target(e), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (step >= total) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = Palette.Done)
                Spacer(Modifier.width(8.dp))
                Text("${circuit.rounds} rounds done", Modifier.weight(1f))
                TextButton(onClick = { step = 0; vm.updateSession(session.id) { it.copy(absRounds = 0) } }) { Text("Redo") }
            }
        } else {
            val current = if (step % 2 == 0) circuit.a else circuit.b
            val round = step / 2 + 1
            Text("Round $round of ${circuit.rounds} · ${if (step % 2 == 0) "A" else "B"}", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${current.name}: ${target(current)}", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    step += 1
                    if (step % 2 == 0) {
                        vm.updateSession(session.id) { it.copy(absRounds = step / 2) }
                        if (step < total) vm.startRest(circuit.restSec, "Abs round ${step / 2 + 1}")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (step % 2 == 0) "A done" else "B done") }
        }
    }
}

/** Countdown bar pinned to the bottom of the session while resting. */
@Composable
fun RestBar(vm: TrackerViewModel) {
    val rest by vm.rest.collectAsStateWithLifecycle()
    val r = rest ?: return
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(r) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    val leftMs = (r.endsAt - now).coerceAtLeast(0)
    val left = ((leftMs + 999) / 1000).toInt()
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            LinearProgressIndicator(
                progress = { leftMs / (r.totalSec * 1000f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("%d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.headlineMedium)
                    Text("Rest · ${r.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { vm.extendRest(15) }) { Text("+15 s") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = vm::skipRest) { Text("Skip") }
            }
        }
    }
}

